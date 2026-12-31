package com.omnidroid.ext.feature.savesync

import timber.log.Timber
import java.io.FileNotFoundException
import java.io.IOException

/**
 * Lets a sync go on past a file that fails, and ends it once the connection failed [LIMIT] times in a
 * row, because every other file would only wait for its own timeout. A sync that is no longer
 * [active] ends after the file in progress.
 */
internal class SyncFailures(
    private val active: () -> Boolean = { true },
) {
    /** What went wrong first, to report once the rest is done. */
    var first: Exception? = null
        private set

    private var lostInARow = 0

    /** Call after each successful request, which shows the connection works. */
    fun connected() {
        lostInARow = 0
    }

    fun <T> runEach(
        items: Iterable<T>,
        action: (T) -> Unit,
    ) {
        for (item in items) {
            if (!active() || lostInARow >= LIMIT) return
            try {
                action(item)
            } catch (e: Exception) {
                Timber.e(e, "Error syncing $item")
                if (first == null) first = e
                // A refused request or an unreadable file says nothing about the next one.
                if (e is IOException && e !is FileNotFoundException) lostInARow++
            }
        }
    }

    companion object {
        const val LIMIT = 3
    }
}
