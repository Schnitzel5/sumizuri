package com.sumizuri.app.feature.reader

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import com.sumizuri.app.HidesBars
import com.sumizuri.app.data.model.reader.ReaderOrientation
import platform.UIKit.*

// The screen is kept on and the bars of the iPhone are hidden while the reader is open. Holding the turn of the screen is not written yet.
@Composable
actual fun ReaderSystemUi(hideBars: Boolean, keepOn: Boolean, orientation: ReaderOrientation) {
    if (hideBars) HidesBars()
    DisposableEffect(keepOn) {
        UIApplication.sharedApplication.idleTimerDisabled = keepOn
        onDispose { UIApplication.sharedApplication.idleTimerDisabled = false }
    }
}
