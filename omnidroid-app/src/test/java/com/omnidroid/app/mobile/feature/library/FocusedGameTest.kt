package com.omnidroid.app.mobile.feature.library

import androidx.compose.runtime.saveable.SaverScope
import org.junit.Assert.assertEquals
import org.junit.Test

class FocusedGameTest {
    /** The items' game ids, null for Continue or a game that hasn't loaded. */
    private fun FocusedGame.indexIn(vararg ids: Int?) = indexIn(ids.size) { ids[it] }

    @Test
    fun `starts at the first item`() {
        assertEquals(0, FocusedGame().indexIn(7, 8, 9))
        assertEquals(0, FocusedGame().indexIn())
    }

    @Test
    fun `follows the game when playing it moves it`() {
        val focused = FocusedGame().apply { set(index = 2, gameId = 9) }
        assertEquals(2, focused.indexIn(7, 8, 9))
        assertEquals(0, focused.indexIn(9, 7, 8))
        // Continue appeared in front of the games.
        assertEquals(1, focused.indexIn(null, 9, 7, 8))
    }

    @Test
    fun `stays in place when the game is gone`() {
        val focused = FocusedGame().apply { set(index = 2, gameId = 9) }
        assertEquals(2, focused.indexIn(6, 7, 8, 5))
        assertEquals(1, focused.indexIn(7, 8))
        assertEquals(0, focused.indexIn())
    }

    @Test
    fun `stays on Continue whatever game it shows`() {
        val focused = FocusedGame(index = 4, gameId = 9).apply { set(index = 0, gameId = null) }
        assertEquals(0, focused.indexIn(null, 7, 9))
    }

    @Test
    fun `survives being saved`() {
        val saved = with(FocusedGame.Saver) { SaverScope { true }.save(FocusedGame(index = 2, gameId = 9)) }
        val restored = FocusedGame.Saver.restore(saved!!)!!
        assertEquals(1, restored.indexIn(7, 9))
        assertEquals(2, restored.index)
    }
}
