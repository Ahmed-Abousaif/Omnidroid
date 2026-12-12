package com.omnidroid.app.shared.library

import com.omnidroid.lib.storage.GamesFolders
import android.content.Context
import android.os.Build
import android.os.FileObserver
import timber.log.Timber
import java.io.File

/**
 * Foreground-only [FileObserver] for legacy file:// library roots.
 * Debounces bursts into a single library sync.
 */
class LocalFolderWatcher(
    private val context: Context,
    private val onDebouncedChange: () -> Unit,
) {
    private var observers = emptyList<FileObserver>()
    private var debounceRunnable: Runnable? = null
    private val handler = android.os.Handler(android.os.Looper.getMainLooper())

    fun start() {
        stop()
        val mask =
            FileObserver.CREATE or FileObserver.DELETE or FileObserver.MOVED_FROM or
                FileObserver.MOVED_TO or FileObserver.CLOSE_WRITE or FileObserver.ATTRIB or
                FileObserver.MODIFY
        observers = GamesFolders(context).directories.filter { it.isDirectory }.map { watch(it, mask) }
    }

    private fun watch(
        root: File,
        mask: Int,
    ): FileObserver {
        val observer =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                object : FileObserver(root, mask) {
                    override fun onEvent(
                        event: Int,
                        path: String?,
                    ) {
                        schedule()
                    }
                }
            } else {
                @Suppress("DEPRECATION")
                object : FileObserver(root.absolutePath, mask) {
                    override fun onEvent(
                        event: Int,
                        path: String?,
                    ) {
                        schedule()
                    }
                }
            }
        observer.startWatching()
        Timber.i("Watching local library folder ${root.absolutePath}")
        return observer
    }

    fun stop() {
        observers.forEach { it.stopWatching() }
        observers = emptyList()
        debounceRunnable?.let { handler.removeCallbacks(it) }
        debounceRunnable = null
    }

    private fun schedule() {
        debounceRunnable?.let { handler.removeCallbacks(it) }
        val runnable = Runnable { onDebouncedChange() }
        debounceRunnable = runnable
        handler.postDelayed(runnable, DEBOUNCE_MS)
    }

    companion object {
        private const val DEBOUNCE_MS = 1_500L
    }
}
