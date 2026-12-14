package com.omnidroid.lib.core

import android.content.SharedPreferences
import com.omnidroid.lib.library.CoreID
import com.omnidroid.lib.library.ExposedSetting
import com.omnidroid.lib.library.GameSystem
import com.omnidroid.lib.library.SystemCoreConfig
import com.omnidroid.lib.library.SystemID
import dagger.Lazy
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import java.lang.reflect.Proxy

class CoreVariablesManagerTest {
    /** Preferences holding [saved]: [CoreVariablesManager] only reads `getAll`. */
    private fun prefs(saved: Map<String, Any>) =
        Proxy.newProxyInstance(javaClass.classLoader, arrayOf(SharedPreferences::class.java)) { _, method, _ ->
            if (method.name == "getAll") saved else throw UnsupportedOperationException(method.name)
        } as SharedPreferences

    private fun options(
        system: SystemID,
        config: SystemCoreConfig,
        saved: Map<String, Any> = emptyMap(),
        vulkan11Supported: Boolean = true,
    ): Map<String, String> =
        runBlocking {
            CoreVariablesManager(Lazy { prefs(saved) }, vulkan11Supported)
                .getOptionsForCore(system, config)
                .associate { it.key to it.value }
        }

    private fun saved(
        system: SystemID,
        key: String,
        value: Any,
    ) = CoreVariablesManager.computeSharedPreferenceKey(key, system.dbname) to value

    private fun config(
        defaults: List<CoreVariable> = emptyList(),
        exposed: List<String> = emptyList(),
        advanced: List<String> = emptyList(),
    ) = SystemCoreConfig(
        coreID = CoreID.SNES9X,
        controllerConfigs = hashMapOf(),
        exposedSettings = exposed.map { ExposedSetting(it, 0) },
        exposedAdvancedSettings = advanced.map { ExposedSetting(it, 0) },
        defaultSettings = defaults,
    )

    @Test
    fun defaultsApplyWhenNothingIsSaved() {
        val result = options(SystemID.SNES, config(defaults = listOf(CoreVariable("speed", "1"))))
        assertEquals("1", result["speed"])
    }

    @Test
    fun savedValuesReplaceDefaults() {
        val config = config(defaults = listOf(CoreVariable("speed", "1")), exposed = listOf("speed"))
        assertEquals("2", options(SystemID.SNES, config, mapOf(saved(SystemID.SNES, "speed", "2")))["speed"])
    }

    @Test
    fun advancedSettingsAreSavedToo() {
        val config = config(advanced = listOf("frameskip"))
        assertEquals("3", options(SystemID.SNES, config, mapOf(saved(SystemID.SNES, "frameskip", "3")))["frameskip"])
    }

    @Test
    fun switchesBecomeEnabledOrDisabled() {
        val config = config(exposed = listOf("on", "off"))
        val saved = mapOf(saved(SystemID.SNES, "on", true), saved(SystemID.SNES, "off", false))
        val result = options(SystemID.SNES, config, saved)
        assertEquals("enabled", result["on"])
        assertEquals("disabled", result["off"])
    }

    @Test
    fun onlyThisSystemsExposedSettingsAreRead() {
        val config = config(exposed = listOf("speed"))
        val saved = mapOf(saved(SystemID.SNES, "hidden", "x"), saved(SystemID.NES, "speed", "9"))
        val result = options(SystemID.SNES, config, saved)
        assertFalse("hidden" in result)
        assertFalse("speed" in result)
    }

    @Test
    fun n64WideResolutionFollowsTheChosenOne() {
        val config = config(exposed = listOf("mupen64plus-43screensize"))
        val saved = mapOf(saved(SystemID.N64, "mupen64plus-43screensize", "640x480"))
        assertEquals("960x540", options(SystemID.N64, config, saved)["mupen64plus-169screensize"])
        assertEquals("640x360", options(SystemID.N64, config)["mupen64plus-169screensize"])
    }

    @Test
    fun dolphinAudioCallbackIsAlwaysOff() {
        val config = config(defaults = listOf(CoreVariable("dolphin_call_back_audio_method", "1")))
        assertEquals("0", options(SystemID.GAMECUBE, config)["dolphin_call_back_audio_method"])
        assertEquals("0", options(SystemID.WII, config)["dolphin_call_back_audio_method"])
    }

    @Test
    fun gameBoySoundDefaultsAllowAStoredOffChoice() {
        val smoothing = "omnidroid_gambatte_smooth_sound"
        for (system in listOf(SystemID.GB, SystemID.GBC)) {
            val gambatte = GameSystem.findById(system.dbname).systemCoreConfigs.first { it.coreID == CoreID.GAMBATTE }
            val defaults = options(system, gambatte)
            assertEquals("sinc", defaults["gambatte_audio_resampler"])
            assertEquals("on", defaults[smoothing])
            assertEquals("off", options(system, gambatte, mapOf(saved(system, smoothing, "off")))[smoothing])
        }

        val gba = SystemID.GBA
        val mgba = GameSystem.findById(gba.dbname).systemCoreConfigs.first { it.coreID == CoreID.MGBA }
        val lowPass = "mgba_audio_low_pass_filter"
        val defaults = options(gba, mgba)
        assertEquals("enabled", defaults[lowPass])
        assertEquals("60", defaults["mgba_audio_low_pass_range"])
        assertEquals("disabled", options(gba, mgba, mapOf(saved(gba, lowPass, false)))[lowPass])
    }

    private val azahar =
        GameSystem.findById(SystemID.NINTENDO_3DS.dbname).systemCoreConfigs.first { it.coreID == CoreID.AZAHAR }

    @Test
    fun azaharDefaultsToVulkan() {
        assertEquals("Vulkan", options(SystemID.NINTENDO_3DS, azahar)["citra_graphics_api"])
    }

    @Test
    fun azaharFallsBackToOpenGlWithoutVulkan11() {
        assertEquals("OpenGL", options(SystemID.NINTENDO_3DS, azahar, vulkan11Supported = false)["citra_graphics_api"])
    }

    @Test
    fun azaharKeepsASavedOpenGlChoice() {
        val saved = mapOf(saved(SystemID.NINTENDO_3DS, "citra_graphics_api", "OpenGL"))
        assertEquals("OpenGL", options(SystemID.NINTENDO_3DS, azahar, saved)["citra_graphics_api"])
    }

    @Test
    fun azaharUsesOpenGlWhenSavedVulkanIsUnsupported() {
        val saved = mapOf(saved(SystemID.NINTENDO_3DS, "citra_graphics_api", "Vulkan"))
        val result = options(SystemID.NINTENDO_3DS, azahar, saved, vulkan11Supported = false)
        assertEquals("OpenGL", result["citra_graphics_api"])
    }
}
