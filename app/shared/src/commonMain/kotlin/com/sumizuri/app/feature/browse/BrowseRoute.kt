package com.sumizuri.app.feature.browse

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.sumizuri.app.data.LocalAppContainer
import com.sumizuri.app.data.model.Kind
import com.sumizuri.app.feature.browse.discover.DiscoverRoute
import com.sumizuri.app.feature.browse.list.SourceListRoute
import com.sumizuri.app.navigation.AppLinks
import com.sumizuri.app.source.model.SourceEntry
import com.sumizuri.app.source.repo.InstalledSource

// The Browse tab, in the look the person chose.
@Composable
fun BrowseRoute(
    onOpenSource: (InstalledSource) -> Unit,
    onOpenEntry: (InstalledSource, SourceEntry) -> Unit,
    onSearch: (String, Kind?) -> Unit,
    onManage: () -> Unit,
    onEditSource: (InstalledSource) -> Unit,
    onOpenSaved: (Long) -> Unit,
) {
    val container = LocalAppContainer.current
    val choice = viewModel { BrowseLookViewModel(container.settings) }
    val look by choice.look.collectAsStateWithLifecycle()
    // A link that asks to add a repo opens the repos page, which takes the link from there.
    val linkedRepo by AppLinks.addRepo.collectAsStateWithLifecycle()
    LaunchedEffect(linkedRepo) { if (linkedRepo != null) onManage() }
    when (look) {
        null -> Unit

        BrowseLook.Discovery -> DiscoverRoute(
            onOpenSource,
            onOpenEntry,
            { kind -> onSearch("", kind) },
            onManage,
            onEditSource,
            onOpenSaved,
            onShowSources = { choice.onLook(BrowseLook.Sources) },
        )

        BrowseLook.Sources -> SourceListRoute(
            onOpenSource,
            onSearch,
            onManage,
            onEditSource,
            onShowDiscovery = { choice.onLook(BrowseLook.Discovery) },
        )
    }
}
