package com.sumizuri.app.playback.dash

import com.sumizuri.app.data.download.fileAddress
import com.sumizuri.app.playback.dashInside
import com.sumizuri.app.playback.fetchPlaylist
import com.sumizuri.app.playback.keyedPlaylists
import com.sumizuri.app.source.model.SourceTrack
import com.sumizuri.app.source.model.SourceVideo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okio.FileSystem
import kotlin.math.ceil

// Marks the height that was picked behind the address of a manifest, where no site sees it.
private const val HeightMark = "#height="

// The folder the playlists made from a manifest are kept in while the app runs.
private val PlaylistFolder = FileSystem.SYSTEM_TEMPORARY_DIRECTORY / "sumizuri_streams"

private val WebAddress = Regex("^https?://", RegexOption.IGNORE_CASE)

// Whether a video is a DASH stream, which has a manifest of qualities behind its address.
val SourceVideo.isDash: Boolean get() = type == "dash" ||
    url
        .substringBefore('?')
        .substringBefore('#')
        .endsWith(".mpd", ignoreCase = true)

// The height picked from a manifest, or null when none was.
fun dashHeight(url: String): Int? = url.substringAfter(HeightMark, "").toIntOrNull()

// A picture and its sound as a playlist, or as the address of a whole file.
internal class DashCopy(val file: String?, val playlist: String?)

internal class DashSave(val video: DashCopy, val sound: DashCopy?)

// Turns a DASH video into one video for each of its qualities. A player that reads DASH by itself gets the manifest with the height picked, and one that may not gets a playlist made from it. A manifest that cannot be read is left as it was.
internal suspend fun expandDash(video: SourceVideo, toPlay: Boolean): List<SourceVideo> {
    if (toPlay && !dashInside && !keyedPlaylists) return listOf(video)
    val manifest = manifestOf(video) ?: return listOf(video)
    if (toPlay && !dashInside) return playable(video, manifest) ?: listOf(video)
    if (manifest.qualities.any { it.height == null }) return listOf(video)
    return manifest.qualities.map {
        video.copy(
            url = video.url.substringBefore('#') + HeightMark + it.height,
            quality = labelOf(it, video),
            type = "dash",
        )
    }
}

// What to save of a DASH video: the height that was picked, or the tallest.
internal suspend fun dashToSave(video: SourceVideo): DashSave? {
    val manifest = manifestOf(video) ?: return null
    val height = dashHeight(video.url)
    val picture = manifest.qualities.firstOrNull { it.height == height } ?: manifest.qualities.first()
    return DashSave(copyOf(picture) ?: return null, manifest.sound?.let { copyOf(it) ?: return null })
}

private suspend fun manifestOf(video: SourceVideo): DashManifest? {
    val address = video.url.substringBefore('#')
    val text = fetchPlaylist(address, video.headers) ?: return null
    return runCatching { readDash(text, address) }.getOrNull()
}

private fun labelOf(stream: DashStream, video: SourceVideo): String? {
    val wording = Regex("\\b(softsub|hardsub|sub|dub)\\b", RegexOption.IGNORE_CASE)
        .find(video.quality.orEmpty())
        ?.value
    return stream.height?.let { listOfNotNull("${it}p", wording).joinToString(" ") } ?: video.quality
}

private suspend fun playable(video: SourceVideo, manifest: DashManifest): List<SourceVideo>? {
    val sound = manifest.sound?.let { stream ->
        SourceTrack(addressOf(stream) ?: return null, stream.language.orEmpty(), stream.language)
    }
    return manifest.qualities.map { stream ->
        video.copy(
            url = addressOf(stream) ?: return null,
            quality = labelOf(stream, video),
            pairedAudio = sound ?: video.pairedAudio,
            type = null,
        )
    }
}

// Where the player finds a stream: at its file, or at a playlist kept on the device.
private suspend fun addressOf(stream: DashStream): String? {
    val copy = copyOf(stream) ?: return null
    copy.file?.let { return it }
    val text = copy.playlist ?: return null
    val file = PlaylistFolder / "dash_${text.hashCode().toUInt()}.m3u8"
    withContext(Dispatchers.Default) {
        FileSystem.SYSTEM.createDirectories(PlaylistFolder)
        FileSystem.SYSTEM.write(file) { writeUtf8(text) }
    }
    return fileAddress(file.toString())
}

// The player reads a playlist from the device with fewer checks, so one that points anywhere but the web is not made. Parts of WebM do not go in a playlist.
private fun copyOf(stream: DashStream): DashCopy? {
    stream.file?.let { file -> return DashCopy(file, null).takeIf { WebAddress.containsMatchIn(file) } }
    if (!stream.mime.endsWith("/mp4")) return null
    val addresses = stream.pieces.flatMap { listOfNotNull(it.start) + it.parts }.map { it.url }
    if (addresses.isEmpty() || addresses.any { !WebAddress.containsMatchIn(it) || '\n' in it || '"' in it }) return null
    return DashCopy(null, playlistOf(stream))
}

private fun playlistOf(stream: DashStream): String = buildString {
    val longest = stream.pieces.maxOf { piece -> piece.parts.maxOf { it.seconds } }
    appendLine("#EXTM3U")
    appendLine("#EXT-X-VERSION:7")
    appendLine("#EXT-X-TARGETDURATION:${ceil(longest).toInt().coerceAtLeast(1)}")
    appendLine("#EXT-X-MEDIA-SEQUENCE:0")
    appendLine("#EXT-X-PLAYLIST-TYPE:VOD")
    stream.pieces.forEachIndexed { index, piece ->
        if (index > 0) appendLine("#EXT-X-DISCONTINUITY")
        piece.start?.let { start ->
            val range = start.range?.let { ",BYTERANGE=\"${it.length}@${it.start}\"" }.orEmpty()
            appendLine("#EXT-X-MAP:URI=\"${start.url}\"$range")
        }
        for (part in piece.parts) {
            appendLine("#EXTINF:${part.seconds},")
            part.range?.let { appendLine("#EXT-X-BYTERANGE:${it.length}@${it.start}") }
            appendLine(part.url)
        }
    }
    appendLine("#EXT-X-ENDLIST")
}
