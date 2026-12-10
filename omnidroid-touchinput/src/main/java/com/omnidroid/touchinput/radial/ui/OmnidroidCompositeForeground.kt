package com.omnidroid.touchinput.radial.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.ui.Modifier
import com.omnidroid.touchinput.radial.LocalOmnidroidPadTheme

@Composable
fun OmnidroidCompositeForeground(pressed: State<Boolean>) {
    val theme = LocalOmnidroidPadTheme.current
    // Pressed is read while drawing, so a press redraws without recomposing.
    GlassPanel(
        modifier = Modifier.fillMaxSize(),
        fill = { theme.compositeFill(pressed.value) },
        border = { theme.compositeBorder(pressed.value) },
        borderWidth = theme.level2BorderWidth,
        shadowColor = theme.level2Shadow,
        shadowWidth = theme.level2ShadowWidth,
    )
}
