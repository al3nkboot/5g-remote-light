package com.midroid5g.remote

import android.content.Context
import android.content.res.Configuration
import java.util.Locale

/** Interface language choice; [System] keeps following the device language. */
enum class AppLanguage(val tag: String) {
    System(""),
    Arabic("ar"),
    English("en");

    companion object {
        fun fromTag(tag: String?): AppLanguage =
            entries.firstOrNull { it.tag == tag } ?: System
    }
}

object LanguageStore {
    private const val PREFS = "mi5g-remote"
    private const val KEY = "language"

    fun current(context: Context): AppLanguage =
        AppLanguage.fromTag(
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, ""),
        )

    fun save(context: Context, language: AppLanguage) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY, language.tag).apply()
    }

    /** Wraps [base] with the saved locale so strings and layout direction follow it. */
    fun wrap(base: Context): Context {
        val language = current(base)
        if (language == AppLanguage.System) return base
        val locale = Locale.forLanguageTag(language.tag)
        Locale.setDefault(locale)
        val config = Configuration(base.resources.configuration)
        config.setLocale(locale)
        config.setLayoutDirection(locale)
        return base.createConfigurationContext(config)
    }
}
