package com.omnidroid.app.mobile.feature.library

import com.omnidroid.lib.library.MetaSystemID
import com.omnidroid.lib.library.db.dao.SystemCount
import org.junit.Assert.assertEquals
import org.junit.Test

class LibraryFilterRulesTest {
    private val snes = LibraryFilter.System(MetaSystemID.SNES)
    private val nes = LibraryFilter.System(MetaSystemID.NES)
    private val dock = listOf(MetaSystemID.NES, MetaSystemID.SNES)

    @Test
    fun r1StepsFromAllThroughTheConsoles() {
        assertEquals(nes, cycledFilter(LibraryFilter.All, dock, 1))
        assertEquals(snes, cycledFilter(nes, dock, 1))
    }

    @Test
    fun l1StepsBackToFavorites() {
        assertEquals(LibraryFilter.Favorites, cycledFilter(LibraryFilter.All, dock, -1))
    }

    @Test
    fun cyclingWrapsAtBothEnds() {
        assertEquals(LibraryFilter.Favorites, cycledFilter(snes, dock, 1))
        assertEquals(snes, cycledFilter(LibraryFilter.Favorites, dock, -1))
    }

    @Test
    fun aConsoleMissingFromTheDockStepsFromAll() {
        val gone = LibraryFilter.System(MetaSystemID.GBA)
        assertEquals(nes, cycledFilter(gone, dock, 1))
    }

    private fun dockOf(
        registered: Set<MetaSystemID> = emptySet(),
        counts: List<SystemCount> = emptyList(),
        startup: LibraryFilter = LibraryFilter.All,
    ) = dockSystems(registered, counts, startup) { it.name }

    @Test
    fun consolesWithGamesAreInTheDock() {
        assertEquals(listOf(MetaSystemID.SNES), dockOf(counts = listOf(SystemCount("snes", 3), SystemCount("nes", 0))))
    }

    @Test
    fun addedAndStartupConsolesShowWithoutGames() {
        assertEquals(
            listOf(MetaSystemID.GBA, MetaSystemID.NES),
            dockOf(registered = setOf(MetaSystemID.NES), startup = LibraryFilter.System(MetaSystemID.GBA)),
        )
    }

    @Test
    fun eachConsoleShowsOnceSortedByTitle() {
        val result =
            dockOf(
                registered = setOf(MetaSystemID.SNES),
                counts = listOf(SystemCount("snes", 2), SystemCount("nes", 1)),
                startup = snes,
            )
        assertEquals(listOf(MetaSystemID.NES, MetaSystemID.SNES), result)
    }

    @Test
    fun unknownSystemsInTheDatabaseAreSkipped() {
        assertEquals(emptyList<MetaSystemID>(), dockOf(counts = listOf(SystemCount("not-a-system", 4))))
    }

    @Test
    fun changingTheStartupViewWhileOnItGoesToAll() {
        assertEquals(LibraryFilter.All, filterAfterStartupChange(snes, previousStartup = snes, startup = nes))
    }

    @Test
    fun changingTheStartupViewElsewhereKeepsTheView() {
        assertEquals(nes, filterAfterStartupChange(nes, previousStartup = snes, startup = LibraryFilter.Favorites))
        assertEquals(snes, filterAfterStartupChange(snes, previousStartup = snes, startup = snes))
    }
}
