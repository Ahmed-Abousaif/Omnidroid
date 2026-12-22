package com.omnidroid.app.testing

import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.viewinterop.AndroidView
import com.omnidroid.app.shared.game.GameViewport
import com.omnidroid.app.shared.game.view.GLRetroGameViewWrapper
import com.omnidroid.app.shared.game.view.IRetroGameView
import com.omnidroid.app.shared.game.view.VulkanRetroView
import com.omnidroid.common.graphics.takeScreenshot
import com.omnidroid.lib.graphics.VulkanDetector
import com.omnidroid.libretrodroid.GLRetroView
import com.omnidroid.libretrodroid.GLRetroViewData
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.coroutines.resume
import kotlin.math.abs

internal enum class TestRenderer { OPENGL, VULKAN }

/** What the core in `androidTest/cpp/test_core.c` shows. That file explains how to install it. */
internal enum class TestPicture(
    val content: String,
) {
    STACKED_SCREENS("s"),
    SIDE_BY_SIDE_SCREENS("w"),
    REPEATED_FRAMES("r"),
}

/** Starts the test core on the whole activity and waits for its first frame. */
internal fun AndroidComposeTestRule<*, LibraryStressActivity>.startTestCore(
    renderer: TestRenderer,
    picture: TestPicture,
): IRetroGameView {
    val core = File(activity.filesDir, "test_core.so")
    assertTrue("Install the test core first, see androidTest/cpp/test_core.c", core.length() > 0)
    if (renderer == TestRenderer.VULKAN) {
        assumeTrue("This device has no Vulkan", VulkanDetector.isVulkanSupported(activity))
    }
    val game = File(activity.cacheDir, "test-core.test").apply { writeText(picture.content) }
    lateinit var view: IRetroGameView
    runOnUiThread {
        val data =
            GLRetroViewData(activity).apply {
                coreFilePath = core.absolutePath
                gameFilePath = game.absolutePath
                rumbleEventsEnabled = false
                skipDuplicateFrames = true
            }
        view =
            when (renderer) {
                TestRenderer.OPENGL -> {
                    val raw = GLRetroView(activity, data)
                    activity.lifecycle.addObserver(raw)
                    GLRetroGameViewWrapper(raw)
                }
                TestRenderer.VULKAN -> VulkanRetroView(activity, data).also { activity.lifecycle.addObserver(it) }
            }
    }
    setContent { AndroidView(factory = { view.asView() }, modifier = Modifier.fillMaxSize()) }
    runBlocking {
        withTimeout(FIRST_FRAME_TIMEOUT_MS) {
            view.getGLRetroEvents().first { it is GLRetroView.GLRetroEvents.FrameRendered }
        }
    }
    return view
}

internal val IRetroGameView.host: Rect
    get() = Rect(0f, 0f, asView().width.toFloat(), asView().height.toFloat())

internal suspend fun IRetroGameView.placePicture(viewport: GameViewport): Rect =
    withContext(Dispatchers.Main) {
        withTimeout(PICTURE_TIMEOUT_MS) {
            suspendCancellableCoroutine { continuation ->
                applyGameViewport(viewport) { if (continuation.isActive) continuation.resume(it) }
            }
        }
    }

/** Everything on the game's surface, pixel by pixel. */
internal suspend fun IRetroGameView.copySurface(): Bitmap {
    val surface = checkNotNull(previewSurface())
    return checkNotNull(surface.takeScreenshot(maxOf(surface.width, surface.height), smooth = false))
}

/** The pointer the core last read, from -1 to 1 on both axes, or null when it isn't pressed. */
internal fun IRetroGameView.corePointer(): Pair<Float, Float>? {
    val state = ByteBuffer.wrap(checkNotNull(serializeState())).order(ByteOrder.LITTLE_ENDIAN)
    val x = state.getShort() / Short.MAX_VALUE.toFloat()
    val y = state.getShort() / Short.MAX_VALUE.toFloat()
    return (x to y).takeIf { state.getShort() != 0.toShort() }
}

/** Repeats [check] until it passes, because a change takes a few frames to reach the screen. */
internal suspend fun eventually(check: suspend () -> Unit) {
    val deadline = System.currentTimeMillis() + PICTURE_TIMEOUT_MS
    while (true) {
        try {
            return check()
        } catch (e: AssertionError) {
            if (System.currentTimeMillis() > deadline) throw e
        }
        delay(50)
    }
}

/** Checks the pixel at [x] and [y], given from 0 to 1, with some room for filters and compression. */
internal fun Bitmap.assertColor(
    name: String,
    expected: Int,
    x: Float,
    y: Float,
) {
    val actual = getPixel((x * width).toInt().coerceIn(0, width - 1), (y * height).toInt().coerceIn(0, height - 1))
    val difference =
        maxOf(
            abs(Color.red(expected) - Color.red(actual)),
            abs(Color.green(expected) - Color.green(actual)),
            abs(Color.blue(expected) - Color.blue(actual)),
        )
    assertTrue(
        "$name at $x, $y: expected ${Integer.toHexString(expected)}, was ${Integer.toHexString(actual)}",
        difference <= COLOR_TOLERANCE,
    )
}

private const val FIRST_FRAME_TIMEOUT_MS = 30_000L
private const val PICTURE_TIMEOUT_MS = 5_000L
private const val COLOR_TOLERANCE = 48
