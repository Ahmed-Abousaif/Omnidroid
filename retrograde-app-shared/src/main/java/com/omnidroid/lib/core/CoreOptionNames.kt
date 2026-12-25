package com.omnidroid.lib.core

import android.content.SharedPreferences
import androidx.core.content.edit
import com.omnidroid.lib.library.CoreID
import com.omnidroid.lib.library.SystemID

/** Keeps saved settings working when an emulator uses other names for its options or their values. */
object CoreOptionNames {
    private const val CITRA_LAYOUT = "citra_layout_option"

    /** Citra and Azahar share one saved layout. It keeps Citra's names, and Azahar gets its own. */
    private val azaharLayouts =
        mapOf(
            "Default Top-Bottom Screen" to "default",
            "Single Screen Only" to "single_screen",
            "Large Screen, Small Screen" to "large_screen",
            "Side by Side" to "side_by_side",
        )

    /** A setting that was saved as [oldKey]. Values missing from [values] stay as they are. */
    private class Rename(
        val oldKey: String,
        val newKeys: List<String>,
        val values: Map<Any, Any> = emptyMap(),
    )

    private val renames: Map<SystemID, List<Rename>> =
        mapOf(
            SystemID.NES to
                listOf(
                    Rename(
                        "fceumm_overscan_h",
                        listOf("fceumm_overscan_h_left", "fceumm_overscan_h_right"),
                        mapOf(true to "8", false to "0"),
                    ),
                    Rename(
                        "fceumm_overscan_v",
                        listOf("fceumm_overscan_v_top", "fceumm_overscan_v_bottom"),
                        mapOf(true to "8", false to "0"),
                    ),
                ),
            SystemID.SNES to
                listOf(
                    Rename(
                        "snes9x_aspect_ratio",
                        listOf("snes9x_aspect"),
                        mapOf("8:7" to "uncorrected", "16:9" to "4:3"),
                    ),
                    Rename("snes9x_blargg", listOf("snes9x_blargg"), mapOf("svideo" to "s-video")),
                    Rename(
                        "snes9x_mode7_hires",
                        listOf("snes9x_mode7_hires"),
                        mapOf("3x" to "2x", "3x_hv" to "2x_hv"),
                    ),
                ),
            SystemID.N64 to listOf(Rename("mupen64plus-MSAA", listOf("mupen64plus-MultiSampling"))),
            SystemID.PSX to
                listOf(
                    Rename(
                        "pcsx_rearmed_frameskip",
                        listOf("pcsx_rearmed_frameskip_type"),
                        mapOf(true to "auto", false to "disabled"),
                    ),
                ),
            SystemID.FBNEO to
                listOf(
                    Rename(
                        "fbneo-frameskip",
                        listOf("fbneo-frameskip-type"),
                        mapOf(true to "Auto", false to "disabled"),
                    ),
                ),
            SystemID.DREAMCAST to
                listOf(
                    Rename("flycast_internal_resolution", listOf("reicast_internal_resolution")),
                    Rename("flycast_cable_type", listOf("reicast_cable_type"), mapOf("VGA (RGB)" to "VGA")),
                    Rename(
                        "flycast_alpha_sorting",
                        listOf("reicast_alpha_sorting"),
                        mapOf(
                            "Per-Strip (fast, least accurate)" to "per-strip (fast, least accurate)",
                            "Per-Triangle (normal)" to "per-triangle (normal)",
                            "Per-Pixel (accurate, but slowest)" to "per-pixel (accurate)",
                        ),
                    ),
                    Rename(
                        "flycast_anisotropic_filtering",
                        listOf("reicast_anisotropic_filtering"),
                        mapOf("disabled" to "off"),
                    ),
                    Rename("flycast_widescreen_hack", listOf("reicast_widescreen_hack")),
                    Rename("flycast_threaded_rendering", listOf("reicast_threaded_rendering")),
                ),
        )

    /** [variable] with the value [coreID] expects. Anything else is returned unchanged. */
    fun forCore(
        coreID: CoreID,
        variable: CoreVariable,
    ): CoreVariable =
        if (coreID == CoreID.AZAHAR && variable.key == CITRA_LAYOUT) {
            CoreVariable(variable.key, azaharLayouts[variable.value] ?: variable.value)
        } else {
            variable
        }

    /** Moves settings saved by older versions to their current names. A newer choice is never replaced. */
    fun migrateSaved(
        preferences: SharedPreferences,
        systemID: SystemID,
    ) {
        val saved = preferences.all
        val changes = mutableMapOf<String, Any?>()
        renames[systemID].orEmpty().forEach { rename ->
            val oldKey = preferenceKey(rename.oldKey, systemID)
            val oldValue = saved[oldKey] ?: return@forEach
            val value = rename.values[oldValue] ?: oldValue
            val newKeys = rename.newKeys.map { preferenceKey(it, systemID) }
            if (oldKey in newKeys) {
                if (value != oldValue) changes[oldKey] = value
            } else {
                changes[oldKey] = null
                newKeys.filter { it !in saved }.forEach { changes[it] = value }
            }
        }
        if (changes.isEmpty()) return
        preferences.edit {
            changes.forEach { (key, value) ->
                when (value) {
                    null -> remove(key)
                    is Boolean -> putBoolean(key, value)
                    else -> putString(key, value.toString())
                }
            }
        }
    }

    private fun preferenceKey(
        key: String,
        systemID: SystemID,
    ) = CoreVariablesManager.computeSharedPreferenceKey(key, systemID.dbname)
}
