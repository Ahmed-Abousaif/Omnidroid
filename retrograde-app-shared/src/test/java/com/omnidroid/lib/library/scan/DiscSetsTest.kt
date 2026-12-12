package com.omnidroid.lib.library.scan

import android.net.Uri
import com.omnidroid.lib.storage.BaseStorageFile
import com.omnidroid.lib.storage.GroupedStorageFiles
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [28])
class DiscSetsTest {
    private fun sets(vararg paths: String) =
        DiscSets
            .find(
                paths.map {
                    GroupedStorageFiles(BaseStorageFile(it.substringAfterLast('/'), 1L, Uri.parse("file://$it"), it), emptyList())
                },
            ).map { set -> set.map { it.primaryFile.name } }

    @Test
    fun `discs are joined in order`() {
        assertEquals(
            listOf(listOf("FF (USA) (Disc 1).chd", "FF (USA) (Disc 2).chd", "FF (USA) (Disc 3).chd")),
            sets("/g/FF (USA) (Disc 3).chd", "/g/FF (USA) (Disc 1).chd", "/g/Other.chd", "/g/FF (USA) (Disc 2).chd"),
        )
    }

    @Test
    fun `common ways to number discs are understood`() {
        assertEquals(2, DiscSets.parse("Game (Disk 2).cue")!!.number)
        assertEquals(2, DiscSets.parse("Game [CD2].iso")!!.number)
        assertEquals(2, DiscSets.parse("Game (Disc 2 of 4) (Rev 1).chd")!!.number)
        assertEquals(2, DiscSets.parse("Game (Disc B).gdi")!!.number)
        assertNull(DiscSets.parse("Game (Demo Disc 2).chd"))
        assertNull(DiscSets.parse("Game (Disc 2).gba"))
    }

    @Test
    fun `incomplete sets and other folders stay separate`() {
        assertEquals(emptyList<Any>(), sets("/g/A (Disc 2).chd", "/g/A (Disc 3).chd"))
        assertEquals(emptyList<Any>(), sets("/g/A (Disc 1).chd", "/h/A (Disc 2).chd"))
        assertEquals(emptyList<Any>(), sets("/g/A (USA) (Disc 1).chd", "/g/A (Europe) (Disc 2).chd"))
    }

    @Test
    fun `different labels belong together, but revisions do not`() {
        assertEquals(1, sets("/g/RE2 (Disc 1) (Leon).chd", "/g/RE2 (Disc 2) (Claire).chd").size)
        assertEquals(
            2,
            sets("/g/A (Disc 1).chd", "/g/A (Disc 2).chd", "/g/A (Disc 1) (Rev 1).chd", "/g/A (Disc 2) (Rev 1).chd").size,
        )
    }

    @Test
    fun `the title leaves out the disc`() {
        assertEquals("FF (USA) (Rev 1)", DiscSets.titleWithoutDisc("FF (USA) (Disc 1) (Rev 1).chd"))
    }
}
