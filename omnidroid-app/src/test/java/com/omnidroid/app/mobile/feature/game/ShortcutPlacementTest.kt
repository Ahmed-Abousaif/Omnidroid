package com.omnidroid.app.mobile.feature.game

import com.omnidroid.app.mobile.feature.gamemenu.rewindMenuReason
import com.omnidroid.app.shared.game.rewind.RewindUnavailable
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ShortcutPlacementTest {
    private val all = OnScreenShortcut.entries

    @Test
    fun `rewind stays in the bar by default`() {
        assertEquals(RewindButtonPosition.TOP, RewindButtonPosition.fromPreference(""))
        assertEquals(
            ShortcutPlacement(all, rewindAtBottom = false),
            ShortcutPlacement.of(all, true, RewindButtonPosition.TOP),
        )
    }

    @Test
    fun `at the bottom it leaves the bar and is drawn once`() {
        assertEquals(RewindButtonPosition.BOTTOM, RewindButtonPosition.fromPreference("bottom"))
        assertEquals(
            ShortcutPlacement(all - OnScreenShortcut.REWIND, rewindAtBottom = true),
            ShortcutPlacement.of(all, true, RewindButtonPosition.BOTTOM),
        )
    }

    @Test
    fun `hiding the touch controls hides the bar but not a bottom rewind button`() {
        assertEquals(ShortcutPlacement(emptyList(), false), ShortcutPlacement.of(all, false, RewindButtonPosition.TOP))
        assertEquals(
            ShortcutPlacement(emptyList(), true),
            ShortcutPlacement.of(all, false, RewindButtonPosition.BOTTOM),
        )
    }

    @Test
    fun `a rewind button that is not pinned is not drawn`() {
        val pinned = listOf(OnScreenShortcut.SPEED)
        assertEquals(ShortcutPlacement(pinned, false), ShortcutPlacement.of(pinned, true, RewindButtonPosition.BOTTOM))
    }

    @Test
    fun `the menu explains why rewind is off`() {
        val slow = RewindUnavailable.TOO_SLOW
        assertEquals(RewindUnavailable.NOT_SUPPORTED, rewindMenuReason(false, false, true, null))
        assertEquals(RewindUnavailable.HARDCORE, rewindMenuReason(true, true, true, slow))
        assertEquals(slow, rewindMenuReason(true, false, true, slow))
        assertNull(rewindMenuReason(true, false, false, RewindUnavailable.TURNED_OFF))
        assertNull(rewindMenuReason(true, false, true, RewindUnavailable.TURNED_OFF))
    }
}
