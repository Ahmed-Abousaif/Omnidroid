package com.omnidroid.app.mobile.feature.main

import android.app.ActivityManager
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
class LauncherReentryTaskIdTest {
    @Test
    @Config(sdk = [28])
    fun readsThePersistentIdBeforeApi29() {
        @Suppress("DEPRECATION")
        val info = ActivityManager.RecentTaskInfo().apply { persistentId = 7 }
        assertEquals(7, LauncherReentry.taskIdOf(info))
    }

    @Test
    @Config(sdk = [29])
    fun readsTheTaskIdFromApi29() {
        val info = ActivityManager.RecentTaskInfo().apply { taskId = 9 }
        assertEquals(9, LauncherReentry.taskIdOf(info))
    }
}
