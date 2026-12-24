package com.sumizuri.app.ui.language

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos

// The frames a page gets to read its texts again.
private const val Frames = 3

// Finds the lines of the page in sight. Every text on it reads the words, so new words that only listen make each one say its key.
object PageLines {
    // The keys of the page a person came from, which the translate page takes once.
    private var found: Set<String> = emptySet()

    // Set while a page is open the button has no use on.
    var resting by mutableStateOf(false)

    // Has to be called where frames are drawn. False when the page has no lines.
    suspend fun look(): Boolean {
        val before = Words.layer
        val seen = mutableSetOf<String>()
        val listening = before?.heard(seen) ?: WordLayer("en", emptyMap(), seen)
        Words.layer = listening
        try {
            repeat(Frames) { withFrameNanos { } }
        } finally {
            if (Words.layer === listening) Words.layer = before
        }
        found = seen.toSet()
        return found.isNotEmpty()
    }

    fun take(): Set<String> = found.also { found = emptySet() }
}
