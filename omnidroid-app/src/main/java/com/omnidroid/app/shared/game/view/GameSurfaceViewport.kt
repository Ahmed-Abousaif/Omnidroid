package com.omnidroid.app.shared.game.view

import android.view.Gravity
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.widget.FrameLayout
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.IntSize
import com.omnidroid.app.shared.game.GameViewport
import kotlin.math.roundToInt

/** Positions a native backend's SurfaceView independently of its buffer dimensions. */
internal class GameSurfaceViewport(
    private val host: FrameLayout,
    private val surface: SurfaceView,
    private val onReady: () -> Unit,
) : SurfaceHolder.Callback {
    private var viewport: GameViewport? = null
    private var fixedBuffer: IntSize? = null
    private var onApplied: ((Rect) -> Unit)? = null

    init {
        host.addView(surface, FrameLayout.LayoutParams(1, 1, Gravity.TOP or Gravity.LEFT))
        host.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            if (host.isInLayout) host.post { layout() } else layout()
        }
        surface.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> notifyIfReady() }
        surface.holder.addCallback(this)
    }

    fun apply(
        viewport: GameViewport,
        onApplied: (Rect) -> Unit,
    ) {
        this.viewport = viewport
        this.onApplied = onApplied
        layout()
    }

    private fun layout() {
        val viewport = viewport ?: return
        val frame = frame(viewport.bounds) ?: return
        val buffer = viewport.nativeBufferSize.takeIf { viewport.stretch }
        if (fixedBuffer != buffer) {
            fixedBuffer = buffer
            if (buffer == null) {
                surface.holder.setSizeFromLayout()
            } else {
                surface.holder.setFixedSize(buffer.width, buffer.height)
            }
        }
        val params = surface.layoutParams as FrameLayout.LayoutParams
        if (params.leftMargin != frame.left ||
            params.topMargin != frame.top ||
            params.width != frame.width ||
            params.height != frame.height
        ) {
            params.leftMargin = frame.left
            params.topMargin = frame.top
            params.width = frame.width
            params.height = frame.height
            surface.layoutParams = params
        }
        notifyIfReady()
    }

    private fun frame(bounds: Rect): Frame? {
        val width = host.width
        val height = host.height
        if (width <= 0 || height <= 0) return null
        val left = (bounds.left * width).roundToInt().coerceIn(0, width - 1)
        val top = (bounds.top * height).roundToInt().coerceIn(0, height - 1)
        return Frame(
            left,
            top,
            (bounds.width * width).roundToInt().coerceIn(1, width - left),
            (bounds.height * height).roundToInt().coerceIn(1, height - top),
        )
    }

    fun isReady(): Boolean {
        val frame = viewport?.let { frame(it.bounds) } ?: return false
        val bufferSize = fixedBuffer ?: IntSize(frame.width, frame.height)
        val buffer = surface.holder.surfaceFrame
        return surface.holder.surface.isValid &&
            surface.left == frame.left &&
            surface.top == frame.top &&
            surface.width == frame.width &&
            surface.height == frame.height &&
            buffer.width() == bufferSize.width &&
            buffer.height() == bufferSize.height &&
            buffer.width() > 1 &&
            buffer.height() > 1
    }

    private fun notifyIfReady() {
        if (!isReady()) return
        onApplied?.let { callback ->
            onApplied = null
            callback(
                Rect(
                    surface.left.toFloat() / host.width,
                    surface.top.toFloat() / host.height,
                    surface.right.toFloat() / host.width,
                    surface.bottom.toFloat() / host.height,
                ),
            )
        }
        onReady()
    }

    override fun surfaceCreated(holder: SurfaceHolder) = Unit

    override fun surfaceChanged(
        holder: SurfaceHolder,
        format: Int,
        width: Int,
        height: Int,
    ) = notifyIfReady()

    override fun surfaceDestroyed(holder: SurfaceHolder) = Unit

    private data class Frame(
        val left: Int,
        val top: Int,
        val width: Int,
        val height: Int,
    )
}
