package com.sumizuri.app.feature.greeting.story

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import com.sumizuri.app.data.model.stats.YearReading
import com.sumizuri.app.shared.resources.Res
import com.sumizuri.app.shared.resources.close
import com.sumizuri.app.shared.resources.year_story_next
import com.sumizuri.app.shared.resources.year_story_skip
import com.sumizuri.app.ui.kit.art.InkTextButton
import com.sumizuri.app.ui.language.stringResource
import com.sumizuri.app.ui.theme.LocalReduceMotion
import kotlinx.coroutines.delay
import kotlin.math.sin

// Far enough into any step that everything has settled, which is all that is shown with less motion.
private const val Settled = 60f

// The year told step by step. The same drops of ink fly from one shape into the next, from the number of the year to the title that was read most.
@Composable
internal fun YearStory(reading: YearReading, onDone: () -> Unit, onClose: () -> Unit) {
    val still = LocalReduceMotion.current
    val steps = remember(reading) { storySteps(reading) }
    val drops = remember(reading) { InkDrops(dropsFor(reading)) }
    var step by rememberSaveable { mutableIntStateOf(0) }
    var seconds by remember { mutableFloatStateOf(if (still) Settled else 0f) }
    var life by remember { mutableFloatStateOf(0f) }
    var held by remember { mutableStateOf(false) }
    val done by rememberUpdatedState(onDone)
    val density = LocalDensity.current
    val focus = remember { FocusRequester() }

    // The new step begins where the drops are now. The step and its time change together, so no frame sees one without the other.
    fun go(to: Int) {
        if (to > steps.lastIndex) return done()
        if (to < 0) return
        step = to
        seconds = if (still) Settled else 0f
    }
    Box(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .onPreviewKeyEvent { event ->
                val by = when (event.key) {
                    Key.DirectionRight, Key.Spacebar, Key.Enter, Key.DirectionCenter -> 1
                    Key.DirectionLeft -> -1
                    else -> return@onPreviewKeyEvent false
                }
                if (event.type == KeyEventType.KeyDown) go(step + by)
                true
            }.focusRequester(focus)
            .focusable(),
    ) {
        LaunchedEffect(Unit) { focus.requestFocus() }
        LaunchedEffect(still, steps) {
            if (still) return@LaunchedEffect
            var last = 0L
            while (true) {
                withFrameNanos { now ->
                    // A frame that took long moves the show on only a little, so nothing is jumped over.
                    val passed = if (last == 0L) 0f else ((now - last) / 1_000_000_000f).coerceAtMost(0.05f)
                    last = now
                    if (!held) {
                        seconds += passed
                        life += passed
                        if (seconds >= steps[step].seconds) go(step + 1)
                    }
                }
            }
        }
        val next = stringResource(Res.string.year_story_next)
        BoxWithConstraints(
            Modifier
                .fillMaxSize()
                .semantics {
                    onClick(next) {
                        go(step + 1)
                        true
                    }
                }.pointerInput(steps) {
                    detectTapGestures(
                        onPress = {
                            held = true
                            tryAwaitRelease()
                            held = false
                        },
                        // A long press only holds the show still.
                        onLongPress = {},
                        onTap = { go(step + if (it.x < size.width * 0.28f) -1 else 1) },
                    )
                }.pointerInput(steps) {
                    var way = 0f
                    detectHorizontalDragGestures(
                        onDragStart = { way = 0f },
                        onDragEnd = { if (kotlin.math.abs(way) > 40.dp.toPx()) go(step + if (way < 0f) 1 else -1) },
                    ) { _, by -> way += by }
                },
        ) {
            val size = Size(constraints.maxWidth.toFloat(), constraints.maxHeight.toFloat())
            val room = remember(size, density) { StoryRoom(size, density) }
            CoversAhead(reading, room)
            StoryCanvas(steps, step, reading, drops, room, { seconds }, { life })
            AnimatedContent(
                step,
                transitionSpec = { fadeIn(tween(200)) togetherWith fadeOut(tween(260)) },
            ) { shown ->
                // The texts of a step that is leaving stay as they were, while the time already runs for the next one.
                StepWords(steps[shown], reading, room) { if (shown == step) seconds else Settled }
            }
        }
        Column(Modifier.windowInsetsPadding(WindowInsets.safeDrawing).padding(horizontal = 16.dp, vertical = 8.dp)) {
            StepStrokes(steps, step) { seconds }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Spacer(Modifier.weight(1f))
                InkTextButton(onDone) { Text(stringResource(Res.string.year_story_skip)) }
                IconButton(onClose) { Icon(Icons.Outlined.Close, stringResource(Res.string.close)) }
            }
        }
    }
}

// The drops with the light of their step behind them.
@Composable
private fun StoryCanvas(
    steps: List<StoryStep>,
    step: Int,
    reading: YearReading,
    drops: InkDrops,
    room: StoryRoom,
    seconds: () -> Float,
    life: () -> Float,
) {
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer(cacheSize = 0)
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val scenes = remember(steps, room) { HashMap<Int, StoryScene>() }

    fun scene(of: Int) = scenes.getOrPut(of) {
        sceneOf(steps[of], reading, drops.count, room, measurer, type.displayLarge, type.labelMedium, density)
    }
    // The next step is worked out while the drops rest, so none of them waits for it as they set off.
    LaunchedEffect(step, room) {
        delay(((steps[step].kind.motion.seconds + 0.3f) * 1000).toLong())
        if (step < steps.lastIndex) scene(step + 1)
    }
    // Taken once for each step and size, and the drops set off for it from wherever they are.
    val scene = remember(step, room) {
        scene(step).also {
            if (step == 0 && seconds() < DropMotion.Burst.wait) drops.gather(room.area.center)
            drops.aim(it.shape, steps[step].kind.motion)
        }
    }
    val accent by animateColorAsState(steps[step].accent, tween(900))
    Canvas(Modifier.fillMaxSize()) {
        val at = seconds()
        drawLight(accent, life())
        val shown = smooth(((at - 0.6f) / 0.8f).coerceIn(0f, 1f))
        for (spot in scene.faint) drawCircle(colors.onBackground, scene.faintSize, spot, alpha = 0.16f * shown)
        if (step == 0) drawFirstDrop(at, room.area.center, accent)
        drops.draw(this, at, life(), colors.onBackground, accent, 0.92f)
        for (mark in scene.marks) {
            val middle = Offset(mark.text.size.width / 2f, mark.text.size.height / 2f)
            drawText(mark.text, colors.onSurfaceVariant, mark.at - middle, alpha = shown)
        }
    }
}

// Two soft lights in the color of the step that drift slowly over the page.
private fun DrawScope.drawLight(accent: Color, life: Float) {
    val reach = maxOf(size.width, size.height) * 0.55f
    for (light in 0..1) {
        val turn = life * 0.16f + light * 3.1f
        val center = Offset(
            size.width * (0.5f + 0.38f * sin(turn)),
            size.height * (0.5f + 0.34f * sin(turn * 1.3f + 1f)),
        )
        val brush = Brush.radialGradient(listOf(accent.copy(alpha = 0.16f), Color.Transparent), center, reach)
        drawCircle(brush, reach, center)
    }
}

// The one big drop the show begins with. It falls into the middle and sends out rings.
private fun DrawScope.drawFirstDrop(seconds: Float, center: Offset, color: Color) {
    val lands = DropMotion.Burst.wait
    if (seconds < lands) {
        val way = seconds / lands
        val y = -40.dp.toPx() + (center.y + 40.dp.toPx()) * way * way
        val long = 34.dp.toPx() * way
        drawLine(
            color.copy(alpha = 0.5f),
            Offset(center.x, y - long),
            Offset(center.x, y),
            7.dp.toPx(),
            StrokeCap.Round,
        )
        drawCircle(color, 10.dp.toPx(), Offset(center.x, y))
        return
    }
    for (ring in 0..2) {
        val way = (seconds - lands - ring * 0.18f) / 1.5f
        if (way <= 0f || way >= 1f) continue
        val out = 1f - (1f - way) * (1f - way)
        val wide = size.minDimension * (0.55f + ring * 0.12f) * out
        drawOval(
            color.copy(alpha = 0.5f * (1f - way)),
            center - Offset(wide, wide * 0.42f),
            Size(wide * 2f, wide * 0.84f),
            style = Stroke((5f * (1f - way) + 0.5f).dp.toPx()),
        )
    }
}

// A stroke for each step at the top, which fills as the step goes by.
@Composable
private fun StepStrokes(steps: List<StoryStep>, step: Int, seconds: () -> Float) {
    val ink = MaterialTheme.colorScheme.onBackground
    Canvas(Modifier.fillMaxWidth().height(4.dp)) {
        val gap = 6.dp.toPx()
        val wide = (size.width - gap * (steps.size - 1)) / steps.size
        val middle = size.height / 2f
        for (index in steps.indices) {
            val left = index * (wide + gap) + middle
            val right = left + wide - size.height
            drawLine(ink.copy(alpha = 0.18f), Offset(left, middle), Offset(right, middle), size.height, StrokeCap.Round)
            val way = when {
                index < step -> 1f
                index > step -> 0f
                else -> (seconds() / steps[step].seconds).coerceIn(0f, 1f)
            }
            if (way > 0f) {
                val end = Offset(left + (right - left) * way, middle)
                drawLine(ink.copy(alpha = 0.85f), Offset(left, middle), end, size.height, StrokeCap.Round)
            }
        }
    }
}
