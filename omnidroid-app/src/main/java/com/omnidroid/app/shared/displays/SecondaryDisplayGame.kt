package com.omnidroid.app.shared.displays

import android.os.Handler
import android.os.Looper
import android.view.MotionEvent
import android.view.Surface
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.lifecycle.Lifecycle
import com.omnidroid.app.shared.game.BaseGameScreenViewModel
import com.omnidroid.app.shared.game.view.IRetroGameView
import com.omnidroid.app.shared.game.viewmodel.ConsoleScreenLayout
import com.omnidroid.app.shared.game.viewmodel.TouchScreenRegion
import com.omnidroid.app.shared.performance.GameMetricsSampler
import com.omnidroid.lib.library.CoreID
import timber.log.Timber
import java.util.UUID

/**
 * The game process owns the renderer. Only a destination Surface and small control messages cross processes.
 * For DS, 3DS and Wii U the renderer draws the touch screen straight onto the second display's Surface while
 * the main display shows only the other screen.
 */
internal class SecondaryDisplayGame(
    val title: String,
    core: CoreID,
    private val viewModel: BaseGameScreenViewModel,
    private val lifecycle: Lifecycle,
    private val host: SecondaryDisplayHost,
    private val publishState: (String, GameDashboardState) -> Unit,
) {
    val id: String = UUID.randomUUID().toString()
    private val layout = ConsoleScreenLayout.forCore(core)
    private var desktopMode = false
    val consoleAspect: Float
        get() = if (!desktopMode) layout?.screenAspect ?: 0f else 0f

    private val handler = Handler(Looper.getMainLooper())
    private var split: ConsoleSplit? = null
    private var metricsRequested = false
    private var profilingLease: GameMetricsSampler.Lease? = null
    private var stylusDown = false
    private val isPlaying get() = lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)

    private val collectMetrics =
        object : Runnable {
            override fun run() {
                sampleFrames()
                publish()
                handler.postDelayed(this, GameMetricsSampler.SAMPLE_INTERVAL_MS)
            }
        }

    private var fps: Double? = null
    private var frameTimeMs: Double? = null

    private fun sampleFrames() {
        fps = null
        frameTimeMs = null
        if (!canPlay()) return
        val profiled = GameMetricsSampler.supportsProfiling(viewModel.retroGameView.retroGameView)
        if (profiled && profilingLease == null) {
            // The first window after switching profiling on is partial, so skip it.
            profilingLease = GameMetricsSampler.shared.acquire()
            return
        }
        fps = GameMetricsSampler.currentFps(viewModel)
        frameTimeMs =
            if (profiled) {
                GameMetricsSampler.frameTimeFrom(GameMetricsSampler.shared.stats())
            } else {
                fps?.takeIf { it > 0 }?.let { 1000 / it }
            }
    }

    private fun canPlay() = isPlaying && !viewModel.loadingState.value && viewModel.retroGameView.retroGameView != null

    private fun currentState(): GameDashboardState {
        val view = viewModel.retroGameView.retroGameView
        return GameDashboardState(
            playing = canPlay(),
            fps = fps,
            frameTimeMs = frameTimeMs,
            refreshRate = host.refreshRate,
            statesSupported = viewModel.systemCoreConfig.statesSupported,
            speedSupported = viewModel.system.fastForwardSupport,
            speed = view?.frameSpeed ?: 1f,
            soundOn = view?.audioEnabled ?: true,
            rewindSupported = viewModel.canSwitchRewind(),
            rewindOn = viewModel.rewind.state.value.enabled,
        )
    }

    private fun publish() = publishState(id, currentState())

    fun perform(command: GameCommand) {
        if (!currentState().accepts(command)) return
        when (command) {
            GameCommand.MENU -> viewModel.requestMenu()
            GameCommand.QUICK_SAVE -> viewModel.saveQuickSave()
            GameCommand.QUICK_LOAD -> viewModel.loadQuickSave()
            GameCommand.SPEED -> viewModel.cycleFrameSpeed()
            GameCommand.SOUND ->
                viewModel.retroGameView.retroGameView?.let { it.audioEnabled = !it.audioEnabled }
            GameCommand.REWIND -> viewModel.toggleRewind()
            GameCommand.SCREENSHOT -> viewModel.requestScreenshot()
            GameCommand.QUIT -> host.onQuit()
        }
        // Show the change at once instead of with the next sample.
        if (metricsRequested) publish()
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
        split?.stop()
        split = null
        stylusDown = false
        val consoleLayout = layout
        if (surface != null && consoleLayout != null && !desktopMode) {
            split = ConsoleSplit(surface, consoleLayout).also { it.start() }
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
            profilingLease?.close()
            profilingLease = null
        }
    }

    fun sendTouch(
        action: Int,
        x: Float,
        y: Float,
    ) {
        val view = split?.view ?: return
        if (!isPlaying || action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            if (stylusDown) view.sendSecondaryTouch(null)
            stylusDown = false
            return
        }
        if (action == MotionEvent.ACTION_DOWN) stylusDown = true
        if (stylusDown) view.sendSecondaryTouch(Offset(x, y))
    }

    /** Hands the second display's Surface to whichever game view is current, following view recreation. */
    private inner class ConsoleSplit(
        private val destination: Surface,
        private val layout: ConsoleScreenLayout,
    ) {
        var view: IRetroGameView? = null
            private set
        private var stopped = false
        private val attach = Runnable { attachToCurrentView() }

        fun start() {
            handler.post(attach)
        }

        fun stop() {
            stopped = true
            handler.removeCallbacks(attach)
            detach()
            destination.release()
        }

        private fun attachToCurrentView() {
            if (stopped) return
            val current = viewModel.retroGameView.retroGameView
            if (current !== view) {
                detach()
                if (current != null) {
                    val splitApplied =
                        current.setDualScreenOutputs(
                            layout.mainRegion.toRect(),
                            destination,
                            layout.touchRegion.toRect(),
                        )
                    if (splitApplied) {
                        view = current
                        viewModel.setSecondaryConsoleLayout(layout)
                    } else {
                        Timber.w("Game view cannot split screens; keeping the combined layout on the main display")
                        viewModel.setSecondaryConsoleLayout(null)
                    }
                }
            }
            handler.postDelayed(attach, VIEW_CHECK_INTERVAL_MS)
        }

        private fun detach() {
            val attached = view ?: return
            view = null
            if (stylusDown) attached.sendSecondaryTouch(null)
            stylusDown = false
            attached.setDualScreenOutputs(FULL_FRAME, null, FULL_FRAME)
        }
    }

    private companion object {
        const val VIEW_CHECK_INTERVAL_MS = 500L
        val FULL_FRAME = Rect(0f, 0f, 1f, 1f)

        fun TouchScreenRegion.toRect() = Rect(left, top, right, bottom)
    }
}
