package com.sumizuri.app.feature.language

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.sumizuri.app.data.language.AppPart
import com.sumizuri.app.data.language.LineHint
import com.sumizuri.app.data.model.library.searchText
import com.sumizuri.app.shared.resources.Res
import com.sumizuri.app.shared.resources.logs_area_all
import com.sumizuri.app.shared.resources.nav_browse
import com.sumizuri.app.shared.resources.nav_library
import com.sumizuri.app.shared.resources.nav_profile
import com.sumizuri.app.shared.resources.nav_sync
import com.sumizuri.app.shared.resources.nav_trackers
import com.sumizuri.app.shared.resources.settings_appearance
import com.sumizuri.app.shared.resources.settings_player
import com.sumizuri.app.shared.resources.settings_reading
import com.sumizuri.app.shared.resources.storage_part_downloads
import com.sumizuri.app.shared.resources.words_filter_all
import com.sumizuri.app.shared.resources.words_filter_changed
import com.sumizuri.app.shared.resources.words_filter_clash
import com.sumizuri.app.shared.resources.words_filter_look
import com.sumizuri.app.shared.resources.words_filter_mine
import com.sumizuri.app.shared.resources.words_filter_missing
import com.sumizuri.app.shared.resources.words_filter_page
import com.sumizuri.app.shared.resources.words_hint_ending
import com.sumizuri.app.shared.resources.words_hint_long
import com.sumizuri.app.shared.resources.words_hint_same
import com.sumizuri.app.shared.resources.words_hint_spaces
import com.sumizuri.app.shared.resources.words_hint_uneven
import com.sumizuri.app.shared.resources.words_order_letters
import com.sumizuri.app.shared.resources.words_order_long
import com.sumizuri.app.shared.resources.words_order_parts
import com.sumizuri.app.shared.resources.words_order_short
import com.sumizuri.app.shared.resources.words_part
import com.sumizuri.app.shared.resources.words_part_extensions
import com.sumizuri.app.shared.resources.words_part_keys
import com.sumizuri.app.shared.resources.words_part_moving
import com.sumizuri.app.shared.resources.words_part_setup
import com.sumizuri.app.shared.resources.words_part_shared
import com.sumizuri.app.shared.resources.words_part_system
import com.sumizuri.app.shared.resources.words_part_titles
import com.sumizuri.app.shared.resources.words_part_tv
import com.sumizuri.app.shared.resources.words_progress
import com.sumizuri.app.ui.kit.art.InkLinearProgressIndicator
import com.sumizuri.app.ui.kit.chips.ChipRow
import com.sumizuri.app.ui.kit.chips.ChoiceChip
import com.sumizuri.app.ui.kit.page.AppSheet
import com.sumizuri.app.ui.kit.setting.settingPlate
import com.sumizuri.app.ui.language.stringResource

// How the lines are ordered: by the parts of the app, by the English, or by length, as short lines are quick to do.
enum class LineOrder { Parts, Letters, Short, Long }

// What the list shows.
data class LineView(
    val filter: LineFilter = LineFilter.Missing,
    val part: AppPart? = null,
    val order: LineOrder = LineOrder.Parts,
    val query: String = "",
)

// Whether a line is one of those a filter is for.
internal fun TranslateLine.fits(filter: LineFilter, page: Set<String>): Boolean = when (filter) {
    LineFilter.Page -> key in page
    LineFilter.Clash -> clash
    LineFilter.Missing -> missing
    LineFilter.ToCheck -> toCheck
    LineFilter.Mine -> own != null
    LineFilter.Look -> hints.isNotEmpty()
    LineFilter.All -> true
}

// The lines a view leaves, with the ones just written still among them.
internal fun linesFor(
    lines: List<TranslateLine>,
    view: LineView,
    page: Set<String>,
    kept: Set<String>,
): List<TranslateLine> {
    val word = searchText(view.query.trim())
    val name = view.query.trim().lowercase()
    val left = lines.filter { line ->
        (line.fits(view.filter, page) || line.key in kept) &&
            (view.part == null || line.part == view.part) &&
            (
                word.isEmpty() || line.english.texts.any { word in searchText(it) } ||
                    line.shown
                        ?.texts
                        .orEmpty()
                        .any { word in searchText(it) } || name in line.key
                )
    }
    return when (view.order) {
        LineOrder.Parts -> left.sortedWith(compareBy({ it.part }, { it.key }))
        LineOrder.Letters -> left.sortedBy { it.english.shortText().lowercase() }
        LineOrder.Short -> left.sortedBy { it.english.shortText().length }
        LineOrder.Long -> left.sortedByDescending { it.english.shortText().length }
    }
}

@Composable
internal fun partName(part: AppPart?): String = stringResource(
    when (part) {
        null -> Res.string.logs_area_all
        AppPart.Library -> Res.string.nav_library
        AppPart.Titles -> Res.string.words_part_titles
        AppPart.Browse -> Res.string.nav_browse
        AppPart.Reader -> Res.string.settings_reading
        AppPart.Player -> Res.string.settings_player
        AppPart.Downloads -> Res.string.storage_part_downloads
        AppPart.Sync -> Res.string.nav_sync
        AppPart.Trackers -> Res.string.nav_trackers
        AppPart.Moving -> Res.string.words_part_moving
        AppPart.Profile -> Res.string.nav_profile
        AppPart.Look -> Res.string.settings_appearance
        AppPart.Keys -> Res.string.words_part_keys
        AppPart.Extensions -> Res.string.words_part_extensions
        AppPart.Tv -> Res.string.words_part_tv
        AppPart.Setup -> Res.string.words_part_setup
        AppPart.System -> Res.string.words_part_system
        AppPart.Shared -> Res.string.words_part_shared
    },
)

@Composable
internal fun orderName(order: LineOrder): String = stringResource(
    when (order) {
        LineOrder.Parts -> Res.string.words_order_parts
        LineOrder.Letters -> Res.string.words_order_letters
        LineOrder.Short -> Res.string.words_order_short
        LineOrder.Long -> Res.string.words_order_long
    },
)

@Composable
internal fun hintName(hint: LineHint): String = stringResource(
    when (hint) {
        LineHint.SameText -> Res.string.words_hint_same
        LineHint.Uneven -> Res.string.words_hint_uneven
        LineHint.Ending -> Res.string.words_hint_ending
        LineHint.Spaces -> Res.string.words_hint_spaces
        LineHint.Long -> Res.string.words_hint_long
    },
)

@Composable
internal fun Filters(
    lines: List<TranslateLine>,
    page: Set<String>,
    filter: LineFilter,
    onFilter: (LineFilter) -> Unit,
) {
    val counts = remember(lines, page) {
        LineFilter.entries.associateWith { each -> lines.count { it.fits(each, page) } }
    }
    ChipRow {
        for (each in LineFilter.entries) {
            val count = counts.getValue(each)
            // Filters with nothing in them are left out, but never the one in use.
            val always = each == LineFilter.Missing || each == LineFilter.All || each == filter
            if (count == 0 && !always) continue
            val label = when (each) {
                LineFilter.Page -> stringResource(Res.string.words_filter_page, count)
                LineFilter.Clash -> stringResource(Res.string.words_filter_clash, count)
                LineFilter.Missing -> stringResource(Res.string.words_filter_missing, count)
                LineFilter.ToCheck -> stringResource(Res.string.words_filter_changed, count)
                LineFilter.Mine -> stringResource(Res.string.words_filter_mine, count)
                LineFilter.Look -> stringResource(Res.string.words_filter_look, count)
                LineFilter.All -> stringResource(Res.string.words_filter_all)
            }
            ChoiceChip(label, each == filter, { onFilter(each) })
        }
    }
}

// The parts of the app with how far each is, to work on one of them.
@Composable
internal fun PartSheet(
    lines: List<TranslateLine>,
    chosen: AppPart?,
    onChoose: (AppPart?) -> Unit,
    onDismiss: () -> Unit,
) = AppSheet(onDismiss, spacing = 6.dp, title = stringResource(Res.string.words_part)) {
    val groups = remember(lines) { lines.groupBy { it.part } }
    PartRow(partName(null), lines, chosen == null) { onChoose(null) }
    for (part in AppPart.entries) {
        val own = groups[part] ?: continue
        PartRow(partName(part), own, chosen == part) { onChoose(part) }
    }
}

@Composable
private fun PartRow(name: String, lines: List<TranslateLine>, chosen: Boolean, onChoose: () -> Unit) {
    val done = lines.count { !it.missing }
    Column(
        Modifier
            .fillMaxWidth()
            .settingPlate()
            .clickable(onClick = onChoose)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                name,
                Modifier.weight(1f),
                style = MaterialTheme.typography.bodyLarge,
                color = if (chosen) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                stringResource(Res.string.words_progress, done, lines.size),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.outline,
            )
        }
        InkLinearProgressIndicator(
            progress = { if (lines.isEmpty()) 0f else done.toFloat() / lines.size },
            modifier = Modifier.fillMaxWidth().height(3.dp),
        )
    }
}
