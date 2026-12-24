package com.sumizuri.app.feature.language

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.RowScope
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import com.sumizuri.app.core.quietly
import com.sumizuri.app.data.language.HandIn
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
import com.sumizuri.app.shared.resources.words_send_copy
import com.sumizuri.app.shared.resources.words_send_github
import com.sumizuri.app.shared.resources.words_send_part
import com.sumizuri.app.shared.resources.words_send_part_again
import com.sumizuri.app.shared.resources.words_send_paste
import com.sumizuri.app.shared.resources.words_send_pastes
import com.sumizuri.app.shared.resources.words_send_stale
import com.sumizuri.app.shared.resources.words_send_submit
import com.sumizuri.app.shared.resources.words_send_title
import com.sumizuri.app.ui.kit.art.InkButton
import com.sumizuri.app.ui.kit.art.InkOutlinedButton
import com.sumizuri.app.ui.kit.input.plainTextClip
import com.sumizuri.app.ui.kit.page.AppSheet
import com.sumizuri.app.ui.kit.text.NoteText
import com.sumizuri.app.ui.kit.text.WorkingRow
import com.sumizuri.app.ui.language.pluralStringResource
import com.sumizuri.app.ui.language.stringResource
import kotlinx.coroutines.launch

// Hands in the lines of the person: GitHub opens with them filled in, and from there they become a pull request. Too many for that go as a file, which is also the way for a person with no account.
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SendSheet(state: TranslateState, onSend: () -> Unit, onDismiss: () -> Unit) =
    AppSheet(onDismiss, title = stringResource(Res.string.words_send_title)) {
        val uri = LocalUriHandler.current
        val save = rememberLinesSaver()
        val saveFile = { state.ready?.let { ready -> save(fileNameOf(ready)) { languageFileText(ready) } } ?: Unit }
        val send = state.send
        val count = state.ready?.words?.size ?: 0
        // The browser of the person opens, not the page inside the app, as that is where they are signed in.
        LaunchedEffect(send) {
            if (send is SendState.Ready && send.handIn.pastes.isEmpty()) quietly { uri.openUri(send.handIn.address) }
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
                val pastes = send.handIn.pastes
                NoteText(
                    when (pastes.size) {
                        0 -> stringResource(Res.string.words_send_submit)
                        1 -> stringResource(Res.string.words_send_paste)
                        else -> stringResource(Res.string.words_send_pastes, pastes.size)
                    },
                )
                if (pastes.isNotEmpty()) PasteSteps(send.handIn)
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
                if (send.handIn.pastes.isEmpty()) InkButton(open) { Text(stringResource(Res.string.words_send_again)) }
                InkOutlinedButton(saveFile) { Text(stringResource(Res.string.words_file)) }
            } else {
                val idle = send != SendState.Busy && count > 0
                InkButton(onSend, enabled = idle) { Text(stringResource(Res.string.words_send_github)) }
                InkOutlinedButton(saveFile, enabled = idle) { Text(stringResource(Res.string.words_file)) }
            }
        }
    }

// One button for each paste, which copies it and opens the page. The next one to do stands out, and those before it can be done again.
@Composable
private fun PasteSteps(handIn: HandIn) {
    val clipboard = LocalClipboard.current
    val uri = LocalUriHandler.current
    val scope = rememberCoroutineScope()
    var next by rememberSaveable(handIn.pastes.size) { mutableIntStateOf(0) }
    handIn.pastes.forEachIndexed { index, paste ->
        val go: () -> Unit = {
            scope.launch {
                clipboard.setClipEntry(plainTextClip(paste.text))
                quietly { uri.openUri(handIn.address) }
                next = maxOf(next, index + 1)
            }
        }
        val label: @Composable RowScope.() -> Unit = {
            Text(
                when {
                    handIn.pastes.size == 1 -> stringResource(Res.string.words_send_copy)
                    index < next -> stringResource(Res.string.words_send_part_again, index + 1)
                    else -> stringResource(Res.string.words_send_part, index + 1, paste.lines)
                },
            )
        }
        if (index == next ||
            handIn.pastes.size == 1
        ) {
            InkButton(go, content = label)
        } else {
            InkOutlinedButton(go, content = label)
        }
    }
}
