package com.omnidroid.app.shared.game.backend.vita

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.graphics.Color
import android.graphics.PixelFormat
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.BatteryManager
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
import com.omnidroid.app.shared.nativehost.NativePad
import com.omnidroid.app.shared.vita.Vita3kBridge
import com.omnidroid.app.shared.vita.VitaHostCallbacks
import com.omnidroid.lib.backend.BackendCapabilities
import com.omnidroid.lib.backend.BackendSession
import com.omnidroid.lib.backend.NativeSaveSession
import com.omnidroid.lib.backend.NormalizedKey
import com.omnidroid.lib.backend.NormalizedMotionSource
import com.omnidroid.lib.backend.ScreenshotSession
import com.omnidroid.lib.backend.vita.VitaBackendDescriptor
import com.omnidroid.lib.backend.vita.VitaOptions
import com.omnidroid.lib.core.CoreVariablesManager
import com.omnidroid.lib.library.db.entity.Game
import com.omnidroid.lib.saves.Ps3SaveArchive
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
import timber.log.Timber
import java.util.concurrent.atomic.AtomicBoolean

/** A running PS Vita game on the Vita3K engine-only library. */
class VitaBackendSession(
    private val activity: Activity,
    private val game: Game,
    private val titleId: String,
    private val preferences: SharedPreferences,
    override val capabilities: BackendCapabilities,
    private val savesManager: com.omnidroid.lib.saves.SavesManager,
    private val onExit: (Int) -> Unit,
) : BackendSession,
    NativeSaveSession,
    ScreenshotSession,
    IRetroGameView,
    SurfaceHolder.Callback {
    private val container = FrameLayout(activity).apply { setBackgroundColor(Color.BLACK) }
    private val surfaceView =
        SurfaceView(activity).apply {
            holder.setFormat(PixelFormat.RGBX_8888)
            holder.setKeepScreenOn(true)
            holder.addCallback(this@VitaBackendSession)
        }
    private val events = MutableSharedFlow<GLRetroView.GLRetroEvents>(replay = 1)
    private val pads = Array(4) { NativePad() }
    private val stopped = AtomicBoolean(false)
    private val guestDialogs = VitaHostCallbacks.dialogs.attach(activity)
    private var bootQueued = false
    private var restarting = false

    @Volatile private var surfaceReady = false

    @Volatile private var paused = false

    @Volatile private var muted = false

    private val displayManager = activity.getSystemService(android.hardware.display.DisplayManager::class.java)
    private var displayListenerRegistered = false
    private val displayListener =
        object : android.hardware.display.DisplayManager.DisplayListener {
            override fun onDisplayAdded(id: Int) {}

            override fun onDisplayRemoved(id: Int) {}

            override fun onDisplayChanged(id: Int) {
                if (surfaceView.display?.displayId == id) updateDisplay()
            }
        }

    private val sensorManager = activity.getSystemService(SensorManager::class.java)
    private var sensorsRegistered = false
    private val sensorListener =
        object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                val kind =
                    when (event.sensor.type) {
                        Sensor.TYPE_ACCELEROMETER -> 1
                        Sensor.TYPE_GYROSCOPE -> 2
                        else -> return
                    }
                Vita3kBridge.sensor(kind, event.values[0], event.values[1], event.values[2], event.timestamp)
            }

            override fun onAccuracyChanged(
                sensor: Sensor?,
                accuracy: Int,
            ) {}
        }

    private var batteryRegistered = false
    private val batteryReceiver =
        object : BroadcastReceiver() {
            override fun onReceive(
                context: Context,
                intent: Intent,
            ) = reportBattery(intent)
        }

    init {
        displayManager?.registerDisplayListener(displayListener, android.os.Handler(android.os.Looper.getMainLooper()))
        displayListenerRegistered = displayManager != null
    }

    private fun updateDisplay() {
        val display = surfaceView.display ?: activity.display ?: return
        Vita3kBridge.displayRate(display.refreshRate)
        Vita3kBridge.setting("host.display-rotation", display.rotation.toString())
    }

    private fun reportBattery(intent: Intent?) {
        val battery = intent ?: return
        val level = battery.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = battery.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
        val status = battery.getIntExtra(BatteryManager.EXTRA_STATUS, BatteryManager.BATTERY_STATUS_UNKNOWN)
        val json =
            org.json
                .JSONObject()
                .put("percent", if (level >= 0 && scale > 0) level * 100 / scale else -1)
                .put("seconds", -1)
                .put(
                    "charging",
                    status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL,
                ).put("present", battery.getBooleanExtra(BatteryManager.EXTRA_PRESENT, true))
        Vita3kBridge.setting("host.battery", json.toString())
    }

    private fun registerDeviceListeners() {
        if (!batteryRegistered) {
            reportBattery(activity.registerReceiver(batteryReceiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED)))
            batteryRegistered = true
        }
        if (!sensorsRegistered && sensorManager != null) {
            listOf(Sensor.TYPE_ACCELEROMETER, Sensor.TYPE_GYROSCOPE).forEach { type ->
                sensorManager.getDefaultSensor(type)?.let {
                    sensorManager.registerListener(sensorListener, it, SensorManager.SENSOR_DELAY_GAME)
                }
            }
            sensorsRegistered = true
        }
    }

    private fun releaseDeviceListeners() {
        if (sensorsRegistered) sensorManager?.unregisterListener(sensorListener)
        sensorsRegistered = false
        if (batteryRegistered) runCatching { activity.unregisterReceiver(batteryReceiver) }
        batteryRegistered = false
        if (displayListenerRegistered) displayManager?.unregisterDisplayListener(displayListener)
        displayListenerRegistered = false
    }

    override val view: View get() = container

    override fun asView(): View = container

    override var audioEnabled: Boolean
        get() = !muted
        set(value) {
            setAudioMuted(!value)
        }
    override var frameSpeed: Float = 1f
    override var shader: ShaderConfig? = null
    private val gameSurfaceViewport = GameSurfaceViewport(container, surfaceView, ::maybeBoot)

    override fun applyGameViewport(
        viewport: GameViewport,
        onApplied: (Rect) -> Unit,
    ) = gameSurfaceViewport.apply(viewport, onApplied)

    override fun previewSurface(): SurfaceView = surfaceView

    override fun start() {
        maybeBoot()
    }

    private fun maybeBoot() {
        if (!surfaceReady || bootQueued || restarting || stopped.get() || !gameSurfaceViewport.isReady()) return
        bootQueued = true
        val frame = surfaceView.holder.surfaceFrame
        Vita3kBridge.surface(surfaceView.holder.surface, frame.width(), frame.height())
        updateDisplay()
        registerDeviceListeners()
        Vita3kBridge.executor.execute {
            if (stopped.get()) return@execute
            try {
                VitaOptions.all.forEach { option ->
                    Vita3kBridge.setting(option.engineKey, option.json(preference(option)))
                }
                setAudioMuted(muted)
                val result = Vita3kBridge.boot(activity, titleId)
                if (result != 0) error(Vita3kBridge.bootError(activity, result))
                activity.runOnUiThread {
                    if (!stopped.get()) {
                        events.tryEmit(GLRetroView.GLRetroEvents.FrameRendered)
                        if (paused) pause()
                        surfaceView.postDelayed(pollState, 500)
                    }
                }
            } catch (failure: Exception) {
                Timber.e(failure, "PS Vita boot failed")
                activity.runOnUiThread {
                    if (!stopped.get()) {
                        android.widget.Toast
                            .makeText(
                                activity,
                                failure.message,
                                android.widget.Toast.LENGTH_LONG,
                            ).show()
                        onExit(-1)
                    }
                }
            }
        }
    }

    /** The game can quit by itself; the engine then reports a stopped session. */
    private val pollState =
        object : Runnable {
            override fun run() {
                if (stopped.get() || restarting) return
                if (Vita3kBridge.state() == 0) {
                    stop()
                    onExit(0)
                } else {
                    surfaceView.postDelayed(this, 500)
                }
            }
        }

    override fun pause() {
        paused = true
        releasePads()
        Vita3kBridge.executor.execute { if (!stopped.get()) Vita3kBridge.pause() }
    }

    override fun resume() {
        paused = false
        Vita3kBridge.executor.execute { if (!stopped.get() && surfaceReady) Vita3kBridge.resume() }
    }

    override fun stop() {
        activity.runOnUiThread {
            guestDialogs.detach()
            releaseDeviceListeners()
        }
        if (!stopped.compareAndSet(false, true)) return
        surfaceView.removeCallbacks(pollState)
        releasePads()
        Vita3kBridge.executor.execute { Vita3kBridge.stop() }
    }

    override suspend fun persistNativeSaves(stop: Boolean) =
        withContext(Dispatchers.IO) {
            if (stop) {
                stopped.set(true)
                withContext(Dispatchers.Main) {
                    guestDialogs.detach()
                    releaseDeviceListeners()
                }
            }
            val data =
                Vita3kBridge.executor
                    .submit<ByteArray?> {
                        if (stop) Vita3kBridge.stop() else Vita3kBridge.pause()
                        try {
                            Ps3SaveArchive.capture(VitaBackendDescriptor.saveDataDir(activity), titleId)
                        } finally {
                            if (!stop && !paused && !stopped.get()) Vita3kBridge.resume()
                        }
                    }.get()
            if (data != null) savesManager.setSaveRAM(game, data)
        }

    override suspend fun captureScreenshot(): android.graphics.Bitmap? =
        withContext(Dispatchers.Main) {
            if (!surfaceReady || surfaceView.width <= 1) return@withContext null
            kotlinx.coroutines.suspendCancellableCoroutine { continuation ->
                val bitmap =
                    android.graphics.Bitmap.createBitmap(
                        surfaceView.width,
                        surfaceView.height,
                        android.graphics.Bitmap.Config.ARGB_8888,
                    )
                try {
                    android.view.PixelCopy.request(surfaceView, bitmap, { result ->
                        if (result == android.view.PixelCopy.SUCCESS && continuation.isActive) {
                            continuation.resumeWith(Result.success(bitmap))
                        } else {
                            bitmap.recycle()
                            if (continuation.isActive) continuation.resumeWith(Result.success(null))
                        }
                    }, android.os.Handler(android.os.Looper.getMainLooper()))
                } catch (failure: IllegalArgumentException) {
                    bitmap.recycle()
                    continuation.resumeWith(Result.success(null))
                }
            }
        }

    private fun releasePads() =
        synchronized(pads) {
            pads.forEachIndexed { port, pad ->
                if (pad.buttons != 0 || pad.lx != 0 || pad.ly != 0 || pad.rx != 0 || pad.ry != 0) {
                    pad.release()
                    Vita3kBridge.input(port, pad)
                }
            }
        }

    override fun surfaceCreated(holder: SurfaceHolder) {
        surfaceReady = true
    }

    override fun surfaceChanged(
        holder: SurfaceHolder,
        format: Int,
        width: Int,
        height: Int,
    ) {
        if (stopped.get() || width <= 1 || height <= 1) return
        updateDisplay()
        Vita3kBridge.surface(holder.surface, width, height)
        if (!bootQueued) {
            maybeBoot()
        } else if (!paused) {
            resume()
        }
    }

    override fun surfaceDestroyed(holder: SurfaceHolder) {
        surfaceReady = false
        releasePads()
        Vita3kBridge.surface(null)
    }

    override fun sendNormalizedKey(
        action: Int,
        key: NormalizedKey,
        port: Int,
    ): Boolean =
        synchronized(pads) {
            val pad = pads.getOrNull(port) ?: return false
            pad.button(key, action == KeyEvent.ACTION_DOWN)
            Vita3kBridge.input(port, pad)
            true
        }

    override fun sendNormalizedMotion(
        source: NormalizedMotionSource,
        x: Float,
        y: Float,
        port: Int,
    ): Boolean =
        synchronized(pads) {
            val pad = pads.getOrNull(port) ?: return false
            pad.stick(source, x, y)
            Vita3kBridge.input(port, pad)
            true
        }

    override fun sendKeyEvent(
        action: Int,
        keyCode: Int,
        port: Int,
    ) {
        val key =
            when (keyCode) {
                KeyEvent.KEYCODE_BUTTON_A -> NormalizedKey.BUTTON_A
                KeyEvent.KEYCODE_BUTTON_B -> NormalizedKey.BUTTON_B
                KeyEvent.KEYCODE_BUTTON_X -> NormalizedKey.BUTTON_X
                KeyEvent.KEYCODE_BUTTON_Y -> NormalizedKey.BUTTON_Y
                KeyEvent.KEYCODE_BUTTON_L1 -> NormalizedKey.TRIGGER_L1
                KeyEvent.KEYCODE_BUTTON_R1 -> NormalizedKey.TRIGGER_R1
                KeyEvent.KEYCODE_BUTTON_L2 -> NormalizedKey.TRIGGER_L2
                KeyEvent.KEYCODE_BUTTON_R2 -> NormalizedKey.TRIGGER_R2
                KeyEvent.KEYCODE_BUTTON_THUMBL -> NormalizedKey.BUTTON_THUMB_L
                KeyEvent.KEYCODE_BUTTON_THUMBR -> NormalizedKey.BUTTON_THUMB_R
                KeyEvent.KEYCODE_BUTTON_START -> NormalizedKey.BUTTON_START
                KeyEvent.KEYCODE_BUTTON_SELECT -> NormalizedKey.BUTTON_SELECT
                KeyEvent.KEYCODE_DPAD_UP -> NormalizedKey.DPAD_UP
                KeyEvent.KEYCODE_DPAD_DOWN -> NormalizedKey.DPAD_DOWN
                KeyEvent.KEYCODE_DPAD_LEFT -> NormalizedKey.DPAD_LEFT
                KeyEvent.KEYCODE_DPAD_RIGHT -> NormalizedKey.DPAD_RIGHT
                else -> return
            }
        sendNormalizedKey(action, key, port)
    }

    override fun sendMotionEvent(
        source: Int,
        x: Float,
        y: Float,
        port: Int,
    ) {
        when (source) {
            GLRetroView.MOTION_SOURCE_ANALOG_LEFT -> sendNormalizedMotion(NormalizedMotionSource.LeftStick, x, y, port)
            GLRetroView.MOTION_SOURCE_ANALOG_RIGHT ->
                sendNormalizedMotion(
                    NormalizedMotionSource.RightStick,
                    x,
                    y,
                    port,
                )
            GLRetroView.MOTION_SOURCE_DPAD -> {
                sendNormalizedKey(if (x < -0.5f) 0 else 1, NormalizedKey.DPAD_LEFT, port)
                sendNormalizedKey(if (x > 0.5f) 0 else 1, NormalizedKey.DPAD_RIGHT, port)
                sendNormalizedKey(if (y < -0.5f) 0 else 1, NormalizedKey.DPAD_UP, port)
                sendNormalizedKey(if (y > 0.5f) 0 else 1, NormalizedKey.DPAD_DOWN, port)
            }
        }
    }

    /** Screen touches are the Vita's front panel (or rear panel, per the touch setting). */
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (surfaceView.width <= 0 || surfaceView.height <= 0) return false
        val action =
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> 0
                MotionEvent.ACTION_MOVE -> 1
                MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> 2
                MotionEvent.ACTION_CANCEL -> 3
                else -> return false
            }
        val indices =
            if (action == 1) 0 until event.pointerCount else listOf(event.actionIndex)
        for (index in indices) {
            val x = (event.getX(index) - surfaceView.left) / surfaceView.width
            val y = (event.getY(index) - surfaceView.top) / surfaceView.height
            Vita3kBridge.touch(event.getPointerId(index), action, x, y)
        }
        return true
    }

    private fun preference(option: VitaOptions.Option): String =
        option.storedValue(preferences.all[CoreVariablesManager.computeSharedPreferenceKey(option.key, game.systemId)])

    override fun applySetting(
        key: String,
        value: String,
    ) {
        val option = VitaOptions.all.firstOrNull { it.key == key } ?: return
        // Restart-only options are persisted by Omnidroid and applied before the next boot.
        if (bootQueued && option.restartRequired && Vita3kBridge.state() != 0) return
        Vita3kBridge.setting(option.engineKey, option.json(value))
    }

    override fun setAudioMuted(muted: Boolean) {
        this.muted = muted
        Vita3kBridge.setting("audio-volume", if (muted) "0" else "100")
    }

    override fun getVariables() =
        VitaOptions.all
            .map { option ->
                Variable(
                    key = option.key,
                    value = preference(option),
                    description = "${activity.getString(option.title)}; ${option.choices.joinToString("|") { it.key }}",
                )
            }.toTypedArray()

    override fun updateVariables(vararg variables: Variable) {
        variables.forEach { variable -> variable.key?.let { key -> variable.value?.let { applySetting(key, it) } } }
    }

    override fun serializeState(useEmulationThread: Boolean): ByteArray? = null

    override fun unserializeState(
        state: ByteArray,
        useEmulationThread: Boolean,
    ) = false

    override fun serializeSRAM(useEmulationThread: Boolean): ByteArray? = null

    override fun unserializeSRAM(
        state: ByteArray,
        useEmulationThread: Boolean,
    ) = false

    override fun reset(useEmulationThread: Boolean) {
        if (stopped.get() || restarting || !bootQueued) return
        restarting = true
        surfaceView.removeCallbacks(pollState)
        releasePads()
        Vita3kBridge.executor.execute {
            try {
                Vita3kBridge.stop()
                activity.runOnUiThread {
                    restarting = false
                    bootQueued = false
                    maybeBoot()
                }
            } catch (failure: Exception) {
                Timber.e(failure, "PS Vita restart failed")
                activity.runOnUiThread { if (!stopped.get()) onExit(-1) }
            }
        }
    }

    override fun setCheat(
        index: Int,
        enabled: Boolean,
        code: String,
        useEmulationThread: Boolean,
    ) {}

    override fun getAvailableDisks(useEmulationThread: Boolean) = 0

    override fun getCurrentDisk(useEmulationThread: Boolean) = 0

    override fun changeDisk(
        index: Int,
        useEmulationThread: Boolean,
    ) {}

    override fun setControllerType(
        port: Int,
        controllerId: Int,
    ) {}

    override fun getControllers(): Array<Array<Controller>>? = null

    override fun getGLRetroEvents(): Flow<GLRetroView.GLRetroEvents> = events

    override fun getGLRetroErrors(): Flow<Int> = emptyFlow()

    override fun getRumbleEvents(): Flow<RumbleEvent> = emptyFlow()

    override fun disableTouchEvents() {
        // Compose pads own raw touches; screen touches arrive through onTouchEvent.
        surfaceView.setOnTouchListener { _, _ -> true }
    }

    override fun refreshAspectRatio() {}
}
