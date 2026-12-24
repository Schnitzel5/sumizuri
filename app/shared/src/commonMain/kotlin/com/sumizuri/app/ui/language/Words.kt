package com.sumizuri.app.ui.language

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.sumizuri.app.data.language.Languages
import com.sumizuri.app.data.language.Phrase
import com.sumizuri.app.data.language.PluralForm
import com.sumizuri.app.data.language.fillPlaces
import com.sumizuri.app.data.language.pluralFormOf
import com.sumizuri.app.navigation.LocalTabShown
import com.sumizuri.app.navigation.LocalTabsCovered
import org.jetbrains.compose.resources.PluralStringResource
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getPluralString as builtInPlural
import org.jetbrains.compose.resources.getString as builtInString
import org.jetbrains.compose.resources.pluralStringResource as builtInPluralResource
import org.jetbrains.compose.resources.stringResource as builtInResource

// The words that lie over the ones the app was built with: those of a downloaded language, and the ones a translator is trying out.
class WordLayer(
    val code: String,
    private val words: Map<String, Phrase>,
    // Takes the key of every text in sight that is read, while somebody looks for the lines of a page.
    internal val seen: MutableSet<String>? = null,
) {
    fun text(key: String): String? = (words[key] as? Phrase.Plain)?.text

    internal fun heard(seen: MutableSet<String>): WordLayer = WordLayer(code, words, seen)

    fun counted(key: String, count: Int): String? {
        val forms = (words[key] as? Phrase.Counted)?.forms ?: return null
        return forms[pluralFormOf(code, count)] ?: forms[PluralForm.Other]
    }
}

// The layer in use, which every text on screen reads, so a new one shows at once. Without one the texts come straight from the app.
object Words {
    var layer: WordLayer? by mutableStateOf(null)
        internal set
}

// The words for a text on screen. Tabs that are kept out of sight and what lies under a page are not told as seen.
@Composable
private fun layerFor(key: String): WordLayer? {
    val layer = Words.layer
    if (layer?.seen != null && LocalTabShown.current && !LocalTabsCovered.current) layer.seen += key
    return layer
}

// The texts of the app are read through these and never straight from the library, so a downloaded language reaches every screen.

@Composable
fun stringResource(resource: StringResource): String =
    layerFor(resource.key)?.text(resource.key) ?: builtInResource(resource)

@Composable
fun stringResource(resource: StringResource, vararg values: Any): String =
    layerFor(resource.key)?.text(resource.key)?.let { fillPlaces(it, values) } ?: builtInResource(resource, *values)

@Composable
fun pluralStringResource(resource: PluralStringResource, count: Int, vararg values: Any): String =
    layerFor(resource.key)?.counted(resource.key, count)?.let { fillPlaces(it, values) }
        ?: builtInPluralResource(resource, count, *values)

suspend fun getString(resource: StringResource): String {
    Languages.settled()
    return Words.layer?.text(resource.key) ?: builtInString(resource)
}

suspend fun getString(resource: StringResource, vararg values: Any): String {
    Languages.settled()
    return Words.layer?.text(resource.key)?.let { fillPlaces(it, values) } ?: builtInString(resource, *values)
}

suspend fun getPluralString(resource: PluralStringResource, count: Int, vararg values: Any): String {
    Languages.settled()
    return Words.layer?.counted(resource.key, count)?.let { fillPlaces(it, values) }
        ?: builtInPlural(resource, count, *values)
}
