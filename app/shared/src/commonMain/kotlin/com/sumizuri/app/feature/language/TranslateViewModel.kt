package com.sumizuri.app.feature.language

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.sumizuri.app.core.log.AppLog
import com.sumizuri.app.data.language.BuiltInWords
import com.sumizuri.app.data.language.Draft
import com.sumizuri.app.data.language.DraftLine
import com.sumizuri.app.data.language.Drafts
import com.sumizuri.app.data.language.KnownLanguages
import com.sumizuri.app.data.language.Languages
import com.sumizuri.app.data.language.Phrase
import com.sumizuri.app.data.language.SendRefused
import com.sumizuri.app.data.language.TranslationSite
import com.sumizuri.app.data.language.fingerprint
import com.sumizuri.app.data.settings.SettingKey
import com.sumizuri.app.data.settings.SettingsRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// The name of the app stays the same in every language.
internal val KeptLines = setOf("app_name")

// One line on the page of the translator: the English, what the language has for it now, the words of the person, and the words of somebody else that wait for review.
class TranslateLine(
    val key: String,
    val english: Phrase,
    val now: Phrase?,
    val own: DraftLine?,
    val waiting: Phrase?,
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

    // The lines were sent, but for those somebody else changed since, which the person has to look at first.
    data class Sent(val held: Int = 0) : SendState

    // Every line is one somebody else changed since.
    data class Held(val count: Int) : SendState

    // The newest words could not be fetched first.
    data object Stale : SendState
    data class Failed(val reason: String?, val tooMany: Boolean) : SendState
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
    val clashes: Int get() = lines.count { it.clash }
    val own: Int get() = draft?.words?.size ?: 0
}

class TranslateViewModel(start: String, private val settings: SettingsRepository) : ViewModel() {
    private val mutable = MutableStateFlow(TranslateState())
    val state: StateFlow<TranslateState> = mutable
    private var waiting: Map<String, Phrase> = emptyMap()
    private var opening: Job? = null

    init {
        val asked = Languages.openNext
        Languages.openNext = null
        open(asked ?: start.takeIf { it != "en" && it.isNotEmpty() } ?: "es")
    }

    // Opens a language: first what is on this device, then again with the newest words, so nobody translates what is done already.
    fun open(code: String) {
        opening?.cancel()
        waiting = emptyMap()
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
        if (fresh) {
            // Without the lines that wait the page still works, it only can not say who was first.
            try {
                waiting = TranslationSite.waiting(code)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                AppLog.warn("languages", "the waiting lines could not be read, ${error.message}")
            }
        }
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
                    waiting[key]?.takeIf { it != draft?.words?.get(key)?.phrase },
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

    // Sends the lines, but only on top of the newest words of the language.
    fun send(by: String, note: String) {
        if (mutable.value.send == SendState.Busy) return
        mutable.update { it.copy(send = SendState.Busy) }
        viewModelScope.launch {
            opening?.join()
            val result = if (refresh()) sendNow(by, note) else SendState.Stale
            mutable.update { it.copy(send = result) }
        }
    }

    private suspend fun sendNow(by: String, note: String): SendState {
        // The newest words may hold every line already, and then there is nothing left to send.
        val draft = mutable.value.draft?.takeIf { it.words.isNotEmpty() } ?: return SendState.Sent()
        // Lines somebody else changed since are kept back, so nobody writes over the work of another without seeing it.
        val held = mutable.value.lines
            .filter { it.clash }
            .map { it.key }
            .toSet()
        val ready = draft.copy(words = draft.words - held)
        if (ready.words.isEmpty()) return SendState.Held(held.size)
        return try {
            val sent = TranslationSite.send(ready, Languages.sender(by), by, note)
            show(Drafts.edit(draft.code, draft.name) { it.copy(sent = sent) })
            SendState.Sent(held.size)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (refused: SendRefused) {
            SendState.Failed(refused.reason, refused.tooMany)
        } catch (error: Exception) {
            AppLog.warn("languages", "the lines could not be sent, ${error.message}")
            SendState.Failed(null, tooMany = false)
        }
    }
}
