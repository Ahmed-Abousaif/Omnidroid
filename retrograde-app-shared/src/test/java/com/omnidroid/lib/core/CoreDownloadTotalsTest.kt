package com.omnidroid.lib.core

import com.omnidroid.lib.library.CoreID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CoreDownloadTotalsTest {
    @Test
    fun addsUpEveryEmulatorAndReportsEachWholePercentOnce() {
        val totals = CoreDownloadTotals(mapOf(CoreID.MGBA to 300L, CoreID.SNES9X to 100L))
        assertEquals(400L, totals.totalBytes)
        assertTrue(totals.add(CoreDownloadProgress(CoreID.MGBA, 100L, 300L)))
        assertFalse("Same percent", totals.add(CoreDownloadProgress(CoreID.MGBA, 101L, 300L)))
        totals.add(CoreDownloadProgress(CoreID.MGBA, 300L, 300L))
        totals.add(CoreDownloadProgress(CoreID.SNES9X, 50L, 100L))
        assertEquals(350L, totals.downloadedBytes)
        assertEquals(87L, totals.percent)
    }

    @Test
    fun usesTheServerSizeForAnEmulatorNotInTheList() {
        val totals = CoreDownloadTotals(emptyMap())
        assertEquals(null, totals.percent)
        totals.add(CoreDownloadProgress(CoreID.FCEUMM, 10L, 40L))
        assertEquals(40L, totals.totalBytes)
        assertEquals(25L, totals.percent)
    }
}
