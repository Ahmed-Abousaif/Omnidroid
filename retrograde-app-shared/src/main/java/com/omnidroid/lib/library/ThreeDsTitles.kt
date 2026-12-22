package com.omnidroid.lib.library

import com.omnidroid.lib.library.scan.ByteArraySource
import com.omnidroid.lib.library.scan.CiaContent
import com.omnidroid.lib.library.scan.RandomAccessBytes
import java.io.File
import java.io.IOException

/**
 * Installs 3DS updates and DLC from decrypted CIAs into the emulated SD card, where Azahar looks for
 * them when a game starts. This is the layout of Azahar's own installer (`Service::AM`):
 *
 * - The emulator's user folder is `Azahar/` in the libretro saves folder; the SD card is `sdmc/` in it.
 * - A title lives in `sdmc/Nintendo 3DS/<32 zeros>/<32 zeros>/title/<high>/<low>/content/`, with the IDs
 *   as 8 lower-case hex digits.
 * - That folder holds the TMD as `<id>.tmd` (the lowest id is used; `00000000.tmd` here) and each
 *   content as `<content id>.app`. When the second content is optional, which is how DLC is marked, all
 *   the contents go into a `00000000/` subfolder instead.
 * - Tickets go to `nand/dbs/ticket.db/<TITLE ID>.<TICKET ID>.tik`, in upper-case hex.
 *
 * Contents are copied as they are in the CIA, so only CIAs without title-key encryption can be installed.
 */
object ThreeDsTitles {
    private const val USER_FOLDER = "Azahar"
    private const val ZEROS = "00000000000000000000000000000000"
    private const val COPY_BUFFER = 256 * 1024
    private const val SPACE_MARGIN = 16L * 1024 * 1024

    /** What is installed for one title. */
    data class Installed(
        val titleId: Long,
        val version: Int,
    )

    class InstallException(
        message: String,
    ) : IOException(message)

    fun userFolder(savesDirectory: File): File = File(savesDirectory, USER_FOLDER)

    fun titleFolder(
        savesDirectory: File,
        titleId: Long,
    ): File =
        File(
            userFolder(savesDirectory),
            "sdmc/Nintendo 3DS/$ZEROS/$ZEROS/title/%08x/%08x".format(titleId ushr 32, titleId and 0xFFFFFFFFL),
        )

    /** The SD card folders, relative to the saves folder, that hold installed updates and DLC. */
    fun addonFolders(userFolder: String = USER_FOLDER): List<String> =
        listOf(CiaContent.HIGH_UPDATE, CiaContent.HIGH_DLC).map { high ->
            "$userFolder/sdmc/Nintendo 3DS/$ZEROS/$ZEROS/title/%08x".format(high)
        }

    fun ticketFolder(savesDirectory: File): File = File(userFolder(savesDirectory), "nand/dbs/ticket.db")

    /** The update and DLC title IDs that belong to a game, by the low half they share. */
    fun addonIds(gameTitleId: Long): List<Long> {
        val low = gameTitleId and 0xFFFFFFFFL
        return listOf((CiaContent.HIGH_UPDATE shl 32) or low, (CiaContent.HIGH_DLC shl 32) or low)
    }

    /** The installed version of [titleId], or null when it is not installed. */
    fun installed(
        savesDirectory: File,
        titleId: Long,
    ): Installed? {
        val content = File(titleFolder(savesDirectory, titleId), "content")
        val tmd =
            content
                .listFiles { file -> file.isFile && file.name.endsWith(".tmd") }
                ?.minByOrNull { it.name.substringBefore('.').toLongOrNull(16) ?: Long.MAX_VALUE }
                ?: return null
        val version = runCatching { ByteArraySource(tmd.readBytes()).use { tmdVersion(it) } }.getOrNull()
        return Installed(titleId, version ?: 0)
    }

    /**
     * Copies the TMD, the contents and the ticket of [source], an update or DLC CIA, into the SD card,
     * replacing what was installed for that title. [checkActive] may throw to stop the copy.
     */
    fun install(
        source: RandomAccessBytes,
        savesDirectory: File,
        checkActive: () -> Unit = {},
        onProgress: (copied: Long, total: Long) -> Unit = { _, _ -> },
    ): Installed {
        val info = CiaContent.read(source) ?: throw InstallException("Not a valid CIA")
        if (info.kind != CiaContent.Kind.UPDATE && info.kind != CiaContent.Kind.DLC) {
            throw InstallException("Only updates and DLC are installed")
        }
        if (info.encrypted) throw InstallException("Encrypted")
        val present = info.chunks.filter { it.offset != null }
        val total = present.sumOf { it.size }

        val folder = titleFolder(savesDirectory, info.titleId)
        folder.parentFile!!.mkdirs()
        if (folder.parentFile!!.usableSpace < total + SPACE_MARGIN) throw InstallException("Not enough space")

        // Written next to the title and swapped in at the end, so a failed copy leaves the old one.
        val staging = File(folder.parentFile, "${folder.name}.installing")
        staging.deleteRecursively()
        try {
            val content = File(staging, "content")
            // Azahar keeps every content of a title whose second content is optional, as DLC is, in 00000000/.
            val appFolder =
                if (info.chunks.size > 1 &&
                    info.chunks[1].isOptional
                ) {
                    File(content, "00000000")
                } else {
                    content
                }
            appFolder.mkdirs()
            writeRange(source, info.tmdOffset, info.tmdSize, File(content, "00000000.tmd"), checkActive)
            var copied = 0L
            present.forEach { chunk ->
                writeRange(
                    source,
                    chunk.offset!!,
                    chunk.size,
                    File(appFolder, "%08x.app".format(chunk.id)),
                    checkActive,
                ) {
                    onProgress(copied + it, total)
                }
                copied += chunk.size
            }
            folder.deleteRecursively()
            if (!staging.renameTo(folder)) throw InstallException("Could not move the title into place")
        } finally {
            staging.deleteRecursively()
        }
        installTicket(source, info, savesDirectory)
        return Installed(info.titleId, info.titleVersion)
    }

    /** Removes [titleId] and its tickets from the emulated console. */
    fun uninstall(
        savesDirectory: File,
        titleId: Long,
    ) {
        titleFolder(savesDirectory, titleId).deleteRecursively()
        val prefix = CiaContent.hex(titleId) + "."
        ticketFolder(savesDirectory)
            .listFiles { file ->
                file.name.startsWith(prefix, ignoreCase = true)
            }?.forEach { it.delete() }
    }

    /** The title version in a TMD read from the start of [source]. */
    internal fun tmdVersion(source: RandomAccessBytes): Int? {
        val type = source.read(0, 4)
        if (type.size < 4) return null
        val typeValue =
            type.fold(0L) { acc, byte -> (acc shl 8) or (byte.toLong() and 0xFF) }
        val body = CiaContent.signatureBlockSize(typeValue) ?: return null
        val version = source.read(body + 0x9C, 2)
        if (version.size < 2) return null
        return ((version[0].toInt() and 0xFF) shl 8) or (version[1].toInt() and 0xFF)
    }

    private fun installTicket(
        source: RandomAccessBytes,
        info: CiaContent.Info,
        savesDirectory: File,
    ) {
        if (info.ticketSize <= 0) return
        val ticket = source.read(info.ticketOffset, info.ticketSize.toInt())
        if (ticket.size.toLong() != info.ticketSize) return
        val typeValue = ticket.copyOfRange(0, 4).fold(0L) { acc, byte -> (acc shl 8) or (byte.toLong() and 0xFF) }
        val body = CiaContent.signatureBlockSize(typeValue)?.toInt() ?: return
        if (ticket.size < body + 0xA4) return
        val ticketId = ticket.u64be(body + 0x90)
        val titleId = ticket.u64be(body + 0x9C).takeIf { it != 0L } ?: info.titleId
        val folder = ticketFolder(savesDirectory)
        folder.mkdirs()
        File(folder, "%016X.%016X.tik".format(titleId, ticketId)).writeBytes(ticket)
    }

    private fun writeRange(
        source: RandomAccessBytes,
        offset: Long,
        size: Long,
        destination: File,
        checkActive: () -> Unit,
        onBytes: (Long) -> Unit = {},
    ) {
        destination.outputStream().buffered(COPY_BUFFER).use { output ->
            var copied = 0L
            while (copied < size) {
                checkActive()
                val chunk = source.read(offset + copied, minOf(COPY_BUFFER.toLong(), size - copied).toInt())
                if (chunk.isEmpty()) throw InstallException("The CIA ended early")
                output.write(chunk)
                copied += chunk.size
                onBytes(copied)
            }
        }
    }

    private fun ByteArray.u64be(offset: Int): Long =
        (0 until 8).fold(0L) { acc, i ->
            (acc shl 8) or
                (this[offset + i].toLong() and 0xFF)
        }
}
