package com.omnidroid.chd

object ChdNative {
    init {
        System.loadLibrary("omnidroid-chd")
    }

    @JvmStatic
    external fun open(fd: Int): Long

    @JvmStatic
    external fun isDreamcast(handle: Long): Boolean

    @JvmStatic
    external fun firstDataTrackOffset(handle: Long): Int

    @JvmStatic
    external fun readSector(
        handle: Long,
        lba: Int,
    ): ByteArray?

    @JvmStatic
    external fun close(handle: Long)

    /**
     * Writes a CHD that needs no parent to [outputFd]. [sourceFds] is the child followed by its parent,
     * that one's parent, and so on. Returns [FLATTEN_OK] or one of the other codes.
     */
    @JvmStatic
    external fun flatten(
        sourceFds: IntArray,
        outputFd: Int,
        progress: ChdProgress?,
    ): Int

    // Keep in step with chd_flatten.c.
    const val FLATTEN_OK = 0
    const val FLATTEN_INVALID = -1
    const val FLATTEN_IO = -2
    const val FLATTEN_NO_SPACE = -3
    const val FLATTEN_CANCELLED = -4
}

/** Called while [ChdNative.flatten] works. */
fun interface ChdProgress {
    /** Returns false to stop. */
    fun onProgress(
        done: Long,
        total: Long,
    ): Boolean
}
