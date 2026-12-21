package com.omnidroid.app.shared.covers

import android.net.Uri
import androidx.room.Room
import com.omnidroid.lib.library.db.RetrogradeDatabase
import com.omnidroid.lib.library.db.entity.Game
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [28])
class CoverFolderImportTest {
    private fun game(
        id: Int,
        fileName: String,
    ) = Game(
        id = id,
        fileName = fileName,
        fileUri = "content://roms/$fileName",
        title = fileName,
        systemId = "gba",
        developer = null,
        coverFrontUrl = null,
        lastIndexedAt = 0,
    )

    @Test
    fun coversSetOrMatchedByHandAreKept() {
        val fresh = game(1, "a.gba")
        val switchIcon = fresh.copy(customCoverPath = "/icon.png", customCoverOrigin = "embedded")
        assertTrue(CoverFolderImport.needsCover(fresh))
        assertTrue(CoverFolderImport.needsCover(switchIcon))
        assertFalse(CoverFolderImport.needsCover(fresh.copy(customCoverPath = "/covers/1.jpg")))
        assertFalse(CoverFolderImport.needsCover(fresh.copy(isManualMatch = true, coverFrontUrl = "https://chosen")))
        assertFalse(CoverFolderImport.needsCover(switchIcon.copy(isManualMatch = true)))
    }

    @Test
    fun matchesImagesNamedAfterTheFileWithOrWithoutItsExtension() {
        val plain = game(1, "Metroid Fusion (USA).gba")
        val full = game(2, "Chrono Trigger (USA).sfc")
        val upperCase = game(3, "Tetris (World).gb")
        val none = game(4, "Kirby (USA).gb")
        val inArchive = game(5, "roms/Pokemon Pinball (USA).gbc")
        val inWindowsArchive = game(6, "roms\\Wario Land (USA).gb")
        val zip = "content://com.android.externalstorage.documents/document/primary%3ARoms%2FZelda%20(USA).zip"
        val namedByArchive = game(7, "game.gba").copy(fileUri = zip)
        val matches =
            CoverFolderImport.match(
                listOf(
                    "Metroid Fusion (USA).png",
                    "Chrono Trigger (USA).sfc.jpg",
                    "TETRIS (WORLD).JPG",
                    "Pokemon Pinball (USA).webp",
                    "Wario Land (USA).jpeg",
                    "Zelda (USA).png",
                    "Kirby (USA).txt",
                    "Kirby (USA).gb.txt",
                    "notes",
                ),
                listOf(plain, full, upperCase, none, inArchive, inWindowsArchive, namedByArchive),
            )
        assertEquals(
            mapOf(
                plain to "Metroid Fusion (USA).png",
                full to "Chrono Trigger (USA).sfc.jpg",
                upperCase to "TETRIS (WORLD).JPG",
                inArchive to "Pokemon Pinball (USA).webp",
                inWindowsArchive to "Wario Land (USA).jpeg",
                namedByArchive to "Zelda (USA).png",
            ),
            matches,
        )
    }

    @Test
    fun matchesRetroArchThumbnailNames() {
        val sonic = game(1, "Sonic & Knuckles (World).md")
        assertEquals(
            mapOf(sonic to "Sonic _ Knuckles (World).png"),
            CoverFolderImport.match(listOf("Sonic _ Knuckles (World).png"), listOf(sonic)),
        )
    }

    @Test
    fun picksTheSameImageWhateverOrderTheFolderListsThemIn() {
        val game = game(1, "Metroid Fusion (USA).gba")
        val images = listOf("Metroid Fusion (USA).png", "Metroid Fusion (USA).jpg")
        val first = mapOf(game to "Metroid Fusion (USA).jpg")
        assertEquals(first, CoverFolderImport.match(images, listOf(game)))
        assertEquals(first, CoverFolderImport.match(images.reversed(), listOf(game)))
        // An image named after the whole file name is the closer match.
        val fullName = mapOf(game to "Metroid Fusion (USA).gba.webp")
        assertEquals(fullName, CoverFolderImport.match(images + "Metroid Fusion (USA).gba.webp", listOf(game)))
    }

    @Test
    fun savesOnlyCoversNobodyChoseByHandAndCountsTheSavedOnes() =
        runBlocking {
            val db =
                Room
                    .inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), RetrogradeDatabase::class.java)
                    .allowMainThreadQueries()
                    .build()
            val dao = db.gameDao()
            val fresh = game(1, "fresh.gba")
            val switchIcon = game(2, "icon.nsp").copy(customCoverPath = "/icon.jpg", customCoverOrigin = "embedded")
            val matchedMeanwhile = game(3, "matched.gba")
            val pickedWhileSaving = game(4, "picked.gba")
            val unreadable = game(5, "broken.gba")
            val removed = game(6, "removed.gba")
            val matchedWhileSaving = game(7, "matched-late.gba")
            val removedWhileSaving = game(8, "removed-late.gba")
            val games =
                listOf(
                    fresh,
                    switchIcon,
                    matchedMeanwhile,
                    pickedWhileSaving,
                    unreadable,
                    removed,
                    matchedWhileSaving,
                    removedWhileSaving,
                )
            dao.insert(games)
            // The library changes after the folder was matched.
            dao.update(matchedMeanwhile.copy(isManualMatch = true, coverFrontUrl = "https://chosen"))
            dao.delete(listOf(removed))

            val saved = mutableListOf<Int>()
            val count =
                CoverFolderImport.save(dao, games.associateWith { Uri.parse("content://covers/${it.id}") }) { id, _ ->
                    saved += id
                    when (id) {
                        unreadable.id -> throw CustomCoverManager.UnreadableImageException()
                        pickedWhileSaving.id -> dao.update(pickedWhileSaving.copy(customCoverPath = "/mine.jpg"))
                        matchedWhileSaving.id ->
                            dao.update(matchedWhileSaving.copy(isManualMatch = true, coverFrontUrl = "https://chosen"))
                        removedWhileSaving.id -> dao.delete(listOf(removedWhileSaving))
                    }
                    "/folder/$id.jpg"
                }

            val after = dao.selectAll().associateBy { it.id }
            db.close()
            assertEquals(2, count)
            assertEquals(listOf(1, 2, 4, 5, 7, 8), saved)
            assertEquals("/folder/1.jpg", after.getValue(1).customCoverPath)
            assertEquals("/folder/2.jpg", after.getValue(2).customCoverPath)
            assertEquals("user", after.getValue(1).customCoverOrigin)
            assertEquals("user", after.getValue(2).customCoverOrigin)
            assertNull(after.getValue(3).customCoverPath)
            assertTrue(after.getValue(3).isManualMatch)
            assertEquals("/mine.jpg", after.getValue(4).customCoverPath)
            assertNull(after.getValue(5).customCoverPath)
            assertFalse(6 in after)
            assertNull(after.getValue(7).customCoverPath)
            assertEquals("https://chosen", after.getValue(7).coverFrontUrl)
            assertFalse(8 in after)
        }
}
