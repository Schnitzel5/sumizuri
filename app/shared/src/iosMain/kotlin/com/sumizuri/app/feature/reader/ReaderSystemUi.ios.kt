package com.sumizuri.app.feature.reader

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import com.sumizuri.app.HidesBars
import com.sumizuri.app.ScreenTurn
import com.sumizuri.app.data.model.reader.ReaderOrientation
import platform.UIKit.*

// The bars of the iPhone are hidden, the screen is kept on and it is held upright or on its side while the reader is open, as the person chose.
@Composable
actual fun ReaderSystemUi(hideBars: Boolean, keepOn: Boolean, orientation: ReaderOrientation) {
    if (hideBars) HidesBars()
    DisposableEffect(orientation) {
        val holder = Any()
        when (orientation) {
            ReaderOrientation.Free -> Unit
            ReaderOrientation.Portrait -> ScreenTurn.hold(holder, UIInterfaceOrientationMaskPortrait)
            ReaderOrientation.Landscape -> ScreenTurn.hold(holder, UIInterfaceOrientationMaskLandscape)
        }
        onDispose { ScreenTurn.release(holder) }
    }
    DisposableEffect(keepOn) {
        UIApplication.sharedApplication.idleTimerDisabled = keepOn
        onDispose { UIApplication.sharedApplication.idleTimerDisabled = false }
    }
}
