package com.omnidroid.app.shared.performance

import com.omnidroid.app.shared.game.BaseGameScreenViewModel
import com.omnidroid.app.shared.game.view.GLRetroGameViewWrapper
import com.omnidroid.app.shared.game.view.IRetroGameView
import com.omnidroid.app.shared.game.view.VulkanRetroView
import com.omnidroid.lib.backend.FrameRateSession
import com.omnidroid.libretrodroid.LibretroDroid

/**
 * Shares LibretroDroid's frame profiling between everything that shows game metrics (the in-game
 * performance overlay and the second-screen Metrics view). Profiling is one global switch in the
 * native library, so each user takes a [Lease] and profiling stays on until the last one is
 * released, when the switch goes back to whatever it was before the first lease.
 */
class GameMetricsSampler internal constructor(
    private val profiling: Profiling,
) {
    /** The native profiling switch, behind an interface so tests need no native library. */
    interface Profiling {
        fun isEnabled(): Boolean

        fun setEnabled(enabled: Boolean)

        fun stats(): DoubleArray?
    }

    /** Keeps profiling on while held. Closing it more than once does nothing. */
    inner class Lease internal constructor() : AutoCloseable {
        private var open = true

        override fun close() {
            synchronized(this@GameMetricsSampler) {
                if (!open) return
                open = false
                release()
            }
        }
    }

    private var holders = 0
    private var enabledBefore: Boolean? = null

    internal val activeLeases: Int
        @Synchronized get() = holders

    @Synchronized
    fun acquire(): Lease {
        if (holders++ == 0) {
            enabledBefore = profiling.isEnabled()
            profiling.setEnabled(true)
        }
        return Lease()
    }

    private fun release() {
        check(holders > 0)
        if (--holders == 0) {
            enabledBefore?.let(profiling::setEnabled)
            enabledBefore = null
        }
    }

    /**
     * The latest once-a-second profiling window: see [LibretroDroid.getProfilingStats] for the
     * fields. Only meaningful while a lease is held.
     */
    fun stats(): DoubleArray? = profiling.stats()

    companion object {
        const val FRAME_TIME_INDEX = 3
        const val FPS_INDEX = 4

        /** Frames are averaged over the native library's one-second window. */
        const val SAMPLE_INTERVAL_MS = 1000L

        val shared: GameMetricsSampler by lazy { GameMetricsSampler(NativeProfiling) }

        /** Only the OpenGL and Vulkan libretro views feed LibretroDroid's profiler. */
        fun supportsProfiling(view: IRetroGameView?): Boolean =
            view is GLRetroGameViewWrapper || view is VulkanRetroView

        /**
         * Frames per second the game is producing right now, or null when nothing can measure it.
         * Libretro views read the profiler, so call this only while holding a lease. Other engines
         * report their own rate through [FrameRateSession].
         */
        fun currentFps(
            viewModel: BaseGameScreenViewModel,
            sampler: GameMetricsSampler = shared,
        ): Double? {
            val view = viewModel.retroGameView.retroGameView
            if (supportsProfiling(view)) return fpsFrom(sampler.stats())
            return (viewModel.activeSession as? FrameRateSession)?.currentFps()
        }

        internal fun fpsFrom(stats: DoubleArray?): Double? =
            stats
                ?.getOrNull(FPS_INDEX)
                ?.takeIf { it.isFinite() && it > 0.0 }

        /** Average time between frames in milliseconds. */
        internal fun frameTimeFrom(stats: DoubleArray?): Double? =
            stats
                ?.getOrNull(FRAME_TIME_INDEX)
                ?.takeIf { it.isFinite() && it > 0.0 }
    }

    private object NativeProfiling : Profiling {
        override fun isEnabled() = LibretroDroid.isProfilingEnabled()

        override fun setEnabled(enabled: Boolean) = LibretroDroid.setProfilingEnabled(enabled)

        override fun stats(): DoubleArray? = LibretroDroid.getProfilingStats()
    }
}
