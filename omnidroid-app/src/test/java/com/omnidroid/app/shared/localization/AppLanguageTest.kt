package com.omnidroid.app.shared.localization

import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import android.view.View
import com.omnidroid.app.mobile.feature.settings.general.APP_LANGUAGES
import com.omnidroid.app.mobile.feature.settings.general.phoneLanguage
import com.omnidroid.lib.android.AppLanguage
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File
import java.util.Locale

/** Runs as Android 9, which has no per-app language of its own. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = AppLanguageTest.LanguageApplication::class, manifest = Config.NONE)
class AppLanguageTest {
    private val application get() = RuntimeEnvironment.getApplication()

    @After
    fun followPhoneAgain() {
        AppLanguage.select(application, null)
    }

    @Test
    fun followsThePhoneByDefault() {
        assertEquals(null, AppLanguage.selected(application))
        assertEquals("en", language(Robolectric.buildActivity(LanguageActivity::class.java).get()))
    }

    @Test
    fun chosenLanguageReachesActivitiesServicesAndApplication() {
        assertTrue(AppLanguage.select(application, "ar"))
        assertFalse(AppLanguage.select(application, "ar"))

        val activity = Robolectric.buildActivity(LanguageActivity::class.java).get()
        assertEquals("ar", language(activity))
        assertEquals(View.LAYOUT_DIRECTION_RTL, activity.resources.configuration.layoutDirection)
        assertEquals("ar", language(AppLanguage.wrap(application.baseContext)))
        assertEquals("ar", language(application))
        assertEquals("ar", Locale.getDefault().language)
    }

    @Test
    fun onlyTheLanguageIsOverridden() {
        val phone = application.baseContext.resources.configuration
        AppLanguage.select(application, "ar")
        val activity = Robolectric.buildActivity(LanguageActivity::class.java).get()
        val app = activity.resources.configuration
        assertEquals(phone.fontScale, app.fontScale)
        assertEquals(phone.densityDpi, app.densityDpi)
        assertEquals(phone.orientation, app.orientation)
        assertEquals(phone.uiMode, app.uiMode)
    }

    @Test
    fun choosingThePhoneLanguageRestoresIt() {
        AppLanguage.select(application, "ar")
        AppLanguage.select(application, "fr")
        assertEquals("fr", language(application))
        AppLanguage.select(application, null)
        assertEquals("en", language(application))
        assertEquals("en", Locale.getDefault().language)
    }

    @Test
    fun pickerStartsOnThePhoneLanguageOrEnglish() {
        fun startsOn(phone: String) = phoneLanguage(Locale.forLanguageTag(phone))
        assertEquals("ar", startsOn("ar-EG"))
        assertEquals("pt-BR", startsOn("pt-BR"))
        assertEquals("pt-PT", startsOn("pt-PT"))
        assertEquals("he", startsOn("he-IL"))
        assertEquals("en", startsOn("sw-KE"))
    }

    @Test
    fun everyTranslationCanBeChosen() {
        val folders =
            File("src/main/res")
                .list()
                .orEmpty()
                .mapNotNull { FOLDER.matchEntire(it)?.groupValues }
                .map { (_, language, region) -> Locale.forLanguageTag(language) to region }
        val chosen = APP_LANGUAGES.map(Locale::forLanguageTag)
        val missing =
            folders.filter { (folder, region) ->
                chosen.none { it.language == folder.language && (it.country.isEmpty() || it.country == region) }
            }
        assertEquals(emptyList<Any>(), missing)
        assertEquals(folders.size, APP_LANGUAGES.size)
    }

    private fun language(context: Context): String {
        val configuration = context.resources.configuration
        return configuration.locales[0].language
    }

    class LanguageActivity : Activity() {
        override fun attachBaseContext(newBase: Context) {
            super.attachBaseContext(newBase)
            AppLanguage.attachTo(this)
        }
    }

    class LanguageApplication : Application() {
        override fun getResources(): Resources = AppLanguage.applicationResources(baseContext, super.getResources())

        override fun onConfigurationChanged(newConfig: Configuration) {
            super.onConfigurationChanged(newConfig)
            AppLanguage.onConfigurationChanged()
        }
    }

    private companion object {
        val FOLDER = Regex("values-([a-z]{2})(?:-r([A-Z]{2}))?")
    }
}
