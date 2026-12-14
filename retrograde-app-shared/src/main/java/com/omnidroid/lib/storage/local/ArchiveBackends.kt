package com.omnidroid.lib.storage.local

import com.omnidroid.archive.NativeArchiveOpener
import com.omnidroid.common.kotlin.ArchiveFormat
import com.omnidroid.rar.RarArchive
import com.omnidroid.sevenzip.SevenZipArchive

/** Maps each native [ArchiveFormat] to the backend that decodes it. */
object ArchiveBackends {
    /** Null for ZIP (read with java.util.zip) and for files that are not archives. */
    fun opener(format: ArchiveFormat?): NativeArchiveOpener? =
        when (format) {
            ArchiveFormat.SEVEN_ZIP -> SevenZipArchive
            ArchiveFormat.RAR -> RarArchive
            ArchiveFormat.ZIP, null -> null
        }
}
