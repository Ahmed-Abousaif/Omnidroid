package com.omnidroid.app.mobile.feature.settings.general

import android.content.res.Resources
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import com.omnidroid.R
import com.omnidroid.app.mobile.shared.compose.ui.findComponentActivity
import com.omnidroid.app.utils.android.settings.OmnidroidSettingsList
import com.omnidroid.lib.android.AppLanguage
import java.text.Collator
import java.util.Locale

/** Every language with a values folder, as language tags. */
internal val APP_LANGUAGES =
    listOf(
        "en", "af", "ar", "ca", "cs", "da", "de", "el", "es", "fi", "fr", "he", "hu", "id", "it", "ja", "ko",
        "nl", "no", "pl", "pt-BR", "pt-PT", "ro", "ru", "sr", "sv", "tr", "uk", "vi", "zh-CN", "zh-TW",
    )

/** Starts on the phone's language, which the app uses until another one is picked here. */
@Composable
internal fun AppLanguageSetting() {
    val context = LocalContext.current
    val selected = remember(context) { AppLanguage.selected(context) ?: phoneLanguage() }
    // Each language is named in itself, so it can be found from a language the user can't read.
    val languages =
        remember {
            APP_LANGUAGES
                .map { it to languageName(it) }
                .sortedWith(compareBy(Collator.getInstance(Locale.ENGLISH)) { it.second })
        }
    OmnidroidSettingsList(
        titleRes = R.string.settings_title_language,
        items = languages.map { it.second },
        selectedIndex = languages.indexOfFirst { it.first == selected },
        onSelectionChange = { index ->
            if (AppLanguage.select(context, languages[index].first)) context.findComponentActivity()?.recreate()
        },
    )
}

/** The phone's language if Omnidroid has it, or else English, which is what Android falls back to. */
internal fun phoneLanguage(phone: Locale = Resources.getSystem().configuration.locales[0]): String {
    val sameLanguage = APP_LANGUAGES.filter { Locale.forLanguageTag(it).language == phone.language }
    return sameLanguage.firstOrNull { Locale.forLanguageTag(it).country == phone.country }
        ?: sameLanguage.firstOrNull()
        ?: "en"
}

private fun languageName(tag: String): String {
    val locale = Locale.forLanguageTag(tag)
    return locale.getDisplayName(locale).replaceFirstChar { it.titlecase(locale) }
}
