package com.sumizuri.app.data.download

import com.sumizuri.app.core.quietly
import com.sumizuri.app.data.db.download.DownloadEntity
import com.sumizuri.app.data.local.localFileAddress
import com.sumizuri.app.data.storage.places.PlaceFiles
import com.sumizuri.app.data.storage.places.freeAt
import com.sumizuri.app.data.storage.places.isInside
import com.sumizuri.app.source.model.Descramble
import com.sumizuri.app.source.model.SourcePage
import com.sumizuri.app.source.model.SourceTrack
import com.sumizuri.app.source.model.SourceVideo
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okio.FileSystem
import okio.IOException
import okio.Path
import okio.Path.Companion.toPath

// A page of a saved chapter: a picture file in the folder of the chapter, or a block of words, with the order of the tiles of a picture a site shuffles.
@Serializable
data class SavedPage(val file: String? = null, val text: String? = null, val descramble: Descramble? = null)

@Serializable
data class SavedChapter(val pages: List<SavedPage> = emptyList(), val video: SavedVideo? = null)

// A saved episode: its video or playlist, its separate sound when it has one, and its subtitles, all as files in the folder of the episode.
@Serializable
data class SavedVideo(val file: String, val subtitles: List<SavedTrack> = emptyList(), val audio: String? = null)

@Serializable
data class SavedTrack(val file: String, val label: String, val language: String? = null)

// The pages of a chapter that is not whole yet: how many it has, and the ones that are there by their place. A chapter that stopped goes on from them.
@Serializable
data class KeptPages(val count: Int, val pages: Map<Int, KeptPage>)

@Serializable
data class KeptPage(val file: String, val bytes: Long)

private val Format = Json { ignoreUnknownKeys = true }

// Where saved chapters are kept: a folder for each title, and in it a folder for each chapter with its pictures and a list of its pages. A chapter is saved into a folder of its own first and moved to its place only when it is whole, so a save that stops never leaves half a chapter that looks saved.
// They may be in several folders for a while: new ones are saved into the first, and the others hold those that did not move there yet.
class DownloadFiles(
    private val databases: Path?,
    private val fs: FileSystem = PlaceFiles,
    private val isThere: () -> Boolean = { true },
    private val roots: () -> List<Path>,
) {
    // Whether the place new chapters are saved to is there now. It is not when its drive is out or the system took the folder back.
    val ready: Boolean get() = isThere()

    // How much room is left where new chapters are saved, or null when that is not known.
    fun free(): Long? = runCatching { freeAt(nearest(roots().first())) }.getOrNull()

    // The folder itself, or the closest one above it that is there, as the folder of a new profile is only made with its first chapter.
    private fun nearest(folder: Path): Path =
        generateSequence(folder) { it.parent }.firstOrNull { fs.exists(it) } ?: folder

    private fun folderIn(root: Path, titleId: Long, chapterId: Long): Path =
        root / titleId.toString() / chapterId.toString()

    private fun partIn(root: Path, titleId: Long, chapterId: Long): Path = root / titleId.toString() / "$chapterId.part"

    // The folder a chapter is saved in, wherever it is, or null when it is in none that is there.
    private fun savedIn(titleId: Long, chapterId: Long): Path? =
        roots().map { folderIn(it, titleId, chapterId) }.firstOrNull { fs.exists(it / Manifest) }

    // An empty folder to save a chapter into, with what a save that stopped left in it cleared.
    fun begin(titleId: Long, chapterId: Long): Path {
        if (!ready) throw IOException("The place downloads are kept in is not there")
        val all = roots()
        for (root in all) fs.deleteRecursively(partIn(root, titleId, chapterId))
        val part = partIn(all.first(), titleId, chapterId)
        SavingParts.add(part)
        fs.createDirectories(part)
        return part
    }

    // The folder to go on saving a chapter in, with the pages that are whole in it from before. It starts empty when there are none, or when the chapter has another number of pages now.
    fun resume(titleId: Long, chapterId: Long, count: Int): Pair<Path, Map<Int, KeptPage>> {
        if (!ready) throw IOException("The place downloads are kept in is not there")
        val all = roots()
        val part = partIn(all.first(), titleId, chapterId)
        val kept = keptIn(part, count)
        if (kept.isEmpty()) return begin(titleId, chapterId) to kept
        SavingParts.add(part)
        val names = kept.values.mapTo(HashSet()) { it.file }
        for (file in fs.list(part)) if (file.name !in names) fs.delete(file)
        for (root in all.drop(1)) fs.deleteRecursively(partIn(root, titleId, chapterId))
        return part to kept
    }

    // The pages written down for a chapter that stopped, those whose file is there in full.
    private fun keptIn(part: Path, count: Int): Map<Int, KeptPage> = runCatching {
        if (!fs.exists(part / Kept)) return emptyMap()
        val kept = Format.decodeFromString(KeptPages.serializer(), fs.read(part / Kept) { readUtf8() })
        if (kept.count != count) return emptyMap()
        kept.pages.filterValues { fs.metadataOrNull(part / it.file)?.size == it.bytes }
    }.getOrDefault(emptyMap())

    // Writes down which pages of a chapter are whole, so it can go on from them.
    fun keep(part: Path, pages: KeptPages) =
        fs.write(part / Kept) { writeUtf8(Format.encodeToString(KeptPages.serializer(), pages)) }

    // Clears what is there of chapters that are not in the queue any more, such as those of a title that was deleted.
    fun clearParts(queued: Set<Long>): Int = roots().sumOf { root ->
        fs.listOrNull(root).orEmpty().filter { it.name.toLongOrNull() != null }.sumOf { title ->
            val gone = fs.listOrNull(title).orEmpty().filter {
                it.name.endsWith(".part") && it.name.removeSuffix(".part").toLongOrNull() !in queued
            }
            for (part in gone) fs.deleteRecursively(part)
            title.name.toLongOrNull()?.let { clearEmpty(root, it) }
            gone.size
        }
    }

    fun write(folder: Path, name: String, bytes: ByteArray) = fs.write(folder / name) { write(bytes) }

    // Writes the list of pages and moves the chapter to its place. A chapter saved before is replaced.
    fun finish(titleId: Long, chapterId: Long, part: Path, chapter: SavedChapter) {
        fs.delete(part / Kept, mustExist = false)
        fs.write(part / Manifest) { writeUtf8(Format.encodeToString(SavedChapter.serializer(), chapter)) }
        for (root in roots()) fs.deleteRecursively(folderIn(root, titleId, chapterId))
        // The place may have changed while the chapter was saved, so it stays in the one it was begun in and moves on from there.
        fs.atomicMove(part, part.parent!! / chapterId.toString())
        SavingParts.remove(part)
    }

    // The chapter is not being saved any more, but what is there of it stays for the next try.
    fun stop(titleId: Long, chapterId: Long) = SavingParts.forget(titleId, chapterId)

    fun abandon(titleId: Long, chapterId: Long) {
        for (root in roots()) {
            val part = partIn(root, titleId, chapterId)
            quietly { fs.deleteRecursively(part) }
        }
        SavingParts.forget(titleId, chapterId)
    }

    // Gives a saved chapter to another chapter, also one of another title.
    fun move(fromTitle: Long, fromChapter: Long, toTitle: Long, toChapter: Long) {
        val from = savedIn(fromTitle, fromChapter) ?: return
        val root = from.parent!!.parent!!
        for (each in roots()) fs.deleteRecursively(folderIn(each, toTitle, toChapter))
        fs.createDirectories(root / toTitle.toString())
        fs.atomicMove(from, folderIn(root, toTitle, toChapter))
        clearEmpty(root, fromTitle)
    }

    fun delete(titleId: Long, chapterId: Long) {
        for (root in roots()) {
            fs.deleteRecursively(folderIn(root, titleId, chapterId))
            fs.deleteRecursively(partIn(root, titleId, chapterId))
            clearEmpty(root, titleId)
        }
    }

    // A title with nothing saved any more leaves no empty folder behind.
    private fun clearEmpty(root: Path, titleId: Long) {
        val title = root / titleId.toString()
        if (fs.exists(title) && fs.list(title).isEmpty()) fs.delete(title)
    }

    // The pages of a saved chapter in the shape a source gives them, with its pictures as addresses on the device, or null when it is not saved or its files are gone.
    fun read(titleId: Long, chapterId: Long): List<SourcePage>? {
        val folder = savedIn(titleId, chapterId) ?: return null
        val manifest = folder / Manifest
        val chapter =
            runCatching {
                Format.decodeFromString(
                    SavedChapter.serializer(),
                    fs.read(manifest) { readUtf8() },
                )
            }.getOrNull()
                ?: return null
        val there = fs.list(folder).mapTo(HashSet()) { it.name }
        if (chapter.pages.any { page -> page.file != null && page.file !in there }) return null
        return chapter.pages.mapIndexed { index, page ->
            SourcePage(
                index,
                imageUrl = page.file?.let {
                    localFileAddress((folder / it).toString())
                },
                text = page.text,
                descramble = page.descramble,
            )
        }
    }

    // The saved video of an episode, as a video the players open from the device, or null when it is not saved or its file is gone.
    fun readVideo(titleId: Long, chapterId: Long, quality: String, sound: String): SourceVideo? {
        val folder = savedIn(titleId, chapterId) ?: return null
        val manifest = folder / Manifest
        val video = runCatching { Format.decodeFromString(SavedChapter.serializer(), fs.read(manifest) { readUtf8() }) }
            .getOrNull()
            ?.video ?: return null
        if (!fs.exists(folder / video.file)) return null
        return SourceVideo(
            url = fileAddress((folder / video.file).toString()),
            quality = quality,
            subtitles = video.subtitles.map {
                SourceTrack(
                    fileAddress((folder / it.file).toString()),
                    it.label,
                    it.language,
                )
            },
            pairedAudio = video.audio?.let { SourceTrack(fileAddress((folder / it).toString()), sound) },
        )
    }

    // The folders of saved chapters on the device, by title and chapter, for clearing those the library no longer has.
    fun saved(): List<Pair<Long, Long>> = roots()
        .flatMap { fs.listOrNull(it).orEmpty() }
        .flatMap { title ->
            val titleId = title.name.toLongOrNull() ?: return@flatMap emptyList()
            fs.listOrNull(title).orEmpty().mapNotNull { chapter -> chapter.name.toLongOrNull()?.let { titleId to it } }
        }.distinct()

    // Takes back saved chapters that an older version left under the name the profile had before it was renamed. Only folders no profile uses any more are looked at, and only a chapter that is the same as the library remembers it is taken. Gives how many came back.
    fun takeBack(rows: List<DownloadEntity>): Int {
        val missing = rows.filter { savedIn(it.titleId, it.chapterId) == null }
        if (missing.isEmpty() || databases == null) return 0
        return roots().sumOf { root -> takeBackIn(root, databases, missing) }
    }

    private fun takeBackIn(root: Path, databases: Path, missing: List<DownloadEntity>): Int {
        val unused = fs.listOrNull(root.parent!!).orEmpty().filter {
            it != root && !fs.exists(databases / "${it.name}.db")
        }
        return missing.count { row ->
            val target = folderIn(root, row.titleId, row.chapterId)
            val found = unused
                .map { it / row.titleId.toString() / row.chapterId.toString() }
                .firstOrNull { same(it, row) }
            if (found != null) {
                fs.createDirectories(target.parent!!)
                fs.atomicMove(found, target)
            }
            found != null
        }
    }

    // Whether a folder holds the chapter of a row: as many pages with exactly as many bytes, or a video at least as big, which has its list of parts and its subtitles beside it.
    private fun same(folder: Path, row: DownloadEntity): Boolean = runCatching {
        val manifest = folder / Manifest
        if (row.bytes <= 0 || !fs.exists(manifest)) return false
        val chapter = Format.decodeFromString(SavedChapter.serializer(), fs.read(manifest) { readUtf8() })
        val size = fs.list(folder).filter { it != manifest }.sumOf { fs.metadata(it).size ?: 0 }
        if (chapter.video == null) {
            chapter.pages.size == row.pages && size == row.bytes
        } else {
            size in row.bytes..row.bytes + row.bytes / 20
        }
    }.getOrDefault(false)

    private companion object {
        const val Manifest = "pages.json"
        const val Kept = "kept.json"
    }
}

// The chapters being saved now, so moving the downloads leaves them alone.
internal object SavingParts {
    private val parts = MutableStateFlow(emptySet<Path>())

    fun add(part: Path) = parts.update { it + part }

    fun remove(part: Path) = parts.update { it - part }

    fun forget(titleId: Long, chapterId: Long) = parts.update { now ->
        now.filterNot { it.name == "$chapterId.part" && it.parent?.name == titleId.toString() }.toSet()
    }

    fun has(part: Path): Boolean = part in parts.value

    fun anyIn(homes: Pair<Path, Path>): Boolean =
        parts.value.any { isInside(it, homes.first) || isInside(it, homes.second) }
}

// The usual folder of saved chapters of a profile: beside its database, named after it, or in the temporary folder when there is no database file.
fun downloadFolder(databasePath: String): Path {
    if (databasePath.isBlank()) return FileSystem.SYSTEM_TEMPORARY_DIRECTORY / "sumizuri-downloads"
    val database = databasePath.toPath()
    val parent = database.parent ?: FileSystem.SYSTEM_TEMPORARY_DIRECTORY
    return parent / "downloads" / database.name.substringBeforeLast('.')
}
