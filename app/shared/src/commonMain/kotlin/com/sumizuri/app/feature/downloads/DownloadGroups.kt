package com.sumizuri.app.feature.downloads

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.VerticalAlignTop
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.sumizuri.app.data.db.download.DownloadRow
import com.sumizuri.app.data.db.download.DownloadState
import com.sumizuri.app.data.download.Retry
import com.sumizuri.app.shared.resources.Res
import com.sumizuri.app.shared.resources.chapters_count
import com.sumizuri.app.shared.resources.download_next
import com.sumizuri.app.shared.resources.download_open_title
import com.sumizuri.app.shared.resources.download_remove_queue
import com.sumizuri.app.shared.resources.more
import com.sumizuri.app.shared.resources.storage_delete_title
import com.sumizuri.app.shared.resources.try_again
import com.sumizuri.app.ui.kit.card.CardPlace
import com.sumizuri.app.ui.kit.card.cardRow
import com.sumizuri.app.ui.kit.card.cardRowShape
import com.sumizuri.app.ui.kit.menu.AppMenu
import com.sumizuri.app.ui.kit.menu.AppMenuItem
import com.sumizuri.app.ui.motion.AppMotion
import com.sumizuri.app.ui.motion.motionMs
import com.sumizuri.app.ui.text.byteSizeText
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

// The downloads of one title that are in the same state, in the order they stand.
internal class DownloadGroup(val titleId: Long, val rows: List<DownloadRow>) {
    val name: String get() = rows.first().titleName
    val bytes: Long = rows.sumOf { it.download.bytes }
}

// The rows by title, the titles in the order of their first row.
internal fun downloadGroups(rows: List<DownloadRow>): List<DownloadGroup> =
    rows.groupBy { it.download.titleId }.map { (id, own) -> DownloadGroup(id, own) }

internal class DownloadCalls(
    val onOpenTitle: (Long) -> Unit,
    val onNext: (List<DownloadRow>) -> Unit,
    val onRetry: (List<DownloadRow>) -> Unit,
    val onChoose: (DownloadRow) -> Unit,
    val onRemove: (List<DownloadRow>) -> Unit,
    val onDelete: (DownloadGroup) -> Unit,
)

// A title with its downloads as one card: a head that says how many there are, which opens to a row for each. Each row is an item of the list, so a title with hundreds of them stays light.
internal fun LazyListScope.downloadGroup(
    key: String,
    group: DownloadGroup,
    state: DownloadState,
    open: Boolean,
    retrying: Map<Long, Retry>,
    calls: DownloadCalls,
    onToggle: () -> Unit,
) {
    val single = group.rows.size == 1
    val count = if (open && !single) group.rows.size + 1 else 1
    item(key = key, contentType = "head") {
        val place = CardPlace(0, count)
        GroupHead(
            group,
            state,
            open,
            retrying,
            calls,
            onToggle,
            Modifier
                .animateItem()
                .padding(
                    bottom = if (count ==
                        1
                    ) {
                        8.dp
                    } else {
                        0.dp
                    },
                ).cardRow(place)
                .clip(cardRowShape(place)),
        )
    }
    if (count == 1) return
    group.rows.forEachIndexed { index, row ->
        item(key = "$key ${row.download.chapterId}", contentType = "row") {
            val place = CardPlace(index + 1, count)
            Row(
                Modifier
                    .animateItem()
                    .padding(
                        bottom = if (place.last) 8.dp else 0.dp,
                    ).cardRow(place)
                    .padding(start = 14.dp, top = 4.dp, bottom = 4.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f).padding(vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        rowName(row),
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    RowState(row, state, retrying[row.download.chapterId])
                }
                RowButtons(row, state, calls)
            }
        }
    }
}

// The head of a title: its cover and name, and what there is of it. One with a single chapter shows that chapter and its buttons instead of opening.
@Composable
private fun GroupHead(
    group: DownloadGroup,
    state: DownloadState,
    open: Boolean,
    retrying: Map<Long, Retry>,
    calls: DownloadCalls,
    onToggle: () -> Unit,
    modifier: Modifier,
) {
    val single = group.rows.singleOrNull()
    TitleRow(
        group.titleId,
        group.name,
        modifier.clickable(onClick = if (single == null) onToggle else ({ calls.onOpenTitle(group.titleId) })),
        buttons = {
            if (single != null) {
                RowButtons(single, state, calls)
            } else {
                val turn by animateFloatAsState(if (open) 180f else 0f, tween(motionMs(AppMotion.Fast)), label = "turn")
                Icon(
                    Icons.Outlined.ExpandMore,
                    null,
                    Modifier.rotate(turn),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                GroupMenu(group, state, calls)
            }
        },
    ) {
        if (single != null) {
            Text(
                rowName(single),
                style = MaterialTheme.typography.bodySmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            RowState(single, state, retrying[single.download.chapterId])
        } else {
            val count = pluralStringResource(Res.plurals.chapters_count, group.rows.size, group.rows.size)
            Quiet(if (state == DownloadState.Done) "$count · ${byteSizeText(group.bytes)}" else count)
            // Why the first of them failed, as the others mostly failed the same way.
            if (state == DownloadState.Failed &&
                !open
            ) {
                RowState(
                    group.rows.first(),
                    state,
                    retrying[
                        group.rows
                            .first()
                            .download.chapterId,
                    ],
                )
            }
        }
    }
}

// What can be done with all of a title at once.
@Composable
private fun GroupMenu(group: DownloadGroup, state: DownloadState, calls: DownloadCalls) {
    var menu by remember { mutableStateOf(false) }
    val pick: (() -> Unit) -> () -> Unit = { action ->
        {
            menu = false
            action()
        }
    }
    Box {
        IconButton({ menu = true }) {
            Icon(
                Icons.Outlined.MoreVert,
                stringResource(Res.string.more),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        AppMenu(menu, { menu = false }) {
            AppMenuItem(
                stringResource(Res.string.download_open_title),
                Icons.AutoMirrored.Outlined.MenuBook,
                pick {
                    calls.onOpenTitle(group.titleId)
                },
            )
            when (state) {
                DownloadState.Queued -> AppMenuItem(
                    stringResource(
                        Res.string.download_next,
                    ),
                    Icons.Outlined.VerticalAlignTop,
                    pick {
                        calls.onNext(group.rows)
                    },
                )

                DownloadState.Failed -> AppMenuItem(
                    stringResource(Res.string.try_again),
                    Icons.Outlined.Refresh,
                    pick {
                        calls.onRetry(group.rows)
                    },
                )

                else -> Unit
            }
            if (state == DownloadState.Done) {
                AppMenuItem(
                    stringResource(Res.string.storage_delete_title),
                    Icons.Outlined.DeleteOutline,
                    pick {
                        calls.onDelete(group)
                    },
                    danger = true,
                )
            } else {
                AppMenuItem(
                    stringResource(Res.string.download_remove_queue),
                    Icons.Outlined.Close,
                    pick {
                        calls.onRemove(group.rows)
                    },
                    danger = true,
                )
            }
        }
    }
}
