package com.sumizuri.app.data.library

import androidx.room3.withWriteTransaction
import com.sumizuri.app.data.db.AppDatabase
import com.sumizuri.app.data.db.progress.ProgressEntity
import com.sumizuri.app.data.text.nowMillis

// Ids are sent to the database in parts, since a query takes only so many.
private const val BulkChunk = 500

// The marks a person puts on chapters: read, bookmarked, and taken off the updates page.
class ChapterMarks(private val db: AppDatabase) {
    suspend fun setBookmarked(chapterId: Long, bookmarked: Boolean) = db.chapters().setBookmarked(chapterId, bookmarked)

    suspend fun setBookmarkedMany(chapterIds: Collection<Long>, bookmarked: Boolean) =
        chapterIds.chunked(BulkChunk).forEach {
            db.chapters().setBookmarkedMany(it, bookmarked)
        }

    // Marks many chapters read or unread at once. One read already keeps the time it was read. Unread forgets the place in the chapter too.
    suspend fun setReadMany(titleId: Long, chapterIds: Collection<Long>, read: Boolean) {
        val now = nowMillis()
        for (part in chapterIds.chunked(BulkChunk)) {
            if (read) {
                val fresh = part - db.progress().readAmong(part).toSet()
                db.progress().putAll(
                    fresh.map { ProgressEntity(it, titleId, read = true, readAt = now, position = null) },
                )
            } else {
                db.progress().clearMany(part)
            }
        }
    }

    // Marks chapters of several titles as one change, so the library is worked out again once and not for each title.
    suspend fun setReadIn(titles: List<Pair<Long, Collection<Long>>>, read: Boolean) =
        db.withWriteTransaction { for ((id, chapters) in titles) setReadMany(id, chapters, read) }

    // Takes chapters off the updates page without reading them, or puts them back for the undo.
    suspend fun setUpdatesCleared(chapterIds: Collection<Long>, cleared: Boolean) {
        for (part in chapterIds.chunked(BulkChunk)) db.chapters().setUpdateCleared(part, cleared)
    }

    // Takes every new chapter off the updates page and gives back which ones, for the undo.
    suspend fun clearAllUpdates(): List<Long> = db.chapters().unreadUpdateIds().also { setUpdatesCleared(it, true) }

    suspend fun setRead(titleId: Long, chapterId: Long, read: Boolean) {
        if (read) {
            db.progress().put(ProgressEntity(chapterId, titleId, read = true, readAt = nowMillis(), position = null))
        } else {
            db.progress().clear(chapterId)
        }
    }
}
