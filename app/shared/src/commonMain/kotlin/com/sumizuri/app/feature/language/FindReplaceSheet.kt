package com.sumizuri.app.feature.language

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.sumizuri.app.data.language.Phrase
import com.sumizuri.app.data.language.fits
import com.sumizuri.app.shared.resources.Res
import com.sumizuri.app.shared.resources.words_find
import com.sumizuri.app.shared.resources.words_find_case
import com.sumizuri.app.shared.resources.words_find_title
import com.sumizuri.app.shared.resources.words_find_whole
import com.sumizuri.app.shared.resources.words_found
import com.sumizuri.app.shared.resources.words_replace_all
import com.sumizuri.app.shared.resources.words_replace_skipped
import com.sumizuri.app.shared.resources.words_replace_with
import com.sumizuri.app.ui.kit.art.InkButton
import com.sumizuri.app.ui.kit.chips.ChipRow
import com.sumizuri.app.ui.kit.chips.ToggleChip
import com.sumizuri.app.ui.kit.input.SoftField
import com.sumizuri.app.ui.kit.page.AppSheet
import com.sumizuri.app.ui.kit.setting.settingPlate
import com.sumizuri.app.ui.kit.text.NoteText
import com.sumizuri.app.ui.language.pluralStringResource
import com.sumizuri.app.ui.language.stringResource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// How many of the changes are shown before they are made.
private const val MostShown = 20

// What a replacement would do: the lines it changes, and how many it would break and so leaves alone.
private class Found(val changes: Map<TranslateLine, Phrase> = emptyMap(), val skipped: Int = 0)

private val WordSign = Regex("""[\p{L}\p{N}]""")

// The places a text is found at. A whole word is one with no letter right before or after it.
private fun placesOf(text: String, find: String, sameCase: Boolean, whole: Boolean): List<Int> = buildList {
    var at = text.indexOf(find, 0, !sameCase)
    while (at >= 0) {
        val before = text.getOrNull(at - 1)?.toString().orEmpty()
        val after = text.getOrNull(at + find.length)?.toString().orEmpty()
        if (!whole || (!WordSign.matches(before) && !WordSign.matches(after))) add(at)
        at = text.indexOf(find, at + find.length, !sameCase)
    }
}

private fun replaceIn(text: String, find: String, with: String, sameCase: Boolean, whole: Boolean): String {
    var result = text
    for (at in placesOf(text, find, sameCase, whole).asReversed()) {
        // A word that began with a capital letter still does.
        val capital = !sameCase && text[at].isUpperCase() && find.firstOrNull()?.isUpperCase() == false
        val put = if (capital) with.replaceFirstChar { it.uppercase() } else with
        result = result.replaceRange(at, at + find.length, put)
    }
    return result
}

private fun search(lines: List<TranslateLine>, find: String, with: String, sameCase: Boolean, whole: Boolean): Found {
    if (find.isBlank()) return Found()
    var skipped = 0
    val changes = buildMap {
        for (line in lines) {
            val now = line.shown ?: continue
            val next = when (now) {
                is Phrase.Plain -> Phrase.Plain(replaceIn(now.text, find, with, sameCase, whole))

                is Phrase.Counted -> Phrase.Counted(
                    now.forms.mapValues { replaceIn(it.value, find, with, sameCase, whole) },
                )
            }
            if (next == now) continue
            if (fits(line.english, next)) put(line, next) else skipped++
        }
    }
    return Found(changes, skipped)
}

// Changes a word in many translated lines at once, after showing what would change.
@Composable
internal fun FindReplaceSheet(
    lines: List<TranslateLine>,
    onReplace: (Map<TranslateLine, Phrase>) -> Unit,
    onDismiss: () -> Unit,
) = AppSheet(onDismiss, title = stringResource(Res.string.words_find_title)) {
    var find by rememberSaveable { mutableStateOf("") }
    var with by rememberSaveable { mutableStateOf("") }
    var sameCase by rememberSaveable { mutableStateOf(false) }
    var whole by rememberSaveable { mutableStateOf(true) }
    val found by produceState(Found(), lines, find, with, sameCase, whole) {
        value = withContext(Dispatchers.Default) { search(lines, find, with, sameCase, whole) }
    }
    SoftField(find, { find = it }, hint = stringResource(Res.string.words_find))
    SoftField(with, { with = it }, hint = stringResource(Res.string.words_replace_with))
    ChipRow {
        ToggleChip(stringResource(Res.string.words_find_whole), whole, { whole = !whole })
        ToggleChip(stringResource(Res.string.words_find_case), sameCase, { sameCase = !sameCase })
    }
    val count = found.changes.size
    if (find.isNotBlank()) {
        NoteText(pluralStringResource(Res.plurals.words_found, count, count))
        if (found.skipped > 0) {
            NoteText(pluralStringResource(Res.plurals.words_replace_skipped, found.skipped, found.skipped))
        }
    }
    InkButton({
        onReplace(found.changes)
    }, enabled = count > 0 && with.isNotBlank()) { Text(stringResource(Res.string.words_replace_all)) }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        for ((line, next) in found.changes.entries.take(MostShown)) {
            Column(
                Modifier.fillMaxWidth().settingPlate().padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(
                    line.shown?.shortText().orEmpty(),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(next.shortText(), style = MaterialTheme.typography.bodyLarge)
            }
        }
    }
}
