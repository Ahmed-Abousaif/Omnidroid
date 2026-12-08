package com.omnidroid.app.shared.displays

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.PixelCopy
import android.view.Surface
import androidx.annotation.RequiresApi
import androidx.lifecycle.Lifecycle
import com.omnidroid.app.shared.game.BaseGameScreenViewModel
import com.omnidroid.app.shared.game.inside
import com.omnidroid.app.shared.game.view.GLRetroGameViewWrapper
import com.omnidroid.app.shared.game.view.IRetroGameView
import com.omnidroid.app.shared.game.view.VulkanRetroView
import com.omnidroid.app.shared.game.viewmodel.ConsoleScreenLayout
import com.omnidroid.lib.library.CoreID
import com.omnidroid.libretrodroid.LibretroDroid
import java.util.UUID
import kotlin.math.roundToInt
import androidx.compose.ui.geometry.Rect as Viewport

/** The game process owns the renderer. Only a destination Surface and small control messages cross processes. */
internal class SecondaryDisplayGame(
    val title: String,
    core: CoreID,
    private val viewModel: BaseGameScreenViewModel,
    private val lifecycle: Lifecycle,
    private val publishMetrics: (String, DoubleArray?) -> Unit,
) {
    val id: String = UUID.randomUUID().toString()
    private val layout = ConsoleScreenLayout.forCore(core)
    private var desktopMode = false
    val consoleAspect: Float
        get() = if (!desktopMode && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) layout?.screenAspect ?: 0f else 0f

    private val handler = Handler(Looper.getMainLooper())
    private var mirror: ConsoleMirror? = null
    private var metricsRequested = false
    private var profilingWasEnabled: Boolean? = null
    private var downTime: Long? = null
    private var stylusView: IRetroGameView? = null
    private val isPlaying get() = lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)

    private val collectMetrics =
        object : Runnable {
            override fun run() {
                val view = viewModel.retroGameView.retroGameView
                val supportsProfiling = view is GLRetroGameViewWrapper || view is VulkanRetroView
                if (supportsProfiling && isPlaying && !viewModel.loadingState.value) {
                    if (profilingWasEnabled == null) {
                        profilingWasEnabled = LibretroDroid.isProfilingEnabled()
                        LibretroDroid.setProfilingEnabled(true)
                    } else {
                        publishMetrics(id, LibretroDroid.getProfilingStats())
                    }
                } else {
                    publishMetrics(id, null)
                }
                handler.postDelayed(this, 1000)
            }
        }

    fun updateDesktopMode(enabled: Boolean): Boolean {
        if (layout == null || desktopMode == enabled) return false
        desktopMode = enabled
        viewModel.setDesktopConsoleMode(enabled)
        if (enabled) configure(null, metricsRequested)
        return true
    }

    fun configure(
        surface: Surface?,
        metrics: Boolean,
    ) {
        mirror?.stop()
        mirror = null
        releaseTouch()
        val consoleLayout = layout
        if (surface != null &&
            consoleLayout != null &&
            !desktopMode &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
        ) {
            mirror = ConsoleMirror(surface, consoleLayout).also { it.start() }
        } else {
            surface?.release()
            viewModel.setSecondaryConsoleLayout(null)
        }
        if (metricsRequested == metrics) return
        metricsRequested = metrics
        handler.removeCallbacks(collectMetrics)
        if (metrics) {
            collectMetrics.run()
        } else {
            profilingWasEnabled?.let(LibretroDroid::setProfilingEnabled)
            profilingWasEnabled = null
        }
    }

    fun sendTouch(
        action: Int,
        x: Float,
        y: Float,
    ) {
        val console = mirror ?: return
        if (!isPlaying || action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            releaseTouch()
            return
        }
        val view = viewModel.retroGameView.retroGameView ?: return
        val bounds = console.touchBounds ?: return
        if (action == MotionEvent.ACTION_DOWN) {
            downTime = SystemClock.uptimeMillis()
            stylusView = view
        }
        val start = downTime ?: return
        if (stylusView === view) {
            dispatchTouch(view, start, action, bounds.left + x * bounds.width, bounds.top + y * bounds.height)
        }
    }

    private fun releaseTouch() {
        val time = downTime
        val view = stylusView
        downTime = null
        stylusView = null
        if (view != null && time != null) dispatchTouch(view, time, MotionEvent.ACTION_CANCEL, 0f, 0f)
    }

    private fun dispatchTouch(
        view: IRetroGameView,
        start: Long,
        action: Int,
        x: Float,
        y: Float,
    ) {
        val event = MotionEvent.obtain(start, SystemClock.uptimeMillis(), action, x, y, 0)
        try {
            view.onTouchEvent(event)
        } finally {
            event.recycle()
        }
    }

    @RequiresApi(Build.VERSION_CODES.O)
    private inner class ConsoleMirror(
        private val destination: Surface,
        private val layout: ConsoleScreenLayout,
    ) {
        private val thread = HandlerThread("Omnidroid console display")
        private lateinit var worker: Handler
        private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
        private val bitmapWidth = 640
        private lateinit var frame: Bitmap
        private var stopping = false
        private var copying = false
        private var layoutView: IRetroGameView? = null
        var touchBounds: Viewport? = null
            private set
        private val tick = Runnable { copyFrame() }

        fun start() {
            thread.start()
            worker = Handler(thread.looper)
            frame =
                Bitmap.createBitmap(
                    bitmapWidth,
                    (bitmapWidth / layout.screenAspect).roundToInt(),
                    Bitmap.Config.ARGB_8888,
                )
            handler.post(tick)
        }

        fun stop() {
            stopping = true
            handler.removeCallbacks(tick)
            if (!copying) dispose()
        }

        private fun dispose() {
            destination.release()
            frame.recycle()
            thread.quitSafely()
        }

        private fun copyFrame() {
            val view = viewModel.retroGameView.retroGameView
            val source = view?.previewSurface()
            if (view == null ||
                source == null ||
                viewModel.loadingState.value ||
                !isPlaying ||
                !source.holder.surface.isValid ||
                source.width == 0 ||
                source.height == 0
            ) {
                releaseTouch()
                handler.postDelayed(tick, 100)
                return
            }
            if (layoutView !== view) {
                layoutView = view
                viewModel.setSecondaryConsoleLayout(layout)
                handler.postDelayed(tick, 150)
                return
            }
            val host = Viewport(0f, 0f, source.width.toFloat(), source.height.toFloat())
            val bounds =
                view.presentationBounds?.takeUnless { it.isEmpty }?.inside(host)
                    ?: defaultViewport(source.width, source.height)
            val touch = layout.bottomScreenIn(bounds)
            val buffer = source.holder.surfaceFrame
            val sx = buffer.width().toFloat() / source.width
            val sy = buffer.height().toFloat() / source.height
            val crop =
                Rect(
                    (touch.left * sx).roundToInt(),
                    (touch.top * sy).roundToInt(),
                    (touch.right * sx).roundToInt(),
                    (touch.bottom * sy).roundToInt(),
                )
            if (!crop.intersect(0, 0, buffer.width(), buffer.height())) {
                handler.postDelayed(tick, 100)
                return
            }
            val started = SystemClock.uptimeMillis()
            copying = true
            try {
                PixelCopy.request(
                    source.holder.surface,
                    crop,
                    frame,
                    { result ->
                        val drawn = result == PixelCopy.SUCCESS && drawFrame()
                        handler.post {
                            copying = false
                            if (stopping) {
                                dispose()
                            } else {
                                if (drawn) touchBounds = touch
                                handler.postAtTime(tick, started + if (drawn) 33 else 100)
                            }
                        }
                    },
                    worker,
                )
            } catch (_: IllegalArgumentException) {
                // Surface teardown can race the copy request during rotation or disconnection.
                copying = false
                handler.postDelayed(tick, 100)
            }
        }

        private fun defaultViewport(
            width: Int,
            height: Int,
        ): Viewport {
            val w = minOf(width.toFloat(), height * layout.frameAspect)
            val h = w / layout.frameAspect
            return Viewport((width - w) / 2, (height - h) / 2, (width + w) / 2, (height + h) / 2)
        }

        private fun drawFrame(): Boolean {
            if (!destination.isValid) return false
            return try {
                val canvas = destination.lockCanvas(null)
                try {
                    canvas.drawColor(Color.BLACK)
                    canvas.drawBitmap(frame, null, Rect(0, 0, canvas.width, canvas.height), paint)
                } finally {
                    destination.unlockCanvasAndPost(canvas)
                }
                true
            } catch (_: RuntimeException) {
                false
            }
        }
    }
}
