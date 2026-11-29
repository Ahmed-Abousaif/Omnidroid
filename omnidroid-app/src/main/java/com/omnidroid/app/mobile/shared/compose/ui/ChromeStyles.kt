package com.omnidroid.app.mobile.shared.compose.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/** Icon tint for something that is on or off, such as a tab or a favourite: the accent when on. */
@Composable
@ReadOnlyComposable
fun chromeSelectionTint(selected: Boolean): Color = if (selected) libraryAccentColor else chromeColors.muted

/** The chrome's pill: panel fill with a thin border, as behind the zoom slider and the layout toggle. */
@Composable
@ReadOnlyComposable
fun Modifier.chromePill(): Modifier =
    background(chromeColors.panel, CircleShape)
        .border(BorderStroke(1.dp, chromeColors.panelBorder), CircleShape)
