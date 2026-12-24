package com.omnidroid.app.shared.game.viewmodel

import com.omnidroid.app.shared.game.viewmodel.TouchScreenLayoutController.Companion.CITRA_DUAL_LANDSCAPE
import com.omnidroid.app.shared.game.viewmodel.TouchScreenLayoutController.Companion.CITRA_DUAL_PORTRAIT
import com.omnidroid.app.shared.game.viewmodel.TouchScreenLayoutController.Companion.CITRA_SINGLE
import com.omnidroid.app.shared.game.viewmodel.TouchScreenLayoutController.Companion.CITRA_SWAP_BOTTOM
import com.omnidroid.app.shared.game.viewmodel.TouchScreenLayoutController.Companion.CITRA_SWAP_TOP
import com.omnidroid.app.shared.game.viewmodel.TouchScreenLayoutController.Companion.MELONDSDS_DUAL_LANDSCAPE
import com.omnidroid.app.shared.game.viewmodel.TouchScreenLayoutController.Companion.MELONDSDS_DUAL_LANDSCAPE_SWAPPED
import com.omnidroid.app.shared.game.viewmodel.TouchScreenLayoutController.Companion.MELONDSDS_DUAL_PORTRAIT
import com.omnidroid.app.shared.game.viewmodel.TouchScreenLayoutController.Companion.MELONDSDS_DUAL_PORTRAIT_SWAPPED
import com.omnidroid.app.shared.game.viewmodel.TouchScreenLayoutController.Companion.MELONDSDS_SINGLE_BOTTOM
import com.omnidroid.app.shared.game.viewmodel.TouchScreenLayoutController.Companion.MELONDSDS_SINGLE_TOP

/**
 * Pure next-state logic for the DS/3DS screen-layout switcher (on-screen button and gamepad
 * shortcut).
 *
 * Portrait toggles between both screens (top above bottom, never swapped) and top screen only.
 * Landscape cycles big top screen -> big bottom screen -> top screen only. The core keeps its
 * unswapped side-by-side frame for both big-screen states; the app draws one screen big and the
 * other small (see [LargeScreen]).
 *
 * Any other value (bottom only, hybrid... picked in the in-game core options) counts as "not top
 * only", so the next press goes to top only. The core options themselves still offer every
 * layout; only the switcher is simplified.
 */
internal object ScreenLayoutCycle {
    enum class LandscapeState { BIG_TOP, BIG_BOTTOM, TOP_ONLY, OTHER }

    fun nextLandscape(state: LandscapeState): LandscapeState =
        when (state) {
            LandscapeState.BIG_TOP -> LandscapeState.BIG_BOTTOM
            LandscapeState.BIG_BOTTOM -> LandscapeState.TOP_ONLY
            LandscapeState.TOP_ONLY -> LandscapeState.BIG_TOP
            LandscapeState.OTHER -> LandscapeState.TOP_ONLY
        }

    private fun big(largeScreen: LargeScreen) =
        if (largeScreen == LargeScreen.BOTTOM) LandscapeState.BIG_BOTTOM else LandscapeState.BIG_TOP

    fun melonDsDsLandscapeState(
        layout: String?,
        largeScreen: LargeScreen,
    ): LandscapeState =
        when (layout) {
            MELONDSDS_SINGLE_TOP -> LandscapeState.TOP_ONLY
            null, MELONDSDS_DUAL_LANDSCAPE, MELONDSDS_DUAL_LANDSCAPE_SWAPPED -> big(largeScreen)
            else -> LandscapeState.OTHER
        }

    fun citraLandscapeState(
        layout: String?,
        swap: String?,
        largeScreen: LargeScreen,
    ): LandscapeState =
        when (layout) {
            CITRA_SINGLE -> if (swap == CITRA_SWAP_BOTTOM) LandscapeState.OTHER else LandscapeState.TOP_ONLY
            null, CITRA_DUAL_LANDSCAPE -> big(largeScreen)
            else -> LandscapeState.OTHER
        }

    fun isMelonDsDsSwappedDual(layout: String?): Boolean =
        layout == MELONDSDS_DUAL_PORTRAIT_SWAPPED || layout == MELONDSDS_DUAL_LANDSCAPE_SWAPPED

    fun melonDsDsDual(isLandscape: Boolean, swapped: Boolean): String =
        when {
            isLandscape && swapped -> MELONDSDS_DUAL_LANDSCAPE_SWAPPED
            isLandscape -> MELONDSDS_DUAL_LANDSCAPE
            swapped -> MELONDSDS_DUAL_PORTRAIT_SWAPPED
            else -> MELONDSDS_DUAL_PORTRAIT
        }

    fun nextMelonDsDs(current: String?, isLandscape: Boolean): String =
        if (current == MELONDSDS_SINGLE_TOP) {
            melonDsDsDual(isLandscape, swapped = false)
        } else {
            MELONDSDS_SINGLE_TOP
        }

    /** Returns the next (layout, swap) pair; swap is always `Top` so the top screen is primary. */
    fun nextCitra(layout: String?, swap: String?, isLandscape: Boolean): Pair<String, String> =
        if (layout == CITRA_SINGLE) {
            citraDual(isLandscape) to CITRA_SWAP_TOP
        } else {
            CITRA_SINGLE to CITRA_SWAP_TOP
        }

    /**
     * One-time migration for layouts the old four-state switcher produced and the two-state one
     * no longer does: bottom only and swapped dual become unswapped dual for [isLandscape].
     * Returns null when [current] needs no change.
     */
    fun migrateMelonDsDs(current: String?, isLandscape: Boolean): String? =
        when (current) {
            MELONDSDS_SINGLE_BOTTOM, MELONDSDS_DUAL_PORTRAIT_SWAPPED, MELONDSDS_DUAL_LANDSCAPE_SWAPPED ->
                melonDsDsDual(isLandscape, swapped = false)
            else -> null
        }

    /**
     * Citra/Azahar counterpart of [migrateMelonDsDs]: single screen + swap `Bottom` (bottom only)
     * becomes unswapped dual, and any other layout with swap `Bottom` (swapped dual) gets swap
     * `Top`. Returns null when nothing needs to change.
     */
    fun migrateCitra(layout: String?, swap: String?, isLandscape: Boolean): Pair<String, String>? =
        when {
            swap != CITRA_SWAP_BOTTOM -> null
            layout == CITRA_SINGLE || layout == null -> citraDual(isLandscape) to CITRA_SWAP_TOP
            else -> layout to CITRA_SWAP_TOP
        }

    private fun citraDual(isLandscape: Boolean): String = if (isLandscape) CITRA_DUAL_LANDSCAPE else CITRA_DUAL_PORTRAIT
}
