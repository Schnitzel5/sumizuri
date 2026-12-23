package com.sumizuri.app.feature.downloads

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.VerticalAlignTop
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sumizuri.app.data.LocalAppContainer
import com.sumizuri.app.data.db.download.DownloadRow
import com.sumizuri.app.data.db.download.DownloadState
import com.sumizuri.app.data.db.download.progress
import com.sumizuri.app.data.download.EpisodeWish
import com.sumizuri.app.data.download.Retry
import com.sumizuri.app.data.model.Kind
import com.sumizuri.app.data.text.nowMillis
import com.sumizuri.app.shared.resources.Res
import com.sumizuri.app.shared.resources.download_cancel
import com.sumizuri.app.shared.resources.download_delete
import com.sumizuri.app.shared.resources.download_next
import com.sumizuri.app.shared.resources.download_page_of
import com.sumizuri.app.shared.resources.download_pages
import com.sumizuri.app.shared.resources.download_starting
import com.sumizuri.app.shared.resources.download_try_in
import com.sumizuri.app.shared.resources.download_waiting
import com.sumizuri.app.shared.resources.try_again
import com.sumizuri.app.ui.kit.art.InkLinearProgressIndicator
import com.sumizuri.app.ui.kit.card.AppCard
import com.sumizuri.app.ui.kit.cover.CoverArt
import com.sumizuri.app.ui.motion.AppMotion
import com.sumizuri.app.ui.motion.motionMs
import com.sumizuri.app.ui.text.byteSizeText
import com.sumizuri.app.ui.text.numberedUnit
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import kotlin.time.Duration.Companion.seconds

// The buttons of one chapter: ahead of the queue for one that waits, again for one that failed, and out for each. Holding the retry of an episode chooses its quality first.
@Composable
internal fun RowButtons(row: DownloadRow, state: DownloadState, calls: DownloadCalls) {
    val tint = MaterialTheme.colorScheme.onSurfaceVariant
    if (state == DownloadState.Queued) {
        IconButton({ calls.onNext(listOf(row)) }) {
            Icon(Icons.Outlined.VerticalAlignTop, stringResource(Res.string.download_next), tint = tint)
        }
    }
    if (state == DownloadState.Failed) {
        SaveButton(
            { calls.onRetry(listOf(row)) },
            if (row.kind ==
                Kind.Anime.code
            ) {
                ({ calls.onChoose(row) })
            } else {
                null
            },
            48.dp,
        ) {
            Icon(Icons.Outlined.Refresh, stringResource(Res.string.try_again), tint = tint)
        }
    }
    val waiting = state == DownloadState.Queued || state == DownloadState.Running
    IconButton({ calls.onRemove(listOf(row)) }) {
        Icon(
            if (waiting) Icons.Outlined.Close else Icons.Outlined.DeleteOutline,
            stringResource(if (waiting) Res.string.download_cancel else Res.string.download_delete),
            tint = tint,
        )
    }
}

// A chapter being saved: how far it is, with a bar that only moves along while that is not known, as for a video sent whole.
@Composable
internal fun SavingCard(row: DownloadRow, calls: DownloadCalls, modifier: Modifier) {
    val download = row.download
    AppCard(modifier.fillMaxWidth(), onClick = { calls.onOpenTitle(download.titleId) }) {
        TitleRow(
            download.titleId,
            row.titleName,
            Modifier,
            buttons = { RowButtons(row, DownloadState.Running, calls) },
        ) {
            Text(
                rowName(row),
                style = MaterialTheme.typography.bodySmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val bar = Modifier.padding(top = 6.dp, bottom = 2.dp).fillMaxWidth().height(4.dp)
            val counted = download.pages > 1
            if (counted) {
                val share by animateFloatAsState(download.progress, tween(motionMs(AppMotion.Medium)), label = "saved")
                InkLinearProgressIndicator(progress = { share }, modifier = bar)
            } else {
                InkLinearProgressIndicator(modifier = bar)
            }
            val size = byteSizeText(download.bytes).takeIf { download.bytes > 0 }
            val parts = stringResource(Res.string.download_page_of, download.saved, download.pages).takeIf { counted }
            Quiet(
                listOfNotNull(parts, size).joinToString(" · ").ifEmpty { stringResource(Res.string.download_starting) },
            )
        }
    }
}

// A row of a title: its cover, its name, the lines given and the buttons at the end.
@Composable
internal fun TitleRow(
    titleId: Long,
    name: String,
    modifier: Modifier,
    buttons: @Composable RowScope.() -> Unit,
    lines: @Composable ColumnScope.() -> Unit,
) {
    val library = LocalAppContainer.current.library
    val title by remember(library, titleId) { library.title(titleId) }.collectAsStateWithLifecycle(null)
    Row(
        modifier.fillMaxWidth().padding(start = 12.dp, top = 10.dp, bottom = 10.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(40.dp)) { title?.let { CoverArt(it, Modifier.width(40.dp), letterSize = 14) } }
        Column(Modifier.weight(1f).padding(start = 12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                name,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            lines()
        }
        buttons()
    }
}

// The line under a chapter that says how it stands.
@Composable
internal fun RowState(row: DownloadRow, state: DownloadState, retry: Retry?) {
    val download = row.download
    when (state) {
        DownloadState.Done -> {
            // An episode has no pages to count, so it says what it was saved in.
            val what =
                savedQualityText(download)
                    ?: pluralStringResource(Res.plurals.download_pages, download.pages, download.pages)
            Quiet("$what · ${byteSizeText(download.bytes)}")
        }

        DownloadState.Failed -> {
            Text(
                download.error.orEmpty(),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
            val at = retry?.at ?: return
            val minutes by produceState(minutesTo(at), at) {
                while (true) {
                    value = minutesTo(at)
                    delay(10.seconds)
                }
            }
            Quiet(stringResource(Res.string.download_try_in, minutes))
        }

        else -> {
            val picked = remember(download.wanted) { EpisodeWish.read(download.wanted)?.quality }
            // One that was stopped goes on from the pages it has.
            val there = stringResource(Res.string.download_page_of, download.saved, download.pages)
                .takeIf { download.saved > 0 && row.kind != Kind.Anime.code }
            Quiet(listOfNotNull(stringResource(Res.string.download_waiting), there, picked).joinToString(" · "))
        }
    }
}

private fun minutesTo(at: Long): Int = ((at - nowMillis()) / 60_000L + 1).toInt().coerceAtLeast(1)

@Composable
internal fun rowName(row: DownloadRow): String = row.chapterName?.takeIf { it.isNotBlank() }
    ?: numberedUnit(Kind.entries.firstOrNull { it.code == row.kind } ?: Kind.Manga, row.number)

@Composable
internal fun Quiet(text: String) = Text(
    text,
    style = MaterialTheme.typography.bodySmall,
    color = MaterialTheme.colorScheme.outline,
    maxLines = 1,
    overflow = TextOverflow.Ellipsis,
)
