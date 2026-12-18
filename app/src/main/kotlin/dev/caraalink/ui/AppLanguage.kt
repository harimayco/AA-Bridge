package dev.caraalink.ui

import android.content.Context
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import dev.caraalink.settings.AppSettings

/**
 * The app's language: follow the phone, or force English / Indonesian.
 *
 * Applied through AppCompatDelegate so the choice works on every Android version this app runs on
 * (the system's per-app language setting starts at Android 13); the stored tag in [AppSettings] is
 * the source of truth and is re-applied at every process start. Changing it recreates the open
 * activity, which is how the new strings arrive.
 */
object AppLanguage {
    const val SYSTEM = "system"
    const val ENGLISH = "en"
    const val INDONESIAN = "in"

    /** Applies the stored choice. Called from the Application on start and right after a change. */
    fun apply(context: Context) {
        val tag = AppSettings.appLanguage(context)
        val locales = when (tag) {
            ENGLISH, INDONESIAN -> LocaleListCompat.forLanguageTags(tag)
            else -> LocaleListCompat.getEmptyLocaleList()
        }
        // A language preference must never be able to take the app down.
        runCatching { AppCompatDelegate.setApplicationLocales(locales) }
    }

    /** Stores the choice and applies it immediately; the current activity is recreated for us. */
    fun set(context: Context, tag: String) {
        AppSettings.setAppLanguage(context, tag)
        apply(context)
    }

    /** "EN" or "ID" for the top-bar chip: the forced language, or the phone's own. */
    fun code(context: Context): String {
        val tag = AppSettings.appLanguage(context)
        val language = when (tag) {
            ENGLISH -> "en"
            INDONESIAN -> "in"
            else -> context.resources.configuration.locales[0].language
        }
        return if (language.startsWith("in") || language.startsWith("id")) "ID" else "EN"
    }

    /** The choice itself, for the Settings row and the picker dialog. */
    fun current(context: Context): String = AppSettings.appLanguage(context)
}
