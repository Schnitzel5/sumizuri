package com.sumizuri.app.feature.reader.novel

import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Constraints
import com.sumizuri.app.feature.reader.ReaderPage
import com.sumizuri.app.feature.reader.view.ReaderSpot
import kotlinx.coroutines.yield
import kotlin.math.roundToInt

// How many paragraphs are set before the work lets the screen draw.
private const val Batch = 10

// Fills screens with text, as many whole lines as the height allows. The lines are measured the way they are drawn, so a screen shows exactly the lines it was given. A picture among the paragraphs takes a screen of its own. All sizes are in pixels.
suspend fun paginate(
    paragraphs: List<ReaderPage>,
    measurer: TextMeasurer,
    style: TextStyle,
    width: Int,
    height: Int,
    gap: Int,
): List<NovelPage> {
    val pages = mutableListOf<NovelPage>()
    var chunks = mutableListOf<NovelChunk>()
    var used = 0

    fun flush() {
        if (chunks.isNotEmpty()) pages += NovelPage(chunks)
        chunks = mutableListOf()
        used = 0
    }

    for ((index, paragraph) in paragraphs.withIndex()) {
        if (index % Batch == 0) yield()
        val picture = paragraph.imageUrl
        if (picture != null) {
            flush()
            pages += NovelPage(listOf(NovelChunk("", index, true, picture)))
            continue
        }
        val text = paragraph.text.orEmpty()
        val layout = measurer.measure(text, style, constraints = Constraints(maxWidth = width))
        var line = 0
        while (line < layout.lineCount) {
            val before = if (line == 0 && chunks.isNotEmpty()) gap else 0
            val top = layout.getLineTop(line)
            var end = line
            while (end < layout.lineCount && layout.getLineBottom(end) - top <= height - used - before) end++
            if (end == line) {
                // A screen always takes at least one line, even when a line is taller than the screen.
                if (chunks.isNotEmpty()) {
                    flush()
                    continue
                }
                end = line + 1
            }
            val piece = text.substring(layout.getLineStart(line), layout.getLineEnd(end - 1)).trimEnd()
            chunks += NovelChunk(piece, index, line == 0)
            used += before + (layout.getLineBottom(end - 1) - top).roundToInt()
            line = end
            if (line < layout.lineCount) flush()
        }
    }
    flush()
    return pages
}

// A run of lines from one paragraph. It is the first of its paragraph when the paragraph starts there, and the rest of a paragraph that went on from the page before otherwise.
data class NovelChunk(val text: String, val paragraph: Int, val first: Boolean, val picture: String? = null)

// A place in the words: the paragraph and how far into it, from 0 to 1.
data class NovelSpot(val paragraph: Int, val part: Float) : Comparable<NovelSpot> {
    override fun compareTo(other: NovelSpot): Int = compareValuesBy(this, other, { it.paragraph }, { it.part })
}

// Where each screen starts in the words.
fun startsOf(screens: List<List<NovelPage>>): List<NovelSpot> {
    val chunks = screens.map { screen -> screen.flatMap { it.chunks } }
    val lengths = chunks.flatten().groupingBy { it.paragraph }.fold(0) { sum, chunk -> sum + chunk.text.length }
    val before = HashMap<Int, Int>()
    return chunks.map { screen ->
        val head = screen.first().paragraph
        val start = NovelSpot(head, (before[head] ?: 0).toFloat() / (lengths[head] ?: 0).coerceAtLeast(1))
        for (chunk in screen) before[chunk.paragraph] = (before[chunk.paragraph] ?: 0) + chunk.text.length
        start
    }
}

// The place of one screen, told in paragraphs, so a scroll of the same words opens at the same one.
fun readerSpotOf(starts: List<NovelSpot>, screen: Int, paragraphs: Int): ReaderSpot {
    val here = starts[screen]
    val next = starts.getOrNull(screen + 1)
    // The next screen starts at a new paragraph, or partway through the one that ends this screen.
    val split = next != null && next.part > 0f
    val reached = if (next == null) {
        paragraphs - 1
    } else if (split) {
        next.paragraph
    } else {
        next.paragraph - 1
    }
    val seen = if (split) next.part else 1f
    return ReaderSpot(here.paragraph, here.part, reached, seen, paragraphs, left = starts.lastIndex - screen)
}

// What fits on one screen of text, from the end of one chunk to the start of the next.
data class NovelPage(val chunks: List<NovelChunk>)
