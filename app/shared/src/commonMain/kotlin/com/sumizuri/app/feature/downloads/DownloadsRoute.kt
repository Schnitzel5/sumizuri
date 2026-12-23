package com.sumizuri.app.feature.downloads

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.FolderOff
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.SdCardAlert
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.WifiOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sumizuri.app.data.LocalAppContainer
import com.sumizuri.app.data.db.download.DownloadRow
import com.sumizuri.app.data.db.download.DownloadState
import com.sumizuri.app.data.db.download.status
import com.sumizuri.app.data.download.DownloadHold
import com.sumizuri.app.data.storage.places.PlaceKind
import com.sumizuri.app.feature.settings.data.rememberPlaceFacts
import com.sumizuri.app.shared.resources.Res
import com.sumizuri.app.shared.resources.download_clear_failed
import com.sumizuri.app.shared.resources.download_clear_queue
import com.sumizuri.app.shared.resources.download_counts
import com.sumizuri.app.shared.resources.download_empty
import com.sumizuri.app.shared.resources.download_failed_section
import com.sumizuri.app.shared.resources.download_hold_offline
import com.sumizuri.app.shared.resources.download_hold_space
import com.sumizuri.app.shared.resources.download_now_section
import com.sumizuri.app.shared.resources.download_pause
import com.sumizuri.app.shared.resources.download_paused_notice
import com.sumizuri.app.shared.resources.download_queue_section
import com.sumizuri.app.shared.resources.download_removed
import com.sumizuri.app.shared.resources.download_resume
import com.sumizuri.app.shared.resources.download_retry_all
import com.sumizuri.app.shared.resources.download_saved_section
import com.sumizuri.app.shared.resources.download_title
import com.sumizuri.app.shared.resources.download_wifi_waiting
import com.sumizuri.app.shared.resources.more
import com.sumizuri.app.shared.resources.place_downloads_missing
import com.sumizuri.app.shared.resources.settings_title
import com.sumizuri.app.shared.resources.storage_delete_action
import com.sumizuri.app.shared.resources.storage_delete_title
import com.sumizuri.app.shared.resources.storage_delete_title_message
import com.sumizuri.app.shared.resources.undo
import com.sumizuri.app.ui.kit.art.Notice
import com.sumizuri.app.ui.kit.card.AppSectionLabel
import com.sumizuri.app.ui.kit.dialog.ConfirmDialog
import com.sumizuri.app.ui.kit.menu.AppMenu
import com.sumizuri.app.ui.kit.menu.AppMenuItem
import com.sumizuri.app.ui.kit.page.HidingBarFrame
import com.sumizuri.app.ui.kit.page.LocalBottomClearance
import com.sumizuri.app.ui.kit.page.PageList
import com.sumizuri.app.ui.kit.page.PageTopBar
import com.sumizuri.app.ui.kit.page.ReadableColumn
import com.sumizuri.app.ui.text.byteSizeText
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource

// The chapters on their way to the device and those that are there: what is being saved now, the queue, what failed with why, and what is saved with how much room it takes, each by title. The queue can be paused, put in another order and cleared, and what is taken out of it can be brought back for a moment.
@Composable
fun DownloadsRoute(onBack: () -> Unit, onOpenPlaces: () -> Unit, onOpenTitle: (Long) -> Unit, onOptions: () -> Unit) {
    val downloads = LocalAppContainer.current.downloads
    // Asked for once, so drawing the page again does not start the query again.
    val loaded by remember(downloads) { downloads.observeAll() }.collectAsStateWithLifecycle(null)
    val rows = loaded.orEmpty()
    val paused by downloads.paused.collectAsStateWithLifecycle(false)
    val hold by downloads.hold.collectAsStateWithLifecycle()
    val retrying by downloads.retrying.collectAsStateWithLifecycle()
    // Looked at again now and then, so the note goes once the drive is back.
    val place = rememberPlaceFacts(PlaceKind.Downloads)
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val byState = remember(rows) { rows.groupBy { it.download.status } }
    val now = byState[DownloadState.Running].orEmpty()
    val queue = remember(byState) { downloadGroups(byState[DownloadState.Queued].orEmpty()) }
    val failed = remember(byState) { downloadGroups(byState[DownloadState.Failed].orEmpty()) }
    val saved = remember(byState) { downloadGroups(byState[DownloadState.Done].orEmpty()) }
    val active = now.size + queue.sumOf { it.rows.size }
    // The failed episode whose quality is being chosen, and the title whose saved chapters are about to go.
    var choosing by remember { mutableStateOf<Long?>(null) }
    var deleting by remember { mutableStateOf<DownloadGroup?>(null) }
    var open by remember { mutableStateOf(emptySet<String>()) }

    // Takes chapters out, and offers to bring back those that were not saved yet.
    fun remove(gone: List<DownloadRow>) {
        scope.launch {
            val back = downloads.remove(gone.map { it.download.chapterId })
            if (back.isEmpty()) return@launch
            snackbar.currentSnackbarData?.dismiss()
            val answer = snackbar.showSnackbar(getString(Res.string.download_removed), getString(Res.string.undo))
            if (answer == SnackbarResult.ActionPerformed) downloads.putBack(back)
        }
    }
    val calls = DownloadCalls(
        onOpenTitle = onOpenTitle,
        onNext = { picked -> scope.launch { downloads.saveNext(picked.map { it.download.chapterId }) } },
        onRetry = { picked ->
            scope.launch { downloads.queue(picked.first().download.titleId, picked.map { it.download.chapterId }) }
        },
        onChoose = { choosing = it.download.chapterId },
        onRemove = ::remove,
        onDelete = { deleting = it },
    )

    // One part of the page: its heading, and its titles, each of which opens to its chapters.
    fun LazyListScope.part(label: @Composable () -> String, groups: List<DownloadGroup>, state: DownloadState) {
        if (groups.isEmpty()) return
        item(key = "label $state") { AppSectionLabel(label(), Modifier.animateItem()) }
        for (group in groups) {
            val key = "$state ${group.titleId}"
            downloadGroup(key, group, state, key in open, retrying, calls) {
                open = if (key in open) open - key else open + key
            }
        }
    }
    Box(Modifier.fillMaxSize()) {
        ReadableColumn {
            HidingBarFrame(top = {
                PageTopBar(
                    stringResource(Res.string.download_title),
                    subtitle = stringResource(
                        Res.string.download_counts,
                        active,
                        saved.sumOf { it.rows.size },
                    ),
                    onBack = onBack,
                ) {
                    IconButton({ scope.launch { if (paused) downloads.resume() else downloads.pause() } }) {
                        Icon(
                            if (paused) Icons.Outlined.PlayArrow else Icons.Outlined.Pause,
                            stringResource(if (paused) Res.string.download_resume else Res.string.download_pause),
                        )
                    }
                    IconButton(onOptions) { Icon(Icons.Outlined.Tune, stringResource(Res.string.settings_title)) }
                    if (queue.isNotEmpty() || failed.isNotEmpty()) {
                        QueueMenu(
                            onRetry = if (failed.isEmpty()) null else ({ scope.launch { downloads.retryFailed() } }),
                            onClearFailed = { remove(failed.flatMap { it.rows }) }.takeIf { failed.isNotEmpty() },
                            onClearQueue = { remove(now + queue.flatMap { it.rows }) }.takeIf { queue.isNotEmpty() },
                        )
                    }
                }
            }) {
                PageList(Modifier.fillMaxSize(), gap = 0.dp) {
                    if (loaded != null && rows.isEmpty()) {
                        item(key = "empty") {
                            Text(
                                stringResource(Res.string.download_empty),
                                Modifier.padding(vertical = 24.dp),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.outline,
                            )
                        }
                    }
                    val missing = place?.there == false
                    val stopped = active > 0 && (paused || hold != null)
                    if (missing || stopped) {
                        item(key = "hold") {
                            HoldNotice(
                                if (missing) DownloadHold.Place else hold.takeUnless { paused },
                                onResume = { scope.launch { downloads.resume() } },
                                onOpenPlaces = onOpenPlaces,
                                Modifier.animateItem(),
                            )
                        }
                    }
                    if (now.isNotEmpty()) {
                        item(key = "label now") {
                            AppSectionLabel(stringResource(Res.string.download_now_section), Modifier.animateItem())
                        }
                        for (row in now) {
                            item(key = "now ${row.download.chapterId}") {
                                SavingCard(row, calls, Modifier.animateItem().padding(bottom = 8.dp))
                            }
                        }
                    }
                    part({ stringResource(Res.string.download_queue_section) }, queue, DownloadState.Queued)
                    part({ stringResource(Res.string.download_failed_section) }, failed, DownloadState.Failed)
                    part(
                        {
                            stringResource(Res.string.download_saved_section) + " · " +
                                byteSizeText(saved.sumOf { it.bytes })
                        },
                        saved,
                        DownloadState.Done,
                    )
                }
            }
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).padding(bottom = LocalBottomClearance.current))
    }
    choosing?.let { id -> EpisodeQualitySheet(listOf(id), { choosing = null }) }
    deleting?.let { group ->
        ConfirmDialog(
            stringResource(Res.string.storage_delete_title),
            stringResource(Res.string.storage_delete_title_message, group.name),
            stringResource(Res.string.storage_delete_action),
            onConfirm = {
                deleting = null
                remove(group.rows)
            },
            onDismiss = { deleting = null },
        )
    }
}

// What can be done with the whole queue at once: asking again for all that failed, and clearing what failed or waits.
@Composable
private fun QueueMenu(onRetry: (() -> Unit)?, onClearFailed: (() -> Unit)?, onClearQueue: (() -> Unit)?) {
    var menu by remember { mutableStateOf(false) }
    Box {
        IconButton({ menu = true }) { Icon(Icons.Outlined.MoreVert, stringResource(Res.string.more)) }
        AppMenu(menu, { menu = false }) {
            if (onRetry != null) {
                AppMenuItem(stringResource(Res.string.download_retry_all), Icons.Outlined.Refresh, {
                    menu = false
                    onRetry()
                })
            }
            if (onClearFailed != null) {
                AppMenuItem(stringResource(Res.string.download_clear_failed), Icons.Outlined.DeleteOutline, {
                    menu = false
                    onClearFailed()
                })
            }
            if (onClearQueue != null) {
                AppMenuItem(stringResource(Res.string.download_clear_queue), Icons.Outlined.DeleteSweep, {
                    menu = false
                    onClearQueue()
                }, danger = true)
            }
        }
    }
}

// Why nothing is being saved while chapters wait. A tap goes on when it was paused, and opens the places when the one for downloads is not there.
@Composable
private fun HoldNotice(hold: DownloadHold?, onResume: () -> Unit, onOpenPlaces: () -> Unit, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    val text = when (hold) {
        null -> Res.string.download_paused_notice
        DownloadHold.Offline -> Res.string.download_hold_offline
        DownloadHold.Wifi -> Res.string.download_wifi_waiting
        DownloadHold.Place -> Res.string.place_downloads_missing
        DownloadHold.Space -> Res.string.download_hold_space
    }
    val icon = when (hold) {
        null -> Icons.Outlined.PlayArrow
        DownloadHold.Offline -> Icons.Outlined.CloudOff
        DownloadHold.Wifi -> Icons.Outlined.WifiOff
        DownloadHold.Place -> Icons.Outlined.FolderOff
        DownloadHold.Space -> Icons.Outlined.SdCardAlert
    }
    val tapped = when (hold) {
        null -> Modifier.clickable(onClick = onResume)
        DownloadHold.Place, DownloadHold.Space -> Modifier.clickable(onClick = onOpenPlaces)
        else -> Modifier
    }
    if (hold == DownloadHold.Place || hold == DownloadHold.Space) {
        Notice(stringResource(text), modifier.then(tapped), icon, colors.error, colors.error.copy(alpha = 0.12f))
    } else {
        Notice(stringResource(text), modifier.then(tapped), icon)
    }
}
