package com.sumizuri.app.ui.language

import com.sumizuri.app.data.language.Languages

// A language the app can be set to, by its code such as en or pt-BR and its own name. The one with no code follows the system.
data class AppLanguage(val code: String?, val nativeName: String?) {
    companion object {
        val System = AppLanguage(null, null)
        private val English = AppLanguage("en", "English")

        // The system, English, the translations the app was built with, and then the ones on this device.
        val entries: List<AppLanguage>
            get() {
                val own = Languages.book.value.extra
                    .filter { (code, _) -> TranslatedLanguages.none { it.first == code } }
                return listOf(System, English) + (TranslatedLanguages + own.toList())
                    .map { (code, name) -> AppLanguage(code, name) }
                    .sortedBy { it.nativeName }
            }

        // The choice that was saved: a code, or a name the older list saved such as English. A language that is no longer there falls back to the system.
        fun fromSaved(saved: String?): AppLanguage = when (saved) {
            null, "", "System" -> System
            "English" -> English
            else -> entries.firstOrNull { it.code.equals(saved, ignoreCase = true) } ?: System
        }
    }
}

// Makes the app read its words in the language, or in the one of the system for null. The words are looked up again by whatever draws them next.
expect fun applyAppLanguage(code: String?)
