package com.sumizuri.app.data.download

import java.net.NetworkInterface

actual fun onUnmeteredNetwork(): Boolean = true

actual val canTellNetwork: Boolean = false

// A computer with every adapter off has no address but its own.
actual fun hasConnection(): Boolean = runCatching {
    NetworkInterface.getNetworkInterfaces().asSequence().any { face ->
        face.isUp && !face.isLoopback &&
            face.inetAddresses.asSequence().any { !it.isLinkLocalAddress && !it.isLoopbackAddress }
    }
}.getOrDefault(true)

actual fun hasInternet(): Boolean = hasConnection()
