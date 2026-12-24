package com.sumizuri.app.ui.kit.setting

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.UnfoldMore
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.sumizuri.app.ui.kit.input.OptionsMenu
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

// The most options that sit side by side as buttons.
private const val MostSegments = 4

// The room a choice takes around its words: their padding on both sides and its share of the track.
private val SegmentPadding = 30.dp

// The room an icon takes beside the word of a choice.
private val OptionIconSpace = 24.dp

// How far the words of a setting sit from its start when it has an icon: the icon and the gap after it.
internal val IconSpace = 34.dp

// What stands beside the picked value on the line of its name: the small mark and the gaps around it.
private val ValueExtra = 36.dp

// A choice of a few options whose words fit side by side shows them all as buttons, so one tap picks one: beside its name on a wide page and under it on a narrow one. Any other choice shows the one picked at the end of its row, and a tap anywhere on the row opens a menu of the others. The icon comes from the list of icons of the settings unless one is given.
@Composable
fun <T> ChoiceSetting(
    title: StringResource,
    options: List<T>,
    selected: T,
    label: @Composable (T) -> String,
    modifier: Modifier = Modifier,
    hint: StringResource? = null,
    icon: ImageVector? = settingIconOf(title),
    optionIcon: ((T) -> ImageVector)? = null,
    onSelect: (T) -> Unit,
) = ChoiceSetting(
    stringResource(title), options, selected, label, modifier,
    hint?.let { stringResource(it) },
    icon, optionIcon, onSelect,
)

// The same with a name and a line that are already words, such as the choices a source gives.
@Composable
fun <T> ChoiceSetting(
    title: String,
    options: List<T>,
    selected: T,
    label: @Composable (T) -> String,
    modifier: Modifier = Modifier,
    hint: String? = null,
    icon: ImageVector? = null,
    optionIcon: ((T) -> ImageVector)? = null,
    onSelect: (T) -> Unit,
) {
    val words = options.map { label(it) }
    // In a section the whole row takes the tap, so the row keeps the room from the edges inside itself.
    val inset = LocalRowInset.current
    val fill = if (inset != null) Modifier.layoutId(FillsRow) else Modifier
    BoxWithConstraints(modifier.then(fill).fillMaxWidth()) {
        val measurer = rememberTextMeasurer()
        val style = MaterialTheme.typography.labelLarge
        val nameStyle = MaterialTheme.typography.bodyLarge
        val density = LocalDensity.current
        val width = maxWidth - if (inset != null) 28.dp else 0.dp
        val wide = { text: String, look: TextStyle -> with(density) { measurer.measure(text, look, maxLines = 1).size.width.toDp() } }
        val named = wide(title, nameStyle) + if (icon != null) IconSpace else 0.dp
        val segment = (words.maxOfOrNull { wide(it, style) } ?: 0.dp) + SegmentPadding + if (optionIcon != null) OptionIconSpace else 0.dp
        val segments = segment * options.size
        val few = options.size in 2..MostSegments
        if (few && segments <= width) {
            val beside = named + segments + 16.dp <= width && (hint == null || segments <= width / 2)
            ButtonsChoice(title, options, selected, words, hint, icon, optionIcon, if (beside) segments else null, inset, onSelect)
        } else {
            val value = wide(words.getOrElse(options.indexOf(selected)) { "" }, style) + ValueExtra
            val beside = named + value <= width && (hint == null || value <= width * 0.45f)
            MenuChoice(title, options, selected, words, hint, icon, beside, inset, onSelect)
        }
    }
}

// The quiet wash behind the options of a choice.
@Composable
internal fun choiceTrack(): Color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.07f)

// The options as buttons, beside the name at the width given or under it over the whole row.
@Composable
private fun <T> ButtonsChoice(
    title: String,
    options: List<T>,
    selected: T,
    words: List<String>,
    hint: String?,
    icon: ImageVector?,
    optionIcon: ((T) -> ImageVector)?,
    besideWidth: Dp?,
    inset: PaddingValues?,
    onSelect: (T) -> Unit,
) {
    val room = Modifier.fillMaxWidth().then(if (inset != null) Modifier.padding(inset) else Modifier)
    val tabs: @Composable (Modifier) -> Unit = { size ->
        PartTabs(options, selected, { words[options.indexOf(it)] }, size, height = ChoiceTabsHeight, icon = optionIcon, track = choiceTrack(), onSelect = onSelect)
    }
    if (besideWidth != null) {
        Row(
            room.settingHeight(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            SettingName(title, hint, icon, Modifier.weight(1f))
            tabs(Modifier.width(besideWidth))
        }
    } else {
        Column(room.padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SettingName(title, hint, icon, Modifier.fillMaxWidth())
            tabs(Modifier)
        }
    }
}

// The picked option as plain words at the end of the row, or under the name when both do not fit on one line, and a menu of all of them.
@Composable
private fun <T> MenuChoice(
    title: String,
    options: List<T>,
    selected: T,
    words: List<String>,
    hint: String?,
    icon: ImageVector?,
    beside: Boolean,
    inset: PaddingValues?,
    onSelect: (T) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    val value: @Composable () -> Unit = {
        Text(
            words.getOrElse(options.indexOf(selected)) { "" },
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.primary,
            maxLines = if (beside) 1 else 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(role = Role.DropdownList) { open = true }
            .then(if (inset != null) Modifier.padding(inset) else Modifier)
            .settingHeight(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (icon != null) SettingIcon(icon)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (!beside) value()
            if (hint != null) SettingHint(hint)
        }
        // The menu opens under the value, so the two are together in one box.
        Box {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (beside) value()
                Icon(Icons.Filled.UnfoldMore, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            OptionsMenu(options, selected, { words.getOrElse(options.indexOf(it)) { "" } }, open, { open = false }, onSelect)
        }
    }
}
