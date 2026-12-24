package com.sumizuri.app.data.language

// One line of the app in some language: a plain text, or a text with a form for each way the language counts.
sealed interface Phrase {
    // Every text of it, to search in and to check.
    val texts: List<String>

    data class Plain(val text: String) : Phrase {
        override val texts: List<String> get() = listOf(text)
    }

    data class Counted(val forms: Map<PluralForm, String>) : Phrase {
        override val texts: List<String> get() = PluralForm.entries.mapNotNull(forms::get)
    }

    val blank: Boolean get() = texts.all { it.isBlank() }
}

// The place of a value in a text, such as the number of chapters.
private val ValuePlace = Regex("""%(\d+)\$[ds]""")

// The places of values in a text, each once.
internal fun valuePlaces(text: String): Set<String> = ValuePlace.findAll(text).mapTo(LinkedHashSet()) { it.value }

// Puts the values in their places, or gives null when the text asks for a value there is none of, as a text made for another version of the app can.
internal fun fillPlaces(text: String, values: Array<out Any>): String? {
    var missing = false
    val filled = ValuePlace.replace(text) { found ->
        val value = values.getOrNull((found.groupValues[1].toIntOrNull() ?: 0) - 1)
        if (value == null) missing = true
        value?.toString().orEmpty()
    }
    return filled.takeUnless { missing }
}

// What is wrong with a translated line.
enum class PhraseFault { MissingValue, ExtraValue, TooLong, Link }

// How much longer than the English a line may be. Short words may grow the most.
private const val LongestTimes = 5
private const val LongestFree = 80

// Checks a translated line against the English one: every value has to be there, none may be made up, and it may not carry a link of its own.
fun faultOf(english: Phrase, translated: Phrase): PhraseFault? {
    val wanted = english.texts.flatMapTo(HashSet(), ::valuePlaces)
    // One form of a counted line may leave the number out, such as one day ago.
    val needed = if (english is Phrase.Counted) emptySet() else wanted
    val longest = english.texts.maxOfOrNull { it.length } ?: 0
    for (text in translated.texts) {
        val places = valuePlaces(text)
        if (!wanted.containsAll(places)) return PhraseFault.ExtraValue
        if (!places.containsAll(needed)) return PhraseFault.MissingValue
        if (text.length > longest * LongestTimes + LongestFree) return PhraseFault.TooLong
        if ("://" in text && english.texts.none { "://" in it }) return PhraseFault.Link
    }
    if (english is Phrase.Counted && translated is Phrase.Counted) {
        val other = translated.forms[PluralForm.Other].orEmpty()
        if (!valuePlaces(other).containsAll(wanted)) return PhraseFault.MissingValue
    }
    return null
}

// Whether a line from a file can take the place of a translation: it counts the way the English does, says something and has nothing wrong.
fun fits(english: Phrase, translated: Phrase): Boolean =
    (english is Phrase.Counted) == (translated is Phrase.Counted) && !translated.blank &&
        faultOf(english, translated) == null

// A short mark of an English line, kept with its translation, so a line whose English changed later can be found.
fun fingerprint(phrase: Phrase): String {
    val whole = when (phrase) {
        is Phrase.Plain -> phrase.text

        is Phrase.Counted ->
            PluralForm.entries
                .mapNotNull { form -> phrase.forms[form]?.let { "${form.key}=$it" } }
                .joinToString("\n")
    }
    var hash = 0x811c9dc5u
    for (byte in whole.encodeToByteArray()) hash = (hash xor (byte.toUInt() and 0xffu)) * 0x01000193u
    return hash.toString(16).padStart(8, '0')
}
