package com.omnidroid.touchinput.radial.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BoundedLruCacheTest {
    @Test
    fun `size never exceeds the bound while many distinct keys arrive`() {
        val cache = BoundedLruCache<Int, String>(maxEntries = 4)
        repeat(1_000) { cache.getOrPut(it) { "v$it" } }
        assertEquals(4, cache.size)
    }

    @Test
    fun `recently used entries survive eviction`() {
        val cache = BoundedLruCache<Int, String>(maxEntries = 2)
        cache.getOrPut(1) { "a" }
        cache.getOrPut(2) { "b" }
        cache.getOrPut(1) { error("1 is cached") }
        cache.getOrPut(3) { "c" }
        assertTrue(1 in cache)
        assertFalse(2 in cache)
        assertTrue(3 in cache)
    }

    @Test
    fun `cached values are created once`() {
        val cache = BoundedLruCache<String, Int>(maxEntries = 8)
        var created = 0
        repeat(10) { cache.getOrPut("shadow") { ++created } }
        assertEquals(1, created)
    }
}
