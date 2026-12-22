package com.omnidroid.touchinput.radial.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.omnidroid.touchinput.radial.LocalOmnidroidPadTheme

@Composable
fun OmnidroidControlBackground(
    modifier: Modifier = Modifier,
    outline: PadOutline = PadOutline.CIRCLE,
) {
    val theme = LocalOmnidroidPadTheme.current
    GlassPanel(
        modifier = modifier.fillMaxSize(),
        fill = { theme.level1Fill },
        border = { theme.level1Border },
        borderWidth = theme.level1BorderWidth,
        shadowColor = theme.level1Shadow,
        shadowWidth = theme.level1ShadowWidth,
        outline = outline,
    )
}
