package com.sumizuri.app.ui.theme.background

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.IntSize
import kotlin.math.ceil

// How strong the colors behind glass are on a dark page and on a light one.
private const val DarkGlow = 0.36f
private const val LightGlow = 0.34f

// How far the patches beside the first one are turned from its color.
private const val GlowTurn = 38f

// How many times smaller the picture of the light is than the page. It has no edges, so nothing is lost.
private const val Shrink = 12f

// The yellows, which turn to a muddy olive on a dark page.
private val Muddy = 38f..105f

// The colors of the light behind glass: the accent of the theme with the most color in it, and one to each side of it, so they always go together.
internal fun glowColors(scheme: ColorScheme, dark: Boolean): List<Color> {
    val accents = listOf(scheme.primary, scheme.tertiary, scheme.secondary)
    val base = accents.maxBy { it.spread() * if (dark && it.hue() in Muddy) 0.1f else 1f }
    val pure = (base.spread() * 2.6f).coerceAtMost(0.62f)
    fun turned(by: Float) = Color.hsl(
        (base.hue() + by + 360f) % 360f,
        pure,
        if (dark) 0.5f else 0.62f,
        if (dark) DarkGlow else LightGlow,
    )
    return listOf(turned(0f), turned(GlowTurn), turned(-GlowTurn))
}

// The page with three wide patches of soft light on it, so the cards and bars of glass have some color to let through. They stand still, so they are drawn once into a small picture, which is stretched over the page and costs hardly more than a plain color.
internal fun Modifier.glowBackground(page: Color, colors: List<Color>, strength: Float): Modifier = drawWithCache {
    val small = Size(ceil(size.width / Shrink).coerceAtLeast(1f), ceil(size.height / Shrink).coerceAtLeast(1f))
    val picture = ImageBitmap(small.width.toInt(), small.height.toInt())
    CanvasDrawScope().draw(this, layoutDirection, Canvas(picture), small) {
        drawRect(page)
        drawGlow(colors, strength)
    }
    val whole = IntSize(ceil(size.width).toInt(), ceil(size.height).toInt())
    onDrawBehind { drawImage(picture, dstSize = whole, filterQuality = FilterQuality.Low) }
}

private fun DrawScope.drawGlow(colors: List<Color>, strength: Float) {
    val reach = maxOf(size.width, size.height)
    patch(colors[0], strength, Offset(size.width * 0.88f, size.height * 0.08f), reach * 0.52f)
    patch(colors[1], strength, Offset(size.width * 0.04f, size.height * 0.48f), reach * 0.46f)
    patch(colors[2], strength, Offset(size.width * 0.8f, size.height * 0.95f), reach * 0.5f)
}

private fun DrawScope.patch(color: Color, strength: Float, at: Offset, reach: Float) {
    val full = color.copy(alpha = (color.alpha * strength).coerceAtMost(1f))
    drawCircle(
        Brush.radialGradient(
            0f to full,
            0.45f to full.copy(alpha = full.alpha * 0.45f),
            1f to full.copy(alpha = 0f),
            center = at,
            radius = reach,
        ),
        reach,
        at,
    )
}

// How much color there is in a color, from nothing in a gray.
private fun Color.spread(): Float = maxOf(red, green, blue) - minOf(red, green, blue)

// Where a color lies on the wheel of colors, in degrees.
private fun Color.hue(): Float {
    val top = maxOf(red, green, blue)
    val spread = spread()
    if (spread == 0f) return 0f
    val part = when (top) {
        red -> ((green - blue) / spread + 6f) % 6f
        green -> (blue - red) / spread + 2f
        else -> (red - green) / spread + 4f
    }
    return part * 60f
}
