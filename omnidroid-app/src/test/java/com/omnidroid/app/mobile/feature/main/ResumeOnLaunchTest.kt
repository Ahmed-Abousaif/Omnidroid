package com.omnidroid.app.mobile.feature.main

import android.content.Intent
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ResumeOnLaunchTest {
    private val launcher = setOf(Intent.CATEGORY_LAUNCHER)
    private val launcherFlags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED

    @Test
    fun openingFromALauncherCounts() {
        assertTrue(isLauncherOpen(true, Intent.ACTION_MAIN, launcher, launcherFlags))
        assertTrue(isLauncherOpen(true, Intent.ACTION_MAIN, setOf(Intent.CATEGORY_LEANBACK_LAUNCHER), 0))
    }

    @Test
    fun recreationsAndRecentsRestoresDoNot() {
        assertFalse(isLauncherOpen(false, Intent.ACTION_MAIN, launcher, launcherFlags))
        val fromRecents = launcherFlags or Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY
        assertFalse(isLauncherOpen(true, Intent.ACTION_MAIN, launcher, fromRecents))
    }

    @Test
    fun otherIntentsDoNot() {
        assertFalse(isLauncherOpen(true, Intent.ACTION_VIEW, launcher, 0))
        assertFalse(isLauncherOpen(true, Intent.ACTION_MAIN, null, 0))
        assertFalse(isLauncherOpen(true, null, null, 0))
    }
}
