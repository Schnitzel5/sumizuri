package com.sumizuri.app.data.language

import io.ktor.http.encodeURLParameter
import okio.Buffer
import okio.Deflater
import okio.DeflaterSink
import okio.use

// GitHub fails on longer addresses when somebody has to sign in first, as it puts the whole address into another one.
private const val LongestAddress = 5500

// An issue holds about sixty five thousand signs, and the page adds a few of its own.
private const val LongestPaste = 60_000

// The page to open. The lines are in it already, or go there as one or more pastes when they are too many for an address.
class HandIn(val address: String, val pastes: List<Paste> = emptyList())

// Lines as text for the clipboard, and how many they are.
class Paste(val text: String, val lines: Int)

// Few lines go as text people can read, more of them packed, and the most of all by pasting.
internal fun handInOf(draft: Draft, page: String): HandIn {
    val start = page + "&title=" + "Lines: ${draft.name} (${draft.code})".encodeURLParameter()
    val whole = languageFileText(draft, pretty = false)
    val filled = sequenceOf({ "```json\n$whole\n```" }, { packed(whole) })
        .map { lines -> start + "&lines=" + lines().encodeURLParameter() }
        .firstOrNull(::fits)
    return if (filled != null) HandIn(filled) else HandIn(start, pastesOf(draft))
}

// Every percent sign takes three signs once the address is inside another one.
private fun fits(address: String): Boolean = address.length + 2 * address.count { it == '%' } <= LongestAddress

// Every paste is whole by itself, so one that never arrives takes no other with it.
private fun pastesOf(draft: Draft): List<Paste> {
    val lines = draft.words.entries.sortedBy { it.key }
    return generateSequence(1) { it + 1 }.firstNotNullOf { count ->
        val size = (lines.size + count - 1) / count
        lines
            .chunked(size)
            .map { some ->
                val part = draft.copy(words = some.associate { it.key to it.value })
                Paste(packed(languageFileText(part, pretty = false)), some.size)
            }.takeIf { pastes -> size == 1 || pastes.all { it.text.length <= LongestPaste } }
    }
}

// The mark in front tells the workflow what this is.
private fun packed(text: String): String {
    val bytes = Buffer().writeUtf8(text)
    val out = Buffer()
    DeflaterSink(out, Deflater(9, false)).use { it.write(bytes, bytes.size) }
    return "SZ1." + out.readByteString().base64Url().trimEnd('=')
}
