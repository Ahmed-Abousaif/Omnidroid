package com.omnidroid.lib.core

import android.content.Context
import android.os.Build
import android.text.format.Formatter
import com.omnidroid.lib.R
import com.omnidroid.lib.library.CoreID

/** Adds up the downloads of several emulators, so the player sees one size and one progress. */
class CoreDownloadTotals(
    private val sizes: Map<CoreID, Long>,
) {
    private val reported = mutableMapOf<CoreID, CoreDownloadProgress>()
    private var lastPercent = -1L

    val downloadedBytes get() = reported.values.sumOf { it.downloadedBytes }

    /** Sizes from the list shipped with the app, or what the server reported for the others. */
    val totalBytes get() = (sizes.keys + reported.keys).sumOf { sizes[it] ?: reported[it]?.totalBytes ?: 0L }

    val percent get() = totalBytes.takeIf { it > 0L }?.let { (downloadedBytes * 100 / it).coerceIn(0L, 100L) }

    /** Returns true when the whole percent changed, so a fast download does not flood the screen. */
    fun add(progress: CoreDownloadProgress): Boolean {
        reported[progress.coreID] = progress
        val current = percent ?: 0L
        if (current == lastPercent) return false
        lastPercent = current
        return true
    }

    /** "Dolphin: 37% of 84 MB", short enough for the library's progress notch. */
    fun describe(
        context: Context,
        coreID: CoreID,
    ): String {
        val total = totalBytes
        if (total <= 0L) return context.getString(R.string.core_download_name, coreID.coreDisplayName)
        return context.getString(
            R.string.core_download_progress,
            coreID.coreDisplayName,
            percent ?: 0L,
            Formatter.formatShortFileSize(context, total),
        )
    }

    companion object {
        fun of(
            context: Context,
            coreIDs: Collection<CoreID>,
        ): CoreDownloadTotals {
            val checksums = CoreChecksums.load(context)
            val abi = Build.SUPPORTED_ABIS.first()
            return CoreDownloadTotals(
                coreIDs.mapNotNull { core -> checksums?.find(abi, core.libretroFileName)?.size?.let { core to it } }.toMap(),
            )
        }
    }
}
