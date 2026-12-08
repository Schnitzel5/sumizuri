@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)

package com.sumizuri.app.playback

import com.sumizuri.app.core.log.AppLog
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.IntVar
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.allocArray
import kotlinx.cinterop.convert
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.sizeOf
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.value
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import okio.FileSystem
import okio.Path
import okio.use
import platform.Foundation.NSString
import platform.Foundation.create
import platform.Foundation.stringByRemovingPercentEncoding
import platform.posix.AF_INET
import platform.posix.EINTR
import platform.posix.SHUT_RDWR
import platform.posix.SOCK_STREAM
import platform.posix.SOL_SOCKET
import platform.posix.SO_NOSIGPIPE
import platform.posix.SO_RCVTIMEO
import platform.posix.SO_REUSEADDR
import platform.posix.accept
import platform.posix.close
import platform.posix.errno
import platform.posix.getsockname
import platform.posix.listen
import platform.posix.recv
import platform.posix.send
import platform.posix.setsockopt
import platform.posix.shutdown
import platform.posix.sockaddr_in
import platform.posix.socket
import platform.posix.socklen_tVar
import platform.posix.timeval
import kotlin.concurrent.Volatile
import kotlin.math.min

private const val MaxRequestBytes = 8192
private const val ChunkBytes = 64 * 1024

// Serves a single offline episode folder over 127.0.0.1 so AVPlayer can play local HLS playlists and separate audio.
internal class LocalHlsServer private constructor(private val serverFd: Int, private val port: Int) {
    private class Target(val token: Int, val folder: Path, val master: ByteArray?)

    @Volatile
    private var active: Target? = null

    @Volatile
    private var closed = false
    private var nextToken = 0
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private fun startAcceptLoop() {
        scope.launch {
            while (!closed) {
                val client = accept(serverFd, null, null)
                if (client < 0) {
                    if (!closed && errno == EINTR) continue
                    break
                }
                scope.launch { serve(client) }
            }
        }
    }

    fun expose(folder: Path, entryFile: String, masterPlaylist: String? = null): String {
        val token = ++nextToken
        active = Target(token, folder, masterPlaylist?.encodeToByteArray())
        val entry = if (masterPlaylist != null) "master.m3u8" else entryFile
        return "http://127.0.0.1:$port/$token/$entry"
    }

    fun close() {
        if (closed) return
        closed = true
        shutdown(serverFd, SHUT_RDWR)
        close(serverFd)
        scope.cancel()
    }

    private fun serve(clientFd: Int) {
        try {
            configureClient(clientFd)
            val request = readRequest(clientFd) ?: return
            val firstLine = request.substringBefore("\r\n")
            val parts = firstLine.split(' ')
            if (parts.size < 2) {
                sendStatus(clientFd, "400 Bad Request")
                return
            }
            val method = parts[0].uppercase()
            if (method != "GET" && method != "HEAD") {
                sendStatus(clientFd, "405 Method Not Allowed")
                return
            }
            val headOnly = method == "HEAD"
            val rawPath = parts[1].substringBefore('?')
            val decoded = NSString.create(string = rawPath).stringByRemovingPercentEncoding ?: rawPath
            val trimmed = decoded.removePrefix("/")
            val slash = trimmed.indexOf('/')
            if (slash <= 0) {
                sendStatus(clientFd, "404 Not Found")
                return
            }
            val token = trimmed.substring(0, slash).toIntOrNull()
            val name = trimmed.substring(slash + 1)
            val target = active
            if (target == null || token != target.token || name.isEmpty() || name == "." || name == ".." || '/' in name || '\\' in name) {
                sendStatus(clientFd, "404 Not Found")
                return
            }
            val rangeHeader = request
                .lineSequence()
                .drop(1)
                .firstOrNull { it.startsWith("Range:", ignoreCase = true) }
                ?.substringAfter(':')
                ?.trim()

            if (name == "master.m3u8" && target.master != null) {
                serveBytes(clientFd, target.master, "application/vnd.apple.mpegurl", rangeHeader, headOnly)
                return
            }

            val file = target.folder / name
            val meta = FileSystem.SYSTEM.metadataOrNull(file)
            val total = meta?.takeIf { it.isRegularFile }?.size
            if (total == null) {
                sendStatus(clientFd, "404 Not Found")
                return
            }
            serveFile(clientFd, file, total, contentTypeFor(name), rangeHeader, headOnly)
        } finally {
            close(clientFd)
        }
    }

    private fun serveBytes(
        fd: Int,
        data: ByteArray,
        contentType: String,
        rangeHeader: String?,
        headOnly: Boolean,
    ) {
        val total = data.size.toLong()
        val resolved = resolveRange(rangeHeader, total)
        if (resolved == InvalidRange) {
            sendRangeNotSatisfiable(fd, total)
            return
        }
        val start = resolved?.first ?: 0L
        val end = resolved?.second ?: (total - 1L)
        val length = if (total == 0L) 0L else (end - start + 1L)
        val header = responseHeader(
            status = if (resolved != null) "206 Partial Content" else "200 OK",
            contentType = contentType,
            contentLength = length,
            contentRange = resolved?.let { "bytes $start-$end/$total" },
        )
        if (!sendAll(fd, header, header.size) || headOnly || length <= 0L) return
        val slice = if (start == 0L && length == total) data else data.copyOfRange(start.toInt(), (end + 1L).toInt())
        sendAll(fd, slice, slice.size)
    }

    private fun serveFile(
        fd: Int,
        file: Path,
        total: Long,
        contentType: String,
        rangeHeader: String?,
        headOnly: Boolean,
    ) {
        val resolved = resolveRange(rangeHeader, total)
        if (resolved == InvalidRange) {
            sendRangeNotSatisfiable(fd, total)
            return
        }
        val start = resolved?.first ?: 0L
        val end = resolved?.second ?: (total - 1L)
        val length = if (total == 0L) 0L else (end - start + 1L)
        val header = responseHeader(
            status = if (resolved != null) "206 Partial Content" else "200 OK",
            contentType = contentType,
            contentLength = length,
            contentRange = resolved?.let { "bytes $start-$end/$total" },
        )
        if (!sendAll(fd, header, header.size) || headOnly || length <= 0L) return

        FileSystem.SYSTEM.openReadOnly(file).use { handle ->
            val buffer = ByteArray(ChunkBytes)
            var offset = start
            var remaining = length
            while (remaining > 0L) {
                val want = min(remaining, buffer.size.toLong()).toInt()
                val read = handle.read(offset, buffer, 0, want)
                if (read <= 0) break
                if (!sendAll(fd, buffer, read)) break
                offset += read
                remaining -= read
            }
        }
    }

    private fun resolveRange(header: String?, total: Long): Pair<Long, Long>? {
        if (header == null) return null
        if (!header.startsWith("bytes=", ignoreCase = true)) return InvalidRange
        if (total <= 0L) return InvalidRange
        val spec = header.substringAfter('=').substringBefore(',').trim()
        val dash = spec.indexOf('-')
        if (dash < 0) return InvalidRange
        val left = spec.substring(0, dash).trim()
        val right = spec.substring(dash + 1).trim()
        val (start, end) = if (left.isEmpty()) {
            val suffix = right.toLongOrNull() ?: return InvalidRange
            if (suffix <= 0L) return InvalidRange
            val s = (total - suffix).coerceAtLeast(0L)
            s to (total - 1L)
        } else {
            val s = left.toLongOrNull() ?: return InvalidRange
            val e = if (right.isEmpty()) total - 1L else (right.toLongOrNull() ?: return InvalidRange)
            s to min(e, total - 1L)
        }
        if (start < 0L || start >= total || end < start) return InvalidRange
        return start to end
    }

    private fun responseHeader(
        status: String,
        contentType: String,
        contentLength: Long,
        contentRange: String? = null,
    ): ByteArray {
        val sb = StringBuilder()
        sb.append("HTTP/1.1 ").append(status).append("\r\n")
        sb.append("Accept-Ranges: bytes\r\n")
        sb.append("Content-Type: ").append(contentType).append("\r\n")
        sb.append("Content-Length: ").append(contentLength).append("\r\n")
        if (contentRange != null) {
            sb.append("Content-Range: ").append(contentRange).append("\r\n")
        }
        sb.append("Connection: close\r\n\r\n")
        return sb.toString().encodeToByteArray()
    }

    private fun sendStatus(fd: Int, status: String) {
        val header = responseHeader(status, "text/plain", 0L)
        sendAll(fd, header, header.size)
    }

    private fun sendRangeNotSatisfiable(fd: Int, total: Long) {
        val header = responseHeader(
            status = "416 Range Not Satisfiable",
            contentType = "text/plain",
            contentLength = 0L,
            contentRange = "bytes */$total",
        )
        sendAll(fd, header, header.size)
    }

    private fun readRequest(fd: Int): String? {
        val buf = ByteArray(MaxRequestBytes)
        var total = 0
        while (total < buf.size) {
            val read = buf.usePinned { pinned ->
                recv(fd, pinned.addressOf(total), (buf.size - total).convert(), 0)
            }.toInt()
            if (read < 0) {
                if (errno == EINTR) continue
                return null
            }
            if (read == 0) break
            total += read
            val text = buf.decodeToString(0, total)
            val end = text.indexOf("\r\n\r\n")
            if (end >= 0) return text.substring(0, end)
        }
        return null
    }

    private fun sendAll(fd: Int, bytes: ByteArray, count: Int): Boolean {
        if (count <= 0) return true
        var sentTotal = 0
        bytes.usePinned { pinned ->
            while (sentTotal < count) {
                val sent = send(fd, pinned.addressOf(sentTotal), (count - sentTotal).convert(), 0).toInt()
                if (sent < 0) {
                    if (errno == EINTR) continue
                    return false
                }
                if (sent == 0) return false
                sentTotal += sent
            }
        }
        return true
    }

    private fun configureClient(fd: Int) {
        memScoped {
            val yes = alloc<IntVar>()
            yes.value = 1
            setsockopt(fd, SOL_SOCKET, SO_NOSIGPIPE, yes.ptr, sizeOf<IntVar>().convert())
            val timeout = alloc<timeval>()
            timeout.tv_sec = 5
            timeout.tv_usec = 0
            setsockopt(fd, SOL_SOCKET, SO_RCVTIMEO, timeout.ptr, sizeOf<timeval>().convert())
        }
    }

    companion object {
        private val InvalidRange = -1L to -1L

        fun start(): LocalHlsServer? {
            val fd = socket(AF_INET, SOCK_STREAM, 0)
            if (fd < 0) {
                AppLog.warn("player", "local HLS socket failed: errno=$errno")
                return null
            }
            return memScoped {
                val yes = alloc<IntVar>()
                yes.value = 1
                setsockopt(fd, SOL_SOCKET, SO_REUSEADDR, yes.ptr, sizeOf<IntVar>().convert())
                setsockopt(fd, SOL_SOCKET, SO_NOSIGPIPE, yes.ptr, sizeOf<IntVar>().convert())

                val addr = alloc<sockaddr_in>()
                addr.sin_len = sizeOf<sockaddr_in>().toUByte()
                addr.sin_family = AF_INET.convert()
                addr.sin_port = 0u
                addr.sin_addr.s_addr = 0x0100007Fu // 127.0.0.1 in network byte order on little-endian Apple targets

                if (platform.posix.bind(fd, addr.ptr.reinterpret(), sizeOf<sockaddr_in>().convert()) != 0) {
                    AppLog.warn("player", "local HLS bind failed: errno=$errno")
                    close(fd)
                    return@memScoped null
                }
                if (listen(fd, 32) != 0) {
                    AppLog.warn("player", "local HLS listen failed: errno=$errno")
                    close(fd)
                    return@memScoped null
                }
                val bound = alloc<sockaddr_in>()
                val len = alloc<socklen_tVar>()
                len.value = sizeOf<sockaddr_in>().convert()
                if (getsockname(fd, bound.ptr.reinterpret(), len.ptr) != 0) {
                    AppLog.warn("player", "local HLS getsockname failed: errno=$errno")
                    close(fd)
                    return@memScoped null
                }
                val raw = bound.sin_port.toInt()
                val port = ((raw and 0xFF) shl 8) or ((raw ushr 8) and 0xFF)
                LocalHlsServer(fd, port).also { it.startAcceptLoop() }
            }
        }
    }
}

private fun contentTypeFor(name: String): String = when (name.substringAfterLast('.', "").lowercase()) {
    "m3u8" -> "application/vnd.apple.mpegurl"
    "ts" -> "video/mp2t"
    "m4s", "mp4" -> "video/mp4"
    "aac" -> "audio/aac"
    "vtt" -> "text/vtt"
    else -> "application/octet-stream"
}
