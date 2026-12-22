package com.omnidroid.touchinput.radial.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PadOutlineTest {
    private val size = Size(100f, 100f)
    private val center = Offset(50f, 50f)

    /** Neighbouring buttons are spaced by their circles, so staying inside one means never overlapping. */
    @Test
    fun `every outline stays inside the round button`() {
        PadOutline.entries.forEach { outline ->
            val margin = size.minDimension * (1f - outline.scale) / 2f
            val reach = outlinePoints(outline, size, margin).maxOf { (it - center).getDistance() }
            assertTrue("$outline reaches $reach", reach <= 50.5f)
            assertTrue("$outline is too small: $reach", reach >= 40f)
        }
    }

    @Test
    fun `arrows point their own way`() {
        fun lean(outline: PadOutline): Offset {
            val points = outlinePoints(outline, size)
            return Offset(
                points.maxOf { it.x } + points.minOf { it.x } - 100f,
                points.maxOf { it.y } + points.minOf { it.y } - 100f,
            )
        }
        assertTrue(lean(PadOutline.ARROW_RIGHT).x > 5f)
        assertTrue(lean(PadOutline.ARROW_LEFT).x < -5f)
        assertTrue(lean(PadOutline.ARROW_UP).y < -5f)
        assertTrue(lean(PadOutline.ARROW_DOWN).y > 5f)
    }

    @Test
    fun `shapes fill a wide button and keep straight sides`() {
        val wide = Size(200f, 40f)
        listOf(PadOutline.ROUNDED_SQUARE, PadOutline.SQUIRCLE).forEach { outline ->
            val points = outlinePoints(outline, wide)
            assertEquals(200f, points.maxOf { it.x }, 0.01f)
            assertEquals(40f, points.maxOf { it.y }, 0.01f)
            assertEquals(0f, points.minOf { it.x }, 0.01f)
            assertTrue(points.any { it.y < 0.01f && it.x in 6f..20.5f })
        }
    }
}
