package com.omnidroid.touchinput.radial.ui

import android.graphics.BlurMaskFilter
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.BoxWithConstraintsScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorProducer
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.ceil

private data class ShadowKey(
    val width: Int,
    val height: Int,
    val cornerRadius: Float,
    val color: Int,
    val blurRadius: Float,
    val padding: Int,
    val outline: PadOutline = PadOutline.CIRCLE,
)

/**
 * Blurred shadows are expensive to render, so identical ones are shared. The cache is bounded:
 * editor sliders produce a new size on every drag step, and an unbounded map kept each bitmap.
 */
private object ShadowCache {
    private const val MAX_ENTRIES = 48
    private val bitmaps = BoundedLruCache<ShadowKey, ImageBitmap>(MAX_ENTRIES)

    fun getOrCreate(key: ShadowKey): ImageBitmap = bitmaps.getOrPut(key) { render(key) }

    private fun render(key: ShadowKey): ImageBitmap {
        val bitmap = ImageBitmap(key.width + key.padding * 2, key.height + key.padding * 2)
        val paint =
            android.graphics.Paint().apply {
                isAntiAlias = true
                color = key.color
                maskFilter = BlurMaskFilter(key.blurRadius, BlurMaskFilter.Blur.NORMAL)
            }
        val inset = key.padding.toFloat()
        if (key.outline != PadOutline.CIRCLE) {
            val points = outlinePoints(key.outline, Size(key.width.toFloat(), key.height.toFloat()))
            val path = points.map { it + Offset(inset, inset) }.toPath()
            Canvas(bitmap).nativeCanvas.drawPath(path.asAndroidPath(), paint)
            return bitmap
        }
        Canvas(bitmap).nativeCanvas.drawRoundRect(
            inset,
            inset,
            inset + key.width,
            inset + key.height,
            key.cornerRadius,
            key.cornerRadius,
            paint,
        )
        return bitmap
    }
}

/**
 * Draws the glass fill, border and shadow. [fill] and [border] are read while drawing, so a
 * colour that follows pressed state only redraws: no recomposition and no cache rebuild.
 */
internal fun Modifier.glassSurface(
    cornerRadius: Dp,
    fill: ColorProducer,
    border: ColorProducer,
    borderWidth: Dp,
    shadowColor: Color,
    shadowWidth: Dp,
    outline: PadOutline = PadOutline.CIRCLE,
): Modifier =
    if (outline == PadOutline.CIRCLE) {
        roundGlass(cornerRadius, fill, border, borderWidth, shadowColor, shadowWidth)
    } else {
        outlinedGlass(outline, fill, border, borderWidth, shadowColor, shadowWidth)
    }

private fun Modifier.outlinedGlass(
    outline: PadOutline,
    fill: ColorProducer,
    border: ColorProducer,
    borderWidth: Dp,
    shadowColor: Color,
    shadowWidth: Dp,
): Modifier =
    drawWithCache {
        if (size.width <= 0f || size.height <= 0f) {
            return@drawWithCache onDrawWithContent { drawContent() }
        }

        val margin = size.minDimension * (1f - outline.scale) / 2f
        val inner = Size(size.width - margin * 2, size.height - margin * 2)
        val fillPath = outlinePoints(outline, size, margin).toPath()

        val blurRadiusPx = shadowWidth.toPx()
        val shadowPadding = ceil(blurRadiusPx).toInt()
        val shadowBitmap =
            if (shadowColor.alpha > 0f && blurRadiusPx > 0f) {
                ShadowCache.getOrCreate(
                    ShadowKey(
                        width = inner.width.toInt().coerceAtLeast(1),
                        height = inner.height.toInt().coerceAtLeast(1),
                        cornerRadius = 0f,
                        color = shadowColor.toArgb(),
                        blurRadius = blurRadiusPx,
                        padding = shadowPadding,
                        outline = outline,
                    ),
                )
            } else {
                null
            }
        val shadowOffset = Offset(margin - shadowPadding, margin - shadowPadding)

        val strokeWidthPx = if (borderWidth > 0.dp) borderWidth.toPx() else 0f
        val stroke = if (strokeWidthPx > 0f) Stroke(width = strokeWidthPx, join = StrokeJoin.Round) else null
        val borderPath = outlinePoints(outline, size, margin + strokeWidthPx / 2f).toPath()

        onDrawWithContent {
            if (shadowBitmap != null) drawImage(shadowBitmap, topLeft = shadowOffset)

            val fillColor = fill()
            if (fillColor.alpha > 0f) drawPath(fillPath, fillColor)

            if (stroke != null) {
                val borderColor = border()
                if (borderColor.alpha > 0f) drawPath(borderPath, borderColor, style = stroke)
            }

            drawContent()
        }
    }

private fun Modifier.roundGlass(
    cornerRadius: Dp,
    fill: ColorProducer,
    border: ColorProducer,
    borderWidth: Dp,
    shadowColor: Color,
    shadowWidth: Dp,
): Modifier =
    drawWithCache {
        if (size.width <= 0f || size.height <= 0f) {
            return@drawWithCache onDrawWithContent { drawContent() }
        }

        val blurRadiusPx = shadowWidth.toPx()
        val cornerRadiusPx = minOf(cornerRadius.toPx(), size.minDimension / 2f)
        val corner = CornerRadius(cornerRadiusPx, cornerRadiusPx)

        val shouldDrawShadow = shadowColor.alpha > 0f && blurRadiusPx > 0f
        val shadowPadding = if (shouldDrawShadow) ceil(blurRadiusPx).toInt().coerceAtLeast(0) else 0
        val shadowBitmap =
            if (shouldDrawShadow) {
                ShadowCache.getOrCreate(
                    ShadowKey(
                        width = size.width.toInt().coerceAtLeast(1),
                        height = size.height.toInt().coerceAtLeast(1),
                        cornerRadius = cornerRadiusPx,
                        color = shadowColor.toArgb(),
                        blurRadius = blurRadiusPx,
                        padding = shadowPadding,
                    ),
                )
            } else {
                null
            }
        val shadowOffset = Offset(-shadowPadding.toFloat(), -shadowPadding.toFloat())

        val strokeWidthPx = if (borderWidth > 0.dp) borderWidth.toPx() else 0f
        val halfStroke = strokeWidthPx / 2f
        val borderTopLeft = Offset(halfStroke, halfStroke)
        val borderSize =
            Size(
                (size.width - strokeWidthPx).coerceAtLeast(0f),
                (size.height - strokeWidthPx).coerceAtLeast(0f),
            )
        val borderCorner =
            CornerRadius(
                (cornerRadiusPx - halfStroke).coerceAtLeast(0f),
                (cornerRadiusPx - halfStroke).coerceAtLeast(0f),
            )
        val stroke = if (strokeWidthPx > 0f) Stroke(width = strokeWidthPx) else null

        onDrawWithContent {
            if (shadowBitmap != null) drawImage(shadowBitmap, topLeft = shadowOffset)

            val fillColor = fill()
            if (fillColor.alpha > 0f) {
                drawRoundRect(color = fillColor, size = size, cornerRadius = corner)
            }

            if (stroke != null) {
                val borderColor = border()
                if (borderColor.alpha > 0f) {
                    drawRoundRect(
                        color = borderColor,
                        topLeft = borderTopLeft,
                        size = borderSize,
                        cornerRadius = borderCorner,
                        style = stroke,
                    )
                }
            }

            drawContent()
        }
    }

/** A glass surface whose content needs its constraints, such as icons and labels sized to it. */
@Composable
fun GlassSurface(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = Dp.Infinity,
    fillColor: Color = Color.White.copy(alpha = 0.15f),
    borderColor: Color = Color.Transparent,
    borderWidth: Dp = 0.dp,
    shadowColor: Color = Color.Black.copy(alpha = 0.3f),
    shadowWidth: Dp = 1.dp,
    content: @Composable BoxWithConstraintsScope.() -> Unit = { },
) {
    GlassSurface(
        modifier = modifier,
        cornerRadius = cornerRadius,
        fill = { fillColor },
        border = { borderColor },
        borderWidth = borderWidth,
        shadowColor = shadowColor,
        shadowWidth = shadowWidth,
        content = content,
    )
}

/** [GlassSurface] with draw-time colours, for surfaces that follow pressed state. */
@Composable
fun GlassSurface(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = Dp.Infinity,
    fill: ColorProducer,
    border: ColorProducer,
    borderWidth: Dp = 0.dp,
    shadowColor: Color = Color.Black.copy(alpha = 0.3f),
    shadowWidth: Dp = 1.dp,
    outline: PadOutline = PadOutline.CIRCLE,
    content: @Composable BoxWithConstraintsScope.() -> Unit,
) {
    BoxWithConstraints(
        contentAlignment = Alignment.Center,
        modifier = modifier.glassSurface(cornerRadius, fill, border, borderWidth, shadowColor, shadowWidth, outline),
        content = content,
    )
}

/** A glass surface with no content: skips the subcomposition that [GlassSurface] needs. */
@Composable
fun GlassPanel(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = Dp.Infinity,
    fill: ColorProducer,
    border: ColorProducer,
    borderWidth: Dp = 0.dp,
    shadowColor: Color = Color.Black.copy(alpha = 0.3f),
    shadowWidth: Dp = 1.dp,
    outline: PadOutline = PadOutline.CIRCLE,
) {
    Box(modifier.glassSurface(cornerRadius, fill, border, borderWidth, shadowColor, shadowWidth, outline))
}
