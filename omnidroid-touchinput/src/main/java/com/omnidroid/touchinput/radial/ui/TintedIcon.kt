package com.omnidroid.touchinput.radial.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorProducer
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics

/**
 * Draws [painter] fitted and centred like Material's `Icon`, but reads [tint] while drawing, so
 * a tint that follows pressed state redraws the icon without recomposing it.
 */
@Composable
internal fun TintedIcon(
    painter: Painter,
    tint: ColorProducer,
    contentDescription: String?,
    modifier: Modifier = Modifier,
) {
    val semantics =
        if (contentDescription != null) {
            Modifier.semantics {
                this.contentDescription = contentDescription
                role = Role.Image
            }
        } else {
            Modifier
        }
    Box(
        modifier
            .then(semantics)
            .drawWithCache {
                val intrinsic = painter.intrinsicSize
                val fits = intrinsic.isSpecified && intrinsic.width > 0f && intrinsic.height > 0f
                val drawSize =
                    if (fits && size.minDimension > 0f) {
                        val scale = ContentScale.Fit.computeScaleFactor(intrinsic, size)
                        Size(intrinsic.width * scale.scaleX, intrinsic.height * scale.scaleY)
                    } else {
                        size
                    }
                val topLeft = Offset((size.width - drawSize.width) / 2f, (size.height - drawSize.height) / 2f)
                var lastColor = Color.Unspecified
                var filter: ColorFilter? = null
                onDrawBehind {
                    val color = tint()
                    if (color != lastColor) {
                        lastColor = color
                        filter = if (color.isSpecified) ColorFilter.tint(color) else null
                    }
                    translate(topLeft.x, topLeft.y) {
                        with(painter) { draw(drawSize, colorFilter = filter) }
                    }
                }
            },
    )
}
