package com.sumizuri.app

import android.content.res.Configuration
import android.graphics.Color
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map

// What older phones lay behind the buttons at the bottom, the same as Android picks by itself.
private const val LightScrim = 0xE6FFFFFF.toInt()
private const val DarkScrim = 0x801B1B1B.toInt()

// Draws the app under the bars of the system, whose icons stand out on the background of the app. That may be dark while the phone is light, or the other way round.
internal fun ComponentActivity.drawUnderBars() {
    val background = AppStart.background.value ?: AppStart.remembered
    val dark = { phone: Configuration ->
        background?.let(::isDark)
            ?: ((phone.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES)
    }
    enableEdgeToEdge(
        SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { dark(it.configuration) },
        SystemBarStyle.auto(LightScrim, DarkScrim) { dark(it.configuration) },
    )
}

// Colors the icons again whenever the app goes from light to dark or back.
internal suspend fun ComponentActivity.keepBarsReadable() {
    AppStart.background
        .filterNotNull()
        .map(::isDark)
        .distinctUntilChanged()
        .collect { drawUnderBars() }
}

private fun isDark(argb: Int): Boolean = Color.luminance(argb) < 0.5f
