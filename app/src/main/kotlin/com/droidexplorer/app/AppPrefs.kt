package com.droidexplorer.app

import android.content.Context
import android.content.res.Configuration
import android.os.Environment
import java.io.File
import java.util.Locale

/** The few choices made in the first-run guide, kept in the app's own preferences. */
class AppPrefs(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("droid_app", Context.MODE_PRIVATE)

    var onboardingDone: Boolean
        get() = prefs.getBoolean("onboarding_done", false)
        set(v) { prefs.edit().putBoolean("onboarding_done", v).apply() }

    /** "system" (follow the phone), "he" or "en". */
    var language: String
        get() = prefs.getString("language", "system")?.takeIf { it in LANGUAGES } ?: "system"
        set(v) { prefs.edit().putString("language", v).apply() }

    /** "system", "light" or "dark". */
    var theme: String
        get() = prefs.getString("theme", "system")?.takeIf { it in THEMES } ?: "system"
        set(v) { prefs.edit().putString("theme", v).apply() }

    /** "internal", "downloads", "documents" or "pictures". */
    var startFolder: String
        get() = prefs.getString("start_folder", "internal")?.takeIf { it in STARTS } ?: "internal"
        set(v) { prefs.edit().putString("start_folder", v).apply() }

    /** The folder to open first; falls back to [fallback] (the storage root) if the chosen one does not exist. */
    fun startPath(fallback: String): String {
        val dir = when (startFolder) {
            "downloads" -> Environment.DIRECTORY_DOWNLOADS
            "documents" -> Environment.DIRECTORY_DOCUMENTS
            "pictures" -> Environment.DIRECTORY_PICTURES
            else -> null
        } ?: return fallback
        val f = File(Environment.getExternalStoragePublicDirectory(dir).path)
        return if (f.isDirectory && f.path.startsWith(fallback)) f.path else fallback
    }

    companion object {
        val LANGUAGES = setOf("system", "he", "en")
        val THEMES = setOf("system", "light", "dark")
        val STARTS = setOf("internal", "downloads", "documents", "pictures")

        /** A context whose language is the chosen one (Hebrew switches the layout to right-to-left by itself). */
        fun wrap(base: Context): Context {
            val lang = AppPrefs(base).language
            if (lang == "system") return base
            val locale = Locale.forLanguageTag(lang)
            Locale.setDefault(locale)
            val config = Configuration(base.resources.configuration).apply { setLocale(locale); setLayoutDirection(locale) }
            return base.createConfigurationContext(config)
        }
    }
}
