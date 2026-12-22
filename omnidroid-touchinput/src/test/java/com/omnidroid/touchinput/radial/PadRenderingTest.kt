package com.omnidroid.touchinput.radial

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import com.omnidroid.touchinput.radial.settings.TouchControllerID
import com.omnidroid.touchinput.radial.settings.TouchControllerSettingsManager
import com.omnidroid.touchinput.radial.ui.PadButtonShape
import gg.padkit.PadKit
import gg.padkit.config.HapticFeedbackType
import gg.padkit.inputevents.InputEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Draws real layouts. The pictures are saved in build/reports/pads for review. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w640dp-h360dp-land-xhdpi")
class PadRenderingTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val theme = mutableStateOf(OmnidroidPadTheme.gray())
    private val controller = mutableStateOf(TouchControllerID.SNES)

    private val events = mutableListOf<InputEvent>()

    private fun setContent() {
        rule.setContent {
            PadKit(onInputEvents = { events += it }, hapticFeedbackType = HapticFeedbackType.NONE) {
                val config = TouchControllerID.getConfig(controller.value)
                val settings = TouchControllerSettingsManager.Settings()
                CompositionLocalProvider(LocalOmnidroidPadTheme provides theme.value) {
                    // Half dark and half bright, like the games the pads sit on.
                    Row(Modifier.size(480.dp, 300.dp).background(Color(0xFF14213D))) {
                        Box(Modifier.width(240.dp).fillMaxHeight()) {
                            config.leftComposable(this@PadKit, Modifier.fillMaxSize(), settings)
                        }
                        Box(Modifier.width(240.dp).fillMaxHeight().background(Color(0xFFE9D8A6))) {
                            config.rightComposable(this@PadKit, Modifier.fillMaxSize(), settings)
                        }
                    }
                }
            }
        }
    }

    private fun draw(
        name: String,
        id: TouchControllerID,
        padTheme: OmnidroidPadTheme,
    ): Bitmap {
        controller.value = id
        theme.value = padTheme
        rule.waitForIdle()
        val view = rule.activity.window.decorView
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        rule.runOnUiThread { view.draw(android.graphics.Canvas(bitmap)) }
        val file = File("build/reports/pads/$name.png").apply { parentFile?.mkdirs() }
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return bitmap
    }

    private val styles =
        mapOf(
            "gray" to { _: TouchControllerID -> OmnidroidPadTheme.gray() },
            "accent" to { _ -> OmnidroidPadTheme.accent(Color(0xFF00B33C), Color.White) },
            "black" to { _ -> OmnidroidPadTheme.black() },
            "outline" to { _ -> OmnidroidPadTheme.outline() },
            "solid" to { _ -> OmnidroidPadTheme.solid() },
            "classic" to { id -> OmnidroidPadTheme.classic(ConsoleButtonColors.forController(id)) },
        )

    @Test
    fun `every style, shape and D-pad look draws its own picture`() {
        setContent()
        for (id in listOf(TouchControllerID.SNES, TouchControllerID.N64, TouchControllerID.PSX_DUALSHOCK)) {
            val pictures = mutableMapOf<Int, String>()
            for ((name, style) in styles) {
                for (shape in PadButtonShape.entries) {
                    for (dpad in DpadLook.entries) {
                        val picture = "$id-$name-$shape-$dpad"
                        val look = style(id).copy(buttonShape = shape, dpadLook = dpad)
                        val bitmap = draw(picture, id, look)
                        val same = pictures.put(bitmap.pixelHash(), picture)
                        assertNull("$picture looks like $same", same)
                    }
                }
            }
        }
    }

    /** Shape corners and the gaps between arrows must press exactly what they press today. */
    @Test
    fun `touch areas don't depend on the look`() {
        setContent()
        val looks =
            listOf(
                OmnidroidPadTheme.gray(),
                OmnidroidPadTheme(buttonShape = PadButtonShape.ROUNDED_SQUARE, dpadLook = DpadLook.ARROWS),
                OmnidroidPadTheme(buttonShape = PadButtonShape.SQUIRCLE, dpadLook = DpadLook.ARROWS),
            )
        val presses =
            looks.map { look ->
                theme.value = look
                rule.waitForIdle()
                events.clear()
                rule.onRoot().performTouchInput {
                    for (x in 10..470 step 20) {
                        for (y in 10..290 step 20) {
                            down(Offset(x.dp.toPx(), y.dp.toPx()))
                            up()
                        }
                    }
                }
                rule.waitForIdle()
                events.toList()
            }
        assertTrue(presses.first().size > 50)
        presses.forEach { assertEquals(presses.first(), it) }
    }

    private fun Bitmap.pixelHash(): Int {
        val pixels = IntArray(width * height)
        getPixels(pixels, 0, width, 0, 0, width, height)
        return pixels.contentHashCode()
    }
}
