package com.omnidroid.app.mobile.feature.main

import android.content.Intent
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LauncherReentryTest {
    @Test
    fun onlyAPlainLauncherOrTvLauncherStartCounts() {
        assertTrue(LauncherReentry.isPlainLauncherStart(Intent.ACTION_MAIN, setOf(Intent.CATEGORY_LAUNCHER)))
        assertTrue(LauncherReentry.isPlainLauncherStart(Intent.ACTION_MAIN, setOf(Intent.CATEGORY_LEANBACK_LAUNCHER)))
        assertFalse(LauncherReentry.isPlainLauncherStart(Intent.ACTION_VIEW, setOf(Intent.CATEGORY_LAUNCHER)))
        assertFalse(LauncherReentry.isPlainLauncherStart(Intent.ACTION_MAIN, null))
        assertFalse(LauncherReentry.isPlainLauncherStart(null, null))
    }
}
