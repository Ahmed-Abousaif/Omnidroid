package com.omnidroid.lib.storage

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GamesFoldersTest {
    private fun add(
        folders: List<String>,
        added: String,
    ) = GamesFolders.merge(folders, added, GamesFolders::documentContains)

    @Test
    fun `folders on different storage are kept side by side`() {
        assertEquals(listOf("primary:Games", "1234-5678:Roms"), add(listOf("primary:Games"), "1234-5678:Roms"))
    }

    @Test
    fun `a folder inside another is not scanned twice`() {
        assertEquals(listOf("primary:Games"), add(listOf("primary:Games"), "primary:Games/gba"))
        assertEquals(listOf("primary:Games"), add(listOf("primary:Games/gba", "primary:Games/nes"), "primary:Games"))
        assertEquals(listOf("primary:"), add(listOf("primary:Games"), "primary:"))
    }

    @Test
    fun `similar names are different folders`() {
        assertFalse(GamesFolders.documentContains("primary:Games", "primary:Games 2"))
        assertTrue(GamesFolders.documentContains("primary:Games", "primary:Games/2"))
    }

    @Test
    fun `a folder stored by an earlier version is read`() {
        assertEquals(listOf("content://tree/a"), GamesFolders.parse("content://tree/a"))
        assertEquals(emptyList<String>(), GamesFolders.parse(null))
    }
}
