package com.sumizuri.app.data.library

import com.sumizuri.app.core.quietly
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okio.FileSystem
import okio.Path

// The most room the pictures of the title pages of one profile may take, beside its covers.
private const val MostBytes = 256L * 1024 * 1024

// The pictures the page of one title showed: of its episodes by the key of the episode, of its seasons by the key of the season, of its people, and the ones its source gives with the chapters.
@Serializable
data class TitleNote(
    val sourceId: String = "",
    val episodes: Map<String, EpisodeStill> = emptyMap(),
    val seasons: Map<String, String> = emptyMap(),
    val people: List<String> = emptyList(),
    val others: List<String> = emptyList(),
)

// The pictures of the pages of the titles in the library, kept beside the covers so a page looks the same with no connection. A note for each title says which pictures it showed, since most of them are looked up on other sites and their addresses are saved nowhere else.
class TitlePictures(
    private val folder: Path,
    private val fs: FileSystem = FileSystem.SYSTEM,
    private val on: suspend () -> Boolean,
) {
    val kept = KeptCovers(folder / "kept", fs, MostBytes)
    private val notes = folder / "notes"
    private val lock = Mutex()

    // What is noted of a title, which is empty for one whose page was never open.
    suspend fun of(titleId: Long): TitleNote = locked { read(fileOf(titleId)) }

    suspend fun note(titleId: Long, change: (TitleNote) -> TitleNote) {
        if (!on()) return
        locked {
            val before = read(fileOf(titleId))
            val now = change(before)
            if (now != before) quietly { write(fileOf(titleId), now) }
        }
    }

    // The notes of the titles still in the library. The others are let go of.
    suspend fun ofLibrary(ids: Collection<Long>): List<TitleNote> = locked {
        val wanted = ids.mapTo(HashSet()) { fileOf(it).name }
        val (stay, gone) = fs.listOrNull(notes).orEmpty().partition { it.name in wanted }
        for (file in gone) quietly { fs.delete(file) }
        stay.map(::read)
    }

    suspend fun clear() = locked { fs.deleteRecursively(folder) }

    private suspend fun <T> locked(block: () -> T): T = withContext(Dispatchers.IO) { lock.withLock { block() } }

    private fun read(file: Path): TitleNote {
        if (!fs.exists(file)) return TitleNote()
        return runCatching { Json.decodeFromString<TitleNote>(fs.read(file) { readUtf8() }) }.getOrDefault(TitleNote())
    }

    private fun write(file: Path, note: TitleNote) {
        fs.createDirectories(notes)
        val part = notes / "${file.name}.part"
        fs.write(part) { writeUtf8(Json.encodeToString(note)) }
        fs.atomicMove(part, file)
    }

    private fun fileOf(titleId: Long): Path = notes / "$titleId.json"
}

// The folder of the pictures of the title pages, inside the one of the chosen covers, so it goes wherever the profile goes.
fun titlePictureFolder(databasePath: String): Path = coverFolder(databasePath) / "pages"
