package com.omnidroid.lib.library.scan

/**
 * Tells Switch base games apart from their updates and DLC without decryption keys.
 *
 * An NSP, and its compressed NSZ form, is a plain PFS0 container. Its ticket files are named after the rights ID, whose first
 * 16 hex digits are the title ID, and some dumps also carry a plaintext `.cnmt.xml`. The title ID
 * alone gives the content type: DLC sets bit 0x1000, updates end in 0x800. Scene file names usually
 * repeat the title ID in brackets, which covers dumps without tickets.
 */
object SwitchContent {
    enum class Kind(
        val code: Int,
    ) {
        BASE(0),
        UPDATE(1),
        DLC(2),
        ;

        companion object {
            fun fromCode(code: Int): Kind = entries.firstOrNull { it.code == code } ?: BASE
        }
    }

    data class Info(
        val kind: Kind,
        /** This file's own title ID, as 16 upper-case hex digits; null when unknown. */
        val titleId: String?,
        /** The base game's title ID; equals [titleId] for base games. */
        val baseTitleId: String?,
        val version: Long?,
    )

    private val CLASSIFIED_EXTENSIONS = setOf("nsp", "nsz", "xci")
    private const val MAX_ENTRIES = 4096
    private const val MAX_STRING_TABLE = 1 shl 20
    private const val MAX_XML = 64 * 1024
    private val TITLE_ID_TAG = Regex("""\[([0-9A-Fa-f]{16})]""")
    private val VERSION_TAG = Regex("""\[v(\d+)]""", RegexOption.IGNORE_CASE)
    private val RIGHTS_ID_TICKET = Regex("""^([0-9A-Fa-f]{16})[0-9A-Fa-f]{16}\.tik$""")

    fun isCandidate(fileName: String): Boolean =
        fileName.substringAfterLast('.', "").lowercase() in CLASSIFIED_EXTENSIONS

    fun classify(
        fileName: String,
        open: () -> RandomAccessBytes?,
    ): Info {
        val extension = fileName.substringAfterLast('.', "").lowercase()
        val nameIds = TITLE_ID_TAG.findAll(fileName).mapNotNull { parseHex(it.groupValues[1]) }.toList()
        val nameVersion =
            VERSION_TAG
                .find(fileName)
                ?.groupValues
                ?.get(1)
                ?.toLongOrNull()

        if (extension == "xci") {
            // Cartridge dumps are base games; their secure partition holds no tickets.
            val base = nameIds.firstOrNull()?.let(::baseOf)
            return Info(Kind.BASE, base?.let(::hex), base?.let(::hex), nameVersion)
        }

        val container = runCatching { open()?.use(::readNsp) }.getOrNull()
        val meta = container?.meta
        val candidates =
            when {
                meta != null -> listOf(meta.titleId)
                !container?.ticketIds.isNullOrEmpty() -> container!!.ticketIds
                else -> nameIds
            }
        val version = meta?.version ?: nameVersion

        // A bundle that carries the application itself launches as the base game.
        val application = candidates.firstOrNull { kindOf(it, meta?.kind) == Kind.BASE }
        if (application != null || candidates.isEmpty()) {
            val base = application?.let(::baseOf)
            return Info(Kind.BASE, base?.let(::hex), base?.let(::hex), version)
        }
        val titleId = candidates.first()
        return Info(kindOf(titleId, meta?.kind), hex(titleId), hex(baseOf(titleId)), version)
    }

    fun kindOf(
        titleId: Long,
        declared: Kind? = null,
    ): Kind =
        declared ?: when {
            titleId and 0x1000L != 0L -> Kind.DLC
            titleId and 0xFFFL == 0x800L -> Kind.UPDATE
            else -> Kind.BASE
        }

    fun baseOf(titleId: Long): Long =
        when (kindOf(titleId)) {
            Kind.DLC -> titleId and 0x1FFFL.inv()
            else -> titleId and 0xFFFL.inv()
        }

    fun hex(titleId: Long): String = "%016X".format(titleId)

    /** Converts Eden's decimal program ID string to [hex] form. */
    fun hexFromDecimal(programId: String): String? =
        programId
            .trim()
            .toULongOrNull()
            ?.takeIf { it != 0UL }
            ?.let { hex(it.toLong()) }

    private fun parseHex(text: String): Long? = text.toULongOrNull(16)?.toLong()

    private class Meta(
        val titleId: Long,
        val kind: Kind?,
        val version: Long?,
    )

    private class Container(
        val ticketIds: List<Long>,
        val meta: Meta?,
    )

    private fun readNsp(source: RandomAccessBytes): Container? {
        val header = source.read(0, 16)
        if (header.size < 16 || !header.startsWithAscii("PFS0")) return null
        val count = source.u32le(4)
        val stringTableSize = source.u32le(8)
        if (count !in 1..MAX_ENTRIES || stringTableSize !in 1..MAX_STRING_TABLE) return null
        val entriesSize = count.toInt() * 24
        val entries = source.read(16, entriesSize)
        val strings = source.read(16L + entriesSize, stringTableSize.toInt())
        if (entries.size < entriesSize || strings.size < stringTableSize) return null
        val dataStart = 16L + entriesSize + stringTableSize

        val tickets = mutableListOf<Long>()
        var meta: Meta? = null
        for (index in 0 until count.toInt()) {
            val base = index * 24
            val offset = entries.le(base, 8)
            val size = entries.le(base + 8, 8)
            val nameOffset = entries.le(base + 16, 4).toInt()
            if (nameOffset !in strings.indices) continue
            val name = strings.copyOfRange(nameOffset, strings.size).ascii()
            RIGHTS_ID_TICKET.find(name)?.let { match -> parseHex(match.groupValues[1])?.let(tickets::add) }
            if (meta == null && name.endsWith(".cnmt.xml", ignoreCase = true) && size in 1..MAX_XML) {
                meta = parseMetaXml(source.read(dataStart + offset, size.toInt()).toString(Charsets.UTF_8))
            }
        }
        return Container(tickets.distinct(), meta)
    }

    private fun parseMetaXml(xml: String): Meta? {
        fun tag(name: String) = Regex("<$name>\\s*([^<]+?)\\s*</$name>").find(xml)?.groupValues?.get(1)
        val id = tag("Id")?.removePrefix("0x")?.removePrefix("0X")?.let(::parseHex) ?: return null
        val kind =
            when (tag("Type")?.lowercase()) {
                "application" -> Kind.BASE
                "patch" -> Kind.UPDATE
                "addoncontent" -> Kind.DLC
                else -> null
            }
        return Meta(id, kind, tag("Version")?.toLongOrNull())
    }

    private fun ByteArray.le(
        offset: Int,
        width: Int,
    ): Long {
        var value = 0L
        for (index in 0 until width) {
            value = value or ((this[offset + index].toLong() and 0xFF) shl (8 * index))
        }
        return value
    }
}
