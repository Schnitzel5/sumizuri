package com.sumizuri.app.feature.greeting.story

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sumizuri.app.data.model.stats.YearReading
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

// The fewest and the most drops of the show: enough to write a number with, and not too many for a slow phone.
private const val FewestDrops = 420
private const val MostDrops = 900

// How many titles get a step of their own.
internal const val TitleSteps = 3

// How long a step stays once its drops have settled.
private const val RestSeconds = 4f

private val Gold = Color(0xFFE0A526)
private val Rose = Color(0xFFD9599B)
private val Blue = Color(0xFF4F86E8)
private val Teal = Color(0xFF2FA79B)
private val Violet = Color(0xFF8B6BE0)

internal enum class StepKind(val accent: Color, val motion: DropMotion) {
    Year(Gold, DropMotion.Burst),
    Total(Rose, DropMotion.Swirl),
    Days(Teal, DropMotion.Swirl),
    Streak(Gold, DropMotion.Brush),
    Months(Blue, DropMotion.Fall),
    Hours(Violet, DropMotion.Swirl),
    Title(Rose, DropMotion.Swirl),
}

// One step of the show. The place is that of the title it is about, first being 0.
internal class StoryStep(val kind: StepKind, val place: Int = 0) {
    val accent: Color get() = if (kind == StepKind.Title && place == 0) Gold else kind.accent
    val seconds: Float get() = kind.motion.seconds + RestSeconds
}

// A small text that belongs to a shape, such as the number of a month, by its middle.
internal class StoryMark(val text: TextLayoutResult, val at: Offset)

internal class StoryScene(
    val shape: DropShape,
    val marks: List<StoryMark>,
    val faint: List<Offset>,
    val faintSize: Float,
)

// The steps there is something to say in. The titles are told from the third to the first.
internal fun storySteps(reading: YearReading): List<StoryStep> = buildList {
    add(StoryStep(StepKind.Year))
    add(StoryStep(StepKind.Total))
    add(StoryStep(StepKind.Days))
    if (reading.longestStreak > 1) add(StoryStep(StepKind.Streak))
    add(StoryStep(StepKind.Months))
    add(StoryStep(StepKind.Hours))
    for (place in minOf(reading.top.size, TitleSteps) - 1 downTo 0) add(StoryStep(StepKind.Title, place))
}

internal fun dropsFor(reading: YearReading): Int = reading.total.coerceIn(FewestDrops, MostDrops)

// Whether there is exactly one drop for each chapter, so the show may say so.
internal fun oneDropEach(reading: YearReading): Boolean = dropsFor(reading) == reading.total

// The rooms of the screen: the drops in the middle, with a line of text over and under them.
internal class StoryRoom(size: Size, density: Density) {
    private val low = with(density) { size.height < 520.dp.toPx() }
    val top = size.height * if (low) 0.27f else 0.29f
    val bottom = size.height * if (low) 0.2f else 0.24f
    val area: Rect = with(density) {
        val wide = minOf(size.width - 48.dp.toPx(), 760.dp.toPx())
        Rect(
            Offset((size.width - wide) / 2f, top + 12.dp.toPx()),
            Size(wide, size.height - top - bottom - 24.dp.toPx()),
        )
    }

    // Where the cover of a title stands, with room around it for the splash.
    val cover: Rect = run {
        val tall = minOf(area.height * 0.8f, area.width * 0.52f * 1.5f)
        Rect(Offset(area.center.x - tall / 3f, area.center.y - tall / 2f), Size(tall / 1.5f, tall))
    }
}

// Works out where the drops rest in a step, and the small marks around them.
internal fun sceneOf(
    step: StoryStep,
    reading: YearReading,
    drops: Int,
    room: StoryRoom,
    measurer: TextMeasurer,
    figures: TextStyle,
    small: TextStyle,
    density: Density,
): StoryScene {
    fun number(text: String) = textShape(
        drops,
        measurer.measure(
            text,
            figures.copy(fontSize = 240.sp, lineHeight = 280.sp, letterSpacing = 4.sp, fontWeight = FontWeight.Black),
            softWrap = false,
            maxLines = 1,
            density = Density(1f),
        ),
        room.area,
    )

    fun mark(text: String, at: Offset) = StoryMark(measurer.measure(text, small, density = density), at)
    val edge = with(density) { 22.dp.toPx() }
    val area = room.area
    return when (step.kind) {
        StepKind.Year -> plain(number(reading.year.toString()))

        StepKind.Total -> plain(number(reading.total.toString()))

        StepKind.Days -> {
            val inside = Rect(area.left + edge, area.top, area.right, area.bottom)
            val grid = DayGrid(inside)
            StoryScene(
                daysShape(drops, reading.days, inside),
                (1..12).map { mark(it.toString(), grid.at(it, 1) - Offset(grid.cell / 2f + edge * 0.6f, 0f)) },
                (1..12).flatMap { month -> (1..daysIn(reading.year, month)).map { grid.at(month, it) } },
                grid.cell * 0.09f,
            )
        }

        StepKind.Streak -> plain(circleShape(drops, area))

        StepKind.Months -> {
            val inside = Rect(area.left, area.top, area.right, area.bottom - edge)
            StoryScene(
                pilesShape(drops, reading.months, inside),
                (0..11).map { mark((it + 1).toString(), Offset(pileCenter(it, inside), inside.bottom + edge * 0.6f)) },
                emptyList(),
                0f,
            )
        }

        StepKind.Hours -> {
            val inner = minOf(area.width, area.height) * 0.5f * ClockInner
            val near = inner * 0.66f
            StoryScene(
                clockShape(drops, reading.hours, area),
                listOf(0, 6, 12, 18).map {
                    val turn = it / 12f * PI.toFloat() - PI.toFloat() / 2f
                    mark(it.toString(), area.center + Offset(cos(turn), sin(turn)) * near)
                },
                // A dot for each quarter of an hour, so the face of the clock shows where nothing was read.
                (0 until 96).map {
                    val turn = it / 48f * PI.toFloat()
                    area.center + Offset(cos(turn), sin(turn)) * (inner * 0.93f)
                },
                inner * 0.018f,
            )
        }

        StepKind.Title -> plain(coverShape(drops, room.cover, area, step.place))
    }
}

private fun plain(shape: DropShape) = StoryScene(shape, emptyList(), emptyList(), 0f)

private fun daysIn(year: Int, month: Int): Int = when (month) {
    2 -> if (year % 4 == 0 && (year % 100 != 0 || year % 400 == 0)) 29 else 28
    4, 6, 9, 11 -> 30
    else -> 31
}
