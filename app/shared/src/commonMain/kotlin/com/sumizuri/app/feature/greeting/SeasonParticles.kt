package com.sumizuri.app.feature.greeting

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sumizuri.app.data.LocalAppContainer
import com.sumizuri.app.data.model.GreetingKind
import com.sumizuri.app.data.model.greetingOn
import com.sumizuri.app.data.model.stats.dayOf
import com.sumizuri.app.data.settings.SettingKey
import com.sumizuri.app.data.text.nowMillis
import com.sumizuri.app.ui.theme.LocalReduceMotion
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

// How long flakes keep starting, how long the slowest one falls, and so how long the snow is there in all.
private const val SnowStarts = 22f
private const val SlowestFall = 13f
private const val SnowSeconds = SnowStarts + SlowestFall

// How many fireworks go up, the time between two of them, how long one is seen, and so how long the show is.
private const val Bursts = 11
private const val BurstGap = 0.9f
private const val BurstSeconds = 2.4f
private const val FireworkSeconds = Bursts * BurstGap + BurstSeconds
private const val Sparks = 54

// How long the particles take to come and go when a page hides them or they are turned off.
private const val FadeMs = 350

// Gold, rose and blue, which stand out on light and dark pages alike. The color of the theme joins them.
private val FireworkColors = listOf(Color(0xFFE0A526), Color(0xFFD9599B), Color(0xFF4F86E8))

// Whether the particles were shown since the app started, so they come once and not with every return to it.
private object SeasonShow {
    var done = false
}

// Snow over the whole app on the holidays and fireworks at New Year, for a short while after the app opens. They take no taps, wait while the reader or the player is open, and never come with motion or greetings turned off.
@Composable
fun SeasonParticles(show: Boolean, bottom: Dp, modifier: Modifier = Modifier) {
    val container = LocalAppContainer.current
    val greeting = remember { greetingOn(dayOf(nowMillis())) } ?: return
    val on by remember(container) {
        container.settings.flag(SettingKey.Greetings, true)
    }.collectAsStateWithLifecycle(false)
    // Counts as off until it is read, so nothing falls for a moment in a season that was turned off.
    val off by remember(container) {
        container.settings.text(SettingKey.GreetingOff)
    }.collectAsStateWithLifecycle(greeting.mark)
    var over by remember { mutableStateOf(SeasonShow.done) }
    // Kept while the particles wait, so they go on where they were.
    var seconds by remember { mutableFloatStateOf(0f) }
    val going = show && on && off != greeting.mark
    val strength by animateFloatAsState(if (going) 1f else 0f, tween(FadeMs))
    if (over || LocalReduceMotion.current || (!going && strength == 0f)) return
    val length = if (greeting.kind == GreetingKind.NewYear) FireworkSeconds else SnowSeconds
    LaunchedEffect(going) {
        if (!going) return@LaunchedEffect
        val from = seconds
        var start = 0L
        while (seconds < length) {
            withFrameNanos { now ->
                if (start == 0L) start = now
                seconds = from + (now - start) / 1_000_000_000f
            }
        }
        SeasonShow.done = true
        over = true
    }
    Box(modifier.fillMaxSize()) {
        ParticleCanvas(greeting.kind, { seconds }, Modifier.graphicsLayer { alpha = strength })
        SeasonNotice(greeting, going, Modifier.align(Alignment.BottomCenter).padding(bottom = bottom))
    }
}

// The particles as they are at one second of the show.
@Composable
internal fun ParticleCanvas(kind: GreetingKind, seconds: () -> Float, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    // White flakes hardly show on a light page, so there each has a soft shadow of ink.
    val shade = if (colors.background.luminance() > 0.5f) colors.primary else Color.Transparent
    val sparks = remember(colors) { FireworkColors + colors.primary }
    Spacer(
        modifier.fillMaxSize().drawWithCache {
            val snow = if (kind == GreetingKind.Holidays) Snow(size, this, shade) else null
            onDrawBehind { snow?.draw(this, seconds()) ?: drawFireworks(seconds(), sparks) }
        },
    )
}

// A number between 0 and 1 that is always the same for the same place in the list, so the particles are spread out without any of them being kept.
private fun scatter(index: Int, salt: Int): Float = (sin(index * 12.9898f + salt * 78.233f) * 43_758.547f).mod(1f)

// The flakes for a page of one size. What stays the same for a flake is worked out once, and so is the picture of a crystal, which many flakes share.
private class Snow(private val size: Size, density: Density, private val shade: Color) {
    private val dp = density.density
    private val count = (size.width / dp * size.height / dp / 1_700f).toInt().coerceIn(120, 420)
    private val near = FloatArray(count) { scatter(it, 1).pow(1.7f) }
    private val starts = FloatArray(count) { scatter(it, 2) * SnowStarts }
    private val across = FloatArray(count) { scatter(it, 3) * size.width }
    private val swing = FloatArray(count) { 0.7f + scatter(it, 4) }
    private val spin = FloatArray(count) { 0.4f + scatter(it, 9) }
    private val onLight = shade.alpha > 0f
    private val crystal = crystalPicture(LargestFlake * dp, dp, shade)
    private val paint = Paint().apply { filterQuality = FilterQuality.Medium }

    // Each flake falls once from over the top to under the bottom. The near ones are bigger, clearer and quicker than the far ones.
    fun draw(scope: DrawScope, seconds: Float) = with(scope) {
        for (index in 0 until count) {
            val close = near[index]
            val along = (seconds - starts[index]) / (SlowestFall - close * 6f)
            if (along <= 0f || along >= 1f) continue
            val wind = sin(seconds * 0.35f + index * 0.02f) * 14f * dp * (0.4f + close)
            val sway = sin(seconds * swing[index] + index) * (5f + 9f * close) * dp
            val at = Offset(across[index] + wind + sway, along * (size.height + 24f * dp) - 12f * dp)
            // The last stretch fades, so the flakes melt into the bottom.
            val melt = ((1f - along) / 0.12f).coerceAtMost(1f)
            val radius = (1.2f + close * 2.8f) * dp
            // The nearest ones are close enough to see their shape.
            if (close > 0.62f) {
                drawCrystal(at, radius * 1.9f / (LargestFlake * dp), seconds * spin[index] + index, melt)
                continue
            }
            if (onLight) drawCircle(shade, radius + 0.9f * dp, at, alpha = 0.2f * melt)
            drawCircle(Color.White, radius, at, alpha = (if (onLight) 0.95f else 0.25f + close * 0.5f) * melt)
        }
    }

    private fun DrawScope.drawCrystal(at: Offset, scale: Float, turn: Float, melt: Float) {
        val canvas = drawContext.canvas
        paint.alpha = melt
        canvas.save()
        canvas.translate(at.x, at.y)
        canvas.rotate(turn * 180f / PI.toFloat())
        canvas.scale(scale, scale)
        canvas.drawImage(crystal, Offset(-crystal.width / 2f, -crystal.height / 2f), paint)
        canvas.restore()
    }
}

// How far the arms of the largest crystal reach, in dp.
private const val LargestFlake = 7.6f

// A flake with six arms, each with a pair of short twigs. On a light page it has a shadow of ink under it.
private fun crystalPicture(reach: Float, dp: Float, shade: Color): ImageBitmap {
    val side = ((reach + 2f * dp) * 2f).roundToInt()
    val image = ImageBitmap(side, side)
    val onLight = shade.alpha > 0f
    CanvasDrawScope().draw(Density(dp), LayoutDirection.Ltr, Canvas(image), Size(side.toFloat(), side.toFloat())) {
        if (onLight) drawArms(reach, 2.8f * dp, shade.copy(alpha = 0.3f))
        drawArms(reach, 1.2f * dp, Color.White.copy(alpha = if (onLight) 1f else 0.8f))
    }
    return image
}

private fun DrawScope.drawArms(reach: Float, width: Float, color: Color) {
    val path = Path()
    for (arm in 0 until 6) {
        val angle = arm * PI.toFloat() / 3f
        val way = Offset(cos(angle), sin(angle))
        val end = center + way * reach
        path.moveTo(center.x, center.y)
        path.lineTo(end.x, end.y)
        val from = center + way * (reach * 0.55f)
        for (lean in floatArrayOf(angle - 0.8f, angle + 0.8f)) {
            path.moveTo(from.x, from.y)
            path.lineTo(from.x + cos(lean) * reach * 0.35f, from.y + sin(lean) * reach * 0.35f)
        }
    }
    drawPath(path, color, style = Stroke(width, cap = StrokeCap.Round))
}

private fun DrawScope.drawFireworks(seconds: Float, colors: List<Color>) {
    val reach = minOf(size.width, size.height) * 0.36f
    for (burst in 0 until Bursts) {
        val age = seconds - burst * BurstGap
        if (age <= 0f || age >= BurstSeconds) continue
        // One goes up on the left, the next on the right, so the sky fills evenly.
        val side = if (burst % 2 == 0) 0f else 0.5f
        val center = Offset(
            size.width * (0.08f + side + scatter(burst, 5) * 0.34f),
            size.height * (0.14f + scatter(burst, 6) * 0.38f),
        )
        drawBurst(burst, age, center, reach * (0.6f + scatter(burst, 7) * 0.4f), colors)
    }
}

// The sparks of one firework, which shoot out, are slowed by the air, sink, and fade with a short tail behind each.
private fun DrawScope.drawBurst(burst: Int, age: Float, center: Offset, reach: Float, colors: List<Color>) {
    val fade = (1f - age / BurstSeconds).coerceIn(0f, 1f)
    val color = colors[burst % colors.size]
    val other = colors[(burst + 1) % colors.size]
    for (spark in 0 until Sparks) {
        val angle = spark * 2f * PI.toFloat() / Sparks + scatter(spark, burst + 8) * 0.1f
        val far = reach * sqrt(0.12f + 0.88f * scatter(spark, burst + 20))
        val head = sparkAt(center, angle, far, age, reach)
        val tail = sparkAt(center, angle, far, (age - 0.09f).coerceAtLeast(0f), reach)
        val glint = if (age > 1.1f) 0.55f + 0.45f * sin(age * 26f + spark) else 1f
        drawLine(
            (if (spark % 3 == 0) other else color).copy(alpha = (0.95f * fade * glint).coerceIn(0f, 1f)),
            tail,
            head,
            (1.4f + 1.2f * fade).dp.toPx(),
            StrokeCap.Round,
        )
    }
}

private fun sparkAt(center: Offset, angle: Float, far: Float, age: Float, reach: Float): Offset {
    val out = far * (1f - exp(-3.2f * age))
    return center + Offset(cos(angle) * out, sin(angle) * out + reach * 0.09f * age * age)
}
