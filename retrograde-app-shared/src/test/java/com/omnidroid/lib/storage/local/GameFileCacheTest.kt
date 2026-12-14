package com.omnidroid.lib.storage.local

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException
import java.io.InputStream

class GameFileCacheTest {
    @get:Rule val temporary = TemporaryFolder()
    private val now = 1_700_000_000_000L

    private fun copyOf(
        size: Int,
        playedAt: Long = now - 10_000,
    ) = File(temporary.root, "game.iso").apply {
        writeBytes(ByteArray(size))
        setLastModified(playedAt)
    }

    @Test
    fun leftoverFromAnInterruptedCopyIsNotUsed() {
        assertFalse(GameFileCache.isUsable(copyOf(40), sourceSize = 100, sourceModified = 0, now = now))
        assertTrue(GameFileCache.isUsable(copyOf(100), sourceSize = 100, sourceModified = 0, now = now))
        assertFalse(GameFileCache.isUsable(copyOf(0), sourceSize = 0, sourceModified = 0, now = now))
    }

    @Test
    fun copyIsRenewedWhenItsSourceChangedSinceItWasPlayed() {
        assertFalse(GameFileCache.isUsable(copyOf(100), 100, sourceModified = now - 5_000, now = now))
        assertTrue(GameFileCache.isUsable(copyOf(100), 100, sourceModified = now - 20_000, now = now))
        assertTrue("A date in the future is ignored", GameFileCache.isUsable(copyOf(100), 100, now + 60_000, now))
    }

    @Test
    fun completeCopyReportsProgressAndLeavesNoTemporaryFile() {
        val destination = File(temporary.root, "psp/game.iso")
        val content = ByteArray(600_000) { it.toByte() }
        val progress = mutableListOf<Long>()

        GameFileCache.copy(content.inputStream(), destination, content.size.toLong()) { progress += it }

        assertArrayEquals(content, destination.readBytes())
        assertEquals(600_000L, progress.last())
        assertEquals(listOf("game.iso"), destination.parentFile!!.list()!!.toList())
    }

    @Test
    fun failedCopyLeavesNothingBehind() {
        val destination = File(temporary.root, "psp/game.iso")
        val breaksHalfway =
            object : InputStream() {
                private var read = 0

                override fun read(): Int = if (read++ < 1_000) 1 else throw IOException("card removed")
            }

        val failed = runCatching { GameFileCache.copy(breaksHalfway, destination, 2_000) }
        val short = runCatching { GameFileCache.copy(ByteArray(10).inputStream(), destination, 2_000) }

        assertTrue(failed.isFailure && short.isFailure)
        assertEquals(0, destination.parentFile!!.list()!!.size)
    }

    @Test
    fun documentIdsMapToTheirStoragePath() {
        val primary = File("/storage/emulated/0")
        assertEquals(File(primary, "ROMs/a.iso"), DirectGameFiles.pathFor("primary:ROMs/a.iso", primary))
        assertEquals(File("/storage/1A2B-3C4D/a.iso"), DirectGameFiles.pathFor("1A2B-3C4D:a.iso", primary))
        assertNull(DirectGameFiles.pathFor("primary:../../data/a.iso", primary))
        assertNull(DirectGameFiles.pathFor("msf:1234".substringBefore(':'), primary))
    }
}
