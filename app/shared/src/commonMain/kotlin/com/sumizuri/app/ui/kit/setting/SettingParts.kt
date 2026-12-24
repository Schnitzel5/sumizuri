package com.sumizuri.app.ui.kit.setting

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.sumizuri.app.ui.kit.input.AppSwitch
import com.sumizuri.app.ui.theme.LocalCompactLists
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

// The small icon at the start of a setting, quiet so the switches and the picked values stand out.
@Composable
fun SettingIcon(icon: ImageVector, modifier: Modifier = Modifier) {
    Icon(icon, null, modifier.size(22.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
}

// The line under the name of a setting.
@Composable
internal fun SettingHint(text: String, modifier: Modifier = Modifier, lines: Int = Int.MAX_VALUE) {
    Text(
        text,
        modifier,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
        maxLines = lines,
        overflow = TextOverflow.Ellipsis,
    )
}

// The least height of a row of the settings and the room over and under its words, lower when lists are compact.
@Composable
internal fun Modifier.settingHeight(): Modifier {
    val tight = LocalCompactLists.current
    return heightIn(min = if (tight) 36.dp else 46.dp).padding(vertical = if (tight) 2.dp else 6.dp)
}

// A name, a line that explains it and a switch, without padding of its own so it fits in a section or in a panel. A tap anywhere on it flips the switch. The icon comes from the list of icons of the settings unless one is given.
@Composable
fun SwitchSetting(
    title: StringResource,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
    hint: StringResource? = null,
    icon: ImageVector? = settingIconOf(title),
    enabled: Boolean = true,
) = SwitchSetting(stringResource(title), checked, onChange, hint?.let { stringResource(it) }, icon, enabled)

// The same with a name and a line that are already words, such as the switches a source gives.
@Composable
fun SwitchSetting(
    title: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
    hint: String? = null,
    icon: ImageVector? = null,
    enabled: Boolean = true,
) {
    // In a section card the whole row takes the tap, so its hover fills the row up to the edges of the card.
    val inset = LocalRowInset.current
    Row(
        Modifier
            .then(if (inset != null) Modifier.layoutId(FillsRow) else Modifier)
            .fillMaxWidth()
            .clickable(enabled = enabled) {
                onChange(!checked)
            }.then(if (inset != null) Modifier.padding(inset) else Modifier)
            .settingHeight(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (icon != null) SettingIcon(icon)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                title,
                style = MaterialTheme.typography.bodyLarge,
                color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outline,
            )
            if (hint != null) SettingHint(hint)
        }
        AppSwitch(checked, onChange, enabled = enabled)
    }
}
