package com.omnidroid.app.shared.game.view

import android.graphics.Bitmap
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import com.omnidroid.app.shared.game.GameViewport
import com.omnidroid.common.graphics.takeScreenshot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume
import kotlin.math.roundToInt

private const val BOUNDS_TIMEOUT_MS = 1_000L

/**
 * The game's picture without what surrounds it, or the whole surface when the engine can't say where
 * the picture is. [maxResolution] limits the longest side; without it the picture keeps its size on screen.
 * With [bounds] the copy is requested before this suspends, for callers about to pause the engine.
 */
suspend fun IRetroGameView.captureGameScreen(
    maxResolution: Int? = null,
    retries: Int = 1,
    bounds: Rect? = null,
): Bitmap? =
    withContext(Dispatchers.Main) {
        val surface = previewSurface() ?: return@withContext null
        val surfaceSize = IntSize(surface.width, surface.height)
        // Engines with their own surface size it to the picture, so there is nothing to cut off.
        val picture = if (surface === asView()) bounds ?: presentedBounds() else null
        val image =
            surface.takeScreenshot(
                maxResolution = captureResolution(picture, surfaceSize, maxResolution),
                retries = retries,
                smooth = maxResolution != null,
            ) ?: return@withContext null
        val crop = pictureCrop(picture, IntSize(image.width, image.height))
        val cropped = Bitmap.createBitmap(image, crop.left, crop.top, crop.width, crop.height)
        if (cropped !== image) image.recycle()
        cropped
    }

/** The engine learns the game's shape after the first frames, so ask where the picture is now. */
private suspend fun IRetroGameView.presentedBounds(): Rect? {
    val viewport = gameViewport ?: return null
    val current =
        withTimeoutOrNull(BOUNDS_TIMEOUT_MS) {
            suspendCancellableCoroutine { continuation ->
                applyGameViewport(viewport) { if (continuation.isActive) continuation.resume(it) }
            }
        }
    return (current ?: presentationBounds)?.visibleIn(viewport)
}

/** The part of the picture inside [viewport], or all of it when the engine can't say yet. */
internal fun Rect.visibleIn(viewport: GameViewport): Rect =
    if (isEmpty || !left.isFinite() || !bottom.isFinite()) viewport.bounds else intersect(viewport.bounds)

/** Longest side to copy [surface] at, so that the picture itself comes out at [maxResolution]. */
internal fun captureResolution(
    bounds: Rect?,
    surface: IntSize,
    maxResolution: Int?,
): Int {
    val longest = maxOf(surface.width, surface.height).coerceAtLeast(1)
    if (maxResolution == null) return longest
    val picture = pictureCrop(bounds, surface)
    val scale = maxResolution.toFloat() / maxOf(picture.width, picture.height)
    return (longest * scale).roundToInt().coerceIn(1, maxOf(longest, maxResolution))
}

/** Pixels of an [image] of the whole surface that hold the picture, all of them without usable [bounds]. */
internal fun pictureCrop(
    bounds: Rect?,
    image: IntSize,
): IntRect {
    val width = image.width.coerceAtLeast(1)
    val height = image.height.coerceAtLeast(1)
    if (bounds == null || bounds.isEmpty) return IntRect(0, 0, width, height)
    val left = (bounds.left * width).roundToInt().coerceIn(0, width - 1)
    val top = (bounds.top * height).roundToInt().coerceIn(0, height - 1)
    return IntRect(
        left,
        top,
        (bounds.right * width).roundToInt().coerceIn(left + 1, width),
        (bounds.bottom * height).roundToInt().coerceIn(top + 1, height),
    )
}
