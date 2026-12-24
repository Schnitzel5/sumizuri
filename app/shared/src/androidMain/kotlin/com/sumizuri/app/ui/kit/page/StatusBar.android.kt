package com.sumizuri.app.ui.kit.page

import android.os.Build
import android.view.MotionEvent
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.areNavigationBarsVisible
import androidx.compose.foundation.layout.areStatusBarsVisible
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsIgnoringVisibility
import androidx.compose.foundation.layout.statusBarsIgnoringVisibility
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.sumizuri.app.AndroidApp
import com.sumizuri.app.activity
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlin.time.Duration.Companion.milliseconds

// How long the bars of the system stay after a person pulled them in over a page that hides them.
private const val BarsStayMs = 3000L

// How far in from the side a swipe back may begin.
private const val SideDp = 48

// Remembers where the last touch began. Android shows its bars for a swipe back from the side as well, where nobody asked for them, so those go again at once.
object SideTouch {
    var last = false
        private set

    fun note(event: MotionEvent, width: Int, density: Float) {
        if (event.actionMasked != MotionEvent.ACTION_DOWN) return
        val side = SideDp * density
        last = event.x < side || event.x > width - side
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
actual fun hideableStatusBarRoom(): Dp {
    if (AndroidApp.tvApp) return 0.dp
    val bars = WindowInsets.statusBarsIgnoringVisibility.asPaddingValues().calculateTopPadding()
    val cut = WindowInsets.displayCutout.asPaddingValues().calculateTopPadding()
    return maxOf(bars, cut)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
actual fun keptNavigationBars(): WindowInsets =
    if (AndroidApp.tvApp) WindowInsets.navigationBars else WindowInsets.navigationBarsIgnoringVisibility

@OptIn(ExperimentalLayoutApi::class)
@Composable
actual fun SystemBarsFollower() {
    val view = LocalView.current
    val hidden = SystemBarsWish.hidden
    val pulledOut by rememberUpdatedState(WindowInsets.areStatusBarsVisible || WindowInsets.areNavigationBarsVisible)
    LaunchedEffect(view, hidden) {
        val window = view.context.activity()?.window ?: return@LaunchedEffect
        val controller = WindowCompat.getInsetsController(window, view)
        // Android 12 and newer goes back or home with one swipe while the bars are hidden. The other way, which older phones keep, spends the first swipe on showing the bars.
        controller.systemBarsBehavior = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            WindowInsetsControllerCompat.BEHAVIOR_DEFAULT
        } else {
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
        if (!hidden) {
            controller.show(WindowInsetsCompat.Type.systemBars())
            return@LaunchedEffect
        }
        controller.hide(WindowInsetsCompat.Type.systemBars())
        // Bars pulled in from the top or the bottom stay for a moment and go again by themselves.
        snapshotFlow { pulledOut }.collectLatest { out ->
            if (!out) return@collectLatest
            if (!SideTouch.last) delay(BarsStayMs.milliseconds)
            controller.hide(WindowInsetsCompat.Type.systemBars())
        }
    }
}
