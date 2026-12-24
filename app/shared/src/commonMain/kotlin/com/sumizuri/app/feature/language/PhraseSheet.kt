package com.sumizuri.app.feature.language

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.sumizuri.app.data.language.Phrase
import com.sumizuri.app.data.language.PhraseFault
import com.sumizuri.app.data.language.PluralForm
import com.sumizuri.app.data.language.exampleOf
import com.sumizuri.app.data.language.faultOf
import com.sumizuri.app.data.language.pluralFormsOf
import com.sumizuri.app.data.language.valuePlaces
import com.sumizuri.app.shared.resources.Res
import com.sumizuri.app.shared.resources.words_changed_note
import com.sumizuri.app.shared.resources.words_clash_note
import com.sumizuri.app.shared.resources.words_drop
import com.sumizuri.app.shared.resources.words_english
import com.sumizuri.app.shared.resources.words_fault_extra
import com.sumizuri.app.shared.resources.words_fault_link
import com.sumizuri.app.shared.resources.words_fault_long
import com.sumizuri.app.shared.resources.words_fault_missing
import com.sumizuri.app.shared.resources.words_form_count
import com.sumizuri.app.shared.resources.words_form_other
import com.sumizuri.app.shared.resources.words_line
import com.sumizuri.app.shared.resources.words_places
import com.sumizuri.app.shared.resources.words_save
import com.sumizuri.app.shared.resources.words_save_next
import com.sumizuri.app.shared.resources.words_waiting_note
import com.sumizuri.app.ui.kit.art.InkButton
import com.sumizuri.app.ui.kit.art.InkOutlinedButton
import com.sumizuri.app.ui.kit.art.InkTextButton
import com.sumizuri.app.ui.kit.chips.SoftActionChip
import com.sumizuri.app.ui.kit.input.SoftField
import com.sumizuri.app.ui.kit.page.AppSheet
import com.sumizuri.app.ui.kit.setting.settingPlate
import com.sumizuri.app.ui.kit.text.NoteText
import com.sumizuri.app.ui.language.stringResource

// One line opened to be written: the English, what to know about it, a field for each form it needs, the values to put in, and what is wrong while something is.
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PhraseSheet(
    line: TranslateLine,
    code: String,
    hasNext: Boolean,
    onSave: (Phrase, Boolean) -> Unit,
    onDrop: () -> Unit,
    onDismiss: () -> Unit,
) = AppSheet(onDismiss, title = stringResource(Res.string.words_line)) {
    key(line.key) {
        val forms = remember { if (line.english is Phrase.Counted) pluralFormsOf(code) else emptyList() }
        val typed = remember { mutableStateMapOf<PluralForm, String>().apply { putAll(startOf(line.shown)) } }
        val phrase = phraseFrom(forms, typed)
        val fault = phrase?.let { faultOf(line.english, it) }
        val places = remember {
            line.english.texts
                .flatMap(::valuePlaces)
                .distinct()
        }
        English(line)
        Notes(line)
        if (forms.isEmpty()) {
            Writing(typed[PluralForm.Other].orEmpty(), null, places) { typed[PluralForm.Other] = it }
        } else {
            for (form in forms) {
                val label = if (form == PluralForm.Other) {
                    stringResource(Res.string.words_form_other)
                } else {
                    stringResource(Res.string.words_form_count, exampleOf(code, form)?.toString().orEmpty())
                }
                Writing(typed[form].orEmpty(), label, places) { typed[form] = it }
            }
        }
        if (fault != null) NoteText(faultText(fault, places), error = true)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            val ready = phrase != null && fault == null
            if (hasNext) {
                InkButton({ phrase?.let { onSave(it, true) } }, enabled = ready) {
                    Text(stringResource(Res.string.words_save_next))
                }
                InkOutlinedButton({ phrase?.let { onSave(it, false) } }, enabled = ready) {
                    Text(stringResource(Res.string.words_save))
                }
            } else {
                InkButton({ phrase?.let { onSave(it, false) } }, enabled = ready) {
                    Text(stringResource(Res.string.words_save))
                }
            }
            if (line.own != null) InkTextButton(onDrop) { Text(stringResource(Res.string.words_drop)) }
        }
    }
}

// The texts the fields start with. A plain line uses the field of the last form.
private fun startOf(phrase: Phrase?): Map<PluralForm, String> = when (phrase) {
    null -> emptyMap()
    is Phrase.Plain -> mapOf(PluralForm.Other to phrase.text)
    is Phrase.Counted -> phrase.forms
}

// What was typed as a line, or null while the part that is always needed is empty. Forms left empty use the last one.
private fun phraseFrom(forms: List<PluralForm>, typed: Map<PluralForm, String>): Phrase? {
    val main = typed[PluralForm.Other]?.trim().orEmpty()
    if (main.isEmpty()) return null
    if (forms.isEmpty()) return Phrase.Plain(main)
    return Phrase.Counted(
        forms.mapNotNull { form -> typed[form]?.trim()?.takeIf { it.isNotEmpty() }?.let { form to it } }.toMap(),
    )
}

// The English to translate, which can be selected and copied, with the key of the line under it for people who know the code.
@Composable
private fun English(line: TranslateLine) {
    Column(
        Modifier.fillMaxWidth().settingPlate().padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            stringResource(Res.string.words_english),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.outline,
        )
        SelectionContainer {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                line.english.texts.forEach { Text(it, style = MaterialTheme.typography.bodyLarge) }
            }
        }
        Text(line.key, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline)
    }
}

@Composable
private fun Notes(line: TranslateLine) {
    if (line.outdated && line.own == null) NoteText(stringResource(Res.string.words_changed_note))
    if (line.clash) {
        line.now?.let { NoteText(stringResource(Res.string.words_clash_note, it.texts.joinToString(" / "))) }
    }
    line.waiting?.let { NoteText(stringResource(Res.string.words_waiting_note, it.texts.joinToString(" / "))) }
}

// A field for one form of the line, with the values that are not in it yet as chips that add them.
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Writing(text: String, label: String?, places: List<String>, onText: (String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (label != null) {
            Text(
                label,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        SoftField(text, onText, singleLine = false, minLines = if (label == null) 2 else 1)
        val left = places.filter { it !in text }
        if (left.isNotEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (place in left) {
                    SoftActionChip({
                        onText(
                            if (text.isEmpty() ||
                                text.endsWith(' ')
                            ) {
                                text + place
                            } else {
                                "$text $place"
                            },
                        )
                    }, {
                        Text(place)
                    })
                }
            }
            Text(
                stringResource(Res.string.words_places),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.outline,
            )
        }
    }
}

@Composable
private fun faultText(fault: PhraseFault, places: List<String>): String = when (fault) {
    PhraseFault.MissingValue -> stringResource(Res.string.words_fault_missing, places.joinToString(" "))
    PhraseFault.ExtraValue -> stringResource(Res.string.words_fault_extra)
    PhraseFault.TooLong -> stringResource(Res.string.words_fault_long)
    PhraseFault.Link -> stringResource(Res.string.words_fault_link)
}
