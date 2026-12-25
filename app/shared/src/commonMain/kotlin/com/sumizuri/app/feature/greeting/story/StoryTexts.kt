package com.sumizuri.app.feature.greeting.story

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.sumizuri.app.data.model.stats.YearReading
import com.sumizuri.app.data.text.dateText
import com.sumizuri.app.data.text.monthYearText
import com.sumizuri.app.shared.resources.Res
import com.sumizuri.app.shared.resources.year_busiest
import com.sumizuri.app.shared.resources.year_finished
import com.sumizuri.app.shared.resources.year_story_big_day
import com.sumizuri.app.shared.resources.year_story_count
import com.sumizuri.app.shared.resources.year_story_day
import com.sumizuri.app.shared.resources.year_story_days
import com.sumizuri.app.shared.resources.year_story_drop
import com.sumizuri.app.shared.resources.year_story_drops
import com.sumizuri.app.shared.resources.year_story_evening
import com.sumizuri.app.shared.resources.year_story_from_to
import com.sumizuri.app.shared.resources.year_story_hour
import com.sumizuri.app.shared.resources.year_story_morning
import com.sumizuri.app.shared.resources.year_story_night
import com.sumizuri.app.shared.resources.year_story_place
import com.sumizuri.app.shared.resources.year_story_streak
import com.sumizuri.app.shared.resources.year_story_year
import com.sumizuri.app.ui.kit.cover.CoverArt
import com.sumizuri.app.ui.language.pluralStringResource
import com.sumizuri.app.ui.language.stringResource
import org.jetbrains.compose.resources.StringResource
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

// The letter that stands in for a cover that is missing or could not be loaded, large enough to look at home here.
private const val LetterSize = 110
private const val CoverAspect = 2f / 3f

private fun busiestHour(reading: YearReading): Int = reading.hours.indexOf(reading.hours.max())

// What a person is called by the hour they read most in.
internal fun hourName(reading: YearReading): StringResource = when (busiestHour(reading)) {
    in 5..10 -> Res.string.year_story_morning
    in 11..16 -> Res.string.year_story_day
    in 17..21 -> Res.string.year_story_evening
    else -> Res.string.year_story_night
}

// What a step says over and under its drops.
@Composable
private fun textsOf(step: StoryStep, reading: YearReading): Pair<String, String> = when (step.kind) {
    StepKind.Year -> stringResource(Res.string.year_story_year) to
        stringResource(if (oneDropEach(reading)) Res.string.year_story_drop else Res.string.year_story_drops)

    StepKind.Total -> "" to pluralStringResource(Res.plurals.year_finished, reading.total, reading.year)

    StepKind.Days -> pluralStringResource(Res.plurals.year_story_days, reading.activeDays, reading.activeDays) to
        reading.biggestDay
            ?.takeIf {
                it.count > 1
            }?.let { stringResource(Res.string.year_story_big_day, dateText(it.at), it.count) }
            .orEmpty()

    StepKind.Streak ->
        "" to
            reading.streak
                ?.let { (first, last) ->
                    stringResource(Res.string.year_story_from_to, dateText(first.at), dateText(last.at))
                }.orEmpty()

    StepKind.Months -> {
        val most = reading.months.max()
        reading.busiestAt?.let { stringResource(Res.string.year_busiest, monthYearText(it)) }.orEmpty() to
            pluralStringResource(Res.plurals.year_story_count, most, most)
    }

    StepKind.Hours -> stringResource(hourName(reading)) to
        stringResource(Res.string.year_story_hour, "${busiestHour(reading)}:00")

    StepKind.Title -> {
        val (title, count) = reading.top[step.place]
        "${stringResource(Res.string.year_story_place, step.place + 1)}\n${title.name}" to
            pluralStringResource(Res.plurals.year_story_count, count, count)
    }
}

// The texts of one step, with the cover or the number that stands among its drops.
@Composable
internal fun StepWords(step: StoryStep, reading: YearReading, room: StoryRoom, seconds: () -> Float) {
    val density = LocalDensity.current
    val (over, under) = textsOf(step, reading)
    val begin = if (step.kind == StepKind.Year) 1.7f else 0.35f
    val type = MaterialTheme.typography
    Box(Modifier.fillMaxSize()) {
        Box(
            Modifier.fillMaxWidth().height(with(density) { room.top.toDp() }).padding(horizontal = 24.dp),
            contentAlignment = Alignment.BottomCenter,
        ) {
            RisingText(over, type.headlineMedium.copy(fontWeight = FontWeight.ExtraBold), begin, seconds)
        }
        when (step.kind) {
            StepKind.Title -> StepCover(step, reading, room.cover, seconds)
            StepKind.Streak -> StreakNumber(reading.longestStreak, room.area, seconds)
            else -> Unit
        }
        Box(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(with(density) { room.bottom.toDp() })
                .padding(horizontal = 24.dp),
            contentAlignment = Alignment.TopCenter,
        ) {
            RisingText(
                under,
                type.titleMedium.copy(color = MaterialTheme.colorScheme.onSurfaceVariant),
                begin + 0.7f,
                seconds,
            )
        }
    }
}

// A text whose words come up one after the other. A reader of the screen gets it as one sentence.
@Composable
private fun RisingText(text: String, style: TextStyle, begin: Float, seconds: () -> Float) {
    if (text.isEmpty()) return
    val ink = if (style.color == Color.Unspecified) MaterialTheme.colorScheme.onBackground else style.color
    val lines = remember(text) { text.split('\n').map { it.split(' ') } }
    FlowRow(
        Modifier.widthIn(max = 620.dp).clearAndSetSemantics { contentDescription = text.replace('\n', ' ') },
        horizontalArrangement = Arrangement.Center,
    ) {
        var word = 0
        for (line in lines) {
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                for (part in line) {
                    val order = word++
                    Text(
                        part,
                        Modifier.padding(horizontal = 4.dp).graphicsLayer {
                            val way = smooth(((seconds() - begin - order * 0.09f) / 0.6f).coerceIn(0f, 1f))
                            alpha = way
                            // The letters of a word never cover each other, so it can fade without a picture of its own.
                            compositingStrategy = CompositingStrategy.ModulateAlpha
                            translationY = (1f - way) * 26.dp.toPx()
                            rotationZ = (1f - way) * if (order % 2 == 0) 5f else -5f
                        },
                        color = ink,
                        style = style,
                    )
                }
            }
        }
    }
}

// The days of the streak counted up in the middle of the painted circle.
@Composable
private fun StreakNumber(days: Int, area: Rect, seconds: () -> Float) {
    val shown by remember(days) {
        derivedStateOf { (days * smooth(((seconds() - 0.2f) / 2f).coerceIn(0f, 1f))).roundToInt() }
    }
    val density = LocalDensity.current
    Box(
        Modifier
            .offset { IntOffset(area.left.roundToInt(), area.top.roundToInt()) }
            .size(with(density) { area.width.toDp() }, with(density) { area.height.toDp() }),
        contentAlignment = Alignment.Center,
    ) {
        // The number stands out large, on a line of its own where the language puts it first.
        val number = shown.toString()
        val words = pluralStringResource(
            Res.plurals.year_story_streak,
            days,
            shown,
        ).replaceFirst("$number ", "$number\n")
        val begins = words.indexOf(number).coerceAtLeast(0)
        val text = buildAnnotatedString {
            append(words)
            addStyle(
                SpanStyle(fontSize = 72.sp, fontWeight = FontWeight.Black),
                begins,
                minOf(begins + number.length, words.length),
            )
        }
        Text(
            text,
            // Smaller in a low window, so the words stay inside the circle.
            Modifier.widthIn(max = 170.dp).graphicsLayer {
                val fit = (minOf(area.width, area.height) / 340.dp.toPx()).coerceAtMost(1f)
                scaleX = fit
                scaleY = fit
            },
            textAlign = TextAlign.Center,
            style = MaterialTheme.typography.titleLarge.copy(lineHeight = 1.15.em),
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground,
        )
    }
}

// The cover of a title, which bleeds in from its middle like ink on paper.
@Composable
private fun StepCover(step: StoryStep, reading: YearReading, at: Rect, seconds: () -> Float) {
    val density = LocalDensity.current
    val title = reading.top[step.place].first
    Box(
        Modifier
            .offset { IntOffset(at.left.roundToInt(), at.top.roundToInt()) }
            .size(with(density) { at.width.toDp() }, with(density) { at.height.toDp() })
            .graphicsLayer {
                val way = ((seconds() - 0.7f) / 1.3f).coerceIn(0f, 1f)
                shape = if (way >= 1f) RoundedCornerShape(14.dp) else InkBlot(smooth(way))
                clip = true
                val near = 1.12f - 0.12f * smooth(way)
                scaleX = near
                scaleY = near
            },
    ) {
        CoverArt(title, Modifier.fillMaxSize(), letterSize = LetterSize, aspect = CoverAspect)
    }
}

// The covers of the last steps, out of sight from the start, so each is loaded by the time its step comes.
@Composable
internal fun CoversAhead(reading: YearReading, room: StoryRoom) {
    val density = LocalDensity.current
    val size = with(density) { Modifier.size(room.cover.width.toDp(), room.cover.height.toDp()) }
    for ((title, _) in reading.top.take(TitleSteps)) {
        CoverArt(title, size.graphicsLayer { alpha = 0f }.clearAndSetSemantics { }, aspect = CoverAspect)
    }
}

// A blot with an uneven edge that grows until it covers everything.
private class InkBlot(private val way: Float) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val reach = hypot(size.width, size.height) * 0.62f * way
        val path = Path()
        val points = 72
        for (point in 0 until points) {
            val turn = point * 2f * PI.toFloat() / points
            val edge = 1f + 0.09f * sin(turn * 5f + 1f) + 0.06f * sin(turn * 9f + way * 5f) + 0.03f * sin(turn * 17f)
            val x = size.width / 2f + cos(turn) * reach * edge
            val y = size.height / 2f + sin(turn) * reach * edge
            if (point == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
        return Outline.Generic(path)
    }
}
