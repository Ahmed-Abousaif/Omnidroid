package com.omnidroid.lib.library.scan

/** One entry of an archive read by a native backend (7z, ...) during library scanning. */
data class ArchiveScanEntry(
    val index: Int,
    val name: String,
    val size: Long,
    val crc: String?,
    val isDirectory: Boolean,
    val isEncrypted: Boolean,
    val isSupportedCoder: Boolean,
) {
    val extension: String
        get() = ScanKeys.extension(name.replace('\\', '/').substringAfterLast('/'))
}

interface ArchiveReader : AutoCloseable {
    fun entries(): List<ArchiveScanEntry>

    fun openEntryHeader(
        index: Int,
        maxBytes: Long,
    ): RandomAccessBytes?

    fun computeEntryCrc(
        index: Int,
        mode: HashMode,
    ): String?
}

fun interface ArchiveOpener {
    fun open(): ArchiveReader?
}
