package com.omnidroid.lib.library.scan

import com.omnidroid.lib.launch.SystemDetector
import com.omnidroid.lib.library.SystemID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream

class CdiDetectionTest {
    private fun image(
        stride: Int = 2048,
        offset: Int = 0,
        signature: String = "CD-I ",
        system: String = "CD-RTOS",
    ): ByteArray {
        val bytes = ByteArray(20 * stride)
        val pvd = 16 * stride + offset
        bytes[pvd] = 1
        signature.toByteArray().copyInto(bytes, pvd + 1)
        bytes[pvd + 6] = 1
        system.toByteArray().copyInto(bytes, pvd + 8)
        return bytes
    }

    @Test
    fun greenBookAndIsoDescriptorsWorkAcrossRawAndCookedLayouts() {
        listOf(2048 to 0, 2352 to 24, 2336 to 8, 2448 to 24).forEach { (stride, offset) ->
            val bytes = image(stride, offset)
            listOf("game.bin", "game.iso").forEach { name ->
                val hit =
                    DetectionRules.identify(
                        ScanInput(name, bytes.size.toLong(), null, { ByteArraySource(bytes) }),
                    )
                assertEquals("$name/$stride", SystemID.CDI, (hit as Detection.Ready).system)
                assertEquals(
                    SystemID.CDI,
                    SystemDetector
                        .detectSystem(name.substringAfterLast('.'), openStream = {
                            ByteArrayInputStream(bytes)
                        })
                        ?.id,
                )
            }
        }
        val bytes = image(signature = "CD001")
        assertEquals(
            SystemID.CDI,
            DiscIdentifier.identify(DiscImages.userSectors(ByteArraySource(bytes), SectorLayout(2048, 0)))?.system,
        )
    }

    @Test
    fun cueAndChdUseTheirDataTrackWithoutAConsoleFolder() {
        val bytes = image(2352, 24)
        val cue = "FILE \"game.bin\" BINARY\n  TRACK 01 MODE2/2352\n    INDEX 01 00:00:00\n".toByteArray()
        val input =
            ScanInput(
                "game.cue",
                cue.size.toLong(),
                null,
                { ByteArraySource(cue) },
                openNamed = { ByteArraySource(bytes) },
            )
        assertEquals(SystemID.CDI, (DetectionRules.identify(input) as Detection.Ready).system)
        val header = ByteArray(124)
        "MComprHD".toByteArray().copyInto(header)
        header[11] = 124
        header[15] = 5
        header[58] = 0x10
        val chd =
            ScanInput(
                "game.chd",
                header.size.toLong(),
                null,
                { ByteArraySource(header) },
                openChd =
                    ChdOpener {
                        object : ChdSectors {
                            override val dreamcast = false

                            override fun readUserSector(lba: Int): ByteArray? =
                                image().copyOfRange(
                                    lba * 2048,
                                    (lba + 1) * 2048,
                                )

                            override fun close() = Unit
                        }
                    },
            )
        assertEquals(SystemID.CDI, (DetectionRules.identify(chd) as Detection.Ready).system)
    }

    @Test
    fun dreamcastAndOtherDiscsKeepTheirExistingDetection() {
        assertEquals(SystemID.DREAMCAST, SystemDetector.detectSystem("cdi")?.id)
        assertEquals(SystemID.CDI, SystemDetector.detectSystem("chd", "Philips CD-i")?.id)
        assertEquals(SystemID.CDI, FolderHints.system("roms/Philips CD-i/game.chd"))
        val plain = image(signature = "CD001", system = "OTHER")
        assertFalse(
            DetectionRules.identify(
                ScanInput("other.iso", plain.size.toLong(), null, {
                    ByteArraySource(plain)
                }),
            ) is Detection.Ready,
        )
        val psx = image(signature = "CD001", system = "PLAYSTATION")
        assertEquals(
            SystemID.PSX,
            (
                DetectionRules.identify(
                    ScanInput("psx.iso", psx.size.toLong(), null, {
                        ByteArraySource(psx)
                    }),
                ) as Detection.Ready
            ).system,
        )
        assertTrue(
            DetectionRules.identify(
                ScanInput("short.iso", 12, null, {
                    ByteArraySource(ByteArray(12))
                }),
            ) is Detection.Rejected,
        )
    }
}
