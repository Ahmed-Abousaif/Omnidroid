package com.omnidroid.app.shared.nativehost

import com.omnidroid.lib.backend.NormalizedKey
import com.omnidroid.lib.backend.NormalizedMotionSource

/**
 * One controller in the shared host contract's omni_host_pad form: button bits in
 * [NormalizedKey] order, sticks from -32768 to 32767 (+y down) and 0-255 triggers.
 * Engines map these to their console, so no console layout is applied here.
 */
class NativePad {
    var buttons = 0
        private set
    var lx = 0
        private set
    var ly = 0
        private set
    var rx = 0
        private set
    var ry = 0
        private set
    var l2 = 0
        private set
    var r2 = 0
        private set

    fun button(
        key: NormalizedKey,
        pressed: Boolean,
    ): Boolean {
        val bit = 1 shl key.ordinal
        buttons = if (pressed) buttons or bit else buttons and bit.inv()
        when (key) {
            NormalizedKey.TRIGGER_L2 -> l2 = if (pressed) 255 else 0
            NormalizedKey.TRIGGER_R2 -> r2 = if (pressed) 255 else 0
            else -> Unit
        }
        return true
    }

    fun stick(
        source: NormalizedMotionSource,
        x: Float,
        y: Float,
    ) {
        val ax = axis(x)
        val ay = axis(y)
        when (source) {
            NormalizedMotionSource.LeftStick -> {
                lx = ax
                ly = ay
            }
            NormalizedMotionSource.RightStick -> {
                rx = ax
                ry = ay
            }
        }
    }

    fun release() {
        buttons = 0
        lx = 0
        ly = 0
        rx = 0
        ry = 0
        l2 = 0
        r2 = 0
    }

    companion object {
        fun axis(value: Float) = (value.coerceIn(-1f, 1f) * 32767f).toInt()
    }
}
