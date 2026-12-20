package com.omnidroid.lib.android

import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import android.os.LocaleList
import android.view.ContextThemeWrapper
import java.io.File
import java.util.Locale

/**
 * The language chosen in Omnidroid's settings, or null to follow the phone.
 *
 * Android only has a per-app language from version 13, so Omnidroid applies its own the same way on
 * every version: each activity, service and the application itself read their text through it.
 */
object AppLanguage {
    @Volatile
    private var tag: String? = null

    @Volatile
    private var localized: Localized? = null

    /** The language tag chosen in settings, such as "ar", or null when following the phone. */
    fun selected(context: Context): String? {
        // A small file rather than a preference: the game process must see a change made in the main one,
        // and this is read before the application is ready for shared preferences.
        val stored =
            runCatching { file(context).readText().trim() }
                .getOrNull()
                ?.takeIf { it.isNotEmpty() }
        if (stored != tag) {
            tag = stored
            applyDefaultLocale()
        }
        return stored
    }

    /** Returns whether the choice changed. Activities on screen pick it up when they are recreated. */
    fun select(
        context: Context,
        languageTag: String?,
    ): Boolean {
        if (selected(context) == languageTag) return false
        if (languageTag == null) file(context).delete() else file(context).writeText(languageTag)
        selected(context)
        return true
    }

    /** Call from an activity's attachBaseContext, after super. */
    fun attachTo(activity: ContextThemeWrapper) {
        val language = selected(activity.baseContext) ?: return
        activity.applyOverrideConfiguration(configuration(language))
    }

    /** [context] in the chosen language, keeping its theme. For services and secondary windows. */
    fun wrap(context: Context): Context {
        val language = selected(context) ?: return context
        return ContextThemeWrapper(context, 0).apply { applyOverrideConfiguration(configuration(language)) }
    }

    /** The application outlives a language change, so its resources are looked up on each use. */
    fun applicationResources(
        base: Context,
        original: Resources,
    ): Resources {
        val language = tag ?: return original
        localized?.takeIf { it.tag == language }?.let { return it.context.resources }
        val context = base.createConfigurationContext(configuration(language))
        localized = Localized(language, context)
        return context.resources
    }

    /** Android resets the default locale to the phone's when the phone's configuration changes. */
    fun onConfigurationChanged() {
        if (tag != null) applyDefaultLocale()
    }

    private fun applyDefaultLocale() {
        val locales = tag?.let { LocaleList(Locale.forLanguageTag(it)) } ?: Resources.getSystem().configuration.locales
        LocaleList.setDefault(locales)
    }

    /** Overrides the language and its direction only; everything else still follows the device. */
    private fun configuration(language: String) =
        Configuration().apply {
            fontScale = 0f
            setLocales(LocaleList(Locale.forLanguageTag(language)))
        }

    private fun file(context: Context) = File(context.filesDir, "app_language")

    private class Localized(
        val tag: String,
        val context: Context,
    )
}
