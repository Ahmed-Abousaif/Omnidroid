package com.omnidroid.app.shared.game.view

import com.omnidroid.libretrodroid.ScreenRefreshRate
import com.omnidroid.libretrodroid.RetroViewListener
import com.omnidroid.libretrodroid.CoreMessage
import android.content.ComponentCallbacks2
import android.content.Context
import android.content.res.Configuration
import android.graphics.PointF
import android.view.MotionEvent
import android.view.Surface
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.View
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import com.omnidroid.app.shared.game.GameViewport
import com.omnidroid.libretrodroid.Controller
import com.omnidroid.libretrodroid.GLRetroView
import com.omnidroid.libretrodroid.GLRetroViewData
import com.omnidroid.libretrodroid.LibretroDroid
import com.omnidroid.libretrodroid.RetroException
import com.omnidroid.libretrodroid.RumbleEvent
import com.omnidroid.libretrodroid.ShaderConfig
import com.omnidroid.libretrodroid.Variable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import timber.log.Timber
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * SurfaceView-based hardware rendering view for Vulkan-accelerated Libretro cores.
 */
class VulkanRetroView(
    context: Context,
    private val data: GLRetroViewData,
) : SurfaceView(context),
    SurfaceHolder.Callback,
    IRetroGameView,
    RetroViewListener,
    ComponentCallbacks2 {
    override var presentationBounds: Rect? = null
        private set

    override var gameViewport: GameViewport? = null
        private set

    private val retroEventsSubject = MutableSharedFlow<GLRetroView.GLRetroEvents>(extraBufferCapacity = 64)
    // An error can come before anything listens for it.
    private val errorsSubject = MutableSharedFlow<Int>(replay = 1, extraBufferCapacity = 16)
    private val rumbleEventsSubject = MutableSharedFlow<RumbleEvent>(extraBufferCapacity = 64)
    private val coreMessagesSubject = MutableSharedFlow<CoreMessage>(extraBufferCapacity = 8)
    private val screenRefreshRate = ScreenRefreshRate(this)

    private var lifecycle: Lifecycle? = null
    private var emulationThread: EmulationThread? = null
    private val pendingVariableUpdates = CoreVariableUpdateQueue()

    private val isEmulationReady = AtomicBoolean(false)
    private val isGameLoaded = AtomicBoolean(false)
    private val isResumed = AtomicBoolean(false)
    private var isInitializationFailed = false
    private val softwareKeyboard = NativeSoftwareKeyboard(this)

    override var audioEnabled: Boolean = true
        set(value) {
            field = value
            runCatching { LibretroDroid.setAudioEnabled(value) }
        }

    override var frameSpeed: Float = 1f
        set(value) {
            field = value
            runCatching { LibretroDroid.setFrameSpeed(value) }
        }

    override var shader: ShaderConfig? = null
        set(value) {
            field = value
            if (value != null) {
                runCatching {
                    LibretroDroidBridge.setShaderConfig(value)
                }
            }
        }

    override fun applyGameViewport(
        viewport: GameViewport,
        onApplied: (Rect) -> Unit,
    ) {
        gameViewport = viewport
        val rect = viewport.bounds
        val apply = {
            runCatching {
                LibretroDroid.setScreenParts(viewport.screenPartValues())
                val bounds =
                    LibretroDroid.setPresentationViewport(
                        rect.left,
                        rect.top,
                        rect.width,
                        rect.height,
                        viewport.stretch,
                    )
                post {
                    val applied = Rect(bounds[0], bounds[1], bounds[2], bounds[3])
                    presentationBounds = applied
                    onApplied(applied)
                }
            }.onFailure { Timber.w(it, "Could not update Vulkan viewport") }
            Unit
        }
        emulationThread?.postAction(apply) ?: apply()
    }

    private var pendingSurfaceWidth = 0
    private var pendingSurfaceHeight = 0

    init {
        holder.addCallback(this)
        isFocusable = true
        isFocusableInTouchMode = true
    }

    override fun asView(): View = this

    override fun setDualScreenOutputs(
        primaryCrop: Rect,
        secondary: Surface?,
        secondaryCrop: Rect,
    ): Boolean {
        applyDualScreenOutputs(primaryCrop, secondary, secondaryCrop)
        return true
    }

    override fun sendSecondaryTouch(position: Offset?) {
        emulationThread?.postAction { dispatchSecondaryTouch(position) }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        context.registerComponentCallbacks(this)
    }

    override fun onDetachedFromWindow() {
        softwareKeyboard.stop()
        super.onDetachedFromWindow()
        runCatching { context.unregisterComponentCallbacks(this) }
    }

    override fun onTrimMemory(level: Int) {
        Timber.i("VulkanRetroView.onTrimMemory(level=$level)")
        val thread = emulationThread
        if (thread != null) {
            thread.postAction {
                runCatching { LibretroDroidBridge.onTrimMemory(level) }
            }
        } else {
            runCatching { LibretroDroidBridge.onTrimMemory(level) }
        }
    }

    @Suppress("DEPRECATION")
    @Deprecated("Deprecated in Java", ReplaceWith("onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_COMPLETE)"))
    override fun onLowMemory() {
        Timber.w("VulkanRetroView.onLowMemory()")
        onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_COMPLETE)
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
    }

    override fun surfaceCreated(holder: SurfaceHolder) {
        Timber.i("VulkanRetroView: surfaceCreated")
        if (isInitializationFailed) {
            Timber.w("VulkanRetroView: skipping emulation thread start because initialization failed")
            return
        }
        if (!stopEmulationThread()) {
            Timber.e("VulkanRetroView: previous emulation thread is still running; not starting another")
            return
        }
        screenRefreshRate.apply()
        LibretroDroid.setSurface(holder.surface)
        startEmulationThread(holder.surface)
    }

    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
        Timber.i("VulkanRetroView: surfaceChanged: ${width}x$height")
        pendingSurfaceWidth = width
        pendingSurfaceHeight = height
        emulationThread?.onSurfaceChanged(width, height)
    }

    override fun surfaceDestroyed(holder: SurfaceHolder) {
        Timber.i("VulkanRetroView: surfaceDestroyed")
        if (!stopEmulationThread()) {
            Timber.e("VulkanRetroView: leaving the emulation thread running across surface destruction")
            return
        }
        LibretroDroid.onSurfaceDestroyed()
    }

    private fun startEmulationThread(surface: Surface) {
        val thread = EmulationThread(surface)
        emulationThread = thread
        thread.start()
    }

    private fun stopEmulationThread(): Boolean {
        val thread = emulationThread ?: return true
        thread.requestStop()
        try {
            thread.join(1000)
        } catch (e: InterruptedException) {
            Timber.w(e, "Interrupted waiting for emulation thread")
        }
        if (thread.isAlive) {
            Timber.e("VulkanEmulationThread did not stop within 1s")
            return false
        }
        emulationThread = null
        return true
    }

    override fun onCreate(owner: LifecycleOwner) {
        this.lifecycle = owner.lifecycle
        owner.lifecycle.addObserver(this)

        val refreshRate = context.display?.refreshRate ?: 60f
        val language = Locale.getDefault().language

        try {
            context.cacheDir?.absolutePath?.let { cachePath ->
                LibretroDroidBridge.setCacheDirectory(cachePath)
            }
            LibretroDroidBridge.create(
                LibretroDroid.GLES_VERSION_VULKAN,
                data.coreFilePath,
                data.systemDirectory,
                data.savesDirectory,
                data.variables,
                data.shader,
                refreshRate,
                data.preferLowLatencyAudio,
                data.gameVirtualFiles.isNotEmpty(),
                data.enableMicrophone,
                data.skipDuplicateFrames,
                data.allowFrameCatchUp,
                data.immersiveMode,
                language,
            )
            data.rumbleEventsEnabled.let { LibretroDroid.setRumbleEnabled(it) }
            LibretroDroid.setNonBlockingVulkanPresent(data.nonBlockingVulkanPresent)
            LibretroDroid.setAsyncVulkanPresentation(data.asyncVulkanPresentation)
            LibretroDroid.setViewportAlignment(data.viewportAlignment.value)
            screenRefreshRate.start()
        } catch (e: RetroException) {
            Timber.e(e, "RetroException in VulkanRetroView onCreate (code=${e.errorCode})")
            isInitializationFailed = true
            errorsSubject.tryEmit(e.errorCode)
        } catch (t: Throwable) {
            Timber.e(t, "Failed to create LibretroDroid in VulkanRetroView onCreate")
            isInitializationFailed = true
            errorsSubject.tryEmit(LibretroDroid.ERROR_LOAD_LIBRARY)
        }
    }

    override fun onResume(owner: LifecycleOwner) {
        isResumed.set(true)
        if (!isInitializationFailed) softwareKeyboard.start()
        if (isGameLoaded.get()) {
            emulationThread?.resumeEmulation()
        }
    }

    override fun onPause(owner: LifecycleOwner) {
        isResumed.set(false)
        softwareKeyboard.stop()
        if (isGameLoaded.get()) {
            emulationThread?.pauseEmulation()
        }
    }

    override fun onDestroy(owner: LifecycleOwner) {
        softwareKeyboard.stop()
        screenRefreshRate.stop()
        runCatching { context.unregisterComponentCallbacks(this) }
        if (!stopEmulationThread()) {
            Timber.e("VulkanRetroView: skipping LibretroDroid.destroy because the emulation thread is still running")
            return
        }
        if (isGameLoaded.get()) {
            runCatching { LibretroDroid.destroy() }
        }
    }

    override fun sendKeyboardEvent(
        down: Boolean,
        key: Int,
        character: Int,
        modifiers: Int,
    ): Boolean {
        LibretroDroid.onKeyboardEvent(down, key, character, modifiers)
        return true
    }

    override fun sendKeyEvent(action: Int, keyCode: Int, port: Int) {
        runCatching { LibretroDroid.onKeyEvent(port, action, keyCode) }
    }

    override fun sendMotionEvent(source: Int, x: Float, y: Float, port: Int) {
        runCatching { LibretroDroid.onMotionEvent(port, source, x, y) }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_DOWN && softwareKeyboard.reopenIfRequested()) return true
        val position = when (event.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                normalizeTouchCoordinates(event.x, event.y)
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                TOUCH_EVENT_OUTSIDE
            }

            else -> null
        }

        if (position != null) {
            emulationThread?.postAction { LibretroDroid.onTouchEvent(position.x, position.y) }
        }

        return true
    }

    private fun normalizeTouchCoordinates(rawX: Float, rawY: Float): PointF {
        val w = width.toFloat().coerceAtLeast(1f)
        val h = height.toFloat().coerceAtLeast(1f)
        val normX = (2f * rawX / w - 1f).coerceIn(-1f, 1f)
        val normY = (2f * rawY / h - 1f).coerceIn(-1f, 1f)
        return PointF(normX, normY)
    }

    override fun serializeState(useEmulationThread: Boolean): ByteArray? {
        return runOnEmulationThread(useEmulationThread) {
            LibretroDroid.serializeState()
        }
    }

    override fun unserializeState(state: ByteArray, useEmulationThread: Boolean): Boolean {
        return runOnEmulationThread(useEmulationThread) {
            LibretroDroid.unserializeState(state)
        } ?: false
    }

    override fun serializeSRAM(useEmulationThread: Boolean): ByteArray? {
        return runOnEmulationThread(useEmulationThread) {
            LibretroDroid.serializeSRAM()
        }
    }

    override fun unserializeSRAM(state: ByteArray, useEmulationThread: Boolean): Boolean {
        return runOnEmulationThread(useEmulationThread) {
            LibretroDroid.unserializeSRAM(state)
        } ?: false
    }

    override fun reset(useEmulationThread: Boolean) {
        runOnEmulationThread(useEmulationThread) {
            LibretroDroid.reset()
        }
    }

    override fun resetCheats(useEmulationThread: Boolean): Boolean =
        runOnEmulationThread(useEmulationThread) { LibretroDroid.resetCheat(); true } ?: false

    override fun setCheat(index: Int, enabled: Boolean, code: String, useEmulationThread: Boolean) {
        runOnEmulationThread(useEmulationThread) {
            LibretroDroid.setCheat(index, enabled, code)
        }
    }

    override fun getVariables(): Array<Variable>? {
        return runCatching { LibretroDroid.getVariables() }.getOrNull()
    }

    override fun updateVariables(vararg variables: Variable) {
        // Retain updates even before the surface/thread exists. Only the emulation loop
        // drains them, so a batch cannot reach the core half way through retro_run.
        pendingVariableUpdates.enqueue(variables.toList())
    }

    override fun getAvailableDisks(useEmulationThread: Boolean): Int {
        return runOnEmulationThread(useEmulationThread) {
            LibretroDroid.availableDisks()
        } ?: 0
    }

    override fun getCurrentDisk(useEmulationThread: Boolean): Int {
        return runOnEmulationThread(useEmulationThread) {
            LibretroDroid.currentDisk()
        } ?: 0
    }

    override fun changeDisk(index: Int, useEmulationThread: Boolean) {
        runOnEmulationThread(useEmulationThread) {
            LibretroDroid.changeDisk(index)
        }
    }

    override fun setControllerType(port: Int, controllerId: Int) {
        runCatching { LibretroDroid.setControllerType(port, controllerId) }
    }

    override fun getControllers(): Array<Array<Controller>>? {
        return runCatching { LibretroDroid.getControllers() }.getOrNull()
    }

    override fun getGLRetroEvents(): Flow<GLRetroView.GLRetroEvents> = retroEventsSubject

    override fun getGLRetroErrors(): Flow<Int> = errorsSubject

    override fun getRumbleEvents(): Flow<RumbleEvent> = rumbleEventsSubject

    override fun getCoreMessages(): Flow<CoreMessage> = coreMessagesSubject

    override fun sendRumbleEvent(
        port: Int,
        strengthWeak: Float,
        strengthStrong: Float,
    ) {
        rumbleEventsSubject.tryEmit(RumbleEvent(port, strengthWeak, strengthStrong))
    }

    override fun showCoreMessage(
        message: ByteArray,
        durationMillis: Int,
    ) {
        coreMessagesSubject.tryEmit(CoreMessage(String(message), durationMillis))
    }

    override fun onContentFrameRate(framesPerSecond: Float) = screenRefreshRate.setContentRate(framesPerSecond)

    override fun disableTouchEvents() {
        this.setOnTouchListener { _, _ -> true }
    }

    override fun refreshAspectRatio() {
        runCatching { LibretroDroid.refreshAspectRatio() }
    }

    private fun <T> runOnEmulationThread(useEmulationThread: Boolean, action: () -> T): T? {
        val thread = emulationThread
        if (!useEmulationThread || Thread.currentThread() == thread) {
            return action()
        }
        check(thread != null && thread.isAlive) { "Emulation surface is unavailable" }
        var result: Result<T>? = null
        val cancelled = AtomicBoolean(false)
        val latch = CountDownLatch(1)
        thread.postAction {
            try {
                if (!cancelled.get()) result = runCatching(action)
            } finally {
                latch.countDown()
            }
        }
        try {
            check(latch.await(5, TimeUnit.SECONDS)) { "Emulation thread did not respond" }
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
            throw IllegalStateException("Interrupted waiting for emulation thread", e)
        } finally {
            cancelled.set(true)
        }
        return result?.getOrThrow()
    }

    /**
     * Dedicated native emulation and frame pump thread for Vulkan.
     */
    private inner class EmulationThread(
        private val surface: Surface,
    ) : Thread("VulkanEmulationThread") {

        private val isRunning = AtomicBoolean(true)
        private val isPaused = AtomicBoolean(true)
        private val pendingActions = java.util.concurrent.ConcurrentLinkedQueue<() -> Unit>()

        fun requestStop() {
            isRunning.set(false)
            interrupt()
        }

        fun pauseEmulation() {
            isPaused.set(true)
            postAction {
                runCatching { LibretroDroid.pause() }
                // A resume queued just before this pause must not leave the loop running.
                isPaused.set(true)
            }
        }

        fun resumeEmulation() {
            postAction {
                runCatching { LibretroDroid.resume() }
                isPaused.set(false)
            }
        }

        fun onSurfaceChanged(width: Int, height: Int) {
            postAction {
                runCatching { LibretroDroid.onSurfaceChanged(width, height) }
            }
        }

        fun postAction(action: () -> Unit) {
            pendingActions.add(action)
            interrupt()
        }

        override fun run() {
            Timber.i("VulkanEmulationThread: starting")

            // Initialize core and load game
            try {
                priority = MAX_PRIORITY
                android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_URGENT_DISPLAY)

                LibretroDroid.setSurface(surface)

                if (!isGameLoaded.get()) {
                    val gameFilePath = data.gameFilePath
                    val gameVirtualFiles = data.gameVirtualFiles
                    val gameFileBytes = data.gameFileBytes

                    when {
                        gameFilePath != null -> LibretroDroid.loadGameFromPath(gameFilePath)
                        gameVirtualFiles.isNotEmpty() -> LibretroDroidBridge.loadGameFromVirtualFiles(gameVirtualFiles)
                        gameFileBytes != null -> LibretroDroid.loadGameFromBytes(gameFileBytes)
                    }

                    data.saveRAMState?.let { sram ->
                        LibretroDroid.unserializeSRAM(sram)
                    }
                    isGameLoaded.set(true)
                }

                LibretroDroid.onSurfaceCreated()
                if (pendingSurfaceWidth > 0 && pendingSurfaceHeight > 0) {
                    runCatching {
                        LibretroDroid.onSurfaceChanged(pendingSurfaceWidth, pendingSurfaceHeight)
                    }
                }
                // A SurfaceView can be recreated while the pause menu is on top.
                // Surface creation alone must never resume the game behind it.
                if (isResumed.get()) {
                    LibretroDroid.resume()
                    isPaused.set(false)
                } else {
                    LibretroDroid.pause()
                    isPaused.set(true)
                }
                isGameLoaded.set(true)
                isEmulationReady.set(true)
                retroEventsSubject.tryEmit(GLRetroView.GLRetroEvents.SurfaceCreated)
            } catch (t: Throwable) {
                Timber.e(t, "Failed to initialize LibretroDroid for Vulkan")
                errorsSubject.tryEmit((t as? RetroException)?.errorCode ?: LibretroDroid.ERROR_LOAD_GAME)
                return
            }

            // Emulation render loop
            while (isRunning.get()) {
                // Execute queued actions
                while (true) {
                    val action = pendingActions.poll() ?: break
                    runCatching { action() }
                }

                pendingVariableUpdates.drain { batch ->
                    batch.forEach { variable ->
                        runCatching { LibretroDroid.updateVariable(variable) }
                            .onFailure { Timber.e(it, "Failed to update core variable %s", variable.key) }
                    }
                }
                if (!isPaused.get()) {
                    try {
                        LibretroDroid.step(this@VulkanRetroView)
                        retroEventsSubject.tryEmit(GLRetroView.GLRetroEvents.FrameRendered)
                    } catch (t: Throwable) {
                        Timber.e(t, "Error in Vulkan LibretroDroid step")
                    }
                } else {
                    try {
                        sleep(10)
                    } catch (e: InterruptedException) {
                        if (!isRunning.get()) break
                    }
                }
            }

            Timber.i("VulkanEmulationThread: exited")
        }
    }

    companion object {
        private val TOUCH_EVENT_OUTSIDE = PointF(-10f, 10f)
    }
}
