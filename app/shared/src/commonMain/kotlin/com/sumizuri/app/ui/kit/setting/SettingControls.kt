package com.sumizuri.app.ui.kit.setting

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.sumizuri.app.ui.kit.chips.SoftChip
import com.sumizuri.app.ui.kit.input.InkSlider
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

// A number picked on a slider, with its name, its icon and the number now at the end of its line. The number follows the finger, and the value is given once the slider is let go, so it is saved once.
@Composable
fun SliderSetting(
    title: StringResource,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    text: @Composable (Float) -> String,
    modifier: Modifier = Modifier,
    hint: StringResource? = null,
    icon: ImageVector? = settingIconOf(title),
    steps: Int = 0,
    // Called as the slider moves, for a choice that shows its effect at once, such as the brightness of the reader.
    onMove: ((Float) -> Unit)? = null,
    onDone: (Float) -> Unit,
) = SliderSetting(
    stringResource(title), value, range, text, modifier,
    hint?.let {
        stringResource(it)
    },
    icon, steps, onMove, onDone,
)

// The same with a name and a line that are already words.
@Composable
fun SliderSetting(
    title: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    text: @Composable (Float) -> String,
    modifier: Modifier = Modifier,
    hint: String? = null,
    icon: ImageVector? = null,
    steps: Int = 0,
    onMove: ((Float) -> Unit)? = null,
    onDone: (Float) -> Unit,
) {
    var live by remember(value) { mutableFloatStateOf(value) }
    Column(modifier.fillMaxWidth().padding(top = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            SettingName(title, hint, icon, Modifier.weight(1f))
            Text(
                text(live),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary,
            )
        }
        InkSlider(
            live,
            {
                live = it
                onMove?.invoke(it)
            },
            Modifier.padding(
                start = if (icon !=
                    null
                ) {
                    IconSpace
                } else {
                    0.dp
                },
            ),
            valueRange = range,
            steps = steps,
            onValueChangeFinished = { onDone(live) },
        )
    }
}

// The icon, the name and the line under it, as every kind of setting starts.
@Composable
internal fun SettingName(title: String, hint: String?, icon: ImageVector?, modifier: Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        if (icon != null) SettingIcon(icon)
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (hint != null) SettingHint(hint)
        }
    }
}

// A choice of any number of options, each a chip that is on or off, under the name of the choice. The options are pairs of what is kept and what is shown.
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ChipsSetting(
    title: String,
    options: List<Pair<String, String>>,
    selected: Set<String>,
    onToggle: (String) -> Unit,
    modifier: Modifier = Modifier,
    hint: String? = null,
    icon: ImageVector? = null,
) {
    Column(modifier.fillMaxWidth().padding(vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SettingName(title, hint, icon, Modifier.fillMaxWidth())
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            for ((value, words) in options) {
                val on = value in selected
                SoftChip(on, {
                    onToggle(value)
                }, {
                    Text(
                        words,
                    )
                }, leadingIcon = if (on) ({ Icon(Icons.Filled.Check, null, Modifier.size(16.dp)) }) else null)
            }
        }
    }
}
