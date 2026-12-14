package com.omnidroid.app.shared.game.backend.switch_backend

import com.omnidroid.app.shared.switch_emu.EdenRumble
import com.omnidroid.lib.backend.switch_backend.SwitchKeys
import android.app.Activity
import android.content.SharedPreferences
import android.graphics.Color
import android.graphics.PixelFormat
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.View
import android.widget.FrameLayout
import androidx.compose.ui.geometry.Rect
import com.omnidroid.app.shared.game.GameViewport
import com.omnidroid.app.shared.game.view.GameSurfaceViewport
import com.omnidroid.app.shared.game.view.IRetroGameView
import com.omnidroid.app.shared.switch_emu.EdenBridge
import com.omnidroid.lib.backend.BackendCapabilities
import com.omnidroid.lib.backend.BackendSession
import com.omnidroid.lib.backend.NativeSaveSession
import com.omnidroid.lib.backend.NormalizedKey
import com.omnidroid.lib.backend.NormalizedMotionSource
import com.omnidroid.lib.core.CoreVariablesManager
import com.omnidroid.lib.library.db.entity.Game
import com.omnidroid.libretrodroid.Controller
import com.omnidroid.libretrodroid.GLRetroView
import com.omnidroid.libretrodroid.RumbleEvent
import com.omnidroid.libretrodroid.ShaderConfig
import com.omnidroid.libretrodroid.Variable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.withContext
import com.omnidroid.app.shared.nativehost.GuestDialogs
import com.omnidroid.app.shared.switch_emu.SwitchHostCallbacks
import timber.log.Timber
import java.util.concurrent.atomic.AtomicLong

/**
 * Backend session implementation hosting Eden Nintendo Switch emulation inside a SurfaceView.
 * Implements [BackendSession] as well as [IRetroGameView] to seamlessly integrate with
 * Omnidroid's input pipelines (virtual touch controls and physical gamepad maps).
 */
class SwitchBackendSession(
    private val activity: Activity,
    private val game: Game,
    private val sharedPreferences: SharedPreferences,
    override val capabilities: BackendCapabilities,
    private val onEmulationExit: (resultCode: Int) -> Unit = {},
) : BackendSession,
    NativeSaveSession,
    SurfaceHolder.Callback,
    EdenBridge.EmulationCallback,
    IRetroGameView {
    init {
        runCatching {
            EdenBridge.initialize(activity.applicationContext)
        }.onFailure { e ->
            Timber.w(e, "EdenBridge initialization deferred in SwitchBackendSession.init")
        }
    }

    // Fullscreen host returned to Compose AndroidView. Eden renders into [surfaceView],
    // which is laid out to the normalized [viewport] rect (aspect fit + screen position).
    private val container: FrameLayout =
        FrameLayout(activity).apply {
            isFocusable = false
            isClickable = false
            setBackgroundColor(Color.BLACK)
        }

    private val surfaceView: SurfaceView =
        SurfaceView(activity).apply {
            isFocusable = false
            isClickable = false
            holder.setKeepScreenOn(true)
            holder.setFormat(PixelFormat.RGBX_8888)
            holder.addCallback(this@SwitchBackendSession)
        }

    private val glRetroEvents = MutableSharedFlow<GLRetroView.GLRetroEvents>(replay = 1)
    private var isSurfaceCreated = false

    @Volatile
    private var isEmulating = false

    @Volatile
    private var closed = false

    private val playbackGeneration = AtomicLong()
    private var isDocked = false
    private var isAudioMuted = false
    private var dpadLeftPressed = false
    private var dpadRightPressed = false
    private var dpadUpPressed = false
    private var dpadDownPressed = false
    private var guestDialogs: GuestDialogs? = null

    private val gameSurfaceViewport = GameSurfaceViewport(container, surfaceView, ::startEmulationIfReady)

    override var audioEnabled: Boolean
        get() = !isAudioMuted
        set(value) {
            setAudioMuted(!value)
        }

    override var frameSpeed: Float = 1f
    override var shader: ShaderConfig? = null

    override fun applyGameViewport(
        viewport: GameViewport,
        onApplied: (Rect) -> Unit,
    ) = gameSurfaceViewport.apply(viewport, onApplied)

    override fun previewSurface(): SurfaceView = surfaceView

    override fun asView(): View = container
    override val view: View
        get() = container

    override fun start() {
        startEmulationIfReady()
    }

    override fun pause() {
        if (isEmulating) {
            EdenBridge.pause()
        }
    }

    override fun resume() {
        if (isEmulating) {
            playbackGeneration.incrementAndGet()
            EdenBridge.resume()
            applyLiveSettings()
        }
    }

    override fun stop() {
        closed = true
        stopEmulation()
    }

    private fun stopEmulation() {
        if (!isEmulating) return
        isEmulating = false
        guestDialogs?.detach()
        guestDialogs = null
        EdenBridge.releaseInputs()
        EdenBridge.stop()
    }

    override suspend fun persistNativeSaves(stop: Boolean) {
        if (stop) withContext(Dispatchers.Main) { this@SwitchBackendSession.stop() }
        withContext(Dispatchers.IO) {
            if (stop) {
                check(EdenBridge.awaitStop()) { "Switch emulation did not stop before saving" }
            } else if (closed || (EdenBridge.isEmulationThreadActive() && !EdenBridge.isPaused())) {
                return@withContext
            }
            val context = activity.applicationContext
            val generation = playbackGeneration.get()
            EdenBridge.synchronizeSaves(context, restore = false) {
                stop ||
                    !closed &&
                    playbackGeneration.get() == generation &&
                    (!EdenBridge.isEmulationThreadActive() || EdenBridge.isPaused())
            }
        }
    }

    // --- IRetroGameView & Input ---

    override fun sendKeyEvent(action: Int, keyCode: Int, port: Int) {
        val key = mapKeyCodeToNormalizedKey(keyCode) ?: return
        EdenBridge.sendButton(key, action == KeyEvent.ACTION_DOWN)
    }

    override fun sendMotionEvent(source: Int, x: Float, y: Float, port: Int) {
        when (source) {
            GLRetroView.MOTION_SOURCE_ANALOG_LEFT -> {
                EdenBridge.sendStick(NormalizedMotionSource.LeftStick, x, y)
            }
            GLRetroView.MOTION_SOURCE_ANALOG_RIGHT -> {
                EdenBridge.sendStick(NormalizedMotionSource.RightStick, x, y)
            }
            GLRetroView.MOTION_SOURCE_DPAD -> {
                handleDpadMotion(x, y)
            }
        }
    }

    private fun handleDpadMotion(x: Float, y: Float) {
        val left = x < -0.5f
        val right = x > 0.5f
        val up = y < -0.5f
        val down = y > 0.5f

        if (left != dpadLeftPressed) {
            dpadLeftPressed = left
            EdenBridge.sendButton(NormalizedKey.DPAD_LEFT, left)
        }
        if (right != dpadRightPressed) {
            dpadRightPressed = right
            EdenBridge.sendButton(NormalizedKey.DPAD_RIGHT, right)
        }
        if (up != dpadUpPressed) {
            dpadUpPressed = up
            EdenBridge.sendButton(NormalizedKey.DPAD_UP, up)
        }
        if (down != dpadDownPressed) {
            dpadDownPressed = down
            EdenBridge.sendButton(NormalizedKey.DPAD_DOWN, down)
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!isEmulating) return false
        val actionMasked = event.actionMasked
        val pointerIndex = event.actionIndex
        val fingerId = event.getPointerId(pointerIndex)
        // GameTouchInput maps into [container] space (asView); the engine takes fractions
        // of the game surface.
        val x = (event.getX(pointerIndex) - surfaceView.left) / surfaceView.width.coerceAtLeast(1)
        val y = (event.getY(pointerIndex) - surfaceView.top) / surfaceView.height.coerceAtLeast(1)
        EdenBridge.sendTouch(fingerId, x, y, actionMasked)
        return true
    }

    override fun serializeState(useEmulationThread: Boolean): ByteArray? = null
    override fun unserializeState(state: ByteArray, useEmulationThread: Boolean): Boolean = false
    override fun serializeSRAM(useEmulationThread: Boolean): ByteArray? = null
    override fun unserializeSRAM(state: ByteArray, useEmulationThread: Boolean): Boolean = false

    override fun reset(useEmulationThread: Boolean) {
        if (isEmulating) {
            stopEmulation()
            Thread({
                if (EdenBridge.awaitStop()) surfaceView.post { startEmulationIfReady() }
            }, "EdenReset").start()
        }
    }

    override fun setCheat(index: Int, enabled: Boolean, code: String, useEmulationThread: Boolean) {}

    override fun getVariables(): Array<Variable>? {
        val systemId = game.systemId
        val dockedPrefKey = CoreVariablesManager.computeSharedPreferenceKey("switch_docked_mode", systemId)
        val dockedVal = sharedPreferences.getString(dockedPrefKey, "false") ?: "false"

        val resPrefKey = CoreVariablesManager.computeSharedPreferenceKey("switch_resolution", systemId)
        val resVal = sharedPreferences.getString(resPrefKey, "3") ?: "3"

        val asyncPrefKey = CoreVariablesManager.computeSharedPreferenceKey("switch_async_shaders", systemId)
        val asyncVal = try {
            sharedPreferences.getString(asyncPrefKey, "true") ?: "true"
        } catch (e: ClassCastException) {
            if (sharedPreferences.getBoolean(asyncPrefKey, true)) "true" else "false"
        }

        return arrayOf(
            Variable("switch_docked_mode", "Console Mode; false|true", dockedVal),
            Variable("switch_resolution", "Resolution Scale; 1|2|3|5|6", resVal),
            Variable("switch_async_shaders", "Asynchronous Shaders; true|false", asyncVal),
        )
    }

    override fun updateVariables(vararg variables: Variable) {
        for (variable in variables) {
            val key = variable.key ?: continue
            val value = variable.value ?: continue
            applySetting(key, value)
        }
        applyLiveSettings()
    }

    override fun getAvailableDisks(useEmulationThread: Boolean): Int = 0
    override fun getCurrentDisk(useEmulationThread: Boolean): Int = 0
    override fun changeDisk(index: Int, useEmulationThread: Boolean) {}

    override fun setControllerType(port: Int, controllerId: Int) {}
    override fun getControllers(): Array<Array<Controller>>? = null

    override fun getGLRetroEvents(): Flow<GLRetroView.GLRetroEvents> = glRetroEvents
    override fun getGLRetroErrors(): Flow<Int> = emptyFlow()
    override fun getRumbleEvents(): Flow<RumbleEvent> = EdenRumble.events

    override fun disableTouchEvents() {
        // Match libretro: keep raw View touches from competing with Compose pads /
        // GameTouchInput. Stylus is forwarded via IRetroGameView.onTouchEvent.
        val sink = View.OnTouchListener { _, _ -> true }
        container.setOnTouchListener(sink)
        surfaceView.setOnTouchListener(sink)
    }

    override fun refreshAspectRatio() {}

    // --- BackendSession Normalized Input ---

    override fun sendNormalizedKey(action: Int, key: NormalizedKey, port: Int): Boolean {
        EdenBridge.sendButton(key, action == KeyEvent.ACTION_DOWN)
        return true
    }

    override fun sendNormalizedMotion(source: NormalizedMotionSource, x: Float, y: Float, port: Int): Boolean {
        EdenBridge.sendStick(source, x, y)
        return true
    }

    override fun applySetting(key: String, value: String) {
        when (key) {
            "switch_docked_mode" -> {
                val docked = (value == "true")
                isDocked = docked
                EdenBridge.setDockedMode(docked)
                EdenBridge.configureControllers(docked)
            }
            "switch_resolution" -> EdenBridge.setResolutionSetup(value.toIntOrNull() ?: 3)
            "switch_async_shaders" -> {
                val enabled = (value == "true" || value == "enabled")
                EdenBridge.setAsyncShaders(enabled)
            }
        }
    }

    override fun setAudioMuted(muted: Boolean) {
        isAudioMuted = muted
        EdenBridge.setAudioMuted(muted)
    }

    fun applyLiveSettings() {
        val systemId = game.systemId
        val dockedPrefKey = CoreVariablesManager.computeSharedPreferenceKey("switch_docked_mode", systemId)
        val docked = sharedPreferences.getString(dockedPrefKey, "false") == "true"
        isDocked = docked
        EdenBridge.setDockedMode(docked)
        EdenBridge.configureControllers(docked)

        val resPrefKey = CoreVariablesManager.computeSharedPreferenceKey("switch_resolution", systemId)
        val resSetup = sharedPreferences.getString(resPrefKey, "3")?.toIntOrNull() ?: 3
        EdenBridge.setResolutionSetup(resSetup)

        val asyncPrefKey = CoreVariablesManager.computeSharedPreferenceKey("switch_async_shaders", systemId)
        val asyncEnabled = try {
            sharedPreferences.getString(asyncPrefKey, "true") != "false"
        } catch (e: ClassCastException) {
            sharedPreferences.getBoolean(asyncPrefKey, true)
        }
        EdenBridge.setAsyncShaders(asyncEnabled)
    }

    // --- SurfaceHolder.Callback ---

    override fun surfaceCreated(holder: SurfaceHolder) {
        isSurfaceCreated = true
    }

    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
        if (!isEmulating) {
            startEmulationIfReady()
        } else if (width > 1 && height > 1) {
            EdenBridge.onSurfaceChanged(holder.surface)
        }
    }

    override fun surfaceDestroyed(holder: SurfaceHolder) {
        isSurfaceCreated = false
        EdenBridge.onSurfaceDestroyed()
    }

    // --- EdenBridge.EmulationCallback ---

    override fun onEmulationStarted() {
        glRetroEvents.tryEmit(GLRetroView.GLRetroEvents.FrameRendered)
        surfaceView.post {
            EdenBridge.configureControllers(isDocked)
        }
    }

    override fun onExitEmulation(resultCode: Int) {
        activity.runOnUiThread {
            onEmulationExit(resultCode)
        }
    }

    private fun startEmulationIfReady() {
        if (closed || !isSurfaceCreated || isEmulating || EdenBridge.isEmulationThreadActive()) return
        // Wait until the SurfaceView has been laid out to the Compose viewport. Starting
        // against the pre-letterbox size makes Eden lock a stretched swapchain until the
        // next surface recreation (e.g. orientation change).
        if (!gameSurfaceViewport.isReady()) return

        if (!SwitchKeys.isInstalled(activity)) {
            Timber.w("Switch keys missing when attempting to start emulation")
            return
        }

        if (!EdenBridge.isLoaded) {
            Timber.w("Switch native library not loaded when starting emulation; attempting initialization")
            runCatching { EdenBridge.initialize(activity.applicationContext) }
            if (!EdenBridge.isLoaded) {
                Timber.e("Switch native library could not be loaded; aborting emulation")
                activity.runOnUiThread {
                    onEmulationExit(-1)
                }
                return
            }
        }

        isEmulating = true
        playbackGeneration.incrementAndGet()
        EdenBridge.ensureGpuDriver(activity)

        val systemId = game.systemId
        val dockedPrefKey = CoreVariablesManager.computeSharedPreferenceKey("switch_docked_mode", systemId)
        val docked = sharedPreferences.getString(dockedPrefKey, "false") == "true"
        isDocked = docked

        val resPrefKey = CoreVariablesManager.computeSharedPreferenceKey("switch_resolution", systemId)
        val resSetup = sharedPreferences.getString(resPrefKey, "3")?.toIntOrNull() ?: 3

        val asyncPrefKey = CoreVariablesManager.computeSharedPreferenceKey("switch_async_shaders", systemId)
        val asyncEnabled = try {
            sharedPreferences.getString(asyncPrefKey, "true") != "false"
        } catch (e: ClassCastException) {
            sharedPreferences.getBoolean(asyncPrefKey, true)
        }

        val targetPath = EdenBridge.launchPath(game.fileUri)

        guestDialogs = SwitchHostCallbacks.dialogs.attach(activity)
        EdenBridge.startEmulation(
            targetPath,
            surfaceView.holder.surface,
            docked,
            resSetup,
            isAudioMuted,
            asyncEnabled,
            this,
        )
        glRetroEvents.tryEmit(GLRetroView.GLRetroEvents.FrameRendered)
    }

    companion object {
        fun mapKeyCodeToNormalizedKey(keyCode: Int): NormalizedKey? =
            when (keyCode) {
                KeyEvent.KEYCODE_BUTTON_A -> NormalizedKey.BUTTON_A
                KeyEvent.KEYCODE_BUTTON_B -> NormalizedKey.BUTTON_B
                KeyEvent.KEYCODE_BUTTON_X -> NormalizedKey.BUTTON_X
                KeyEvent.KEYCODE_BUTTON_Y -> NormalizedKey.BUTTON_Y
                KeyEvent.KEYCODE_BUTTON_L1 -> NormalizedKey.TRIGGER_L1
                KeyEvent.KEYCODE_BUTTON_R1 -> NormalizedKey.TRIGGER_R1
                KeyEvent.KEYCODE_BUTTON_L2 -> NormalizedKey.TRIGGER_L2
                KeyEvent.KEYCODE_BUTTON_R2 -> NormalizedKey.TRIGGER_R2
                KeyEvent.KEYCODE_BUTTON_START -> NormalizedKey.BUTTON_START
                KeyEvent.KEYCODE_BUTTON_SELECT -> NormalizedKey.BUTTON_SELECT
                KeyEvent.KEYCODE_BUTTON_THUMBL -> NormalizedKey.BUTTON_THUMB_L
                KeyEvent.KEYCODE_BUTTON_THUMBR -> NormalizedKey.BUTTON_THUMB_R
                KeyEvent.KEYCODE_DPAD_UP -> NormalizedKey.DPAD_UP
                KeyEvent.KEYCODE_DPAD_DOWN -> NormalizedKey.DPAD_DOWN
                KeyEvent.KEYCODE_DPAD_LEFT -> NormalizedKey.DPAD_LEFT
                KeyEvent.KEYCODE_DPAD_RIGHT -> NormalizedKey.DPAD_RIGHT
                KeyEvent.KEYCODE_BUTTON_MODE -> NormalizedKey.BUTTON_HOME
                else -> null
            }
    }
}
