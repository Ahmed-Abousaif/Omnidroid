package com.omnidroid.app.mobile.shared.compose.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.omnidroid.R

/*
 * Continue and Favorite share one look wherever games are shown: the top bar's dark pill with a thin
 * border and an accent icon, so covers stay the focus. On a cover the pill is see-through dark in
 * either theme; in a list row it takes the chrome panel colours.
 */

private val ChipLabelSizes = listOf(13.sp, 12.sp, 11.sp, 10.sp, 9.sp)

/** How the Continue pill fits its width: label size, and whether the play icon still fits beside it. */
private data class ContinueFit(
    val labelSize: TextUnit?,
    val showIcon: Boolean,
)

private data class ChipColors(
    val fill: Color,
    val border: Color,
    val text: Color,
)

@Composable
private fun chipColors(onCover: Boolean): ChipColors =
    if (onCover) {
        ChipColors(Color.Black.copy(alpha = 0.62f), Color.White.copy(alpha = 0.18f), Color.White)
    } else {
        ChipColors(chromeColors.panel, chromeColors.panelBorder, chromeColors.content)
    }

/**
 * Dark pill with an accent play icon and "Continue". With [fillWidth] it spans its slot and keeps the
 * word whenever it fits, dropping the icon first; the icon shows alone only when even that can't fit.
 */
@Composable
internal fun ContinueChip(
    modifier: Modifier = Modifier,
    height: Dp = 26.dp,
    onCover: Boolean = true,
    fillWidth: Boolean = false,
) {
    val colors = chipColors(onCover)
    val scale = LocalAdaptiveLayout.current.uiScale
    val chipHeight = height * scale
    val iconSize = chipHeight * 0.62f
    val gap = 4.dp * scale
    val padStart = if (fillWidth) 6.dp * scale else chipHeight * 0.28f
    val padEnd = if (fillWidth) 6.dp * scale else chipHeight * 0.45f
    // The play glyph sits right of centre in its box, so a centred icon and label look shifted right;
    // nudging both left puts them on the optical centre without taking any width.
    val opticalShift = if (fillWidth) iconSize * 0.135f else 0.dp
    val label = stringResource(R.string.continue_playing)
    val baseStyle =
        MaterialTheme.typography.labelLarge.copy(
            fontWeight = FontWeight.Bold,
            platformStyle = PlatformTextStyle(includeFontPadding = false),
        )
    BoxWithConstraints(modifier = modifier) {
        val density = LocalDensity.current
        val measurer = rememberTextMeasurer()
        val fit =
            remember(maxWidth, label, baseStyle, density, chipHeight, fillWidth) {
                val sizes = ChipLabelSizes.map { it * scale }
                val candidates =
                    sizes.map { ContinueFit(it, showIcon = true) } +
                        if (fillWidth) sizes.map { ContinueFit(it, showIcon = false) } else emptyList()
                candidates.firstOrNull { candidate ->
                    val size = candidate.labelSize ?: return@firstOrNull false
                    val text =
                        measurer.measure(
                            text = label,
                            style = baseStyle.copy(fontSize = size, lineHeight = size),
                            maxLines = 1,
                            softWrap = false,
                        )
                    val icon = if (candidate.showIcon) iconSize + gap else 0.dp
                    with(density) { text.size.width.toDp() } + icon + padStart + padEnd <= maxWidth
                } ?: ContinueFit(labelSize = null, showIcon = true)
            }
        val labelSize = fit.labelSize
        Row(
            modifier =
                Modifier
                    .height(chipHeight)
                    .clip(CircleShape)
                    .background(colors.fill)
                    .border(1.dp, colors.border, CircleShape)
                    .then(
                        when {
                            labelSize == null -> Modifier.width(chipHeight)
                            fillWidth -> Modifier.fillMaxWidth().padding(start = padStart, end = padEnd)
                            else -> Modifier.padding(start = padStart, end = padEnd)
                        },
                    ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            val shift = Modifier.offset(x = if (fit.showIcon && labelSize != null) -opticalShift else 0.dp)
            if (fit.showIcon) {
                Icon(
                    imageVector = Icons.Filled.PlayArrow,
                    contentDescription = if (labelSize == null) label else null,
                    modifier = shift.size(iconSize),
                    tint = libraryAccentColor,
                )
            }
            if (labelSize != null) {
                if (fit.showIcon) Spacer(modifier = Modifier.width(gap))
                Text(
                    text = label,
                    modifier = shift,
                    style = baseStyle.copy(fontSize = labelSize, lineHeight = labelSize),
                    color = colors.text,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
    }
}

/** Dark circle with an accent heart, marking a favorite on covers and list rows. */
@Composable
internal fun FavoriteChip(
    modifier: Modifier = Modifier,
    size: Dp = 22.dp,
    onCover: Boolean = true,
) {
    val colors = chipColors(onCover)
    val chipSize = size * LocalAdaptiveLayout.current.uiScale
    Box(
        modifier =
            modifier
                .size(chipSize)
                .clip(CircleShape)
                .background(colors.fill)
                .border(1.dp, colors.border, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = Icons.Filled.Favorite,
            contentDescription = stringResource(R.string.favorites),
            modifier = Modifier.size(chipSize * 0.58f),
            tint = libraryAccentColor,
        )
    }
}
