package com.omnidroid.touchinput.radial.ui

import androidx.compose.foundation.layout.BoxWithConstraintsScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import com.omnidroid.common.compose.textUnit
import com.omnidroid.touchinput.radial.LocalOmnidroidPadTheme

/** Pressed state is read only while drawing: a press redraws the button without recomposing it. */
@Composable
fun OmnidroidButtonForeground(
    modifier: Modifier = Modifier,
    pressed: State<Boolean>,
    label: (@Composable BoxWithConstraintsScope.() -> Unit),
    icon: (@Composable BoxWithConstraintsScope.() -> Unit),
) {
    val theme = LocalOmnidroidPadTheme.current

    GlassSurface(
        modifier = modifier.fillMaxSize().padding(theme.foregroundPadding),
        fill = { theme.foregroundFill(pressed.value) },
        border = { theme.foregroundBorder(pressed.value) },
        borderWidth = theme.level3BorderWidth,
        shadowColor = theme.level3Shadow,
        shadowWidth = theme.level3ShadowWidth,
        content = {
            icon()
            label()
        },
    )
}

@Composable
fun OmnidroidButtonForeground(
    modifier: Modifier = Modifier,
    pressed: State<Boolean>,
    label: String? = null,
    icon: Int? = null,
    iconScale: Float = 0.5f,
    labelScale: Float = 1.0f,
) {
    OmnidroidButtonForeground(
        modifier = modifier,
        pressed = pressed,
        label = { OmnidroidButtonForegroundLabel(label, labelScale, pressed) },
        icon = { OmnidroidButtonForegroundIcon(icon, iconScale, pressed) },
    )
}

@Composable
private fun BoxWithConstraintsScope.OmnidroidButtonForegroundIcon(
    icon: Int?,
    scale: Float,
    pressedState: State<Boolean>,
) {
    if (icon == null) return
    val theme = LocalOmnidroidPadTheme.current

    TintedIcon(
        modifier = Modifier.size(maxWidth * scale, maxHeight * scale),
        painter = painterResource(icon),
        contentDescription = "",
        tint = { theme.icons(pressedState.value) },
    )
}

@Composable
private fun BoxWithConstraintsScope.OmnidroidButtonForegroundLabel(
    label: String?,
    scale: Float,
    pressedState: State<Boolean>,
) {
    if (label == null) return
    val theme = LocalOmnidroidPadTheme.current
    val fontSize = minOf(maxHeight * 0.5f * scale, maxWidth / label.length * scale)
    // Same merge as Material's Text, with the colour supplied at draw time.
    BasicText(
        modifier = Modifier.wrapContentSize(),
        text = label,
        style =
            LocalTextStyle.current.merge(
                TextStyle(
                    fontSize = fontSize.textUnit(),
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                ),
            ),
        color = { theme.icons(pressedState.value) },
    )
}
