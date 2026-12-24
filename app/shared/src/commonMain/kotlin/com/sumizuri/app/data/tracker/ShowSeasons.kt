package com.sumizuri.app.data.tracker

import com.sumizuri.app.data.db.tracker.LastRead
import com.sumizuri.app.data.db.tracker.SeasonMark
import com.sumizuri.app.data.db.tracker.TrackerLinkEntity
import com.sumizuri.app.data.library.seasonNumber
import com.sumizuri.app.data.model.seasonOrder
import kotlin.math.floor

// One season of a show whose source lists all of them together. The key is what a link keeps, and the mark is what the library holds of it. An episode number that goes on from the season before is counted from there.
class ShowSeason(val key: String, val number: Int?, val mark: SeasonMark, private val before: Double) {
    val name: String? get() = mark.name

    // The highest episode watched, counted within the season, or null when none is.
    val read: Double? get() = mark.watched?.let(::within)

    fun within(number: Double): Double = (number - before).coerceAtLeast(0.0)
}

// A number at the end of a name, for the trackers that number a season with no word for it, such as Overlord II or Overlord 2.
private val Ending = Regex("(?i)\\s(ii|iii|iv|vi|[2-9])$")
private val Roman = mapOf("ii" to 2, "iii" to 3, "iv" to 4, "vi" to 6)

// The seasons of a show in their order. Apart says that each season counts its episodes from one again, so one number stands for a different episode in each.
class ShowSeasons(val list: List<ShowSeason>, val apart: Boolean) {
    // The key of the season a link counts, or null when it counts the whole show. A link made with no season counts the one its name on the tracker tells, and the first one when the name tells none. A name that tells a season the source does not list gives a key no season has, so nothing is counted for it.
    fun keyOf(season: String, remoteName: String): String? {
        if (season.isNotEmpty()) return season
        if (!apart) return null
        list
            .firstOrNull { it.number == null && it.name != null && remoteName.contains(it.name.orEmpty(), true) }
            ?.let { return it.key }
        seasonNumber(null, remoteName)?.let { number ->
            return list.firstOrNull { it.number == number }?.key ?: number.toString()
        }
        // A bare number at the end may be part of the name, such as Kaiju No. 8, so it only counts when there is such a season.
        val ending = Ending
            .find(remoteName.trim())
            ?.groupValues
            ?.get(1)
            ?.lowercase()
        val bare = ending?.let { Roman[it] ?: it.toIntOrNull() }
        return (list.firstOrNull { bare != null && it.number == bare } ?: list.first()).key
    }

    fun keyOf(link: TrackerLinkEntity): String? = keyOf(link.season, link.remoteName)

    fun find(key: String?): ShowSeason? = list.firstOrNull { it.key == key }

    // The season watched last, which is the one a page opens on.
    val latest: ShowSeason get() = list.filter { it.mark.watchedAt != null }.maxByOrNull { it.mark.watchedAt ?: 0 }
        ?: list.first()

    companion object {
        // The seasons the marks of one show make, or null when there are fewer than two. Episodes with no season are the first season when all others are numbered above one, and else extras such as films, which no season holds.
        fun of(marks: List<SeasonMark>): ShowSeasons? {
            val order = seasonOrder(marks.map { it.season })
            val kept = order.keys.filter { it != null || order.noneIsFirst }
            if (kept.size < 2) return null
            var highest = 0.0
            var apart = false
            val list = kept.map { source ->
                val mark = marks.first { it.season == source }
                val first = mark.lowest
                val goesOn = highest > 0 && first != null && floor(first) == floor(highest) + 1
                if (highest > 0 && first != null && first <= highest) apart = true
                val number = if (source == null) 1 else seasonNumber(source, mark.name)
                val season = ShowSeason(source ?: "1", number, mark, if (goesOn) floor(highest) else 0.0)
                highest = maxOf(highest, mark.highest ?: 0.0)
                season
            }
            return ShowSeasons(list, apart)
        }

        // The seasons of each show that has some, by title.
        fun byTitle(marks: List<SeasonMark>): Map<Long, ShowSeasons> = buildMap {
            for ((id, own) in marks.groupBy { it.titleId }) of(own)?.let { put(id, it) }
        }
    }
}

// How far each link is read here: the highest episode of its season, or of the whole title when it has no seasons.
internal class LinkReads(
    links: List<TrackerLinkEntity>,
    private val highest: Map<Long, Double>,
    private val last: Map<Long, LastRead>,
    private val shows: Map<Long, ShowSeasons>,
) {
    // The titles with several links, whose seasons cannot be told apart once their source lists none, such as after a move to another source. Those links then wait as they are.
    private val several = links
        .groupingBy { it.titleId to it.tracker }
        .eachCount()
        .filterValues { it > 1 }
        .keys

    private fun waits(link: TrackerLinkEntity) =
        link.season.isNotEmpty() && link.titleId !in shows && (link.titleId to link.tracker) in several

    fun highestOf(link: TrackerLinkEntity): Double? {
        if (waits(link)) return null
        val show = shows[link.titleId] ?: return highest[link.titleId]
        val key = show.keyOf(link) ?: return highest[link.titleId]
        return show.find(key)?.read
    }

    // The chapter read last, when it is one the link counts.
    fun lastOf(link: TrackerLinkEntity): LastRead? {
        if (waits(link)) return null
        val read = last[link.titleId] ?: return null
        val show = shows[link.titleId] ?: return read
        val key = show.keyOf(link) ?: return read
        val season = show.find(key)?.takeIf { it.mark.season == read.season } ?: return null
        return read.copy(number = season.within(read.number))
    }
}
