package com.sumizuri.app.core

// Holding the turn of the screen in the reader is not written yet, and iOS gives apps no volume keys.
actual object DeviceFeatures {
    actual val systemBars: Boolean = true
    actual val screenTurn: Boolean = false
    actual val keepAwake: Boolean = true
    actual val volumeKeys: Boolean = false
    actual val touch: Boolean = true
}
