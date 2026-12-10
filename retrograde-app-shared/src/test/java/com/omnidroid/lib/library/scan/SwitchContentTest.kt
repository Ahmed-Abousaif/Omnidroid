package com.omnidroid.lib.library.scan

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class SwitchContentTest {
    @Test
    fun ticketNamesGiveTheContentType() {
        val update =
            classifyNsp("game.nsp", "0100A6301214E8000000000000000004.tik", "0100A6301214E8000000000000000004.cert")
        assertEquals(SwitchContent.Kind.UPDATE, update.kind)
        assertEquals("0100A6301214E800", update.titleId)
        assertEquals("0100A6301214E000", update.baseTitleId)

        val dlc = classifyNsp("game.nsp", "0100A6301214F0010000000000000004.tik")
        assertEquals(SwitchContent.Kind.DLC, dlc.kind)
        assertEquals("0100A6301214E000", dlc.baseTitleId)

        val base = classifyNsp("game.nsp", "0100A6301214E0000000000000000004.tik")
        assertEquals(SwitchContent.Kind.BASE, base.kind)
        assertEquals("0100A6301214E000", base.titleId)
    }

    @Test
    fun compressedNszIsReadLikeAnNsp() {
        val info =
            SwitchContent.classify("Nine Sols Update.nsz") {
                ByteArraySource(
                    SwitchContentTest.pfs0(
                        listOf(
                            "0100A6301214E8000000000000000004.tik" to ByteArray(4),
                            "abcdef.ncz" to ByteArray(4),
                        ),
                    ),
                )
            }
        assertEquals(SwitchContent.Kind.UPDATE, info.kind)
        assertEquals("0100A6301214E000", info.baseTitleId)
        assertEquals(true, SwitchContent.isCandidate("game.NSZ"))
    }

    @Test
    fun bundleWithTheApplicationIsABaseGame() {
        val info =
            classifyNsp(
                "bundle.nsp",
                "0100A6301214E8000000000000000004.tik",
                "0100A6301214E0000000000000000004.tik",
            )
        assertEquals(SwitchContent.Kind.BASE, info.kind)
        assertEquals("0100A6301214E000", info.titleId)
    }

    @Test
    fun metaXmlOverridesTickets() {
        val xml =
            "<ContentMeta><Type>AddOnContent</Type><Id>0x0100a6301214f002</Id><Version>65536</Version></ContentMeta>"
        val info =
            SwitchContent.classify("dlc.nsp") {
                ByteArraySource(pfs0(listOf("abc.cnmt.xml" to xml.toByteArray())))
            }
        assertEquals(SwitchContent.Kind.DLC, info.kind)
        assertEquals("0100A6301214F002", info.titleId)
        assertEquals("0100A6301214E000", info.baseTitleId)
        assertEquals(65536L, info.version)
    }

    @Test
    fun fileNameTagsCoverUnreadableAndTicketlessFiles() {
        val info = SwitchContent.classify("Monster Boy [0100B4A00A0D6800][v196608].nsp") { null }
        assertEquals(SwitchContent.Kind.UPDATE, info.kind)
        assertEquals("0100B4A00A0D6000", info.baseTitleId)
        assertEquals(196608L, info.version)

        val cartridge = SwitchContent.classify("Game [0100B4A00A0D6000].xci") { null }
        assertEquals(SwitchContent.Kind.BASE, cartridge.kind)
        assertEquals("0100B4A00A0D6000", cartridge.titleId)
    }

    @Test
    fun unknownFilesStayBaseGames() {
        val info = SwitchContent.classify("mystery.nsp") { ByteArraySource(ByteArray(64)) }
        assertEquals(SwitchContent.Kind.BASE, info.kind)
        assertNull(info.titleId)
    }

    @Test
    fun edenProgramIdsConvertToHex() {
        assertEquals("0100A6301214E000", SwitchContent.hexFromDecimal(0x0100A6301214E000L.toString()))
        assertNull(SwitchContent.hexFromDecimal("0"))
    }

    private fun classifyNsp(
        fileName: String,
        vararg names: String,
    ) = SwitchContent.classify(fileName) { ByteArraySource(pfs0(names.map { it to ByteArray(4) })) }

    companion object {
        fun pfs0(files: List<Pair<String, ByteArray>>): ByteArray {
            val strings = files.flatMap { (name, _) -> name.toByteArray().toList() + 0 }.toByteArray()
            val stringTable = strings + ByteArray((4 - strings.size % 4) % 4)
            val data = files.fold(ByteArray(0)) { all, (_, bytes) -> all + bytes }
            val buffer =
                ByteBuffer
                    .allocate(16 + files.size * 24 + stringTable.size + data.size)
                    .order(ByteOrder.LITTLE_ENDIAN)
            buffer
                .put("PFS0".toByteArray())
                .putInt(files.size)
                .putInt(stringTable.size)
                .putInt(0)
            var dataOffset = 0L
            var nameOffset = 0
            files.forEach { (name, bytes) ->
                buffer
                    .putLong(dataOffset)
                    .putLong(bytes.size.toLong())
                    .putInt(nameOffset)
                    .putInt(0)
                dataOffset += bytes.size
                nameOffset += name.length + 1
            }
            buffer.put(stringTable).put(data)
            return buffer.array()
        }
    }
}
