package com.omnidroid.lib.core

import android.content.Context
import android.content.SharedPreferences
import com.omnidroid.lib.library.CoreID
import com.omnidroid.lib.library.GameSystem
import com.omnidroid.lib.library.MetaSystemID
import com.omnidroid.lib.library.SystemID
import com.omnidroid.lib.library.db.entity.Game
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], manifest = Config.NONE)
class CoreOverridesTest {
    private lateinit var preferences: SharedPreferences
    private lateinit var coresSelection: CoresSelection
    private val gbc = GameSystem.findById(SystemID.GBC.dbname)

    @Before
    fun setUp() {
        val context = RuntimeEnvironment.getApplication()
        preferences = context.getSharedPreferences("core_overrides_test", Context.MODE_PRIVATE)
        preferences.edit().clear().commit()
        val selection = context.getSharedPreferences("core_selection_test", Context.MODE_PRIVATE)
        selection.edit().clear().commit()
        coresSelection = CoresSelection { selection }
    }

    @Test
    fun detectsTheMbc7CartridgeType() {
        assertTrue(CoreOverrides.isMbc7Header(header(0x22)))
        assertFalse(CoreOverrides.isMbc7Header(header(0x1B)))
        assertFalse(CoreOverrides.isMbc7Header(header(0x00)))
        assertFalse(CoreOverrides.isMbc7Header(ByteArray(0x147)))
        assertFalse(CoreOverrides.isMbc7Header(ByteArray(0)))
    }

    @Test
    fun knownTiltTitlesBackUpAnUnreadableHeader() {
        assertTrue(CoreOverrides.isKnownTiltTitle("Kirby Tilt 'n' Tumble"))
        assertTrue(CoreOverrides.isKnownTiltTitle("Kirby Tilt n Tumble (USA).gbc"))
        assertTrue(CoreOverrides.isKnownTiltTitle("Command Master (Japan)"))
        assertTrue(CoreOverrides.isKnownTiltTitle("Koro Koro Kirby (Japan)"))
        assertFalse(CoreOverrides.isKnownTiltTitle("Kirby's Dream Land 2"))
        assertFalse(CoreOverrides.isKnownTiltTitle(null))
    }

    @Test
    fun onlyGameBoyColorTiltCartridgesAreSentToMgba() {
        assertEquals(CoreID.MGBA, CoreOverrides.overrideCore(SystemID.GBC, isTiltCartridge = true))
        assertNull(CoreOverrides.overrideCore(SystemID.GBC, isTiltCartridge = false))
        assertNull(CoreOverrides.overrideCore(SystemID.GBA, isTiltCartridge = true))
    }

    @Test
    fun gambatteStaysTheGameBoyColorDefaultAndMgbaIsTheSecondCore() {
        assertEquals(listOf(CoreID.GAMBATTE, CoreID.MGBA), gbc.systemCoreConfigs.map { it.coreID })
        assertEquals(CoreID.GAMBATTE, runBlocking { coresSelection.getCoreConfigForSystem(gbc) }.coreID)
    }

    @Test
    fun launcherPicksMgbaForMbc7AndGambatteOtherwise() =
        runBlocking {
            val tilt = overrides { header(0x22) }.choose(game(1), gbc, coresSelection)
            assertEquals(CoreID.MGBA, tilt.coreConfig.coreID)
            assertTrue(tilt.overridden)

            val normal = overrides { header(0x1B) }.choose(game(2), gbc, coresSelection)
            assertEquals(CoreID.GAMBATTE, normal.coreConfig.coreID)
            assertFalse(normal.overridden)
        }

    @Test
    fun otherSystemsNeverReadTheRom() =
        runBlocking {
            var reads = 0
            val gba = GameSystem.findById(SystemID.GBA.dbname)
            val overrides =
                overrides {
                    reads++
                    header(0x22)
                }
            assertNull(overrides.forGame(game(3, system = "gba"), gba))
            assertEquals(0, reads)
        }

    @Test
    fun theHeaderIsReadOncePerGameFile() =
        runBlocking {
            var reads = 0
            val overrides =
                overrides {
                    reads++
                    header(0x22)
                }
            assertTrue(overrides.isTiltCartridge(game(4)))
            assertTrue(overrides.isTiltCartridge(game(4)))
            assertEquals(1, reads)

            // A replaced file is read again.
            assertTrue(overrides.isTiltCartridge(game(4, lastModified = 99L)))
            assertEquals(2, reads)
        }

    @Test
    fun aNegativeAnswerIsCachedToo() =
        runBlocking {
            var reads = 0
            val overrides =
                overrides {
                    reads++
                    header(0x19)
                }
            assertFalse(overrides.isTiltCartridge(game(5)))
            assertFalse(overrides.isTiltCartridge(game(5)))
            assertEquals(1, reads)
        }

    @Test
    fun anUnreadableRomFallsBackToTheTitleAndIsNotCached() =
        runBlocking {
            var reads = 0
            val overrides =
                overrides {
                    reads++
                    null
                }
            assertTrue(overrides.isTiltCartridge(game(6, title = "Kirby Tilt 'n' Tumble")))
            assertFalse(overrides.isTiltCartridge(game(7, title = "Pokemon Crystal")))
            assertTrue(overrides.isTiltCartridge(game(6, title = "Kirby Tilt 'n' Tumble")))
            assertEquals(3, reads)

            val failing = overrides { error("storage unplugged") }
            assertFalse(failing.isTiltCartridge(game(8)))
        }

    @Test
    fun mgbaComesWithTheGameBoyColorConsole() {
        assertTrue(CoreID.MGBA in ConsoleManager.companionCoresFor(MetaSystemID.GBC))
        assertTrue(ConsoleManager.companionCoresFor(MetaSystemID.GB).isEmpty())
        // Removing GBA keeps mGBA while GBC is still there.
        assertTrue(
            ConsoleManager.isCoreStillNeeded(
                CoreID.MGBA,
                removing = MetaSystemID.GBA,
                remainingRegistered = setOf(MetaSystemID.GBA, MetaSystemID.GBC),
            ),
        )
        assertTrue(
            runBlocking { ConsoleManager.installCoresFor(MetaSystemID.GBC, coresSelection) }
                .containsAll(listOf(CoreID.GAMBATTE, CoreID.MGBA)),
        )
    }

    @Test
    fun looseRomsAreReadInPlaceAndArchivedOnesAreExtracted() {
        assertTrue(GameRomHeaderReader.isLooseFile("/roms/gbc/Kirby.gbc", "Kirby.gbc"))
        assertTrue(GameRomHeaderReader.isLooseFile("primary:Roms/GBC/Kirby.gbc", "Kirby.gbc"))
        assertFalse(GameRomHeaderReader.isLooseFile("/roms/gbc/Kirby.zip", "Kirby.gbc"))
        assertFalse(GameRomHeaderReader.isLooseFile("msf:1234", "Kirby.gbc"))
        assertFalse(GameRomHeaderReader.isLooseFile(null, "Kirby.gbc"))
    }

    private fun overrides(read: suspend (Game) -> ByteArray?) = CoreOverrides({ preferences }, read)

    private fun header(cartridgeType: Int) =
        ByteArray(CoreOverrides.HEADER_LENGTH).also {
            it[CoreOverrides.CARTRIDGE_TYPE_OFFSET] = cartridgeType.toByte()
        }

    private fun game(
        id: Int,
        system: String = "gbc",
        title: String = "Game $id",
        lastModified: Long = 1L,
    ) = Game(
        id = id,
        fileName = "game$id.gbc",
        fileUri = "file:///roms/game$id.gbc",
        title = title,
        systemId = system,
        developer = null,
        coverFrontUrl = null,
        lastIndexedAt = 0L,
        fileSize = 1024L,
        fileLastModified = lastModified,
    )
}
