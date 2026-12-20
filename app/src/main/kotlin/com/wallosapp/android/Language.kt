package com.wallosapp.android

import android.app.LocaleManager
import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import android.os.Build
import android.os.LocaleList
import androidx.core.content.edit
import com.wallosapp.core.SERVER_LANGUAGES
import java.util.Locale

/**
 * The app's own language, by the web app's keys. Android 13 keeps it itself and
 * lists it in the system settings; before that the app keeps it.
 */
object AppLanguage {
    private fun tag(key: String) = when (key) {
        "pt" -> "pt-PT"
        "pt_br" -> "pt-BR"
        "zh_cn" -> "zh-CN"
        "zh_tw" -> "zh-TW"
        "sr_lat" -> "sr-Latn"
        else -> key
    }

    private fun stored(context: Context) = context.getSharedPreferences("language", Context.MODE_PRIVATE)

    /** Null while the app follows the phone. */
    fun current(context: Context): String? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return stored(context).getString("key", null)
        val chosen = context.getSystemService(LocaleManager::class.java).applicationLocales
        if (chosen.isEmpty) return null
        // The system settings may add a region, so fall back to the language alone.
        val locale = chosen[0]
        return SERVER_LANGUAGES.map { it.first }.let { keys ->
            keys.firstOrNull { Locale.forLanguageTag(tag(it)) == locale }
                ?: keys.firstOrNull { Locale.forLanguageTag(tag(it)).language == locale.language }
        }
    }

    /** Returns true when the caller has to recreate the screen for it to show. */
    fun set(context: Context, key: String?): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.getSystemService(LocaleManager::class.java).applicationLocales =
                if (key == null) LocaleList.getEmptyLocaleList() else LocaleList.forLanguageTags(tag(key))
            return false
        }
        stored(context).edit { putString("key", key) }
        return true
    }

    /** [context] in the chosen language, where Android does not see to that. */
    fun wrap(context: Context): Context {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) return context
        val key = stored(context).getString("key", null)
        val locale = if (key == null) Resources.getSystem().configuration.locales[0] else Locale.forLanguageTag(tag(key))
        // Dates and amounts follow it too.
        Locale.setDefault(locale)
        if (key == null) return context
        val configuration = Configuration(context.resources.configuration).apply { setLocale(locale) }
        return context.createConfigurationContext(configuration)
    }
}
