package com.omnidroid.app.shared.displays

import android.app.Application
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class, manifest = Config.NONE)
class GameDashboardStateTest {
    private val full =
        GameDashboardState(
            playing = true,
            fps = 59.9,
            frameTimeMs = 16.7,
            refreshRate = 120f,
            statesSupported = true,
            speedSupported = true,
            speed = 2f,
            soundOn = false,
            rewindSupported = true,
            rewindOn = true,
        )

    @Test fun survivesTheTripBetweenProcesses() {
        assertEquals(full, GameDashboardState.fromBundle(full.toBundle()))
        assertEquals(GameDashboardState(), GameDashboardState.fromBundle(GameDashboardState().toBundle()))
    }

    @Test fun displayStateCarriesTheGame() {
        val state = SecondaryDisplayState(SecondaryDisplayMode.DASHBOARD, 1.5f, "Game", full)
        assertEquals(state, DisplayProtocol.decodeContent(DisplayProtocol.encodeContent(state)))
        val empty = SecondaryDisplayState()
        assertEquals(empty, DisplayProtocol.decodeContent(DisplayProtocol.encodeContent(empty)))
    }

    @Test fun aPausedGameOnlyTakesTheMenuAndQuitting() {
        val accepted = GameCommand.entries.filter(full.copy(playing = false)::accepts)
        assertEquals(listOf(GameCommand.MENU, GameCommand.QUIT), accepted)
        assertTrue(GameCommand.entries.all(full::accepts))
    }

    @Test fun unsupportedFeaturesAreRefused() {
        val state = full.copy(statesSupported = false, speedSupported = false, rewindSupported = false)
        assertFalse(state.accepts(GameCommand.QUICK_SAVE))
        assertFalse(state.accepts(GameCommand.QUICK_LOAD))
        assertFalse(state.accepts(GameCommand.SPEED))
        assertFalse(state.accepts(GameCommand.REWIND))
    }
}
