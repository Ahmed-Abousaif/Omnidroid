package com.omnidroid.lib.core

import com.omnidroid.lib.library.CoreID
import com.omnidroid.lib.library.GameSystem
import com.omnidroid.lib.library.SystemID
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class SliceCatalogTest {
    @Test
    fun installedSliceWithTheSameChecksumIsNotFetchedAgain() {
        assertTrue(
            !SliceCatalog.needsInstall("abc", SliceCatalog.SCHEMA_VERSION, "abc", SliceCatalog.SCHEMA_VERSION),
        )
        assertTrue(SliceCatalog.needsInstall("abc", SliceCatalog.SCHEMA_VERSION, "def", SliceCatalog.SCHEMA_VERSION))
        assertTrue(!SliceCatalog.needsInstall(null, null, "abc", 99))
    }

    /** A database that was never published shows up in the app as one that keeps failing to download. */
    @Test
    fun everyPublishedDatabaseExists() {
        val coresRoot = File("../omnidroid-cores")
        if (!File(coresRoot, "bundled-cores").exists()) return
        SliceCatalog.slices.filter { it.published }.forEach { slice ->
            assertTrue(
                "${slice.id} has no database",
                slice.cores.any { core ->
                    val manifest =
                        File(coresRoot, "omnidroid_core_$core/src/main/assets/libretro-db/$core/manifest.json")
                    manifest.isFile && manifest.readText().contains("\"sliceId\":\"${slice.id}\"")
                },
            )
        }
    }

    @Test
    fun everyConsoleCoreHasASlice() {
        val coresRoot = File("../omnidroid-cores")
        if (!coresRoot.exists()) return
        GameSystem.all().forEach { system ->
            val slice = SliceCatalog.slices.firstOrNull { system.id.dbname in it.systems } ?: return@forEach
            system.systemCoreConfigs.forEach { config ->
                // mGBA plays Game Boy Color tilt cartridges only; Gambatte, installed with it, brings the database.
                if (config.coreID == CoreID.MGBA && system.id == SystemID.GBC) return@forEach
                assertTrue(
                    "${system.id.dbname} missing from ${config.coreID.coreName}",
                    config.coreID.coreName in slice.cores,
                )
                val manifest =
                    File(
                        coresRoot,
                        "omnidroid_core_${config.coreID.coreName}/src/main/assets/libretro-db/${config.coreID.coreName}/manifest.json",
                    )
                if (manifest.exists()) {
                    assertTrue(manifest.readText().contains("\"sliceId\":\"${slice.id}\""))
                }
            }
        }
    }
}
