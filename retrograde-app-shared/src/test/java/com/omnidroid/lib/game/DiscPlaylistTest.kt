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
}
