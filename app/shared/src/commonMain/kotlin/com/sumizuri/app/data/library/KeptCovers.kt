package com.sumizuri.app.data.library

import com.sumizuri.app.core.quietly
import okio.ByteString.Companion.encodeUtf8
import okio.FileSystem
import okio.Path
import okio.use

// The most room the kept covers of one profile may take, so a very large library does not fill a phone.
private const val MostBytes = 512L * 1024 * 1024

// The covers of the library, kept beside the library itself. The cache of pictures may be emptied by the system or by a cleaner at any time, and these stay, so the library has its covers with no connection.
class KeptCovers(
    private val folder: Path,
    private val fs: FileSystem = FileSystem.SYSTEM,
    private val most: Long = MostBytes,
) {
    // The file of the cover at this address, or null when it is not kept.
    fun find(url: String): Path? = fileOf(url).takeIf { fs.exists(it) }

    // Keeps a copy of a cover. It is written beside its place first, so one cut off in the middle is never taken for a whole one.
    fun keep(url: String, from: Path): Boolean {
        if (!isPicture(from)) return false
        fs.createDirectories(folder)
        val file = fileOf(url)
        val part = folder / "${file.name}.part"
        fs.copy(from, part)
        fs.atomicMove(part, file)
        return true
    }

    // Lets go of the covers of titles that left the library or got another cover.
    fun trimTo(urls: Collection<String>) {
        val wanted = urls.mapTo(HashSet()) { nameOf(it) }
        for (file in fs.listOrNull(folder).orEmpty()) if (file.name !in wanted) quietly { fs.delete(file) }
    }

    fun bytes(): Long = fs.listOrNull(folder).orEmpty().sumOf { fs.metadataOrNull(it)?.size ?: 0L }

    fun isFull(): Boolean = bytes() >= most

    fun clear() = trimTo(emptyList())

    // A site may answer with a page of text in place of a cover, and only a picture is worth keeping.
    private fun isPicture(file: Path): Boolean = fs.openReadOnly(file).use { opened ->
        val head = ByteArray(12)
        if (opened.read(0, head, 0, head.size) < head.size) return false
        val text = head.decodeToString()
        (head[0] == 0xFF.toByte() && head[1] == 0xD8.toByte()) ||
            text.startsWith("PNG", 1) ||
            text.startsWith("GIF8") ||
            (text.startsWith("RIFF") && head.copyOfRange(8, 12).decodeToString() == "WEBP") ||
            head.copyOfRange(4, 8).decodeToString() == "ftyp"
    }

    private fun fileOf(url: String): Path = folder / nameOf(url)

    private fun nameOf(url: String): String = url.encodeUtf8().sha256().hex()
}

// The folder of the kept covers, inside the one of the chosen covers, so it goes wherever the profile goes.
fun keptCoverFolder(databasePath: String): Path = coverFolder(databasePath) / "kept"
