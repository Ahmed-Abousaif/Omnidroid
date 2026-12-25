package com.omnidroid.lib.storage.cache

import com.omnidroid.lib.storage.cache.CacheCleaner.GameCopy
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

class CacheCleanerTest {
    private val old = GameCopy(File("old.iso"), size = 50, lastPlayed = 1_000)
    private val recent = GameCopy(File("recent.iso"), size = 50, lastPlayed = 100_000)
    private val lastCue = GameCopy(File("last.cue"), size = 1, lastPlayed = 200_000)
    private val lastBin = GameCopy(File("last.bin"), size = 400, lastPlayed = 199_000)

    @Test
    fun lastGamePlayedStaysEvenWhenItIsLargerThanTheLimit() {
        assertEquals(emptyList<GameCopy>(), CacheCleaner.evictionsForLimit(listOf(lastBin, lastCue), limit = 10))
        assertEquals(
            listOf(old, recent),
            CacheCleaner.evictionsForLimit(listOf(lastBin, recent, lastCue, old), limit = 10),
        )
    }

    @Test
    fun leastRecentlyPlayedGamesGoFirstAndOnlyAsNeeded() {
        val all = listOf(recent, lastBin, lastCue, old)
        assertEquals(listOf(old), CacheCleaner.evictionsForLimit(all, limit = 460))
        assertEquals(emptyList<GameCopy>(), CacheCleaner.evictionsForLimit(all, limit = 1_000))
        assertEquals(listOf(old, recent), CacheCleaner.evictionsToFree(listOf(recent, old), bytes = 60))
    }

    @Test
    fun biosGoesAfterTheGameThatUsedIt() {
        val bios = GameCopy(File("neogeo.zip"), size = 5, lastPlayed = 1_000)
        val game = GameCopy(File("mslug.zip"), size = 50, lastPlayed = 1_000)
        assertEquals(listOf(game), CacheCleaner.evictionsToFree(listOf(bios, game), bytes = 10))
        assertEquals(listOf(game, bios), CacheCleaner.evictionsToFree(listOf(bios, game), bytes = 51))
    }
}
