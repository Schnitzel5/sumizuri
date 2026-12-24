package com.sumizuri.app.data.language

import com.sumizuri.app.shared.resources.Res
import com.sumizuri.app.ui.language.TranslatedLanguages
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.io.encoding.Base64

// The words the app was built with, all lines of a language at once, for the pages that show them side by side. The screens themselves read them one at a time.
object BuiltInWords {
    private var english: Map<String, Phrase>? = null

    // The English lines, which every translation is made from.
    suspend fun english(): Map<String, Phrase> = english ?: read("values").also { english = it }

    // The lines of a language that is part of the app, or none.
    suspend fun of(code: String): Map<String, Phrase> = when {
        code == "en" -> english()
        TranslatedLanguages.none { it.first == code } -> emptyMap()
        else -> read("values-" + code.replace("-", "-r"))
    }

    // The packed file of the words has one line for each: its kind, its key and its text in base 64.
    private suspend fun read(folder: String): Map<String, Phrase> = withContext(Dispatchers.Default) {
        val packed = Res.readBytes("$folder/strings.commonMain.cvr").decodeToString()
        buildMap {
            for (line in packed.lineSequence()) {
                val parts = line.split('|')
                if (parts.size < 3) continue
                val (kind, key, text) = parts
                when (kind) {
                    "string" -> put(key, Phrase.Plain(decode(text)))

                    "plurals" -> {
                        val forms = text.split(',').mapNotNull { form ->
                            PluralForm.of(form.substringBefore(':'))?.let { it to decode(form.substringAfter(':')) }
                        }
                        put(key, Phrase.Counted(forms.toMap()))
                    }
                }
            }
        }
    }

    private fun decode(text: String): String = Base64.decode(text.trim()).decodeToString()
}
