package com.omnidroid.lib.library.scan

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Builds small CIA files with the real layout, for tests. */
object CiaFixtures {
    data class Content(
        val id: Long,
        val index: Int,
        val data: ByteArray,
        val type: Int = 0,
        val present: Boolean = true,
    )

    const val GAME_ID = 0x0004000000055D00L
    const val UPDATE_ID = 0x0004000E00055D00L
    const val DLC_ID = 0x0004008C00055D00L

    fun ncch(
        productCode: String = "CTR-P-EKJE",
        programId: Long = GAME_ID,
        encrypted: Boolean = false,
        size: Int = 0x400,
    ): ByteArray {
        val data = ByteArray(size) { (it % 251).toByte() }
        ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN).apply {
            put(0x100, 'N'.code.toByte())
            put(0x101, 'C'.code.toByte())
            put(0x102, 'C'.code.toByte())
            put(0x103, 'H'.code.toByte())
            putLong(0x108, programId)
            putLong(0x118, programId)
        }
        val code = productCode.toByteArray(Charsets.US_ASCII)
        for (i in 0 until 16) data[0x150 + i] = if (i < code.size) code[i] else 0
        data[0x18F] = if (encrypted) 0 else 0x04
        return data
    }

    fun cia(
        titleId: Long,
        contents: List<Content>,
        version: Int = 0,
        ticketId: Long = 0x0123456789ABCDEFL,
        truncateBy: Int = 0,
    ): ByteArray {
        val cert = ByteArray(0xA00) { 0x11 }
        val ticket = ticket(titleId, ticketId)
        val tmd = tmd(titleId, version, contents)
        val presentData = contents.filter { it.present }
        val contentSize = presentData.sumOf { it.data.size.toLong() }

        val header = ByteBuffer.allocate(0x2020).order(ByteOrder.LITTLE_ENDIAN)
        header.putInt(0, 0x2020)
        header.putInt(0x08, cert.size)
        header.putInt(0x0C, ticket.size)
        header.putInt(0x10, tmd.size)
        header.putInt(0x14, 0)
        header.putLong(0x18, contentSize)
        val bitmap = header.array()
        contents.filter { it.present }.forEach {
            bitmap[0x20 + (it.index ushr 3)] =
                (bitmap[0x20 + (it.index ushr 3)].toInt() or (0x80 ushr (it.index and 7))).toByte()
        }

        val out = ByteArrayOutputStream()

        fun section(bytes: ByteArray) {
            out.write(bytes)
            while (out.size() % 0x40 != 0) out.write(0)
        }
        section(bitmap)
        section(cert)
        section(ticket)
        section(tmd)
        presentData.forEach { out.write(it.data) }
        val all = out.toByteArray()
        return all.copyOf(all.size - truncateBy)
    }

    /** RSA-2048 SHA-256 signature, then the ticket body. */
    fun ticket(
        titleId: Long,
        ticketId: Long,
    ): ByteArray {
        val body = 0x140
        val buffer = ByteBuffer.allocate(body + 0x210).order(ByteOrder.BIG_ENDIAN)
        buffer.putInt(0, 0x10004)
        buffer.putLong(body + 0x90, ticketId)
        buffer.putLong(body + 0x9C, titleId)
        return buffer.array()
    }

    /** RSA-2048 SHA-256 signature, the TMD body and its content chunks. */
    fun tmd(
        titleId: Long,
        version: Int,
        contents: List<Content>,
    ): ByteArray {
        val body = 0x140
        val chunks = body + 0x9C4
        val buffer = ByteBuffer.allocate(chunks + 0x30 * contents.size).order(ByteOrder.BIG_ENDIAN)
        buffer.putInt(0, 0x10004)
        buffer.putLong(body + 0x4C, titleId)
        buffer.putShort(body + 0x9C, version.toShort())
        buffer.putShort(body + 0x9E, contents.size.toShort())
        contents.forEachIndexed { position, content ->
            val base = chunks + 0x30 * position
            buffer.putInt(base, content.id.toInt())
            buffer.putShort(base + 4, content.index.toShort())
            buffer.putShort(base + 6, content.type.toShort())
            buffer.putLong(base + 8, content.data.size.toLong())
        }
        return buffer.array()
    }

    fun game(
        encrypted: Boolean = false,
        ncchEncrypted: Boolean = false,
    ): ByteArray =
        cia(
            GAME_ID,
            listOf(
                Content(0x0000002A, 0, ncch(encrypted = ncchEncrypted), type = if (encrypted) 1 else 0),
                Content(0x0000002B, 1, ByteArray(0x100) { 7 }),
            ),
        )

    fun update(version: Int = 2080): ByteArray =
        cia(
            UPDATE_ID,
            listOf(Content(0x00000010, 0, ncch(programId = UPDATE_ID, productCode = "CTR-U-EKJE"))),
            version = version,
        )

    fun dlc(): ByteArray =
        cia(
            DLC_ID,
            listOf(
                Content(0x00000000, 0, ByteArray(0x200) { 1 }),
                Content(0x00000001, 1, ByteArray(0x300) { 2 }, type = 0x4000),
                Content(0x00000002, 2, ByteArray(0x100) { 3 }, type = 0x4000, present = false),
                Content(0x00000003, 3, ByteArray(0x80) { 4 }, type = 0x4000),
            ),
        )
}
