package com.sumizuri.app.data.language

import com.sumizuri.app.data.json.flag
import com.sumizuri.app.data.json.int
import com.sumizuri.app.data.json.list
import com.sumizuri.app.data.json.long
import com.sumizuri.app.data.json.text
import com.sumizuri.app.data.json.textOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject

// The words of one language as its file holds them: each line by its key, and the mark of the English it was made from.
data class LanguageFile(
    val code: String,
    val name: String,
    val words: Map<String, Phrase>,
    val from: Map<String, String> = emptyMap(),
    // Set for a file of missing lines, whose lines are in English until somebody writes over them.
    val unwritten: Boolean = false,
)

// A language as the list of the translations names it: how many lines it has and the hash that changes with its file.
data class LanguageEntry(val code: String, val name: String, val lines: Int, val hash: String, val updatedAt: Long?)

// A code such as es or pt-BR, which also is the name of a file, so nothing else is let through.
private val CodeShape = Regex("^[a-z]{2,3}(-[A-Z]{2})?$")

fun isLanguageCode(code: String): Boolean = CodeShape.matches(code)

internal val LanguageJson = Json {
    ignoreUnknownKeys = true
    prettyPrint = true
    prettyPrintIndent = "  "
}

internal fun phraseOf(element: JsonElement?): Phrase? = when (element) {
    is JsonPrimitive -> element.contentOrNull?.let { Phrase.Plain(it) }

    is JsonObject ->
        element.entries
            .mapNotNull { (form, text) ->
                val kind = PluralForm.of(form) ?: return@mapNotNull null
                (text as? JsonPrimitive)?.contentOrNull?.let { kind to it }
            }.toMap()
            .takeIf { it.isNotEmpty() }
            ?.let { Phrase.Counted(it) }

    else -> null
}

internal fun phraseJson(phrase: Phrase): JsonElement = when (phrase) {
    is Phrase.Plain -> JsonPrimitive(phrase.text)

    is Phrase.Counted -> JsonObject(
        PluralForm.entries
            .mapNotNull { form ->
                phrase.forms[form]?.let { form.key to JsonPrimitive(it) }
            }.toMap(),
    )
}

internal fun phrasesOf(element: JsonElement?): Map<String, Phrase> = (element as? JsonObject)
    .orEmpty()
    .mapNotNull { (key, value) -> phraseOf(value)?.takeUnless { it.blank }?.let { key to it } }
    .toMap()

internal fun marksOf(element: JsonElement?): Map<String, String> = (element as? JsonObject)
    .orEmpty()
    .mapNotNull { (key, value) -> (value as? JsonPrimitive)?.contentOrNull?.let { key to it } }
    .toMap()

// Reads the file of a language, or gives null for one that is not a language file.
fun readLanguageFile(text: String): LanguageFile? = runCatching {
    val whole = LanguageJson.parseToJsonElement(text).jsonObject
    val code = whole.text("language").takeIf(::isLanguageCode) ?: return null
    LanguageFile(
        code,
        whole.textOrNull("name")?.ifBlank { null } ?: code,
        phrasesOf(whole["words"]),
        marksOf(whole["from"]),
        unwritten = whole.flag("unwritten"),
    )
}.getOrNull()

// Reads the list of the translations.
fun readLanguageList(text: String): List<LanguageEntry> = LanguageJson
    .parseToJsonElement(text)
    .jsonObject
    .list("languages")
    .mapNotNull { entry ->
        val code = entry.text("code").takeIf(::isLanguageCode) ?: return@mapNotNull null
        LanguageEntry(
            code,
            entry.textOrNull("name")?.ifBlank { null } ?: code,
            entry.int("lines") ?: 0,
            entry.text("hash"),
            entry.long("updated"),
        )
    }
