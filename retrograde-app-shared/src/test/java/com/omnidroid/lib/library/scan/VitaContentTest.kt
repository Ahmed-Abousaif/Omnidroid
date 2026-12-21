package com.omnidroid.lib.library.scan

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class VitaContentTest {
    private fun sfo(
        titleId: String = "PCSE00000",
        category: String = "gd",
    ): ByteArray {
        val fields = listOf("TITLE_ID" to titleId, "TITLE" to "Test Vita Game", "CATEGORY" to category)
        val keys = fields.joinToString("") { it.first + '\u0000' }.toByteArray()
        val data = fields.joinToString("") { it.second + '\u0000' }.toByteArray()
        val keyStart = 20 + fields.size * 16
        val dataStart = keyStart + keys.size
        val bytes = ByteBuffer.allocate(dataStart + data.size).order(ByteOrder.LITTLE_ENDIAN)
        bytes
            .put(byteArrayOf(0, 0x50, 0x53, 0x46))
            .putInt(0x101)
            .putInt(keyStart)
            .putInt(dataStart)
            .putInt(fields.size)
        var keyOffset = 0
        var dataOffset = 0
        fields.forEach { (key, value) ->
            bytes
                .putShort(
                    keyOffset.toShort(),
                ).putShort(0x204)
                .putInt(value.length + 1)
                .putInt(value.length + 1)
                .putInt(dataOffset)
            keyOffset += key.length + 1
            dataOffset += value.length + 1
        }
        bytes.put(keys).put(data)
        return bytes.array()
    }

    private fun zip(vararg entries: Pair<String, ByteArray>): ByteArray {
        val output = ByteArrayOutputStream()
        ZipOutputStream(output).use { zip ->
            entries.forEach { (name, data) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(data)
                zip.closeEntry()
            }
        }
        return output.toByteArray()
    }

    @Test fun parsesApplicationsAndRejectsPatches() {
        val game = VitaContent.parse(sfo())!!
        assertEquals("PCSE00000", game.titleId)
        assertEquals("Test Vita Game", game.title)
        assertTrue(game.playable)
        assertFalse(VitaContent.parse(sfo(category = "gp"))!!.playable)
    }

    @Test fun readsVpkAtArchiveRoot() {
        val archive = zip("eboot.bin" to byteArrayOf(0), "sce_sys/param.sfo" to sfo())
        assertEquals("PCSE00000", VitaContent.fromArchive(archive.inputStream())!!.titleId)
    }

    @Test fun removesTrademarkSignsFromTitles() {
        assertEquals("Rayman Legends", VitaContent.cleanTitle("Rayman® Legends"))
        assertEquals("Game", VitaContent.cleanTitle("Game™ "))
    }

    @Test fun readsDumpInsideOneFolderAndIgnoresNestedContent() {
        val archive =
            zip(
                "PCSB00001/patch/PCSB00001/sce_sys/param.sfo" to sfo("PCSB00002", "gp"),
                "PCSB00001/sce_sys/param.sfo" to sfo("PCSB00001"),
            )
        assertEquals("PCSB00001", VitaContent.fromArchive(archive.inputStream())!!.titleId)
    }

    @Test fun readsNoNpDrmLayout() {
        val archive =
            zip(
                "app/PCSE00277/sce_sys/package/work.bin" to byteArrayOf(0),
                "app/PCSE00277/sce_sys/param.sfo" to sfo("PCSE00277"),
            )
        assertEquals("PCSE00277", VitaContent.fromArchive(archive.inputStream())!!.titleId)
    }

    @Test fun rejectsArchivesWithoutDescriptor() {
        assertNull(VitaContent.fromArchive(zip("readme.txt" to byteArrayOf(1)).inputStream()))
    }

    @Test fun recognizesDescriptorPaths() {
        assertTrue(VitaContent.isDescriptorPath("/storage/Vita/GAME/sce_sys/param.sfo"))
        assertTrue(VitaContent.isDescriptorPath("C:\\Vita\\GAME\\SCE_SYS\\PARAM.SFO"))
        assertFalse(VitaContent.isDescriptorPath("/PS3/GAME/PS3_GAME/PARAM.SFO"))
    }
}
