package com.sumizuri.app

import android.content.pm.ActivityInfo
import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect

// How the open pages want the screen held. A chapter opens before the one it takes the place of has gone, so the page that asked last wins until it lets go.
private val asked = LinkedHashMap<Any, Int>()

private fun View.turnAsAsked() {
    val activity = context.activity() ?: return
    val wanted = asked.values.lastOrNull() ?: ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
    if (activity.requestedOrientation != wanted) activity.requestedOrientation = wanted
}

// Holds the screen this way for as long as this is on the page. With null the page asks for nothing.
@Composable
internal fun HoldsScreen(view: View, orientation: Int?) = DisposableEffect(view, orientation) {
    val holder = Any()
    if (orientation != null) {
        asked[holder] = orientation
        view.turnAsAsked()
    }
    onDispose { if (asked.remove(holder) != null) view.turnAsAsked() }
}
