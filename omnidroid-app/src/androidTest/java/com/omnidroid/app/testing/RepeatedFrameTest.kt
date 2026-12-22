package com.omnidroid.app.testing

import android.graphics.Color
import android.os.SystemClock
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.IntSize
import com.omnidroid.app.shared.game.GameScreenSettings
import com.omnidroid.app.shared.game.GameViewport
import com.omnidroid.app.shared.game.placeIn
import com.omnidroid.app.shared.game.relativeTo
import com.omnidroid.app.shared.game.view.IRetroGameView
import com.omnidroid.common.graphics.takeScreenshot
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized

/**
 * The test core sends a new picture on every fourth frame and repeats it on the others. The pictures
 * count up, so one from an older buffer shows as a step back.
 */
@RunWith(Parameterized::class)
internal class RepeatedFrameTest(
    private val renderer: TestRenderer,
    private val speed: Float,
) {
    @get:Rule
    val compose = createAndroidComposeRule<LibraryStressActivity>()

    @Test
    fun repeatedFramesNeverShowAnOlderPicture() =
        runBlocking {
            val view = compose.startTestCore(renderer, TestPicture.REPEATED_FRAMES)
            compose.runOnUiThread { view.frameSpeed = speed }
            val image = GameScreenSettings().placeIn(view.host, 2f / 3f).image.relativeTo(view.host)
            view.placePicture(GameViewport(image, false, IntSize(256, 384)))

            val seen = mutableListOf<Sample>()
            val end = SystemClock.uptimeMillis() + SAMPLING_MS
            while (SystemClock.uptimeMillis() < end) {
                seen += view.sample(image.top + image.height / 2, image.left, image.width)
            }

            // After a long pause the counter may have gone all the way round.
            val steps = seen.zipWithNext().filter { (a, b) -> b.time - a.time < MAX_PAUSE_MS }
            assertTrue("Only ${steps.size} samples were close enough together", steps.size >= 20)
            assertTrue("The picture hardly changed: $seen", seen.map { it.counter }.distinct().size >= 8)
            val back = steps.filter { (a, b) -> (b.counter - a.counter).mod(COUNTER_VALUES) >= COUNTER_VALUES / 2 }
            assertTrue("${back.size} of ${steps.size} steps went back: $back", back.isEmpty())
        }

    private suspend fun IRetroGameView.sample(
        y: Float,
        left: Float,
        width: Float,
    ): Sample {
        val time = SystemClock.uptimeMillis()
        val surface = checkNotNull(checkNotNull(previewSurface()).takeScreenshot(SAMPLE_SIZE, smooth = false))
        val counter =
            (0 until COUNTER_BITS).fold(0) { value, column ->
                val x = left + width * (column + 0.5f) / COUNTER_BITS
                val pixel = surface.getPixel((x * surface.width).toInt(), (y * surface.height).toInt())
                value * 2 + if (Color.green(pixel) > 127) 1 else 0
            }
        surface.recycle()
        return Sample(time, counter)
    }

    private data class Sample(
        val time: Long,
        val counter: Int,
    )

    companion object {
        private const val COUNTER_BITS = 4
        private const val COUNTER_VALUES = 16
        private const val SAMPLE_SIZE = 160
        private const val SAMPLING_MS = 5_000L
        private const val MAX_PAUSE_MS = 300L

        @JvmStatic
        @Parameterized.Parameters(name = "{0} at {1}x")
        fun cases() = TestRenderer.entries.flatMap { renderer -> listOf(0.5f, 1f).map { arrayOf(renderer, it) } }
    }
}
