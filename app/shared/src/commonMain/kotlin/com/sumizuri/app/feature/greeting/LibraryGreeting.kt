package com.sumizuri.app.feature.greeting

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Celebration
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sumizuri.app.data.LocalAppContainer
import com.sumizuri.app.data.model.YearBack
import com.sumizuri.app.data.model.stats.dayOf
import com.sumizuri.app.data.model.stats.yearReadingOf
import com.sumizuri.app.data.model.yearBackOn
import com.sumizuri.app.data.settings.SettingKey
import com.sumizuri.app.data.text.nowMillis
import com.sumizuri.app.navigation.LocalTabShown
import com.sumizuri.app.shared.resources.Res
import com.sumizuri.app.shared.resources.close
import com.sumizuri.app.shared.resources.greeting_december_line
import com.sumizuri.app.shared.resources.greeting_new_year_line
import com.sumizuri.app.shared.resources.greeting_see_year
import com.sumizuri.app.ui.kit.card.AppCard
import com.sumizuri.app.ui.language.pluralStringResource
import com.sumizuri.app.ui.language.stringResource
import com.sumizuri.app.ui.motion.Unfold
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// The row over the library from December into the first days of January that opens what was read in the year. It leaves for good when it is closed, and is not there without reading or with greetings turned off.
@Composable
internal fun LibraryGreeting(show: Boolean, onOpenYear: (Int) -> Unit) {
    val container = LocalAppContainer.current
    val scope = rememberCoroutineScope()
    val inSight = LocalTabShown.current
    // Coming back to the library asks for the day again, as the app may have been open since yesterday.
    val back = remember(inSight) { yearBackOn(dayOf(nowMillis())) } ?: return
    val mark = back.year.toString()
    val on by remember(container) {
        container.settings.flag(SettingKey.Greetings, true)
    }.collectAsStateWithLifecycle(false)
    // It counts as closed until it is read, so a row that was closed does not show for a moment.
    val closed by remember(container) {
        container.settings.text(SettingKey.GreetingClosed)
    }.collectAsStateWithLifecycle(mark)
    val open = on && closed != mark
    val finished by produceState(0, back, open) {
        if (!open) return@produceState
        value = withContext(Dispatchers.Default) {
            yearReadingOf(back.year, container.statistics.reading.first(), 0) { false }.total
        }
    }
    Unfold(show && open && finished > 0) {
        YearRow(back, finished, { onOpenYear(back.year) }) {
            scope.launch { container.settings.setText(SettingKey.GreetingClosed, mark) }
        }
    }
}

@Composable
internal fun YearRow(back: YearBack, finished: Int, onOpen: () -> Unit, onClose: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    AppCard(Modifier.fillMaxWidth(), onOpen) {
        Row(
            Modifier.padding(start = 14.dp, top = 6.dp, end = 4.dp, bottom = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Outlined.Celebration, null, Modifier.size(22.dp), tint = colors.primary)
            Column(Modifier.weight(1f)) {
                Text(
                    stringResource(Res.string.greeting_see_year, back.year),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    pluralStringResource(
                        if (back.goingOn) Res.plurals.greeting_december_line else Res.plurals.greeting_new_year_line,
                        finished,
                        finished,
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                )
            }
            IconButton(onClose) { Icon(Icons.Outlined.Close, stringResource(Res.string.close), Modifier.size(20.dp)) }
        }
    }
}
