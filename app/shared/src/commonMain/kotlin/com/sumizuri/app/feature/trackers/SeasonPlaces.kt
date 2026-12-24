package com.sumizuri.app.feature.trackers

import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.sumizuri.app.data.db.tracker.TrackerLinkEntity
import com.sumizuri.app.data.tracker.ShowSeason
import com.sumizuri.app.data.tracker.ShowSeasons
import com.sumizuri.app.feature.title.chapter.seasonTitle
import com.sumizuri.app.shared.resources.Res
import com.sumizuri.app.shared.resources.tracker_whole_show
import com.sumizuri.app.ui.kit.chips.SoftChip
import com.sumizuri.app.ui.language.stringResource

// One place of a show on a tracker, a season or the whole show when the season is empty, with its link when it has one.
internal class SeasonPlace(val season: String, val part: ShowSeason?, val link: TrackerLinkEntity?)

// The places of a show: each season, and the whole show in front when its episodes are numbered on across seasons, as a tracker may keep it as one entry, or when a link fits no season.
internal fun seasonPlaces(show: ShowSeasons, links: List<TrackerLinkEntity>): List<SeasonPlace> {
    // A link made for a season wins over one whose season is only told by its name.
    val byKey = links.sortedBy { it.season.isEmpty() }.groupBy { show.keyOf(it) }
    val seasons = show.list.map { SeasonPlace(it.key, it, byKey[it.key]?.first()) }
    val placed = seasons.mapNotNull { it.link }
    val left = links.firstOrNull { link -> placed.none { it === link } }
    return if (left != null || !show.apart) listOf(SeasonPlace("", null, left)) + seasons else seasons
}

// The place a sheet opens on: the one of a link, or else the whole show when that is what is linked, or the season watched last.
internal fun openPlace(show: ShowSeasons, places: List<SeasonPlace>, link: TrackerLinkEntity? = null): SeasonPlace =
    places.firstOrNull { link != null && it.link?.remoteId == link.remoteId }
        ?: places.firstOrNull { it.part == null && (it.link != null || !show.apart) }
        ?: places.firstOrNull { it.season == show.latest.key }
        ?: places.first()

@Composable
internal fun placeName(place: SeasonPlace): String {
    val part = place.part ?: return stringResource(Res.string.tracker_whole_show)
    return seasonTitle(place.season, part.name, false)
}

// The chip of a season, with a small sign once it is linked.
@Composable
internal fun ToggleSeason(place: SeasonPlace, on: Boolean, onClick: () -> Unit) {
    SoftChip(
        selected = on,
        onClick = onClick,
        label = { Text(placeName(place)) },
        leadingIcon = place.link?.let { { Icon(Icons.Outlined.Link, null, Modifier.size(16.dp)) } },
    )
}
