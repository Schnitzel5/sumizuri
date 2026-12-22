package com.sumizuri.app.feature.reader

import com.sumizuri.app.data.download.AutoDownloads
import com.sumizuri.app.data.library.LibraryRepository
import com.sumizuri.app.data.model.ChapterPlace
import com.sumizuri.app.data.text.nowMillis
import com.sumizuri.app.feature.reader.view.ReaderSpot
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.milliseconds

// A place this close to the end counts as finished when only the page is known, so opening the chapter again starts from the top.
private const val FinishedAt = 0.99

// The place in a chapter is saved at most this often while reading, and at once when a chapter is finished or the reader is left. Every save makes the lists that watch reading work themselves out again, which can hitch the page while it scrolls.
private const val SaveEveryMs = 5_000L

// What comes on the screen this soon after a jump came there by the jump and not by reading.
private const val JumpMs = 500L

// Keeps where the reader is in each chapter of one visit, and says which chapters were read. The place is the page in view and how far into it. A chapter counts as read once as much of it was seen as the person chose, and pages a jump went over or landed on do not count until the reading goes on past them. A chapter seen to its end forgets its place, so it starts from the top the next time.
internal class PlaceKeeper(
    private val library: LibraryRepository,
    private val auto: AutoDownloads,
    private val scope: CoroutineScope,
) {
    private class Pending(val titleId: Long, val chapterId: Long, val position: Double, val part: Double?)

    private val kept = mutableMapOf<Long, Pair<Int, Float>>()
    private val counted = mutableSetOf<Long>()
    private val ended = mutableSetOf<Long>()
    private var pending: Pending? = null
    private var saveJob: Job? = null

    // The saves are written one after another in the order they were made, so an older place never lands on a newer one.
    private val writes = Mutex()

    private var jumpedAt = 0L

    // Where the last jump landed, until the reading goes on past it.
    private var landed: ReaderSpot? = null

    // Forgets the last visit.
    fun start() {
        flush()
        kept.clear()
        counted.clear()
        ended.clear()
        landed = null
        jumpedAt = 0
    }

    fun onJump() {
        landed = null
        jumpedAt = nowMillis()
    }

    fun onSpot(titleId: Long, segments: List<ReaderSegment>, spot: ReaderSpot, countsAt: Int) {
        // One chapter on the screen, as in the turned pages, counts its pages the way the viewer does. A scroll over several chapters knows each chapter's own count.
        val many = segments.size > 1
        fun segmentOf(page: Int) = if (many) segments.at(page) else segments.firstOrNull()
        fun countOf(segment: ReaderSegment) = if (many) segment.count else spot.count
        fun localOf(page: Int, segment: ReaderSegment) = if (many) page - segment.start else page

        val furthest = segmentOf(spot.reached) ?: return
        val reading = readOnto(spot)
        val seenPages = localOf(spot.reached, furthest) + spot.seen
        val atEnd = seenPages >= countOf(furthest)
        if (reading && countOf(furthest) > 0) {
            // A fast scroll can pass the end of a chapter between two looks, so the ones before are done as well.
            for (before in segments) {
                if (before.start >= furthest.start) break
                if (before.chapterId in kept) finish(titleId, before.chapterId)
            }
            if (atEnd) {
                finish(titleId, furthest.chapterId)
            } else if (seenPages * 100 >= countsAt * countOf(furthest)) {
                count(titleId, furthest.chapterId)
            }
        }

        val segment = segmentOf(spot.page) ?: return
        val count = countOf(segment)
        val here = localOf(spot.page, segment) to spot.part
        if (count == 0 || segment.chapterId in ended || kept[segment.chapterId] == here) return
        kept[segment.chapterId] = here
        val position = if (count == 1) 1.0 else (here.first.toDouble() / (count - 1)).coerceIn(0.0, 1.0)
        // A place in another chapter saves the one before at once.
        if (pending?.chapterId != segment.chapterId) flush()
        // The end that a jump landed on is no place to come back to.
        val part = if (atEnd && furthest === segment) null else here.second.toDouble()
        pending = Pending(titleId, segment.chapterId, position, part)
        if (saveJob?.isActive != true) {
            saveJob = scope.launch {
                delay(SaveEveryMs.milliseconds)
                saveJob = null
                flush()
            }
        }
    }

    // Saves the place that waits, at once.
    fun flush() {
        val save = pending ?: return
        pending = null
        saveJob?.cancel()
        saveJob = null
        write { library.saveProgress(save.titleId, save.chapterId, save.position, finished = false, part = save.part) }
    }

    // Whether the reader came to this place by reading. The place a jump landed on is not, and neither is a page that only slid into view there once the pictures around it were known. Going back from it forgets the jump.
    private fun readOnto(spot: ReaderSpot): Boolean {
        if (nowMillis() - jumpedAt < JumpMs) landed = spot
        val from = landed ?: return true
        val moved = compareValuesBy(spot, from, { it.page }, { it.part })
        val further = compareValuesBy(spot, from, { it.reached }, { it.seen })
        if (moved > 0 && (further > 0 || spot.page > from.page)) landed = null
        if (moved < 0) landed = null
        return landed == null && moved >= 0
    }

    // The chapter counts as read and keeps its place, since there is more of it to read.
    private fun count(titleId: Long, chapterId: Long) {
        if (!counted.add(chapterId)) return
        write {
            library.countRead(titleId, chapterId)
            auto.onFinished(titleId, chapterId)
        }
    }

    private fun finish(titleId: Long, chapterId: Long) {
        if (!ended.add(chapterId)) return
        if (pending?.chapterId == chapterId) pending = null
        val first = counted.add(chapterId)
        write {
            library.saveProgress(titleId, chapterId, position = null, finished = true)
            if (first) auto.onFinished(titleId, chapterId)
        }
    }

    private fun write(save: suspend () -> Unit) {
        scope.launch { writes.withLock { save() } }
    }
}

// The page to open a chapter of this many pages at, and how far into it. A chapter that was read before the place in a page was kept starts from the top, since its old place is only where it was finished.
internal fun ChapterPlace.startIn(pages: Int): Pair<Int, Float> {
    val into = part
    val saved = when {
        into != null -> position
        read -> null
        else -> position?.takeIf { it < FinishedAt }
    } ?: return 0 to 0f
    return (saved * (pages - 1)).roundToInt() to (into ?: 0.0).toFloat()
}
