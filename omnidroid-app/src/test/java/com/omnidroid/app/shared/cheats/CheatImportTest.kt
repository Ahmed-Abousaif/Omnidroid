package com.omnidroid.app.shared.cheats

import com.omnidroid.lib.library.CoreID
import org.junit.Assert.*
import org.junit.Test

class CheatImportTest {
    @Test fun importIgnoresEnableFlagsAndMemoryHandlerEntriesWithoutNativeCodes() {
        val cheats =
            ChtParser.parse(
                """
                cheats = 4
                cheat0_desc = "Infinite lives"
                cheat0_code = "ABCD:09"
                cheat0_enable = true
                cheat1_address = 123
                cheat1_handler = 1
                cheat2_code = "FFFF:01"
                cheat3_code = "NOT A NATIVE CODE"
                cheat3_handler = 1
                """.trimIndent(),
            )
        assertEquals(2, cheats.size)
        assertTrue(cheats.none { it.enabled })
        assertEquals("Infinite lives", cheats.first().description)
    }

    @Test fun conditionalCodesAreNotSilentlySplitToFitCoreBuffers() {
        assertNull(CheatPolicy.chunks("A".repeat(256), "gba"))
        assertNotNull(CheatPolicy.chunks("A".repeat(200) + "+" + "B".repeat(200), "nes"))
        assertFalse(CheatSupport.valid(Cheat("Bad", "\u0000"), "nes"))
    }

    @Test fun unnecessaryGbaMasterCodesAreNeverEnabled() {
        assertFalse(CheatSupport.valid(Cheat("Enable Code (Must Be On)", "12345678 1234"), "gba"))
    }

    @Test fun nativeAndStubCheatBackendsStayUnavailable() {
        assertNull(CheatSupport.folder(CoreID.SWITCH))
        assertNull(CheatSupport.folder(CoreID.ARMSX3))
        assertNull(CheatSupport.folder(CoreID.CITRA))
        assertNull(CheatSupport.folder(CoreID.AZAHAR))
        assertNotNull(CheatSupport.folder(CoreID.MELONDS_DS))
        assertEquals("Nintendo - Game Boy Color", CheatSupport.folder(CoreID.GAMBATTE, "gbc"))
        assertEquals("Nintendo - Game Boy Color", CheatSupport.folder(CoreID.MGBA, "gbc"))
    }
}
