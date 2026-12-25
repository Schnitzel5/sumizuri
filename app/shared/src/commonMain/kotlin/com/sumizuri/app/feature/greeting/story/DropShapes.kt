package com.sumizuri.app.feature.greeting.story

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.drawText
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import com.sumizuri.app.data.model.stats.YearDay
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

private const val FullTurn = 2f * PI.toFloat()

// The drops as a word or a number. The text is drawn once out of sight, and the drops take places spread evenly over its ink.
internal fun textShape(count: Int, text: TextLayoutResult, area: Rect): DropShape {
    val shape = DropShape(count)
    val width = text.size.width.coerceAtLeast(1)
    val height = text.size.height.coerceAtLeast(1)
    val image = ImageBitmap(width, height)
    CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(image), Size(width.toFloat(), height.toFloat())) {
        drawText(text, Color.White)
    }
    val pixels = IntArray(width * height)
    image.readPixels(pixels)
    fun inked(x: Int, y: Int) = x in 0 until width && y in 0 until height && pixels[y * width + x] ushr 24 > 127
    var filled = 0
    var left = width
    var right = 0
    var top = height
    var bottom = 0
    for (y in 0 until height step 2) {
        for (x in 0 until width step 2) {
            if (!inked(x, y)) continue
            filled++
            left = minOf(left, x)
            right = maxOf(right, x)
            top = minOf(top, y)
            bottom = maxOf(bottom, y)
        }
    }
    if (filled == 0) return shape
    // Rows shifted by half a step, closer together until there is a place for every drop.
    var gap = sqrt(filled * 4f / count) * 1.12f
    var places: List<Offset>
    do {
        places = buildList {
            var row = 0
            var y = top.toFloat()
            while (y <= bottom) {
                var x = left + if (row % 2 == 0) 0f else gap / 2
                while (x <= right) {
                    if (inked(x.toInt(), y.toInt())) add(Offset(x, y))
                    x += gap
                }
                y += gap * 0.87f
                row++
            }
        }
        gap *= 0.97f
    } while (places.size < count && gap > 1f)
    val scale = minOf(area.width / (right - left).coerceAtLeast(1), area.height / (bottom - top).coerceAtLeast(1))
    val startX = area.center.x - (right + left) / 2f * scale
    val startY = area.center.y - (bottom + top) / 2f * scale
    // Which place a drop takes is mixed up, so the drops cross each other on the way.
    val mixed = places.indices.sortedBy { chance(it, 3) }
    for (index in 0 until count) {
        val place = places[mixed[index % mixed.size]]
        val size = gap * scale * (0.42f + chance(index, 4) * 0.16f)
        shape.set(
            index,
            startX + place.x * scale,
            startY + place.y * scale,
            size,
            chance(index, 5).pow(3),
            chance(index, 6),
        )
    }
    return shape
}

// Where a day stands when each month is a row.
internal class DayGrid(area: Rect) {
    val cell = minOf(area.width / 31f, area.height / 12f)

    // The rows stand further apart where there is height to spare, as on a phone.
    private val row = minOf(area.height / 12f, cell * 2.3f)
    private val left = area.center.x - cell * 15.5f
    private val top = area.center.y - row * 6f

    fun at(month: Int, day: Int) = Offset(left + (day - 0.5f) * cell, top + (month - 0.5f) * row)
}

// One spot for each day with reading, and the more was read the more drops lie on it.
internal fun daysShape(count: Int, days: List<YearDay>, area: Rect): DropShape {
    val shape = DropShape(count)
    if (days.isEmpty()) return shape
    val grid = DayGrid(area)
    val most = days.maxOf { it.count }.toFloat()
    val shares = shares(count - days.size, days.map { it.count })
    for (index in 0 until count) {
        // The first drops give every day one, and the rest go where the most was read.
        val first = index < days.size
        val place = if (first) index else shares[index - days.size]
        val day = days[place]
        val at = grid.at(day.date.month, day.date.day)
        val much = sqrt(day.count / most)
        val away = if (first) 0f else grid.cell * 0.2f
        val turn = chance(index, 8) * FullTurn
        val radius = grid.cell * if (first) 0.2f + 0.2f * much else 0.1f + 0.1f * much
        shape.set(index, at.x + cos(turn) * away, at.y + sin(turn) * away, radius, much, place / days.size.toFloat())
    }
    return shape
}

// A circle painted in one stroke, wet and thick where the brush sets down and thin where it lifts, with a few splashes beside it.
internal fun circleShape(count: Int, area: Rect): DropShape {
    val shape = DropShape(count)
    val reach = minOf(area.width, area.height) * 0.4f
    for (index in 0 until count) {
        val along = (index + 0.5f) / count
        val turn = -2.1f + along * FullTurn * 0.93f
        val dry = (1f - along).pow(0.7f)
        val splash = chance(index, 9) > 0.95f
        val across = (chance(index, 10) - 0.5f) * reach * (0.07f + 0.27f * dry) * if (splash) 2.6f else 1f
        val far = reach * (1f + 0.035f * sin(turn * 2f + 0.6f)) + across
        val radius = reach * (0.012f + 0.034f * dry * (0.5f + chance(index, 11))) * if (splash) 0.6f else 1f
        shape.set(index, area.center.x + cos(turn) * far, area.center.y + sin(turn) * far, radius, 1f - dry, along)
    }
    return shape
}

// The middle of the pile of a month.
internal fun pileCenter(month: Int, area: Rect): Float = area.left + area.width * (month + 0.5f) / 12f

// Twelve piles, one for each month, with the busiest one in the accent.
internal fun pilesShape(count: Int, months: List<Int>, area: Rect): DropShape {
    val shape = DropShape(count)
    val shares = shares(count, months)
    val tallest = shares.groupBy { it }.maxOf { it.value.size }
    val busiest = months.indexOf(months.max())
    val wide = area.width / 12f * 0.78f
    // As few drops side by side as still let the tallest pile fit.
    var side = 1
    while (ceil(tallest / side.toFloat()) * wide / side > area.height) side++
    val drop = minOf(wide / side, area.height / 14f)
    val stacked = IntArray(12)
    for (index in 0 until count) {
        val month = shares[index]
        val place = stacked[month]++
        val row = place / side
        val x =
            pileCenter(month, area) + (place % side - (side - 1) / 2f) * drop + (chance(index, 12) - 0.5f) * drop * 0.2f
        val tone = if (month == busiest) 1f else chance(index, 13) * 0.3f
        // The lower ones land first, and the months follow one another.
        shape.set(
            index,
            x,
            area.bottom - (row + 0.5f) * drop,
            drop * 0.46f,
            tone,
            month / 24f + row * side / tallest.toFloat() * 0.5f,
        )
    }
    return shape
}

// The hours of the day around a clock, with midnight at the top, longer where more was read.
internal fun clockShape(count: Int, hours: List<Int>, area: Rect): DropShape {
    val shape = DropShape(count)
    val shares = shares(count, hours)
    val longest = shares.groupBy { it }.maxOf { it.value.size }
    val busiest = hours.indexOf(hours.max())
    val reach = minOf(area.width, area.height) * 0.5f
    val inner = reach * ClockInner
    val room = reach * (0.98f - ClockInner)
    // As many drops side by side as fit between two hours.
    var side = 1
    while (side < 5 &&
        (side + 1) * minOf(room * (side + 1) / longest, reach * 0.05f) < inner * FullTurn / 24f * 0.85f
    ) {
        side++
    }
    val drop = minOf(room * side / longest, reach * 0.05f)
    val stacked = IntArray(24)
    for (index in 0 until count) {
        val hour = shares[index]
        val place = stacked[hour]++
        val far = inner + (place / side + 0.5f) * drop
        val turn = hour / 24f * FullTurn - FullTurn / 4f
        val across = (place % side - (side - 1) / 2f) * drop
        shape.set(
            index,
            area.center.x + cos(turn) * far - sin(turn) * across,
            area.center.y + sin(turn) * far + cos(turn) * across,
            drop * 0.46f,
            if (hour == busiest) 1f else chance(index, 14) * 0.35f,
            hour / 24f,
        )
    }
    return shape
}

// How far out of the middle of the clock its hours begin.
internal const val ClockInner = 0.36f

// The drops around the cover of a title: a loose splash for the third, ribbons of ink that run past the second, and rays out of the first.
internal fun coverShape(count: Int, cover: Rect, area: Rect, place: Int): DropShape = when (place) {
    0 -> aroundShape(count, cover, rays = true)
    1 -> ribbonShape(count, cover, area)
    else -> aroundShape(count, cover, rays = false)
}

private fun aroundShape(count: Int, cover: Rect, rays: Boolean): DropShape {
    val shape = DropShape(count)
    val around = 2f * (cover.width + cover.height)
    for (index in 0 until count) {
        var along = chance(index, 15)
        if (rays) along = (along * 44).toInt() / 44f + (chance(index, 16) - 0.5f) * 0.004f
        var left = along.mod(1f) * around
        val edge = when {
            left < cover.width -> Offset(cover.left + left, cover.top)

            left < cover.width + cover.height -> Offset(cover.right, cover.top + left - cover.width)

            left < cover.width * 2 + cover.height -> {
                left -= cover.width + cover.height
                Offset(cover.right - left, cover.bottom)
            }

            else -> Offset(cover.left, cover.bottom - (left - cover.width * 2 - cover.height))
        }
        val out = edge - cover.center
        val way = out / out.getDistance().coerceAtLeast(1f)
        val away = chance(index, 17).pow(if (rays) 1.4f else 3f)
        // Shorter upward and downward, where the texts are.
        val room = 1f - 0.72f * abs(way.y)
        val at = edge + way * (cover.width * (0.05f + away * (if (rays) 0.68f else 0.4f) * room))
        shape.set(index, at.x, at.y, cover.width * (0.026f - 0.018f * away), 1f - away * 0.7f, away)
    }
    return shape
}

// Five ribbons that come out from behind the cover, spread out, and end in a point near the edge of the window.
private fun ribbonShape(count: Int, cover: Rect, area: Rect): DropShape {
    val shape = DropShape(count)
    val half = minOf(area.width * 0.55f, cover.width * 2.3f)
    // Most drops go where the cover does not hide them.
    val hidden = cover.width * 0.44f / half
    for (index in 0 until count) {
        val ribbon = index % 5
        val side = if (chance(index, 21) < 0.5f) -1f else 1f
        val out = chance(index, 18).pow(1.25f)
        val far = hidden + (1f - hidden) * out
        val full = sin((0.18f + 0.82f * out) * PI.toFloat())
        val swing = sin(far * 5.2f * side + ribbon * 0.35f) * cover.height * 0.15f
        val apart = (ribbon - 2) * cover.height * 0.17f * (1f - 0.55f * out)
        val loose = (chance(index, 19) - 0.5f) * cover.height * 0.075f * full
        shape.set(
            index,
            area.center.x + side * far * half,
            area.center.y + swing + apart + loose,
            cover.width * (0.009f + 0.026f * full * (0.4f + 0.6f * chance(index, 20))),
            if (ribbon % 2 == 0) 0.95f else 0.3f,
            out,
        )
    }
    return shape
}

// A blot that is closed in its middle and falls apart into splashes toward its edge.
internal fun blotShape(count: Int, area: Rect): DropShape {
    val shape = DropShape(count)
    for (index in 0 until count) {
        val turn = chance(index, 22) * FullTurn
        val out = chance(index, 23)
        val uneven = 1f + 0.16f * sin(turn * 5f) + 0.08f * sin(turn * 11f)
        val radius = area.width * (0.13f - 0.115f * out.pow(1.6f)) * (0.6f + 0.4f * chance(index, 24))
        val x = area.center.x + cos(turn) * area.width * 0.47f * out * uneven
        val y = area.center.y + sin(turn) * area.height * 0.4f * out * uneven
        shape.set(index, x, y, radius, 0f, 0f)
    }
    return shape
}

// Hands the drops out by how much each part holds, so a part with twice as much gets twice as many.
private fun shares(drops: Int, parts: List<Int>): IntArray {
    val total = parts.sum().coerceAtLeast(1)
    val out = IntArray(drops.coerceAtLeast(0))
    var part = 0
    var upTo = parts.firstOrNull() ?: 0
    for (index in out.indices) {
        val at = (index + 0.5f) * total / drops
        while (at > upTo && part < parts.lastIndex) upTo += parts[++part]
        out[index] = part
    }
    return out
}
