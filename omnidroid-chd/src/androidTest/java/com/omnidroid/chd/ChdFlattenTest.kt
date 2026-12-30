package com.omnidroid.chd

import android.os.ParcelFileDescriptor
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import java.io.File
import java.util.concurrent.CancellationException

@RunWith(AndroidJUnit4::class)
class ChdFlattenTest {
    @get:Rule val folder = TemporaryFolder()

    private val random = java.util.Random(249)

    /** Compresses to much less than its size, but no two are the same. */
    private fun hunk(): ByteArray {
        val bytes = ByteArray(TestChd.HUNK)
        repeat(400) { bytes[random.nextInt(bytes.size)] = random.nextInt().toByte() }
        return bytes
    }

    private fun noise() = ByteArray(TestChd.HUNK).also(random::nextBytes)

    @Test
    fun joinedChildReadsLikeTheChildAndNeedsNoParent() {
        val parentHunks = List(600) { if (it % 7 == 0) noise() else hunk() }
        val parentFile = folder.newFile("parent.chd")
        val parent = TestChd.write(parentFile, parentHunks.map { TestChd.Data(it) } + TestChd.Self(3), sha1 = 1)
        val changed = List(4) { hunk() }
        val childEntries = MutableList<TestChd.Entry>(601) { TestChd.Parent(it * TestChd.UNITS) }
        childEntries[5] = TestChd.Data(changed[0])
        childEntries[6] = TestChd.Data(noise())
        childEntries[9] = TestChd.Self(5)
        childEntries[10] = TestChd.Parent(20 * TestChd.UNITS)
        childEntries[20] = TestChd.Parent(20 * TestChd.UNITS)
        // Spans two hunks of the parent, so it can't be copied.
        childEntries[30] = TestChd.Parent(40 * TestChd.UNITS + 1)
        childEntries[600] = TestChd.Data(changed[1])
        val childFile = folder.newFile("child.chd")
        val child = TestChd.write(childFile, childEntries, sha1 = 2, parentSha1 = 1, parent = parent)
        assertEquals("A child does not open alone", 0L, open(childFile))

        val joined = folder.newFile("joined.chd")
        val steps = mutableListOf<Long>()
        val result =
            flatten(listOf(childFile, parentFile), joined) { done, total ->
                assertEquals(601L, total)
                steps += done
                true
            }

        assertEquals(ChdNative.FLATTEN_OK, result)
        assertReads(child, joined)
        assertEquals(601L, steps.last())
        val header = joined.readBytes().copyOf(124)
        assertTrue(header.copyOfRange(84, 104).all { it == 2.toByte() })
        assertTrue(header.copyOfRange(104, 124).all { it == 0.toByte() })
        val inputs = childFile.length() + parentFile.length()
        assertTrue("${joined.length()} bytes from $inputs", joined.length() < inputs + 2 * TestChd.HUNK)
        assertTrue("The track list is kept", "TRACK:1" in joined.readBytes().toString(Charsets.ISO_8859_1))
    }

    @Test
    fun followsParentsOfParentsWithDifferentCodecs() {
        val grandparentFile = folder.newFile("a.chd")
        val grandparent = TestChd.write(grandparentFile, List(40) { TestChd.Data(hunk()) }, sha1 = 1)
        val parentFile = folder.newFile("b.chd")
        val parentEntries = List(40) { if (it % 3 == 0) TestChd.Data(hunk()) else TestChd.Parent(it * TestChd.UNITS) }
        val parent = TestChd.write(parentFile, parentEntries, sha1 = 2, parentSha1 = 1, grandparent, codecSlot = 2)
        val childFile = folder.newFile("c.chd")
        val childEntries = List(40) { if (it % 5 == 0) TestChd.Data(hunk()) else TestChd.Parent(it * TestChd.UNITS) }
        val child = TestChd.write(childFile, childEntries, sha1 = 3, parentSha1 = 2, parent = parent, codecSlot = 1)

        val joined = folder.newFile("joined.chd")
        assertEquals(ChdNative.FLATTEN_OK, flatten(listOf(childFile, parentFile, grandparentFile), joined))
        assertReads(child, joined)
    }

    @Test
    fun refusesTheWrongParentAndStopsWhenAsked() {
        val parentFile = folder.newFile("parent.chd")
        val parent = TestChd.write(parentFile, List(10) { TestChd.Data(hunk()) }, sha1 = 1)
        val otherFile = folder.newFile("other.chd")
        TestChd.write(otherFile, List(10) { TestChd.Data(hunk()) }, sha1 = 7)
        val childFile = folder.newFile("child.chd")
        val childEntries = List(10) { TestChd.Parent(it * TestChd.UNITS) }
        TestChd.write(childFile, childEntries, sha1 = 2, parentSha1 = 1, parent = parent)
        val joined = folder.newFile("joined.chd")

        assertEquals(ChdNative.FLATTEN_INVALID, flatten(listOf(childFile, otherFile), joined))
        assertEquals(ChdNative.FLATTEN_INVALID, flatten(listOf(childFile), joined))
        assertEquals(ChdNative.FLATTEN_CANCELLED, flatten(listOf(childFile, parentFile), joined) { _, _ -> false })
        assertEquals("An unfinished file is not a CHD", 0L, open(joined))
        try {
            flatten(listOf(childFile, parentFile), joined) { _, _ -> throw CancellationException() }
            fail("The exception of the callback is lost")
        } catch (expected: CancellationException) {
            // The launch was cancelled.
        }
    }

    private fun assertReads(
        expected: List<ByteArray>,
        file: File,
    ) {
        val handle = open(file)
        assertNotEquals(0L, handle)
        try {
            expected.forEachIndexed { index, data ->
                repeat(TestChd.UNITS) { unit ->
                    val from = unit * TestChd.UNIT
                    assertArrayEquals(
                        "hunk $index unit $unit",
                        data.copyOfRange(from, from + TestChd.UNIT),
                        ChdNative.readSector(handle, index * TestChd.UNITS + unit),
                    )
                }
            }
        } finally {
            ChdNative.close(handle)
        }
    }

    private fun open(file: File): Long =
        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { ChdNative.open(it.fd) }

    private fun flatten(
        sources: List<File>,
        output: File,
        progress: ChdProgress? = null,
    ): Int {
        val inputs = sources.map { ParcelFileDescriptor.open(it, ParcelFileDescriptor.MODE_READ_ONLY) }
        val mode = ParcelFileDescriptor.MODE_READ_WRITE or ParcelFileDescriptor.MODE_TRUNCATE
        try {
            return ParcelFileDescriptor.open(output, mode).use {
                ChdNative.flatten(inputs.map { input -> input.fd }.toIntArray(), it.fd, progress)
            }
        } finally {
            inputs.forEach { it.close() }
        }
    }
}
