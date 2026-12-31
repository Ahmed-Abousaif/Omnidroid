package com.omnidroid.app.mobile.feature.library

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import coil.compose.AsyncImage
import com.omnidroid.app.mobile.shared.compose.ui.homeChromeColor
import com.omnidroid.app.shared.covers.backdropRequest
import com.omnidroid.lib.library.db.entity.Game
import kotlin.math.roundToInt

/** Blurred cover of the selected game, meant to sit behind the whole library chrome. */
@Composable
internal fun ConsoleBackdrop(
    game: Game?,
    modifier: Modifier = Modifier,
    preferredCoverUrl: String? = null,
) {
    BoxWithConstraints(modifier = modifier) {
        val context = LocalContext.current
        val longest = maxOf(maxWidth.value, maxHeight.value, 1f)
        val width = (128f * maxWidth.value / longest).roundToInt().coerceIn(1, 128)
        val height = (128f * maxHeight.value / longest).roundToInt().coerceIn(1, 128)
        val radius = (36f * 128f / longest).roundToInt().coerceIn(1, 32)
        // The next backdrop fades in over the last one instead of over nothing.
        val last = remember { LastBackdrop() }
        val request =
            remember(
                game?.id,
                game?.coverFrontUrl,
                game?.customCoverPath,
                preferredCoverUrl,
                width,
                height,
                radius,
                context,
            ) {
                game?.let {
                    val overAnother = { last.painter != null }
                    backdropRequest(context, it, width, height, radius, preferredCoverUrl, overAnother)
                }
            }
        val fallback = ColorPainter(homeChromeColor)
        AsyncImage(
            model = request,
            contentDescription = null,
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.FillBounds,
            alpha = 0.5f,
            placeholder = last.painter,
            onSuccess = { last.painter = it.painter },
            onError = { last.painter = it.painter },
            fallback = fallback,
            error = fallback,
        )
        val chrome = homeChromeColor
        Box(
            modifier =
                Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0f to chrome.copy(alpha = 0.35f),
                            0.6f to chrome.copy(alpha = 0.65f),
                            1f to chrome.copy(alpha = 0.95f),
                        ),
                    ),
        )
    }
}

/** What the backdrop showed last. Not observable: only the next request reads it. */
private class LastBackdrop {
    var painter: Painter? = null
}

/** Extends the content upward by [amount], so it can reach under chrome laid over this area. */
internal fun Modifier.bleedTop(amount: Dp): Modifier =
    layout { measurable, constraints ->
        val extra = amount.roundToPx().coerceAtLeast(0)
        val placeable =
            measurable.measure(
                constraints.copy(
                    minHeight = constraints.minHeight + extra,
                    maxHeight = constraints.maxHeight + extra,
                ),
            )
        layout(constraints.maxWidth, constraints.maxHeight) {
            placeable.place(0, -extra)
        }
    }
