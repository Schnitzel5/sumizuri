package com.sumizuri.app.data.language

// A line that is translated already and can help with another one.
data class KnownLine(val english: String, val translated: String)

// The most words a line has to be a term, and the fewest letters, as shorter ones such as On say little.
private const val TermWords = 3
private const val TermLetters = 4
private const val MostTerms = 8
private const val MostSimilar = 4

// How much of two lines has to be the same for one to help with the other.
private const val Alike = 0.5

// What the translation says elsewhere: the terms that come up in a line, and lines that are like it. So the same thing gets the same name on every page.
class WordHelp(lines: Map<String, KnownLine>) {
    private class Known(val key: String, val line: KnownLine, val words: List<String>)

    private val known = lines.map { (key, line) -> Known(key, line, wordsOf(line.english)) }

    // Each term once, with the translation most lines use for it.
    private val terms: Map<List<String>, KnownLine> = known
        .filter { it.words.size in 1..TermWords && it.line.english.length >= TermLetters && '%' !in it.line.english }
        .groupBy { it.words }
        .mapValues { (_, same) ->
            same
                .groupBy { it.line.translated.lowercase() }
                .values
                .maxBy { it.size }
                .first()
                .line
        }

    // The terms in an English text, the longer ones first, and none that is only a part of one already found.
    fun termsIn(text: String): List<KnownLine> {
        val words = wordsOf(text)
        val taken = BooleanArray(words.size)
        val found = mutableListOf<Pair<Int, KnownLine>>()
        for (size in minOf(TermWords, words.size - 1) downTo 1) {
            for (at in 0..words.size - size) {
                if ((at until at + size).any { taken[it] }) continue
                val part = words.subList(at, at + size)
                val term = terms[part] ?: terms[part.dropLast(1) + part.last().removeSuffix("s")] ?: continue
                (at until at + size).forEach { taken[it] = true }
                found += at to term
            }
        }
        return found
            .sortedBy { it.first }
            .map { it.second }
            .distinct()
            .take(MostTerms)
    }

    // The lines most like this one, the closest first. Each translation is given once.
    fun like(key: String, text: String): List<KnownLine> {
        val words = wordsOf(text).toSet()
        if (words.isEmpty()) return emptyList()
        return known
            .mapNotNull { other ->
                if (other.key == key) return@mapNotNull null
                val theirs = other.words.toSet()
                val alike = 2.0 * words.count { it in theirs } / (words.size + theirs.size)
                (alike to other.line).takeIf { alike >= Alike }
            }.sortedByDescending { it.first }
            .map { it.second }
            .distinctBy { it.translated.lowercase() }
            .take(MostSimilar)
    }
}
