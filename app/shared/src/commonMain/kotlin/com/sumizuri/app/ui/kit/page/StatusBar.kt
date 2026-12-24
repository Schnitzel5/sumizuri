package com.sumizuri.app.ui.kit.page

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.Dp

// The room the status bar of a phone takes at the top, the same while it is hidden, or nothing where the app does not hide it.
@Composable
expect fun hideableStatusBarRoom(): Dp

// The bar of the system at the bottom, with its room kept while it is hidden, so the tabs and the lists do not jump when it goes.
@Composable
expect fun keptNavigationBars(): WindowInsets

// Hides the bars of the system on a phone or shows them again, as the pages wish.
@Composable
expect fun SystemBarsFollower()

// Which pages want the bars of the system out of the way. The page that changed its wish last decides, so a page opened over another shows the bars again, and closing it gives the say back to the page under it. The reader and the player fill the screen, so theirs comes before that of any list still alive under them.
object SystemBarsWish {
    private val wishes = mutableStateListOf<Pair<Any, Boolean>>()
    private val full = mutableStateListOf<Pair<Any, Boolean>>()

    val hidden: Boolean get() = (full.lastOrNull() ?: wishes.lastOrNull())?.second == true

    fun fill(owner: Any, hide: Boolean) {
        full.add(owner to hide)
    }

    fun leave(owner: Any) {
        full.removeAll { it.first === owner }
    }

    fun wish(owner: Any, hide: Boolean) {
        val at = wishes.indexOfFirst { it.first === owner }
        if (at >= 0 && wishes[at].second == hide) return
        if (at >= 0) wishes.removeAt(at)
        wishes.add(owner to hide)
    }

    fun drop(owner: Any) {
        wishes.removeAll { it.first === owner }
    }
}

// Keeps the bars of the system hidden, or shown, for as long as a page that fills the screen is open.
@Composable
fun FullScreenBars(hide: Boolean) {
    val owner = remember { Any() }
    DisposableEffect(owner, hide) {
        SystemBarsWish.fill(owner, hide)
        onDispose { SystemBarsWish.leave(owner) }
    }
}
