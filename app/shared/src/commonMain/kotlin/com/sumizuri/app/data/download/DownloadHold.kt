package com.sumizuri.app.data.download

// Room that is left free on the device, so saving chapters never fills it up.
internal const val LeastFreeBytes = 100L * 1024 * 1024

// Why chapters wait in the queue while it is not paused: there is no connection, only Wi-Fi may be used and there is none, the place they are saved to is not there, or it is full.
enum class DownloadHold { Offline, Wifi, Place, Space }

// What holds the queue now, or null when nothing does.
internal fun downloadHold(files: DownloadFiles, wifiOnly: Boolean): DownloadHold? = when {
    !files.ready -> DownloadHold.Place
    !hasConnection() -> DownloadHold.Offline
    wifiOnly && !onUnmeteredNetwork() -> DownloadHold.Wifi
    (files.free() ?: Long.MAX_VALUE) < LeastFreeBytes -> DownloadHold.Space
    else -> null
}
