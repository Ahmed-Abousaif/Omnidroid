package com.omnidroid.common.graphics

import android.graphics.Bitmap
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.SurfaceView
import com.omnidroid.common.kotlin.runCatchingWithRetry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.coroutines.suspendCoroutine
import kotlin.math.roundToInt

/** @param smooth copies at twice the size and scales down, which hides shader artifacts in small pictures. */
suspend fun SurfaceView.takeScreenshot(
    maxResolution: Int,
    retries: Int = 1,
    smooth: Boolean = true,
): Bitmap? =
    withContext(Dispatchers.Main) {
        runCatchingWithRetry(retries) {
            takeScreenshotInternal(maxResolution, smooth)
        }.getOrNull()
    }

private suspend fun SurfaceView.takeScreenshotInternal(
    maxResolution: Int,
    smooth: Boolean,
): Bitmap? =
    suspendCoroutine { cont ->
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) {
            cont.resume(null)
            return@suspendCoroutine
        }

        try {
            val w = width.coerceAtLeast(1)
            val h = height.coerceAtLeast(1)
            val outputScaling = maxResolution / maxOf(w, h).toFloat()
            val inputScaling = if (smooth) outputScaling * 2 else outputScaling

            val inputBitmap =
                Bitmap.createBitmap(
                    (w * inputScaling).roundToInt().coerceAtLeast(1),
                    (h * inputScaling).roundToInt().coerceAtLeast(1),
                    Bitmap.Config.ARGB_8888,
                )

            val onCompleted = PixelCopy.OnPixelCopyFinishedListener { result: Int ->
                if (result == PixelCopy.SUCCESS && !smooth) {
                    cont.resume(inputBitmap)
                } else if (result == PixelCopy.SUCCESS) {
                    // This rescaling limits the artifacts introduced by shaders.
                    val outputBitmap =
                        Bitmap.createScaledBitmap(
                            inputBitmap,
                            (w * outputScaling).roundToInt().coerceAtLeast(1),
                            (h * outputScaling).roundToInt().coerceAtLeast(1),
                            true,
                        )
                    if (outputBitmap !== inputBitmap) inputBitmap.recycle()

                    cont.resume(outputBitmap)
                } else {
                    cont.resumeWithException(RuntimeException("Cannot take screenshot. Error code: $result"))
                }
            }
            val mainHandler = handler ?: Handler(Looper.getMainLooper())
            PixelCopy.request(this, inputBitmap, onCompleted, mainHandler)
        } catch (e: Exception) {
            cont.resumeWithException(e)
        }
    }

