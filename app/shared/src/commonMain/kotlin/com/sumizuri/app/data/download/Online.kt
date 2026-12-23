package com.sumizuri.app.data.download

import com.sumizuri.app.source.browser.OnScreen
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlin.time.Duration.Companion.milliseconds

private const val LookEveryMs = 2_000L

// Whether the device is on a network. It is looked at only while the app can be seen and something on the screen asks.
object Online {
    val state: StateFlow<Boolean> = flow {
        while (true) {
            if (OnScreen.shown) emit(hasConnection())
            delay(LookEveryMs.milliseconds)
        }
    }.stateIn(CoroutineScope(Dispatchers.Default), SharingStarted.WhileSubscribed(5_000), true)
}
