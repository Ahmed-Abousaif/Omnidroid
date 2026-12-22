package com.omnidroid.app.shared.cheats

import com.omnidroid.lib.library.CoreID

/** Conservative allowlist: unsupported and native backends never receive arbitrary codes. */
object CheatSupport {
    fun folder(core: CoreID): String? =
        when (core) {
            CoreID.FCEUMM -> "Nintendo - Nintendo Entertainment System"
            CoreID.SNES9X -> "Nintendo - Super Nintendo Entertainment System"
            CoreID.GAMBATTE -> "Nintendo - Game Boy"
            CoreID.MGBA -> "Nintendo - Game Boy Advance"
            CoreID.MUPEN64_PLUS_NEXT -> "Nintendo - Nintendo 64"
            CoreID.PCSX_REARMED -> "Sony - PlayStation"
            CoreID.PPSSPP -> "Sony - PlayStation Portable"
            CoreID.GENESIS_PLUS_GX, CoreID.PICODRIVE -> "Sega - Mega Drive - Genesis"
            CoreID.MELONDS_DS -> "Nintendo - Nintendo DS"
            // 3DS cores use native cheat files; their retro_cheat_set callback is not supported.
            else -> null
        }

    fun folder(
        core: CoreID,
        system: String,
    ): String? =
        when (system) {
            "gbc" -> if (core == CoreID.GAMBATTE || core == CoreID.MGBA) "Nintendo - Game Boy Color" else folder(core)
            "sms" ->
                if (core == CoreID.GENESIS_PLUS_GX ||
                    core == CoreID.PICODRIVE ||
                    core == CoreID.GEARSYSTEM
                ) {
                    "Sega - Master System - Mark III"
                } else {
                    null
                }
            "gg" -> if (core in setOf(CoreID.GENESIS_PLUS_GX, CoreID.GEARSYSTEM)) "Sega - Game Gear" else null
            "sg1000" -> if (core == CoreID.GEARSYSTEM) "Sega - SG-1000" else null
            "scd" ->
                if (core == CoreID.GENESIS_PLUS_GX ||
                    core == CoreID.PICODRIVE
                ) {
                    "Sega - Mega-CD - Sega CD"
                } else {
                    null
                }
            "32x" -> if (core == CoreID.PICODRIVE) "Sega - 32X" else null
            else -> folder(core)
        }

    fun valid(
        cheat: Cheat,
        system: String,
    ): Boolean =
        cheat.code.isNotBlank() &&
            cheat.code.none { it == '\u0000' } &&
            CheatPolicy.isSupported(cheat.code, system) &&
            !CheatPolicy.isNotNeeded(cheat.description, system)
}
