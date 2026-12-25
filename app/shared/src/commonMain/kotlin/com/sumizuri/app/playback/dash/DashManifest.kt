package com.sumizuri.app.playback.dash

import com.fleeksoft.ksoup.Ksoup
import com.fleeksoft.ksoup.nodes.Element
import com.fleeksoft.ksoup.parser.Parser
import com.sumizuri.app.playback.hls.HlsPlaylist
import kotlin.math.ceil

// The bytes of a file a part is made of, the first one and how many.
internal class DashRange(val start: Long, val length: Long)

// One part of a stream: its address, how long it plays, and the bytes of the file when it is not the whole file.
internal class DashPart(val url: String, val seconds: Double, val range: DashRange? = null)

// The parts of a stream in one period, with the part that has to be read before them.
internal class DashPiece(val start: DashPart?, val parts: List<DashPart>)

// One picture or sound of a manifest. It is either a whole file or the pieces of each period.
internal class DashStream(
    val height: Int?,
    val bandwidth: Long,
    val codecs: String,
    val mime: String,
    val language: String?,
    val main: Boolean,
    val file: String?,
    val pieces: List<DashPiece>,
)

// What a manifest offers to play.
internal class DashManifest(val videos: List<DashStream>, val sounds: List<DashStream>) {
    // One picture for each height, tallest first. The usual kind of picture goes before the newer ones, which not every device plays, and then the one with the most bits.
    val qualities: List<DashStream> = videos
        .sortedWith(
            compareByDescending<DashStream> { it.height ?: 0 }
                .thenBy { !it.codecs.startsWith("avc") }
                .thenByDescending { it.bandwidth },
        ).distinctBy { it.height }

    // The sound the manifest marks as the main one, or the first, in the kind every device plays when it is there, with the most bits.
    val sound: DashStream? = sounds.firstOrNull { it.main }.let { it ?: sounds.firstOrNull() }?.let { first ->
        sounds
            .filter { it.language == first.language && it.main == first.main }
            .maxWithOrNull(compareBy({ it.codecs.startsWith("mp4a") }, { it.bandwidth }))
    }
}

// Reads a DASH manifest. Gives null for one that is live, locked or of a kind that is not read here, which is left to the player.
internal fun readDash(text: String, address: String): DashManifest? {
    val root =
        Ksoup.parse(text.trimStart('\uFEFF', ' ', '\n', '\r', '\t'), Parser.xmlParser()).one("MPD") ?: return null
    if (root.attr("type") == "dynamic" || root.getElementsByTag("ContentProtection").isNotEmpty()) return null
    val base = root.baseFrom(address)
    val periods = root.all("Period")
    val whole = secondsOf(root.attr("mediaPresentationDuration"))
    var from = 0.0
    val read = periods.mapIndexed { index, period ->
        from = secondsOf(period.attr("start")) ?: from
        val next = periods.getOrNull(index + 1)?.let { secondsOf(it.attr("start")) }
        val length = secondsOf(period.attr("duration")) ?: next?.minus(from) ?: whole?.minus(from) ?: return null
        from += length
        streamsOf(period, period.baseFrom(base), length) ?: return null
    }
    val joined = joinPeriods(read) ?: return null
    val (videos, others) = joined.partition { it.mime.startsWith("video/") }
    if (videos.isEmpty()) return null
    return DashManifest(videos, others.filter { it.mime.startsWith("audio/") })
}

// The streams of the first period, each with the pieces of the stream most like it in the periods after.
private fun joinPeriods(periods: List<List<DashStream>>): List<DashStream>? {
    val first = periods.firstOrNull() ?: return null
    if (periods.size == 1) return first
    if (periods.any { streams -> streams.any { it.file != null } }) return null
    return first.map { stream ->
        val pieces = periods.drop(1).flatMap { others ->
            others
                .filter { it.mime == stream.mime }
                .minWithOrNull(
                    compareBy(
                        { it.language != stream.language },
                        { it.height != stream.height },
                        { it.codecs.substringBefore('.') != stream.codecs.substringBefore('.') },
                        { kotlin.math.abs(it.bandwidth - stream.bandwidth) },
                    ),
                )?.pieces
                .orEmpty()
        }
        DashStream(
            stream.height,
            stream.bandwidth,
            stream.codecs,
            stream.mime,
            stream.language,
            stream.main,
            null,
            stream.pieces + pieces,
        )
    }
}

private fun streamsOf(period: Element, base: String, seconds: Double): List<DashStream>? =
    period.all("AdaptationSet").flatMap { set ->
        val setBase = set.baseFrom(base)
        set.all("Representation").mapNotNull { one ->
            fun attribute(name: String) = one.attr(name).ifEmpty { set.attr(name) }
            val mime = attribute("mimeType").ifEmpty {
                set
                    .attr("contentType")
                    .takeIf { it.isNotEmpty() }
                    ?.let { "$it/mp4" }
                    .orEmpty()
            }
            if (!mime.startsWith("video/") && !mime.startsWith("audio/")) return@mapNotNull null
            val own = one.baseFrom(setBase)
            val levels = listOf(one, set, period)
            val piece = when {
                levels.any { it.one("SegmentTemplate") != null } ->
                    fromTemplate(levels.mapNotNull { it.one("SegmentTemplate") }, one, own, seconds) ?: return null

                levels.any { it.one("SegmentList") != null } ->
                    fromList(levels.mapNotNull { it.one("SegmentList") }, own, seconds) ?: return null

                else -> null
            }
            // Parts that are all cut from one file are read as that file, which every player does by itself.
            val alone = piece?.let { found ->
                (listOfNotNull(found.start) + found.parts).map { it.url }.distinct().singleOrNull()
            }
            DashStream(
                height = attribute("height").toIntOrNull(),
                bandwidth = one.attr("bandwidth").toLongOrNull() ?: 0,
                codecs = attribute("codecs"),
                mime = mime,
                language = set.attr("lang").ifEmpty { null },
                main = set.all("Role").any { it.attr("value") == "main" },
                file = if (piece == null) own else alone,
                pieces = listOfNotNull(piece),
            )
        }
    }

private fun fromTemplate(levels: List<Element>, stream: Element, base: String, seconds: Double): DashPiece? {
    fun attribute(name: String) = levels.firstNotNullOfOrNull { it.attr(name).ifEmpty { null } }
    val media = attribute("media") ?: return null
    val scale = attribute("timescale")?.toDoubleOrNull()?.takeIf { it > 0 } ?: 1.0
    val number = attribute("startNumber")?.toLongOrNull() ?: 1
    fun address(template: String, at: Long, time: Long) =
        HlsPlaylist.resolve(base, filled(template, stream, at, time).removePrefix("./"))
    val timeline = levels.firstNotNullOfOrNull { it.one("SegmentTimeline") }
    val parts = if (timeline != null) {
        timesOf(timeline, seconds * scale).mapIndexed { index, (time, length) ->
            DashPart(address(media, number + index, time), length / scale)
        }
    } else {
        val length = attribute("duration")?.toDoubleOrNull()?.takeIf { it > 0 } ?: return null
        // The last part is not counted when it would only hold a rounding error.
        val count = attribute("endNumber")?.toLongOrNull()?.let { it - number + 1 }
            ?: ceil(seconds * scale / length - 0.001).toLong()
        if (count !in 1..MostParts) return null
        (0 until count).map { index ->
            val left = seconds - index * length / scale
            DashPart(
                address(media, number + index, (index * length).toLong()),
                minOf(length / scale, left).coerceAtLeast(0.001),
            )
        }
    }
    if (parts.isEmpty()) return null
    return DashPiece(attribute("initialization")?.let { DashPart(address(it, number, 0), 0.0) }, parts)
}

private fun fromList(levels: List<Element>, base: String, seconds: Double): DashPiece? {
    fun attribute(name: String) = levels.firstNotNullOfOrNull { it.attr(name).ifEmpty { null } }
    val scale = attribute("timescale")?.toDoubleOrNull()?.takeIf { it > 0 } ?: 1.0
    val addresses = levels.map { it.all("SegmentURL") }.firstOrNull { it.isNotEmpty() } ?: return null
    val times = levels.firstNotNullOfOrNull { it.one("SegmentTimeline") }?.let { timesOf(it, seconds * scale) }
    val usual = attribute("duration")?.toDoubleOrNull()?.div(scale) ?: (seconds / addresses.size)
    val parts = addresses.mapIndexed { index, one ->
        DashPart(
            one.attr("media").ifEmpty { null }?.let { HlsPlaylist.resolve(base, it) } ?: base,
            times?.getOrNull(index)?.second?.div(scale) ?: usual,
            rangeOf(one.attr("mediaRange")),
        )
    }
    val start = levels.firstNotNullOfOrNull { it.one("Initialization") }?.let { one ->
        val address = one.attr("sourceURL").ifEmpty { null }?.let { HlsPlaylist.resolve(base, it) } ?: base
        DashPart(address, 0.0, rangeOf(one.attr("range")))
    }
    return DashPiece(start, parts)
}

// The most parts read from one manifest, so a broken one cannot fill the memory.
private const val MostParts = 100_000L

// When each part of a timeline starts and how long it is, in the units of the timeline. A part that repeats without a count goes on to the next entry or to the end.
private fun timesOf(timeline: Element, end: Double): List<Pair<Long, Long>> {
    val entries = timeline.all("S")
    val times = ArrayList<Pair<Long, Long>>()
    var time = 0L
    val origin = entries.firstOrNull()?.attr("t")?.toLongOrNull() ?: 0L
    entries.forEachIndexed { index, entry ->
        time = entry.attr("t").toLongOrNull() ?: time
        val length = entry.attr("d").toLongOrNull()?.takeIf { it > 0 } ?: return@forEachIndexed
        val repeats = entry.attr("r").toLongOrNull() ?: 0
        val until = entries
            .getOrNull(index + 1)
            ?.attr("t")
            ?.toLongOrNull()
            ?.toDouble() ?: (origin + end)
        var count = if (repeats >= 0) repeats + 1 else ceil((until - time) / length - 0.001).toLong()
        while (count-- > 0 && times.size < MostParts) {
            times += time to length
            time += length
        }
    }
    return times
}

private val Placeholder = Regex("\\$(RepresentationID|Number|Time|Bandwidth)?(?:%0(\\d+)d)?\\$")

// The address of a part from the template of its stream. A number may be filled up with zeros to a width.
private fun filled(template: String, stream: Element, number: Long, time: Long): String =
    Placeholder.replace(template) { match ->
        val value = when (match.groupValues[1]) {
            "RepresentationID" -> stream.attr("id")
            "Number" -> number.toString()
            "Time" -> time.toString()
            "Bandwidth" -> stream.attr("bandwidth")
            else -> "$"
        }
        value.padStart(match.groupValues[2].toIntOrNull() ?: 0, '0')
    }

private fun rangeOf(text: String): DashRange? {
    val start = text.substringBefore('-').toLongOrNull() ?: return null
    val last = text.substringAfter('-', "").toLongOrNull() ?: return null
    return DashRange(start, last - start + 1)
}

private val Length = Regex("^P(?:(\\d+)D)?(?:T(?:(\\d+)H)?(?:(\\d+)M)?(?:([\\d.]+)S)?)?$")

// The seconds of a length written like PT1H2M3.5S.
private fun secondsOf(text: String): Double? {
    val (days, hours, minutes, seconds) = Length.find(text.trim())?.destructured ?: return null
    fun value(of: String) = of.toDoubleOrNull() ?: 0.0
    return value(days) * 86_400 + value(hours) * 3600 + value(minutes) * 60 + value(seconds)
}

private fun Element.all(tag: String): List<Element> = children().filter { it.tagName() == tag }

private fun Element.one(tag: String): Element? = children().firstOrNull { it.tagName() == tag }

// The address the parts below an element are found from.
private fun Element.baseFrom(above: String): String = one("BaseURL")
    ?.text()
    ?.trim()
    ?.ifEmpty { null }
    ?.let { HlsPlaylist.resolve(above, it.removePrefix("./")) } ?: above
