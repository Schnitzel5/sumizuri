package com.sumizuri.app.feature.language

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Rule
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material.icons.outlined.Update
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.sumizuri.app.data.LocalAppContainer
import com.sumizuri.app.data.language.BuiltInWords
import com.sumizuri.app.data.language.ClashChoice
import com.sumizuri.app.data.language.LanguageBook
import com.sumizuri.app.data.language.Languages
import com.sumizuri.app.data.text.nowMillis
import com.sumizuri.app.feature.settings.PageRefresh
import com.sumizuri.app.feature.settings.SettingsPageFrame
import com.sumizuri.app.feature.settings.SettingsViewModel
import com.sumizuri.app.shared.resources.Res
import com.sumizuri.app.shared.resources.settings_language_system
import com.sumizuri.app.shared.resources.words_auto
import com.sumizuri.app.shared.resources.words_auto_hint
import com.sumizuri.app.shared.resources.words_built_in
import com.sumizuri.app.shared.resources.words_clash_ask
import com.sumizuri.app.shared.resources.words_clash_mine
import com.sumizuri.app.shared.resources.words_clash_new
import com.sumizuri.app.shared.resources.words_done
import com.sumizuri.app.shared.resources.words_done_at
import com.sumizuri.app.shared.resources.words_get
import com.sumizuri.app.shared.resources.words_here
import com.sumizuri.app.shared.resources.words_hint
import com.sumizuri.app.shared.resources.words_look
import com.sumizuri.app.shared.resources.words_looked
import com.sumizuri.app.shared.resources.words_more
import com.sumizuri.app.shared.resources.words_never_looked
import com.sumizuri.app.shared.resources.words_on_clash
import com.sumizuri.app.shared.resources.words_on_clash_hint
import com.sumizuri.app.shared.resources.words_remove
import com.sumizuri.app.shared.resources.words_review
import com.sumizuri.app.shared.resources.words_title
import com.sumizuri.app.shared.resources.words_translate
import com.sumizuri.app.shared.resources.words_translate_hint
import com.sumizuri.app.shared.resources.words_unreachable
import com.sumizuri.app.shared.resources.words_update
import com.sumizuri.app.shared.resources.words_yours
import com.sumizuri.app.ui.kit.art.InkCircularProgressIndicator
import com.sumizuri.app.ui.kit.art.InkTextButton
import com.sumizuri.app.ui.kit.setting.ChoiceSetting
import com.sumizuri.app.ui.kit.setting.SettingIcon
import com.sumizuri.app.ui.kit.setting.SettingLinkRow
import com.sumizuri.app.ui.kit.setting.SettingRow
import com.sumizuri.app.ui.kit.setting.SettingsSection
import com.sumizuri.app.ui.kit.setting.SwitchSetting
import com.sumizuri.app.ui.kit.text.NoteText
import com.sumizuri.app.ui.language.AppLanguage
import com.sumizuri.app.ui.language.TranslatedLanguages
import com.sumizuri.app.ui.language.stringResource
import com.sumizuri.app.ui.text.agoText
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.StringResource

// The list is read again when the page opens after this long.
private const val LookAgainMs = 5 * 60 * 1000L

// The page for the language of the app: the ones on this device with the one in use marked, the ones that can be fetched, whether newer words come by themselves, and the way to translate the app.
@Composable
fun LanguagesRoute(onBack: () -> Unit, onTranslate: () -> Unit) {
    val container = LocalAppContainer.current
    val settings = viewModel { SettingsViewModel(container.settings) }
    val current by settings.language.collectAsStateWithLifecycle()
    val book by Languages.book.collectAsStateWithLifecycle()
    val busy by Languages.busy.collectAsStateWithLifecycle()
    // How many lines the app has, which the part that is translated is counted from.
    val total by produceState(0) { value = BuiltInWords.english().keys.count { it !in KeptLines } }
    val scope = rememberCoroutineScope()
    var looking by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }

    fun look() {
        if (looking) return
        looking = true
        scope.launch {
            failed = !Languages.look()
            looking = false
        }
    }

    // A language is fetched, and one that was not here yet is then also the one the app shows.
    fun fetch(code: String, name: String, use: Boolean) {
        scope.launch {
            failed = !Languages.fetch(code)
            if (!failed && use) settings.onLanguage(AppLanguage(code, name))
        }
    }
    LaunchedEffect(Unit) { if (nowMillis() - book.lookedAt > LookAgainMs) look() }
    val here = remember(book) { AppLanguage.entries }
    val more = remember(book, here) { book.offered.filter { offer -> here.none { it.code == offer.code } } }
    SettingsPageFrame(
        Res.string.words_title,
        onBack,
        subtitle = Res.string.words_hint,
        refresh = PageRefresh(looking, ::look),
    ) {
        if (failed) NoteText(stringResource(Res.string.words_unreachable), error = true)
        SettingsSection(Res.string.words_here) {
            for (language in here) {
                val code = language.code
                row {
                    HereRow(
                        language,
                        current == language,
                        book,
                        total,
                        busy = code in busy,
                        onUse = { settings.onLanguage(language) },
                        onUpdate = { if (code != null) fetch(code, language.nativeName.orEmpty(), use = false) },
                        onRemove = { scope.launch { if (code != null) Languages.remove(code) } },
                        onReview = {
                            Languages.openNext = code
                            onTranslate()
                        },
                    )
                }
            }
        }
        if (more.isNotEmpty()) {
            SettingsSection(Res.string.words_more) {
                for (offer in more) {
                    row {
                        SettingRow(
                            offer.name,
                            subtitle = stringResource(Res.string.words_done, percentOf(offer.lines, total)),
                            trailing = {
                                if (offer.code in busy) {
                                    Turning()
                                } else {
                                    Icon(
                                        Icons.Outlined.Download,
                                        stringResource(Res.string.words_get, offer.name),
                                        tint = MaterialTheme.colorScheme.primary,
                                    )
                                }
                            },
                            onClick = { fetch(offer.code, offer.name, use = true) },
                        )
                    }
                }
            }
        }
        SettingsSection {
            padded {
                SwitchSetting(Res.string.words_auto, book.auto, { on ->
                    scope.launch { Languages.setAuto(on) }
                }, Res.string.words_auto_hint, Icons.Outlined.Update)
            }
            // Only people with lines of their own have anything to choose here.
            if (book.drafts.isNotEmpty() || book.onClash != ClashChoice.Ask) {
                padded {
                    ChoiceSetting(
                        Res.string.words_on_clash,
                        ClashChoice.entries,
                        book.onClash,
                        { stringResource(nameOf(it)) },
                        hint = Res.string.words_on_clash_hint,
                        icon = Icons.Outlined.Rule,
                    ) { choice -> scope.launch { Languages.setOnClash(choice) } }
                }
            }
            row {
                SettingRow(
                    stringResource(Res.string.words_look),
                    leading = { SettingIcon(Icons.Outlined.Refresh) },
                    subtitle = if (book.lookedAt == 0L) {
                        stringResource(Res.string.words_never_looked)
                    } else {
                        stringResource(Res.string.words_looked, agoText(book.lookedAt))
                    },
                    trailing = { if (looking) Turning() },
                    onClick = ::look,
                )
            }
        }
        SettingsSection {
            row {
                SettingLinkRow(
                    Icons.Outlined.Translate,
                    stringResource(Res.string.words_translate),
                    stringResource(Res.string.words_translate_hint),
                    onTranslate,
                )
            }
        }
    }
}

// A language the app can show now: how much of it is translated, a way to get newer words when there are some, a way to take it off, and a mark on the one in use.
@Composable
private fun HereRow(
    language: AppLanguage,
    inUse: Boolean,
    book: LanguageBook,
    total: Int,
    busy: Boolean,
    onUse: () -> Unit,
    onUpdate: () -> Unit,
    onRemove: () -> Unit,
    onReview: () -> Unit,
) {
    val code = language.code
    val saved = code?.let(book::savedIn)
    val builtIn = code == "en" || TranslatedLanguages.any { it.first == code }
    val name = language.nativeName ?: stringResource(Res.string.settings_language_system)
    val about = when {
        code == null -> null
        saved != null -> stringResource(Res.string.words_done_at, percentOf(saved.lines, total), agoText(saved.savedAt))
        builtIn -> stringResource(Res.string.words_built_in)
        else -> stringResource(Res.string.words_yours)
    }
    SettingRow(
        name,
        subtitle = about,
        onClick = onUse,
        trailing = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                val waiting = code?.let { book.clashes[it] } ?: 0
                if (busy) {
                    Turning()
                } else if (waiting > 0) {
                    InkTextButton(onReview) { Text(stringResource(Res.string.words_review, waiting)) }
                } else if (code != null && book.hasNewer(code)) {
                    InkTextButton(onUpdate) { Text(stringResource(Res.string.words_update)) }
                }
                if (saved != null && !builtIn && !inUse) {
                    IconButton(onRemove) {
                        Icon(
                            Icons.Outlined.DeleteOutline,
                            stringResource(Res.string.words_remove, name),
                            tint = MaterialTheme.colorScheme.outline,
                        )
                    }
                }
                if (inUse) Icon(Icons.Outlined.Check, null, tint = MaterialTheme.colorScheme.primary)
            }
        },
    )
}

private fun nameOf(choice: ClashChoice): StringResource = when (choice) {
    ClashChoice.Ask -> Res.string.words_clash_ask
    ClashChoice.KeepMine -> Res.string.words_clash_mine
    ClashChoice.UseNew -> Res.string.words_clash_new
}

@Composable
private fun Turning() = InkCircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)

// A language that misses a line never says it is whole.
internal fun percentOf(lines: Int, total: Int): Int = if (total ==
    0
) {
    0
} else {
    (lines * 100L / total).toInt().coerceIn(0, 100)
}
