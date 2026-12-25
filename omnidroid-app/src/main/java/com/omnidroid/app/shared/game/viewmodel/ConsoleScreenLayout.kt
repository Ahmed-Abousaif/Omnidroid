package com.omnidroid.app.shared.game.viewmodel

import com.omnidroid.app.shared.game.viewmodel.TouchScreenLayoutController.Companion.CEMU_LAYOUT_KEY
import com.omnidroid.app.shared.game.viewmodel.TouchScreenLayoutController.Companion.CEMU_VIEW_KEY
import com.omnidroid.app.shared.game.viewmodel.TouchScreenLayoutController.Companion.CITRA_DUAL_LANDSCAPE
import com.omnidroid.app.shared.game.viewmodel.TouchScreenLayoutController.Companion.CITRA_DUAL_PORTRAIT
import com.omnidroid.app.shared.game.viewmodel.TouchScreenLayoutController.Companion.CITRA_LAYOUT_KEY
import com.omnidroid.app.shared.game.viewmodel.TouchScreenLayoutController.Companion.CITRA_SWAP_KEY
import com.omnidroid.app.shared.game.viewmodel.TouchScreenLayoutController.Companion.CITRA_SWAP_TOP
import com.omnidroid.app.shared.game.viewmodel.TouchScreenLayoutController.Companion.MELONDSDS_DUAL_LANDSCAPE
import com.omnidroid.app.shared.game.viewmodel.TouchScreenLayoutController.Companion.MELONDSDS_DUAL_PORTRAIT
import com.omnidroid.app.shared.game.viewmodel.TouchScreenLayoutController.Companion.MELONDSDS_LAYOUT_KEY
import com.omnidroid.lib.core.CoreOptionNames
import com.omnidroid.lib.core.CoreVariable
import com.omnidroid.lib.library.CoreID

/** Which screen is drawn big when a side-by-side frame is shown as one big and one small screen. */
internal enum class LargeScreen { TOP, BOTTOM }

/**
 * Where the two screens of a DS/3DS/Wii U frame are, as fractions of the frame. With
 * [largeScreen], the screens are drawn one big and one small instead of where the frame has them.
 */
internal data class DualScreenSplit(
    val main: TouchScreenRegion,
    val touch: TouchScreenRegion,
    val largeScreen: LargeScreen? = null,
) {
    val regions get() = listOf(main, touch)

    /** One screen above the other, not side by side. */
    val stacked get() = main.bottom <= touch.top || touch.bottom <= main.top

    fun swapped() = DualScreenSplit(main = touch, touch = main, largeScreen = largeScreen)
}

/**
 * A combined DS/3DS/Wii U frame. [touchRegion] is the touch screen and [mainRegion] the other
 * screen, both as fractions of the frame. With a second display, the renderer shows
 * [mainRegion] on the main display and [touchRegion] on the second one.
 */
internal data class ConsoleScreenLayout(
    val frameAspect: Float,
    val screenAspect: Float,
    val touchRegion: TouchScreenRegion,
    val mainRegion: TouchScreenRegion,
    val options: List<CoreVariable>,
) {
    val mainScreenAspect: Float
        get() = frameAspect * (mainRegion.right - mainRegion.left) / (mainRegion.bottom - mainRegion.top)

    val split get() = DualScreenSplit(mainRegion, touchRegion)

    companion object {
        fun forCore(core: CoreID): ConsoleScreenLayout? = forConsole(core, isLandscape = false, desktop = false)

        fun forDesktop(
            core: CoreID,
            isLandscape: Boolean,
        ): ConsoleScreenLayout? = forConsole(core, isLandscape, desktop = true)

        private fun forConsole(
            core: CoreID,
            isLandscape: Boolean,
            desktop: Boolean,
        ): ConsoleScreenLayout? =
            when (core) {
                CoreID.MELONDS_DS ->
                    ConsoleScreenLayout(
                        if (isLandscape) 8f / 3f else 4f / 6f,
                        4f / 3f,
                        if (isLandscape) {
                            TouchScreenRegion(0.5f, 0f, 1f, 1f)
                        } else {
                            TouchScreenRegion(0f, 0.5f, 1f, 1f)
                        },
                        if (isLandscape) {
                            TouchScreenRegion(0f, 0f, 0.5f, 1f)
                        } else {
                            TouchScreenRegion(0f, 0f, 1f, 0.5f)
                        },
                        listOf(
                            CoreVariable(
                                MELONDSDS_LAYOUT_KEY,
                                if (isLandscape) MELONDSDS_DUAL_LANDSCAPE else MELONDSDS_DUAL_PORTRAIT,
                            ),
                            CoreVariable("melonds_screen_gap", "0"),
                        ),
                    )
                CoreID.CITRA, CoreID.AZAHAR ->
                    ConsoleScreenLayout(
                        if (isLandscape) 3f else 5f / 6f,
                        4f / 3f,
                        if (isLandscape) {
                            TouchScreenRegion(5f / 9f, 0f, 1f, 1f)
                        } else {
                            TouchScreenRegion(0.1f, 0.5f, 0.9f, 1f)
                        },
                        if (isLandscape) {
                            TouchScreenRegion(0f, 0f, 5f / 9f, 1f)
                        } else {
                            TouchScreenRegion(0f, 0f, 1f, 0.5f)
                        },
                        listOf(
                            CoreVariable(
                                CITRA_LAYOUT_KEY,
                                if (isLandscape) CITRA_DUAL_LANDSCAPE else CITRA_DUAL_PORTRAIT,
                            ),
                            CoreVariable(CITRA_SWAP_KEY, CITRA_SWAP_TOP),
                        ).map { CoreOptionNames.forCore(core, it) },
                    )
                CoreID.CEMU -> {
                    val stacked = isLandscape || !desktop
                    val view = "side_by_side"
                    ConsoleScreenLayout(
                        CemuScreenLayout.aspectRatio(view, stacked),
                        16f / 9f,
                        checkNotNull(CemuScreenLayout.touchRegion(view, stacked)),
                        // TV above the GamePad when stacked, to its left otherwise.
                        if (stacked) TouchScreenRegion(0f, 0f, 1f, 2f / 3f) else TouchScreenRegion(0f, 0f, 0.5f, 1f),
                        listOf(
                            CoreVariable(CEMU_VIEW_KEY, view),
                            CoreVariable(CEMU_LAYOUT_KEY, CemuScreenLayout.nativeLayout(stacked)),
                        ),
                    )
                }
                else -> null
            }
    }
}
