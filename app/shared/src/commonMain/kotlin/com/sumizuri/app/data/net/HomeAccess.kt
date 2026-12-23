package com.sumizuri.app.data.net

import androidx.compose.runtime.Composable
import com.sumizuri.app.source.host.net.AddressGuard
import com.sumizuri.app.source.host.net.SystemResolver
import io.ktor.client.plugins.api.createClientPlugin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration.Companion.minutes

// Whether the system lets the app reach devices on the home network. Android asks the person for it from version 17 on, and the others here do not keep it from the app or ask by themselves.
expect fun homeNetworkAllowed(): Boolean

// Asks the person to let the app reach the home network, and tells when they answered.
@Composable
expect fun rememberHomeNetworkPermission(onAnswer: () -> Unit): () -> Unit

// Asks for the home network the first time something there is about to be reached, such as a media or sync server at home, and lets the request wait for the answer. It asks once while the app is open.
object HomeAccess {
    private val mutable = MutableStateFlow(false)
    val asking: StateFlow<Boolean> = mutable

    // Whether a screen is there that can ask. Work in the background goes on without.
    private val canAsk = MutableStateFlow(false)
    private var asked = false

    // The sites looked up so far and whether they are at home, so a name is not looked up at each request.
    private val known = MutableStateFlow<Map<String, Boolean>>(emptyMap())

    suspend fun reach(host: String) {
        if (homeNetworkAllowed() || !isAtHome(host)) return
        ask()
        if (canAsk.value) withTimeoutOrNull(1.minutes) { mutable.first { !it } }
    }

    fun ask() {
        if (asked || !canAsk.value || homeNetworkAllowed()) return
        asked = true
        mutable.value = true
    }

    fun answered() {
        mutable.value = false
    }

    internal fun screen(there: Boolean) {
        canAsk.value = there
    }

    private suspend fun isAtHome(host: String): Boolean {
        val name = host.lowercase().trim('[', ']')
        if (isThisDevice(name)) return false
        if (AddressGuard.isBlockedHost(name) || isNearby(name)) return true
        if (AddressGuard.isLiteralAddress(name)) return false
        known.value[name]?.let { return it }
        val home = runCatching { SystemResolver.resolve(name) }
            .getOrDefault(emptyList())
            .any { !isThisDevice(it) && AddressGuard.isBlockedHost(it) }
        known.update { it + (name to home) }
        return home
    }

    private fun isThisDevice(name: String) =
        name == "localhost" || name.endsWith(".localhost") || name.startsWith("127.") || name == "::1"
}

// Has a web client ask for the home network before it reaches a site there.
val AsksHomeNetwork = createClientPlugin("AsksHomeNetwork") {
    onRequest { request, _ -> HomeAccess.reach(request.url.host) }
}
