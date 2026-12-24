package com.sumizuri.app.feature.library.top

import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import kotlin.math.abs

// How far a swipe must go, in pixels, to change the shelf.
private const val Reach = 140f

// A swipe to the left opens the next shelf and a swipe to the right the one before, going round at the ends. It does nothing while titles are picked or when there is only one shelf. It stays on the page even then, since taking it off lets go of every press on the page, such as the one that holds a cover.
internal fun Modifier.swipeShelves(
    order: List<Long?>,
    current: Long?,
    enabled: Boolean,
    onShelf: (Long?) -> Unit,
): Modifier {
    val listens = enabled && order.size >= 2
    return pointerInput(order, current, listens) {
        if (!listens) return@pointerInput
        var drag = 0f
        detectHorizontalDragGestures(
            onDragStart = { drag = 0f },
            onDragEnd = {
                if (abs(drag) >= Reach) {
                    val at = order.indexOf(current).coerceAtLeast(0)
                    onShelf(order[(at + (if (drag < 0) 1 else order.size - 1)) % order.size])
                }
            },
        ) { _, amount -> drag += amount }
    }
}
