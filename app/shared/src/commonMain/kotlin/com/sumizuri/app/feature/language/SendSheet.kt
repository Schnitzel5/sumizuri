package com.sumizuri.app.feature.language

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.dp
import com.sumizuri.app.data.language.Draft
import com.sumizuri.app.data.language.TranslationSite
import com.sumizuri.app.data.language.languageFileText
import com.sumizuri.app.shared.resources.Res
import com.sumizuri.app.shared.resources.words_file
import com.sumizuri.app.shared.resources.words_file_about
import com.sumizuri.app.shared.resources.words_held
import com.sumizuri.app.shared.resources.words_mine_count
import com.sumizuri.app.shared.resources.words_send
import com.sumizuri.app.shared.resources.words_send_about
import com.sumizuri.app.shared.resources.words_send_busy
import com.sumizuri.app.shared.resources.words_send_failed
import com.sumizuri.app.shared.resources.words_send_many
import com.sumizuri.app.shared.resources.words_send_name
import com.sumizuri.app.shared.resources.words_send_name_hint
import com.sumizuri.app.shared.resources.words_send_note
import com.sumizuri.app.shared.resources.words_send_note_hint
import com.sumizuri.app.shared.resources.words_send_refused
import com.sumizuri.app.shared.resources.words_send_stale
import com.sumizuri.app.shared.resources.words_send_title
import com.sumizuri.app.shared.resources.words_sent
import com.sumizuri.app.shared.resources.words_sent_open
import com.sumizuri.app.ui.kit.art.InkButton
import com.sumizuri.app.ui.kit.art.InkOutlinedButton
import com.sumizuri.app.ui.kit.input.SoftField
import com.sumizuri.app.ui.kit.input.rememberFileSaver
import com.sumizuri.app.ui.kit.page.AppSheet
import com.sumizuri.app.ui.kit.text.NoteText
import com.sumizuri.app.ui.kit.text.WorkingRow
import com.sumizuri.app.ui.kit.web.LocalOpenSite
import com.sumizuri.app.ui.language.pluralStringResource
import com.sumizuri.app.ui.language.stringResource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okio.FileSystem

// The longest a name and a note may be, as the service also has it.
private const val LongestName = 40
private const val LongestNote = 500

// Sends the lines of the person: who they are if they want to say it, a note, and how it went. A build with no service, or a person who would rather not send, saves the lines as a file.
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SendSheet(state: TranslateState, name: String, onSend: (String, String) -> Unit, onDismiss: () -> Unit) =
    AppSheet(onDismiss, title = stringResource(Res.string.words_send_title)) {
        var by by rememberSaveable { mutableStateOf(name) }
        var note by rememberSaveable { mutableStateOf("") }
        val saveFile = rememberLinesSaver(state.draft)
        val busy = state.send == SendState.Busy
        Text(
            pluralStringResource(Res.plurals.words_mine_count, state.own, state.own) + " · " + state.name,
            style = MaterialTheme.typography.titleMedium,
        )
        if (state.send is SendState.Sent) {
            NoteText(stringResource(Res.string.words_sent))
            val held = state.send.held
            if (held > 0) NoteText(pluralStringResource(Res.plurals.words_held, held, held))
            val openSite = LocalOpenSite.current
            state.draft?.sent?.url?.takeIf { it.startsWith("https://") }?.let { url ->
                InkButton({
                    onDismiss()
                    openSite(url)
                }) { Text(stringResource(Res.string.words_sent_open)) }
            }
            return@AppSheet
        }
        if (!TranslationSite.canSend) {
            NoteText(stringResource(Res.string.words_file_about))
            InkButton(saveFile) { Text(stringResource(Res.string.words_file)) }
            return@AppSheet
        }
        NoteText(stringResource(Res.string.words_send_about))
        Text(stringResource(Res.string.words_send_name), style = MaterialTheme.typography.labelLarge)
        SoftField(by, { by = it.take(LongestName) }, hint = stringResource(Res.string.words_send_name_hint))
        Text(stringResource(Res.string.words_send_note), style = MaterialTheme.typography.labelLarge)
        SoftField(
            note,
            { note = it.take(LongestNote) },
            hint = stringResource(Res.string.words_send_note_hint),
            singleLine = false,
            minLines = 2,
        )
        when (val send = state.send) {
            SendState.Busy -> WorkingRow(stringResource(Res.string.words_send_busy))

            is SendState.Held -> NoteText(
                pluralStringResource(Res.plurals.words_held, send.count, send.count),
                error = true,
            )

            SendState.Stale -> NoteText(stringResource(Res.string.words_send_stale), error = true)

            is SendState.Failed -> NoteText(
                when {
                    send.tooMany -> stringResource(Res.string.words_send_many)
                    send.reason != null -> stringResource(Res.string.words_send_refused, send.reason)
                    else -> stringResource(Res.string.words_send_failed)
                },
                error = true,
            )

            else -> Unit
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            InkButton(
                { onSend(by, note) },
                enabled = !busy && state.own > 0,
            ) { Text(stringResource(Res.string.words_send)) }
            InkOutlinedButton(saveFile, enabled = !busy) { Text(stringResource(Res.string.words_file)) }
        }
    }

// Saves the lines as a file where the person picks, in the shape of the files of the translations.
@Composable
private fun rememberLinesSaver(draft: Draft?): () -> Unit {
    val save = rememberFileSaver { }
    val scope = rememberCoroutineScope()
    return remember(draft, save) {
        {
            if (draft != null) {
                scope.launch {
                    val name = "sumizuri-${draft.code}.json"
                    val file = FileSystem.SYSTEM_TEMPORARY_DIRECTORY / name
                    withContext(Dispatchers.IO) {
                        FileSystem.SYSTEM.write(file) { writeUtf8(languageFileText(draft)) }
                    }
                    save(name, file)
                }
            }
        }
    }
}
