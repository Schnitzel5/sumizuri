package com.sumizuri.app.feature.language

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.sumizuri.app.data.language.BuiltInWords
import com.sumizuri.app.data.language.Draft
import com.sumizuri.app.data.language.DraftLine
import com.sumizuri.app.data.language.Drafts
import com.sumizuri.app.data.language.HandIn
import com.sumizuri.app.data.language.KnownLanguages
import com.sumizuri.app.data.language.Languages
import com.sumizuri.app.data.language.Phrase
import com.sumizuri.app.data.language.TranslationSite
import com.sumizuri.app.data.language.fingerprint
import com.sumizuri.app.data.settings.SettingKey
import com.sumizuri.app.data.settings.SettingsRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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
) {
    // Somebody else changed the line since the person wrote theirs.
    val clash: Boolean get() = own?.clashesWith(now) == true
    val shown: Phrase? get() = own?.phrase ?: now
    val missing: Boolean get() = shown == null
    val toCheck: Boolean get() = outdated && own == null
}

enum class LineFilter { Clash, Missing, ToCheck, Mine, All }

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
    // The lines of the person that were just given up for newer ones, to bring them back.
    val replaced: Map<String, DraftLine> = emptyMap(),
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

    init {
        val asked = Languages.openNext
        Languages.openNext = null
        open(asked ?: start.takeIf { it != "en" && it.isNotEmpty() } ?: "es")
    }

    // Opens a language: first what is on this device, then again with the newest words, so nobody translates what is done already.
    fun open(code: String) {
        opening?.cancel()
        val book = Languages.book.value
        val name = book.offer(code)?.name ?: book.extra[code] ?: KnownLanguages[code] ?: code
        mutable.value = TranslateState(code, name)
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
            english.filterKeys { it !in KeptLines }.map { (key, phrase) ->
                val from = file?.from?.get(key)
                TranslateLine(
                    key,
                    phrase,
                    now[key],
                    draft?.words?.get(key),
                    outdated = from != null && key in now && from != fingerprint(phrase),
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
        mutable.update { state ->
            state.copy(
                replaced = state.draft
                    ?.words
                    .orEmpty()
                    .filterKeys { it in keys },
            )
        }
        edit { it.copy(words = it.words - keys) }
    }

    fun undoUseNew() {
        val back = mutable.value.replaced
        mutable.update { it.copy(replaced = emptyMap()) }
        edit { it.copy(words = back + it.words) }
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

                        ready != null -> SendState.Ready(TranslationSite.handInAddress(ready), state.clashes)

                        // The newest words may hold every line already, and then there is nothing left to send.
                        else -> if (state.clashes > 0) SendState.Held(state.clashes) else SendState.Idle
                    },
                )
            }
        }
    }
}
