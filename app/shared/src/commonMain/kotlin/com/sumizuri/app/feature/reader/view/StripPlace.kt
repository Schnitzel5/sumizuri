package com.sumizuri.app.feature.reader.view

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import com.sumizuri.app.feature.reader.ReaderState
import kotlinx.coroutines.flow.first
import kotlin.math.floor
import kotlin.math.roundToInt

// The place in a page is told in steps this small, so a slow scroll does not tell it at every pixel.
private const val PartSteps = 200
private const val SeenSteps = 20

// Whether the long scroll stands at the place the chapter was left. It starts at the top of the right page, and goes down into the page once its height is known, unless the person scrolled first.
@Composable
internal fun rememberPlaced(
    list: LazyListState,
    state: ReaderState,
    view: ReaderView,
    shapes: Map<Int, Float>,
): State<Boolean> {
    val start = remember { view.startPage }
    val part = remember { view.startPart }
    val placed = rememberSaveable { mutableStateOf(part <= 0f) }
    LaunchedEffect(list) {
        if (placed.value) return@LaunchedEffect
        snapshotFlow { list.layoutInfo.visibleItemsInfo.isNotEmpty() }.first { it }
        val index = list.firstVisibleItemIndex
        val offset = list.firstVisibleItemScrollOffset

        fun moved() = list.firstVisibleItemIndex != index || list.firstVisibleItemScrollOffset != offset
        val drawn = state.pages.getOrNull(start)?.imageUrl != null
        snapshotFlow { moved() || !drawn || start in shapes }.first { it }
        // The page takes its new height in the frame after its shape is known.
        repeat(2) { withFrameNanos { } }
        val height = list.layoutInfo.visibleItemsInfo
            .firstOrNull { it.index == start }
            ?.size
        if (!moved() && height != null) list.scrollToItem(start, (height * part).roundToInt())
        placed.value = true
    }
    return placed
}

// Where the list is now, with the pages from 0 to last. The name of a chapter above its first page is no part of the page.
internal fun LazyListState.spot(last: Int, count: Int, names: Map<Int, Int>): ReaderSpot? {
    val layout = layoutInfo
    val items = layout.visibleItemsInfo
    val bottom = items.lastOrNull() ?: return null
    val room = layout.viewportEndOffset - layout.viewportStartOffset
    val top = items.firstOrNull { it.offset + it.size - layout.viewportStartOffset > room / 4 } ?: bottom
    val name = names[top.index] ?: 0
    val part = if (top.index > last) 0f else (-top.offset - name).toFloat() / (top.size - name).coerceAtLeast(1)
    // A page higher than the screen is seen whole once its end is at most one screen away.
    val seen = if (bottom.index > last) {
        1f
    } else {
        (layout.viewportEndOffset + room - bottom.offset).toFloat() / bottom.size.coerceAtLeast(1)
    }
    return ReaderSpot(
        top.index.coerceAtMost(last),
        (part.coerceIn(0f, 1f) * PartSteps).roundToInt() / PartSteps.toFloat(),
        bottom.index.coerceAtMost(last),
        floor(seen.coerceIn(0f, 1f) * SeenSteps) / SeenSteps,
        count,
    )
}
