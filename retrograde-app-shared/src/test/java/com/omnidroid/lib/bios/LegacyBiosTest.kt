package com.omnidroid.lib.bios

import android.content.Context
import android.content.ContextWrapper
import com.omnidroid.lib.library.GameSystem
import com.omnidroid.lib.library.db.entity.Game
import com.omnidroid.lib.storage.DirectoriesManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], manifest = Config.NONE)
class LegacyBiosTest {
    @get:Rule val temporary = TemporaryFolder()
    private val context: Context get() =
        object : ContextWrapper(null) {
            override fun getFilesDir() = temporary.root
        }
    private val directories get() = DirectoriesManager(context)

    private fun missing(id: String): List<String> {
        val game =
            Game(
                fileName = "game",
                fileUri = "file:///game",
                title = "Game",
                systemId = id,
                developer = null,
                coverFrontUrl = null,
                lastIndexedAt = 0,
            )
        return BiosManager(directories).getMissingBiosFiles(GameSystem.findById(id).systemCoreConfigs.single(), game)
    }

    @Test fun msx2RequiresBothRomsEvenWhenOneIsAlreadyPresent() {
        assertEquals(listOf("MSX2.ROM", "MSX2EXT.ROM"), missing("msx2"))
        File(directories.getSystemDirectory(), "MSX2.ROM").writeText("present")
        assertEquals(listOf("MSX2EXT.ROM"), missing("msx2"))
        File(directories.getSystemDirectory(), "MSX2EXT.ROM").writeText("present")
        assertTrue(missing("msx2").isEmpty())
    }

    @Test fun operaUsesTheEmbeddedBootRomWithoutExternalFirmware() {
        assertTrue(missing("3do").isEmpty())
        val config = GameSystem.findById("3do").systemCoreConfigs.single()
        assertEquals("opera-boot-internal", config.defaultSettings.single { it.key == "opera_bios" }.value)
    }

    @Test fun embeddedFirmwareDoesNotBlockBootAndRequiredFirmwareIsRecognized() {
        listOf("atari5200", "atari800", "c64", "apple2", "jaguar").forEach { assertTrue(missing(it).isEmpty()) }
        assertEquals(listOf("saturn_bios.bin"), missing("saturn"))
        assertEquals(listOf("colecovision.rom"), missing("colecovision"))
        listOf("SATURN_BIOS.BIN", "colecovision.rom", "MSX2EXT.ROM", "ATARIXL.ROM").forEach {
            assertTrue(BiosManager.isKnownBiosName(it))
        }
    }

    @Test fun importedBiosIsFoundAndSurvivesScans() {
        val bios = BiosManager(directories)

        assertEquals(listOf("MSX2.ROM"), bios.importBios("msx2.rom", "one".byteInputStream()).map { it.libretroFileName })
        assertEquals(listOf("MSX2EXT.ROM"), missing("msx2"))

        bios.deleteBiosBefore(System.currentTimeMillis() + 60_000)
        assertEquals(listOf("MSX2EXT.ROM"), missing("msx2"))

        bios.importBios("MSX2.ROM", "two".byteInputStream())
        assertEquals("two", File(directories.getSystemDirectory(), "MSX2.ROM").readText())
    }

    @Test fun importReadsEveryBiosInAZip() {
        val bytes = java.io.ByteArrayOutputStream()
        java.util.zip.ZipOutputStream(bytes).use { zip ->
            listOf("bios/MSX2.ROM", "bios/MSX2EXT.ROM", "readme.txt").forEach {
                zip.putNextEntry(java.util.zip.ZipEntry(it))
                zip.write(it.toByteArray())
                zip.closeEntry()
            }
        }
        assertEquals(2, BiosManager(directories).importBios("bios.zip", bytes.toByteArray().inputStream()).size)
        assertTrue(missing("msx2").isEmpty())
    }

    @Test fun neoGeoBiosIsInstalledWholeAndListedAsDetected() {
        val bytes = java.io.ByteArrayOutputStream()
        java.util.zip.ZipOutputStream(bytes).use { zip ->
            zip.putNextEntry(java.util.zip.ZipEntry("000-lo.lo"))
            zip.write(byteArrayOf(1, 2, 3))
            zip.closeEntry()
        }
        val bios = BiosManager(directories)

        val added = bios.importBios("NEOGEO.zip", bytes.toByteArray().inputStream())
        assertEquals(listOf("neogeo.zip"), added.map { it.libretroFileName })

        val installed = File(directories.getSystemDirectory(), "neogeo.zip")
        assertTrue(bytes.toByteArray().contentEquals(installed.readBytes()))
        val detected = kotlinx.coroutines.runBlocking { bios.getBiosInfoAsync() }.detected
        assertEquals(listOf("neogeo.zip"), detected.map { it.libretroFileName })
    }

    @Test fun unknownFilesAreNotInstalled() {
        val before = directories.getSystemDirectory().list()!!.toSet()
        assertTrue(BiosManager(directories).importBios("photo.jpg", "nope".byteInputStream()).isEmpty())
        assertEquals(before, directories.getSystemDirectory().list()!!.toSet())
    }
}
