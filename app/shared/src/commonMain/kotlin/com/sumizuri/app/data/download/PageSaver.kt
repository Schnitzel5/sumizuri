package com.sumizuri.app.data.download

import com.sumizuri.app.core.log.AppLog
import com.sumizuri.app.core.quietly
import com.sumizuri.app.data.db.AppDatabase
import com.sumizuri.app.data.db.download.DownloadEntity
import com.sumizuri.app.data.model.ChapterPlace
import com.sumizuri.app.data.text.nowMillis
import com.sumizuri.app.shared.resources.Res
import com.sumizuri.app.shared.resources.download_err_no_pages
import com.sumizuri.app.shared.resources.download_err_page
import com.sumizuri.app.source.Source
import com.sumizuri.app.source.SourceManager
import com.sumizuri.app.source.model.PictureHeaders
import com.sumizuri.app.source.model.SourceChapter
import com.sumizuri.app.source.model.SourcePage
import com.sumizuri.app.source.repo.InstalledSource
import com.sumizuri.app.source.repo.pictureHeaders
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okio.Path
import org.jetbrains.compose.resources.getString
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeSource

// How many times a page that fails is asked for again.
private const val PageTries = 3

// How often the list of the pages that are whole is written while a chapter is saved, so little is lost when the app is closed.
private const val KeepEveryMs = 2_000L

// Saves a chapter made of pictures or words, a few pages at once. The pages it has when it stops stay, and the next try goes on from them.
internal class PageSaver(
    private val db: AppDatabase,
    private val files: DownloadFiles,
    private val manager: SourceManager,
) {
    suspend fun save(
        item: DownloadEntity,
        place: ChapterPlace,
        installed: InstalledSource,
        source: Source,
        atOnce: Int,
    ) {
        val pages = source
            .pages(SourceChapter(url = place.url, title = ""))
            .orProblem()
            .sortedBy { it.index }
            .filter { it.imageUrl != null || !it.text.isNullOrBlank() }
        if (pages.isEmpty()) throw DownloadProblem(getString(Res.string.download_err_no_pages))
        val headers = pictureHeaders(installed, pages.firstNotNullOfOrNull { it.imageUrl })
        val (part, before) = withContext(Dispatchers.IO) { files.resume(place.titleId, place.id, pages.size) }
        val run = PageRun(item.chapterId, part, pages.size, before)
        run.tell()
        val atHome = manager.mayReachHome(installed.id)
        val gate = Semaphore(atOnce)
        try {
            coroutineScope {
                pages
                    .mapIndexedNotNull { index, page ->
                        val url = page.imageUrl ?: return@mapIndexedNotNull null
                        if (index in before) return@mapIndexedNotNull null
                        async {
                            gate.withPermit {
                                val bytes = fetch(url, headers + PictureHeaders.of(url), atHome)
                                val name = (index + 1).toString().padStart(4, '0') + "." + extensionOf(bytes)
                                withContext(Dispatchers.IO) { files.write(part, name, bytes) }
                                run.add(index, KeptPage(name, bytes.size.toLong()))
                            }
                        }
                    }.awaitAll()
            }
        } catch (error: Throwable) {
            withContext(NonCancellable) { run.keep() }
            throw error
        }
        val saved = pages.mapIndexed { index, page -> run.savedPage(index, page) }
        withContext(Dispatchers.IO) { files.finish(place.titleId, place.id, part, SavedChapter(saved)) }
        db.downloads().setDone(item.chapterId, pages.size, run.bytes, nowMillis())
        AppLog.info(
            "downloads",
            "saved ${place.titleName} ${place.number}, ${pages.size} pages, ${run.bytes / 1024} KB" +
                if (before.isEmpty()) "" else ", ${before.size} were there from before",
        )
    }

    // The pages of the chapter being saved that are whole, which finish on several threads and so are kept under a lock.
    private inner class PageRun(
        private val chapterId: Long,
        private val part: Path,
        private val count: Int,
        before: Map<Int, KeptPage>,
    ) {
        private val lock = Mutex()
        private val whole = HashMap(before)
        private var told = TimeSource.Monotonic.markNow()
        private var kept = told

        val bytes: Long get() = whole.values.sumOf { it.bytes }

        fun savedPage(index: Int, page: SourcePage): SavedPage =
            whole[index]?.let { SavedPage(file = it.file, descramble = page.descramble) } ?: SavedPage(text = page.text)

        suspend fun tell() = db.downloads().setProgress(chapterId, count, whole.size, bytes)

        suspend fun add(index: Int, page: KeptPage) = lock.withLock {
            whole[index] = page
            if (told.elapsedNow() >= ProgressEveryMs.milliseconds) {
                told = TimeSource.Monotonic.markNow()
                tell()
            }
            if (kept.elapsedNow() >= KeepEveryMs.milliseconds) {
                kept = TimeSource.Monotonic.markNow()
                write()
            }
        }

        // Writes down what is there as the chapter stops, and shows it.
        suspend fun keep() = lock.withLock {
            tell()
            write()
        }

        private suspend fun write() = withContext(Dispatchers.IO) {
            quietly { files.keep(part, KeptPages(count, whole.toMap())) }
        }
    }

    // A page, asked for again a few times, as a site may drop one now and then.
    private suspend fun fetch(url: String, headers: Map<String, String>, atHome: Boolean): ByteArray {
        var last: Throwable? = null
        repeat(PageTries) { attempt ->
            try {
                return manager.images.load(url, headers, atHome)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Throwable) {
                last = error
                delay((500L * (attempt + 1)).milliseconds)
            }
        }
        throw DownloadProblem(getString(Res.string.download_err_page, last?.message ?: url))
    }
}

// The kind of picture by its first bytes, for the name of its file.
internal fun extensionOf(bytes: ByteArray): String {
    fun at(index: Int) = bytes.getOrNull(index)?.toInt()?.and(0xFF) ?: -1
    fun text(from: Int, length: Int) = if (bytes.size >=
        from + length
    ) {
        bytes.decodeToString(from, from + length)
    } else {
        ""
    }
    return when {
        at(0) == 0xFF && at(1) == 0xD8 -> "jpg"
        at(0) == 0x89 && text(1, 3) == "PNG" -> "png"
        text(0, 4) == "GIF8" -> "gif"
        text(0, 4) == "RIFF" && text(8, 4) == "WEBP" -> "webp"
        text(4, 4) == "ftyp" && (text(8, 4) == "avif" || text(8, 4) == "avis") -> "avif"
        text(4, 4) == "ftyp" && text(8, 3) == "hei" -> "heic"
        text(0, 2) == "BM" -> "bmp"
        else -> "img"
    }
}
