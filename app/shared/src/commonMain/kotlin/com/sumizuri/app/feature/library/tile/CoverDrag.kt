package com.sumizuri.app.feature.library.tile

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import com.sumizuri.app.data.model.Title
import com.sumizuri.app.data.model.library.Category
import com.sumizuri.app.shared.resources.Res
import com.sumizuri.app.shared.resources.library_drop_on_shelf
import com.sumizuri.app.ui.kit.cover.CoverArt
import com.sumizuri.app.ui.kit.page.keptNavigationBars
import com.sumizuri.app.ui.kit.scroll.MouseDragClaim
import com.sumizuri.app.ui.language.stringResource
import com.sumizuri.app.ui.motion.AppMotion
import com.sumizuri.app.ui.motion.Rise
import com.sumizuri.app.ui.motion.motionMs

// The size of the cover that follows the pointer, and how much of it stays while it is over a shelf, so the name of the shelf is not hidden.
private val CarriedWidth = 72.dp
private const val OverShelf = 0.72f

// Covers being dragged onto a shelf: the titles they carry, where the pointer is on the window, and where each shelf they can be dropped on sits.
@Stable
class CoverDrag {
    var titles by mutableStateOf<List<Title>>(emptyList())
    var at by mutableStateOf(Offset.Zero)
    val shelves = mutableStateMapOf<Long, Rect>()

    val active: Boolean get() = titles.isNotEmpty()

    // The shelf under the pointer, if any.
    fun over(): Long? = if (active) shelves.entries.firstOrNull { it.value.contains(at) }?.key else null
}

// The shelves that take all of these titles: those for every kind, and those for the one kind the titles are of.
private fun List<Category>.taking(titles: List<Title>): List<Category> =
    filter { shelf -> shelf.id >= 0 && (shelf.kind == null || titles.all { it.kind == shelf.kind }) }

// Waits for a press to become a long one, and gives the place on the window it is held at, or null when it ends, moves or is taken first. The cover waits for the same long press and claims what follows it, so this looks at every event before the cover does and never loses the press to it.
private suspend fun AwaitPointerEventScope.heldAt(down: PointerInputChange, origin: Array<Offset>): Offset? {
    val start = origin[0] + down.position
    val ended = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
        while (true) {
            val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id }
            if (change == null || !change.pressed || change.isConsumed) break
            if ((origin[0] + change.position - start).getDistance() > viewConfiguration.touchSlop) break
        }
        true
    }
    return if (ended == null) start else null
}

// Lets a cover be picked up with a long press and moved onto a shelf without lifting the finger or the button. It carries itself and the titles given when it is lifted. A cover that is only held stays where it is, and nothing is lifted while there is no shelf to drop it on.
@Composable
internal fun Modifier.coverDrag(
    drag: CoverDrag,
    title: Title,
    shelves: List<Category>,
    onLift: () -> List<Title>,
    onDrop: (Set<Long>, Category) -> Unit,
): Modifier {
    // The gesture goes on while the page changes under it, so it asks for these as they are now.
    val places by rememberUpdatedState(shelves)
    val lift by rememberUpdatedState(onLift)
    val drop by rememberUpdatedState(onDrop)
    // Kept outside the state of the page, since it changes on every frame of a scroll and only the drag reads it.
    val origin = remember { arrayOf(Offset.Zero) }
    return onGloballyPositioned { origin[0] = it.positionInRoot() }.pointerInput(title.id) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            // Measured on the window, since the page can move under the finger when the picking starts.
            val start = heldAt(down, origin) ?: return@awaitEachGesture
            MouseDragClaim.claim(down.id)
            try {
                // The long press of the cover claims the rest of the press for itself, so the moves are taken before it sees them.
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                    if (!change.pressed) {
                        // A press the system took away is not a drop.
                        val shelf = if (change.isConsumed) null else drag.over()
                        places
                            .taking(
                                drag.titles,
                            ).firstOrNull { it.id == shelf }
                            ?.let { drop(drag.titles.map { t -> t.id }.toSet(), it) }
                        break
                    }
                    val place = origin[0] + change.position
                    drag.at = place
                    val far = (place - start).getDistance() > viewConfiguration.touchSlop
                    if (!drag.active && far && places.taking(listOf(title)).isNotEmpty()) {
                        drag.titles = listOf(title) + lift().filter { it.id != title.id }
                    }
                    // Until something is lifted the press stays with the cover, which picks the title.
                    if (drag.active) change.consume()
                }
            } finally {
                drag.titles = emptyList()
            }
        }
    }
}

// What shows while covers are dragged: the first cover above the pointer, and the shelves to drop them on rising from the bottom, with the one under the pointer lit. Both leave with a short movement, for which the last titles are kept. The place of the box this sits in is taken away, since the pointer is measured on the window.
@Composable
internal fun CoverDragLayer(drag: CoverDrag, shelves: List<Category>, modifier: Modifier = Modifier) {
    var corner by remember { mutableStateOf(Offset.Zero) }
    val kept = remember { arrayOf(emptyList<Title>()) }
    if (drag.active) kept[0] = drag.titles
    val titles = kept[0]
    // A small tick is felt each time the pointer comes over another shelf.
    val touch = LocalHapticFeedback.current
    val over by remember { derivedStateOf { drag.over() } }
    LaunchedEffect(over) { if (over != null) touch.performHapticFeedback(HapticFeedbackType.SegmentTick) }
    Box(modifier.onGloballyPositioned { corner = it.positionInRoot() }) {
        Rise(drag.active, Modifier.align(Alignment.BottomCenter)) {
            DropShelves(drag, shelves.taking(titles), over)
        }
        val ms = motionMs(AppMotion.Fast)
        val size by animateFloatAsState(if (over != null) OverShelf else 1f, tween(ms), label = "carried")
        AnimatedVisibility(
            drag.active,
            Modifier.width(CarriedWidth).graphicsLayer {
                val local = drag.at - corner
                translationX = local.x - this.size.width / 2
                translationY = local.y - this.size.height
                transformOrigin = TransformOrigin(0.5f, 1f)
                scaleX = size
                scaleY = size
                rotationZ = -4f
            },
            enter = scaleIn(tween(ms, easing = AppMotion.Entrance), initialScale = 0.6f) + fadeIn(tween(ms)),
            exit = scaleOut(tween(ms, easing = AppMotion.Leave), targetScale = 0.6f) + fadeOut(tween(ms)),
        ) { titles.firstOrNull()?.let { CarriedCover(it, titles.size) } }
    }
}

// The cover that follows the pointer, with how many titles go along when there are more.
@Composable
private fun CarriedCover(title: Title, count: Int) {
    Box(Modifier.shadow(12.dp, MaterialTheme.shapes.small)) {
        CoverArt(title, Modifier.width(CarriedWidth), letterSize = 18)
        if (count > 1) {
            Text(
                count.toString(),
                Modifier
                    .padding(4.dp)
                    .background(MaterialTheme.colorScheme.primary, MaterialTheme.shapes.small)
                    .padding(horizontal = 6.dp, vertical = 2.dp),
                color = MaterialTheme.colorScheme.onPrimary,
                style = MaterialTheme.typography.labelSmall,
            )
        }
    }
}

// The shelves the covers can be dropped on.
@Composable
private fun DropShelves(drag: CoverDrag, shelves: List<Category>, over: Long?) {
    val colors = MaterialTheme.colorScheme
    // A shelf that went away is no longer a place to drop on.
    DisposableEffect(Unit) { onDispose { drag.shelves.clear() } }
    FlowRow(
        Modifier
            .fillMaxWidth()
            .background(colors.surfaceContainerHigh)
            .windowInsetsPadding(keptNavigationBars())
            .padding(16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            stringResource(Res.string.library_drop_on_shelf),
            Modifier.fillMaxWidth(),
            style = MaterialTheme.typography.labelMedium,
            color = colors.outline,
        )
        for (shelf in shelves) {
            val lit = over == shelf.id
            val ms = motionMs(AppMotion.Fast)
            val grow by animateFloatAsState(if (lit) 1.08f else 1f, tween(ms), label = "grow")
            val fill by animateColorAsState(
                if (lit) colors.primary else colors.surfaceContainerHighest,
                tween(ms),
                label = "fill",
            )
            Text(
                shelf.name,
                Modifier
                    .onGloballyPositioned { drag.shelves[shelf.id] = it.boundsInRoot() }
                    .graphicsLayer {
                        scaleX = grow
                        scaleY = grow
                    }.clip(MaterialTheme.shapes.small)
                    .background(fill)
                    .border(1.dp, colors.outlineVariant, MaterialTheme.shapes.small)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                color = if (lit) colors.onPrimary else colors.onSurface,
            )
        }
    }
}
