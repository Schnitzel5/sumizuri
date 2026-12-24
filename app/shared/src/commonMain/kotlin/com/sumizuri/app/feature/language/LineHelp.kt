package com.sumizuri.app.feature.language

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.sumizuri.app.data.language.BuiltInWords
import com.sumizuri.app.data.language.KnownLanguages
import com.sumizuri.app.data.language.KnownLine
import com.sumizuri.app.data.language.Languages
import com.sumizuri.app.data.language.Phrase
import com.sumizuri.app.data.language.WordHelp
import com.sumizuri.app.data.language.fillPlaces
import com.sumizuri.app.data.language.valuePlaces
import com.sumizuri.app.shared.resources.Res
import com.sumizuri.app.shared.resources.words_ask_failed
import com.sumizuri.app.shared.resources.words_ask_google
import com.sumizuri.app.shared.resources.words_ask_note
import com.sumizuri.app.shared.resources.words_copy_english
import com.sumizuri.app.shared.resources.words_getting
import com.sumizuri.app.shared.resources.words_help_other
import com.sumizuri.app.shared.resources.words_help_similar
import com.sumizuri.app.shared.resources.words_help_terms
import com.sumizuri.app.shared.resources.words_looks_like
import com.sumizuri.app.ui.kit.chips.SoftActionChip
import com.sumizuri.app.ui.kit.setting.settingPlate
import com.sumizuri.app.ui.kit.text.NoteText
import com.sumizuri.app.ui.kit.text.WorkingRow
import com.sumizuri.app.ui.language.TranslatedLanguages
import com.sumizuri.app.ui.language.stringResource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// What there is to help with one line.
private class Help(
    val terms: List<KnownLine> = emptyList(),
    val similar: List<KnownLine> = emptyList(),
    // The line in the other languages on this device, by the name of the language.
    val others: List<Pair<String, String>> = emptyList(),
)

// The words of the other languages on this device, for people who know one of them better than English.
private suspend fun otherLanguages(but: String): List<Pair<String, Map<String, Phrase>>> {
    val book = Languages.book.value
    val codes = (book.saved.map { it.code } + TranslatedLanguages.map { it.first }).distinct() - setOf(but, "en")
    return codes.map { code ->
        val name = book.savedIn(code)?.name ?: KnownLanguages[code] ?: code
        name to (Languages.read(code)?.words ?: BuiltInWords.of(code))
    }
}

// The help under the field of a line: how the terms in it are called elsewhere, lines that are like it, other languages, and what a translator makes of it when asked.
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LineHelp(
    line: TranslateLine,
    lines: List<TranslateLine>,
    code: String,
    suggest: suspend (String) -> String?,
    onAdd: (String) -> Unit,
    onUse: (String) -> Unit,
) {
    val words by produceState<WordHelp?>(null, lines) {
        value = withContext(Dispatchers.Default) {
            WordHelp(
                lines
                    .mapNotNull { each ->
                        val shown = each.shown ?: return@mapNotNull null
                        each.key to KnownLine(each.english.shortText(), shown.shortText())
                    }.toMap(),
            )
        }
    }
    val languages by produceState(emptyList<Pair<String, Map<String, Phrase>>>(), code) { value = otherLanguages(code) }
    val source = line.english.shortText()
    val help by produceState(Help(), line.key, words, languages) {
        val known = words ?: return@produceState
        value = withContext(Dispatchers.Default) {
            Help(
                known.termsIn(source),
                known.like(line.key, source),
                languages.mapNotNull { (name, texts) -> texts[line.key]?.let { name to it.shortText() } },
            )
        }
    }
    val scope = rememberCoroutineScope()
    var asking by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    var answer by remember { mutableStateOf<String?>(null) }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SoftActionChip({ onUse(source) }, { Text(stringResource(Res.string.words_copy_english)) })
        SoftActionChip(
            {
                asking = true
                failed = false
                scope.launch {
                    answer = suggest(source)
                    failed = answer == null
                    asking = false
                }
            },
            { Text(stringResource(Res.string.words_ask_google)) },
            enabled = !asking && answer == null,
        )
    }
    if (asking) WorkingRow(stringResource(Res.string.words_getting))
    if (failed) NoteText(stringResource(Res.string.words_ask_failed), error = true)
    answer?.let { text ->
        Suggestion(stringResource(Res.string.words_ask_note), text) { onUse(text) }
    }
    if (help.terms.isNotEmpty()) {
        Title(stringResource(Res.string.words_help_terms))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for (term in help.terms) {
                SoftActionChip({ onAdd(term.translated) }, { Text("${term.english}: ${term.translated}") })
            }
        }
    }
    if (help.similar.isNotEmpty()) {
        Title(stringResource(Res.string.words_help_similar))
        for (each in help.similar) Suggestion(each.english, each.translated) { onUse(each.translated) }
    }
    if (help.others.isNotEmpty()) {
        Title(stringResource(Res.string.words_help_other))
        for ((name, text) in help.others) Suggestion(name, text, null)
    }
}

@Composable
private fun Title(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

// A text that can go into the field with a tap, with where it is from over it.
@Composable
private fun Suggestion(from: String, text: String, onUse: (() -> Unit)?) {
    Column(
        Modifier
            .fillMaxWidth()
            .settingPlate()
            .then(if (onUse != null) Modifier.clickable(onClick = onUse) else Modifier)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(from, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline)
        Text(text, style = MaterialTheme.typography.bodyLarge)
    }
}

// What stands in for a name while a line is only looked at.
private const val SampleName = "Abc"
private const val SampleNumber = 3
private const val MostValues = 9

// The text the way the app will show it, with made up values in their places. Shown only for a text that has some.
@Composable
internal fun LooksLike(text: String, count: Int?) {
    val places = remember(text) { valuePlaces(text) }
    if (places.isEmpty()) return
    val values = (1..MostValues)
        .map { at -> if ("%$at\$s" in places) SampleName else (count ?: SampleNumber) }
        .toTypedArray<Any>()
    val shown = fillPlaces(text, values) ?: return
    Text(
        stringResource(Res.string.words_looks_like, shown),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.outline,
    )
}
