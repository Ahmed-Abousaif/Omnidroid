package com.omnidroid.lib.library.scan

import com.omnidroid.lib.library.db.entity.ChdFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ChdFamilyTest {
    private val parent = chd("Macross (Japan)", "a")
    private val english = chd("Macross (English v3)", "b", parent = "a")
    private val undub = chd("Macross (English v3, Fix)", "c", parent = "b")
    private val orphan = chd("Other (English)", "d", parent = "missing")

    @Test
    fun `children of children belong to the same disc`() {
        val family = ChdFamily(listOf(undub, orphan, english, parent, chd("Broken", "")))

        assertEquals(listOf(english, undub), family.childrenOf(parent.fileUri))
        assertEquals(emptyList<ChdFile>(), family.childrenOf(undub.fileUri))
        assertEquals(listOf(undub, english, parent), family.chainOf(undub))
        assertNull(family.chainOf(orphan))
    }

    @Test
    fun `a disc is replaced only while a child is enabled`() {
        assertNull(ChdFamily(listOf(parent, english)).enabledChain(parent.fileUri))
        val enabled = english.copy(isEnabled = true)
        assertEquals(listOf(enabled, parent), ChdFamily(listOf(parent, enabled, undub)).enabledChain(parent.fileUri))
    }

    @Test
    fun `files that name each other as parent end the search`() {
        val one = chd("One", "a", parent = "b")
        val two = chd("Two", "b", parent = "a")
        val family = ChdFamily(listOf(one, two))
        assertNull(family.chainOf(one))
        assertEquals(listOf(two), family.childrenOf(one.fileUri))
    }

    private fun chd(
        name: String,
        sha1: String,
        parent: String? = null,
    ) = ChdFile("content://chd/$name", "$name.chd", sha1, parent, 1L, 1L, lastIndexedAt = 1L)
}
