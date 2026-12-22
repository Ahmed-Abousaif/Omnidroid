package com.omnidroid.app.testing

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import com.omnidroid.app.shared.game.GamepadColor
import com.omnidroid.touchinput.radial.LocalOmnidroidPadTheme
import com.omnidroid.touchinput.radial.OmnidroidPadTheme
import com.omnidroid.touchinput.radial.settings.TouchControllerID
import com.omnidroid.touchinput.radial.settings.TouchControllerSettingsManager
import gg.padkit.PadKit
import gg.padkit.config.HapticFeedbackType
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import java.io.File

/** Takes a screenshot of every style, shape and D-pad look on a few layouts, as the GPU draws them. */
class GamepadLookScreenshotTest {
    @get:Rule
    val compose = createAndroidComposeRule<LibraryStressActivity>()

    private val controller = mutableStateOf(TouchControllerID.SNES)
    private val theme = mutableStateOf(OmnidroidPadTheme.gray())

    @Test
    fun everyLookDrawsItsOwnPicture() {
        setContent()
        val folder = File(compose.activity.getExternalFilesDir(null), "pads")
        folder.deleteRecursively()
        folder.mkdirs()
        for (id in listOf(TouchControllerID.SNES, TouchControllerID.N64, TouchControllerID.PSX_DUALSHOCK)) {
            val pictures = mutableMapOf<Int, String>()
            for (style in GamepadColor.keys) {
                for (shape in GamepadColor.shapeKeys) {
                    for (dpad in GamepadColor.dpadKeys) {
                        val name = "$id-$style-$shape-$dpad".lowercase()
                        controller.value = id
                        theme.value = GamepadColor.padTheme(style, Color(0xFF00B33C), Color.White, shape, dpad, id)
                        val bitmap = compose.onNodeWithTag(PAD).captureToImage().asAndroidBitmap()
                        File(folder, "$name.png").outputStream().use {
                            bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
                        }
                        val same = pictures.put(bitmap.pixelHash(), name)
                        assertNull("$name looks like $same", same)
                    }
                }
            }
        }
    }

    private fun setContent() {
        compose.setContent {
            PadKit(onInputEvents = { }, hapticFeedbackType = HapticFeedbackType.NONE) {
                val config = TouchControllerID.getConfig(controller.value)
                val settings = TouchControllerSettingsManager.Settings()
                CompositionLocalProvider(LocalOmnidroidPadTheme provides theme.value) {
                    // Half dark and half bright, like the games the pads sit on.
                    Row(
                        Modifier
                            .testTag(PAD)
                            .fillMaxWidth()
                            .aspectRatio(1.6f)
                            .background(Color(0xFF14213D)),
                    ) {
                        Box(Modifier.weight(1f).fillMaxHeight()) {
                            config.leftComposable(this@PadKit, Modifier.fillMaxSize(), settings)
                        }
                        Box(Modifier.weight(1f).fillMaxHeight().background(Color(0xFFE9D8A6))) {
                            config.rightComposable(this@PadKit, Modifier.fillMaxSize(), settings)
                        }
                    }
                }
            }
        }
    }

    private fun Bitmap.pixelHash(): Int {
        val pixels = IntArray(width * height)
        copy(Bitmap.Config.ARGB_8888, false).getPixels(pixels, 0, width, 0, 0, width, height)
        return pixels.contentHashCode()
    }

    private companion object {
        const val PAD = "pad"
    }
}
