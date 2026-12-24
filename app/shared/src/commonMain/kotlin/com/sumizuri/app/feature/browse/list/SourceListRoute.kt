package com.sumizuri.app.feature.browse.list

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.sumizuri.app.data.LocalAppContainer
import com.sumizuri.app.data.model.Kind
import com.sumizuri.app.feature.browse.extensions.rememberFolderMover
import com.sumizuri.app.feature.browse.manage.SourceCalls
import com.sumizuri.app.feature.browse.manage.SourceCare
import com.sumizuri.app.feature.browse.repo.RemoveSourceDialog
import com.sumizuri.app.source.repo.InstalledSource

@Composable
internal fun SourceListRoute(
    onOpenSource: (InstalledSource) -> Unit,
    onSearch: (String, Kind?) -> Unit,
    onManage: () -> Unit,
    onEditSource: (InstalledSource) -> Unit,
    onShowDiscovery: () -> Unit,
) {
    val container = LocalAppContainer.current
    val viewModel = viewModel {
        SourceListViewModel(
            container.sources,
            container.repos,
            container.session,
            container.settings,
            container.updates,
            container.manager,
        )
    }
    val care = viewModel { SourceCare(container.sources, container.manager, container.session, container.library) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val removing by care.removing.collectAsStateWithLifecycle()
    val moveToFolder = rememberFolderMover(container.session)
    val calls =
        remember(viewModel, care, onOpenSource, onSearch, onManage, onEditSource, onShowDiscovery, moveToFolder) {
            SourceListCalls(
                onKind = viewModel::onKind,
                onGrouping = viewModel::onGrouping,
                onWords = viewModel::onWords,
                onFold = viewModel::onFold,
                onUpdateAll = viewModel::onUpdateAll,
                onOpen = onOpenSource,
                onLatest = { viewModel.onLatest(it, onOpenSource) },
                onSearch = onSearch,
                onManage = onManage,
                onShowDiscovery = onShowDiscovery,
                source = SourceCalls(
                    care::onPin,
                    care::onEnabled,
                    onEditSource,
                    care::onRemove,
                    onHide = viewModel::onHide,
                    onMove = moveToFolder,
                ),
            )
        }
    SourceListScreen(state, calls)
    removing?.let { RemoveSourceDialog(it, care::onConfirmRemove, care::onCancelRemove) }
}
