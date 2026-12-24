package com.sumizuri.app.data.language

// Something about a translated line that is worth a second look. None of them is surely wrong, so they never stop a line.
enum class LineHint { SameText, Uneven, Ending, Spaces, Long }

// Marks that end a line. When the English has one and the translation has none, or the other way around, one of them was likely forgotten.
private const val EndMarks = ".!?:…。！？：؟۔।"
private val ShortMark = Regex("""[^\s\p{L}\p{N}]+""")

// A short line sits on a button or in a row, where one that is much longer may be cut off.
private const val ShortLine = 28
private const val LongTimes = 1.9
private const val LongFree = 6

// What is worth a look in a translation, by itself.
fun hintsOf(english: Phrase, translated: Phrase): Set<LineHint> = buildSet {
    val source = english.texts.lastOrNull().orEmpty()
    for (text in translated.texts) {
        // Names such as Discord stay the same, so only lines of more words count.
        if (text == source && source.count { it == ' ' } > 0 && source.any { it.isLetter() } &&
            valuePlaces(source).isEmpty()
        ) {
            add(LineHint.SameText)
        }
        if (endMark(source) != endMark(text)) add(LineHint.Ending)
        if (loose(text) && !loose(source)) add(LineHint.Spaces)
        if (source.length <= ShortLine && text.length > source.length * LongTimes + LongFree) add(LineHint.Long)
    }
}

private fun loose(text: String): Boolean = "  " in text || text != text.trim()

// The same kind of mark counts as the same in every script, and three dots as the one sign for them.
private fun endMark(text: String): Char? = when (val last = text.trimEnd().replace("...", "…").lastOrNull()) {
    null -> null
    !in EndMarks -> null
    '。', '۔', '।' -> '.'
    '！' -> '!'
    '？', '؟' -> '?'
    '：' -> ':'
    else -> last
}

// The words of a text in small letters, without its marks.
internal fun wordsOf(text: String): List<String> =
    ShortMark.replace(text.lowercase(), " ").split(' ').filter { it.isNotBlank() }

// The keys of plain lines that say the same in English but not in the translation.
fun unevenKeys(english: Map<String, Phrase>, translated: Map<String, Phrase>): Set<String> = english.entries
    .mapNotNull { (key, phrase) ->
        val source = (phrase as? Phrase.Plain)?.text ?: return@mapNotNull null
        val text = (translated[key] as? Phrase.Plain)?.text ?: return@mapNotNull null
        Triple(key, source, text.lowercase())
    }.groupBy { it.second }
    .values
    .filter { same -> same.distinctBy { it.third }.size > 1 }
    .flatMapTo(HashSet()) { same -> same.map { it.first } }
