package com.omnidroid.app.shared.savesync

import android.app.Application
import android.net.Uri
import com.omnidroid.lib.storage.DirectoriesManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File
import java.util.zip.ZipFile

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
        SaveBackupManager(context, directories).exportTo(Uri.fromFile(archive))

        val expectedEntries =
            savePaths.map { "saves/$it" }.toSet() +
                setOf(
                    "manifest.json",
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
        assertTrue(cacheFiles.all { it.isFile })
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
