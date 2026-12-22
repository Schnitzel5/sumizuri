package com.sumizuri.app.data.settings

import com.sumizuri.app.data.db.AppDatabase
import com.sumizuri.app.data.db.setting.SettingEntity
import com.sumizuri.app.data.model.feed.FeedPrefs
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private const val KeepOlder = "keepOlder"

// Where the updates page keeps whether older new chapters stay on it, for the lists that go by it.
const val KeepOlderUpdatesKey = "updates.$KeepOlder"

// How a feed page is set, kept as a setting row for each choice under the name of the page, such as updates. A choice that was never made has its usual value.
class FeedPrefsRepository(private val db: AppDatabase, page: String) {
    private val prefix = "$page."

    val prefs: Flow<FeedPrefs> = db.settings().observeWithPrefix(prefix).distinctUntilChanged().map { rows ->
        val saved = SavedChoices(rows.associate { it.name.removePrefix(prefix) to it.value })
        val usual = FeedPrefs()
        FeedPrefs(
            style = saved.choice("style", usual.style),
            rowStyle = saved.choice("rowStyle", usual.rowStyle),
            swipeMarksRead = saved.flag("swipeMarksRead", usual.swipeMarksRead),
            upcomingSide = saved.choice("upcomingSide", usual.upcomingSide),
            keepOlder = saved.flag(KeepOlder, usual.keepOlder),
        )
    }

    // Applies a change to the choices as they are now, and saves what it made different.
    suspend fun update(change: (FeedPrefs) -> FeedPrefs) {
        val before = prefs.first()
        val after = change(before)
        if (after.style != before.style) put("style", after.style.name)
        if (after.rowStyle != before.rowStyle) put("rowStyle", after.rowStyle.name)
        if (after.swipeMarksRead != before.swipeMarksRead) put("swipeMarksRead", after.swipeMarksRead.toString())
        if (after.upcomingSide != before.upcomingSide) put("upcomingSide", after.upcomingSide.name)
        if (after.keepOlder != before.keepOlder) put(KeepOlder, after.keepOlder.toString())
    }

    private suspend fun put(name: String, value: String) = db.settings().put(SettingEntity(prefix + name, value))
}
