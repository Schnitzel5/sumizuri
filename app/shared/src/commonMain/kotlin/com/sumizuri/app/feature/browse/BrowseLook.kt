package com.sumizuri.app.feature.browse

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.sumizuri.app.data.settings.SettingKey
import com.sumizuri.app.data.settings.SettingsRepository
import com.sumizuri.app.shared.resources.Res
import com.sumizuri.app.shared.resources.browse_look_discovery
import com.sumizuri.app.shared.resources.browse_look_sources
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.StringResource

// What Browse opens on: the titles the sources have, or the sources themselves as a list.
enum class BrowseLook(val key: String, val label: StringResource) {
    Discovery("discovery", Res.string.browse_look_discovery),
    Sources("sources", Res.string.browse_look_sources),
    ;

    companion object {
        fun of(key: String?): BrowseLook = entries.firstOrNull { it.key == key } ?: Discovery
    }
}

// The look the person chose, kept while the tab is, so coming back to it draws the right one at once. It is null until it is read.
internal class BrowseLookViewModel(private val settings: SettingsRepository) : ViewModel() {
    val look: StateFlow<BrowseLook?> = settings
        .text(SettingKey.BrowseLook)
        .map { BrowseLook.of(it) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    fun onLook(look: BrowseLook) {
        viewModelScope.launch { settings.setText(SettingKey.BrowseLook, look.key) }
    }
}
