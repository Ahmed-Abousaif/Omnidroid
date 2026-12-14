package com.omnidroid.app.testing

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.omnidroid.app.shared.vita.Vita3kBridge
import com.omnidroid.app.shared.vita.Vita3kNative
import com.omnidroid.lib.backend.vita.VitaBackendDescriptor
import com.omnidroid.lib.backend.vita.VitaOptions
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Loads the engine-only Vita library on a device. Optional instrumentation arguments:
 * `vitaFirmware` (PSVUPDAT.PUP) and `vitaGame` (.vpk/.zip), paths readable by the debug app.
 */
@RunWith(AndroidJUnit4::class)
class VitaNativeSmokeTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val arguments = InstrumentationRegistry.getArguments()

    @Test
    fun initializesWithBundledAssetsAndCuratedSettings() {
        Vita3kBridge.withDataAccess(context) {
            Vita3kBridge.initialize(context)
            val assets = File(VitaBackendDescriptor.baseDir(context), "assets")
            assertTrue(File(assets, "shaders-builtin").isDirectory)
            assertTrue(File(assets, ".omnidroid-assets").isFile)
            assertFalse(Vita3kNative.supportsSnapshots())
            for (option in VitaOptions.all.filterNot { it.engineKey.startsWith("host.") }) {
                assertTrue(option.key, Vita3kNative.setting(option.engineKey, option.json(option.default)))
                val stored = Vita3kNative.settings(option.engineKey)
                val expected = option.json(option.default)
                if (option.kind == VitaOptions.Kind.NUMBER) {
                    assertEquals(option.key, expected.toDouble(), stored!!.toDouble(), 0.0001)
                } else {
                    assertEquals(option.key, expected, stored)
                }
            }
            assertTrue(Vita3kNative.setting("host.touch-mode", "0"))
            assertFalse("Omnidroid owns the audio backend", Vita3kNative.setting("audio-backend", "\"SDL\""))
            val firmware = JSONObject(Vita3kNative.settings("firmware")!!)
            assertTrue(firmware.has("main") && firmware.has("font"))
        }
    }

    @Test
    fun installsSuppliedFirmwareAndGame() {
        val firmware = arguments.getString("vitaFirmware")
        val game = arguments.getString("vitaGame")
        org.junit.Assume.assumeTrue("Pass vitaFirmware/vitaGame to run", firmware != null || game != null)
        firmware?.let {
            val message =
                Vita3kBridge.install(
                    context,
                    android.net.Uri.fromFile(File(it)),
                    VitaBackendDescriptor.OPERATION_FIRMWARE,
                ) {
                }
            assertTrue(message, VitaBackendDescriptor.firmwareInstalled(context))
        }
        game?.let {
            val titleId = Vita3kBridge.ensureInstalled(context, android.net.Uri.fromFile(File(it)))
            assertTrue(Vita3kBridge.installedApps().any { app -> app.titleId == titleId })
        }
    }
}
