package com.sumizuri.app.feature.library

import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import com.sumizuri.app.data.model.library.Category
import com.sumizuri.app.data.model.library.LibrarySection
import com.sumizuri.app.shared.resources.Res
import com.sumizuri.app.shared.resources.download_added
import com.sumizuri.app.shared.resources.download_added_none
import com.sumizuri.app.shared.resources.library_dropped
import com.sumizuri.app.shared.resources.library_dropped_before
import com.sumizuri.app.shared.resources.library_part_hidden
import com.sumizuri.app.shared.resources.undo
import com.sumizuri.app.ui.language.getString
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

// The things the library page does and then says at the bottom, with Undo to take them back.
internal class LibraryNotices(
    private val host: SnackbarHostState,
    private val scope: CoroutineScope,
    private val calls: LibraryCalls,
) {
    // Hides a part of the page. Undo brings it back with as many titles as it had.
    fun hide(section: LibrarySection, count: Int) {
        calls.onPrefs { it.withCount(section, 0) }
        scope.launch {
            say(getString(Res.string.library_part_hidden, getString(section.label))) {
                calls.onPrefs { it.withCount(section, count) }
            }
        }
    }

    // Saves the unread chapters of the picked titles and says how many were added.
    fun downloadUnread() {
        scope.launch {
            val added = calls.onDownloadUnread()
            if (added.isEmpty()) {
                say(getString(Res.string.download_added_none))
            } else {
                say(getString(Res.string.download_added, added.size)) { calls.onUndoDownload(added) }
            }
        }
    }

    // Puts titles on the shelf they were dropped on. Undo takes off only the ones that were not on it before.
    fun drop(titles: Set<Long>, shelf: Category) {
        scope.launch {
            val added = calls.onDropOnShelf(titles, shelf.id)
            if (added.isEmpty()) {
                say(getString(Res.string.library_dropped_before, shelf.name))
            } else {
                say(getString(Res.string.library_dropped, shelf.name)) { calls.onUndoDrop(added, shelf.id) }
            }
        }
    }

    // A line with Undo stays longer, and still leaves by itself.
    private suspend fun say(text: String, onUndo: (() -> Unit)? = null) {
        host.currentSnackbarData?.dismiss()
        val duration = if (onUndo == null) SnackbarDuration.Short else SnackbarDuration.Long
        val answer = host.showSnackbar(text, onUndo?.let { getString(Res.string.undo) }, duration = duration)
        if (answer == SnackbarResult.ActionPerformed) onUndo?.invoke()
    }
}
