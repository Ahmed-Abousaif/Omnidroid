package com.omnidroid.app.shared.library

import android.net.Uri
import androidx.room.Room
import com.omnidroid.app.shared.covers.CustomCoverManager
import com.omnidroid.lib.bios.BiosManager
import com.omnidroid.lib.library.OmnidroidLibrary
import com.omnidroid.lib.library.SliceStampStore
import com.omnidroid.lib.library.db.RetrogradeDatabase
import com.omnidroid.lib.library.db.entity.Game
import com.omnidroid.lib.library.delete.DeletePlan
import com.omnidroid.lib.preferences.SharedPreferencesHelper
import com.omnidroid.lib.saves.CustomSaveStorage
import com.omnidroid.lib.storage.DirectoriesManager
import dagger.Lazy
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [28])
class GameDeletionTest {
    @get:Rule
    val temporary = TemporaryFolder()

    private val context = RuntimeEnvironment.getApplication()
    private val directories = DirectoriesManager(context)
    private val database =
        Room
            .inMemoryDatabaseBuilder(context, RetrogradeDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    private val library =
        OmnidroidLibrary(
            database,
            Lazy { error("Not needed") },
            Lazy { error("Not needed") },
            BiosManager(directories),
            SliceStampStore(SharedPreferencesHelper.getLegacySharedPreferences(context)),
            directories,
        )
    private var gameRunning = false
    private var libraryInUse = false
    private val deletion =
        GameDeletion(
            context,
            database,
            library,
            CustomSaveStorage(context, directories, database.gameDao()),
            isGameRunning = { gameRunning },
            isLibraryInUse = { libraryInUse },
        )

    private lateinit var rom: File
    private lateinit var save: File
    private lateinit var cover: File

    @Before
    fun setUp() {
        rom = temporary.newFile("game.gba")
        save =
            File(directories.getSavesDirectory(), "game.srm").apply {
                parentFile?.mkdirs()
                writeText("save")
            }
        cover =
            CustomCoverManager(context).coverFile(1).apply {
                parentFile?.mkdirs()
                writeText("cover")
            }
        database.gameDao().insert(
            listOf(
                Game(
                    id = 1,
                    fileName = rom.name,
                    // Also right for a Windows path, unlike Uri.fromFile.
                    fileUri =
                        Uri
                            .parse(
                                "file:///",
                            ).buildUpon()
                            .path("/" + rom.invariantSeparatorsPath.trimStart('/'))
                            .build()
                            .toString(),
                    title = "Game",
                    systemId = "gba",
                    developer = null,
                    coverFrontUrl = null,
                    lastIndexedAt = 0L,
                    customCoverPath = cover.path,
                ),
            ),
        )
    }

    @After
    fun tearDown() = database.close()

    private suspend fun game() = database.gameDao().selectById(1)

    private suspend fun confirmed() = (deletion.plan(game()!!) as DeletePlan.Ready).files.map { it.uri }.toSet()

    @Test
    fun `the file, entry and cover go, and saves stay`() =
        runBlocking {
            assertEquals(
                GameDeletion.Outcome.Deleted(savesLeft = false),
                deletion.delete(game()!!, confirmed(), withSaves = false),
            )
            assertFalse(rom.exists())
            assertFalse(cover.exists())
            assertNull(game())
            assertTrue(save.exists())
        }

    @Test
    fun `saves go too when asked`() =
        runBlocking {
            assertEquals(
                GameDeletion.Outcome.Deleted(savesLeft = false),
                deletion.delete(game()!!, confirmed(), withSaves = true),
            )
            assertFalse(save.exists())
        }

    @Test
    fun `a scan in progress blocks it`() =
        runBlocking {
            val files = confirmed()
            val outcome = library.betweenScans { deletion.delete(game()!!, files, withSaves = true) }

            assertEquals(GameDeletion.Outcome.Busy, outcome)
            assertTrue(rom.exists())
            assertNotNull(game())
        }

    @Test
    fun `a running game, sync or backup blocks it`() =
        runBlocking {
            val files = confirmed()
            libraryInUse = true
            assertEquals(GameDeletion.Outcome.Busy, deletion.delete(game()!!, files, withSaves = true))
            gameRunning = true
            assertEquals(GameDeletion.Outcome.GameRunning, deletion.delete(game()!!, files, withSaves = true))
            assertTrue(rom.exists())
            assertTrue(save.exists())
        }

    @Test
    fun `nothing changes when the files were not confirmed`() =
        runBlocking {
            val outcome = deletion.delete(game()!!, emptySet(), withSaves = true)

            assertTrue(outcome is GameDeletion.Outcome.Changed)
            assertTrue(rom.exists())
            assertTrue(save.exists())
            assertNotNull(game())
        }
}
