package com.sumizuri.app.feature.browse.list

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.sumizuri.app.data.model.Kind
import com.sumizuri.app.feature.browse.discover.NoSources
import com.sumizuri.app.feature.browse.manage.SourceCalls
import com.sumizuri.app.feature.settings.system.AgeLimitButton
import com.sumizuri.app.shared.resources.Res
import com.sumizuri.app.shared.resources.browse_all
import com.sumizuri.app.shared.resources.browse_jump_back
import com.sumizuri.app.shared.resources.browse_look_to_discovery
import com.sumizuri.app.shared.resources.browse_manage
import com.sumizuri.app.shared.resources.browse_search_all_for
import com.sumizuri.app.shared.resources.browse_title
import com.sumizuri.app.shared.resources.browse_turned_off
import com.sumizuri.app.shared.resources.discover_hidden
import com.sumizuri.app.shared.resources.global_search_title
import com.sumizuri.app.shared.resources.local_on_device
import com.sumizuri.app.shared.resources.repos_by_hand
import com.sumizuri.app.shared.resources.repos_find_source
import com.sumizuri.app.shared.resources.repos_no_match
import com.sumizuri.app.shared.resources.sources_count
import com.sumizuri.app.source.repo.InstalledSource
import com.sumizuri.app.ui.kit.card.AppListRow
import com.sumizuri.app.ui.kit.card.SectionHead
import com.sumizuri.app.ui.kit.input.AppSearchBar
import com.sumizuri.app.ui.kit.page.HidingBarFrame
import com.sumizuri.app.ui.kit.page.PageGrid
import com.sumizuri.app.ui.kit.page.PageTopBar
import com.sumizuri.app.ui.kit.page.TileWidth
import com.sumizuri.app.ui.kit.page.fullSpan
import com.sumizuri.app.ui.kit.page.readableLine
import com.sumizuri.app.ui.text.languageName
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

// What the list of sources can ask for.
internal class SourceListCalls(
    val onKind: (Kind?) -> Unit,
    val onGrouping: (SourceGrouping) -> Unit,
    val onWords: (String) -> Unit,
    val onFold: (String) -> Unit,
    val onUpdateAll: () -> Unit,
    val onOpen: (InstalledSource) -> Unit,
    // Opens the source on its newest titles.
    val onLatest: (InstalledSource) -> Unit,
    // Searches every source for the words.
    val onSearch: (String, Kind?) -> Unit,
    val onManage: () -> Unit,
    val onShowDiscovery: () -> Unit,
    val source: SourceCalls,
)

// Browse as a list: a field that finds a source by its name or site, the kinds and the grouping, a notice of updates, a row of pinned and lately used sources, then each group as tiles with the hidden and the turned off ones at the end. A tap opens a source, and nothing is asked of any of them before that.
@Composable
internal fun SourceListScreen(state: SourceListState, calls: SourceListCalls) {
    if (!state.loaded || state.kinds.isEmpty()) {
        Column(Modifier.fillMaxSize()) {
            TopBar(state, calls)
            if (state.loaded) NoSources(calls.onManage, Modifier.padding(top = 8.dp))
        }
        return
    }
    // The field keeps its own words, so typing never waits for the list.
    var typed by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(typed) { calls.onWords(typed) }
    val words = state.words
    HidingBarFrame(top = { TopBar(state, calls) }) {
        PageGrid(gap = 8.dp, rowGap = 8.dp, columns = GridCells.Adaptive(TileWidth + 20.dp)) {
            readableLine("find") {
                AppSearchBar(typed, { typed = it }, stringResource(Res.string.repos_find_source))
            }
            // The words may be the name of a title and not of a source, so they can be sent on to every source.
            if (words.isNotEmpty()) {
                readableLine("everywhere") {
                    AppListRow(
                        stringResource(Res.string.browse_search_all_for, words),
                        leading = { Icon(Icons.Outlined.Search, null, tint = MaterialTheme.colorScheme.primary) },
                        onClick = { calls.onSearch(words, state.kind) },
                    )
                }
            }
            fullSpan("chips") { Box(Modifier.animateItem()) { ListChips(state, calls) } }
            if (state.updateIds.isNotEmpty() && words.isEmpty()) {
                readableLine("updates") {
                    UpdatesCard(state.updateIds.size, !state.updating, calls.onUpdateAll, calls.onManage)
                }
            }
            if (words.isNotEmpty() && state.empty) {
                readableLine("none") {
                    Text(
                        stringResource(Res.string.repos_no_match),
                        Modifier.padding(vertical = 16.dp),
                        color = MaterialTheme.colorScheme.outline,
                    )
                }
            }
            if (state.jump.isNotEmpty()) {
                fullSpan("jump") {
                    Column(Modifier.animateItem()) {
                        SectionHead(stringResource(Res.string.browse_jump_back))
                        JumpRow(state.jump, state.pinned, calls.onOpen)
                    }
                }
            }
            for (group in state.groups) {
                // A group that mixes languages says which one each source is in.
                val mixed = state.grouping != SourceGrouping.Language && group.sources.distinctBy { it.lang }.size > 1
                part(group.key, { groupTitle(group.name) }, group.sources, state, calls, mixed)
            }
            part(HiddenGroup, { stringResource(Res.string.discover_hidden) }, state.hidden, state, calls, false)
            part(OffGroup, { stringResource(Res.string.browse_turned_off) }, state.off, state, calls, false)
        }
    }
}

// A heading with its sources under it, unless it is folded. Each source is its own tile, so one that comes or goes makes the others slide.
private fun LazyGridScope.part(
    key: String,
    title: @Composable () -> String,
    sources: List<InstalledSource>,
    state: SourceListState,
    calls: SourceListCalls,
    showLanguage: Boolean,
) {
    if (sources.isEmpty()) return
    val folded = key in state.folded
    fullSpan("head:$key") { GroupHead(title(), sources.size, folded, { calls.onFold(key) }, Modifier.animateItem()) }
    if (folded) return
    items(sources, key = { "$key:${it.id}" }, contentType = { "tile" }) { source ->
        SourceTile(
            source,
            TileMarks(source.id in state.pinned, source.id in state.updateIds, key == HiddenGroup, showLanguage),
            calls,
            Modifier.animateItem(),
        )
    }
}

@Composable
private fun groupTitle(name: GroupName): String = when (name) {
    is GroupName.OfRepo -> name.name
    is GroupName.OfLanguage -> languageName(name.code)
    GroupName.ByHand -> stringResource(Res.string.repos_by_hand)
    GroupName.Device -> stringResource(Res.string.local_on_device)
    GroupName.All -> stringResource(Res.string.browse_all)
}

// The bar of the page: how many sources there are, and the ways to search them all, go to Discovery and manage them.
@Composable
private fun TopBar(state: SourceListState, calls: SourceListCalls) {
    val count = state.sourceCount
    PageTopBar(
        stringResource(Res.string.browse_title),
        subtitle = if (state.loaded) pluralStringResource(Res.plurals.sources_count, count, count) else null,
    ) {
        // Hides the sources and titles for adults, the same setting as on the page of the sources and in the library.
        AgeLimitButton()
        if (count > 0) {
            IconButton({ calls.onSearch("", state.kind) }) {
                Icon(Icons.Outlined.Search, stringResource(Res.string.global_search_title))
            }
        }
        IconButton(calls.onShowDiscovery) {
            Icon(Icons.Outlined.Explore, stringResource(Res.string.browse_look_to_discovery))
        }
        IconButton(calls.onManage) {
            BadgedBox(badge = { if (state.updateIds.isNotEmpty()) Badge() }) {
                Icon(Icons.Outlined.Extension, stringResource(Res.string.browse_manage))
            }
        }
    }
}
