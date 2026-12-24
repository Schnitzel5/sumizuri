package com.sumizuri.app.playback

import android.content.pm.ActivityInfo
import android.view.WindowManager.LayoutParams.ROTATION_ANIMATION_CROSSFADE
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import com.sumizuri.app.activity
import com.sumizuri.app.ui.kit.page.FullScreenBars

actual val touchPlayer: Boolean = true

actual val keyedPlaylists: Boolean = true

actual val landscapeLockable: Boolean = false

actual fun holdLandscape(on: Boolean) = Unit

// How long the fade stays the way the screen turns after the player closes, so the turn back fades too.
private const val TurnBackMs = 1500L

@Composable
actual fun PlayerWindow() {
    val view = LocalView.current
    FullScreenBars(hide = true)
    DisposableEffect(view) {
        val activity = view.context.activity()
        val window = activity?.window
        val before = activity?.requestedOrientation
        val turnBefore = window?.attributes?.rotationAnimation
        // The screen fades into its new side instead of spinning.
        window?.let { it.attributes = it.attributes.apply { rotationAnimation = ROTATION_ANIMATION_CROSSFADE } }
        // The video fills a screen turned sideways.
        activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        onDispose {
            before?.let { activity.requestedOrientation = it }
            if (window != null && turnBefore != null) {
                val back = Runnable { window.attributes = window.attributes.apply { rotationAnimation = turnBefore } }
                window.decorView.postDelayed(back, TurnBackMs)
            }
        }
    }
}

@Composable
actual fun PlayerSystemUi(keepOn: Boolean) {
    val view = LocalView.current
    DisposableEffect(view, keepOn) {
        view.keepScreenOn = keepOn
        onDispose { view.keepScreenOn = false }
    }
}

@Composable
actual fun rememberPlayerEngine(style: SubtitleStyle): PlayerEngine {
    val context = LocalContext.current
    val engine = remember { ExoEngine(context) }
    LaunchedEffect(engine, style) { engine.setSubtitleStyle(style) }
    DisposableEffect(engine) { onDispose { engine.release() } }
    return engine
}
