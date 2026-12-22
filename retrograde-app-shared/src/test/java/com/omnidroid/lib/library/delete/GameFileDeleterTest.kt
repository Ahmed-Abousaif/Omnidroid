package com.omnidroid.lib.library.delete

import android.net.Uri
import androidx.room.Room
import com.omnidroid.lib.library.db.RetrogradeDatabase
import com.omnidroid.lib.library.db.entity.DataFile
import com.omnidroid.lib.library.db.entity.Game
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [28])
class GameFileDeleterTest {
    @get:Rule
    val temporary = TemporaryFolder()

    private val database =
        Room
            .inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), RetrogradeDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    private val storage = FakeFiles()
    private val deleter = GameFileDeleter(database, storage)

    @After
    fun close() = database.close()

    /** Files that exist only in memory, with an order of deletion. */
    private class FakeFiles : DeviceFiles {
        val contents = linkedMapOf<String, String>()
        val directories = mutableSetOf<String>()
        val undeletable = mutableSetOf<String>()
        val deleted = mutableListOf<String>()
        var readOnly = false
        var broken = false

        override fun find(uri: String): DeviceFiles.Info? {
            if (broken) throw IOException("No access")
            val content = contents[uri] ?: return null
            return DeviceFiles.Info(uri.substringAfterLast('/'), content.length.toLong(), uri in directories, !readOnly)
        }

        override fun readLines(uri: String) = contents[uri]?.lines() ?: throw IOException("Missing $uri")

        override fun sibling(
            uri: String,
            name: String,
        ) = uri.substringBeforeLast('/') + "/" + name

        override fun delete(uri: String): Boolean {
            if (uri in undeletable) return false
            deleted += uri
            return contents.remove(uri) != null
        }
    }

    private fun path(name: String) = "/storage/emulated/0/Roms/$name"

    /** Puts files in fake storage. The first is the game, and the rest are what the library lists with it. */
    private fun add(
        id: Int,
        vararg names: String,
        system: String = "psx",
    ) {
        names.forEach { name -> storage.contents.getOrPut(path(name)) { "x" } }
        database.gameDao().insert(
            listOf(
                Game(
                    id = id,
                    fileName = names[0].substringAfterLast('/'),
                    fileUri = path(names[0]),
                    title = names[0],
                    systemId = system,
                    developer = null,
                    coverFrontUrl = null,
                    lastIndexedAt = 0L,
                ),
            ),
        )
        database.dataFileDao().insert(
            names.drop(1).map {
                DataFile(
                    gameId = id,
                    fileName = it.substringAfterLast('/'),
                    fileUri = path(it),
                    lastIndexedAt = 0L,
                    path = null,
                )
            },
        )
    }

    private fun write(
        name: String,
        vararg lines: String,
    ) {
        storage.contents[path(name)] = lines.joinToString("\n")
    }

    private fun ready(id: Int = 1) = deleter.plan(id) as DeletePlan.Ready

    private fun names(plan: DeletePlan.Ready) = plan.files.map { it.uri.removePrefix(path("")) }

    @Test
    fun `a single file is deleted alone`() {
        add(1, "a.gba", system = "gba")
        add(2, "b.gba", system = "gba")

        val plan = ready()
        assertEquals(listOf("a.gba"), names(plan))
        assertEquals(1L, plan.totalSize)
        assertEquals(DeleteResult.Deleted(listOf(path("a.gba"))), deleter.delete(1, setOf(path("a.gba"))))
        assertEquals(setOf(path("b.gba")), storage.contents.keys)
    }

    @Test
    fun `a cue brings its tracks and goes last`() {
        write("Game.cue", "FILE \"Game (Track 1).bin\" BINARY", "FILE \"Game (Track 2).bin\" BINARY")
        add(1, "Game.cue", "Game (Track 1).bin", "Game (Track 2).bin")

        assertEquals(listOf("Game (Track 1).bin", "Game (Track 2).bin", "Game.cue"), names(ready()))
    }

    @Test
    fun `tracks found by name in another folder stay`() {
        write("A/Game.cue", "FILE \"Track 01.bin\" BINARY")
        add(1, "A/Game.cue", "B/Track 01.bin")

        val plan = ready()
        assertEquals(listOf("A/Game.cue"), names(plan))
        assertEquals(listOf("Track 01.bin"), plan.kept)
    }

    @Test
    fun `tracks that the cue finds in a subfolder are deleted`() {
        write("Game.cue", "FILE \"tracks\\01.bin\" BINARY")
        add(1, "Game.cue", "tracks/01.bin")

        assertEquals(listOf("tracks/01.bin", "Game.cue"), names(ready()))
    }

    @Test
    fun `a playlist brings every disc with its tracks from their own folders`() {
        write("Game.m3u", "#EXTM3U", "Disc 1/Game.cue", "./Disc 2/Game.cue")
        write("Disc 1/Game.cue", "FILE \"Game.bin\" BINARY")
        write("Disc 2/Game.cue", "FILE Game.bin BINARY")
        add(
            1,
            "Game.m3u",
            "Disc 1/Game.cue",
            "Disc 1/Game.bin",
            "Disc 2/Game.cue",
            "Disc 2/Game.bin",
            "Disc 3/Game.cue",
        )

        val plan = ready()
        assertEquals(
            setOf("Disc 1/Game.cue", "Disc 1/Game.bin", "Disc 2/Game.cue", "Disc 2/Game.bin", "Game.m3u"),
            names(plan).toSet(),
        )
        assertEquals("Game.m3u", names(plan).last())
        assertEquals(listOf("Game.cue"), plan.kept)
    }

    @Test
    fun `discs joined without a playlist are all deleted`() {
        add(1, "Game (Disc 1).chd", "Game (Disc 2).chd", "Game (Disc 3).chd")

        assertEquals(listOf("Game (Disc 2).chd", "Game (Disc 3).chd", "Game (Disc 1).chd"), names(ready()))
    }

    @Test
    fun `images named like a disc descriptor go with it`() {
        write("Game.m3u", "discs/one.ccd")
        add(1, "Game.m3u", "discs/one.ccd", "discs/one.img", "discs/one.sub", "discs/two.img")

        val plan = ready()
        assertEquals(setOf("discs/one.ccd", "discs/one.img", "discs/one.sub", "Game.m3u"), names(plan).toSet())
        assertEquals(listOf("two.img"), plan.kept)
    }

    @Test
    fun `the tracks a GDI lists are deleted although the library doesn't know them`() {
        write(
            "Game.gdi",
            "3",
            "1 0 4 2352 track01.bin 0",
            "2 756 0 2352 \"track 02.raw\" 0",
            "3 45000 4 2352 gone.bin 0",
        )
        write("track01.bin", "x")
        write("track 02.raw", "x")
        write("track03.bin", "x")
        add(1, "Game.gdi", system = "dreamcast")

        assertEquals(listOf("track01.bin", "track 02.raw", "Game.gdi"), names(ready()))
    }

    @Test
    fun `tracks that another GDI lists stay`() {
        write("Game.gdi", "1 0 4 2352 track01.bin 0")
        write("Hack.gdi", "1 0 4 2352 TRACK01.BIN 0")
        write("track01.bin", "x")
        add(1, "Game.gdi", system = "dreamcast")
        add(2, "Hack.gdi", system = "dreamcast")

        assertEquals(listOf("Game.gdi"), names(ready()))
    }

    @Test
    fun `an archive that another game lists is not deleted`() {
        add(1, "shared.zip")
        add(2, "other.m3u", "shared.zip")

        assertEquals(DeletePlan.Shared, deleter.plan(1))
        assertEquals(DeleteResult.Changed(DeletePlan.Shared), deleter.delete(1, setOf(path("shared.zip"))))
        assertTrue(storage.deleted.isEmpty())
    }

    @Test
    fun `a companion of a hidden or missing game stays`() {
        write("Game.cue", "FILE \"Game.bin\" BINARY")
        add(1, "Game.cue", "Game.bin")
        add(2, "Patched.cue", "Game.bin")
        val other = database.gameDao().selectByIdBlocking(2)!!
        database.gameDao().update(listOf(other.copy(isHidden = true, isAvailable = false)))
        storage.contents.remove(path("Patched.cue"))

        val plan = ready()
        assertEquals(listOf("Game.cue"), names(plan))
        assertEquals(listOf("Game.bin"), plan.kept)
    }

    @Test
    fun `the same file at another address counts as shared`() {
        add(1, "Shared.bin")
        database.gameDao().insert(
            listOf(
                database.gameDao().selectByIdBlocking(1)!!.copy(
                    id = 2,
                    fileUri =
                        "content://com.android.externalstorage.documents/tree/primary%3ARoms" +
                            "/document/primary%3ARoms%2Fshared.bin",
                ),
            ),
        )

        assertEquals(DeletePlan.Shared, deleter.plan(1))
    }

    @Test
    fun `console firmware is never deleted`() {
        write("Game.cue", "FILE \"Game.bin\" BINARY", "FILE \"scph5501.bin\" BINARY")
        add(1, "Game.cue", "Game.bin", "scph5501.bin")
        add(2, "neogeo.zip", system = "fbneo")

        val plan = ready()
        assertEquals(listOf("Game.bin", "Game.cue"), names(plan))
        assertEquals(listOf("scph5501.bin"), plan.kept)
        assertEquals(DeletePlan.Shared, deleter.plan(2))
    }

    @Test
    fun `companions at an unknown address stay`() {
        val main = "content://com.example.provider/document/1"
        storage.contents[main] = "x"
        storage.contents["content://com.example.provider/document/2"] = "x"
        add(1, "x.cue")
        database.gameDao().update(listOf(database.gameDao().selectByIdBlocking(1)!!.copy(fileUri = main)))
        database.dataFileDao().insert(
            DataFile(
                gameId = 1,
                fileName = "2",
                fileUri = "content://com.example.provider/document/2",
                lastIndexedAt = 0L,
                path = null,
            ),
        )

        val plan = ready()
        assertEquals(listOf(main), plan.files.map { it.uri })
        assertEquals(listOf("2"), plan.kept)
    }

    @Test
    fun `the main file stays when a companion can't be deleted`() {
        write("Game.cue", "FILE \"1.bin\" BINARY", "FILE \"2.bin\" BINARY")
        add(1, "Game.cue", "1.bin", "2.bin")
        storage.undeletable += path("2.bin")
        val confirmed = ready().files.map { it.uri }.toSet()

        assertEquals(DeleteResult.Partial(listOf("2.bin", "Game.cue")), deleter.delete(1, confirmed))
        assertEquals(setOf(path("2.bin"), path("Game.cue")), storage.contents.keys)

        storage.undeletable.clear()
        assertEquals(DeleteResult.Deleted(listOf(path("2.bin"), path("Game.cue"))), deleter.delete(1, confirmed))
    }

    @Test
    fun `files the player didn't see are not deleted`() {
        add(1, "Game (Disc 1).chd", "Game (Disc 2).chd")

        val result = deleter.delete(1, setOf(path("Game (Disc 1).chd")))

        assertEquals(2, ((result as DeleteResult.Changed).plan as DeletePlan.Ready).files.size)
        assertTrue(storage.deleted.isEmpty())
    }

    @Test
    fun `read-only, unreachable and missing files delete nothing`() {
        add(1, "a.gba")
        storage.readOnly = true
        assertEquals(DeleteResult.Changed(DeletePlan.ReadOnly), deleter.delete(1, setOf(path("a.gba"))))
        storage.broken = true
        assertEquals(DeletePlan.Unreachable, deleter.plan(1))
        storage.broken = false
        storage.contents.clear()
        assertEquals(DeletePlan.Unreachable, deleter.plan(1))
        assertTrue(storage.deleted.isEmpty())
    }

    @Test
    fun `folders and installed games are not supported`() {
        add(1, "folder.iso")
        storage.directories += path("folder.iso")
        add(2, "a.pkg", system = "ps3")
        add(3, "b.nsp", system = "switch")
        add(4, "code/c.rpx", system = "wiiu")

        (1..5).forEach { assertEquals(DeletePlan.Unsupported, deleter.plan(it)) }
    }

    /** Also right for a Windows path, unlike Uri.fromFile. */
    private fun fileUri(file: File) =
        Uri
            .Builder()
            .scheme("file")
            .authority("")
            .path("/" + file.invariantSeparatorsPath.trimStart('/'))
            .build()
            .toString()

    @Test
    fun `local files are found and deleted, but never folders`() {
        val files = AndroidDeviceFiles(RuntimeEnvironment.getApplication())
        val rom = temporary.newFile("a b.gdi").apply { writeText("one\ntwo") }
        val folder = temporary.newFolder("game")
        File(folder, "inside").writeText("x")
        val uri = fileUri(rom)

        assertEquals(DeviceFiles.Info("a b.gdi", 7L, isDirectory = false, canDelete = true), files.find(uri))
        assertEquals(listOf("one", "two"), files.readLines(uri))
        assertEquals(fileUri(File(temporary.root, "t 1.bin")), files.sibling(uri, "t 1.bin"))
        assertNull(files.sibling(uri, "../t.bin"))
        assertTrue(files.delete(uri))
        assertNull(files.find(uri))
        assertFalse(files.delete(fileUri(folder)))
        assertTrue(File(folder, "inside").exists())
    }

    @Test
    fun `tracks beside a document are addressed through the same folder grant`() {
        val files = AndroidDeviceFiles(RuntimeEnvironment.getApplication())
        val root = "content://com.android.externalstorage.documents/tree/primary%3ARoms/document/primary%3ARoms%2Fdc%2F"

        assertEquals(root + "track%2001.bin", files.sibling(root + "Game.gdi", "track 01.bin"))
    }
}
