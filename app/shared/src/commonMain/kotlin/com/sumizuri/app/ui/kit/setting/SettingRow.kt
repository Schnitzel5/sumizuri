package com.sumizuri.app.ui.kit.setting

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset
import com.sumizuri.app.ui.kit.card.Hairline
import com.sumizuri.app.ui.kit.card.ListChevron
import com.sumizuri.app.ui.kit.card.darkPage
import com.sumizuri.app.ui.kit.card.softCard
import com.sumizuri.app.ui.kit.glass.glassOn
import com.sumizuri.app.ui.motion.entrance
import com.sumizuri.app.ui.theme.LocalCompactLists
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

// One row inside a section: something at the start, the name with a line under it, and something at the end. It takes a tap when it is given what to do. Inside a page the name has the same weight as the switches and the pickers beside it, and the rows of the home that lead to pages have a stronger one.
@Composable
fun SettingRow(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    subtitleLines: Int = 2,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    onClick: (() -> Unit)? = null,
    strong: Boolean = false,
) {
    val tight = LocalCompactLists.current
    Row(
        modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .heightIn(min = if (tight) 44.dp else 54.dp)
            .padding(horizontal = 14.dp, vertical = if (tight) 6.dp else 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        leading?.invoke()
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = if (strong) FontWeight.SemiBold else FontWeight.Normal,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle != null) SettingHint(subtitle, lines = subtitleLines)
        }
        trailing?.invoke()
    }
}

// The rows of one section of a settings page, collected so the section can draw them in one card with a line between each.
class SettingsRows {
    internal val items = mutableListOf<@Composable () -> Unit>()

    // A row that sets its own padding, such as a row that opens a page.
    fun row(content: @Composable () -> Unit) {
        items += content
    }

    // A control that has no padding of its own, such as a switch, a slider or a picker.
    fun padded(content: @Composable () -> Unit) {
        items += { PaddedRow(content) }
    }
}

// The room a control keeps from the edges of its section card.
internal val RowInset = PaddingValues(horizontal = 14.dp, vertical = 4.dp)

// Inside a section card, the room the row around a control keeps, which a control that takes taps on its whole row keeps inside instead.
internal val LocalRowInset = compositionLocalOf<PaddingValues?> { null }

// The mark of a control that takes taps on its whole row.
internal object FillsRow

// A control with room around it, unless it is marked as filling its row: then it gets the whole row and keeps the room inside itself, so its hover fills the row up to the edges of the card.
@Composable
private fun PaddedRow(content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalRowInset provides RowInset) {
        Layout(content, Modifier.fillMaxWidth()) { measurables, constraints ->
            val fills = measurables.any { it.layoutId == FillsRow }
            val side = if (fills) 0 else RowInset.calculateLeftPadding(layoutDirection).roundToPx()
            val edge = if (fills) 0 else RowInset.calculateTopPadding().roundToPx()
            val inner = constraints.copy(minWidth = 0, minHeight = 0).offset(-2 * side, -2 * edge)
            val placeables = measurables.map { it.measure(inner) }
            val height = (placeables.maxOfOrNull { it.height } ?: 0) + 2 * edge
            layout(constraints.maxWidth, height.coerceIn(constraints.minHeight, constraints.maxHeight)) {
                placeables.forEach { it.place(side, edge) }
            }
        }
    }
}

// A group of settings of a page: a heading, its rows close together, and under them an optional line that explains the group.
@Composable
fun SettingsSection(title: StringResource?, hint: StringResource? = null, build: SettingsRows.() -> Unit) {
    SettingsSection(title?.let { stringResource(it) }, hint?.let { stringResource(it) }, build)
}

// A group with no heading, for a page that is only one group.
@Composable
fun SettingsSection(build: SettingsRows.() -> Unit) {
    SettingsSection(null as String?, null, build)
}

// The same with a title and a hint that are already text, such as the name of a source.
@Composable
fun SettingsSection(title: String?, hint: String? = null, build: SettingsRows.() -> Unit) {
    val rows = SettingsRows().apply(build)
    Column(Modifier.entrance()) {
        if (title != null) SettingsHeading(title)
        SettingsGroup(rows)
        if (hint != null) SettingHint(hint, Modifier.padding(start = 14.dp, top = 8.dp, end = 14.dp))
    }
}

// The gap between the rows of a group and the small corners they have toward each other.
private val RowGap = 2.dp
private val InnerCorner = CornerSize(4.dp)

// The fill of the plates: a light wash without a color of its own, so a plate stays as clear over the waves of the page as over its plain part.
@Composable
private fun plateFill(): Color = MaterialTheme.colorScheme.onSurface.copy(alpha = if (darkPage()) 0.075f else 0.05f)

// A plate for something of a settings page that is not a row, such as a sum at its top, so it looks like the rows under it.
@Composable
internal fun Modifier.settingPlate(): Modifier {
    val shape = MaterialTheme.shapes.medium
    return if (glassOn) softCard(shape = shape) else clip(shape).background(plateFill())
}

// The rows of a group, each on a plate of its own with round corners only at the ends of the group, so a long group stays easy to follow. With glass on the group is one pane with thin lines, as many panes would cost more to draw.
@Composable
private fun SettingsGroup(rows: SettingsRows) {
    val shape = MaterialTheme.shapes.medium
    if (glassOn) {
        Column(Modifier.softCard(shape = shape)) {
            rows.items.forEachIndexed { index, row ->
                if (index > 0) Hairline(Modifier.padding(horizontal = 14.dp))
                row()
            }
        }
        return
    }
    val fill = plateFill()
    Column(verticalArrangement = Arrangement.spacedBy(RowGap)) {
        rows.items.forEachIndexed { index, row ->
            val first = index == 0
            val last = index == rows.items.lastIndex
            val plate = shape.copy(
                topStart = if (first) shape.topStart else InnerCorner,
                topEnd = if (first) shape.topEnd else InnerCorner,
                bottomStart = if (last) shape.bottomStart else InnerCorner,
                bottomEnd = if (last) shape.bottomEnd else InnerCorner,
            )
            Box(Modifier.fillMaxWidth().clip(plate).background(fill)) { row() }
        }
    }
}

// The name of a group of settings, quiet and in its own case, as the panels of the reader name theirs. A page that draws its own groups names them with it too.
@Composable
fun SettingsHeading(text: String) {
    Text(
        text,
        Modifier.padding(start = 14.dp, top = 12.dp, bottom = 8.dp),
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

// A row that leads somewhere: its icon, its name with a line under it, and an arrow.
@Composable
fun SettingLinkRow(icon: ImageVector, title: String, hint: String, onClick: () -> Unit) {
    SettingRow(title, subtitle = hint, subtitleLines = 3, leading = {
        SettingIcon(icon)
    }, trailing = { ListChevron() }, onClick = onClick)
}
