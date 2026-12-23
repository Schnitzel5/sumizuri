package com.sumizuri.app.data.net

import androidx.compose.runtime.Composable

actual fun homeNetworkAllowed(): Boolean = true

@Composable
actual fun rememberHomeNetworkPermission(onAnswer: () -> Unit): () -> Unit = onAnswer
