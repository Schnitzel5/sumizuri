package com.sumizuri.app.feature.browse.list

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ViewList
import androidx.compose.material.icons.outlined.ArrowDropDown
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.Storefront
import androidx.compose.material.icons.outlined.SystemUpdateAlt
import androidx.compose.material.icons.outlined.Translate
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.sumizuri.app.data.local.LocalSources
import com.sumizuri.app.data.net.siteNameOf
import com.sumizuri.app.feature.browse.manage.PinBadge
import com.sumizuri.app.feature.browse.manage.SourceMenu
import com.sumizuri.app.feature.browse.manage.onRightClick
import com.sumizuri.app.shared.resources.Res
import com.sumizuri.app.shared.resources.browse_latest
import com.sumizuri.app.shared.resources.browse_section_hide
import com.sumizuri.app.shared.resources.browse_section_show
import com.sumizuri.app.shared.resources.browse_turn_on
import com.sumizuri.app.shared.resources.local_on_device
import com.sumizuri.app.shared.resources.more
import com.sumizuri.app.shared.resources.sources_count
import com.sumizuri.app.shared.resources.sources_update_all
import com.sumizuri.app.shared.resources.sources_updates_notice
import com.sumizuri.app.shared.resources.update
import com.sumizuri.app.source.repo.InstalledSource
import com.sumizuri.app.ui.kit.art.InkTextButton
import com.sumizuri.app.ui.kit.card.SectionHead
import com.sumizuri.app.ui.kit.card.softCard
import com.sumizuri.app.ui.kit.card.softPress
import com.sumizuri.app.ui.kit.chips.ChipRow
import com.sumizuri.app.ui.kit.chips.ChipSeparator
import com.sumizuri.app.ui.kit.chips.KindChips
import com.sumizuri.app.ui.kit.chips.SoftActionChip
import com.sumizuri.app.ui.kit.cover.SourceRing
import com.sumizuri.app.ui.kit.cover.shownName
import com.sumizuri.app.ui.kit.menu.AppMenu
import com.sumizuri.app.ui.kit.menu.AppMenuItem
import com.sumizuri.app.ui.kit.page.EdgeRow
import com.sumizuri.app.ui.motion.entrance
import com.sumizuri.app.ui.text.languageName
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

// A shortcut in the row of pinned and lately used sources is this wide.
private val JumpWidth = 76.dp

// What a tile says about its source besides its name.
internal data class TileMarks(val pinned: Boolean, val update: Boolean, val hidden: Boolean, val showLanguage: Boolean)

// One source: its icon, its name with a pin when it is pinned, its site or its language under it, and a menu, which a long press or a right click opens too. A source that is turned off is faded, and a tap turns it on.
@Composable
internal fun SourceTile(source: InstalledSource, marks: TileMarks, calls: SourceListCalls, modifier: Modifier) {
    var open by remember { mutableStateOf(false) }
    val scheme = MaterialTheme.colorScheme
    val off = !source.enabled
    Row(
        modifier
            .entrance()
            .alpha(if (off) 0.6f else 1f)
            .softPress(
                { if (off) calls.source.onEnabled(source, true) else calls.onOpen(source) },
                onLongClick = { open = true },
            ).onRightClick { open = true }
            .padding(start = 12.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SourceRing(source.iconUrl, source.id, size = 34.dp)
        Column(
            Modifier.weight(1f).padding(start = 12.dp),
            verticalArrangement = Arrangement.spacedBy(1.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    source.shownName(),
                    Modifier.weight(1f, fill = false),
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (marks.pinned) Icon(Icons.Outlined.PushPin, null, Modifier.size(14.dp), tint = scheme.primary)
                if (marks.update) UpdateMark()
            }
            val under = when {
                off -> stringResource(Res.string.browse_turn_on)

                LocalSources.isLocal(source.id) -> stringResource(Res.string.local_on_device)

                marks.showLanguage -> listOf(languageName(source.lang), siteNameOf(source.baseUrl))
                    .filter { it.isNotBlank() }
                    .joinToString(", ")

                else -> siteNameOf(source.baseUrl)
            }
            // A source with no site, such as one made by hand, keeps its name in the middle.
            if (under.isNotBlank()) {
                Text(
                    under,
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.outline,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        // The files on the device have no list of the newest.
        if (!off && !LocalSources.isLocal(source.id)) {
            InkTextButton({ calls.onLatest(source) }, contentPadding = PaddingValues(horizontal = 10.dp)) {
                Text(stringResource(Res.string.browse_latest))
            }
        }
        Box {
            IconButton({ open = true }) {
                Icon(Icons.Outlined.MoreVert, stringResource(Res.string.more), tint = scheme.outline)
            }
            SourceMenu(source, marks.pinned, open, { open = false }, calls.source, marks.hidden)
        }
    }
}

// The heading of a group with how many sources it holds. A tap anywhere on it folds the group or opens it again.
@Composable
internal fun GroupHead(title: String, count: Int, folded: Boolean, onFold: () -> Unit, modifier: Modifier) {
    val turn by animateFloatAsState(if (folded) -90f else 0f)
    SectionHead(
        title,
        // The words start at the edge of the page, so a highlight behind them would cut right against them.
        modifier.clickable(interactionSource = null, indication = null, onClick = onFold),
        note = pluralStringResource(Res.plurals.sources_count, count, count),
    ) {
        Icon(
            Icons.Outlined.KeyboardArrowDown,
            stringResource(if (folded) Res.string.browse_section_show else Res.string.browse_section_hide),
            Modifier.padding(end = 12.dp).size(22.dp).rotate(turn),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

// A small word on a tinted pill for a source with a newer version.
@Composable
private fun UpdateMark() {
    val color = MaterialTheme.colorScheme.primary
    Text(
        stringResource(Res.string.update),
        Modifier
            .background(color.copy(alpha = 0.16f), RoundedCornerShape(50))
            .padding(horizontal = 7.dp, vertical = 1.dp),
        style = MaterialTheme.typography.labelSmall,
        color = color,
        fontWeight = FontWeight.SemiBold,
        maxLines = 1,
    )
}

// The pinned sources, then the ones used lately, as icons with their names in one sideways row.
@Composable
internal fun JumpRow(sources: List<InstalledSource>, pinned: Set<String>, onOpen: (InstalledSource) -> Unit) {
    EdgeRow(rememberLazyListState(), 6.dp) {
        items(sources, key = { it.id }) { source ->
            Column(
                Modifier
                    .animateItem()
                    .width(JumpWidth)
                    .clip(RoundedCornerShape(16.dp))
                    .clickable { onOpen(source) }
                    .padding(vertical = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Box {
                    SourceRing(source.iconUrl, source.id)
                    if (source.id in pinned) PinBadge(Modifier.align(Alignment.TopEnd))
                }
                Text(
                    source.shownName(),
                    Modifier.padding(horizontal = 2.dp),
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

// The kinds as chips when there is more than one, then one chip that says how the sources are grouped and opens the choices.
@Composable
internal fun ListChips(state: SourceListState, calls: SourceListCalls) {
    ChipRow {
        if (state.kinds.size > 1) {
            KindChips(state.kind, state.kinds, calls.onKind)
            ChipSeparator()
        }
        GroupChip(state.grouping, calls.onGrouping)
    }
}

@Composable
private fun GroupChip(grouping: SourceGrouping, onGrouping: (SourceGrouping) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        SoftActionChip(
            onClick = { open = true },
            label = { Text(stringResource(grouping.label)) },
            leadingIcon = { Icon(groupingIcon(grouping), null, Modifier.size(18.dp)) },
            trailingIcon = { Icon(Icons.Outlined.ArrowDropDown, null, Modifier.size(18.dp)) },
        )
        AppMenu(open, { open = false }) {
            for (each in SourceGrouping.entries) {
                AppMenuItem(
                    text = { Text(stringResource(each.label)) },
                    leadingIcon = { Icon(groupingIcon(each), null, Modifier.size(20.dp)) },
                    trailingIcon = { if (each == grouping) Icon(Icons.Outlined.Check, null, Modifier.size(18.dp)) },
                    onClick = {
                        open = false
                        onGrouping(each)
                    },
                )
            }
        }
    }
}

private fun groupingIcon(grouping: SourceGrouping) = when (grouping) {
    SourceGrouping.Repo -> Icons.Outlined.Storefront
    SourceGrouping.Language -> Icons.Outlined.Translate
    SourceGrouping.None -> Icons.AutoMirrored.Outlined.ViewList
}

// How many sources have a newer version, with a button that updates them all here. A tap opens the page of the sources.
@Composable
internal fun UpdatesCard(count: Int, enabled: Boolean, onUpdateAll: () -> Unit, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .softCard()
            .clickable(onClick = onClick)
            .padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(Icons.Outlined.SystemUpdateAlt, null, tint = MaterialTheme.colorScheme.primary)
        Text(
            pluralStringResource(Res.plurals.sources_updates_notice, count, count),
            Modifier.weight(1f),
            style = MaterialTheme.typography.bodyLarge,
        )
        InkTextButton(onUpdateAll, enabled = enabled) { Text(stringResource(Res.string.sources_update_all)) }
    }
}
