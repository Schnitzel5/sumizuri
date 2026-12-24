package com.sumizuri.app.feature.reader

import android.content.pm.ActivityInfo
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalView
import com.sumizuri.app.HoldsScreen
import com.sumizuri.app.data.model.reader.ReaderOrientation
import com.sumizuri.app.ui.kit.page.FullScreenBars

@Composable
actual fun ReaderSystemUi(hideBars: Boolean, keepOn: Boolean, orientation: ReaderOrientation) {
    val view = LocalView.current
    // Sensor keeps to the long or the short side but turns with the phone, so the screen does not flip upside down.
    val held = when (orientation) {
        ReaderOrientation.Free -> null
        ReaderOrientation.Portrait -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
        ReaderOrientation.Landscape -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
    }
    HoldsScreen(view, held)
    FullScreenBars(hideBars)
    DisposableEffect(view, keepOn) {
        view.keepScreenOn = keepOn
        onDispose { view.keepScreenOn = false }
    }
}
