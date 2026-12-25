package com.sumizuri.app.feature.greeting

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AcUnit
import androidx.compose.material.icons.outlined.Celebration
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.sumizuri.app.data.LocalAppContainer
import com.sumizuri.app.data.model.Greeting
import com.sumizuri.app.data.model.GreetingKind
import com.sumizuri.app.data.settings.SettingKey
import com.sumizuri.app.shared.resources.Res
import com.sumizuri.app.shared.resources.browse_turn_off
import com.sumizuri.app.shared.resources.close
import com.sumizuri.app.shared.resources.greeting_notice
import com.sumizuri.app.shared.resources.greeting_notice_holidays
import com.sumizuri.app.shared.resources.greeting_notice_new_year
import com.sumizuri.app.ui.kit.art.InkTextButton
import com.sumizuri.app.ui.kit.glass.FloatSurface
import com.sumizuri.app.ui.language.stringResource
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.seconds

// How long the particles are seen before the notice comes, and how long it stays.
private val WaitFor = 1.5.seconds
private val StayFor = 9.seconds

// A small notice that says what is falling over the app and turns it off for this season in one tap. It comes once for each season and leaves by itself.
@Composable
internal fun SeasonNotice(greeting: Greeting, going: Boolean, modifier: Modifier = Modifier) {
    val settings = LocalAppContainer.current.settings
    val scope = rememberCoroutineScope()
    var open by remember { mutableStateOf(false) }
    LaunchedEffect(going) {
        if (!going || settings.text(SettingKey.GreetingNoticed).first() == greeting.mark) return@LaunchedEffect
        delay(WaitFor)
        open = true
        delay(StayFor)
        open = false
        // Only noted once it was there the whole time, so a page opened over it does not use it up.
        settings.setText(SettingKey.GreetingNoticed, greeting.mark)
    }
    AnimatedVisibility(
        open && going,
        modifier
            .windowInsetsPadding(
                WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal),
            ).padding(12.dp),
        enter = slideInVertically { it } + fadeIn(),
        exit = slideOutVertically { it } + fadeOut(),
    ) {
        SeasonNoticeCard(greeting.kind, onOff = {
            scope.launch { settings.setText(SettingKey.GreetingOff, greeting.mark) }
        }) {
            open = false
            scope.launch { settings.setText(SettingKey.GreetingNoticed, greeting.mark) }
        }
    }
}

@Composable
private fun SeasonNoticeCard(kind: GreetingKind, onOff: () -> Unit, onClose: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val newYear = kind == GreetingKind.NewYear
    FloatSurface(
        MaterialTheme.shapes.large,
        Modifier.widthIn(max = 480.dp).fillMaxWidth(),
        color = colors.surfaceContainerHighest,
        shadow = 6.dp,
    ) {
        Row(
            Modifier.padding(start = 14.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                if (newYear) Icons.Outlined.Celebration else Icons.Outlined.AcUnit,
                null,
                Modifier.size(22.dp),
                tint = colors.primary,
            )
            Column(Modifier.weight(1f)) {
                Text(
                    stringResource(
                        if (newYear) Res.string.greeting_notice_new_year else Res.string.greeting_notice_holidays,
                    ),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    stringResource(Res.string.greeting_notice),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                )
            }
            InkTextButton(onOff) { Text(stringResource(Res.string.browse_turn_off)) }
            IconButton(onClose) { Icon(Icons.Outlined.Close, stringResource(Res.string.close), Modifier.size(20.dp)) }
        }
    }
}
