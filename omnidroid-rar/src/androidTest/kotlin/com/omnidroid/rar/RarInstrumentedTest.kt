package com.omnidroid.rar

import android.os.ParcelFileDescriptor
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.omnidroid.archive.ArchiveError
import com.omnidroid.archive.ArchiveException
import com.omnidroid.archive.ArchiveExtractor
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class RarInstrumentedTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun copyAsset(name: String): File {
        val ctx = InstrumentationRegistry.getInstrumentation().context
        val out = File(tempFolder.root, name)
        ctx.assets.open("fixtures/$name").use { input ->
            out.outputStream().use { output -> input.copyTo(output) }
        }
        return out
    }

    private fun openReadOnly(file: File): ParcelFileDescriptor =
        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)

    /** Opens [file] as a RarArchive; the native side dup()s the fd, so the caller copy is closed here. */
    private fun openArchive(file: File): RarArchive = openReadOnly(file).use { RarArchive.open(it) }

    private fun extractTo(
        archive: RarArchive,
        index: Int,
        outFile: File,
    ): ArchiveError? =
        ParcelFileDescriptor
            .open(
                outFile,
                ParcelFileDescriptor.MODE_CREATE or
                    ParcelFileDescriptor.MODE_TRUNCATE or
                    ParcelFileDescriptor.MODE_READ_WRITE,
            ).use { archive.extract(index, it) }

    @Test
    fun rar4ListsEntriesAndExtractsStoredFile() {
        val callerPfd = openReadOnly(copyAsset("rar4_basic.rar"))
        val archive = RarArchive.open(callerPfd)
        // Native side dup()s the fd; closing the caller's PFD right away must stay safe.
        callerPfd.close()

        archive.use {
            val entries = it.entries()
            val txt = entries.first { e -> e.name == "test.txt" }
            assertEquals(20L, txt.size)
            assertTrue(txt.isSupportedCoder)
            assertFalse(txt.isDirectory)
            assertFalse(txt.hasCrc)
            assertTrue(entries.first { e -> e.name == "testdir" }.isDirectory)

            val outFile = File(tempFolder.root, "out.txt")
            assertEquals(null, extractTo(it, txt.index, outFile))
            assertEquals("test text document\r\n", outFile.readText())
            assertEquals(20L, it.progress())
        }
    }

    @Test
    fun extractorPullsCompressedAndSolidEntries() {
        val compressed = copyAsset("rar5_compressed.rar")
        val dest = File(tempFolder.root, "compressed.bin")
        val entryName = openArchive(compressed).use { it.entries()[0].name }
        runBlocking {
            ArchiveExtractor.extractEntryToFile(
                opener = RarArchive,
                openSourceFd = { openReadOnly(compressed) },
                entryName = entryName,
                destFile = dest,
            )
        }
        assertEquals(1200L, dest.length())

        // Solid archive, out of order: earlier entries are decoded internally first.
        val solid = copyAsset("rar5_solid_multi.rar")
        openArchive(solid).use { archive ->
            val entries = archive.entries()
            assertEquals(4, entries.size)
            val third = entries.first { it.name == "test3.bin" }
            val out = File(tempFolder.root, "test3.bin")
            assertEquals(null, extractTo(archive, third.index, out))
            assertEquals(4096L, out.length())
        }
    }

    @Test
    fun encryptedEntryFailsWithoutBlockingPlainOnes() {
        openArchive(copyAsset("rar5_encrypted_data.rar")).use { archive ->
            val entries = archive.entries()
            val encrypted = entries.first { it.name == "b.txt" }
            assertTrue(encrypted.isEncrypted)
            assertEquals(ArchiveError.Encrypted, extractTo(archive, encrypted.index, File(tempFolder.root, "b.txt")))

            val plain = entries.first { it.name == "c.txt" }
            val out = File(tempFolder.root, "c.txt")
            assertEquals(null, extractTo(archive, plain.index, out))
            assertEquals("This is from c.txt", out.readText())
        }
    }

    @Test
    fun multiVolumePartIsRejectedOnOpen() {
        try {
            openArchive(copyAsset("rar5_multivolume.part01.rar")).close()
            fail("Expected multi-volume part to be rejected")
        } catch (e: ArchiveException) {
            assertEquals(ArchiveError.UnsupportedCoder, e.error)
        }
    }
}
