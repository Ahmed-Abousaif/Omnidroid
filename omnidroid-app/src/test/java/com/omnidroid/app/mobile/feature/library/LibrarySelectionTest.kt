package com.omnidroid.app.mobile.feature.library

import com.omnidroid.lib.library.db.entity.Game
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LibrarySelectionTest {
    private fun game(id: Int) =
        Game(
            id = id,
            fileName = "$id.bin",
            fileUri = "file:///$id.bin",
            title = "Game $id",
            systemId = "nes",
            developer = null,
            coverFrontUrl = null,
            lastIndexedAt = 0,
        )

    private val selection = LibrarySelection()

    @Test fun startsAtTheFirstGameAndFollowsChoices() {
        assertNull(selection.game)
        selection.onListShown("all", game(1))
        assertEquals(1, selection.game?.id)
        selection.choose(game(5))
        assertEquals(5, selection.game?.id)
    }

    @Test fun theSameListKeepsTheChoiceAndAnotherStartsOver() {
        selection.onListShown("all", game(1))
        selection.choose(game(5))
        selection.onListShown("all", game(2))
        assertEquals(5, selection.game?.id)
        selection.onListShown("nes", game(3))
        assertEquals(3, selection.game?.id)
    }

    @Test fun aRemovedGameIsNoLongerSelected() {
        selection.onListShown("all", game(1))
        selection.choose(game(5))
        selection.forget(game(5))
        assertEquals(1, selection.game?.id)
        selection.forget(game(1))
        assertNull(selection.game)
    }
}
