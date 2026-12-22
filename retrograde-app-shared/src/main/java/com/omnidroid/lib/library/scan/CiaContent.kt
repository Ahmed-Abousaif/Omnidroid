package com.omnidroid.lib.library.scan

/**
 * Reads Nintendo 3DS CIA files (CTR Importable Archives) without decryption keys.
 *
 * A CIA is a 0x2020-byte header followed by a certificate chain, a ticket, a title metadata (TMD)
 * block, the contents and an optional meta block, each section starting on a 64-byte boundary.
 * The TMD lists every content (id, index, type, size); the header's bitmap says which of them are
 * in this file, and those follow one another in TMD order. Content 0 of a game is an NCCH (CXI),
 * which the emulators boot directly.
 *
 * The title ID says what the CIA holds: games are `00040000`, demos `00040002`, updates
 * `0004000E` and DLC `0004008C`, all sharing the game's low 32 bits.
 */
object CiaContent {
    enum class Kind {
        GAME,
        UPDATE,
        DLC,

        /** System titles, DSiWare and anything else a 3DS core cannot boot as a game. */
        OTHER,
    }

    data class Chunk(
        val id: Long,
        val index: Int,
        val type: Int,
        val size: Long,
        /** Where the content starts in the CIA; null when the CIA does not carry it. */
        val offset: Long?,
    ) {
        val isEncrypted: Boolean get() = type and TYPE_ENCRYPTED != 0
        val isOptional: Boolean get() = type and TYPE_OPTIONAL != 0
    }

    data class Info(
        val titleId: Long,
        val titleVersion: Int,
        val chunks: List<Chunk>,
        val ticketOffset: Long,
        val ticketSize: Long,
        val tmdOffset: Long,
        val tmdSize: Long,
        /** True when a content is encrypted with the title key, or the game's NCCH is encrypted. */
        val encrypted: Boolean,
        /** The NCCH product code of content 0, such as `CTR-P-AXXE`; null when it cannot be read. */
        val productCode: String?,
    ) {
        val kind: Kind get() = kindOf(titleId)

        /** Content 0, the bootable NCCH of a game; null when the CIA does not carry it. */
        val mainContent: Chunk? get() = chunks.firstOrNull { it.index == 0 && it.offset != null }

        val titleIdHex: String get() = hex(titleId)
    }

    const val HEADER_SIZE = 0x2020L
    private const val ALIGNMENT = 0x40L
    private const val CONTENT_BITMAP_OFFSET = 0x20L
    private const val CONTENT_BITMAP_SIZE = 0x2000
    private const val TMD_BODY_SIZE = 0x9C4L
    private const val CHUNK_SIZE = 0x30L
    private const val MAX_SECTION_SIZE = 16L * 1024 * 1024

    const val TYPE_ENCRYPTED = 0x0001
    const val TYPE_OPTIONAL = 0x4000

    const val HIGH_GAME = 0x00040000L
    const val HIGH_DEMO = 0x00040002L
    const val HIGH_UPDATE = 0x0004000EL
    const val HIGH_DLC = 0x0004008CL

    private const val NCCH_MAGIC_OFFSET = 0x100L
    private const val NCCH_PROGRAM_ID_OFFSET = 0x118L
    private const val NCCH_PRODUCT_CODE_OFFSET = 0x150L
    private const val NCCH_FLAGS7_OFFSET = 0x18FL
    private const val NCCH_NO_CRYPTO = 0x04

    fun kindOf(titleId: Long): Kind =
        when (titleId ushr 32) {
            HIGH_GAME, HIGH_DEMO -> Kind.GAME
            HIGH_UPDATE -> Kind.UPDATE
            HIGH_DLC -> Kind.DLC
            else -> Kind.OTHER
        }

    fun hex(titleId: Long): String = "%016X".format(titleId)

    /** Reads [source] as a CIA; null when it is not one. */
    fun read(source: RandomAccessBytes): Info? {
        val headerSize = source.u32le(0)
        if (headerSize != HEADER_SIZE) return null
        val certSize = source.u32le(0x08)
        val ticketSize = source.u32le(0x0C)
        val tmdSize = source.u32le(0x10)
        val contentSize = source.u64le(0x18)
        if (listOf(certSize, ticketSize, tmdSize).any { it !in 0..MAX_SECTION_SIZE }) return null
        if (tmdSize < TMD_BODY_SIZE || contentSize < 0) return null

        val certOffset = alignUp(HEADER_SIZE)
        val ticketOffset = alignUp(certOffset + certSize)
        val tmdOffset = alignUp(ticketOffset + ticketSize)
        val contentStart = alignUp(tmdOffset + tmdSize)

        val bodyStart = tmdOffset + (signatureBlockSize(source.u32be(tmdOffset)) ?: return null)
        val titleId = source.u64be(bodyStart + 0x4C)
        val titleVersion = source.u16be(bodyStart + 0x9C)
        val contentCount = source.u16be(bodyStart + 0x9E)
        if (titleId == null || titleVersion < 0 || contentCount <= 0) return null
        val chunkTable = bodyStart + TMD_BODY_SIZE
        if (chunkTable + contentCount * CHUNK_SIZE > tmdOffset + tmdSize) return null

        val bitmap = source.read(CONTENT_BITMAP_OFFSET, CONTENT_BITMAP_SIZE)
        if (bitmap.size < CONTENT_BITMAP_SIZE) return null
        val table = source.read(chunkTable, (contentCount * CHUNK_SIZE).toInt())
        if (table.size.toLong() != contentCount * CHUNK_SIZE) return null

        var next = contentStart
        val chunks =
            (0 until contentCount).map { position ->
                val base = (position * CHUNK_SIZE).toInt()
                val index = table.u16be(base + 4)
                val size = table.u64be(base + 8)
                val present = isPresent(bitmap, index)
                val offset = if (present) next else null
                if (present) next += size
                Chunk(table.u32be(base), index, table.u16be(base + 6), size, offset)
            }
        if (chunks.any { it.size < 0 }) return null
        // A truncated download cannot be booted or installed.
        if (next > source.size) return null

        val titleKeyEncrypted = chunks.any { it.offset != null && it.isEncrypted }
        val main = chunks.firstOrNull { it.index == 0 && it.offset != null }
        val ncch = main?.offset?.takeIf { !titleKeyEncrypted && kindOf(titleId) == Kind.GAME }
        val ncchEncrypted = ncch != null && isEncryptedNcch(source, ncch)
        val productCode =
            ncch
                ?.takeIf { source.read(it + NCCH_MAGIC_OFFSET, 4).startsWithAscii("NCCH") }
                ?.let { source.ascii(it + NCCH_PRODUCT_CODE_OFFSET, 16) }
                ?.trim()
                ?.uppercase()
                ?.ifBlank { null }

        return Info(
            titleId = titleId,
            titleVersion = titleVersion,
            chunks = chunks,
            ticketOffset = ticketOffset,
            ticketSize = ticketSize,
            tmdOffset = tmdOffset,
            tmdSize = tmdSize,
            encrypted = titleKeyEncrypted || ncchEncrypted,
            productCode = productCode,
        )
    }

    /**
     * The title ID of any 3DS game file: a CIA's TMD, a cartridge image's (CCI) media ID, or an
     * NCCH's (CXI) program ID. Null for homebrew (3DSX, ELF) and unreadable files.
     */
    fun titleIdOf(
        fileName: String,
        source: RandomAccessBytes,
    ): Long? {
        val extension = fileName.substringAfterLast('.', "").lowercase()
        if (extension == "cia") return read(source)?.titleId
        val magic = source.read(NCCH_MAGIC_OFFSET, 4)
        return when {
            magic.startsWithAscii("NCSD") -> source.u64le(0x108).takeIf { it > 0 }
            magic.startsWithAscii("NCCH") -> source.u64le(NCCH_PROGRAM_ID_OFFSET).takeIf { it > 0 }
            else -> null
        }
    }

    /** The name under which content 0 is handed to the emulator, which does not open `.cia` files. */
    fun bootName(ciaName: String): String {
        val simple = ciaName.replace('\\', '/').substringAfterLast('/')
        return simple.substringBeforeLast('.', simple) + ".cxi"
    }

    private fun isEncryptedNcch(
        source: RandomAccessBytes,
        offset: Long,
    ): Boolean {
        if (!source.read(offset + NCCH_MAGIC_OFFSET, 4).startsWithAscii("NCCH")) return false
        val flags = source.u8(offset + NCCH_FLAGS7_OFFSET)
        return flags >= 0 && flags and NCCH_NO_CRYPTO == 0
    }

    private fun isPresent(
        bitmap: ByteArray,
        index: Int,
    ): Boolean {
        val byte = index ushr 3
        if (byte >= bitmap.size) return false
        return bitmap[byte].toInt() and (0x80 ushr (index and 7)) != 0
    }

    /** Size of a signature block, including its type and the padding before the body. */
    internal fun signatureBlockSize(type: Long): Long? {
        val signature =
            when (type) {
                0x10000L, 0x10003L -> 0x200L
                0x10001L, 0x10004L -> 0x100L
                0x10002L, 0x10005L -> 0x3CL
                else -> return null
            }
        return alignUp(signature + 4)
    }

    private fun alignUp(value: Long): Long = (value + ALIGNMENT - 1) / ALIGNMENT * ALIGNMENT

    private fun RandomAccessBytes.u16be(offset: Long): Int {
        val bytes = read(offset, 2)
        if (bytes.size < 2) return -1
        return bytes.u16be(0)
    }

    private fun RandomAccessBytes.u64be(offset: Long): Long? {
        val bytes = read(offset, 8)
        if (bytes.size < 8) return null
        return bytes.u64be(0)
    }

    private fun ByteArray.u16be(offset: Int): Int =
        ((this[offset].toInt() and 0xFF) shl 8) or (this[offset + 1].toInt() and 0xFF)

    private fun ByteArray.u32be(offset: Int): Long = ((u16be(offset).toLong()) shl 16) or u16be(offset + 2).toLong()

    private fun ByteArray.u64be(offset: Int): Long = (u32be(offset) shl 32) or u32be(offset + 4)
}
