package com.omnidroid.lib.library

import android.content.SharedPreferences
import com.omnidroid.lib.core.CoreUpdater
import com.omnidroid.lib.core.assetsmanager.CemuAssetsManager
import com.omnidroid.lib.core.assetsmanager.DolphinAssetsManager
import com.omnidroid.lib.core.assetsmanager.FirmwarePackage
import com.omnidroid.lib.core.assetsmanager.ManagedFirmwareAssetsManager
import com.omnidroid.lib.core.assetsmanager.NoAssetsManager
import com.omnidroid.lib.core.assetsmanager.PCEE2AssetsManager
import com.omnidroid.lib.core.assetsmanager.PPSSPPAssetsManager
import com.omnidroid.lib.core.assetsmanager.SegaCdAssetsManager
import com.omnidroid.lib.storage.DirectoriesManager

enum class CoreID(
    val coreName: String,
    val coreDisplayName: String,
    val libretroFileName: String,
    val buildbotName: String? = null,
) {
    STELLA(
        "stella",
        "Stella",
        "libstella_libretro_android.so",
    ),
    FCEUMM(
        "fceumm",
        "FCEUmm",
        "libfceumm_libretro_android.so",
    ),
    SNES9X(
        "snes9x",
        "Snes9x",
        "libsnes9x_libretro_android.so",
    ),
    PICODRIVE(
        "picodrive",
        "PicoDrive",
        "libpicodrive_libretro_android.so",
    ),
    GEARSYSTEM("gearsystem", "Gearsystem", "libgearsystem_libretro_android.so"),
    GENESIS_PLUS_GX(
        "genesis_plus_gx",
        "Genesis Plus GX",
        "libgenesis_plus_gx_libretro_android.so",
    ),
    GAMBATTE(
        "gambatte",
        "Gambatte",
        "libgambatte_libretro_android.so",
    ),
    MGBA(
        "mgba",
        "mGBA",
        "libmgba_libretro_android.so",
    ),
    MUPEN64_PLUS_NEXT(
        "mupen64plus_next_gles3",
        "Mupen64Plus",
        "libmupen64plus_next_gles3_libretro_android.so",
    ),
    PCSX_REARMED(
        "pcsx_rearmed",
        "PCSXReARMed",
        "libpcsx_rearmed_libretro_android.so",
    ),
    PPSSPP(
        "ppsspp",
        "PPSSPP",
        "libppsspp_libretro_android.so",
    ),
    FBNEO(
        "fbneo",
        "FBNeo",
        "libfbneo_libretro_android.so",
    ),
    MAME2003PLUS(
        "mame2003_plus",
        "MAME2003 Plus",
        "libmame2003_plus_libretro_android.so",
    ),
    MELONDS_DS(
        "melondsds",
        "melonDS DS",
        "libmelondsds_libretro_android.so",
    ),
    HANDY(
        "handy",
        "Handy",
        "libhandy_libretro_android.so",
    ),
    MEDNAFEN_PCE_FAST(
        "mednafen_pce_fast",
        "PCEFast",
        "libmednafen_pce_fast_libretro_android.so",
    ),
    GEARGRAFX("geargrafx", "Geargrafx", "libgeargrafx_libretro_android.so", buildbotName = "geargrafx"),
    PROSYSTEM(
        "prosystem",
        "ProSystem",
        "libprosystem_libretro_android.so",
    ),
    MEDNAFEN_NGP(
        "mednafen_ngp",
        "Mednafen NGP",
        "libmednafen_ngp_libretro_android.so",
    ),
    MEDNAFEN_WSWAN(
        "mednafen_wswan",
        "Beetle Cygne",
        "libmednafen_wswan_libretro_android.so",
    ),
    CITRA(
        "citra",
        "Citra",
        "libcitra_libretro_android.so",
    ),
    AZAHAR(
        "azahar",
        "Azahar",
        "libazahar_libretro_android.so",
    ),
    DOSBOX_PURE(
        "dosbox_pure",
        "DosBox Pure",
        "libdosbox_pure_libretro_android.so",
    ),
    ARMSX2(
        "armsx2",
        "ARMSX2",
        "libarmsx2_libretro_android.so",
    ),
    DOLPHIN(
        "dolphin",
        "Dolphin",
        "libdolphin_libretro_android.so",
    ),
    FLYCAST(
        "flycast",
        "Flycast",
        "libflycast_libretro_android.so",
    ),
    CEMU(
        "cemu",
        "Cemu",
        "libcemu_libretro_android.so",
    ),
    SWITCH(
        "switch",
        "Eden",
        "libyuzu-android.so",
    ),
    ARMSX3(
        "armsx3",
        "ARMSX3",
        "libomnidroid-armsx3.so",
    ),
    OPENCDI("opencdi", "OpenCDi", "libopencdi_libretro_android.so"),
    A5200("a5200", "a5200", "liba5200_libretro_android.so", buildbotName = "a5200"),
    ATARI800("atari800", "Atari800", "libatari800_libretro_android.so", buildbotName = "atari800"),
    YABASANSHIRO("yabasanshiro", "YabaSanshiro", "libyabasanshiro_libretro_android.so", buildbotName = "yabasanshiro"),
    OPERA("opera", "Opera", "libopera_libretro_android.so", buildbotName = "opera"),
    GEARCOLECO("gearcoleco", "Gearcoleco", "libgearcoleco_libretro_android.so", buildbotName = "gearcoleco"),
    VICE_X64("vice_x64", "VICE x64", "libvice_x64_libretro_android.so", buildbotName = "vice_x64"),
    FMSX("fmsx", "fMSX", "libfmsx_libretro_android.so", buildbotName = "fmsx"),
    APPLEWIN("applewin", "AppleWin", "libapplewin_libretro_android.so", buildbotName = "applewin"),
    VIRTUAL_JAGUAR(
        "virtualjaguar",
        "Virtual Jaguar",
        "libvirtualjaguar_libretro_android.so",
        buildbotName = "virtualjaguar",
    ),
    ;

    companion object {
        fun getAssetManager(coreID: CoreID): AssetsManager =
            when (coreID) {
                GENESIS_PLUS_GX, PICODRIVE -> SegaCdAssetsManager()
                YABASANSHIRO -> ManagedFirmwareAssetsManager(FirmwarePackage.SATURN)
                GEARCOLECO -> ManagedFirmwareAssetsManager(FirmwarePackage.COLECOVISION)
                FMSX -> ManagedFirmwareAssetsManager(FirmwarePackage.MSX)
                GEARGRAFX, MEDNAFEN_PCE_FAST -> ManagedFirmwareAssetsManager(FirmwarePackage.PC_ENGINE_CD)
                PPSSPP -> PPSSPPAssetsManager()
                ARMSX2 -> PCEE2AssetsManager()
                DOLPHIN -> DolphinAssetsManager()
                CEMU -> CemuAssetsManager()
                else -> NoAssetsManager()
            }
    }

    interface AssetsManager {
        suspend fun retrieveAssetsIfNeeded(
            coreUpdaterApi: CoreUpdater.CoreManagerApi,
            directoriesManager: DirectoriesManager,
            sharedPreferences: SharedPreferences,
            force: Boolean = false,
        )

        suspend fun isReady(directoriesManager: DirectoriesManager): Boolean

        suspend fun clearAssets(
            directoriesManager: DirectoriesManager,
            sharedPreferences: SharedPreferences,
        )
    }
}

fun findByName(query: String): CoreID? = CoreID.values().firstOrNull { it.coreName == query }
