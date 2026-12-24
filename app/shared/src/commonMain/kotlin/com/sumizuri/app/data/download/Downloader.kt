package com.sumizuri.app.data.download

import com.sumizuri.app.StartQuietMs
import com.sumizuri.app.core.log.AppLog
import com.sumizuri.app.core.quietly
import com.sumizuri.app.data.db.AppDatabase
import com.sumizuri.app.data.db.download.DownloadEntity
import com.sumizuri.app.data.db.download.DownloadRow
import com.sumizuri.app.data.db.download.DownloadState
import com.sumizuri.app.data.db.download.status
import com.sumizuri.app.data.library.LibraryRepository
import com.sumizuri.app.data.local.LocalSources
import com.sumizuri.app.data.model.ChapterPlace
import com.sumizuri.app.data.model.Kind
import com.sumizuri.app.data.settings.PlayerPrefsRepository
import com.sumizuri.app.data.settings.SettingKey
import com.sumizuri.app.data.settings.SettingsRepository
import com.sumizuri.app.data.sources.SourceRepository
import com.sumizuri.app.data.text.nowMillis
import com.sumizuri.app.data.work.BusyHandle
import com.sumizuri.app.data.work.BusyKind
import com.sumizuri.app.data.work.BusyWork
import com.sumizuri.app.shared.resources.Res
import com.sumizuri.app.shared.resources.download_err_kind
import com.sumizuri.app.shared.resources.download_save_failed
import com.sumizuri.app.shared.resources.download_saved_quality
import com.sumizuri.app.shared.resources.download_saved_sound
import com.sumizuri.app.source.SourceManager
import com.sumizuri.app.source.model.SourcePage
import com.sumizuri.app.source.model.SourceVideo
import com.sumizuri.app.ui.language.getString
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration.Companion.milliseconds

// How often the queue looks again whether what holds it is over, such as no connection.
private const val HoldCheckMs = 30_000L

// How long the queue rests after a fault of its own, so it never spins on it.
private const val FaultRestMs = 5_000L

// How long taking a chapter out waits for the saving of it to stop.
private const val StopMs = 5_000L

// Progress reaches the database at most this often, as each write redraws every page that shows it.
internal const val ProgressEveryMs = 500L

// Why a chapter could not be saved, in words for the page of downloads. One that lasts, such as a source that is not installed, is not tried again by itself.
class DownloadProblem(message: String, val challengeUrl: String? = null, val lasting: Boolean = false) :
    Exception(message)

// Whether the chapters of a title can be saved to the device. Files that are on the device already need no saving.
fun canBeSaved(kind: Kind, sourceId: String?): Boolean = !LocalSources.isLocal(sourceId)

// Saves chapters to the device so they can be read with no connection. Chapters wait in a queue, and a few are saved at a time, each from another source. The queue is kept in the database, so it goes on after the app is opened again.
class Downloader(
    private val db: AppDatabase,
    private val library: LibraryRepository,
    private val sources: SourceRepository,
    private val manager: SourceManager,
    private val settings: SettingsRepository,
    private val files: DownloadFiles,
    private val scope: CoroutineScope,
    playerPrefs: PlayerPrefsRepository,
) {
    private val wake = Channel<Unit>(Channel.CONFLATED)

    // A chapter being saved, and the source it comes from.
    private class Saving(val sourceId: String, val job: Job)

    private val running = MutableStateFlow<Map<Long, Saving>>(emptyMap())

    val paused: Flow<Boolean> = settings.flag(SettingKey.DownloadsPaused, false)

    private val prefs = settings.downloadPrefs()
    private val pages = PageSaver(db, files, manager)
    private val episodes = EpisodeSaver(db, files, playerPrefs, prefs)
    private val retries = DownloadRetries()

    // The chapters that failed and are tried again by themselves, with when.
    val retrying: StateFlow<Map<Long, Retry>> = retries.all

    // Why chapters wait although the queue is not paused, or null when nothing holds them.
    private val mutableHold = MutableStateFlow<DownloadHold?>(null)
    val hold: StateFlow<DownloadHold?> = mutableHold

    // How many chapters wait or are being saved.
    val active: Flow<Int> = db.downloads().observeActive()

    // How many chapters failed and are still on the page of downloads.
    val failed: Flow<Int> = db.downloads().observeFailed()

    // The titles with at least one saved chapter. The table changes often while a chapter is saved, and this set seldom does.
    val savedTitles: Flow<Set<Long>> = db
        .downloads()
        .observeSavedTitles()
        .map { it.toSet() }
        .distinctUntilChanged()

    fun observeAll(): Flow<List<DownloadRow>> = db.downloads().observeAll()

    // The downloads of a title by chapter, for the marks on its chapters.
    fun observeOf(titleId: Long): Flow<Map<Long, DownloadEntity>> =
        db.downloads().observeOf(titleId).map { rows -> rows.associateBy { it.chapterId } }

    // Starts the queue once the first screen of the app has loaded, putting back chapters that were being saved when the app closed and clearing folders the library no longer has.
    fun start() {
        scope.launch(Dispatchers.IO) {
            delay(StartQuietMs.milliseconds)
            db.downloads().requeueRunning()
            val back = files.takeBack(db.downloads().done())
            if (back > 0) AppLog.info(Tag, "took back $back saved chapters from before a rename")
            sweep()
            work()
        }
    }

    // Puts chapters of a title in the queue, in the order given. A chapter saved or waiting already is left as it is, and one that failed is asked for again. A wish says which video of an episode to save. Gives back the chapters that were not in the queue or saved before.
    suspend fun queue(titleId: Long, chapterIds: List<Long>, wish: EpisodeWish? = null): List<Long> {
        if (chapterIds.isEmpty()) return emptyList()
        val now = nowMillis()
        val known = db.downloads().getMany(chapterIds).mapTo(HashSet()) { it.chapterId }
        val fresh = chapterIds.filter { it !in known }
        db.downloads().insertAll(
            fresh.mapIndexed { index, id ->
                DownloadEntity(
                    id,
                    titleId,
                    DownloadState.Queued.code,
                    queuedAt = now + index,
                    wanted = wish?.text(),
                )
            },
        )
        if (wish != null) db.downloads().setWanted(chapterIds, wish.text())
        retries.forget(chapterIds)
        db.downloads().requeueFailed(chapterIds, now)
        wake.trySend(Unit)
        return fresh
    }

    // Takes chapters out of the queue and off the device, stopping those being saved. Gives back what was not saved yet, so it can be put back.
    suspend fun remove(chapterIds: List<Long>): List<DownloadEntity> {
        if (chapterIds.isEmpty()) return emptyList()
        val rows = db.downloads().getMany(chapterIds)
        db.downloads().deleteMany(chapterIds)
        retries.forget(chapterIds)
        val stopping = running.value.filterKeys { it in chapterIds }.values
        for (saving in stopping) saving.job.cancel()
        withTimeoutOrNull(StopMs.milliseconds) { for (saving in stopping) saving.job.join() }
        withContext(Dispatchers.IO) { for (row in rows) files.delete(row.titleId, row.chapterId) }
        wake.trySend(Unit)
        return rows.filter { it.status != DownloadState.Done }
    }

    // Puts chapters that were just taken out of the queue back where they were. What was there of them is gone, so they start over.
    suspend fun putBack(rows: List<DownloadEntity>) {
        val fresh = rows.map {
            val state = if (it.status == DownloadState.Failed) it.state else DownloadState.Queued.code
            it.copy(state = state, saved = 0, bytes = 0)
        }
        // A chapter that left the library meanwhile has nothing to come back to.
        for (row in fresh) quietly { db.downloads().insertAll(listOf(row)) }
        wake.trySend(Unit)
    }

    // Puts chapters that wait ahead of all others, in the order given.
    suspend fun saveNext(chapterIds: List<Long>) {
        val first = db.downloads().firstQueuedAt() ?: return
        chapterIds.forEachIndexed { index, id -> db.downloads().setQueuedAt(id, first - chapterIds.size + index) }
        wake.trySend(Unit)
    }

    // Asks again for every chapter that failed.
    suspend fun retryFailed() {
        retries.forgetAll()
        db.downloads().requeueFailed(nowMillis())
        wake.trySend(Unit)
    }

    // Stops saving, putting the chapters being saved back in the queue, until resumed. The choice is kept for the next time the app opens.
    suspend fun pause() {
        settings.setFlag(SettingKey.DownloadsPaused, true)
        for (saving in running.value.values) saving.job.cancel()
        wake.trySend(Unit)
    }

    suspend fun resume() {
        settings.setFlag(SettingKey.DownloadsPaused, false)
        wake.trySend(Unit)
    }

    // Looks at the queue again at once, such as after the choice of Wi-Fi only changed.
    fun nudge() {
        wake.trySend(Unit)
    }

    // The chapters of a title that are saved on the device.
    suspend fun savedIds(titleId: Long): Set<Long> = db
        .downloads()
        .observeOf(titleId)
        .first()
        .filter { it.status == DownloadState.Done }
        .mapTo(HashSet()) { it.chapterId }

    // The pages of a saved chapter, with its pictures as addresses on the device, or null when it is not saved.
    suspend fun savedPages(titleId: Long, chapterId: Long): List<SourcePage>? {
        if (db.downloads().get(chapterId)?.status != DownloadState.Done) return null
        return withContext(Dispatchers.IO) { files.read(titleId, chapterId) }
    }

    // The saved video of an episode, played from the device, or null when it is not saved.
    suspend fun savedVideo(titleId: Long, chapterId: Long): SourceVideo? {
        if (db.downloads().get(chapterId)?.status != DownloadState.Done) return null
        val quality = getString(Res.string.download_saved_quality)
        val sound = getString(Res.string.download_saved_sound)
        return withContext(Dispatchers.IO) { files.readVideo(titleId, chapterId, quality, sound) }
    }

    // While chapters are being saved the app stays awake in the background, with a notice of how many are done out of the ones in the queue. Its stop button pauses the queue.
    private var busy: BusyHandle? = null
    private var savedThisRun = 0
    private var leftInQueue = 0

    private fun idle() {
        busy?.end()
        busy = null
    }

    private suspend fun work() {
        while (true) {
            try {
                step()
            } catch (error: CancellationException) {
                throw error
            } catch (error: Throwable) {
                // One fault, such as a drive that answers badly, never ends the queue.
                AppLog.error(Tag, "the queue stumbled and goes on", error)
                delay(FaultRestMs.milliseconds)
            }
        }
    }

    // Starts the next chapter when there is one and room for it, or else waits until something changes. What was chosen is read from the database itself, as what the pages watch may still be a moment behind.
    private suspend fun step() {
        val chosen = settings.withPrefix(SettingKey.DownloadPrefix)
        val prefs = downloadPrefsOf(chosen)
        val saving = running.value
        if (chosen[SettingKey.DownloadsPaused].toBoolean()) {
            for (each in saving.values) each.job.cancel()
            mutableHold.value = null
            if (saving.isEmpty()) idle()
            wake.receive()
            return
        }
        if (!prefs.tryAgain) retries.forgetAll()
        val due = retries.takeDue(nowMillis())
        if (due.isNotEmpty()) db.downloads().requeueFailed(due, nowMillis())
        val next = if (saving.size < prefs.chaptersAtOnce) {
            db.downloads().nextQueued(saving.values.map { it.sourceId })
        } else {
            null
        }
        val held = if (next == null) null else downloadHold(files, prefs.wifiOnly)
        mutableHold.value = held
        leftInQueue = active.first()
        if (next != null && held == null) {
            begin(next, prefs)
            return
        }
        if (saving.isEmpty()) idle()
        val wait = listOfNotNull(HoldCheckMs.takeIf { held != null }, retries.nextIn(nowMillis())).minOrNull()
        if (wait == null) wake.receive() else withTimeoutOrNull(wait.milliseconds) { wake.receive() }
    }

    private suspend fun begin(item: DownloadEntity, prefs: DownloadPrefs) {
        val place = library.chapterPlace(item.chapterId)
        if (place == null) {
            db.downloads().deleteMany(listOf(item.chapterId))
            return
        }
        if (busy == null) {
            savedThisRun = 0
            busy =
                BusyWork.begin(
                    BusyKind.Downloads,
                    { savedThisRun to savedThisRun + leftInQueue },
                    { scope.launch { pause() } },
                )
        }
        db.downloads().setState(item.chapterId, DownloadState.Running.code)
        // Entered at once, so a chapter that is stopped right away still goes back to the queue.
        val job = scope.launch(Dispatchers.IO, CoroutineStart.UNDISPATCHED) { save(item, place, prefs) }
        running.update { it + (item.chapterId to Saving(place.sourceId, job)) }
        job.invokeOnCompletion {
            running.update { it - item.chapterId }
            wake.trySend(Unit)
        }
    }

    private suspend fun save(item: DownloadEntity, place: ChapterPlace, prefs: DownloadPrefs) {
        try {
            if (!canBeSaved(place.kind, place.sourceId)) {
                throw DownloadProblem(getString(Res.string.download_err_kind), lasting = true)
            }
            val installed = sources.toSaveFrom(place)
            val source = manager.opened(installed)
            if (place.kind == Kind.Anime) {
                episodes.save(item, place, source)
            } else {
                pages.save(item, place, installed, source, prefs.pagesAtOnce)
            }
            retries.forget(listOf(item.chapterId))
            savedThisRun++
            // Taken out just as it was done, so what was saved goes too.
            if (db.downloads().get(item.chapterId) == null) files.delete(place.titleId, place.id)
        } catch (error: CancellationException) {
            // Paused or taken out: a paused chapter waits again at the front.
            withContext(NonCancellable) { letGo(place, DownloadState.Queued) }
            throw error
        } catch (error: Throwable) {
            withContext(NonCancellable) {
                // A drive that was taken out or a lost connection is no fault of the chapter, so it waits for that to pass.
                val held = downloadHold(files, prefs.wifiOnly)
                if (held != null) {
                    AppLog.warn(Tag, "${place.titleName} ${place.number} waits, $held, ${error.message}")
                    letGo(place, DownloadState.Queued)
                    return@withContext
                }
                val message = error.message ?: getString(Res.string.download_save_failed)
                AppLog.warn(Tag, "could not save ${place.titleName} ${place.number}, $message")
                if (prefs.tryAgain &&
                    (error as? DownloadProblem)?.lasting != true
                ) {
                    retries.failed(place.id, nowMillis())
                }
                letGo(place, DownloadState.Failed, message)
            }
        }
    }

    // A chapter that stopped before it was whole. Its pages stay for the next try, but not a video, whose parts belong to an address that runs out, nor anything of a chapter that was taken out.
    private suspend fun letGo(place: ChapterPlace, state: DownloadState, message: String? = null) {
        val gone = db.downloads().get(place.id) == null
        if (gone ||
            place.kind == Kind.Anime
        ) {
            files.abandon(place.titleId, place.id)
        } else {
            files.stop(place.titleId, place.id)
        }
        if (gone) retries.forget(listOf(place.id)) else db.downloads().setState(place.id, state.code, message)
    }

    // Folders of chapters that are no longer saved or waiting, such as those of a title that was deleted, are cleared.
    private suspend fun sweep() {
        val kept = db.downloads().doneIds().toHashSet()
        val gone = files.saved().filter { (_, chapterId) -> chapterId !in kept }
        for ((titleId, chapterId) in gone) files.delete(titleId, chapterId)
        val parts = files.clearParts(db.downloads().openIds().toHashSet())
        if (gone.isNotEmpty() || parts > 0) {
            AppLog.info(Tag, "cleared ${gone.size} saved chapters and $parts halves the library no longer has")
        }
    }

    private companion object {
        const val Tag = "downloads"
    }
}
