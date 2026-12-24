package com.sumizuri.app.feature.library.top

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Label
import androidx.compose.material.icons.automirrored.outlined.PlaylistAdd
import androidx.compose.material.icons.outlined.DoneAll
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.PlaylistRemove
import androidx.compose.material.icons.outlined.RemoveDone
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sumizuri.app.data.download.Online
import com.sumizuri.app.data.model.Kind
import com.sumizuri.app.feature.library.LibraryPickCalls
import com.sumizuri.app.shared.resources.Res
import com.sumizuri.app.shared.resources.download_unread
import com.sumizuri.app.shared.resources.library_shelves
import com.sumizuri.app.shared.resources.list_add_to
import com.sumizuri.app.shared.resources.pick_favorite
import com.sumizuri.app.shared.resources.pick_migrate
import com.sumizuri.app.shared.resources.pick_read
import com.sumizuri.app.shared.resources.pick_unfavorite
import com.sumizuri.app.shared.resources.pick_unread
import com.sumizuri.app.shared.resources.remove
import com.sumizuri.app.shared.resources.title_action_move
import com.sumizuri.app.ui.kit.dock.DockAction
import com.sumizuri.app.ui.kit.dock.PickDock
import com.sumizuri.app.ui.language.stringResource
import com.sumizuri.app.ui.text.forKind

// The dock of the picked titles: how many with the ways to pick all, flip and stop, and what can be done to them. Moving to another source is done for one title in a page of its own, and for several in the page for moving many. The kind is the one all of them are of, if any. The favorite action is null when favorites are off, and otherwise says whether it adds or takes off.
@Composable
internal fun LibraryPickBottom(
    count: Int,
    total: Int,
    kind: Kind?,
    favorite: Boolean?,
    calls: LibraryPickCalls,
    modifier: Modifier = Modifier,
) {
    val online by Online.state.collectAsStateWithLifecycle()
    PickDock(count, count == total, calls.onSelectAll, calls.onClose, modifier, onInvert = calls.onInvert, perRow = 4) {
        DockAction(Icons.Outlined.DoneAll, stringResource(Res.string.pick_read.forKind(kind)), false, {
            calls.onMarkRead(true)
        })
        DockAction(
            Icons.Outlined.RemoveDone,
            stringResource(Res.string.pick_unread.forKind(kind)),
            false,
            { calls.onMarkRead(false) },
        )
        if (favorite != null) {
            DockAction(
                if (favorite) Icons.Outlined.StarBorder else Icons.Outlined.Star,
                stringResource(if (favorite) Res.string.pick_favorite else Res.string.pick_unfavorite),
                false,
                { calls.onFavorite(favorite) },
            )
        }
        DockAction(
            Icons.Outlined.Download,
            stringResource(Res.string.download_unread.forKind(kind)),
            false,
            calls.onDownloadUnread,
            lines = 2,
        )
        DockAction(
            Icons.AutoMirrored.Outlined.Label,
            stringResource(Res.string.library_shelves),
            false,
            calls.onShelves,
        )
        DockAction(
            Icons.AutoMirrored.Outlined.PlaylistAdd,
            stringResource(Res.string.list_add_to),
            false,
            calls.onLists,
        )
        // Moving a title asks its new source, which needs a connection.
        if (online && count == 1) {
            DockAction(Icons.Outlined.SwapHoriz, stringResource(Res.string.title_action_move), false, calls.onMove)
        } else if (online) {
            DockAction(Icons.Outlined.SwapHoriz, stringResource(Res.string.pick_migrate), false, calls.onMigrate)
        }
        DockAction(Icons.Outlined.PlaylistRemove, stringResource(Res.string.remove), false, calls.onRemove)
    }
}
