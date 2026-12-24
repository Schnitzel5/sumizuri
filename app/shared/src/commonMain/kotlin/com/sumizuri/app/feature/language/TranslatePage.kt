package com.sumizuri.app.feature.language

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import com.sumizuri.app.data.language.AppPart
import com.sumizuri.app.data.language.Phrase
import com.sumizuri.app.data.language.PluralForm
import com.sumizuri.app.shared.resources.Res
import com.sumizuri.app.shared.resources.ok
import com.sumizuri.app.shared.resources.words_all_done
import com.sumizuri.app.shared.resources.words_mark_changed
import com.sumizuri.app.shared.resources.words_mark_mine
import com.sumizuri.app.shared.resources.words_not_yet
import com.sumizuri.app.shared.resources.words_nothing
import com.sumizuri.app.shared.resources.words_search
import com.sumizuri.app.shared.resources.words_send
import com.sumizuri.app.shared.resources.words_translate
import com.sumizuri.app.ui.kit.art.InkTextButton
import com.sumizuri.app.ui.kit.card.AppSectionLabel
import com.sumizuri.app.ui.kit.input.AppSearchBar
import com.sumizuri.app.ui.kit.input.MenuButton
import com.sumizuri.app.ui.kit.input.SelectButton
import com.sumizuri.app.ui.kit.page.HidingBarFrame
import com.sumizuri.app.ui.kit.page.PageList
import com.sumizuri.app.ui.kit.page.PageTopBar
import com.sumizuri.app.ui.kit.page.ReadableColumn
import com.sumizuri.app.ui.kit.setting.settingPlate
import com.sumizuri.app.ui.kit.text.NoteText
import com.sumizuri.app.ui.language.PageLines
import com.sumizuri.app.ui.language.Words
import com.sumizuri.app.ui.language.stringResource

// The page to translate the app on: the language and how far it is, a search with filters, parts and an order, and every line with the English over its translation. A tap on a line opens it to be written, and the lines of the person are sent from the bar.
@Composable
fun TranslateRoute(onBack: () -> Unit) {
    val container = LocalAppContainer.current
    val model = viewModel { TranslateViewModel(Words.layer?.code.orEmpty(), container.settings) }
    val state by model.state.collectAsStateWithLifecycle()
    var filter by rememberSaveable { mutableStateOf(LineFilter.Missing) }
    var part by rememberSaveable { mutableStateOf<AppPart?>(null) }
    var order by rememberSaveable { mutableStateOf(LineOrder.Parts) }
    var query by rememberSaveable { mutableStateOf("") }
    var openKey by rememberSaveable { mutableStateOf<String?>(null) }
    var sheet by rememberSaveable { mutableStateOf<TranslateSheet?>(null) }
    val view = LineView(filter, part, order, query)
    // A line just written stays in the list until the filter changes, so the list does not jump under the finger.
    var kept by remember(filter, part, state.code) { mutableStateOf(emptySet<String>()) }
    val shown = remember(state.lines, state.page, view, kept) { linesFor(state.lines, view, state.page, kept) }
    val inPart = remember(state.lines, part) { state.lines.filter { part == null || it.part == part } }
    LaunchedEffect(Unit) {
        if (model.arrive()) {
            filter = LineFilter.Page
            part = null
            query = ""
        }
    }
    DisposableEffect(Unit) {
        PageLines.resting = true
        onDispose { PageLines.resting = false }
    }
    // A language with nothing missing opens on all of its lines.
    LaunchedEffect(state.code, state.lines.isNotEmpty()) {
        if (state.lines.isNotEmpty() && state.lines.none { it.missing } && filter == LineFilter.Missing) {
            filter = if (state.lines.any { it.toCheck }) LineFilter.ToCheck else LineFilter.All
        }
    }
    // Lines to decide on come first, also when they only turn up with the newest words, but never before the page the person asked for.
    LaunchedEffect(state.code, state.clashes > 0) {
        if (state.clashes > 0) {
            if (filter != LineFilter.Page) filter = LineFilter.Clash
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
                    InkTextButton({ sheet = TranslateSheet.Send }) {
                        Text("${stringResource(Res.string.words_send)} ${state.own}")
                    }
                }
                MoreMenu(state, { sheet = TranslateSheet.Find }, model::openFile)
            }
        }) {
            PageList(Modifier.fillMaxSize(), gap = 6.dp) {
                item(key = "head") {
                    TranslateHead(state, model::open, model::setTryOut, model::setPick)
                }
                item(key = "find") {
                    Column(Modifier.padding(vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        AppSearchBar(query, { query = it }, stringResource(Res.string.words_search), pauseMs = 150)
                        Filters(inPart, state.page, filter) { filter = it }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            SelectButton(partName(part), sheet == TranslateSheet.Parts) { sheet = TranslateSheet.Parts }
                            MenuButton(LineOrder.entries, order, { orderName(it) }) { order = it }
                        }
                    }
                }
                state.opened?.let { opened ->
                    item(
                        key = "opened",
                    ) { ActionNote(openedText(opened), stringResource(Res.string.ok), model::closeOpened) }
                }
                state.undo?.let { undo ->
                    item(key = "undo") { UndoNote(undo, model::undo) }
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
                // Under the name of its part each, while all parts are in the list.
                val groups = if (order == LineOrder.Parts &&
                    part == null
                ) {
                    shown.groupBy { it.part }
                } else {
                    mapOf(null to shown)
                }
                for ((each, lines) in groups) {
                    if (each != null) item(key = "part ${each.name}") { AppSectionLabel(partName(each)) }
                    items(lines, key = { it.key }) { line ->
                        if (line.clash) {
                            ClashCard(line, { model.keepMine(listOf(line)) }, { model.useNew(listOf(line)) }) {
                                openKey = line.key
                            }
                        } else {
                            LineCard(line) { openKey = line.key }
                        }
                    }
                }
            }
        }
    }
    val at = shown.indexOfFirst { it.key == openKey }
    val open = shown.getOrNull(at) ?: state.lines.firstOrNull { it.key == openKey }
    if (open != null) {
        PhraseSheet(
            open,
            state.lines,
            state.code,
            place = if (at < 0) null else at + 1 to shown.size,
            suggest = model::suggest,
            onLeave = { phrase, step ->
                if (phrase != null) {
                    kept = kept + open.key
                    model.save(open, phrase)
                }
                openKey = when (step) {
                    Step.Close -> null
                    Step.Before -> shown.getOrNull(at - 1)?.key
                    Step.After -> shown.getOrNull(at + 1)?.key
                }
            },
            onDrop = {
                model.drop(open)
                openKey = null
            },
            onDismiss = { openKey = null },
        )
    }
    val close = { sheet = null }
    when (sheet) {
        TranslateSheet.Send -> SendSheet(state, model::send) {
            close()
            model.closeSend()
        }

        TranslateSheet.Parts -> PartSheet(state.lines, part, {
            part = it
            close()
        }, close)

        TranslateSheet.Find -> FindReplaceSheet(inPart, {
            model.saveAll(it)
            close()
        }, close)

        null -> Unit
    }
}

// The sheets the page opens besides the one of a line.
private enum class TranslateSheet { Send, Parts, Find }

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
        if (line.hints.isNotEmpty()) {
            Text(
                line.hints.map { hintName(it) }.joinToString(" "),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.outline,
            )
        }
    }
}
