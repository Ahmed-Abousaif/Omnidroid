package com.omnidroid.lib.storage.local

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.omnidroid.lib.library.db.entity.ChdFile
import com.omnidroid.lib.library.db.entity.DataFile
import com.omnidroid.lib.library.db.entity.Game
import com.omnidroid.lib.library.scan.ChdFamily
import com.omnidroid.lib.storage.RomFiles
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** Which files a game gets. The joining itself is native, and is tested in omnidroid-chd. */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [28])
class JoinedChdsTest {
    @get:Rule val folder = TemporaryFolder()
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val asked = mutableListOf<String>()

    @Test
    fun `a game without an enabled child is left to the caller`() {
        val files = listOf(chd("G.chd", "a"), chd("G (English).chd", "b", parent = "a"))
        assertNull(prepare(game("G.chd"), emptyList(), files))
        assertEquals(emptyList<String>(), asked)
    }

    @Test
    fun `an enabled child replaces the disc under its name`() {
        val joined = joinedFile("b", "G.chd")
        val files = listOf(chd("G.chd", "a"), chd("G (English).chd", "b", parent = "a", enabled = true))

        assertEquals(listOf(joined), prepare(game("G.chd"), emptyList(), files)?.files)
        assertEquals("The parent must not be copied", emptyList<String>(), asked)
    }

    @Test
    fun `only the replaced disc of a set changes`() {
        val joined = joinedFile("b", "G (Disc 1).chd")
        val files =
            listOf(
                chd("G (Disc 1).chd", "a"),
                chd("G (Disc 1) (English).chd", "b", parent = "a", enabled = true),
                chd("G (Disc 2).chd", "c"),
            )

        val result = prepare(game("G (Disc 1).chd"), listOf(dataFile("G (Disc 2).chd")), files)

        assertEquals(listOf(joined, File(folder.root, "G (Disc 2).chd")), result?.files)
        assertEquals(listOf("G (Disc 2).chd"), asked)
    }

    @Test
    fun `a playlist points to the replaced disc`() {
        val joined = joinedFile("b", "G (Disc 1).chd")
        folder.newFile("G.m3u").writeText("G (Disc 1).chd\n")
        val files =
            listOf(chd("G (Disc 1).chd", "a"), chd("G (English).chd", "b", parent = "a", enabled = true))

        val playlist = prepare(game("G.m3u"), listOf(dataFile("G (Disc 1).chd")), files)!!.files.first()

        assertEquals(joined.canonicalFile, File(playlist.parentFile, playlist.readLines().single()).canonicalFile)
    }

    private fun prepare(
        game: Game,
        dataFiles: List<DataFile>,
        files: List<ChdFile>,
    ) = runBlocking {
        JoinedChds.prepare(context, game, dataFiles, ChdFamily(files), {}, { _, _ -> }) { plain, others ->
            val names = listOf(plain.fileName) + others.map { it.fileName }
            asked += names
            RomFiles.Standard(names.map { File(folder.root, it) })
        } as RomFiles.Standard?
    }

    private fun joinedFile(
        sha1: String,
        name: String,
    ) = File(context.cacheDir, "${JoinedChds.CACHE_SUBFOLDER}/ps2/$sha1/$name").apply {
        parentFile!!.mkdirs()
        writeText("joined")
    }

    private fun uri(name: String) = "content://roms/$name"

    private fun chd(
        name: String,
        sha1: String,
        parent: String? = null,
        enabled: Boolean = false,
    ) = ChdFile(uri(name), name, sha1, parent, 1L, 1L, enabled, 1L)

    private fun game(name: String) =
        Game(
            fileName = name,
            fileUri = uri(name),
            title = name,
            systemId = "ps2",
            developer = null,
            coverFrontUrl = null,
            lastIndexedAt = 1L,
        )

    private fun dataFile(name: String) =
        DataFile(gameId = 0, fileName = name, fileUri = uri(name), lastIndexedAt = 1L, path = null)
}
