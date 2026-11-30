package com.omnidroid.lib.core

import com.omnidroid.lib.library.CoreID
import com.omnidroid.lib.library.GameSystem
import com.omnidroid.lib.library.MetaSystemID
import com.omnidroid.lib.library.SystemID
import com.omnidroid.lib.ra.RaCoreCatalog
import com.omnidroid.lib.saves.SaveConsoleFolders
import com.omnidroid.touchinput.radial.settings.TouchControllerID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OpenCdiSupportTest {
    @Test fun cdiHasRealPathsArmOnlyAvailabilityAndFrontendManagedSaves() {
        val system = GameSystem.findById("cdi")
        val config = system.systemCoreConfigs.single()
        assertEquals(CoreID.OPENCDI, config.coreID)
        assertEquals(setOf("arm64-v8a", "armeabi-v7a"), config.supportedOnlyArchitectures)
        assertEquals(setOf(0), config.controllerConfigs.keys)
        assertEquals(
            TouchControllerID.CDI,
            config.controllerConfigs
                .getValue(0)
                .single()
                .touchControllerID,
        )
        assertTrue(
            config.controllerConfigs
                .getValue(0)
                .single()
                .hasAnalogStick,
        )
        assertFalse(config.supportsLibretroVFS)
        assertFalse(system.hasMultiDiskSupport)
        assertTrue(config.statesSupported)
        assertEquals("per_game", config.defaultSettings.single { it.key == "opencdi_nvram_mode" }.value)
        assertEquals(MetaSystemID.CDI, MetaSystemID.fromSystemID(SystemID.CDI))
        assertEquals("CD-i", SaveConsoleFolders.forSystem(SystemID.CDI))
        assertEquals(listOf("cdi"), SliceCatalog.forCore(CoreID.OPENCDI).map { it.id })
        assertFalse(RaCoreCatalog.resolve(CoreID.OPENCDI, SystemID.CDI).supported)
    }
}
