package com.sumizuri.app.ui.language

import android.content.res.Configuration
import java.util.Locale

// The language of the system, which is what the choice System goes back to.
private var systemLocale: Locale = Locale.getDefault()

// The language the person chose, or null for the one of the system.
private var chosen: String? = null

actual fun applyAppLanguage(code: String?) {
    chosen = code
    Locale.setDefault(if (code == null) systemLocale else Locale.forLanguageTag(code))
}

// Android goes back to its own language with every change of the phone, such as a switch to dark, so the choice is applied again after each. Tells whether the app now shows another language, since it follows the phone.
fun keepAppLanguage(phone: Configuration): Boolean {
    val before = systemLocale
    phone.locales[0]?.let { systemLocale = it }
    applyAppLanguage(chosen)
    return chosen == null && systemLocale.toLanguageTag() != before.toLanguageTag()
}
