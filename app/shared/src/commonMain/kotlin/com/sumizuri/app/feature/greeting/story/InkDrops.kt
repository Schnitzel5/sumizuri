package com.sumizuri.app.feature.greeting.story

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.pow
import kotlin.math.sin

// How the drops travel to their next places: how long the first one waits, how far apart the first and the last set off, and how long one is on its way.
internal enum class DropMotion(val wait: Float, val spread: Float, val takes: Float) {
    // Thrown out of the splash of the first big drop.
    Burst(0.72f, 0.45f, 1.5f),

    // Along wide curves, all at about the same time.
    Swirl(0f, 0.55f, 1.35f),

    // One after the other in the order of the shape, as a brush paints it.
    Brush(0f, 1.5f, 0.8f),

    // Up over the top, then down with a small bounce.
    Fall(0f, 1f, 1.5f),
    ;

    val seconds: Float get() = wait + spread + takes
}

// Where each drop rests in one step: its middle, its size, how much of the accent it holds, and when it sets off, from 0 for the first to 1 for the last.
internal class DropShape(count: Int) {
    val x = FloatArray(count)
    val y = FloatArray(count)
    val radius = FloatArray(count)
    val tone = FloatArray(count)
    val order = FloatArray(count)

    fun set(index: Int, x: Float, y: Float, radius: Float, tone: Float, order: Float) {
        this.x[index] = x
        this.y[index] = y
        this.radius[index] = radius
        this.tone[index] = tone
        this.order[index] = order
    }
}

// Draws the drops where they rest, for a picture that does not move.
internal fun DropShape.drawStill(scope: DrawScope, ink: Color, accent: Color) = with(scope) {
    for (index in x.indices) drawCircle(lerp(ink, accent, tone[index]), radius[index], Offset(x[index], y[index]))
}

// A number between 0 and 1 that is always the same for the same drop, so a shape comes out the same each time.
internal fun chance(index: Int, salt: Int): Float = (sin(index * 12.9898f + salt * 78.233f) * 43_758.547f).mod(1f)

// How many shades between ink and accent the drops are drawn in.
private const val Shades = 8

// The drops of the whole show. They are the same ones in every step and only move, starting from wherever they are when the next step begins.
internal class InkDrops(val count: Int) {
    private val now = DropShape(count)
    private val from = DropShape(count)
    private var to = DropShape(count)
    private var motion = DropMotion.Swirl

    // How far each drop leans out of the straight way and over the top, which stays the same for the whole show.
    private val lean = FloatArray(count) { chance(it, 30) - 0.5f }
    private val lift = FloatArray(count) { 0.03f + chance(it, 31) * 0.1f }
    private val paint = Paint()
    private var spotX = 0f
    private var spotY = 0f

    // Puts every drop in one spot with no size, out of which the first step throws them.
    fun gather(at: Offset) {
        for (index in 0 until count) now.set(index, at.x, at.y, 0f, 1f, 0f)
    }

    fun aim(shape: DropShape, motion: DropMotion) {
        for (index in 0 until count) {
            from.set(index, now.x[index], now.y[index], now.radius[index], now.tone[index], 0f)
        }
        to = shape
        this.motion = motion
    }

    // Draws the drops as they are so many seconds into the step. A drop on its way is a short stroke, and one at rest is a dot that floats a little.
    fun draw(scope: DrawScope, seconds: Float, life: Float, ink: Color, accent: Color, alpha: Float) = with(scope) {
        val colors = Array(Shades) { lerp(ink, accent, it / (Shades - 1f)).copy(alpha = alpha) }
        val float = 0.7f.dp.toPx()
        val longest = 26.dp.toPx()
        val canvas = drawContext.canvas
        for (index in 0 until count) {
            val way = progress(index, seconds)
            val eased = smooth(way)
            val radius = from.radius[index] + (to.radius[index] - from.radius[index]) * eased
            val tone = from.tone[index] + (to.tone[index] - from.tone[index]) * eased
            place(index, way, size.height)
            val x = spotX
            val y = spotY
            now.set(index, x, y, radius, tone, 0f)
            if (radius < 0.15f) continue
            val color = colors[(tone * (Shades - 1)).toInt().coerceIn(0, Shades - 1)]
            if (way > 0f && way < 1f) {
                place(index, (way - 0.045f).coerceAtLeast(0f), size.height)
                // A fast drop leaves a longer stroke, but never one that hides the others.
                val back = Offset(spotX - x, spotY - y)
                val long = back.getDistance()
                if (long > 1f) {
                    // A turned box with round ends, since many of those are drawn at once and slanted lines are not.
                    val half = radius * 0.85f
                    paint.color = color
                    canvas.save()
                    canvas.translate(x, y)
                    canvas.rotate(atan2(back.y, back.x) * 180f / PI.toFloat())
                    canvas.drawRoundRect(-half, -half, minOf(long, longest) + half, half, half, half, paint)
                    canvas.restore()
                    continue
                }
            }
            val calm = eased * float
            val at = Offset(x + sin(life * 0.9f + index) * calm, y + sin(life * 1.1f + index * 1.7f) * calm)
            drawCircle(color, radius, at)
        }
    }

    private fun progress(index: Int, seconds: Float): Float =
        ((seconds - motion.wait - to.order[index] * motion.spread) / motion.takes).coerceIn(0f, 1f)

    // Writes where a drop is on its way into the spot, so no object is made for each of them in every frame.
    private fun place(index: Int, way: Float, height: Float) {
        val startX = from.x[index]
        val startY = from.y[index]
        val dx = to.x[index] - startX
        val dy = to.y[index] - startY
        if (motion == DropMotion.Fall) {
            spotX = startX + dx * smooth((way / 0.5f).coerceAtMost(1f))
            val over = -height * lift[index]
            spotY = if (way < 0.4f) {
                startY + (over - startY) * smooth(way / 0.4f)
            } else {
                over + (to.y[index] - over) * bounce((way - 0.4f) / 0.6f)
            }
            return
        }
        val eased = smooth(way)
        val bend = sin(eased * PI.toFloat()) * lean[index] * if (motion == DropMotion.Burst) 1.5f else 0.9f
        spotX = startX + dx * eased - dy * bend
        spotY = startY + dy * eased + dx * bend
    }
}

internal fun smooth(way: Float): Float = if (way < 0.5f) 4f * way * way * way else 1f - (-2f * way + 2f).pow(3) / 2f

// Falls, touches down, and springs back up twice, lower each time.
private fun bounce(way: Float): Float = when {
    way < 0.62f -> (way / 0.62f).pow(2)
    way < 0.86f -> 1f - 0.07f * (1f - ((way - 0.74f) / 0.12f).pow(2))
    way < 1f -> 1f - 0.02f * (1f - ((way - 0.93f) / 0.07f).pow(2))
    else -> 1f
}
