package com.sumizuri.app.data.language

import com.sumizuri.app.data.json.int
import com.sumizuri.app.data.json.long
import com.sumizuri.app.data.json.text
import com.sumizuri.app.data.json.textOrNull
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import okio.FileSystem

// A line a person translated: their words, the mark of the English they were made from, and the words that were there before, to see when somebody else changed them meanwhile.
data class DraftLine(val phrase: Phrase, val from: String, val before: Phrase?) {
    // Whether the language now says something else than when the line was written, and not what the person wrote.
    fun clashesWith(now: Phrase?): Boolean = now != before && now != phrase
}

// What an update does with a line of the person that somebody else changed as well.
enum class ClashChoice { Ask, KeepMine, UseNew }

// The lines a person sent and where they wait to be looked at.
data class SentLines(val number: Int, val url: String, val at: Long, val lines: Int)

// The lines a person translated into a language that are not part of it yet.
data class Draft(val code: String, val name: String, val words: Map<String, DraftLine>, val sent: SentLines? = null)

// Keeps the lines of the person in a file for each language, so nothing is lost when the app closes.
object Drafts {
    private val files = FileSystem.SYSTEM
    private val lock = Mutex()

    suspend fun read(code: String): Draft? = withContext(Dispatchers.Default) {
        val file = Languages.draftFolder()?.takeIf { isLanguageCode(code) }?.let { it / "$code.json" }
        runCatching {
            if (file != null &&
                files.exists(file)
            ) {
                parse(files.read(file) { readUtf8() })
            } else {
                null
            }
        }.getOrNull()
    }

    // Changes the lines of a language and gives them back. One with nothing left goes away.
    suspend fun edit(code: String, name: String, change: (Draft) -> Draft): Draft = lock.withLock {
        val before = read(code) ?: Draft(code, name, emptyMap())
        val next = change(before)
        // Lines that did not change may still clash now, after an update of the language.
        if (next == before && clashesOf(next) == (Languages.book.value.clashes[code] ?: 0)) return@withLock before
        val empty = next.words.isEmpty() && next.sent == null
        if (empty) {
            withContext(Dispatchers.Default) {
                runCatching { Languages.draftFolder()?.let { files.delete(it / "$code.json", mustExist = false) } }
            }
        } else {
            Languages.write("drafts/$code.json", format(next))
        }
        val clashes = clashesOf(next)
        Languages.change { book ->
            book.copy(
                clashes = if (clashes == 0) book.clashes - code else book.clashes + (code to clashes),
                drafts = if (next.words.isEmpty()) book.drafts - code else book.drafts + (code to next.name),
            )
        }
        if (Languages.book.value.tryOut) Languages.refresh()
        next
    }

    // How many lines of the person wait for them to pick between theirs and the one of somebody else.
    private suspend fun clashesOf(draft: Draft): Int {
        if (draft.words.isEmpty()) return 0
        val now = wordsNow(draft.code)
        return draft.words.count { (key, line) -> line.clashesWith(now[key]) }
    }

    // The words of a language as they are on this device, without the lines of the person.
    private suspend fun wordsNow(code: String): Map<String, Phrase> =
        Languages.read(code)?.takeIf { Languages.book.value.savedIn(code) != null }?.words ?: BuiltInWords.of(code)

    // Lets go of the lines that became part of the language since, and does what the person chose for those somebody else changed too. Lines they are asked about stay as they are.
    suspend fun settle(code: String, file: LanguageFile) {
        if (read(code) == null) return
        edit(code, file.name) { draft ->
            // A line kept as it was still counts while it says that an older translation fits the new English.
            val left = draft.words.filter { (key, line) ->
                file.words[key] != line.phrase || file.from[key].let { it != null && it != line.from }
            }
            val next = when (Languages.book.value.onClash) {
                ClashChoice.Ask -> left
                ClashChoice.KeepMine -> left.mapValues { (key, line) -> line.copy(before = file.words[key]) }
                ClashChoice.UseNew -> left.filterNot { (key, line) -> line.clashesWith(file.words[key]) }
            }
            draft.copy(words = next, sent = draft.sent.takeIf { next.isNotEmpty() })
        }
    }

    private fun parse(text: String): Draft {
        val whole = LanguageJson.parseToJsonElement(text).jsonObject
        val lines = (whole["words"] as? JsonObject).orEmpty().mapNotNull { (key, value) ->
            val line = value as? JsonObject ?: return@mapNotNull null
            val phrase = phraseOf(line["text"]) ?: return@mapNotNull null
            key to DraftLine(phrase, line.text("from"), phraseOf(line["before"]))
        }
        val sent = (whole["sent"] as? JsonObject)?.let { sent ->
            SentLines(sent.int("number") ?: 0, sent.text("url"), sent.long("at") ?: 0, sent.int("lines") ?: 0)
        }
        val code = whole.text("language")
        return Draft(code, whole.textOrNull("name") ?: code, lines.toMap(), sent)
    }

    private fun format(draft: Draft): String = LanguageJson.encodeToString(
        JsonObject.serializer(),
        buildJsonObject {
            put("language", draft.code)
            put("name", draft.name)
            put(
                "words",
                JsonObject(
                    draft.words.mapValues { (_, line) ->
                        buildJsonObject {
                            put("text", phraseJson(line.phrase))
                            put("from", JsonPrimitive(line.from))
                            line.before?.let { put("before", phraseJson(it)) }
                        }
                    },
                ),
            )
            draft.sent?.let { sent ->
                put(
                    "sent",
                    buildJsonObject {
                        put("number", sent.number)
                        put("url", sent.url)
                        put("at", sent.at)
                        put("lines", sent.lines)
                    },
                )
            }
        },
    )
}

// The lines of a person as a file in the shape the translations have, to hand over without the service.
fun languageFileText(draft: Draft): String = LanguageJson.encodeToString(
    JsonObject.serializer(),
    buildJsonObject {
        put("language", draft.code)
        put("name", draft.name)
        put("words", JsonObject(draft.words.toSortedPairs { phraseJson(it.phrase) }))
        put("from", JsonObject(draft.words.toSortedPairs { JsonPrimitive(it.from) }))
    },
)

private fun <T> Map<String, DraftLine>.toSortedPairs(value: (DraftLine) -> T): Map<String, T> =
    keys.sorted().associateWith { value(getValue(it)) }
