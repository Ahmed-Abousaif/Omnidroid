package com.omnidroid.lib.game

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.omnidroid.lib.storage.RomFiles
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [28])
class DiscPlaylistTest {
    @get:Rule val folder = TemporaryFolder()
    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Test
    fun `the playlist comes first and reaches every disc`() {
        val files =
            listOf("A (Disc 1).cue", "A (Disc 1).bin", "A (Disc 2).cue", "A (Disc 2).bin").map { folder.newFile(it) }

        val result = DiscPlaylist.addTo(context, RomFiles.Standard(files)) as RomFiles.Standard

        val playlist = result.files.first()
        assertEquals("A.m3u", playlist.name)
        assertEquals(files, result.files.drop(1))
        assertEquals(
            listOf(files[0], files[2]).map { it.canonicalFile },
            playlist.readLines().map { File(playlist.parentFile, it).canonicalFile },
        )
    }

    @Test
    fun `games on one disc and existing playlists are left alone`() {
        val single = RomFiles.Standard(listOf(folder.newFile("A.cue"), folder.newFile("A.bin")))
        assertSame(single, DiscPlaylist.addTo(context, single))
        val playlist = RomFiles.Standard(listOf("B.m3u", "B (Disc 1).chd", "B (Disc 2).chd").map { folder.newFile(it) })
        assertSame(playlist, DiscPlaylist.addTo(context, playlist))
    }

    @Test
    fun `a redirected playlist reaches moved discs and keeps the rest`() {
        val playlist = folder.newFile("C.m3u").apply { writeText("#EXTM3U\nC (Disc 1).chd\nC (Disc 2).chd|Second\n") }
        val discs = listOf(1, 2).map { File(folder.newFolder("moved$it"), "C (Disc $it).chd") }

        val lines = DiscPlaylist.redirect(context, playlist, discs).also { assertEquals("C.m3u", it.name) }.readLines()

        val base = File(context.cacheDir, "disc-playlists")
        assertEquals("#EXTM3U", lines[0])
        assertEquals(discs[0].canonicalFile, File(base, lines[1]).canonicalFile)
        assertEquals(discs[1].canonicalFile, File(base, lines[2].removeSuffix("|Second")).canonicalFile)
    }
}
