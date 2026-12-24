package com.sumizuri.app.feature.language

import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.FileUpload
import androidx.compose.material.icons.outlined.FindReplace
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import com.sumizuri.app.data.language.Draft
import com.sumizuri.app.data.language.fingerprint
import com.sumizuri.app.data.language.languageFileText
import com.sumizuri.app.shared.resources.Res
import com.sumizuri.app.shared.resources.more
import com.sumizuri.app.shared.resources.words_export
import com.sumizuri.app.shared.resources.words_export_all
import com.sumizuri.app.shared.resources.words_export_mine
import com.sumizuri.app.shared.resources.words_export_missing
import com.sumizuri.app.shared.resources.words_find_title
import com.sumizuri.app.shared.resources.words_import
import com.sumizuri.app.shared.resources.words_opened
import com.sumizuri.app.shared.resources.words_opened_kept
import com.sumizuri.app.shared.resources.words_opened_not
import com.sumizuri.app.shared.resources.words_opened_wrong
import com.sumizuri.app.ui.kit.input.rememberFilePicker
import com.sumizuri.app.ui.kit.input.rememberFileSaver
import com.sumizuri.app.ui.kit.menu.AppMenu
import com.sumizuri.app.ui.kit.menu.AppMenuDivider
import com.sumizuri.app.ui.kit.menu.AppMenuItem
import com.sumizuri.app.ui.kit.menu.AppMenuLabel
import com.sumizuri.app.ui.language.pluralStringResource
import com.sumizuri.app.ui.language.stringResource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okio.FileSystem
import okio.Path

// Saves a file of lines where the person picks. The text is only made once it is asked for.
@Composable
internal fun rememberLinesSaver(): (name: String, text: () -> String) -> Unit {
    val save = rememberFileSaver { }
    val scope = rememberCoroutineScope()
    return remember(save) {
        { name, text ->
            scope.launch {
                val file = FileSystem.SYSTEM_TEMPORARY_DIRECTORY / name
                withContext(Dispatchers.IO) { FileSystem.SYSTEM.write(file) { writeUtf8(text()) } }
                save(name, file)
            }
        }
    }
}

internal fun fileNameOf(draft: Draft): String = "sumizuri-${draft.code}.json"

// The button with the rest of what can be done: changing a word in many lines, and taking lines in and out as files.
@Composable
internal fun MoreMenu(state: TranslateState, onFind: () -> Unit, onOpenFile: (Path) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val save = rememberLinesSaver()
    val pick = rememberFilePicker(onPicked = onOpenFile)
    val run: (() -> Unit) -> () -> Unit = { work ->
        {
            open = false
            work()
        }
    }
    // The menu opens under its button, so the two are together in one box.
    Box {
        IconButton({ open = true }) { Icon(Icons.Outlined.MoreVert, stringResource(Res.string.more)) }
        AppMenu(open, { open = false }) {
            val draft = state.draft
            val left = state.lines.filter { it.missing }
            val out = Icons.Outlined.FileUpload
            AppMenuItem(stringResource(Res.string.words_find_title), Icons.Outlined.FindReplace, run(onFind))
            AppMenuItem(stringResource(Res.string.words_import), Icons.Outlined.FileDownload, run(pick))
            AppMenuDivider()
            AppMenuLabel(stringResource(Res.string.words_export))
            AppMenuItem(
                stringResource(Res.string.words_export_mine),
                out,
                run { draft?.let { save(fileNameOf(it)) { languageFileText(it) } } },
                trailing = state.own.toString(),
                enabled = state.own > 0,
            )
            // The missing lines go out in English, to be written over.
            AppMenuItem(
                stringResource(Res.string.words_export_missing),
                out,
                run {
                    save("sumizuri-${state.code}-missing.json") {
                        val lines = left.associate { it.key to (it.english to fingerprint(it.english)) }
                        languageFileText(state.code, state.name, lines, unwritten = true)
                    }
                },
                trailing = left.size.toString(),
                enabled = left.isNotEmpty(),
            )
            AppMenuItem(
                stringResource(Res.string.words_export_all),
                out,
                run {
                    save("sumizuri-${state.code}-all.json") {
                        val lines = state.lines.mapNotNull { line ->
                            line.shown?.let { line.key to (it to (line.own?.from ?: fingerprint(line.english))) }
                        }
                        languageFileText(state.code, state.name, lines.toMap())
                    }
                },
                trailing = (state.lines.size - left.size).toString(),
                enabled = left.size < state.lines.size,
            )
        }
    }
}

// What came of a file that was opened, in words.
@Composable
internal fun openedText(opened: Opened): String = when (opened) {
    Opened.NotLines -> stringResource(Res.string.words_opened_not)

    is Opened.Lines -> listOfNotNull(
        pluralStringResource(Res.plurals.words_opened, opened.added, opened.added),
        opened.kept.takeIf { it > 0 }?.let { pluralStringResource(Res.plurals.words_opened_kept, it, it) },
        opened.wrong.takeIf { it > 0 }?.let { pluralStringResource(Res.plurals.words_opened_wrong, it, it) },
    ).joinToString(" ")
}
