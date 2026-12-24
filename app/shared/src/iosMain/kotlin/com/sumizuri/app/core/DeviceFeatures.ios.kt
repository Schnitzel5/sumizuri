package com.sumizuri.app.core

// iOS gives apps no volume keys.
actual object DeviceFeatures {
    actual val systemBars: Boolean = true
    actual val screenTurn: Boolean = true
    actual val keepAwake: Boolean = true
    actual val volumeKeys: Boolean = false
    actual val touch: Boolean = true
}
