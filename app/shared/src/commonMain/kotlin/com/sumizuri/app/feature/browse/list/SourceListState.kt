package com.sumizuri.app.feature.browse.list

import com.sumizuri.app.data.local.LocalSources
import com.sumizuri.app.data.model.Kind
import com.sumizuri.app.data.model.Repo
import com.sumizuri.app.shared.resources.Res
import com.sumizuri.app.shared.resources.browse_by_language
import com.sumizuri.app.shared.resources.browse_by_repo
import com.sumizuri.app.shared.resources.browse_no_groups
import com.sumizuri.app.source.repo.InstalledSource
import org.jetbrains.compose.resources.StringResource

// How the sources are put under headings: by the repo they came from, by language, or all under one.
internal enum class SourceGrouping(val key: String, val label: StringResource) {
    Repo("repo", Res.string.browse_by_repo),
    Language("language", Res.string.browse_by_language),
    None("none", Res.string.browse_no_groups),
    ;

    companion object {
        fun of(key: String?): SourceGrouping = entries.firstOrNull { it.key == key } ?: Repo
    }
}

// What a heading of the sources names.
internal sealed interface GroupName {
    data class OfRepo(val name: String) : GroupName

    data class OfLanguage(val code: String) : GroupName

    // Added from a file or written in the app, so no repo keeps them up to date.
    data object ByHand : GroupName

    data object Device : GroupName

    data object All : GroupName
}

// The headings of the sources that wait at the end.
internal const val HiddenGroup = "hidden"
internal const val OffGroup = "off"

// The sources under one heading, with a key that stays the same while the list changes.
internal class SourceGroup(val key: String, val name: GroupName, val sources: List<InstalledSource>)

// Browse as a list of sources.
internal data class SourceListState(
    // False until the sources are read, so the empty page does not flash.
    val loaded: Boolean = false,
    val kinds: Set<Kind> = emptySet(),
    // The kind on show, or null for all of them.
    val kind: Kind? = null,
    val grouping: SourceGrouping = SourceGrouping.Repo,
    // The words the list is narrowed by, or none.
    val words: String = "",
    // The keys of the headings that are folded.
    val folded: Set<String> = emptySet(),
    // The pinned sources, then the ones used lately, as a row of shortcuts above the groups.
    val jump: List<InstalledSource> = emptyList(),
    val pinned: Set<String> = emptySet(),
    val groups: List<SourceGroup> = emptyList(),
    // The sources sent to Hidden, and the ones that are turned off, which both wait at the end.
    val hidden: List<InstalledSource> = emptyList(),
    val off: List<InstalledSource> = emptyList(),
    val sourceCount: Int = 0,
    val updateIds: Set<String> = emptySet(),
    val updating: Boolean = false,
) {
    val empty: Boolean get() = groups.isEmpty() && hidden.isEmpty() && off.isEmpty()
}

// The sources by name under their headings. The repos keep the order they were added in, and the languages start with the biggest.
internal fun groupsOf(sources: List<InstalledSource>, grouping: SourceGrouping, repos: List<Repo>): List<SourceGroup> {
    if (sources.isEmpty()) return emptyList()
    return when (grouping) {
        SourceGrouping.None -> listOf(SourceGroup("all", GroupName.All, sources))

        SourceGrouping.Language -> {
            val (device, online) = sources.partition { LocalSources.isLocal(it.id) }
            online
                .groupBy { it.lang }
                .map { (code, list) -> SourceGroup("lang:$code", GroupName.OfLanguage(code), list) }
                .sortedWith(compareByDescending<SourceGroup> { it.sources.size }.thenBy { it.key }) +
                deviceGroup(device)
        }

        SourceGrouping.Repo -> {
            val (device, online) = sources.partition { LocalSources.isLocal(it.id) }
            val (byHand, fromRepo) = online.partition { it.repoUrl == null }
            val names = repos.associate { it.url to it.name }
            val order = repos.map { it.url }
            val ofRepos = fromRepo
                .groupBy { it.repoUrl.orEmpty() }
                .map { (url, list) ->
                    val name = names[url] ?: url.substringAfter("://").substringBefore('/')
                    SourceGroup("repo:$url", GroupName.OfRepo(name), list)
                }.sortedBy { group ->
                    order.indexOf(group.key.removePrefix("repo:")).let { if (it < 0) order.size else it }
                }
            val hand = if (byHand.isEmpty()) emptyList() else listOf(SourceGroup("hand", GroupName.ByHand, byHand))
            ofRepos + hand + deviceGroup(device)
        }
    }
}

private fun deviceGroup(sources: List<InstalledSource>): List<SourceGroup> =
    if (sources.isEmpty()) emptyList() else listOf(SourceGroup("device", GroupName.Device, sources))
