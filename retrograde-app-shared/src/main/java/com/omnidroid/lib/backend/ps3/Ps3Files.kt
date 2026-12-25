package com.omnidroid.lib.backend.ps3

import java.io.File

/**
 * Where ARMSX3 looks for the PS3 files a user adds, and how Omnidroid checks them.
 *
 * Matches the pinned engine (modules/ps3/upstream/armsx3):
 * - A digital game's license is `dev_hdd0/home/<user>/exdata/<CONTENT_ID>.rap`, found by file name
 *   with a lowercase extension (`rpcs3::utils::get_rap_file_path`). The file holds a 16-byte key.
 * - An encrypted (Redump) ISO's key is `<ISO name>.dkey` or `<ISO name>.key`, next to the ISO or
 *   in `config/data/redump` (`iso_file_decryption::check_type`). Only the name is matched; other
 *   keys in that folder are never tried for an ISO file. The file holds 16 raw bytes, or the key as
 *   32 hexadecimal characters (`iso_file_decryption::get_key`).
 */
object Ps3Files {
    const val RAP_SIZE = 16
    const val RAP_EXTENSION = "rap"
    val DISC_KEY_EXTENSIONS = setOf("dkey", "key")

    /** Largest file read when checking a license or disc key; real ones are 16 to ~40 bytes. */
    const val MAX_KEY_FILE_SIZE = 4096

    /** e.g. `UP0001-NPUB30162_00-0000000000000001`: region+publisher, title ID, then a 16-char label. */
    private val contentIdPattern = Regex("[A-Z]{2}[0-9]{4}-[A-Z]{4}[0-9]{5}_[0-9]{2}-[A-Z0-9]{16}")

    fun root(filesDir: File) = File(filesDir, "ps3")

    fun licenseDir(filesDir: File) = File(root(filesDir), "config/dev_hdd0/home/00000001/exdata")

    fun discKeyDir(filesDir: File) = File(root(filesDir), "config/data/redump")

    fun installedGamesDir(filesDir: File) = File(root(filesDir), "config/dev_hdd0/game")

    fun firmwareInstalled(filesDir: File) = File(root(filesDir), "config/dev_flash/vsh/module/vsh.self").isFile

    /** Reads the version of the installed firmware, e.g. "4.91", from the file the engine reads too. */
    fun firmwareVersion(filesDir: File): String? {
        val file = File(root(filesDir), "config/dev_flash/vsh/etc/version.txt")
        if (!file.isFile || file.length() > MAX_KEY_FILE_SIZE) return null
        return parseFirmwareVersion(runCatching { file.readText() }.getOrNull() ?: return null)
    }

    fun parseFirmwareVersion(text: String): String? {
        val match = Regex("release:([0-9]{1,2})\\.([0-9]{2})").find(text) ?: return null
        return "${match.groupValues[1].toInt()}.${match.groupValues[2]}"
    }

    fun isContentId(value: String) = contentIdPattern.matches(value)

    /** Finds a content ID inside a file name such as `UP0001-NPUB30162_00-0000000000000001 (1).rap`. */
    fun findContentId(fileName: String): String? = contentIdPattern.find(fileName.uppercase())?.value

    sealed class Check {
        /** Save the bytes as [fileName]. [warning] is set when the file may not be found by the engine. */
        data class Valid(
            val fileName: String,
            val warning: Warning? = null,
        ) : Check()

        data class Invalid(
            val reason: Reason,
        ) : Check()
    }

    enum class Warning {
        /** The license's name has no content ID, so the engine can't match it to a game. */
        RAP_NAME_NOT_CONTENT_ID,
    }

    enum class Reason {
        RAP_SIZE,
        DISC_KEY_FORMAT,
        UNSUPPORTED_FILE,
    }

    enum class Kind {
        LICENSE,
        DISC_KEY,
    }

    fun kindOf(fileName: String): Kind? =
        when (fileName.substringAfterLast('.', "").lowercase()) {
            RAP_EXTENSION -> Kind.LICENSE
            in DISC_KEY_EXTENSIONS -> Kind.DISC_KEY
            else -> null
        }

    /** A license is a 16-byte key named after the content ID it unlocks. */
    fun checkLicense(
        fileName: String,
        bytes: ByteArray,
    ): Check {
        if (bytes.size != RAP_SIZE) return Check.Invalid(Reason.RAP_SIZE)
        val name = File(fileName).name
        val contentId = findContentId(name)
        return if (contentId != null) {
            Check.Valid("$contentId.$RAP_EXTENSION")
        } else {
            // Keep the user's name (with the lowercase extension the engine requires) and say why
            // the game won't find it.
            Check.Valid("${name.substringBeforeLast('.')}.$RAP_EXTENSION", Warning.RAP_NAME_NOT_CONTENT_ID)
        }
    }

    /**
     * A disc key is 16 raw bytes, or 32 hexadecimal characters optionally followed by whitespace.
     * [isoBaseName], when known, is the ISO file's name without extension: the engine only finds a
     * key whose name matches the ISO's, so the key is saved under that name.
     */
    fun checkDiscKey(
        fileName: String,
        bytes: ByteArray,
        isoBaseName: String? = null,
    ): Check {
        val binary = bytes.size == 16
        val hex =
            bytes.size >= 32 &&
                bytes.copyOfRange(0, 32).all { it.toInt().toChar().isHexDigitChar() } &&
                bytes.copyOfRange(32, bytes.size).all { it.toInt().toChar().isWhitespace() }
        if (!binary && !hex) return Check.Invalid(Reason.DISC_KEY_FORMAT)
        val base = isoBaseName?.takeIf { it.isNotBlank() } ?: File(fileName).name.substringBeforeLast('.')
        return Check.Valid("$base.${if (binary) "key" else "dkey"}")
    }

    private fun Char.isHexDigitChar() = this in '0'..'9' || this in 'a'..'f' || this in 'A'..'F'

    data class ImportedFile(
        val kind: Kind,
        val file: File,
    ) {
        val name: String get() = file.name
    }

    fun licenses(filesDir: File): List<ImportedFile> =
        licenseDir(filesDir)
            .listFiles()
            .orEmpty()
            .filter { it.isFile && it.name.endsWith(".$RAP_EXTENSION") }
            .sortedBy { it.name.lowercase() }
            .map { ImportedFile(Kind.LICENSE, it) }

    fun discKeys(filesDir: File): List<ImportedFile> =
        discKeyDir(filesDir)
            .listFiles()
            .orEmpty()
            .filter { it.isFile && kindOf(it.name) == Kind.DISC_KEY }
            .sortedBy { it.name.lowercase() }
            .map { ImportedFile(Kind.DISC_KEY, it) }

    fun hasLicense(
        filesDir: File,
        contentId: String,
    ) = File(licenseDir(filesDir), "$contentId.$RAP_EXTENSION").isFile

    fun discKeyFor(
        filesDir: File,
        isoBaseName: String,
    ): File? = DISC_KEY_EXTENSIONS.map { File(discKeyDir(filesDir), "$isoBaseName.$it") }.firstOrNull { it.isFile }

    /** Only deletes files inside the license or disc key folders. */
    fun remove(
        filesDir: File,
        imported: ImportedFile,
    ): Boolean {
        val folder = if (imported.kind == Kind.LICENSE) licenseDir(filesDir) else discKeyDir(filesDir)
        val file = imported.file.canonicalFile
        if (file.parentFile != folder.canonicalFile) return false
        return file.delete()
    }

    data class Npdrm(
        val contentId: String,
        val license: Int,
    ) {
        /** Network (1) and local (2) licenses need a RAP; free (3) ones don't. */
        val needsLicense: Boolean get() = license == 1 || license == 2
    }

    /**
     * Reads the NPDRM block of a SELF header (the start of an EBOOT.BIN). Returns null for a disc
     * game, a decrypted ELF, or anything that isn't a SELF.
     */
    fun readNpdrm(header: ByteArray): Npdrm? {
        val selfMagic = byteArrayOf('S'.code.toByte(), 'C'.code.toByte(), 'E'.code.toByte(), 0)
        if (header.size < 4 || !header.copyOfRange(0, 4).contentEquals(selfMagic)) return null
        val magic = byteArrayOf('N'.code.toByte(), 'P'.code.toByte(), 'D'.code.toByte(), 0)
        var offset = 0
        while (offset + 0x40 <= header.size) {
            if (header[offset] == magic[0] &&
                header[offset + 1] == magic[1] &&
                header[offset + 2] == magic[2] &&
                header[offset + 3] == magic[3]
            ) {
                val license = readInt(header, offset + 8)
                val id =
                    header
                        .copyOfRange(offset + 16, offset + 16 + 0x30)
                        .takeWhile { it != 0.toByte() }
                        .toByteArray()
                        .toString(Charsets.US_ASCII)
                if (isContentId(id)) return Npdrm(id, license)
            }
            offset++
        }
        return null
    }

    private fun readInt(
        bytes: ByteArray,
        at: Int,
    ) = (bytes[at].toInt() and 0xFF shl 24) or (bytes[at + 1].toInt() and 0xFF shl 16) or
        (bytes[at + 2].toInt() and 0xFF shl 8) or (bytes[at + 3].toInt() and 0xFF)

    /** What a failed boot most likely needs from the user. */
    sealed class BootProblem {
        /** An ISO with no key under its name. [isoBaseName] is the name the key must have. */
        data class MissingDiscKey(
            val isoBaseName: String,
        ) : BootProblem()

        /** An ISO whose key, found by name, did not let it start: probably another disc's key. */
        data class WrongDiscKey(
            val isoBaseName: String,
            val keyFileName: String,
        ) : BootProblem()

        /** A digital game whose license is missing. */
        data class MissingLicense(
            val contentId: String,
        ) : BootProblem()
    }

    /**
     * Guesses why a game didn't start from the files Omnidroid can see. The engine reports both a
     * missing disc key and a missing license as the same generic failure.
     *
     * @param gameFileName the library entry's file name (e.g. `Game.iso`, `PARAM.SFO`).
     * @param ebootHeader the start of the game's EBOOT.BIN, when it's readable.
     */
    fun diagnoseBootFailure(
        filesDir: File,
        gameFileName: String,
        ebootHeader: ByteArray?,
    ): BootProblem? {
        if (gameFileName.endsWith(".iso", ignoreCase = true)) {
            val base = gameFileName.substringAfterLast('/').substringBeforeLast('.')
            val key = discKeyFor(filesDir, base)
            return if (key == null) BootProblem.MissingDiscKey(base) else BootProblem.WrongDiscKey(base, key.name)
        }
        val npdrm = ebootHeader?.let(::readNpdrm) ?: return null
        if (npdrm.needsLicense && !hasLicense(filesDir, npdrm.contentId)) {
            return BootProblem.MissingLicense(npdrm.contentId)
        }
        return null
    }

    /** How many bytes of an EBOOT.BIN [readNpdrm] needs: the SELF headers come first. */
    const val EBOOT_HEADER_BYTES = 0x4000
}
