package com.sumizuri.app.data.profile

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import com.sumizuri.app.data.AppContainer
import com.sumizuri.app.data.text.safeFileName

// One reader of this device. The file is where the library of the profile is kept, and null for the first profile, which keeps the file the app had before profiles.
data class Profile(val id: Long, val name: String, val avatar: String?, val createdAt: Long, val file: String?)

// The profiles as they are now and the one that is open.
data class RegistryState(val profiles: List<Profile>, val activeId: Long) {
    val active: Profile get() = profiles.first { it.id == activeId }
}

private const val Extension = ".db"
private const val LongestName = 60

// The file for a profile, called after it. Marks a file name cannot hold become underscores, and a name that is taken gets a number.
fun profileFileName(name: String, taken: Collection<String>): String =
    safeFileName(name, Extension, taken, fallback = "profile", longest = LongestName)

// The place the view models of one profile are kept, so they end together when the profile is left.
class ProfileStoreOwner : ViewModelStoreOwner {
    override val viewModelStore: ViewModelStore = ViewModelStore()
}

// Holds the place of the open profile for as long as the window lives, so the open pages stay when Android makes the screen again, as it does for a new language or text size.
private class KeptProfileOwner : ViewModel() {
    private var container: AppContainer? = null

    var owner = ProfileStoreOwner()
        private set

    fun of(wanted: AppContainer): ProfileStoreOwner {
        if (container !== wanted) {
            if (container != null) owner = ProfileStoreOwner()
            container = wanted
        }
        return owner
    }

    override fun onCleared() = owner.viewModelStore.clear()
}

// The place of the profile that is open. The one of a profile that was left is emptied once its screens are gone.
@Composable
fun profileOwner(container: AppContainer): ViewModelStoreOwner {
    val kept = viewModel { KeptProfileOwner() }
    val owner = kept.of(container)
    DisposableEffect(owner) { onDispose { if (kept.owner !== owner) owner.viewModelStore.clear() } }
    return owner
}

// The profiles of this device, for the screens that show or change them.
val LocalProfiles = staticCompositionLocalOf<ProfileHost> { error("No ProfileHost was provided") }
