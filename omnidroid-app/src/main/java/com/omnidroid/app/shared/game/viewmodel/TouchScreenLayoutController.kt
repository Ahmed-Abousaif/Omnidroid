package com.omnidroid.app.shared.game.viewmodel

import android.content.SharedPreferences
import androidx.core.content.edit
import com.omnidroid.app.shared.game.viewmodel.ScreenLayoutCycle.LandscapeState
import com.omnidroid.lib.core.CoreVariable
import com.omnidroid.lib.core.CoreVariablesManager
import com.omnidroid.lib.library.CoreID
import com.omnidroid.lib.library.SystemID
import com.omnidroid.touchinput.radial.settings.TouchControllerSettingsManager

/**
 * Toggles handheld/Wii U screen layouts using the in-game Settings preference keys.
 */
class TouchScreenLayoutController(
    private val sharedPreferences: SharedPreferences,
    private val systemId: SystemID,
    private val coreId: CoreID,
) {
    /**
     * Next screen layout, used by both the on-screen layout button and the gamepad shortcut.
     * DS/3DS in portrait toggle between both screens and top screen only; in landscape they cycle
     * big top screen -> big bottom screen -> top screen only. See [ScreenLayoutCycle]. Cemu keeps
     * its TV <-> dual toggle.
     */
    fun cycle(
        orientation: TouchControllerSettingsManager.Orientation,
    ): List<CoreVariable> {
        return when (coreId) {
            CoreID.MELONDS_DS -> cycleMelonDsDs(orientation)
            CoreID.CITRA, CoreID.AZAHAR -> cycleCitra(orientation)
            CoreID.CEMU -> toggleCemu(orientation)
            else -> emptyList()
        }
    }

    private fun cycleMelonDsDs(orientation: TouchControllerSettingsManager.Orientation): List<CoreVariable> {
        val key = CoreVariablesManager.computeSharedPreferenceKey(MELONDSDS_LAYOUT_KEY, systemId.dbname)
        val current = sharedPreferences.getString(key, null)
        if (!orientation.isLandscape()) {
            val next = ScreenLayoutCycle.nextMelonDsDs(current, isLandscape = false)
            sharedPreferences.edit { putString(key, next) }
            return listOf(CoreVariable(MELONDSDS_LAYOUT_KEY, next))
        }
        val next = ScreenLayoutCycle.nextLandscape(ScreenLayoutCycle.melonDsDsLandscapeState(current, largeScreen()))
        val layout = if (next == LandscapeState.TOP_ONLY) MELONDSDS_SINGLE_TOP else MELONDSDS_DUAL_LANDSCAPE
        sharedPreferences.edit {
            putString(key, layout)
            putLargeScreen(next)
        }
        return listOf(CoreVariable(MELONDSDS_LAYOUT_KEY, layout))
    }

    private fun cycleCitra(orientation: TouchControllerSettingsManager.Orientation): List<CoreVariable> {
        val layoutKey = CoreVariablesManager.computeSharedPreferenceKey(CITRA_LAYOUT_KEY, systemId.dbname)
        val swapKey = CoreVariablesManager.computeSharedPreferenceKey(CITRA_SWAP_KEY, systemId.dbname)
        val currentLayout = sharedPreferences.getString(layoutKey, null)
        val currentSwap = sharedPreferences.getString(swapKey, null)
        val (layout, swap) =
            if (orientation.isLandscape()) {
                val next =
                    ScreenLayoutCycle.nextLandscape(
                        ScreenLayoutCycle.citraLandscapeState(currentLayout, currentSwap, largeScreen()),
                    )
                sharedPreferences.edit { putLargeScreen(next) }
                (if (next == LandscapeState.TOP_ONLY) CITRA_SINGLE else CITRA_DUAL_LANDSCAPE) to CITRA_SWAP_TOP
            } else {
                ScreenLayoutCycle.nextCitra(currentLayout, currentSwap, isLandscape = false)
            }
        sharedPreferences.edit {
            putString(layoutKey, layout)
            putString(swapKey, swap)
        }
        return listOf(CoreVariable(CITRA_LAYOUT_KEY, layout), CoreVariable(CITRA_SWAP_KEY, swap))
    }

    /** Which screen is big when DS/3DS show both screens in landscape. */
    private fun largeScreen(): LargeScreen {
        val saved = sharedPreferences.getString(largeScreenKey(), null)
        return if (saved == LARGE_SCREEN_BOTTOM) LargeScreen.BOTTOM else LargeScreen.TOP
    }

    /** Top only goes back to a big top screen next, so only a big bottom screen is remembered. */
    private fun SharedPreferences.Editor.putLargeScreen(state: LandscapeState) {
        putString(largeScreenKey(), if (state == LandscapeState.BIG_BOTTOM) LARGE_SCREEN_BOTTOM else LARGE_SCREEN_TOP)
    }

    private fun largeScreenKey() = "$LARGE_SCREEN_PREFIX${systemId.dbname}"

    private fun TouchControllerSettingsManager.Orientation.isLandscape() =
        this == TouchControllerSettingsManager.Orientation.LANDSCAPE

    fun supportsToggle(): Boolean =
        coreId == CoreID.MELONDS_DS || coreId == CoreID.CITRA || coreId == CoreID.AZAHAR || coreId == CoreID.CEMU

    fun getAspectRatio(orientation: TouchControllerSettingsManager.Orientation): Float {
        val isLandscape = orientation == TouchControllerSettingsManager.Orientation.LANDSCAPE
        return when (coreId) {
            CoreID.MELONDS_DS -> {
                val key = CoreVariablesManager.computeSharedPreferenceKey(MELONDSDS_LAYOUT_KEY, systemId.dbname)
                val current = sharedPreferences.getString(key, null)
                when (current) {
                    MELONDSDS_SINGLE_TOP, MELONDSDS_SINGLE_BOTTOM -> 4f / 3f
                    MELONDSDS_DUAL_LANDSCAPE, MELONDSDS_DUAL_LANDSCAPE_SWAPPED -> 8f / 3f
                    MELONDSDS_DUAL_PORTRAIT, MELONDSDS_DUAL_PORTRAIT_SWAPPED -> 4f / 6f
                    else -> if (isLandscape) 8f / 3f else 4f / 6f
                }
            }
            CoreID.CITRA, CoreID.AZAHAR -> {
                val layoutKey = CoreVariablesManager.computeSharedPreferenceKey(CITRA_LAYOUT_KEY, systemId.dbname)
                val current = sharedPreferences.getString(layoutKey, null)
                val swapKey = CoreVariablesManager.computeSharedPreferenceKey(CITRA_SWAP_KEY, systemId.dbname)
                val swap = sharedPreferences.getString(swapKey, null)
                when (current) {
                    CITRA_SINGLE -> if (swap == CITRA_SWAP_BOTTOM) 4f / 3f else 5f / 3f
                    CITRA_DUAL_LANDSCAPE -> 3f
                    CITRA_DUAL_PORTRAIT -> 5f / 6f
                    else -> if (isLandscape) 3f else 5f / 6f
                }
            }
            CoreID.PCSX_REARMED -> {
                val aspectKey = CoreVariablesManager.computeSharedPreferenceKey(PCSX_REARMED_ASPECT_RATIO_KEY, systemId.dbname)
                val current = sharedPreferences.getString(aspectKey, null)
                when (current) {
                    "16:9" -> 16f / 9f
                    else -> 4f / 3f
                }
            }
            CoreID.SNES9X -> {
                val aspectKey = CoreVariablesManager.computeSharedPreferenceKey(SNES9X_ASPECT_RATIO_KEY, systemId.dbname)
                val current = sharedPreferences.getString(aspectKey, null)
                when (current) {
                    "16:9" -> 16f / 9f
                    "8:7" -> 8f / 7f
                    else -> 4f / 3f
                }
            }
            CoreID.MUPEN64_PLUS_NEXT -> {
                val aspectKey = CoreVariablesManager.computeSharedPreferenceKey("mupen64plus-aspect", systemId.dbname)
                val current = sharedPreferences.getString(aspectKey, null)
                when (current) {
                    "16:9", "16:9 adjusted" -> 16f / 9f
                    else -> 4f / 3f
                }
            }
            CoreID.DOLPHIN -> {
                val key = CoreVariablesManager.computeSharedPreferenceKey("dolphin_widescreen", systemId.dbname)
                val isWidescreen = sharedPreferences.getBoolean(key, false) || sharedPreferences.getString(key, null) == "enabled"
                if (isWidescreen) 16f / 9f else 4f / 3f
            }
            CoreID.FLYCAST -> {
                val key = CoreVariablesManager.computeSharedPreferenceKey("flycast_widescreen_hack", systemId.dbname)
                val isWidescreen = sharedPreferences.getBoolean(key, false) || sharedPreferences.getString(key, null) == "enabled"
                if (isWidescreen) 16f / 9f else 4f / 3f
            }
            CoreID.CEMU -> {
                val key = CoreVariablesManager.computeSharedPreferenceKey(CEMU_VIEW_KEY, systemId.dbname)
                val view = sharedPreferences.getString(key, null)
                CemuScreenLayout.aspectRatio(view, isLandscape)
            }
            CoreID.MEDNAFEN_WSWAN -> {
                val key = CoreVariablesManager.computeSharedPreferenceKey("wswan_rotate_display", systemId.dbname)
                val rotation = sharedPreferences.getString(key, null)
                if (rotation == "Portrait") 9f / 14f else 14f / 9f
            }
            else -> when (systemId) {
                SystemID.PSX -> {
                    val aspectKey = CoreVariablesManager.computeSharedPreferenceKey(PCSX_REARMED_ASPECT_RATIO_KEY, systemId.dbname)
                    val current = sharedPreferences.getString(aspectKey, null)
                    when (current) {
                        "16:9" -> 16f / 9f
                        else -> 4f / 3f
                    }
                }
                SystemID.SNES -> {
                    val aspectKey = CoreVariablesManager.computeSharedPreferenceKey(SNES9X_ASPECT_RATIO_KEY, systemId.dbname)
                    val current = sharedPreferences.getString(aspectKey, null)
                    when (current) {
                        "16:9" -> 16f / 9f
                        "8:7" -> 8f / 7f
                        else -> 4f / 3f
                    }
                }
                SystemID.N64 -> {
                    val aspectKey = CoreVariablesManager.computeSharedPreferenceKey("mupen64plus-aspect", systemId.dbname)
                    val current = sharedPreferences.getString(aspectKey, null)
                    when (current) {
                        "16:9", "16:9 adjusted" -> 16f / 9f
                        else -> 4f / 3f
                    }
                }
                SystemID.GAMECUBE, SystemID.WII -> {
                    val key = CoreVariablesManager.computeSharedPreferenceKey("dolphin_widescreen", systemId.dbname)
                    val isWidescreen = sharedPreferences.getBoolean(key, false) || sharedPreferences.getString(key, null) == "enabled"
                    if (isWidescreen) 16f / 9f else 4f / 3f
                }
                SystemID.DREAMCAST -> {
                    val key = CoreVariablesManager.computeSharedPreferenceKey("flycast_widescreen_hack", systemId.dbname)
                    val isWidescreen = sharedPreferences.getBoolean(key, false) || sharedPreferences.getString(key, null) == "enabled"
                    if (isWidescreen) 16f / 9f else 4f / 3f
                }
                SystemID.WS, SystemID.WSC -> {
                    val key = CoreVariablesManager.computeSharedPreferenceKey("wswan_rotate_display", systemId.dbname)
                    val rotation = sharedPreferences.getString(key, null)
                    if (rotation == "Portrait") 9f / 14f else 14f / 9f
                }
                SystemID.GB, SystemID.GBC, SystemID.GG -> 10f / 9f
                SystemID.GBA -> 3f / 2f
                SystemID.PSP, SystemID.WII_U, SystemID.SWITCH, SystemID.PS3 -> 16f / 9f
                SystemID.NGP -> 20f / 19f
                SystemID.LYNX -> 160f / 102f
                else -> 4f / 3f
            }
        }
    }

    /**
     * Called at game start (first composition) and on every rotation. For DS/3DS it first runs
     * the one-time migration of layouts the old four-state switcher produced, then fits a dual
     * layout to the new orientation.
     */
    fun onOrientationChanged(
        orientation: TouchControllerSettingsManager.Orientation,
    ): List<CoreVariable> {
        return when (coreId) {
            CoreID.MELONDS_DS ->
                mergeVariables(migrateLegacyLayout(orientation), onOrientationChangedMelonDsDs(orientation))
            CoreID.CITRA, CoreID.AZAHAR ->
                mergeVariables(migrateLegacyLayout(orientation), onOrientationChangedCitra(orientation))
            CoreID.CEMU -> updateCemuOrientation(orientation)
            else -> emptyList()
        }
    }

    /** Later values win, so an orientation fix applied after the migration is what the core gets. */
    private fun mergeVariables(vararg lists: List<CoreVariable>): List<CoreVariable> =
        lists.toList().flatten().associateBy { it.key }.values.toList()

    /**
     * The layout switcher used to cycle dual -> dual swapped -> top only -> bottom only. It now
     * toggles dual <-> top only, so a saved bottom-only or swapped layout is turned into
     * unswapped dual once per system. It runs only once so that a user who later picks bottom
     * only or a swapped layout in the core options keeps it.
     */
    private fun migrateLegacyLayout(orientation: TouchControllerSettingsManager.Orientation): List<CoreVariable> {
        val flagKey = "$LEGACY_LAYOUT_MIGRATED_PREFIX${systemId.dbname}"
        if (sharedPreferences.getBoolean(flagKey, false)) return emptyList()
        val isLandscape = orientation.isLandscape()
        return when (coreId) {
            CoreID.MELONDS_DS -> {
                val key = CoreVariablesManager.computeSharedPreferenceKey(MELONDSDS_LAYOUT_KEY, systemId.dbname)
                val migrated = ScreenLayoutCycle.migrateMelonDsDs(sharedPreferences.getString(key, null), isLandscape)
                sharedPreferences.edit {
                    if (migrated != null) putString(key, migrated)
                    putBoolean(flagKey, true)
                }
                listOfNotNull(migrated?.let { CoreVariable(MELONDSDS_LAYOUT_KEY, it) })
            }
            CoreID.CITRA, CoreID.AZAHAR -> {
                val layoutKey = CoreVariablesManager.computeSharedPreferenceKey(CITRA_LAYOUT_KEY, systemId.dbname)
                val swapKey = CoreVariablesManager.computeSharedPreferenceKey(CITRA_SWAP_KEY, systemId.dbname)
                val migrated =
                    ScreenLayoutCycle.migrateCitra(
                        layout = sharedPreferences.getString(layoutKey, null),
                        swap = sharedPreferences.getString(swapKey, null),
                        isLandscape = isLandscape,
                    )
                sharedPreferences.edit {
                    if (migrated != null) {
                        putString(layoutKey, migrated.first)
                        putString(swapKey, migrated.second)
                    }
                    putBoolean(flagKey, true)
                }
                if (migrated == null) {
                    emptyList()
                } else {
                    listOf(
                        CoreVariable(CITRA_LAYOUT_KEY, migrated.first),
                        CoreVariable(CITRA_SWAP_KEY, migrated.second),
                    )
                }
            }
            else -> emptyList()
        }
    }

    private fun onOrientationChangedCitra(orientation: TouchControllerSettingsManager.Orientation): List<CoreVariable> {
        val key = CoreVariablesManager.computeSharedPreferenceKey(CITRA_LAYOUT_KEY, systemId.dbname)
        val current = sharedPreferences.getString(key, null)
        if (current == CITRA_SINGLE) {
            return emptyList()
        }
        val target = citraDual(orientation)
        if (current == target) {
            return emptyList()
        }
        sharedPreferences.edit { putString(key, target) }
        return listOf(CoreVariable(CITRA_LAYOUT_KEY, target))
    }

    private fun onOrientationChangedMelonDsDs(orientation: TouchControllerSettingsManager.Orientation): List<CoreVariable> {
        val key = CoreVariablesManager.computeSharedPreferenceKey(MELONDSDS_LAYOUT_KEY, systemId.dbname)
        val current = sharedPreferences.getString(key, null)
        if (current == MELONDSDS_SINGLE_TOP || current == MELONDSDS_SINGLE_BOTTOM) {
            return emptyList()
        }
        // A swapped dual layout picked in the core options stays swapped when rotating.
        val target =
            ScreenLayoutCycle.melonDsDsDual(
                isLandscape = orientation.isLandscape(),
                swapped = ScreenLayoutCycle.isMelonDsDsSwappedDual(current),
            )
        if (current == target) {
            return emptyList()
        }
        sharedPreferences.edit { putString(key, target) }
        return listOf(CoreVariable(MELONDSDS_LAYOUT_KEY, target))
    }

    private fun citraDual(orientation: TouchControllerSettingsManager.Orientation): String {
        return if (orientation == TouchControllerSettingsManager.Orientation.LANDSCAPE) {
            CITRA_DUAL_LANDSCAPE
        } else {
            CITRA_DUAL_PORTRAIT
        }
    }

    /** True while a DS/3DS core shows only one screen (top or bottom). */
    fun isSingleScreen(): Boolean {
        return when (coreId) {
            CoreID.MELONDS_DS -> {
                val key = CoreVariablesManager.computeSharedPreferenceKey(MELONDSDS_LAYOUT_KEY, systemId.dbname)
                val current = sharedPreferences.getString(key, null)
                current == MELONDSDS_SINGLE_TOP || current == MELONDSDS_SINGLE_BOTTOM
            }
            CoreID.CITRA, CoreID.AZAHAR -> {
                val key = CoreVariablesManager.computeSharedPreferenceKey(CITRA_LAYOUT_KEY, systemId.dbname)
                sharedPreferences.getString(key, null) == CITRA_SINGLE
            }
            else -> false
        }
    }

    fun getTouchScreenRegion(orientation: TouchControllerSettingsManager.Orientation): TouchScreenRegion? {
        if (coreId == CoreID.MELONDS_DS) {
            val key = CoreVariablesManager.computeSharedPreferenceKey(MELONDSDS_LAYOUT_KEY, systemId.dbname)
            return if (sharedPreferences.getString(key, null) == MELONDSDS_SINGLE_TOP) null else TouchScreenRegion.FULL
        }
        if ((coreId == CoreID.CITRA || coreId == CoreID.AZAHAR) && isSingleScreen()) {
            val key = CoreVariablesManager.computeSharedPreferenceKey(CITRA_SWAP_KEY, systemId.dbname)
            return if (sharedPreferences.getString(key, null) == CITRA_SWAP_BOTTOM) TouchScreenRegion.FULL else null
        }
        if (coreId != CoreID.CEMU) return TouchScreenRegion.FULL
        val key = CoreVariablesManager.computeSharedPreferenceKey(CEMU_VIEW_KEY, systemId.dbname)
        return CemuScreenLayout.touchRegion(
            sharedPreferences.getString(key, "tv"),
            orientation == TouchControllerSettingsManager.Orientation.LANDSCAPE,
        )
    }

    /**
     * Where both screens are in the current layout, or null when it shows one screen or when the
     * places are not known.
     */
    internal fun getScreenSplit(orientation: TouchControllerSettingsManager.Orientation): DualScreenSplit? {
        fun setting(key: String) =
            sharedPreferences.getString(CoreVariablesManager.computeSharedPreferenceKey(key, systemId.dbname), null)

        fun split(isLandscape: Boolean) = ConsoleScreenLayout.forDesktop(coreId, isLandscape)?.split

        // Side by side is too small on a phone: show one screen big and the other small instead.
        fun DualScreenSplit.bigAndSmall() =
            if (stacked || !orientation.isLandscape()) this else copy(largeScreen = largeScreen())

        return when (coreId) {
            CoreID.MELONDS_DS ->
                when (setting(MELONDSDS_LAYOUT_KEY)) {
                    MELONDSDS_DUAL_PORTRAIT -> split(isLandscape = false)
                    MELONDSDS_DUAL_PORTRAIT_SWAPPED -> split(isLandscape = false)?.swapped()
                    MELONDSDS_DUAL_LANDSCAPE -> split(isLandscape = true)
                    MELONDSDS_DUAL_LANDSCAPE_SWAPPED -> split(isLandscape = true)?.swapped()
                    else -> null
                }?.bigAndSmall()
            CoreID.CITRA, CoreID.AZAHAR ->
                when (setting(CITRA_LAYOUT_KEY).takeIf { setting(CITRA_SWAP_KEY) != CITRA_SWAP_BOTTOM }) {
                    CITRA_DUAL_PORTRAIT -> split(isLandscape = false)
                    CITRA_DUAL_LANDSCAPE -> split(isLandscape = true)
                    else -> null
                }?.bigAndSmall()
            CoreID.CEMU ->
                split(orientation.isLandscape()).takeIf { CemuScreenLayout.isDual(setting(CEMU_VIEW_KEY)) }
            else -> null
        }
    }

    private fun updateCemuOrientation(orientation: TouchControllerSettingsManager.Orientation): List<CoreVariable> {
        val layout = CemuScreenLayout.nativeLayout(orientation == TouchControllerSettingsManager.Orientation.LANDSCAPE)
        val key = CoreVariablesManager.computeSharedPreferenceKey(CEMU_LAYOUT_KEY, systemId.dbname)
        sharedPreferences.edit { putString(key, layout) }
        return listOf(CoreVariable(CEMU_LAYOUT_KEY, layout))
    }

    private fun toggleCemu(orientation: TouchControllerSettingsManager.Orientation): List<CoreVariable> {
        val key = CoreVariablesManager.computeSharedPreferenceKey(CEMU_VIEW_KEY, systemId.dbname)
        val current = sharedPreferences.getString(key, "tv")
        val next = CemuScreenLayout.nextView(current)
        sharedPreferences.edit { putString(key, next) }
        return updateCemuOrientation(orientation) + CoreVariable(CEMU_VIEW_KEY, next)
    }

    companion object {
        /** Per-system flag: legacy four-state switcher layouts were migrated (see migrateLegacyLayout). */
        const val LEGACY_LAYOUT_MIGRATED_PREFIX = "screen_layout_two_state_migrated_"
        const val LARGE_SCREEN_PREFIX = "dual_large_screen_"
        const val LARGE_SCREEN_TOP = "top"
        const val LARGE_SCREEN_BOTTOM = "bottom"

        const val CEMU_VIEW_KEY = "cemu_screen_view"
        const val CEMU_LAYOUT_KEY = "cemu_dual_screen_layout"
        const val MELONDSDS_LAYOUT_KEY = "melonds_screen_layout1"
        const val MELONDSDS_DUAL_PORTRAIT = "top-bottom"
        const val MELONDSDS_DUAL_LANDSCAPE = "left-right"
        const val MELONDSDS_DUAL_PORTRAIT_SWAPPED = "bottom-top"
        const val MELONDSDS_DUAL_LANDSCAPE_SWAPPED = "right-left"
        const val MELONDSDS_SINGLE_TOP = "top"
        const val MELONDSDS_SINGLE_BOTTOM = "bottom"

        const val CITRA_LAYOUT_KEY = "citra_layout_option"
        const val CITRA_SWAP_KEY = "citra_swap_screen"
        const val CITRA_DUAL_PORTRAIT = "Default Top-Bottom Screen"
        const val CITRA_DUAL_LANDSCAPE = "Side by Side"
        const val CITRA_SINGLE = "Single Screen Only"
        const val CITRA_SWAP_TOP = "Top"
        const val CITRA_SWAP_BOTTOM = "Bottom"

        const val PCSX_REARMED_ASPECT_RATIO_KEY = "pcsx_rearmed_aspect_ratio"
        const val SNES9X_ASPECT_RATIO_KEY = "snes9x_aspect_ratio"
    }
}
