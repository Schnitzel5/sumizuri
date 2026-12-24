package com.sumizuri.app.data.tracker

import com.sumizuri.app.core.log.AppLog
import com.sumizuri.app.core.plainName
import com.sumizuri.app.data.db.AppDatabase
import com.sumizuri.app.data.db.tracker.LibraryTitle
import com.sumizuri.app.data.db.tracker.TrackerLinkEntity
import com.sumizuri.app.data.library.showNameOf
import com.sumizuri.app.data.model.AltNames
import com.sumizuri.app.data.model.Kind
import com.sumizuri.app.data.settings.SettingsRepository
import com.sumizuri.app.data.text.nowMillis
import kotlin.math.floor

// The seasons a search found nothing for on each tracker, so they are not searched again at every sync.
private const val MissedPrefix = "memo.tracker.missedSeasons."

// How many seasons one sync looks up, which is one request.
private const val AtOnce = 20

private val Numerals = listOf("i", "ii", "iii", "iv", "v", "vi", "vii", "viii", "ix")

// Writes new links, each starting from how far its title or its season is read here.
internal class LinkWriter(private val db: AppDatabase) {
    suspend fun put(
        tracker: TrackerId,
        titleId: Long,
        kind: Kind,
        media: TrackerMedia,
        there: RemoteEntry?,
        rules: TrackerRules,
        season: String = "",
    ) {
        val read = readHere(titleId, season, media.name)?.let { floor(it).toInt() } ?: 0
        val capped = media.total?.takeIf { it > 0 }?.let { read.coerceAtMost(it) } ?: read
        val base = TrackerLinkEntity(
            titleId = titleId,
            tracker = tracker.id,
            remoteId = media.id,
            remoteName = media.name,
            remoteCover = media.cover,
            remoteUrl = media.url,
            remoteTotal = media.total,
            kind = kind.code,
            status = if (capped > 0) TrackStatus.Current.code else TrackStatus.Planning.code,
            progress = capped,
            changedAt = nowMillis(),
            season = season,
        )
        val start = startStatus(TrackStatus.Current, capped, base, rules)?.code ?: base.status
        db.trackerLinks().put(
            if (there == null) base.copy(status = start) else linkToEntry(base, there, capped, rules),
        )
    }

    private suspend fun readHere(titleId: Long, season: String, remoteName: String): Double? {
        val show = ShowSeasons.of(db.trackerLinks().seasonsOf(titleId))
        val key = show?.keyOf(season, remoteName) ?: return db.trackerLinks().readMarkOf(titleId)
        return show.find(key)?.read
    }
}

// Links the seasons of a show that is linked already, each to its own entry, once an episode of it is watched. Only an entry whose name is the show with the number of the season is taken, so a guess is never made.
internal class SeasonLinker(
    private val db: AppDatabase,
    private val accounts: TrackerAccounts,
    private val settings: SettingsRepository,
    private val apis: TrackerApis,
    private val writer: LinkWriter,
) {
    private class Wanted(val title: LibraryTitle, val season: ShowSeason) {
        val id: String get() = "${title.id}:${season.key}"
    }

    // A season the person unlinked is not linked again by itself.
    suspend fun leave(link: TrackerLinkEntity) {
        val key = ShowSeasons.of(db.trackerLinks().seasonsOf(link.titleId))?.keyOf(link) ?: return
        val name = MissedPrefix + link.tracker
        val before = settings.textNow(name)?.split('\n').orEmpty()
        settings.setText(name, (before + "${link.titleId}:$key").distinct().joinToString("\n"))
    }

    suspend fun searchAgain(tracker: TrackerId) = settings.resetNames(MissedPrefix + tracker.id)

    suspend fun link(tracker: TrackerId) {
        val shows = ShowSeasons.byTitle(db.trackerLinks().linkedSeasons()).filterValues { it.apart }
        if (shows.isEmpty()) return
        val links = db.trackerLinks().allOf(tracker.id)
        val missed = settings.textNow(MissedPrefix + tracker.id)?.split('\n')?.toSet().orEmpty()
        val open = links.groupBy { it.titleId }.flatMap { (id, own) ->
            val show = shows[id] ?: return@flatMap emptyList()
            val linked = own.map { show.keyOf(it) }
            show.list
                .filter { it.read != null && it.key !in linked && "$id:${it.key}" !in missed }
                .map { id to it }
        }.take(AtOnce)
        if (open.isEmpty()) return
        val titles = db.trackerLinks().titlesOf(open.map { it.first }.distinct()).associateBy { it.id }
        val wanted = open.mapNotNull { (id, season) ->
            titles[id]?.let { Wanted(it, season) }
        }
        val account = accounts.signedIn(tracker)
        val found = apis.of(tracker).searchMany(account, wanted.map { searchWords(seasonSearchName(it.title.name, it.season)) to Kind.Anime })
        val rules = settings.trackerRules()
        val taken = links.map { it.remoteId }.toMutableSet()
        val nothing = mutableListOf<String>()
        for ((season, results) in wanted.zip(found)) {
            val fits = results.filter { it.kindHere == Kind.Anime && !it.format.equals("movie", ignoreCase = true) }
            val keys = keysOf(season)
            val media = keys.firstNotNullOfOrNull { pickExact(it, fits) } ?: pickSubtitled(keys, season.season.number, fits)
            if (media == null || !taken.add(media.id)) {
                nothing += season.id
                continue
            }
            writer.put(tracker, season.title.id, Kind.Anime, media, media.onList, rules, season.season.key)
            AppLog.info("tracker", "linked season ${season.season.key} of a show to ${tracker.id} ${media.id}")
        }
        if (nothing.isNotEmpty()) settings.setText(MissedPrefix + tracker.id, (missed + nothing).joinToString("\n"))
    }

    // The names the entry of a season may have, as they are compared.
    private fun keysOf(wanted: Wanted): List<String> {
        val number = wanted.season.number
        val own = wanted.season.name
        val shows = (listOf(wanted.title.name) + AltNames.namesIn(wanted.title.altNames))
            .map(::showNameOf)
            .distinct()
            .filter { plainName(it).isNotEmpty() }
        return shows.flatMap { show ->
            // A season with a name and no number, such as Final Season, is the show with that name.
            if (number == null) return@flatMap if (own == null) emptyList() else listOf("$show $own", "$show The $own")
            listOfNotNull(
                show.takeIf { number == 1 },
                "$show Season $number",
                "$show ${ordinal(number)} Season",
                Numerals.getOrNull(number - 1)?.takeIf { number > 1 }?.let { "$show $it" },
            )
        }.map(::plainName)
    }
}

// The one result named as the season with a subtitle after it, such as Solo Leveling Season 2 Arise from the Shadow. A part of a season is an entry of its own and is not taken for the whole of it.
private fun pickSubtitled(keys: List<String>, number: Int?, results: List<TrackerMedia>): TrackerMedia? {
    if (number == null || number == 1) return null
    val words = keys.filter { "season" in it }
    return results.filter { media ->
        val names = (media.names + media.name + media.synonyms).map(::plainName)
        names.any { name -> words.any { name.startsWith(it) && name.getOrNull(it.length)?.isDigit() != true } } &&
            names.none { "part" in it || "cour" in it }
    }.distinctBy { it.id }.singleOrNull()
}

// The name a season of a show is looked up by: the show alone for the first one, and with its number for the rest.
internal fun seasonSearchName(titleName: String, season: ShowSeason): String {
    val show = showNameOf(titleName)
    return when (season.number) {
        null -> season.name?.let { "$show $it" } ?: show
        1 -> show
        else -> "$show Season ${season.number}"
    }
}

private fun ordinal(number: Int): String = when {
    number % 100 in 11..13 -> "${number}th"
    number % 10 == 1 -> "${number}st"
    number % 10 == 2 -> "${number}nd"
    number % 10 == 3 -> "${number}rd"
    else -> "${number}th"
}
