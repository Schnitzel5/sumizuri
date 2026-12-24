package com.sumizuri.app.feature.language

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import com.sumizuri.app.core.quietly
import com.sumizuri.app.data.language.Draft
import com.sumizuri.app.data.language.languageFileText
import com.sumizuri.app.shared.resources.Res
import com.sumizuri.app.shared.resources.words_file
import com.sumizuri.app.shared.resources.words_getting
import com.sumizuri.app.shared.resources.words_held
import com.sumizuri.app.shared.resources.words_mine_count
import com.sumizuri.app.shared.resources.words_send_about
import com.sumizuri.app.shared.resources.words_send_account
import com.sumizuri.app.shared.resources.words_send_after
import com.sumizuri.app.shared.resources.words_send_again
import com.sumizuri.app.shared.resources.words_send_github
import com.sumizuri.app.shared.resources.words_send_large
import com.sumizuri.app.shared.resources.words_send_open
import com.sumizuri.app.shared.resources.words_send_stale
import com.sumizuri.app.shared.resources.words_send_submit
import com.sumizuri.app.shared.resources.words_send_title
import com.sumizuri.app.ui.kit.art.InkButton
import com.sumizuri.app.ui.kit.art.InkOutlinedButton
import com.sumizuri.app.ui.kit.input.rememberFileSaver
import com.sumizuri.app.ui.kit.page.AppSheet
import com.sumizuri.app.ui.kit.text.NoteText
import com.sumizuri.app.ui.kit.text.WorkingRow
import com.sumizuri.app.ui.language.pluralStringResource
import com.sumizuri.app.ui.language.stringResource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okio.FileSystem

// Hands in the lines of the person: GitHub opens with them filled in, and from there they become a pull request. Too many for that go as a file, which is also the way for a person with no account.
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SendSheet(state: TranslateState, onSend: () -> Unit, onDismiss: () -> Unit) =
    AppSheet(onDismiss, title = stringResource(Res.string.words_send_title)) {
        val uri = LocalUriHandler.current
        val saveFile = rememberLinesSaver(state.ready)
        val send = state.send
        val count = state.ready?.words?.size ?: 0
        // The browser of the person opens, not the page inside the app, as that is where they are signed in.
        LaunchedEffect(send) {
            if (send is SendState.Ready && send.handIn.filled) quietly { uri.openUri(send.handIn.address) }
        }
        Text(
            pluralStringResource(Res.plurals.words_mine_count, count, count) + " · " + state.name,
            style = MaterialTheme.typography.titleMedium,
        )
        when (send) {
            SendState.Idle, SendState.Busy -> {
                NoteText(stringResource(Res.string.words_send_about))
                NoteText(stringResource(Res.string.words_send_account))
            }

            is SendState.Ready -> {
                NoteText(
                    stringResource(
                        if (send.handIn.filled) Res.string.words_send_submit else Res.string.words_send_large,
                    ),
                )
                NoteText(stringResource(Res.string.words_send_after))
                if (send.held > 0) NoteText(pluralStringResource(Res.plurals.words_held, send.held, send.held))
            }

            is SendState.Held -> NoteText(
                pluralStringResource(Res.plurals.words_held, send.count, send.count),
                error = true,
            )

            SendState.Stale -> NoteText(stringResource(Res.string.words_send_stale), error = true)
        }
        if (send == SendState.Busy) WorkingRow(stringResource(Res.string.words_getting))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (send is SendState.Ready) {
                val open = { quietly { uri.openUri(send.handIn.address) } }
                if (send.handIn.filled) {
                    InkButton(open) { Text(stringResource(Res.string.words_send_again)) }
                    InkOutlinedButton(saveFile) { Text(stringResource(Res.string.words_file)) }
                } else {
                    InkButton(saveFile) { Text(stringResource(Res.string.words_file)) }
                    InkOutlinedButton(open) { Text(stringResource(Res.string.words_send_open)) }
                }
            } else {
                val idle = send != SendState.Busy && count > 0
                InkButton(onSend, enabled = idle) { Text(stringResource(Res.string.words_send_github)) }
                InkOutlinedButton(saveFile, enabled = idle) { Text(stringResource(Res.string.words_file)) }
            }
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
