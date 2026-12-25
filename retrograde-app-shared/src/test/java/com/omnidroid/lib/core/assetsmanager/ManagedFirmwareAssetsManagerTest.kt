package com.omnidroid.lib.core.assetsmanager

import android.content.Context
import com.omnidroid.lib.bios.BiosManager
import com.omnidroid.lib.core.CoreAssets
import com.omnidroid.lib.core.CoreUpdater
import com.omnidroid.lib.core.GithubCoreDownloader
import com.omnidroid.lib.library.CoreID
import com.omnidroid.lib.library.GameSystem
import com.omnidroid.lib.library.SystemID
import com.omnidroid.lib.library.db.entity.Game
import com.omnidroid.lib.storage.DirectoriesManager
import kotlinx.coroutines.runBlocking
import okhttp3.ResponseBody
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import retrofit2.Response
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.zip.ZipFile

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], manifest = Config.NONE)
class ManagedFirmwareAssetsManagerTest {
    private val context: Context get() = RuntimeEnvironment.getApplication()
    private val directories get() = DirectoriesManager(context)
    private val preferences get() = context.getSharedPreferences("managed-firmware-test", Context.MODE_PRIVATE)
    private val packages = File("../omnidroid-cores/assets")

    private fun archive(profile: FirmwarePackage) = File(packages, "${profile.archiveName}.zip")

    private class PackageApi(
        private val bytes: ByteArray,
    ) : CoreUpdater.CoreManagerApi {
        val requests = mutableListOf<String>()
        var fail = false

        override suspend fun downloadFile(url: String) = downloadZip(url)

        override suspend fun downloadZip(url: String): Response<ResponseBody> {
            requests += url
            if (fail) throw IOException("Offline")
            return Response.success(bytes.toResponseBody())
        }
    }

    @Before fun prepare() {
        directories.getSystemDirectory().deleteRecursively()
        preferences.edit().clear().commit()
    }

    @After fun clean() {
        directories.getSystemDirectory().deleteRecursively()
    }

    @Test fun allPackagesContainExactlyTheExpectedVerifiedFirmware() {
        FirmwarePackage.entries.forEach { profile ->
            ZipFile(archive(profile)).use { zip ->
                assertEquals(
                    profile.files.keys,
                    zip
                        .entries()
                        .asSequence()
                        .map { it.name }
                        .toSet(),
                )
                profile.files.forEach { (name, spec) ->
                    val data = zip.getInputStream(zip.getEntry(name)).use { it.readBytes() }
                    assertEquals(spec.size, data.size.toLong())
                    assertEquals(spec.md5, md5(data))
                }
            }
        }
        listOf(CoreID.YABASANSHIRO, CoreID.GEARCOLECO, CoreID.FMSX, CoreID.FCEUMM, CoreID.FBNEO).forEach {
            assertTrue(CoreAssets.hasAssets(it))
            assertTrue(CoreID.getAssetManager(it) is ManagedFirmwareAssetsManager)
        }
    }

    @Test fun geargrafxAndBeetleAreSelectableOnBothPcEngineSystems() {
        val cartridge = GameSystem.findById(SystemID.PC_ENGINE.dbname).systemCoreConfigs
        val cd = GameSystem.findById(SystemID.PC_ENGINE_CD.dbname).systemCoreConfigs
        assertEquals(listOf(CoreID.MEDNAFEN_PCE_FAST, CoreID.GEARGRAFX), cartridge.map { it.coreID })
        assertEquals(listOf(CoreID.GEARGRAFX, CoreID.MEDNAFEN_PCE_FAST), cd.map { it.coreID })
        assertTrue(cartridge.all { it.requiredBIOSFiles.isEmpty() })
        assertTrue(cd.all { it.requiredBIOSFiles == listOf("syscard3.pce") })
        assertTrue(cd.all { CoreAssets.assetCore(it.coreID) == CoreID.GEARGRAFX })
    }

    @Test fun onlyGeargrafxDiscGamesOfferTheCdRomModel() {
        fun settings(system: SystemID) =
            GameSystem.findById(system.dbname).systemCoreConfigs.associate { config ->
                config.coreID to config.exposedSettings.associate { it.key to it.values.map { value -> value.key } }
            }

        val models = listOf("Auto", "Standard", "Super CD-ROM", "Arcade CD-ROM")
        val disc = settings(SystemID.PC_ENGINE_CD)
        assertEquals(mapOf("geargrafx_cdrom_type" to models), disc[CoreID.GEARGRAFX])
        assertEquals(emptyMap<String, List<String>>(), disc[CoreID.MEDNAFEN_PCE_FAST])
        assertTrue(settings(SystemID.PC_ENGINE).values.all { it.isEmpty() })
    }

    @Test fun everyPackageInstallsAndSurvivesLibraryBiosPruning() =
        runBlocking {
            FirmwarePackage.entries.forEach { profile ->
                val manager = ManagedFirmwareAssetsManager(profile)
                val api = PackageApi(archive(profile).readBytes())
                manager.retrieveAssetsIfNeeded(api, directories, preferences)
                val downloadUrl =
                    "https://raw.githubusercontent.com/Ahmed-Abousaif/OmnidroidCores/" +
                        "${GithubCoreDownloader.CORES_VERSION}/assets/${profile.archiveName}.zip"
                assertEquals(if (hasBundledArchive(profile)) emptyList() else listOf(downloadUrl), api.requests)
                assertTrue(manager.isReady(directories))
                profile.files.keys.forEach { File(directories.getSystemDirectory(), it).setLastModified(1000) }
            }
            BiosManager(directories).deleteBiosBefore(System.currentTimeMillis())
            FirmwarePackage.entries.forEach { assertTrue(ManagedFirmwareAssetsManager(it).isReady(directories)) }
            listOf("saturn", "colecovision", "msx", "msx2").forEach { id ->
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
                assertTrue(
                    BiosManager(
                        directories,
                    ).getMissingBiosFiles(GameSystem.findById(id).systemCoreConfigs.single(), game).isEmpty(),
                )
            }
        }

    @Test fun missingAndCorruptFirmwareAreRepairedFromTheCacheOffline() =
        runBlocking {
            FirmwarePackage.entries.forEach { profile ->
                val api = PackageApi(archive(profile).readBytes())
                val manager = ManagedFirmwareAssetsManager(profile)
                manager.retrieveAssetsIfNeeded(api, directories, preferences)
                File(directories.getSystemDirectory(), profile.files.keys.first()).delete()
                api.fail = true
                manager.retrieveAssetsIfNeeded(api, directories, preferences)
                File(directories.getSystemDirectory(), profile.files.keys.first()).writeText("corrupt")
                manager.retrieveAssetsIfNeeded(api, directories, preferences)
                assertTrue(manager.isReady(directories))
                assertEquals(if (hasBundledArchive(profile)) 0 else 1, api.requests.size)
            }
        }

    private fun hasBundledArchive(profile: FirmwarePackage): Boolean =
        profile.bundled && "${profile.archiveName}.zip" in context.assets.list("").orEmpty()

    @Test fun uninstallPreservesPreexistingImportsAndUserReplacements() =
        runBlocking {
            val profile = FirmwarePackage.MSX
            val imported = File(directories.getSystemDirectory(), "MSX.ROM")
            ZipFile(archive(profile)).use { zip ->
                imported.writeBytes(zip.getInputStream(zip.getEntry(imported.name)).use { it.readBytes() })
            }
            val manager = ManagedFirmwareAssetsManager(profile)
            manager.retrieveAssetsIfNeeded(PackageApi(archive(profile).readBytes()), directories, preferences)
            val replacement = File(directories.getSystemDirectory(), "MSX2.ROM").apply { writeText("User replacement") }
            manager.clearAssets(directories, preferences)
            assertEquals(profile.files.getValue(imported.name).md5, md5(imported.readBytes()))
            assertEquals("User replacement", replacement.readText())
            assertFalse(File(directories.getSystemDirectory(), "MSX2EXT.ROM").exists())
        }

    @Test fun neoGeoBiosReplacesOldPlaceholderAndIsDetected() =
        runBlocking {
            val manager = ManagedFirmwareAssetsManager(FirmwarePackage.NEO_GEO)
            val api = PackageApi(archive(FirmwarePackage.NEO_GEO).readBytes())
            val installed = File(directories.getSystemDirectory(), "neogeo.zip")
            val bios = BiosManager(directories)

            installed.parentFile?.mkdirs()
            installed.writeText("old placeholder")
            assertFalse(manager.isReady(directories))

            manager.retrieveAssetsIfNeeded(api, directories, preferences)
            val downloadUrl =
                "https://raw.githubusercontent.com/Ahmed-Abousaif/OmnidroidCores/" +
                    "${GithubCoreDownloader.CORES_VERSION}/assets/neo-geo.zip"
            assertEquals(
                if (hasBundledArchive(FirmwarePackage.NEO_GEO)) emptyList() else listOf(downloadUrl),
                api.requests,
            )
            assertTrue(manager.isReady(directories))
            assertTrue(bios.getBiosInfoAsync().detected.any { it.libretroFileName == "neogeo.zip" })

            manager.clearAssets(directories, preferences)
            assertFalse(installed.exists())
            assertFalse(manager.isReady(directories))
        }

    @Test fun invalidRefreshKeepsTheWorkingInstallation() =
        runBlocking {
            val profile = FirmwarePackage.SATURN
            val manager = ManagedFirmwareAssetsManager(profile)
            manager.retrieveAssetsIfNeeded(PackageApi(archive(profile).readBytes()), directories, preferences)
            assertTrue(
                runCatching {
                    manager.retrieveAssetsIfNeeded(
                        PackageApi("bad archive".toByteArray()),
                        directories,
                        preferences,
                        true,
                    )
                }.isFailure,
            )
            assertTrue(manager.isReady(directories))
        }

    private fun md5(bytes: ByteArray) =
        MessageDigest.getInstance("MD5").digest(bytes).joinToString("") {
            "%02x".format(it)
        }
}
