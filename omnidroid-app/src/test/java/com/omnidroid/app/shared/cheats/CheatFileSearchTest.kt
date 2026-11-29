package com.omnidroid.app.shared.cheats

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CheatFileSearchTest {
    @Test fun fullTitleKeepsItsRegionAndDoesNotMixInOtherVersions() {
        val files = listOf("Example Game (Europe).cht", "Example Game (USA).cht", "Example Game (USA) (Game Genie).cht")
        assertEquals(listOf("Example Game (USA).cht", "Example Game (USA) (Game Genie).cht"),
            CheatsDownloader.matchFiles(files, "Example Game (USA)"))
    }

    @Test fun missingFullTitleRetriesWithoutAllParenthesesAndTheirContents() {
        assertEquals(listOf("Example Game (Europe).cht"),
            CheatsDownloader.matchFiles(listOf("Example Game (Europe).cht"), "Example Game (USA) (Rev 2)"))
    }

    @Test fun fallbackRemovesNestedParenthesesToo() {
        assertEquals(listOf("Example Game.cht"),
            CheatsDownloader.matchFiles(listOf("Example Game.cht"), "Example Game (USA (Rev 2))"))
    }

    @Test fun neitherSearchMatchingReturnsNoCheats() {
        assertTrue(CheatsDownloader.matchFiles(listOf("Another Game.cht"), "Example Game (USA)").isEmpty())
    }

    @Test fun emptyPlainNameDoesNotMatchTheWholeDatabase() {
        assertTrue(CheatsDownloader.matchFiles(listOf("Example Game.cht", "notes.txt"), "(USA)").isEmpty())
    }
}
