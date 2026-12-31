package com.omnidroid.chd

import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.util.zip.Deflater

/** Writes small version 5 CHDs with zlib hunks, laid out as chdman does. */
internal object TestChd {
    const val UNIT = 2048
    const val UNITS = 4
    const val HUNK = UNIT * UNITS
    private const val HEADER = 124
    private const val ZLIB = 0x7A6C6962
    private val otherCodecs = intArrayOf(0x6C7A6D61, 0x68756666, 0x666C6163)

    sealed interface Entry

    class Data(
        val bytes: ByteArray,
    ) : Entry

    /** The same as an earlier hunk of this file. */
    class Self(
        val hunk: Int,
    ) : Entry

    /** A hunk's worth of the parent, from a unit on. */
    class Parent(
        val unit: Int,
    ) : Entry

    /** Returns the decoded hunks. The zlib codec takes [codecSlot] in the header, after others. */
    fun write(
        file: File,
        entries: List<Entry>,
        sha1: Int,
        parentSha1: Int = 0,
        parent: List<ByteArray> = emptyList(),
        codecSlot: Int = 0,
    ): List<ByteArray> {
        val decoded = mutableListOf<ByteArray>()
        val body = ByteArrayOutputStream()
        val map = ByteBuffer.allocate(entries.size * 12)
        val parentBytes = ByteArrayOutputStream().apply { parent.forEach(::write) }.toByteArray()
        for (entry in entries) {
            when (entry) {
                is Data -> {
                    val packed = deflate(entry.bytes)
                    val stored = if (packed.size < HUNK) packed else entry.bytes
                    val type = if (stored === packed) codecSlot else 4
                    putEntry(map, type, stored.size, HEADER + body.size(), crc16(entry.bytes))
                    body.write(stored)
                    decoded += entry.bytes
                }
                is Self -> {
                    putEntry(map, 5, 0, entry.hunk, 0)
                    decoded += decoded[entry.hunk]
                }
                is Parent -> {
                    putEntry(map, 6, 0, entry.unit, 0)
                    decoded += parentBytes.copyOfRange(entry.unit * UNIT, entry.unit * UNIT + HUNK)
                }
            }
        }
        val metadataOffset = HEADER + body.size()
        val track = "TRACK:1 TYPE:MODE1 SUBTYPE:NONE FRAMES:${entries.size * UNITS}\u0000".toByteArray()
        val metadata = ByteBuffer.allocate(16 + track.size)
        metadata
            .put("CHTR".toByteArray())
            .putInt((1 shl 24) or track.size)
            .putLong(0L)
            .put(track)
        body.write(metadata.array())
        val mapOffset = HEADER + body.size()
        body.write(packMap(map.array(), entries.size))

        val header = ByteBuffer.allocate(HEADER)
        header.put("MComprHD".toByteArray()).putInt(HEADER).putInt(5)
        repeat(4) { slot ->
            header.putInt(
                if (slot == codecSlot) {
                    ZLIB
                } else if (slot < codecSlot) {
                    otherCodecs[slot]
                } else {
                    0
                },
            )
        }
        header.putLong(entries.size.toLong() * HUNK).putLong(mapOffset.toLong()).putLong(metadataOffset.toLong())
        header.putInt(HUNK).putInt(UNIT)
        header.put(ByteArray(20)).put(ByteArray(20) { sha1.toByte() }).put(ByteArray(20) { parentSha1.toByte() })
        file.writeBytes(header.array() + body.toByteArray())
        return decoded
    }

    private fun putEntry(
        map: ByteBuffer,
        type: Int,
        length: Int,
        offset: Int,
        crc: Int,
    ) {
        map
            .putInt((type shl 24) or length)
            .putShort(0)
            .putInt(offset)
            .putShort(crc.toShort())
    }

    private fun packMap(
        map: ByteArray,
        hunks: Int,
    ): ByteArray {
        val bits = StringBuilder()

        fun put(
            value: Int,
            count: Int,
        ) = bits.append(Integer.toBinaryString(value).padStart(count, '0'))
        repeat(16) { put(4, 4) }
        repeat(hunks) { put(map[it * 12].toInt(), 4) }
        val entries = ByteBuffer.wrap(map)
        repeat(hunks) { hunk ->
            val type = map[hunk * 12].toInt()
            val length = entries.getInt(hunk * 12) and 0xFFFFFF
            val offset = entries.getInt(hunk * 12 + 6)
            when (type) {
                5, 6 -> put(offset, 20)
                else -> {
                    if (type < 4) put(length, 20)
                    put(entries.getShort(hunk * 12 + 10).toInt() and 0xFFFF, 16)
                }
            }
        }
        val packed = bits.chunked(8).map { it.padEnd(8, '0').toInt(2).toByte() }.toByteArray()
        val header = ByteBuffer.allocate(16)
        header
            .putInt(packed.size)
            .putShort(0)
            .putInt(HEADER)
            .putShort(crc16(map).toShort())
        header.put(20).put(20).put(20)
        return header.array() + packed
    }

    private fun deflate(data: ByteArray): ByteArray {
        val deflater = Deflater(9, true)
        deflater.setInput(data)
        deflater.finish()
        val out = ByteArray(data.size * 2)
        val size = deflater.deflate(out)
        deflater.end()
        return out.copyOf(size)
    }

    private fun crc16(data: ByteArray): Int {
        var crc = 0xFFFF
        for (byte in data) {
            crc = crc xor ((byte.toInt() and 0xFF) shl 8)
            repeat(8) { crc = if (crc and 0x8000 != 0) (crc shl 1) xor 0x1021 else crc shl 1 }
            crc = crc and 0xFFFF
        }
        return crc
    }
}
