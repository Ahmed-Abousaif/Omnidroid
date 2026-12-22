package com.omnidroid.app.testing

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.PixelFormat
import android.media.ImageReader
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.IntSize
import com.omnidroid.app.shared.game.GameScreenPlacement
import com.omnidroid.app.shared.game.GameScreenSettings
import com.omnidroid.app.shared.game.GameViewport
import com.omnidroid.app.shared.game.placeIn
import com.omnidroid.app.shared.game.relativeTo
import com.omnidroid.app.shared.game.view.IRetroGameView
import com.omnidroid.app.shared.game.viewmodel.ConsoleScreenLayout
import com.omnidroid.lib.library.CoreID
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized

/** Draws the two screens of the test core apart from each other and touches them. */
@RunWith(Parameterized::class)
internal class DualScreenGapTest(
    private val renderer: TestRenderer,
) {
    @get:Rule
    val compose = createAndroidComposeRule<LibraryStressActivity>()

    private val stacked = checkNotNull(ConsoleScreenLayout.forDesktop(CoreID.MELONDS_DS, isLandscape = false))
    private val sideBySide = checkNotNull(ConsoleScreenLayout.forDesktop(CoreID.MELONDS_DS, isLandscape = true))

    @Test
    fun stackedScreensAreDrawnApart() = runBlocking { checkScreensAreDrawnApart(stacked, TestPicture.STACKED_SCREENS) }

    @Test
    fun sideBySideScreensAreDrawnApart() =
        runBlocking { checkScreensAreDrawnApart(sideBySide, TestPicture.SIDE_BY_SIDE_SCREENS) }

    private suspend fun checkScreensAreDrawnApart(
        layout: ConsoleScreenLayout,
        picture: TestPicture,
    ) {
        val view = compose.startTestCore(renderer, picture)
        for (position in listOf(0, 500, 1000)) {
            for (gap in listOf(50, GameScreenSettings.MAX_GAP)) {
                val settings = GameScreenSettings(size = 700, horizontal = position, vertical = position, gap = gap)
                val placement = view.show(settings, layout)
                eventually { assertScreensApart("Position $position, gap $gap", view, placement) }
            }
        }
    }

    @Test
    fun pictureIsTheSameAsBeforeOnceTheGapIsRemoved() =
        runBlocking {
            val view = compose.startTestCore(renderer, TestPicture.STACKED_SCREENS)
            val image = view.show(GameScreenSettings(), stacked).image.relativeTo(view.host)
            lateinit var before: Bitmap
            eventually {
                before = view.copySurface()
                before.assertColor("Upper screen", Color.RED, image.at(0.25f, 0.45f))
                before.assertColor("Lower screen", Color.BLUE, image.at(0.25f, 0.55f))
            }
            val apart = view.show(GameScreenSettings(gap = 200), stacked)
            eventually { assertScreensApart("With a gap", view, apart) }
            view.show(GameScreenSettings(), stacked)
            eventually { assertTrue("The picture changed", before.sameAs(view.copySurface())) }
        }

    @Test
    fun touchesReachTheScreenTheyAreOnAndTheGapIgnoresThem() =
        runBlocking {
            val view = compose.startTestCore(renderer, TestPicture.STACKED_SCREENS)
            val placement = view.show(GameScreenSettings(size = 800, gap = 200), stacked)
            for (part in placement.parts) {
                for (u in listOf(0.01f, 0.5f, 0.99f)) {
                    for (v in listOf(0.01f, 0.5f, 0.99f)) {
                        view.touch(MotionEvent.ACTION_DOWN, part.bounds.at(u, v))
                        val expected = part.source.at(u, v)
                        eventually {
                            val pointer = view.corePointer()
                            assertNotNull("No touch at $u, $v", pointer)
                            assertEquals("x at $u, $v", expected.x * 2 - 1, checkNotNull(pointer).first, 0.02f)
                            assertEquals("y at $u, $v", expected.y * 2 - 1, pointer.second, 0.02f)
                        }
                    }
                }
                // The last touch is still down, so this also shows that moving into the gap lets go.
                view.touch(MotionEvent.ACTION_MOVE, placement.gapCenter())
                eventually { assertNull("The gap was touched", view.corePointer()) }
            }
            view.touch(MotionEvent.ACTION_UP, placement.gapCenter())
        }

    @Test
    fun gapIsNotDrawnWhileASecondDisplayHasTheTouchScreen() =
        runBlocking {
            val view = compose.startTestCore(renderer, TestPicture.STACKED_SCREENS)
            val placement = view.show(GameScreenSettings(gap = 200), stacked)
            eventually { assertScreensApart("Before connecting", view, placement) }
            val image = placement.image.relativeTo(view.host)
            SecondScreen().use { second ->
                view.setDualScreenOutputs(Rect(0f, 0f, 1f, 0.5f), second.reader.surface, Rect(0f, 0.5f, 1f, 1f))
                eventually {
                    val surface = view.copySurface()
                    for (y in listOf(0.1f, 0.5f, 0.9f)) {
                        surface.assertColor("Main screen", Color.RED, image.at(0.25f, y))
                        surface.assertColor("Main screen", Color.GREEN, image.at(0.75f, y))
                    }
                    assertEquals("Left of the second display", Color.BLUE, second.left)
                    assertEquals("Right of the second display", Color.WHITE, second.right)
                }
                view.setDualScreenOutputs(Rect(0f, 0f, 1f, 1f), null, Rect(0f, 0f, 1f, 1f))
                eventually { assertScreensApart("After disconnecting", view, placement) }
            }
        }

    /** Shows the picture the way the game screen does. */
    private suspend fun IRetroGameView.show(
        settings: GameScreenSettings,
        layout: ConsoleScreenLayout,
    ): GameScreenPlacement {
        val placement = settings.placeIn(host, layout.frameAspect, layout.split)
        val parts = if (settings.gap > 0) placement.parts else emptyList()
        placePicture(
            GameViewport(
                placement.image.relativeTo(host),
                parts.isNotEmpty(),
                IntSize(256, 384),
                parts.map { it.copy(bounds = it.bounds.relativeTo(host)) },
            ),
        )
        return placement
    }

    private suspend fun assertScreensApart(
        name: String,
        view: IRetroGameView,
        placement: GameScreenPlacement,
    ) {
        val surface = view.copySurface()
        val (main, touch) = placement.parts.map { it.bounds.relativeTo(view.host) }
        for (y in listOf(0.04f, 0.5f, 0.96f)) {
            for (x in listOf(0.04f, 0.46f)) {
                surface.assertColor("$name: main screen", Color.RED, main.at(x, y))
                surface.assertColor("$name: touch screen", Color.BLUE, touch.at(x, y))
            }
            for (x in listOf(0.54f, 0.96f)) {
                surface.assertColor("$name: main screen", Color.GREEN, main.at(x, y))
                surface.assertColor("$name: touch screen", Color.WHITE, touch.at(x, y))
            }
        }
        val gap = placement.gapCenter()
        surface.assertColor("$name: gap", Color.BLACK, Offset(gap.x / view.host.width, gap.y / view.host.height))
    }

    private fun IRetroGameView.touch(
        action: Int,
        position: Offset,
    ) = compose.runOnUiThread {
        val now = SystemClock.uptimeMillis()
        val event = MotionEvent.obtain(now, now, action, position.x, position.y, 0)
        onTouchEvent(event)
        event.recycle()
    }

    private fun GameScreenPlacement.gapCenter(): Offset {
        val (first, second) = parts.map { it.bounds.center }
        return Offset((first.x + second.x) / 2, (first.y + second.y) / 2)
    }

    private fun Rect.at(
        x: Float,
        y: Float,
    ) = Offset(left + width * x, top + height * y)

    private fun Bitmap.assertColor(
        name: String,
        expected: Int,
        position: Offset,
    ) = assertColor(name, expected, position.x, position.y)

    /** Stands in for a second display and remembers a pixel from each half of its last frame. */
    private class SecondScreen : AutoCloseable {
        @Volatile var left = 0

        @Volatile var right = 0

        val reader: ImageReader = ImageReader.newInstance(400, 300, PixelFormat.RGBA_8888, 3)

        init {
            reader.setOnImageAvailableListener({ source ->
                source.acquireLatestImage()?.use { image ->
                    val plane = image.planes[0]

                    fun pixel(x: Int): Int {
                        val start = image.height / 2 * plane.rowStride + x * plane.pixelStride
                        val (red, green, blue) = List(3) { plane.buffer.get(start + it).toInt() and 0xff }
                        return Color.rgb(red, green, blue)
                    }
                    left = pixel(image.width / 4)
                    right = pixel(image.width * 3 / 4)
                }
            }, Handler(Looper.getMainLooper()))
        }

        override fun close() = reader.close()
    }

    companion object {
        @JvmStatic
        @Parameterized.Parameters(name = "{0}")
        fun renderers() = TestRenderer.entries
    }
}
