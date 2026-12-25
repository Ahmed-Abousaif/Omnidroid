package com.omnidroid.app.shared.game.view

import kotlinx.coroutines.flow.emptyFlow
import com.omnidroid.libretrodroid.CoreMessage
import android.view.MotionEvent
import android.view.Surface
import android.view.SurfaceView
import android.view.View
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.lifecycle.DefaultLifecycleObserver
import com.omnidroid.app.shared.game.GameViewport
import com.omnidroid.app.shared.game.viewmodel.ReportedAspectRatio
import com.omnidroid.common.graphics.takeScreenshot
import com.omnidroid.libretrodroid.Controller
import com.omnidroid.libretrodroid.GLRetroView
import com.omnidroid.libretrodroid.RumbleEvent
import com.omnidroid.libretrodroid.ShaderConfig
import com.omnidroid.libretrodroid.Variable
import kotlinx.coroutines.flow.Flow

/**
 * Common interface for retro game rendering views (OpenGL ES [GLRetroView] and native Vulkan [VulkanRetroView]).
 */
interface IRetroGameView : DefaultLifecycleObserver {
    var audioEnabled: Boolean
    var frameSpeed: Float
    var shader: ShaderConfig?

    /** Applied image bounds in normalized coordinates relative to [asView]. */
    val presentationBounds: Rect? get() = null

    /** The last viewport asked for, or null when none was set or the view doesn't keep it. */
    val gameViewport: GameViewport? get() = null

    fun applyGameViewport(
        viewport: GameViewport,
        onApplied: (Rect) -> Unit,
    )

    fun previewSurface(): SurfaceView? = asView() as? SurfaceView

    /**
     * Splits a combined dual-screen frame: this view shows [primaryCrop] and [secondary], when not
     * null, shows [secondaryCrop], both drawn by the renderer each frame. Crops are fractions of
     * the frame. Returns false when this renderer cannot split its picture.
     */
    fun setDualScreenOutputs(
        primaryCrop: Rect,
        secondary: Surface?,
        secondaryCrop: Rect,
    ): Boolean = false

    /** Touch on the secondary output, as fractions of its picture. Null releases the stylus. */
    fun sendSecondaryTouch(position: Offset?) = Unit

    fun asView(): View

    fun sendKeyboardEvent(
        down: Boolean,
        key: Int,
        character: Int = 0,
        modifiers: Int = 0,
    ): Boolean = false

    fun sendKeyEvent(
        action: Int,
        keyCode: Int,
        port: Int = 0,
    )

    fun sendMotionEvent(
        source: Int,
        x: Float,
        y: Float,
        port: Int = 0,
    )

    fun onTouchEvent(event: MotionEvent): Boolean

    fun serializeState(useEmulationThread: Boolean = true): ByteArray?

    fun unserializeState(
        state: ByteArray,
        useEmulationThread: Boolean = true,
    ): Boolean

    fun serializeSRAM(useEmulationThread: Boolean = true): ByteArray?

    fun unserializeSRAM(
        state: ByteArray,
        useEmulationThread: Boolean = true,
    ): Boolean

    fun reset(useEmulationThread: Boolean = true)

    fun resetCheats(useEmulationThread: Boolean = true): Boolean = false

    fun setCheat(
        index: Int,
        enabled: Boolean,
        code: String,
        useEmulationThread: Boolean = true,
    )

    fun getVariables(): Array<Variable>?

    fun updateVariables(vararg variables: Variable)

    fun getAvailableDisks(useEmulationThread: Boolean = true): Int

    fun getCurrentDisk(useEmulationThread: Boolean = true): Int

    fun changeDisk(
        index: Int,
        useEmulationThread: Boolean = true,
    )

    fun setControllerType(
        port: Int,
        controllerId: Int,
    )

    fun getControllers(): Array<Array<Controller>>?

    fun getGLRetroEvents(): Flow<GLRetroView.GLRetroEvents>

    fun getGLRetroErrors(): Flow<Int>

    fun getRumbleEvents(): Flow<RumbleEvent>

    /** Text the emulator wants the player to see. */
    fun getCoreMessages(): Flow<CoreMessage> = emptyFlow()

    fun disableTouchEvents()

    fun refreshAspectRatio()
}

/**
 * Gives [onMeasured] the shape the core reports for its picture, as the renderer draws it. The renderer
 * fits the picture into the viewport it already has, and the shape comes from the bounds it returns.
 * Never calls [onMeasured] while the shape is unknown, such as while the picture is stretched. Call it on
 * the main thread.
 */
internal fun IRetroGameView.measureAspectRatio(onMeasured: (Float) -> Unit) {
    val viewport = gameViewport?.takeUnless { it.stretch } ?: return
    val holder = previewSurface()?.holder ?: return
    val width = holder.surfaceFrame.width()
    val height = holder.surfaceFrame.height()
    applyGameViewport(viewport) { bounds ->
        // After a resize, the bounds may belong to either size.
        if (holder.surfaceFrame.width() == width && holder.surfaceFrame.height() == height) {
            ReportedAspectRatio.ofPicture(bounds, width, height)?.let(onMeasured)
        }
    }
}

suspend fun IRetroGameView.takeScreenshot(
    maxResolution: Int,
    retries: Int = 1,
): android.graphics.Bitmap? {
    if (this is com.omnidroid.lib.backend.ScreenshotSession) {
        val bitmap = captureScreenshot() ?: return null
        val ratio = maxResolution.toFloat() / maxOf(bitmap.width, bitmap.height)
        if (ratio >= 1) return bitmap
        return android.graphics.Bitmap
            .createScaledBitmap(
                bitmap,
                (bitmap.width * ratio).toInt().coerceAtLeast(1),
                (bitmap.height * ratio).toInt().coerceAtLeast(1),
                true,
            ).also { if (it !== bitmap) bitmap.recycle() }
    }
    val surfaceView = asView() as? SurfaceView ?: return null
    return surfaceView.takeScreenshot(maxResolution, retries)
}
