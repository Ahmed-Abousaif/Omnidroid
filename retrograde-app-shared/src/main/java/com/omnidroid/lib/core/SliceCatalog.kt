package com.omnidroid.lib.core

import com.omnidroid.lib.library.CoreID

object SliceCatalog {
    const val SCHEMA_VERSION = 4

    /** [published] is false for systems whose games describe themselves, so no database is made for them. */
    data class Slice(
        val id: String,
        val systems: List<String>,
        val cores: List<String>,
        val published: Boolean = true,
    )

    val slices =
        listOf(
            Slice("atari5200", listOf("atari5200"), listOf("a5200")),
            Slice("atari800", listOf("atari800"), listOf("atari800")),
            Slice("saturn", listOf("saturn"), listOf("yabasanshiro")),
            Slice("cdi", listOf("cdi"), listOf("opencdi")),
            Slice("3do", listOf("3do"), listOf("opera")),
            Slice("colecovision", listOf("colecovision"), listOf("gearcoleco")),
            Slice("c64", listOf("c64"), listOf("vice_x64")),
            Slice("msx", listOf("msx"), listOf("fmsx")),
            Slice("msx2", listOf("msx2"), listOf("fmsx")),
            Slice("apple2", listOf("apple2"), listOf("applewin")),
            Slice("jaguar", listOf("jaguar"), listOf("virtualjaguar")),
            Slice("atari2600", listOf("atari2600"), listOf("stella")),
            Slice("nes", listOf("nes"), listOf("fceumm")),
            Slice("snes", listOf("snes"), listOf("snes9x")),
            Slice("sg1000", listOf("sg1000"), listOf("gearsystem")),
            Slice("sms", listOf("sms"), listOf("genesis_plus_gx", "gearsystem")),
            Slice("md", listOf("md"), listOf("genesis_plus_gx", "picodrive")),
            Slice("scd", listOf("scd"), listOf("genesis_plus_gx", "picodrive")),
            Slice("32x", listOf("32x"), listOf("picodrive")),
            Slice("gg", listOf("gg"), listOf("genesis_plus_gx", "gearsystem")),
            Slice("gb", listOf("gb"), listOf("gambatte")),
            Slice("gbc", listOf("gbc"), listOf("gambatte")),
            Slice("gba", listOf("gba"), listOf("mgba")),
            Slice("n64", listOf("n64"), listOf("mupen64plus_next_gles3")),
            Slice("psx", listOf("psx"), listOf("pcsx_rearmed")),
            Slice("psp", listOf("psp"), listOf("ppsspp")),
            Slice("arcade", listOf("fbneo", "mame2003plus"), listOf("fbneo", "mame2003_plus")),
            Slice("nds", listOf("nds"), listOf("melondsds")),
            Slice("3ds", listOf("3ds"), listOf("azahar", "citra")),
            Slice("atari7800", listOf("atari7800"), listOf("prosystem")),
            Slice("lynx", listOf("lynx"), listOf("handy")),
            Slice("pce", listOf("pce"), listOf("mednafen_pce_fast", "geargrafx")),
            Slice("pcecd", listOf("pcecd"), listOf("geargrafx", "mednafen_pce_fast")),
            Slice("ngp", listOf("ngp"), listOf("mednafen_ngp")),
            Slice("ngc", listOf("ngc"), listOf("mednafen_ngp")),
            Slice("ws", listOf("ws"), listOf("mednafen_wswan")),
            Slice("wsc", listOf("wsc"), listOf("mednafen_wswan")),
            Slice("dos", listOf("dos"), listOf("dosbox_pure")),
            Slice("ps2", listOf("ps2"), listOf("armsx2")),
            Slice("ps3", listOf("ps3"), listOf("armsx3"), published = false),
            Slice("psvita", listOf("psvita"), listOf("vita3k"), published = false),
            Slice("gamecube", listOf("gamecube"), listOf("dolphin")),
            Slice("wii", listOf("wii"), listOf("dolphin")),
            Slice("wiiu", listOf("wiiu"), listOf("cemu")),
            Slice("dreamcast", listOf("dreamcast"), listOf("flycast")),
            Slice("switch", listOf("switch"), listOf("switch")),
        )

    /** The databases to install with [core]. */
    fun forCore(core: CoreID): List<Slice> = slices.filter { it.published && core.coreName in it.cores }

    fun byId(id: String): Slice? = slices.firstOrNull { it.id == id }

    fun needsInstall(
        installedSha: String?,
        installedSchema: Int?,
        sha: String,
        schema: Int,
    ): Boolean {
        if (schema != SCHEMA_VERSION) return false
        return installedSha != sha || installedSchema != schema
    }

    fun displayName(sliceId: String): String =
        when (sliceId.lowercase()) {
            "atari5200" -> "Atari 5200"
            "atari800" -> "Atari 8-bit"
            "saturn" -> "Sega Saturn"
            "cdi" -> "Philips CD-i"
            "3do" -> "3DO"
            "colecovision" -> "ColecoVision"
            "c64" -> "Commodore 64"
            "msx" -> "MSX"
            "msx2" -> "MSX2"
            "apple2" -> "Apple II"
            "jaguar" -> "Atari Jaguar"
            "arcade" -> "Arcade"
            "dos" -> "DOS"
            "snes" -> "SNES"
            "nes" -> "NES"
            "md" -> "Genesis / Mega Drive"
            "scd" -> "Sega CD"
            "32x" -> "Sega 32X"
            "sg1000" -> "SG-1000"
            "sms" -> "Master System"
            "gg" -> "Game Gear"
            "gb" -> "Game Boy"
            "gbc" -> "Game Boy Color"
            "gba" -> "Game Boy Advance"
            "n64" -> "Nintendo 64"
            "psx" -> "PlayStation"
            "ps2" -> "PlayStation 2"
            "ps3" -> "PlayStation 3"
            "psvita" -> "PlayStation Vita"
            "psp" -> "PSP"
            "nds" -> "Nintendo DS"
            "3ds" -> "Nintendo 3DS"
            "gamecube" -> "GameCube"
            "wii" -> "Wii"
            "wiiu" -> "Wii U"
            "dreamcast" -> "Dreamcast"
            "switch" -> "Nintendo Switch"
            "atari2600" -> "Atari 2600"
            "atari7800" -> "Atari 7800"
            "lynx" -> "Atari Lynx"
            "pce" -> "PC Engine"
            "pcecd" -> "PC Engine CD"
            "ngp" -> "Neo Geo Pocket"
            "ngc" -> "Neo Geo Pocket Color"
            "ws" -> "WonderSwan"
            "wsc" -> "WonderSwan Color"
            else -> sliceId.uppercase()
        }
}

interface MetadataSliceInstaller {
    suspend fun ensureSlices(
        context: android.content.Context,
        coreIDs: List<CoreID>,
        force: Boolean = false,
    ): Set<String>

    /** Whether the title data of every console these cores run is installed. */
    suspend fun hasSlices(coreIDs: List<CoreID>): Boolean = true

    /** Removes installed slice rows and their metadata games for the given slice ids. */
    suspend fun removeSlices(sliceIds: Collection<String>)
}

fun interface SliceInstallListener {
    fun onSlicesInstalled(sliceIds: Set<String>)
}
