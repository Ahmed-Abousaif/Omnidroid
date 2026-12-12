package com.omnidroid.app.shared.savesync

import android.app.Application
import android.content.Context
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class, manifest = Config.NONE)
class CloudSyncDefaultsTest {
    private val preferences = RuntimeEnvironment.getApplication().getSharedPreferences("cloud", Context.MODE_PRIVATE)
    private val saves = "save_sync_enable"
    private val auto = "save_sync_auto"

    @Test
    fun connectingTurnsSyncingOnOnce() {
        assertTrue(CloudSyncDefaults.applyAfterConnecting(preferences, listOf(saves, auto)))
        assertTrue(preferences.getBoolean(saves, false) && preferences.getBoolean(auto, false))
        assertFalse(CloudSyncDefaults.applyAfterConnecting(preferences, listOf(saves, auto)))
    }

    @Test
    fun aChoiceThePlayerMadeIsKept() {
        preferences.edit().putBoolean(saves, false).commit()
        CloudSyncDefaults.applyAfterConnecting(preferences, listOf(saves, auto))
        assertFalse(preferences.getBoolean(saves, true))
    }
}
