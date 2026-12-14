package com.omnidroid.app.shared.nativehost

import com.omnidroid.lib.backend.NormalizedKey
import com.omnidroid.lib.backend.NormalizedMotionSource
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

class NativePadTest {
    /** Bits must match enum omni_host_button in modules/host/include/omnidroid_host.h. */
    @Test fun buttonBitsMatchTheNativeContract() {
        val header =
            generateSequence(File("").absoluteFile) { it.parentFile }
                .map { File(it, "modules/host/include/omnidroid_host.h") }
                .first { it.isFile }
                .readText()
        val native =
            Regex("""OMNI_HOST_BUTTON_(\w+) = 1u << (\d+)""")
                .findAll(header)
                .associate { it.groupValues[1] to it.groupValues[2].toInt() }
        val names =
            mapOf(
                NormalizedKey.BUTTON_A to "A",
                NormalizedKey.BUTTON_B to "B",
                NormalizedKey.BUTTON_X to "X",
                NormalizedKey.BUTTON_Y to "Y",
                NormalizedKey.TRIGGER_L1 to "L1",
                NormalizedKey.TRIGGER_R1 to "R1",
                NormalizedKey.TRIGGER_L2 to "L2",
                NormalizedKey.TRIGGER_R2 to "R2",
                NormalizedKey.BUTTON_START to "START",
                NormalizedKey.BUTTON_SELECT to "SELECT",
                NormalizedKey.BUTTON_THUMB_L to "L3",
                NormalizedKey.BUTTON_THUMB_R to "R3",
                NormalizedKey.DPAD_UP to "UP",
                NormalizedKey.DPAD_DOWN to "DOWN",
                NormalizedKey.DPAD_LEFT to "LEFT",
                NormalizedKey.DPAD_RIGHT to "RIGHT",
                NormalizedKey.BUTTON_HOME to "HOME",
                NormalizedKey.BUTTON_CAPTURE to "CAPTURE",
            )
        assertEquals(NormalizedKey.entries.size, names.size)
        for ((key, name) in names) {
            val pad = NativePad()
            pad.button(key, true)
            assertEquals(name, 1 shl native.getValue(name), pad.buttons)
        }
    }

    @Test fun triggersAndSticksUseContractRanges() {
        val pad = NativePad()
        pad.button(NormalizedKey.TRIGGER_L2, true)
        pad.stick(NormalizedMotionSource.RightStick, -2f, 0.5f)
        assertEquals(255, pad.l2)
        assertEquals(-32767, pad.rx)
        assertEquals(16383, pad.ry)
        pad.release()
        assertEquals(0, pad.buttons)
        assertEquals(0, pad.l2)
    }
}
