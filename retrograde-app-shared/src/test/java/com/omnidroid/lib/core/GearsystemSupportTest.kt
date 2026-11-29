package com.omnidroid.lib.core

import android.content.Context
import com.omnidroid.lib.launch.SystemDetector
import com.omnidroid.lib.library.CoreID
import com.omnidroid.lib.library.GameSystem
import com.omnidroid.lib.library.MetaSystemID
import com.omnidroid.lib.library.SystemID
import com.omnidroid.lib.library.scan.ByteArraySource
import com.omnidroid.lib.library.scan.Detection
import com.omnidroid.lib.library.scan.DetectionRules
import com.omnidroid.lib.library.scan.FolderHints
import com.omnidroid.lib.library.scan.ScanInput
import com.omnidroid.lib.ra.RaCoreCatalog
import com.omnidroid.lib.saves.SaveConsoleFolders
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], manifest = Config.NONE)
class GearsystemSupportTest {
    @Test
    fun detectsLooseAndArchivedSg1000GamesAndLaunchHints() {
        val rom = ByteArray(32768) { 0x42 }
        listOf("game.sg", "game.mv", "game.bin", "game.rom").forEach { name ->
            val detection =
                DetectionRules.identify(
                    ScanInput(name, rom.size.toLong(), "roms/Sega SG-1000/$name", {
                        ByteArraySource(rom)
                    }),
                )
            assertEquals(SystemID.SG1000, (detection as Detection.Ready).system)
        }
        val archive =
            ByteArrayOutputStream()
                .also { output ->
                    ZipOutputStream(output).use { zip ->
                        zip.putNextEntry(ZipEntry("game.sg"))
                        zip.write(rom)
                        zip.closeEntry()
                    }
                }.toByteArray()
        val detection =
            DetectionRules.identify(
                ScanInput("game.zip", archive.size.toLong(), null, {
                    ByteArraySource(archive)
                }),
            )
        assertEquals(SystemID.SG1000, (detection as Detection.Ready).system)
        assertEquals(SystemID.SG1000, SystemDetector.detectSystem("sg")?.id)
        assertEquals(SystemID.SG1000, SystemDetector.detectSystem("bin", "SG-1000")?.id)
        assertEquals(SystemID.SG1000, FolderHints.system("games/sg-1000/game.sg"))
    }

    @Test
    fun selectionPersistsIndependentlyAndKeepsGenesisPlusGxAsDefault() =
        runBlocking {
            val context: Context = RuntimeEnvironment.getApplication()
            val preferences = context.getSharedPreferences("gearsystem-selection", Context.MODE_PRIVATE)
            preferences.edit().clear().commit()
            val sms = GameSystem.findById("sms")
            val gg = GameSystem.findById("gg")
            assertEquals(listOf(CoreID.GENESIS_PLUS_GX, CoreID.GEARSYSTEM), sms.systemCoreConfigs.map { it.coreID })
            assertEquals(listOf(CoreID.GENESIS_PLUS_GX, CoreID.GEARSYSTEM), gg.systemCoreConfigs.map { it.coreID })
            CoresSelection { preferences }.updateCoreConfigForSystem(sms, CoreID.GEARSYSTEM)
            val reopened = CoresSelection { preferences }
            assertEquals(CoreID.GEARSYSTEM, reopened.getCoreConfigForSystem(sms).coreID)
            assertEquals(CoreID.GENESIS_PLUS_GX, reopened.getCoreConfigForSystem(gg).coreID)
            assertEquals(CoreID.GEARSYSTEM, reopened.getCoreConfigForSystem(GameSystem.findById("sg1000")).coreID)
        }

    @Test
    fun consoleHasControlsMetadataSavesAndAchievements() {
        val system = GameSystem.findById("sg1000")
        val config = system.systemCoreConfigs.single()
        assertEquals(setOf(0, 1), config.controllerConfigs.keys)
        assertEquals("SG-1000 / Multivision", config.defaultSettings.single().value)
        assertEquals(MetaSystemID.SG1000, MetaSystemID.fromSystemID(system.id))
        assertEquals("SG-1000", SaveConsoleFolders.forSystem(system.id))
        assertEquals(setOf("sg1000", "sms", "gg"), SliceCatalog.forCore(CoreID.GEARSYSTEM).map { it.id }.toSet())
        listOf(SystemID.SG1000 to 33, SystemID.SMS to 11, SystemID.GG to 15).forEach { (id, console) ->
            val ra = RaCoreCatalog.resolve(CoreID.GEARSYSTEM, id)
            assertTrue(ra.supported)
            assertEquals(console, ra.consoleId)
        }
    }
}
