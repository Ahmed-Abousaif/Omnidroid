package com.omnidroid.lib.library

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RewindSupportTest {
    @Test
    fun `rewind covers the expected consoles with every core they offer`() {
        val expected =
            setOf(
                SystemID.NES,
                SystemID.SNES,
                SystemID.GB,
                SystemID.GBC,
                SystemID.GBA,
                SystemID.GENESIS,
                SystemID.SEGACD,
                SystemID.SMS,
                SystemID.SG1000,
                SystemID.GG,
                SystemID.PC_ENGINE,
                SystemID.PC_ENGINE_CD,
                SystemID.ATARI2600,
                SystemID.ATARI5200,
                SystemID.ATARI7800,
                SystemID.LYNX,
                SystemID.NGP,
                SystemID.NGC,
                SystemID.WS,
                SystemID.WSC,
                SystemID.SEGA32X,
                SystemID.COLECOVISION,
                SystemID.MSX,
                SystemID.MSX2,
                SystemID.PSX,
                SystemID.FBNEO,
            )
        val any = GameSystem.all().filter { system -> system.systemCoreConfigs.any { it.rewind != null } }
        val every = GameSystem.all().filter { system -> system.systemCoreConfigs.all { it.rewind != null } }
        assertEquals(expected, any.map { it.id }.toSet())
        assertEquals(expected, every.map { it.id }.toSet())
    }

    @Test
    fun `rewind needs save states`() {
        val configs = GameSystem.all().flatMap { it.systemCoreConfigs }.filter { it.rewind != null }
        assertTrue(configs.all { it.statesSupported })
    }
}
