package com.omnidroid.archive

import java.io.IOException

/**
 * Errors reported by native archive backends. Every backend returns these same negative codes
 * from JNI, so [fromCode] works for all of them.
 */
sealed class ArchiveError(
    val code: Int,
    val message: String,
) {
    data object InvalidArgument : ArchiveError(-1, "Invalid archive argument")

    data object IoError : ArchiveError(-2, "I/O error reading or writing archive")

    data object NotSeekable : ArchiveError(-3, "Archive file descriptor is not seekable")

    data object NotAnArchive : ArchiveError(-4, "File is not a valid archive")

    data object CorruptArchive : ArchiveError(-5, "Corrupt or truncated archive")

    data object UnsupportedCoder : ArchiveError(-6, "Unsupported archive compression method")

    data object Encrypted : ArchiveError(-7, "Encrypted archives are not supported")

    data object MemoryLimitExceeded : ArchiveError(-8, "Archive dictionary exceeds memory limit")

    data object CrcMismatch : ArchiveError(-9, "Archive entry failed CRC32 verification")

    data object DiskFull : ArchiveError(-10, "Insufficient storage space for archive extraction")

    data object Cancelled : ArchiveError(-11, "Archive extraction was cancelled")

    data object IndexOutOfRange : ArchiveError(-12, "Archive entry index out of range")

    data object IsDirectory : ArchiveError(-13, "Selected archive entry is a directory")

    data object Busy : ArchiveError(-14, "Archive is already extracting")

    data class Unknown(
        val rawCode: Int,
    ) : ArchiveError(rawCode, "Native archive error ($rawCode)")

    companion object {
        fun fromCode(code: Int): ArchiveError? =
            when (code) {
                0 -> null
                -1 -> InvalidArgument
                -2 -> IoError
                -3 -> NotSeekable
                -4 -> NotAnArchive
                -5 -> CorruptArchive
                -6 -> UnsupportedCoder
                -7 -> Encrypted
                -8 -> MemoryLimitExceeded
                -9 -> CrcMismatch
                -10 -> DiskFull
                -11 -> Cancelled
                -12 -> IndexOutOfRange
                -13 -> IsDirectory
                -14 -> Busy
                else -> Unknown(code)
            }
    }
}

class ArchiveException(
    val error: ArchiveError,
) : IOException(error.message)
