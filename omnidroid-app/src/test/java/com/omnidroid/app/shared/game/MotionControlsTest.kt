package com.omnidroid.app.shared.game

import org.junit.Assert.assertEquals
import org.junit.Test

class MotionControlsTest {
    @Test
    fun tiltWithStickForcesTheStick() {
        assertEquals(MotionControls.MOTION_STICK_ALWAYS, MotionControls.stickMode(tiltWithStick = true))
    }

    @Test
    fun otherwiseTheStickIsOnlyAFallback() {
        assertEquals(MotionControls.MOTION_STICK_AUTO, MotionControls.stickMode(tiltWithStick = false))
    }

    @Test
    fun modesMatchTheRuntimeConstants() {
        assertEquals(com.omnidroid.libretrodroid.LibretroDroid.MOTION_STICK_AUTO, MotionControls.MOTION_STICK_AUTO)
        assertEquals(com.omnidroid.libretrodroid.LibretroDroid.MOTION_STICK_ALWAYS, MotionControls.MOTION_STICK_ALWAYS)
    }
}
