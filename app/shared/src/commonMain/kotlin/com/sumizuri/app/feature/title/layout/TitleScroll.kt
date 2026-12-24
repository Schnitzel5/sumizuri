package com.sumizuri.app.feature.title.layout

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable

// How many items at the top of the page are measured. By the end of them the cover is long gone.
private const val Measured = 12

// Further than any cover reaches, for a place in the list the page cannot tell the distance of.
private const val Far = Int.MAX_VALUE / 4

// How far the page has scrolled from its very top, counted over its first items, so the cover behind them moves evenly instead of leaving at once when the first item is gone. The heights are kept for when the person comes back to the page further down.
@Composable
internal fun rememberTitleScroll(list: LazyListState): State<Int> {
    val heights = rememberSaveable { IntArray(Measured) }
    return remember(list, heights) {
        derivedStateOf {
            val seen = list.layoutInfo.visibleItemsInfo
            seen.forEach { if (it.index < Measured) heights[it.index] = it.size }
            val first = seen.firstOrNull() ?: return@derivedStateOf 0
            val above = heights.take(first.index)
            if (first.index > Measured || above.any { it == 0 }) Far else above.sum() - first.offset
        }
    }
}
