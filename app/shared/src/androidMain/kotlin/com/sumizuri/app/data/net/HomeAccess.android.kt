package com.sumizuri.app.data.net

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberUpdatedState
import androidx.core.content.ContextCompat
import com.sumizuri.app.AndroidApp
import com.sumizuri.app.core.log.AppLog

actual fun homeNetworkAllowed(): Boolean = Build.VERSION.SDK_INT < 37 ||
    ContextCompat.checkSelfPermission(AndroidApp.context, Manifest.permission.ACCESS_LOCAL_NETWORK) ==
    PackageManager.PERMISSION_GRANTED

@Composable
actual fun rememberHomeNetworkPermission(onAnswer: () -> Unit): () -> Unit {
    val latest = rememberUpdatedState(onAnswer)
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed ->
        AppLog.info("network", "the home network was ${if (allowed) "allowed" else "not allowed"}")
        latest.value()
    }
    return {
        if (Build.VERSION.SDK_INT >= 37) launcher.launch(Manifest.permission.ACCESS_LOCAL_NETWORK) else latest.value()
    }
}
