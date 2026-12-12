package com.omnidroid.app.shared.game

import android.app.ApplicationExitInfo
import androidx.test.core.app.ApplicationProvider
import com.omnidroid.app.shared.gamecrash.GameExit
import com.omnidroid.app.shared.gamecrash.GameFailure
import com.omnidroid.app.shared.gamecrash.GameSessionMarker
import com.omnidroid.lib.library.db.entity.Game
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [34])
class GameCrashTest {
    private val context = ApplicationProvider.getApplicationContext<android.app.Application>()
    private val game =
        Game(
            id = 7,
            fileName = "a.gba",
            fileUri = "file:///a.gba",
            title = "A",
            systemId = "gba",
            developer = null,
            coverFrontUrl = null,
            lastIndexedAt = 0L,
        )

    @Test
    fun `an interrupted session is reported once`() {
        GameSessionMarker.write(context, game, loadSave = true, startedAt = 42L)

        val session = GameSessionMarker.take(context)!!

        assertEquals(game, session.game)
        assertEquals(42L, session.startedAt)
        assertTrue(session.loadSave)
        assertNull(GameSessionMarker.take(context))
    }

    @Test
    fun `a restored autosave is remembered`() {
        GameSessionMarker.write(context, game, loadSave = true, startedAt = 42L)
        GameSessionMarker.markAutosaveLoaded(context)
        assertTrue(GameSessionMarker.take(context)!!.autosaveLoaded)
    }

    @Test
    fun `an orderly exit leaves nothing to report`() {
        GameSessionMarker.write(context, game, loadSave = true, startedAt = 42L)
        GameSessionMarker.clear(context)
        assertNull(GameSessionMarker.take(context))
    }

    @Test
    fun `exit reasons separate crashes from closing the app`() {
        assertEquals(GameExit.Kind.CRASHED, GameExit.kindOf(ApplicationExitInfo.REASON_CRASH_NATIVE, 11))
        assertEquals(GameExit.Kind.CRASHED, GameExit.kindOf(ApplicationExitInfo.REASON_SIGNALED, 9))
        assertEquals(GameExit.Kind.OUT_OF_MEMORY, GameExit.kindOf(ApplicationExitInfo.REASON_LOW_MEMORY, 0))
        assertEquals(GameExit.Kind.FROZEN, GameExit.kindOf(ApplicationExitInfo.REASON_ANR, 0))
        assertEquals(GameExit.Kind.CLOSED, GameExit.kindOf(ApplicationExitInfo.REASON_USER_REQUESTED, 0))
        assertEquals(GameExit.Kind.CLOSED, GameExit.kindOf(ApplicationExitInfo.REASON_EXIT_SELF, 0))
        assertEquals(GameExit.Kind.CRASHED, GameExit.kindOf(ApplicationExitInfo.REASON_EXIT_SELF, 1))
    }

    @Test
    fun `skipping the autosave is offered only when one was loaded into a crash`() {
        val crash = GameFailure(GameFailure.Kind.CRASHED, game, loadSave = true, autosaveLoaded = true)
        assertTrue(crash.canSkipAutosave)
        assertFalse(crash.copy(autosaveLoaded = false).canSkipAutosave)
        assertFalse(crash.copy(game = game.copy(id = 0)).canSkipAutosave)
        assertFalse(crash.copy(kind = GameFailure.Kind.OUT_OF_MEMORY).canSkipAutosave)
    }
}
