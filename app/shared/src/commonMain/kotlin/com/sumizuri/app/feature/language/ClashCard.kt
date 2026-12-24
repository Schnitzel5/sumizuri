package com.sumizuri.app.feature.language

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.sumizuri.app.data.language.Phrase
import com.sumizuri.app.shared.resources.Res
import com.sumizuri.app.shared.resources.undo
import com.sumizuri.app.shared.resources.words_changed_many
import com.sumizuri.app.shared.resources.words_decide
import com.sumizuri.app.shared.resources.words_keep
import com.sumizuri.app.shared.resources.words_keep_all
import com.sumizuri.app.shared.resources.words_mark_mine
import com.sumizuri.app.shared.resources.words_not_yet
import com.sumizuri.app.shared.resources.words_replaced
import com.sumizuri.app.shared.resources.words_side_new
import com.sumizuri.app.shared.resources.words_use_all
import com.sumizuri.app.shared.resources.words_use_new
import com.sumizuri.app.ui.kit.art.InkOutlinedButton
import com.sumizuri.app.ui.kit.art.InkTextButton
import com.sumizuri.app.ui.kit.setting.settingPlate
import com.sumizuri.app.ui.kit.text.NoteText
import com.sumizuri.app.ui.language.pluralStringResource
import com.sumizuri.app.ui.language.stringResource

// What there is to decide after an update, with one tap for all of it. Leaving the page decides nothing, and the lines wait.
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DecideAll(count: Int, onKeep: () -> Unit, onUse: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        NoteText(pluralStringResource(Res.plurals.words_decide, count, count))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            InkOutlinedButton(onKeep) { Text(stringResource(Res.string.words_keep_all)) }
            InkOutlinedButton(onUse) { Text(stringResource(Res.string.words_use_all)) }
        }
    }
}

// Says that many lines were changed at once, with a way to take it back.
@Composable
internal fun UndoNote(undo: Undo, onUndo: () -> Unit) {
    val count = undo.before.size
    val text = if (undo.replaced) Res.plurals.words_replaced else Res.plurals.words_changed_many
    ActionNote(pluralStringResource(text, count, count), stringResource(Res.string.undo), onUndo)
}

// Something that just happened, with one button beside it.
@Composable
internal fun ActionNote(text: String, action: String, onAction: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().settingPlate().padding(start = 14.dp, end = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text,
            Modifier.weight(1f).padding(vertical = 14.dp),
            style = MaterialTheme.typography.bodyMedium,
        )
        InkTextButton(onAction) { Text(action) }
    }
}

// A line both the person and somebody else changed: the English, the two versions one under the other, and a button for each. A tap on the card opens it to be written anew.
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ClashCard(line: TranslateLine, onKeep: () -> Unit, onUse: () -> Unit, onOpen: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .settingPlate()
            .clickable(onClick = onOpen)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            line.english.shortText(),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Side(stringResource(Res.string.words_mark_mine), line.own?.phrase)
        Side(stringResource(Res.string.words_side_new), line.now)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            InkOutlinedButton(onKeep) { Text(stringResource(Res.string.words_keep)) }
            InkOutlinedButton(onUse) { Text(stringResource(Res.string.words_use_new)) }
        }
    }
}

// One of the two versions with a word on whose it is. Every form is shown, as they may differ in only one.
@Composable
private fun Side(whose: String, phrase: Phrase?) {
    Column {
        Text(whose, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
        Text(
            phrase?.texts?.distinct()?.joinToString(" / ") ?: stringResource(Res.string.words_not_yet),
            style = MaterialTheme.typography.bodyLarge,
        )
    }
}
