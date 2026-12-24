package com.sumizuri.app.feature.language

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.TouchApp
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sumizuri.app.data.language.KnownLanguages
import com.sumizuri.app.data.language.Languages
import com.sumizuri.app.shared.resources.Res
import com.sumizuri.app.shared.resources.words_getting
import com.sumizuri.app.shared.resources.words_into
import com.sumizuri.app.shared.resources.words_offline
import com.sumizuri.app.shared.resources.words_pick_hint
import com.sumizuri.app.shared.resources.words_pick_switch
import com.sumizuri.app.shared.resources.words_progress
import com.sumizuri.app.shared.resources.words_try
import com.sumizuri.app.shared.resources.words_try_hint
import com.sumizuri.app.ui.kit.art.InkLinearProgressIndicator
import com.sumizuri.app.ui.kit.setting.ChoiceSetting
import com.sumizuri.app.ui.kit.setting.SettingsSection
import com.sumizuri.app.ui.kit.setting.SwitchSetting
import com.sumizuri.app.ui.kit.text.NoteText
import com.sumizuri.app.ui.kit.text.WorkingRow
import com.sumizuri.app.ui.language.stringResource
import com.sumizuri.app.ui.tv.LocalTv

// The language, how many of its lines are done, whether the newest words are here, and the switch that shows the lines of the person in the app.
@Composable
internal fun TranslateHead(
    state: TranslateState,
    onOpen: (String) -> Unit,
    onTryOut: (Boolean) -> Unit,
    onPick: (Boolean) -> Unit,
) {
    val tv = LocalTv.current
    val book by Languages.book.collectAsStateWithLifecycle()
    val names = remember(book) { KnownLanguages + book.offered.associate { it.code to it.name } + book.extra }
    val done = state.lines.count { !it.missing }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SettingsSection {
            padded {
                val codes = (names.keys + state.code).filter { it != "en" }.sortedBy { names[it] ?: it }
                ChoiceSetting(
                    Res.string.words_into,
                    codes,
                    state.code,
                    { names[it] ?: it },
                    icon = Icons.Outlined.Translate,
                    onSelect = onOpen,
                )
            }
            padded {
                Column(Modifier.padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        stringResource(Res.string.words_progress, done, state.lines.size),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    InkLinearProgressIndicator(
                        progress = { if (state.lines.isEmpty()) 0f else done.toFloat() / state.lines.size },
                        modifier = Modifier.fillMaxWidth().height(4.dp),
                    )
                }
            }
            if (state.own > 0) {
                padded {
                    SwitchSetting(
                        Res.string.words_try,
                        book.tryOut,
                        onTryOut,
                        Res.string.words_try_hint,
                        Icons.Outlined.Visibility,
                    )
                }
            }
            // A TV has nothing to tap such a button with.
            if (!tv) {
                padded {
                    SwitchSetting(
                        Res.string.words_pick_switch,
                        book.pick == state.code,
                        onPick,
                        Res.string.words_pick_hint,
                        Icons.Outlined.TouchApp,
                    )
                }
            }
        }
        when (state.freshness) {
            Freshness.Getting -> WorkingRow(
                stringResource(Res.string.words_getting),
                Modifier.padding(horizontal = 14.dp),
            )

            Freshness.Offline -> NoteText(
                stringResource(Res.string.words_offline),
                Modifier.padding(horizontal = 14.dp),
            )

            Freshness.Fresh -> Unit
        }
    }
}
