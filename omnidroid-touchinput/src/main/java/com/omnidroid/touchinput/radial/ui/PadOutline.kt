package com.omnidroid.touchinput.radial.ui

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/**
 * The outline a pad surface is drawn with. Only the drawing changes: touch areas belong to PadKit.
 *
 * [scale] shrinks the surface so its corners stay inside the circle that [CIRCLE] would fill.
 * Layouts place neighbouring buttons by that circle, so no shape can overlap the next button.
 */
enum class PadOutline(
    internal val scale: Float,
) {
    CIRCLE(1f),
    ROUNDED_SQUARE(0.79f),
    SQUIRCLE(0.89f),
    ARROW_LEFT(1f),
    ARROW_UP(1f),
    ARROW_RIGHT(1f),
    ARROW_DOWN(1f),
}

/** The player's choice of button shape. Sticks and dial backgrounds stay round. */
enum class PadButtonShape(
    val outline: PadOutline,
) {
    ROUND(PadOutline.CIRCLE),
    ROUNDED_SQUARE(PadOutline.ROUNDED_SQUARE),
    SQUIRCLE(PadOutline.SQUIRCLE),
    ;

    /** The same shape filling its bounds, for buttons outside the pad. */
    fun asShape(): Shape = if (this == ROUND) CircleShape else PadOutlineShape(outline)
}

private data class PadOutlineShape(
    private val outline: PadOutline,
) : Shape {
    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density,
    ): Outline =
        if (size.minDimension <= 0f) {
            Outline.Rectangle(Rect(Offset.Zero, size))
        } else {
            Outline.Generic(outlinePoints(outline, size).toPath())
        }
}

private const val CORNER_STEPS = 16
private const val ARROW_CORNER_STEPS = 6
private const val ROUNDED_SQUARE_CORNER = 0.18f
private const val SQUIRCLE_EXPONENT = 3f
private const val ARROW_CORNER = 0.09f

/** An arrow pointing right, in a square from -1 to 1. */
private val arrowPoints =
    listOf(
        Offset(-0.62f, -0.62f),
        Offset(0.25f, -0.62f),
        Offset(0.87f, 0f),
        Offset(0.25f, 0.62f),
        Offset(-0.62f, 0.62f),
    )

/** Clockwise points of [outline] in [size], moved [inset] inwards on every side. */
internal fun outlinePoints(
    outline: PadOutline,
    size: Size,
    inset: Float = 0f,
): List<Offset> {
    val inner = Size((size.width - inset * 2).coerceAtLeast(0f), (size.height - inset * 2).coerceAtLeast(0f))
    val points =
        when (outline) {
            PadOutline.CIRCLE -> cornerPoints(inner, cornerFraction = 0.5f, exponent = 2f)
            PadOutline.ROUNDED_SQUARE -> cornerPoints(inner, cornerFraction = ROUNDED_SQUARE_CORNER, exponent = 2f)
            PadOutline.SQUIRCLE -> cornerPoints(inner, cornerFraction = 0.5f, exponent = SQUIRCLE_EXPONENT)
            PadOutline.ARROW_RIGHT -> arrow(inner) { it }
            PadOutline.ARROW_DOWN -> arrow(inner) { Offset(-it.y, it.x) }
            PadOutline.ARROW_LEFT -> arrow(inner) { Offset(-it.x, -it.y) }
            PadOutline.ARROW_UP -> arrow(inner) { Offset(it.y, -it.x) }
        }
    return points.map { it + Offset(inset, inset) }
}

/** A rectangle whose corners are quarter superellipses: 2 is a circle arc, higher is squarer. */
private fun cornerPoints(
    size: Size,
    cornerFraction: Float,
    exponent: Float,
): List<Offset> {
    val corner = min(size.width, size.height) * cornerFraction
    val arc =
        (0..CORNER_STEPS).map { step ->
            val angle = PI / 2 * step / CORNER_STEPS
            Offset(
                sin(angle).coerceAtLeast(0.0).pow(2.0 / exponent).toFloat() * corner,
                cos(angle).coerceAtLeast(0.0).pow(2.0 / exponent).toFloat() * corner,
            )
        }
    val left = corner
    val top = corner
    val right = size.width - corner
    val bottom = size.height - corner
    return arc.map { Offset(right + it.x, top - it.y) } +
        arc.map { Offset(right + it.y, bottom + it.x) } +
        arc.map { Offset(left - it.x, bottom + it.y) } +
        arc.map { Offset(left - it.y, top - it.x) }
}

private fun arrow(
    size: Size,
    rotate: (Offset) -> Offset,
): List<Offset> {
    val half = min(size.width, size.height) / 2f
    val center = Offset(size.width / 2f, size.height / 2f)
    val corners = arrowPoints.map { center + rotate(it) * half }
    val radius = half * 2 * ARROW_CORNER
    return corners.indices.flatMap { index ->
        val corner = corners[index]
        val start = corner.towards(corners[(index + corners.size - 1) % corners.size], radius)
        val end = corner.towards(corners[(index + 1) % corners.size], radius)
        (0..ARROW_CORNER_STEPS).map { step ->
            val t = step.toFloat() / ARROW_CORNER_STEPS
            start * ((1 - t) * (1 - t)) + corner * (2 * t * (1 - t)) + end * (t * t)
        }
    }
}

private fun Offset.towards(
    other: Offset,
    distance: Float,
): Offset {
    val direction = other - this
    val length = direction.getDistance()
    return if (length <= 0f) this else this + direction * (distance / length)
}

internal fun List<Offset>.toPath(): Path =
    Path().also { path ->
        forEachIndexed { index, point ->
            if (index == 0) path.moveTo(point.x, point.y) else path.lineTo(point.x, point.y)
        }
        path.close()
    }
