package com.sumizuri.app.data.library

import com.sumizuri.app.data.db.AppDatabase
import com.sumizuri.app.data.db.chapter.UpdateRow
import com.sumizuri.app.data.model.Kind
import com.sumizuri.app.data.settings.KeepOlderUpdatesKey
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map

// How many chapters the updates page lists when the older ones are not kept.
const val NewestUpdates = 200

// The new chapters that are not read, for the updates page and the number on its tab, which always go by the same chapters. All of them are kept until they are read or cleared, or only the newest when the person turned that off.
@OptIn(ExperimentalCoroutinesApi::class)
internal class NewChapters(private val db: AppDatabase, private val counts: UnreadCounts) {
    private val keepsOlder: Flow<Boolean> = db
        .settings()
        .observe(KeepOlderUpdatesKey)
        .map { it != "false" }
        .distinctUntilChanged()

    private val newest: Flow<List<UpdateRow>> get() = counts.shown(db.chapters().observeUnreadUpdates(NewestUpdates))

    val rows: Flow<List<UpdateRow>> = keepsOlder.flatMapLatest { all ->
        if (all) counts.shown(db.chapters().observeAllUnreadUpdates()) else newest
    }

    val count: Flow<Int> = keepsOlder.flatMapLatest { all ->
        if (all) counts.shownNumber(db.chapters().observeUnreadUpdateCount()) else newest.map { it.size }
    }

    // The number on a TV, which counts the new episodes of videos only.
    val videoCount: Flow<Int> = combine(
        counts.shownNumber(db.chapters().observeUnreadUpdateCountOfKind(Kind.Anime.code), Kind.Anime.code),
        keepsOlder,
    ) { count, all -> if (all) count else count.coerceAtMost(NewestUpdates) }
}
