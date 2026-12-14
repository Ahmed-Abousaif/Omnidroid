package com.omnidroid.app.shared.savesync

import kotlinx.coroutines.runBlocking
import android.app.Application
import android.net.Uri
import com.omnidroid.lib.preferences.SharedPreferencesHelper
import com.omnidroid.lib.storage.DirectoriesManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [28], manifest = Config.NONE)
class SaveBackupManagerTest {
    @get:Rule
    val temporary = TemporaryFolder()

    @Test
    fun exportSkipsShaderCachesAndKeepsSaveData() {
        val context = RuntimeEnvironment.getApplication()
        val directories = DirectoriesManager(context)
        val saves = directories.getSavesDirectory()
        val cacheFiles =
            listOf(
                writeFile(saves, "Azahar/shaders/vulkan/pipeline/game.bin"),
                writeFile(saves, "Cemu/cache/shaderCache/transferable/game.bin"),
                writeFile(saves, "Citra/shaders/opengl/transferable/game.bin"),
                writeFile(saves, "User/Cache/Shaders/game.cache"),
                writeFile(saves, "User/Cache/game.uidcache"),
                writeFile(saves, "dolphin-emu/User/Cache/Shaders/game.cache"),
                writeFile(saves, "dolphin-emu/User/Cache/game.uidcache"),
                writeFile(saves, "PSP/SYSTEM/CACHE/game.vkshadercache"),
            )
        val savePaths =
            listOf(
                "Azahar/sdmc/title/game.bin",
                "Azahar/sdmc/shaders/game.bin",
                "Cemu/mlc01/usr/save/game.dat",
                "Citra/nand/data/game.bin",
                "User/GC/card.raw",
                "User/Shaders/custom.glsl",
                "dolphin-emu/User/GC/card.raw",
                "PSP/SAVEDATA/game/DATA.BIN",
                "PSP/SYSTEM/CACHE2/data.bin",
                "PSP/SYSTEM/ppsspp.ini",
                "PPSSPP.srm",
            )
        savePaths.forEach { writeFile(saves, it) }
        writeFile(directories.getStatesDirectory(), "Azahar/shaders/game.state")
        writeFile(directories.getStatesPreviewDirectory(), "core/game.jpg")
        writeFile(directories.getProfileDirectory(), "profile.json")

        val archive = temporary.newFile("backup.zip")
        val count = runBlocking { SaveBackupManager(context, directories).exportTo(Uri.fromFile(archive)) }

        val expectedEntries =
            savePaths.map { "saves/$it" }.toSet() +
                setOf(
                    "manifest.json",
                    "settings.json",
                    "states/Azahar/shaders/game.state",
                    "state-previews/core/game.jpg",
                    "profile/profile.json",
                )
        ZipFile(archive).use { zip ->
            val actualEntries =
                zip
                    .entries()
                    .asSequence()
                    .map { it.name }
                    .toSet()
            assertEquals(expectedEntries, actualEntries)
        }
        assertEquals("The manifest and settings are not saves", expectedEntries.size - 2, count)
        assertTrue(cacheFiles.all { it.isFile })
    }

    @Test
    fun exportIncludesSavesKeptInACustomFolder() {
        val context = RuntimeEnvironment.getApplication()
        val directories = DirectoriesManager(context)
        val folder = temporary.newFolder("my-saves")
        writeFile(folder, "saves/NES/Game.srm")
        writeFile(folder, "Documents/private.txt")
        val preferences = SharedPreferencesHelper.getSaveStoragePreferences(context)
        val key = "custom_saves_folder"
        preferences.edit().putString(key, folder.absolutePath).commit()
        val archive = temporary.newFile("custom.zip")
        try {
            runBlocking { SaveBackupManager(context, directories).exportTo(Uri.fromFile(archive)) }
        } finally {
            preferences.edit().remove(key).commit()
        }

        ZipFile(archive).use { zip ->
            val names = zip.entries().asSequence().map { it.name }.toList()
            assertTrue("saves/NES/Game.srm" in names)
            assertTrue(names.none { "private" in it })
        }
    }

    @Test
    fun importIgnoresEntriesThatPointOutsideTheSaveFolders() {
        val context = RuntimeEnvironment.getApplication()
        val directories = DirectoriesManager(context)
        val archive = temporary.newFile("unsafe.zip")
        ZipOutputStream(archive.outputStream()).use { zip ->
            zip.putNextEntry(ZipEntry("saves/../../escaped.srm"))
            zip.write(byteArrayOf(1))
            zip.closeEntry()
        }
        assertEquals(0, runBlocking { SaveBackupManager(context, directories).importFrom(Uri.fromFile(archive)) })
        assertFalse(File(directories.getSavesDirectory(), "../../escaped.srm").exists())
    }

    private fun writeFile(
        directory: File,
        relativePath: String,
    ): File =
        File(directory, relativePath).apply {
            parentFile?.mkdirs()
            writeText(relativePath)
        }
}
