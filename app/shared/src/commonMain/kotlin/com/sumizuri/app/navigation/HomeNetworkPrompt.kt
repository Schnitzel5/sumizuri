package com.sumizuri.app.navigation

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sumizuri.app.data.net.HomeAccess
import com.sumizuri.app.data.net.rememberHomeNetworkPermission
import com.sumizuri.app.shared.resources.Res
import com.sumizuri.app.shared.resources.home_access_continue
import com.sumizuri.app.shared.resources.home_access_text
import com.sumizuri.app.shared.resources.home_access_title
import com.sumizuri.app.shared.resources.import_not_now
import com.sumizuri.app.ui.kit.art.InkButton
import com.sumizuri.app.ui.kit.art.InkTextButton
import com.sumizuri.app.ui.kit.dialog.AppDialog
import org.jetbrains.compose.resources.stringResource

// Shows the question of the system when something on the home network is about to be reached.
@Composable
internal fun HomeNetworkPrompt() {
    LifecycleStartEffect(Unit) {
        HomeAccess.screen(true)
        onStopOrDispose { HomeAccess.screen(false) }
    }
    val asking by HomeAccess.asking.collectAsStateWithLifecycle()
    val ask = rememberHomeNetworkPermission(HomeAccess::answered)
    // Said in plain words first, as the question of the system does not name the home network.
    if (asking) {
        AppDialog(
            onDismissRequest = HomeAccess::answered,
            title = { Text(stringResource(Res.string.home_access_title)) },
            text = { Text(stringResource(Res.string.home_access_text)) },
            confirmButton = { InkButton(ask) { Text(stringResource(Res.string.home_access_continue)) } },
            dismissButton = { InkTextButton(HomeAccess::answered) { Text(stringResource(Res.string.import_not_now)) } },
        )
    }
}
