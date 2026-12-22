package com.omnidroid.app.shared.savesync

import android.content.Context
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [28])
class SettingsBackupTest {
    private fun preferences(name: String) =
        RuntimeEnvironment.getApplication().getSharedPreferences(name, Context.MODE_PRIVATE)

    @Test
    fun `logins and folders are never written`() {
        val preferences = preferences("secret")
        preferences
            .edit()
            .putString("ra_encrypted_credentials_v1", "token")
            .putString("ra_username_hint", "me")
            .putString("custom_saves_folder", "content://x")
            .putBoolean("hd_mode", true)
            .commit()

        assertEquals(listOf("hd_mode"), SettingsBackup.write(preferences).keys().asSequence().toList())
    }

    @Test
    fun `the gamepad look is backed up`() {
        val names = listOf("gamepad_color", "gamepad_shape", "gamepad_dpad_look")
        assertEquals(names, names.filter(SettingsBackup::isIncluded))
    }

    @Test
    fun `settings return with their types, except those changed here`() {
        val source = preferences("source")
        source
            .edit()
            .putBoolean("hd_mode", true)
            .putInt("hd_mode_quality", 2)
            .putFloat("game_screen_x", 1.5f)
            .putString("app_theme", "light")
            .putString("rewind_button_position", "bottom")
            .putString("cv_gba_option", "on")
            .commit()
        val target = preferences("target")
        target.edit().putString("app_theme", "dark").commit()

        SettingsBackup.read(target, SettingsBackup.write(source))

        assertTrue(target.getBoolean("hd_mode", false))
        assertEquals(2, target.getInt("hd_mode_quality", 0))
        assertEquals(1.5f, target.getFloat("game_screen_x", 0f))
        assertEquals("on", target.getString("cv_gba_option", null))
        assertEquals("bottom", target.getString("rewind_button_position", null))
        assertEquals("dark", target.getString("app_theme", null))
        assertFalse(SettingsBackup.isIncluded("external_folder"))
    }
}
