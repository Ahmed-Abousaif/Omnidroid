package com.omnidroid.lib.storage.local

import com.omnidroid.lib.library.scan.ByteArraySource
import com.omnidroid.lib.library.scan.CiaContent
import com.omnidroid.lib.library.scan.CiaFixtures
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.FileInputStream
import java.io.IOException

class CiaGameFilesTest {
    @get:Rule val temporary = TemporaryFolder()

    @Test
    fun contentZeroIsCopiedByteForByte() {
        val bytes = CiaFixtures.game()
        val cia = File(temporary.root, "Game.cia").apply { writeBytes(bytes) }
        val main = CiaContent.read(ByteArraySource(bytes))!!.mainContent!!
        val out = File(temporary.root, "Game.cxi")
        val progress = mutableListOf<Long>()

        val record = { copied: Long, _: Long -> progress += copied }
        FileInputStream(cia).use { stream ->
            CiaGameFiles.copyRange(stream.channel, main.offset!!, main.size, out, onProgress = record)
        }

        assertArrayEquals(CiaFixtures.ncch(), out.readBytes())
        assertEquals(main.size, progress.last())
    }

    @Test
    fun aTruncatedCiaFailsTheCopy() {
        val bytes = CiaFixtures.game()
        val main = CiaContent.read(ByteArraySource(bytes))!!.mainContent!!
        val cia = File(temporary.root, "Game.cia").apply { writeBytes(bytes.copyOf(main.offset!!.toInt() + 16)) }
        val failed =
            runCatching {
                val out = File(temporary.root, "x")
                FileInputStream(cia).use { CiaGameFiles.copyRange(it.channel, main.offset!!, main.size, out) }
            }.exceptionOrNull()
        assertTrue(failed is IOException)
    }

    @Test
    fun onlyCiaFilesAreHandled() {
        assertTrue(CiaGameFiles.isCia("Game.CIA"))
        assertFalse(CiaGameFiles.isCia("Game.cci"))
    }
}
