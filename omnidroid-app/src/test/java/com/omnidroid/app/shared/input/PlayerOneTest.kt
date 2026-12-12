package com.omnidroid.app.shared.input

import com.omnidroid.app.mobile.feature.settings.inputdevices.controllerNames
import org.junit.Assert.assertEquals
import org.junit.Test

class PlayerOneTest {
    @Test
    fun chosenControllerComesFirstAndTheOthersKeepTheirOrder() {
        fun order(playerOne: String) =
            InputDeviceManager.withPlayerOneFirst(listOf("built-in", "left", "right"), playerOne) { it }
        assertEquals(listOf("right", "built-in", "left"), order("right"))
        assertEquals(listOf("built-in", "left", "right"), order(""))
        assertEquals(listOf("built-in", "left", "right"), order("disconnected"))
    }

    @Test
    fun controllersWithTheSameNameAreNumbered() {
        assertEquals(listOf("Pad (1)", "Other", "Pad (2)"), controllerNames(listOf("Pad", "Other", "Pad")))
    }
}
