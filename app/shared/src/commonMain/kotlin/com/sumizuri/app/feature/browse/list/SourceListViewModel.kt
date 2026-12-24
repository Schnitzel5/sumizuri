package com.sumizuri.app.feature.browse.list

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.sumizuri.app.data.model.Kind
import com.sumizuri.app.data.settings.SessionRepository
import com.sumizuri.app.data.settings.SettingKey
import com.sumizuri.app.data.settings.SettingsRepository
import com.sumizuri.app.data.sources.RepoRepository
import com.sumizuri.app.data.sources.SourceRepository
import com.sumizuri.app.data.sources.SourceUpdates
import com.sumizuri.app.feature.browse.source.TabLatest
import com.sumizuri.app.source.SourceManager
import com.sumizuri.app.source.repo.InstalledSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

// The row of shortcuts shows once there are this many sources, or as soon as one is pinned, and holds this many used lately.
private const val JumpFrom = 6
private const val RecentMax = 6

// What the person picked on the page.
private class Choices(val kind: Kind?, val grouping: SourceGrouping, val words: String, val toggled: Set<String>)

// Browse as a list of the sources. It asks no source for anything until one is opened.
internal class SourceListViewModel(
    sources: SourceRepository,
    repos: RepoRepository,
    private val session: SessionRepository,
    private val settings: SettingsRepository,
    private val updates: SourceUpdates,
    private val manager: SourceManager,
) : ViewModel() {
    private val kind = MutableStateFlow<Kind?>(null)
    private val words = MutableStateFlow("")
    private val toggled = settings.text(SettingKey.BrowseFolds).map {
        it.orEmpty().lines().filterTo(HashSet(), String::isNotEmpty)
    }
    private val choices =
        combine(kind, settings.text(SettingKey.BrowseGrouping), words, toggled) { kind, grouping, words, toggled ->
            Choices(kind, SourceGrouping.of(grouping), words, toggled)
        }
    private val marks = combine(session.browsePinned(), session.hiddenSources()) { pinned, hidden -> pinned to hidden }

    val state: StateFlow<SourceListState> =
        combine(
            sources.shown,
            repos.repos,
            choices,
            marks,
            updates.state,
        ) { all, repoList, choice, (pinned, away), pending ->
            val kinds = Kind.entries.filterTo(LinkedHashSet()) { kind -> all.any { it.kind == kind } }
            // A chosen kind with no source left shows every kind again.
            val shown = choice.kind?.takeIf { it in kinds }
            val words = choice.words
            val matching = all
                .filter { shown == null || it.kind == shown }
                .filter { words.isEmpty() || it.name.contains(words, true) || it.baseUrl.contains(words, true) }
                .sortedBy { it.name.lowercase() }
            val (on, off) = matching.partition { it.enabled }
            val (hidden, listed) = on.partition { it.id in away }
            SourceListState(
                loaded = true,
                kinds = kinds,
                kind = shown,
                grouping = choice.grouping,
                words = words,
                // Hidden starts folded and every other heading open, and what is looked for shows wherever it is.
                folded = when {
                    words.isNotEmpty() -> emptySet()
                    HiddenGroup in choice.toggled -> choice.toggled - HiddenGroup
                    else -> choice.toggled + HiddenGroup
                },
                jump = if (words.isEmpty()) jumpOf(listed, pinned) else emptyList(),
                pinned = pinned,
                groups = groupsOf(listed, choice.grouping, repoList),
                hidden = hidden,
                off = off,
                sourceCount = all.count { it.enabled },
                updateIds = pending.updates.mapTo(HashSet()) { it.installedId },
                updating = pending.busy.isNotEmpty(),
            )
        }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.Eagerly, SourceListState())

    init {
        viewModelScope.launch { manager.prepare() }
        viewModelScope.launch { kind.value = session.browseKind()?.takeIf { it >= 0 }?.let { Kind.fromCode(it) } }
    }

    private fun jumpOf(sources: List<InstalledSource>, pinned: Set<String>): List<InstalledSource> {
        val (held, rest) = sources.partition { it.id in pinned }
        if (sources.size < JumpFrom && held.isEmpty()) return emptyList()
        return held + rest.filter { it.lastUsedAt > 0 }.sortedByDescending { it.lastUsedAt }.take(RecentMax)
    }

    fun onKind(value: Kind?) {
        kind.value = value
        viewModelScope.launch { session.setBrowseKind(value?.code ?: -1) }
    }

    fun onGrouping(value: SourceGrouping) {
        viewModelScope.launch { settings.setText(SettingKey.BrowseGrouping, value.key) }
    }

    fun onWords(value: String) {
        words.value = value.trim()
    }

    // Folds the heading, or opens it again.
    fun onFold(key: String) {
        viewModelScope.launch {
            val now = toggled.first()
            settings.setText(SettingKey.BrowseFolds, (if (key in now) now - key else now + key).joinToString("\n"))
        }
    }

    // Opens a source on its newest titles, by keeping that list as the one looked at last.
    fun onLatest(source: InstalledSource, open: (InstalledSource) -> Unit) {
        viewModelScope.launch {
            session.setBrowseListing(TabLatest)
            open(source)
        }
    }

    fun onUpdateAll() {
        viewModelScope.launch { updates.updateAll() }
    }

    // Sends a source to Hidden, or brings it back.
    fun onHide(source: InstalledSource, hide: Boolean) {
        viewModelScope.launch {
            val now = session.hiddenSources().first()
            session.setHiddenSources(if (hide) now + source.id else now - source.id)
        }
    }
}
