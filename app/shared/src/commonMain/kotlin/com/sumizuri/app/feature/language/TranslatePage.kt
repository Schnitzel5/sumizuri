package com.sumizuri.app.feature.language

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.sumizuri.app.data.LocalAppContainer
import com.sumizuri.app.data.language.KnownLanguages
import com.sumizuri.app.data.language.Languages
import com.sumizuri.app.data.language.Phrase
import com.sumizuri.app.data.language.PluralForm
import com.sumizuri.app.data.model.library.searchText
import com.sumizuri.app.shared.resources.Res
import com.sumizuri.app.shared.resources.words_all_done
import com.sumizuri.app.shared.resources.words_filter_all
import com.sumizuri.app.shared.resources.words_filter_changed
import com.sumizuri.app.shared.resources.words_filter_clash
import com.sumizuri.app.shared.resources.words_filter_mine
import com.sumizuri.app.shared.resources.words_filter_missing
import com.sumizuri.app.shared.resources.words_getting
import com.sumizuri.app.shared.resources.words_into
import com.sumizuri.app.shared.resources.words_mark_changed
import com.sumizuri.app.shared.resources.words_mark_mine
import com.sumizuri.app.shared.resources.words_mark_waiting
import com.sumizuri.app.shared.resources.words_not_yet
import com.sumizuri.app.shared.resources.words_nothing
import com.sumizuri.app.shared.resources.words_offline
import com.sumizuri.app.shared.resources.words_progress
import com.sumizuri.app.shared.resources.words_search
import com.sumizuri.app.shared.resources.words_send
import com.sumizuri.app.shared.resources.words_translate
import com.sumizuri.app.shared.resources.words_try
import com.sumizuri.app.shared.resources.words_try_hint
import com.sumizuri.app.ui.kit.art.InkLinearProgressIndicator
import com.sumizuri.app.ui.kit.art.InkTextButton
import com.sumizuri.app.ui.kit.chips.ChipRow
import com.sumizuri.app.ui.kit.chips.ChoiceChip
import com.sumizuri.app.ui.kit.input.AppSearchBar
import com.sumizuri.app.ui.kit.page.HidingBarFrame
import com.sumizuri.app.ui.kit.page.PageList
import com.sumizuri.app.ui.kit.page.PageTopBar
import com.sumizuri.app.ui.kit.page.ReadableColumn
import com.sumizuri.app.ui.kit.setting.ChoiceSetting
import com.sumizuri.app.ui.kit.setting.SettingsSection
import com.sumizuri.app.ui.kit.setting.SwitchSetting
import com.sumizuri.app.ui.kit.setting.settingPlate
import com.sumizuri.app.ui.kit.text.NoteText
import com.sumizuri.app.ui.kit.text.WorkingRow
import com.sumizuri.app.ui.language.Words
import com.sumizuri.app.ui.language.stringResource

// The page to translate the app on: the language and how far it is, a search and filters, and every line with the English over its translation. A tap on a line opens it to be written, and the lines of the person are sent from the bar.
@Composable
fun TranslateRoute(onBack: () -> Unit) {
    val container = LocalAppContainer.current
    val model = viewModel { TranslateViewModel(Words.layer?.code.orEmpty(), container.settings) }
    val state by model.state.collectAsStateWithLifecycle()
    val book by Languages.book.collectAsStateWithLifecycle()
    var filter by rememberSaveable { mutableStateOf(LineFilter.Missing) }
    var query by rememberSaveable { mutableStateOf("") }
    var openKey by rememberSaveable { mutableStateOf<String?>(null) }
    var sending by rememberSaveable { mutableStateOf(false) }
    // A line just written stays in the list until the filter changes, so the list does not jump under the finger.
    var kept by remember(filter, state.code) { mutableStateOf(emptySet<String>()) }
    val shown = remember(state.lines, filter, query, kept) { linesFor(state.lines, filter, query, kept) }
    // A language with nothing missing opens on all of its lines.
    LaunchedEffect(state.code, state.lines.isNotEmpty()) {
        if (state.lines.isNotEmpty() && state.lines.none { it.missing } && filter == LineFilter.Missing) {
            filter = if (state.lines.any { it.toCheck }) LineFilter.ToCheck else LineFilter.All
        }
    }
    // Lines to decide on come first, also when they only turn up with the newest words.
    LaunchedEffect(state.code, state.clashes > 0) {
        if (state.clashes > 0) {
            filter = LineFilter.Clash
        } else if (filter == LineFilter.Clash && state.lines.isNotEmpty()) {
            filter = if (state.own > 0) LineFilter.Mine else LineFilter.All
        }
    }
    ReadableColumn {
        HidingBarFrame(top = {
            PageTopBar(
                stringResource(Res.string.words_translate),
                subtitle = state.name,
                onBack = onBack,
            ) {
                if (state.own > 0) {
                    InkTextButton({ sending = true }) { Text("${stringResource(Res.string.words_send)} ${state.own}") }
                }
            }
        }) {
            PageList(Modifier.fillMaxSize(), gap = 6.dp) {
                item(key = "head") {
                    Head(state, book.tryOut, model::open, model::setTryOut)
                }
                item(key = "find") {
                    Column(Modifier.padding(vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        AppSearchBar(query, { query = it }, stringResource(Res.string.words_search), pauseMs = 150)
                        Filters(state.lines, filter) { filter = it }
                    }
                }
                if (state.replaced.isNotEmpty()) {
                    item(key = "undo") { ReplacedNote(state.replaced.size, model::undoUseNew) }
                }
                if (filter == LineFilter.Clash && state.clashes > 0) {
                    item(key = "decide") {
                        val waiting = state.lines.filter { it.clash }
                        DecideAll(waiting.size, { model.keepMine(waiting) }, { model.useNew(waiting) })
                    }
                }
                if (state.lines.isNotEmpty() && shown.isEmpty()) {
                    item(key = "empty") {
                        val done = query.isBlank() && filter == LineFilter.Missing
                        NoteText(stringResource(if (done) Res.string.words_all_done else Res.string.words_nothing))
                    }
                }
                items(shown, key = { it.key }) { line ->
                    if (line.clash) {
                        ClashCard(line, { model.keepMine(listOf(line)) }, { model.useNew(listOf(line)) }) {
                            openKey =
                                line.key
                        }
                    } else {
                        LineCard(line) { openKey = line.key }
                    }
                }
            }
        }
    }
    val open = openKey?.let { key -> state.lines.firstOrNull { it.key == key } }
    if (open != null) {
        val at = shown.indexOfFirst { it.key == open.key }
        val next = shown.drop(at + 1).firstOrNull { it.key !in kept && it.key != open.key }
        PhraseSheet(
            open,
            state.code,
            hasNext = next != null,
            onSave = { phrase, goOn ->
                kept = kept + open.key
                model.save(open, phrase)
                openKey = next?.key.takeIf { goOn }
            },
            onDrop = {
                model.drop(open)
                openKey = null
            },
            onDismiss = { openKey = null },
        )
    }
    if (sending) {
        SendSheet(state, book.by, model::send) {
            sending = false
            model.closeSend()
        }
    }
}

// The lines a filter and a search leave, with the ones just written still among them.
private fun linesFor(
    lines: List<TranslateLine>,
    filter: LineFilter,
    query: String,
    kept: Set<String>,
): List<TranslateLine> {
    val word = searchText(query.trim())
    return lines.filter { line ->
        val fits = when (filter) {
            LineFilter.Clash -> line.clash
            LineFilter.Missing -> line.missing
            LineFilter.ToCheck -> line.toCheck
            LineFilter.Mine -> line.own != null
            LineFilter.All -> true
        }
        (fits || line.key in kept) && (
            word.isEmpty() || line.english.texts.any { word in searchText(it) } ||
                line.shown
                    ?.texts
                    .orEmpty()
                    .any { word in searchText(it) } || query.trim() == line.key
            )
    }
}

// The language, how many of its lines are done, whether the newest words are here, and the switch that shows the lines of the person in the app.
@Composable
private fun Head(state: TranslateState, tryOut: Boolean, onOpen: (String) -> Unit, onTryOut: (Boolean) -> Unit) {
    val book by Languages.book.collectAsStateWithLifecycle()
    val names = remember(book) { KnownLanguages + book.offered.associate { it.code to it.name } + book.extra }
    val done = state.lines.count { !it.missing }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SettingsSection {
            padded {
                val codes = (names.keys + state.code).filter { it != "en" }.sortedBy { names[it] ?: it }
                ChoiceSetting(
                    Res.string.words_into,
                    codes,
                    state.code,
                    { names[it] ?: it },
                    icon = Icons.Outlined.Translate,
                    onSelect = onOpen,
                )
            }
            padded {
                Column(Modifier.padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        stringResource(Res.string.words_progress, done, state.lines.size),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    InkLinearProgressIndicator(
                        progress = { if (state.lines.isEmpty()) 0f else done.toFloat() / state.lines.size },
                        modifier = Modifier.fillMaxWidth().height(4.dp),
                    )
                }
            }
            if (state.own > 0) {
                padded {
                    SwitchSetting(
                        Res.string.words_try,
                        tryOut,
                        onTryOut,
                        Res.string.words_try_hint,
                        Icons.Outlined.Visibility,
                    )
                }
            }
        }
        when (state.freshness) {
            Freshness.Getting -> WorkingRow(
                stringResource(Res.string.words_getting),
                Modifier.padding(horizontal = 14.dp),
            )

            Freshness.Offline -> NoteText(
                stringResource(Res.string.words_offline),
                Modifier.padding(horizontal = 14.dp),
            )

            Freshness.Fresh -> Unit
        }
    }
}

@Composable
private fun Filters(lines: List<TranslateLine>, filter: LineFilter, onFilter: (LineFilter) -> Unit) {
    val counts = remember(lines) {
        Triple(lines.count { it.missing }, lines.count { it.toCheck }, lines.count { it.own != null })
    }
    val clashes = remember(lines) { lines.count { it.clash } }
    ChipRow {
        if (clashes > 0 || filter == LineFilter.Clash) {
            ChoiceChip(stringResource(Res.string.words_filter_clash, clashes), filter == LineFilter.Clash, {
                onFilter(LineFilter.Clash)
            })
        }
        ChoiceChip(stringResource(Res.string.words_filter_missing, counts.first), filter == LineFilter.Missing, {
            onFilter(LineFilter.Missing)
        })
        // Filters with nothing in them are left out, but never the one in use.
        if (counts.second > 0 || filter == LineFilter.ToCheck) {
            ChoiceChip(stringResource(Res.string.words_filter_changed, counts.second), filter == LineFilter.ToCheck, {
                onFilter(LineFilter.ToCheck)
            })
        }
        if (counts.third > 0 || filter == LineFilter.Mine) {
            ChoiceChip(stringResource(Res.string.words_filter_mine, counts.third), filter == LineFilter.Mine, {
                onFilter(LineFilter.Mine)
            })
        }
        ChoiceChip(stringResource(Res.string.words_filter_all), filter == LineFilter.All, { onFilter(LineFilter.All) })
    }
}

// The one text that stands for a line in the list, which for a counted line is the form most counts take.
internal fun Phrase.shortText(): String = when (this) {
    is Phrase.Plain -> text
    is Phrase.Counted -> forms[PluralForm.Other] ?: texts.firstOrNull().orEmpty()
}

// A line in the list: the English small, its translation under it, and what there is to know about it.
@Composable
private fun LineCard(line: TranslateLine, onOpen: () -> Unit) {
    val mark = when {
        line.own != null -> Res.string.words_mark_mine
        line.outdated -> Res.string.words_mark_changed
        line.waiting != null -> Res.string.words_mark_waiting
        else -> null
    }
    Column(
        Modifier
            .fillMaxWidth()
            .settingPlate()
            .clickable(onClick = onOpen)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Text(
            line.english.shortText(),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )
        val now = line.shown
        Text(
            now?.shortText() ?: stringResource(Res.string.words_not_yet),
            style = MaterialTheme.typography.bodyLarge,
            color = if (now == null) MaterialTheme.colorScheme.outline else MaterialTheme.colorScheme.onSurface,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )
        if (mark != null) {
            Text(
                stringResource(mark),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
            )
        }
    }
}
