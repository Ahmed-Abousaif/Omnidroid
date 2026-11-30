package com.omnidroid.lib.core

import android.content.SharedPreferences
import com.omnidroid.lib.library.CoreID
import com.omnidroid.lib.library.GameSystem
import com.omnidroid.lib.library.SystemID
import dagger.Lazy
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import java.lang.reflect.Proxy

class CoreVariablesManagerTest {
    private val azahar =
        GameSystem.findById(SystemID.NINTENDO_3DS.dbname).systemCoreConfigs.first { it.coreID == CoreID.AZAHAR }

    private fun graphicsApi(
        vulkanSupported: Boolean,
        savedRenderer: String? = null,
    ): String =
        runBlocking {
            val key =
                CoreVariablesManager.computeSharedPreferenceKey(
                    "citra_graphics_api",
                    SystemID.NINTENDO_3DS.dbname,
                )
            val settings = if (savedRenderer != null) mapOf(key to savedRenderer) else emptyMap()
            val prefs =
                Proxy.newProxyInstance(javaClass.classLoader, arrayOf(SharedPreferences::class.java)) { _, method, _ ->
                    if (method.name == "getAll") settings else throw UnsupportedOperationException(method.name)
                } as SharedPreferences
            CoreVariablesManager(Lazy { prefs }, vulkanSupported)
                .getOptionsForCore(SystemID.NINTENDO_3DS, azahar)
                .first { it.key == "citra_graphics_api" }
                .value
        }

    @Test
    fun azaharDefaultsToVulkan() {
        assertEquals("Vulkan", graphicsApi(vulkanSupported = true))
    }

    @Test
    fun azaharFallsBackToOpenGlWithoutVulkan() {
        assertEquals("OpenGL", graphicsApi(vulkanSupported = false))
    }

    @Test
    fun azaharHonorsSavedOpenGlOnVulkanDevice() {
        assertEquals("OpenGL", graphicsApi(vulkanSupported = true, savedRenderer = "OpenGL"))
    }

    @Test
    fun azaharUsesOpenGlWhenSavedVulkanIsUnsupported() {
        assertEquals("OpenGL", graphicsApi(vulkanSupported = false, savedRenderer = "Vulkan"))
    }
}
