package com.sumizuri.app.feature.settings.look

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CollectionsBookmark
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.History
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.sumizuri.app.data.settings.SettingKey
import com.sumizuri.app.data.settings.SettingsRepository
import com.sumizuri.app.feature.theme.Samples
import com.sumizuri.app.feature.theme.rememberPreviewTitles
import com.sumizuri.app.shared.resources.Res
import com.sumizuri.app.shared.resources.settings_glass
import com.sumizuri.app.shared.resources.settings_glass_blur
import com.sumizuri.app.shared.resources.settings_glass_glow
import com.sumizuri.app.shared.resources.settings_glass_heavy
import com.sumizuri.app.shared.resources.settings_glass_hint
import com.sumizuri.app.shared.resources.settings_glass_level
import com.sumizuri.app.shared.resources.settings_glass_light
import com.sumizuri.app.shared.resources.settings_glass_medium
import com.sumizuri.app.shared.resources.settings_glass_own
import com.sumizuri.app.shared.resources.settings_glass_plain
import com.sumizuri.app.shared.resources.settings_glass_solid
import com.sumizuri.app.ui.kit.cover.CoverArt
import com.sumizuri.app.ui.kit.glass.GlassLevel
import com.sumizuri.app.ui.kit.glass.GlassLook
import com.sumizuri.app.ui.kit.glass.LocalGlassLook
import com.sumizuri.app.ui.kit.glass.canBlurBehind
import com.sumizuri.app.ui.kit.glass.glass
import com.sumizuri.app.ui.kit.glass.glassSource
import com.sumizuri.app.ui.kit.glass.rememberGlassSource
import com.sumizuri.app.ui.kit.setting.ChoiceSetting
import com.sumizuri.app.ui.kit.setting.SettingsSection
import com.sumizuri.app.ui.kit.setting.SliderSetting
import com.sumizuri.app.ui.kit.setting.SwitchSetting
import com.sumizuri.app.ui.text.percentText
import com.sumizuri.app.ui.theme.LocalThemeSpec
import com.sumizuri.app.ui.theme.background.ambientBackground
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import kotlin.math.roundToInt

// How many covers lie behind the sample of glass.
private const val SampleCovers = 5

// The levels as they are offered, with nothing standing for a look of one's own.
private val Levels = GlassLevel.entries + null

// The switch for glass, and with it on a live sample and the level, or the two sliders behind it for a look of one's own.
@Composable
internal fun GlassSection(settings: SettingsRepository) {
    val saved = LocalGlassLook.current
    // The sample follows the sliders while they move, and the app follows once they are let go.
    var look by remember(saved) { mutableStateOf(saved) }
    val scope = rememberCoroutineScope()
    var own by remember { mutableStateOf(false) }
    val level = saved.level.takeUnless { own }
    SettingsSection {
        padded {
            SwitchSetting(
                Res.string.settings_glass,
                saved.on,
                { on -> scope.launch { settings.setFlag(SettingKey.Glass, on) } },
                hint = if (canBlurBehind) Res.string.settings_glass_hint else Res.string.settings_glass_plain,
            )
        }
        if (saved.on && canBlurBehind) {
            padded { CompositionLocalProvider(LocalGlassLook provides look) { GlassSample() } }
            padded {
                ChoiceSetting(Res.string.settings_glass_level, Levels, level, { stringResource(it.label) }) { picked ->
                    own = picked == null
                    if (picked != null) {
                        scope.launch {
                            // Both in one write, so the sliders do not show for a moment between them.
                            settings.setTexts(
                                mapOf(
                                    SettingKey.GlassBlur to "${picked.blur}",
                                    SettingKey.GlassSolid to "${picked.solid}",
                                ),
                            )
                        }
                    }
                }
            }
        }
        if (saved.on) {
            padded {
                SliderSetting(Res.string.settings_glass_glow, look.glow, 0f..2f, { percentText(it) }, onMove = {
                    look = look.copy(glow = it)
                }) { scope.launch { settings.setNumber(SettingKey.GlassGlow, (it * 100).roundToInt()) } }
            }
        }
        if (saved.on && canBlurBehind && level == null) {
            padded {
                SliderSetting(Res.string.settings_glass_blur, look.blur, 4f..40f, {
                    it.roundToInt().toString()
                }, onMove = {
                    look = look.copy(blur = it)
                }) { scope.launch { settings.setNumber(SettingKey.GlassBlur, it.roundToInt()) } }
            }
            padded {
                SliderSetting(Res.string.settings_glass_solid, look.solid, 0.2f..0.9f, { percentText(it) }, onMove = {
                    look = look.copy(solid = it)
                }) { scope.launch { settings.setNumber(SettingKey.GlassSolid, (it * 100).roundToInt()) } }
            }
        }
    }
}

// The level this look is, or nothing when the sliders were set to something else.
private val GlassLook.level
    get() = GlassLevel.entries.find { it.blur == blur.roundToInt() && it.solid == (solid * 100).roundToInt() }

private val GlassLevel?.label
    get() = when (this) {
        GlassLevel.Light -> Res.string.settings_glass_light
        GlassLevel.Medium -> Res.string.settings_glass_medium
        GlassLevel.Heavy -> Res.string.settings_glass_heavy
        null -> Res.string.settings_glass_own
    }

// A bar of glass over a row of covers of the library.
@Composable
private fun GlassSample() {
    val titles = rememberPreviewTitles().ifEmpty { Samples }.take(SampleCovers)
    val source = rememberGlassSource()
    val colors = MaterialTheme.colorScheme
    Box(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp)
            .height(120.dp)
            .clip(MaterialTheme.shapes.medium),
    ) {
        Box(Modifier.matchParentSize().glassSource(source).ambientBackground()) {
            Row(Modifier.padding(8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (title in titles) CoverArt(title, Modifier.weight(1f))
            }
        }
        if (source != null) {
            val shape = LocalThemeSpec.current.shapes.navBar
                .toShape()
            Row(
                Modifier
                    .align(Alignment.BottomCenter)
                    .padding(12.dp)
                    .fillMaxWidth()
                    .glass(source, shape, colors.surfaceContainerHigh)
                    .padding(vertical = 14.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                Icon(Icons.Outlined.CollectionsBookmark, null, tint = colors.primary)
                Icon(Icons.Outlined.History, null, tint = colors.onSurfaceVariant)
                Icon(Icons.Outlined.Explore, null, tint = colors.onSurfaceVariant)
            }
        }
    }
}
