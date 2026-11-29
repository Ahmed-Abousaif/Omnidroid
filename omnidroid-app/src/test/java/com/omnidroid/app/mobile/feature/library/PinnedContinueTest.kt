package com.omnidroid.app.mobile.feature.library

import com.omnidroid.lib.library.MetaSystemID
import com.omnidroid.lib.library.db.entity.Game
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PinnedContinueTest {
    private val lastPlayed =
        Game(
            id = 7,
            fileName = "golf.iso",
            fileUri = "file:///golf.iso",
            title = "Hot Shots Golf",
            systemId = "psp",
            developer = null,
            coverFrontUrl = null,
            lastIndexedAt = 0,
            lastPlayedAt = 1,
        )

    @Test
    fun allGamesWithoutSearchPinTheLastPlayedGame() {
        assertEquals(7, pinnedContinueGameId(LibraryFilter.All, "", lastPlayed))
        assertEquals(7, pinnedContinueGameId(LibraryFilter.All, "  ", lastPlayed))
    }

    @Test
    fun searchesAndConsoleViewsKeepTheGameInItsPlace() {
        assertNull(pinnedContinueGameId(LibraryFilter.All, "golf", lastPlayed))
        assertNull(pinnedContinueGameId(LibraryFilter.System(MetaSystemID.PSP), "", lastPlayed))
        assertNull(pinnedContinueGameId(LibraryFilter.Favorites, "", lastPlayed))
    }

    @Test
    fun nothingIsPinnedBeforeAnyGameIsPlayed() {
        assertNull(pinnedContinueGameId(LibraryFilter.All, "", null))
    }
}
