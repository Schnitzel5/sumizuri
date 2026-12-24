package com.sumizuri.app.feature.language

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.sumizuri.app.data.language.AppPart
import com.sumizuri.app.data.language.BuiltInWords
import com.sumizuri.app.data.language.Draft
import com.sumizuri.app.data.language.DraftLine
import com.sumizuri.app.data.language.Drafts
import com.sumizuri.app.data.language.HandIn
import com.sumizuri.app.data.language.KnownLanguages
import com.sumizuri.app.data.language.Languages
import com.sumizuri.app.data.language.LineHint
import com.sumizuri.app.data.language.Phrase
import com.sumizuri.app.data.language.TranslationSite
import com.sumizuri.app.data.language.fingerprint
import com.sumizuri.app.data.language.fits
import com.sumizuri.app.data.language.hintsOf
import com.sumizuri.app.data.language.readLanguageFile
import com.sumizuri.app.data.language.unevenKeys
import com.sumizuri.app.data.model.Kind
import com.sumizuri.app.data.settings.SettingKey
import com.sumizuri.app.data.settings.SettingsRepository
import com.sumizuri.app.data.translate.words.TranslateService
import com.sumizuri.app.ui.language.PageLines
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okio.FileSystem
import okio.Path

// The name of the app stays the same in every language.
internal val KeptLines = setOf("app_name")

// One line on the page of the translator: the English, what the language has for it now, the words of the person.
class TranslateLine(
    val key: String,
    val english: Phrase,
    val now: Phrase?,
    val own: DraftLine?,
    // The English changed after the line was translated.
    val outdated: Boolean,
    val part: AppPart = AppPart.Shared,
    // What is worth a second look in the words it shows.
    val hints: Set<LineHint> = emptySet(),
) {
    // Somebody else changed the line since the person wrote theirs.
    val clash: Boolean get() = own?.clashesWith(now) == true
    val shown: Phrase? get() = own?.phrase ?: now
    val missing: Boolean get() = shown == null
    val toCheck: Boolean get() = outdated && own == null
}

enum class LineFilter { Page, Clash, Missing, ToCheck, Mine, Look, All }

// What a change of many lines at once can be taken back to: the lines of the person as they were, null for one there was none of.
class Undo(val before: Map<String, DraftLine?>, val replaced: Boolean)

// How reading a file of lines went.
sealed interface Opened {
    // How many lines came in, how many of the person differ and stayed, and how many do not fit the app.
    data class Lines(val added: Int, val kept: Int, val wrong: Int) : Opened

    data object NotLines : Opened
}

// Whether the newest words are here, which is needed before lines can be sent.
enum class Freshness { Getting, Fresh, Offline }

// How sending the lines went.
sealed interface SendState {
    data object Idle : SendState
    data object Busy : SendState

    // The page of GitHub to open, and how many lines were kept back because somebody else changed them too.
    data class Ready(val handIn: HandIn, val held: Int) : SendState

    // Every line is one somebody else changed since.
    data class Held(val count: Int) : SendState

    // The newest words could not be fetched first.
    data object Stale : SendState
}

data class TranslateState(
    val code: String = "",
    val name: String = "",
    val lines: List<TranslateLine> = emptyList(),
    val draft: Draft? = null,
    val freshness: Freshness = Freshness.Getting,
    val send: SendState = SendState.Idle,
    // The last change of many lines at once, to take it back.
    val undo: Undo? = null,
    val opened: Opened? = null,
    // The lines of the page the person came from with the button.
    val page: Set<String> = emptySet(),
) {
    // The lines that can go out, without those the person has to decide on first.
    val ready: Draft?
        get() {
            val held = lines.filter { it.clash }.map { it.key }.toSet()
            return draft?.let { it.copy(words = it.words - held) }?.takeIf { it.words.isNotEmpty() }
        }
    val clashes: Int get() = lines.count { it.clash }
    val own: Int get() = draft?.words?.size ?: 0
}

class TranslateViewModel(start: String, private val settings: SettingsRepository) : ViewModel() {
    private val mutable = MutableStateFlow(TranslateState())
    val state: StateFlow<TranslateState> = mutable
    private var opening: Job? = null
    private val machine = lazy { TranslateService(Kind.Novel) }

    init {
        if (Languages.openNext == null) open(start.takeIf { it != "en" && it.isNotEmpty() } ?: "es")
    }

    // Takes what the page before asked for: a language to open, and the lines of the page the button was on. This is kept from one visit to the next, so it is asked each time. True when there are such lines.
    fun arrive(): Boolean {
        val page = PageLines.take()
        val asked = Languages.openNext
        Languages.openNext = null
        if (page.isNotEmpty()) mutable.update { it.copy(page = page) }
        if (asked != null && asked != mutable.value.code) open(asked)
        return page.isNotEmpty()
    }

    // Opens a language: first what is on this device, then again with the newest words, so nobody translates what is done already.
    fun open(code: String) {
        opening?.cancel()
        val book = Languages.book.value
        val name = book.offer(code)?.name ?: book.extra[code] ?: KnownLanguages[code] ?: code
        mutable.value = TranslateState(code, name, page = mutable.value.page)
        opening = viewModelScope.launch {
            show()
            refresh()
        }
    }

    fun again() {
        if (mutable.value.freshness == Freshness.Getting) return
        opening = viewModelScope.launch { refresh() }
    }

    private suspend fun refresh(): Boolean {
        val code = mutable.value.code
        mutable.update { it.copy(freshness = Freshness.Getting) }
        val fresh = Languages.look() && (!Languages.book.value.hasNewer(code) || Languages.fetch(code))
        show()
        mutable.update { it.copy(freshness = if (fresh) Freshness.Fresh else Freshness.Offline) }
        return fresh
    }

    private suspend fun show(changed: Draft? = null) {
        val code = mutable.value.code
        val draft = changed ?: Drafts.read(code)
        val lines = withContext(Dispatchers.Default) {
            val english = BuiltInWords.english()
            val file = Languages.read(code)?.takeIf { Languages.book.value.savedIn(code) != null }
            val now = file?.words ?: BuiltInWords.of(code)
            val own = draft?.words.orEmpty()
            val uneven = unevenKeys(english, now + own.mapValues { it.value.phrase })
            english.filterKeys { it !in KeptLines }.map { (key, phrase) ->
                val from = file?.from?.get(key)
                val shown = own[key]?.phrase ?: now[key]
                val hints = shown?.let { hintsOf(phrase, it) }.orEmpty()
                TranslateLine(
                    key,
                    phrase,
                    now[key],
                    own[key],
                    outdated = from != null && key in now && from != fingerprint(phrase),
                    part = AppPart.of(key),
                    hints = if (key in uneven) hints + LineHint.Uneven else hints,
                )
            }
        }
        mutable.update { if (it.code == code) it.copy(lines = lines, draft = draft) else it }
    }

    fun save(line: TranslateLine, phrase: Phrase) = edit { draft ->
        // Words that are the same as those of the language are no change, unless they say an outdated line is still right.
        if (phrase == line.now && !line.outdated) {
            draft.copy(words = draft.words - line.key)
        } else {
            draft.copy(words = draft.words + (line.key to DraftLine(phrase, fingerprint(line.english), line.now)))
        }
    }

    fun drop(line: TranslateLine) = edit { it.copy(words = it.words - line.key) }

    // Keeps the words of the person over those somebody else wrote since. They can be sent then.
    fun keepMine(lines: List<TranslateLine>) {
        val now = lines.associate { it.key to it.now }
        edit { draft ->
            draft.copy(
                words = draft.words.mapValues { (key, own) -> if (key in now) own.copy(before = now[key]) else own },
            )
        }
    }

    // Gives up the words of the person for the newer ones, which can be taken back until the next time.
    fun useNew(lines: List<TranslateLine>) {
        val keys = lines.map { it.key }.toSet()
        remember(keys, replaced = true)
        edit { it.copy(words = it.words - keys) }
    }

    // Writes many lines at once, which can be taken back until the next time.
    fun saveAll(changes: Map<TranslateLine, Phrase>) {
        remember(changes.keys.map { it.key }.toSet(), replaced = false)
        edit { draft ->
            draft.copy(
                words = draft.words + changes.map { (line, phrase) ->
                    line.key to DraftLine(phrase, fingerprint(line.english), line.now)
                },
            )
        }
    }

    private fun remember(keys: Set<String>, replaced: Boolean) = mutable.update { state ->
        val words = state.draft?.words.orEmpty()
        state.copy(undo = Undo(keys.associateWith { words[it] }, replaced))
    }

    fun undo() {
        val back = mutable.value.undo ?: return
        mutable.update { it.copy(undo = null, opened = null) }
        edit { draft ->
            val gone = back.before.filterValues { it == null }.keys
            draft.copy(words = draft.words - gone + back.before.mapNotNull { (key, line) -> line?.let { key to it } })
        }
    }

    // Takes in the lines of a file. Lines the person has already stay theirs, and lines that do not fit are left out.
    fun openFile(path: Path) {
        viewModelScope.launch {
            val file = withContext(Dispatchers.IO) {
                runCatching { readLanguageFile(FileSystem.SYSTEM.read(path) { readUtf8() }) }.getOrNull()
            }
            if (file == null || file.words.isEmpty() || file.code == "en") {
                mutable.update { it.copy(opened = Opened.NotLines) }
                return@launch
            }
            if (file.code != mutable.value.code) open(file.code)
            opening?.join()
            val lines = mutable.value.lines.associateBy { it.key }
            // A line of a file of missing ones that is still in English was never translated.
            val given = file.words.filter { (key, phrase) ->
                lines[key]?.let {
                    phrase != it.shown &&
                        !(file.unwritten && phrase == it.english)
                } !=
                    false
            }
            val (right, wrong) = given.entries.partition { (key, phrase) ->
                lines[key]?.let { fits(it.english, phrase) } ==
                    true
            }
            val (kept, added) = right.partition { (key, _) -> lines.getValue(key).own != null }
            if (added.isNotEmpty()) saveAll(added.associate { (key, phrase) -> lines.getValue(key) to phrase })
            mutable.update { it.copy(opened = Opened.Lines(added.size, kept.size, wrong.size)) }
        }
    }

    fun closeOpened() = mutable.update { it.copy(opened = null) }

    // What Google Translate makes of a text, or null when it does not answer. Only asked when the person taps for it.
    suspend fun suggest(text: String): String? = try {
        machine.value
            .together(listOf(text), mutable.value.code)
            .texts
            .firstOrNull()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        null
    }

    fun setPick(on: Boolean) {
        val code = mutable.value.code
        viewModelScope.launch { Languages.setPick(code.takeIf { on }) }
    }

    override fun onCleared() {
        if (machine.isInitialized()) machine.value.close()
    }

    private fun edit(change: (Draft) -> Draft) {
        val now = mutable.value
        viewModelScope.launch { show(Drafts.edit(now.code, now.name, change)) }
    }

    // Trying the lines out also turns the app to their language, as they would not show in another one.
    fun setTryOut(on: Boolean) {
        val code = mutable.value.code
        viewModelScope.launch {
            Languages.setTryOut(on)
            if (on) settings.setText(SettingKey.Language, code)
        }
    }

    fun closeSend() = mutable.update { it.copy(send = SendState.Idle) }

    // Gets the lines ready to hand in, but only on top of the newest words of the language.
    fun send() {
        if (mutable.value.send == SendState.Busy) return
        mutable.update { it.copy(send = SendState.Busy) }
        viewModelScope.launch {
            opening?.join()
            val fresh = refresh()
            mutable.update { state ->
                val ready = state.ready
                state.copy(
                    send = when {
                        !fresh -> SendState.Stale

                        ready != null -> SendState.Ready(TranslationSite.handIn(ready), state.clashes)

                        // The newest words may hold every line already, and then there is nothing left to send.
                        else -> if (state.clashes > 0) SendState.Held(state.clashes) else SendState.Idle
                    },
                )
            }
        }
    }
}
