package com.omnidroid.lib.core

import android.content.Context
import android.content.SharedPreferences
import com.omnidroid.lib.library.CoreID
import com.omnidroid.lib.library.GameSystem
import com.omnidroid.lib.library.SystemID
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.io.File

@RunWith(RobolectricTestRunner::class)
class CoreOptionNamesTest {
    private lateinit var preferences: SharedPreferences

    @Before
    fun setUp() {
        preferences =
            RuntimeEnvironment.getApplication().getSharedPreferences("options", Context.MODE_PRIVATE)
        preferences.edit().clear().commit()
    }

    private fun save(
        system: SystemID,
        vararg options: Pair<String, Any>,
    ) {
        val editor = preferences.edit()
        options.forEach { (key, value) ->
            val name = CoreVariablesManager.computeSharedPreferenceKey(key, system.dbname)
            if (value is Boolean) editor.putBoolean(name, value) else editor.putString(name, value.toString())
        }
        editor.commit()
    }

    private fun migrated(system: SystemID): Map<String, Any?> {
        CoreOptionNames.migrateSaved(preferences, system)
        return preferences.all.mapKeys { CoreVariablesManager.computeOriginalKey(it.key, system.dbname) }
    }

    @Test
    fun savedChoicesMoveToTheNewNames() {
        save(
            SystemID.DREAMCAST,
            "flycast_internal_resolution" to "1280x960",
            "flycast_cable_type" to "VGA (RGB)",
            "flycast_anisotropic_filtering" to "disabled",
            "flycast_widescreen_hack" to true,
        )
        assertEquals(
            mapOf(
                "reicast_internal_resolution" to "1280x960",
                "reicast_cable_type" to "VGA",
                "reicast_anisotropic_filtering" to "off",
                "reicast_widescreen_hack" to true,
            ),
            migrated(SystemID.DREAMCAST),
        )
    }

    @Test
    fun oneOverscanSwitchBecomesBothEdges() {
        save(SystemID.NES, "fceumm_overscan_h" to true, "fceumm_overscan_v" to false)
        assertEquals(
            mapOf(
                "fceumm_overscan_h_left" to "8",
                "fceumm_overscan_h_right" to "8",
                "fceumm_overscan_v_top" to "0",
                "fceumm_overscan_v_bottom" to "0",
            ),
            migrated(SystemID.NES),
        )
    }

    @Test
    fun valuesAreRenamedInPlaceAndOnlyOnce() {
        save(SystemID.SNES, "snes9x_blargg" to "svideo", "snes9x_mode7_hires" to "4x")
        val expected = mapOf("snes9x_blargg" to "s-video", "snes9x_mode7_hires" to "4x")
        assertEquals(expected, migrated(SystemID.SNES))
        assertEquals(expected, migrated(SystemID.SNES))
    }

    @Test
    fun aNewerChoiceIsKept() {
        save(SystemID.N64, "mupen64plus-MSAA" to "16", "mupen64plus-MultiSampling" to "2")
        assertEquals(mapOf("mupen64plus-MultiSampling" to "2"), migrated(SystemID.N64))
    }

    @Test
    fun launchingAGameSendsTheMigratedChoice() {
        save(SystemID.FBNEO, "fbneo-frameskip" to true)
        val config = GameSystem.findById(SystemID.FBNEO.dbname).systemCoreConfigs.single()
        val options =
            runBlocking { CoreVariablesManager({ preferences }, true).getOptionsForCore(SystemID.FBNEO, config) }
        assertEquals(listOf(CoreVariable("fbneo-frameskip-type", "Auto")), options)
    }

    @Test
    fun citraAndAzaharGetTheirOwnNamesForTheSharedLayout() {
        save(SystemID.NINTENDO_3DS, "citra_layout_option" to "Side by Side")
        val sent =
            GameSystem.findById(SystemID.NINTENDO_3DS.dbname).systemCoreConfigs.associate { config ->
                config.coreID to
                    runBlocking {
                        CoreVariablesManager({ preferences }, true).getOptionsForCore(SystemID.NINTENDO_3DS, config)
                    }.single { it.key == "citra_layout_option" }.value
            }
        assertEquals(mapOf(CoreID.AZAHAR to "side_by_side", CoreID.CITRA to "Side by Side"), sent)
    }

    /** An option the emulator doesn't know is ignored without an error, so nothing else would notice. */
    @Test
    fun emulatorsKnowEveryOptionTheyAreGiven() {
        assumeTrue(File(CORES).isDirectory)
        val unknown =
            GameSystem
                .all()
                .flatMap { it.systemCoreConfigs }
                .groupBy { it.coreID }
                .flatMap { (core, configs) ->
                    val library = File("$CORES/omnidroid_core_${core.coreName}/$LIBRARIES/${core.libretroFileName}")
                    val keys =
                        configs
                            .flatMap { config ->
                                (config.exposedSettings + config.exposedAdvancedSettings).map { it.key } +
                                    config.defaultSettings.map { it.key }
                            }.filterNot { key -> key in READ_BY_THE_APP || APP_PREFIXES.any(key::startsWith) }
                            // AppleWin puts its prefix in front of the names while it runs.
                            .map { it.removePrefix("applewin_") }
                            .toSet()
                    if (keys.isEmpty() || !library.isFile) return@flatMap emptyList()
                    library.readBytes().missing(keys).map { "${core.coreName}: $it" }
                }
        assertEquals(emptyList<String>(), unknown)
    }

    @Test
    fun theLibrarySearchMatchesWholeNames() {
        val binary = "\u0000snes9x_aspect\u0000".toByteArray()
        val names = setOf("snes9x_aspect", "snes9x_aspect_ratio", "snes9x")
        assertEquals(setOf("snes9x_aspect_ratio", "snes9x"), binary.missing(names))
    }

    /** The [names] that are not a whole zero-terminated text in this library. */
    private fun ByteArray.missing(names: Set<String>): Set<String> {
        val lengths = names.map { it.length }.toSet()
        val missing = names.toMutableSet()
        var start = 0
        for (index in indices) {
            if (this[index] != 0.toByte()) continue
            val length = index - start
            if (length in 1..MAX_NAME && length in lengths) missing -= String(this, start, length, Charsets.US_ASCII)
            start = index + 1
        }
        return missing
    }

    private companion object {
        const val CORES = "../omnidroid-cores"
        const val MAX_NAME = 100
        const val LIBRARIES = "src/main/jniLibs/arm64-v8a"

        /** The app picks the OpenGL or Vulkan view from these. */
        val READ_BY_THE_APP = setOf("ppsspp_rendering_backend", "dolphin_graphics_api", "cemu_graphics_api")

        /** Options of the app itself, and of the emulators it sets up without libretro options. */
        val APP_PREFIXES = listOf("omnidroid_", "ps3_", "switch_", "vita_")
    }
}
