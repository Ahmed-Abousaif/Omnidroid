package com.omnidroid.app.shared.game.view

import com.omnidroid.libretrodroid.CoreMessage
import android.graphics.RectF
import android.view.MotionEvent
import android.view.Surface
import android.view.View
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.lifecycle.LifecycleOwner
import com.omnidroid.app.shared.game.GameViewport
import com.omnidroid.common.view.disableTouchEvents
import com.omnidroid.libretrodroid.Controller
import com.omnidroid.libretrodroid.GLRetroView
import com.omnidroid.libretrodroid.LibretroDroid
import com.omnidroid.libretrodroid.RumbleEvent
import com.omnidroid.libretrodroid.ShaderConfig
import com.omnidroid.libretrodroid.Variable
import kotlinx.coroutines.flow.Flow

/**
 * Adapter wrapping [GLRetroView] to satisfy [IRetroGameView].
 */
class GLRetroGameViewWrapper(
    val glRetroView: GLRetroView,
) : IRetroGameView {
    override var presentationBounds: Rect? = null
        private set

    override var gameViewport: GameViewport? = null
        private set

    override var audioEnabled: Boolean
        get() = glRetroView.audioEnabled
        set(value) {
            glRetroView.audioEnabled = value
        }

    override var frameSpeed: Float
        get() = glRetroView.frameSpeed
        set(value) {
            glRetroView.frameSpeed = value
        }

    override var shader: ShaderConfig?
        get() = glRetroView.shader
        set(value) {
            if (value != null) {
                glRetroView.shader = value
            }
        }

    override fun applyGameViewport(
        viewport: GameViewport,
        onApplied: (Rect) -> Unit,
    ) {
        gameViewport = viewport
        val bounds = viewport.bounds
        val rect = RectF(bounds.left, bounds.top, bounds.right, bounds.bottom)
        glRetroView.applyPresentationViewport(rect, viewport.stretch, viewport.screenPartValues()) {
            val applied = Rect(it[0], it[1], it[2], it[3])
            presentationBounds = applied
            onApplied(applied)
        }
    }

    override fun asView(): View = glRetroView

    override fun setDualScreenOutputs(
        primaryCrop: Rect,
        secondary: Surface?,
        secondaryCrop: Rect,
    ): Boolean {
        applyDualScreenOutputs(primaryCrop, secondary, secondaryCrop)
        return true
    }

    override fun sendSecondaryTouch(position: Offset?) {
        glRetroView.queueEvent { dispatchSecondaryTouch(position) }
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

    override fun sendKeyEvent(
        action: Int,
        keyCode: Int,
        port: Int,
    ) {
        glRetroView.sendKeyEvent(action, keyCode, port)
    }

    override fun sendMotionEvent(
        source: Int,
        x: Float,
        y: Float,
        port: Int,
    ) {
        glRetroView.sendMotionEvent(source, x, y, port)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean = glRetroView.onTouchEvent(event)

    override fun serializeState(useEmulationThread: Boolean): ByteArray? =
        glRetroView.serializeState(useEmulationThread)

    override fun unserializeState(
        state: ByteArray,
        useEmulationThread: Boolean,
    ): Boolean = glRetroView.unserializeState(state, useEmulationThread)

    override fun serializeSRAM(useEmulationThread: Boolean): ByteArray? = glRetroView.serializeSRAM(useEmulationThread)

    override fun unserializeSRAM(
        state: ByteArray,
        useEmulationThread: Boolean,
    ): Boolean = glRetroView.unserializeSRAM(state, useEmulationThread)

    override fun reset(useEmulationThread: Boolean) {
        glRetroView.reset(useEmulationThread)
    }

    override fun resetCheats(useEmulationThread: Boolean): Boolean {
        glRetroView.resetCheats(useEmulationThread)
        return true
    }

    override fun setCheat(
        index: Int,
        enabled: Boolean,
        code: String,
        useEmulationThread: Boolean,
    ) {
        glRetroView.setCheat(index, enabled, code, useEmulationThread)
    }

    override fun getVariables(): Array<Variable>? = glRetroView.getVariables()

    override fun updateVariables(vararg variables: Variable) {
        glRetroView.updateVariables(*variables)
    }

    override fun getAvailableDisks(useEmulationThread: Boolean): Int = glRetroView.getAvailableDisks(useEmulationThread)

    override fun getCurrentDisk(useEmulationThread: Boolean): Int = glRetroView.getCurrentDisk(useEmulationThread)

    override fun changeDisk(
        index: Int,
        useEmulationThread: Boolean,
    ) {
        glRetroView.changeDisk(index, useEmulationThread)
    }

    override fun setControllerType(
        port: Int,
        controllerId: Int,
    ) {
        glRetroView.setControllerType(port, controllerId)
    }

    override fun getControllers(): Array<Array<Controller>>? = glRetroView.getControllers()

    override fun getGLRetroEvents(): Flow<GLRetroView.GLRetroEvents> = glRetroView.getGLRetroEvents()

    override fun getGLRetroErrors(): Flow<Int> = glRetroView.getGLRetroErrors()

    override fun getRumbleEvents(): Flow<RumbleEvent> = glRetroView.getRumbleEvents()

    override fun getCoreMessages(): Flow<CoreMessage> = glRetroView.getCoreMessages()

    override fun disableTouchEvents() {
        glRetroView.disableTouchEvents()
    }

    override fun refreshAspectRatio() {
        runCatching { LibretroDroid.refreshAspectRatio() }
    }

    override fun onCreate(owner: LifecycleOwner) {
        glRetroView.onCreate(owner)
    }

    override fun onDestroy(owner: LifecycleOwner) {
        glRetroView.onDestroy()
    }
}

/** Pushes a dual-screen split to the native renderer. Crops are fractions of the frame. */
internal fun applyDualScreenOutputs(
    primaryCrop: Rect,
    secondary: Surface?,
    secondaryCrop: Rect,
) {
    LibretroDroid.setDualScreenOutputs(
        primaryCrop.left,
        primaryCrop.top,
        primaryCrop.width,
        primaryCrop.height,
        secondary,
        secondaryCrop.left,
        secondaryCrop.top,
        secondaryCrop.width,
        secondaryCrop.height,
    )
}

/** Sends a secondary-output touch to the native core; must run on the emulation thread. */
internal fun dispatchSecondaryTouch(position: Offset?) {
    if (position == null) {
        LibretroDroid.onSecondaryTouchEvent(-1f, -1f)
    } else {
        LibretroDroid.onSecondaryTouchEvent(position.x, position.y)
    }
}
