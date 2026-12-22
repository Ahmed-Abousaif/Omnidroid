package com.omnidroid.lib.library.scan

import com.omnidroid.lib.library.SystemID
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CiaContentTest {
    private fun input(
        name: String,
        bytes: ByteArray,
    ) = ScanInput(name, bytes.size.toLong(), "/roms/$name", { ByteArraySource(bytes) })

    @Test
    fun gameCiaIsReadWithItsContentOffsets() {
        val bytes = CiaFixtures.game()
        val info = CiaContent.read(ByteArraySource(bytes))!!

        assertEquals(CiaFixtures.GAME_ID, info.titleId)
        assertEquals("0004000000055D00", info.titleIdHex)
        assertEquals(CiaContent.Kind.GAME, info.kind)
        assertFalse(info.encrypted)
        assertEquals("CTR-P-EKJE", info.productCode)
        assertEquals(2, info.chunks.size)

        val main = info.mainContent!!
        assertEquals(0x2A, main.id)
        // Header 0x2020 and certificates 0xA00, then the ticket (0x350) and TMD (0xB64), each rounded up to 0x40.
        assertEquals(0x2040L + 0xA00 + 0x380 + 0xB80, main.offset)
        val ncch = bytes.copyOfRange(main.offset!!.toInt(), (main.offset!! + main.size).toInt())
        assertArrayEquals(CiaFixtures.ncch(), ncch)
        assertEquals(main.offset!! + main.size, info.chunks[1].offset)
    }

    @Test
    fun missingContentsTakeNoSpace() {
        val info = CiaContent.read(ByteArraySource(CiaFixtures.dlc()))!!
        assertEquals(CiaContent.Kind.DLC, info.kind)
        val (first, second, third, fourth) = info.chunks
        assertEquals(first.offset!! + 0x200, second.offset)
        assertNull(third.offset)
        assertEquals(second.offset!! + 0x300, fourth.offset)
        assertTrue(second.isOptional)
        assertNull(info.productCode)
    }

    @Test
    fun updateAndDlcAreRecognisedByTheirTitleId() {
        assertEquals(CiaContent.Kind.UPDATE, CiaContent.read(ByteArraySource(CiaFixtures.update()))!!.kind)
        assertEquals(2080, CiaContent.read(ByteArraySource(CiaFixtures.update()))!!.titleVersion)
        assertEquals(CiaContent.Kind.GAME, CiaContent.kindOf(0x0004000200055D00L))
        assertEquals(CiaContent.Kind.OTHER, CiaContent.kindOf(0x0004001000021000L))
    }

    @Test
    fun encryptedContentIsFlagged() {
        val titleKey = CiaContent.read(ByteArraySource(CiaFixtures.game(encrypted = true)))!!
        assertTrue(titleKey.encrypted)
        assertNull(titleKey.productCode)

        val ncch = CiaContent.read(ByteArraySource(CiaFixtures.game(ncchEncrypted = true)))!!
        assertTrue(ncch.encrypted)
    }

    @Test
    fun otherFilesAreNotCias() {
        assertNull(CiaContent.read(ByteArraySource(ByteArray(0x4000))))
        assertNull(CiaContent.read(ByteArraySource(CiaFixtures.game().copyOf(0x2100))))
        assertNull(
            CiaContent.read(
                ByteArraySource(
                    CiaFixtures.cia(
                        CiaFixtures.GAME_ID,
                        listOf(CiaFixtures.Content(1, 0, CiaFixtures.ncch())),
                        truncateBy = 16,
                    ),
                ),
            ),
        )
    }

    @Test
    fun titleIdIsReadFromEveryGameFormat() {
        assertEquals(CiaFixtures.GAME_ID, CiaContent.titleIdOf("Game.cia", ByteArraySource(CiaFixtures.game())))
        assertEquals(CiaFixtures.GAME_ID, CiaContent.titleIdOf("Game.cxi", ByteArraySource(CiaFixtures.ncch())))
        val cci = ByteArray(0x200)
        "NCSD".toByteArray().copyInto(cci, 0x100)
        java.nio.ByteBuffer
            .wrap(cci)
            .order(java.nio.ByteOrder.LITTLE_ENDIAN)
            .putLong(0x108, CiaFixtures.GAME_ID)
        assertEquals(CiaFixtures.GAME_ID, CiaContent.titleIdOf("Game.3ds", ByteArraySource(cci)))
        assertNull(CiaContent.titleIdOf("Homebrew.3dsx", ByteArraySource(ByteArray(0x200))))
    }

    @Test
    fun bootNameKeepsTheGameName() {
        assertEquals("Pokemon Y.cxi", CiaContent.bootName("/virtual/file/path/Pokemon Y.cia"))
        assertEquals("game.cxi", CiaContent.bootName("game"))
    }

    @Test
    fun gameCiaJoinsTheLibraryUnderItsProductCode() {
        val result = DetectionRules.identify(input("Game.cia", CiaFixtures.game()))
        assertEquals(
            Detection.Ready(SystemID.NINTENDO_3DS, MetadataKey(MetadataKeyType.SERIAL, "CTR-P-EKJE")),
            result,
        )
    }

    @Test
    fun updatesAndDlcStayOutOfTheLibrary() {
        val update = DetectionRules.identify(input("Update.cia", CiaFixtures.update())) as Detection.Rejected
        assertTrue(update.reason.startsWith(DetectionRules.CIA_UPDATE_REASON))
        assertTrue(update.reason.contains("0004000E00055D00"))

        val dlc = DetectionRules.identify(input("DLC.cia", CiaFixtures.dlc())) as Detection.Rejected
        assertTrue(dlc.reason.startsWith(DetectionRules.CIA_DLC_REASON))
    }

    @Test
    fun encryptedGamesAreRejectedWithAClearReason() {
        val result = DetectionRules.identify(input("Game.cia", CiaFixtures.game(encrypted = true)))
        assertEquals(Detection.Rejected(DetectionRules.CIA_ENCRYPTED_REASON), result)
    }

    @Test
    fun zippedCiaIsFoundInsideTheArchive() {
        val zip = java.io.ByteArrayOutputStream()
        java.util.zip.ZipOutputStream(zip).use {
            it.putNextEntry(java.util.zip.ZipEntry("Game.cia"))
            it.write(CiaFixtures.game())
            it.closeEntry()
        }
        val result = DetectionRules.identify(input("Game.zip", zip.toByteArray())) as Detection.Ready
        assertEquals(SystemID.NINTENDO_3DS, result.system)
        assertEquals("Game.cia", result.archiveEntry)
    }
}
