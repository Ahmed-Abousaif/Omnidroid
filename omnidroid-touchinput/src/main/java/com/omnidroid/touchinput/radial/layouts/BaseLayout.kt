package com.omnidroid.touchinput.radial.layouts

import android.content.res.Configuration
import androidx.compose.foundation.layout.absolutePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.omnidroid.touchinput.radial.LocalOmnidroidPadTheme
import com.omnidroid.touchinput.radial.settings.TouchControllerSettingsManager
import gg.padkit.PadKitScope
import gg.padkit.layouts.radial.LayoutRadial
import gg.padkit.layouts.radial.secondarydials.LayoutRadialSecondaryDialsScope

val LocalTouchControlsTopClearance = compositionLocalOf { 0.dp }

context(PadKitScope)
@Composable
fun BaseLayoutLeft(
    modifier: Modifier = Modifier,
    settings: TouchControllerSettingsManager.Settings,
    primaryDial: @Composable () -> Unit,
    secondaryDials: @Composable LayoutRadialSecondaryDialsScope.() -> Unit,
) {
    LayoutRadial(
        modifier =
            modifier
                .padMargins(settings, leftPad = true)
                .padding(LocalOmnidroidPadTheme.current.padding),
        primaryDial = primaryDial,
        secondaryDials = secondaryDials,
        primaryDialMaxSize = primaryDialMaxSize(settings.scale),
        secondaryDialsBaseRotationInDegrees = settings.rotation * TouchControllerSettingsManager.MAX_ROTATION,
    )
}

context(PadKitScope)
@Composable
fun BaseLayoutRight(
    modifier: Modifier = Modifier,
    settings: TouchControllerSettingsManager.Settings,
    primaryDial: @Composable () -> Unit,
    secondaryDials: @Composable LayoutRadialSecondaryDialsScope.() -> Unit,
) {
    LayoutRadial(
        modifier =
            modifier
                .padMargins(settings, leftPad = false)
                .padding(LocalOmnidroidPadTheme.current.padding),
        primaryDial = primaryDial,
        secondaryDials = secondaryDials,
        primaryDialMaxSize = primaryDialMaxSize(settings.scale),
        secondaryDialsBaseRotationInDegrees = -settings.rotation * TouchControllerSettingsManager.MAX_ROTATION,
    )
}

@Composable
private fun Modifier.padMargins(
    settings: TouchControllerSettingsManager.Settings,
    leftPad: Boolean,
): Modifier {
    val configuration = LocalConfiguration.current
    val maximum =
        if (configuration.orientation == Configuration.ORIENTATION_LANDSCAPE) {
            TouchControllerSettingsManager.MAX_MARGINS
        } else {
            maxOf(TouchControllerSettingsManager.MAX_MARGIN_Y_PORTRAIT, configuration.screenHeightDp * 0.55f)
        }
    val requestedMargin = maximum.dp * settings.marginY
    val horizontalMargin = TouchControllerSettingsManager.MAX_MARGINS.dp * settings.marginX
    val topClearance = LocalTouchControlsTopClearance.current
    val margins =
        absolutePadding(
            left = if (leftPad) horizontalMargin else 0.dp,
            right = if (leftPad) 0.dp else horizontalMargin,
            bottom = if (topClearance == 0.dp) requestedMargin else 0.dp,
        )
    if (topClearance == 0.dp) return margins

    return margins.layout { measurable, constraints ->
        val availableHeight =
            if (constraints.hasBoundedHeight) {
                (constraints.maxHeight - topClearance.roundToPx()).coerceAtLeast(0)
            } else {
                constraints.maxHeight
            }
        // Measure the pad first so lifting it into the shortcut row does not shrink it.
        val pad = measurable.measure(constraints.copy(minHeight = 0, maxHeight = availableHeight))
        val bottomMargin = requestedMargin.roundToPx().coerceIn(0, availableHeight - pad.height)
        val height = constraints.constrainHeight(pad.height + bottomMargin)
        layout(pad.width, height) {
            pad.place(0, height - pad.height - bottomMargin)
        }
    }
}

private fun primaryDialMaxSize(scale: Float) =
    160.dp * lerp(TouchControllerSettingsManager.MIN_SCALE, TouchControllerSettingsManager.MAX_SCALE, scale)
