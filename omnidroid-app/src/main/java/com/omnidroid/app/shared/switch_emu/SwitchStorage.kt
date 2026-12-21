// Retain the established switch_emu package for existing imports.
@file:Suppress("ktlint:standard:package-name")

package com.omnidroid.app.shared.switch_emu

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import androidx.annotation.Keep
import timber.log.Timber

/**
 * The Eden engine's storage provider for content:// documents (games and add-ons in a
 * picked library folder). Called from engine threads through the host contract.
 */
@Keep
internal object SwitchStorage {
    @Volatile private var context: Context? = null

    fun attach(context: Context) {
        this.context = context.applicationContext
    }

    /** [directory 1/0, size, modified seconds], or [-1, 0, 0] when missing. */
    @JvmStatic fun statPath(path: String): LongArray {
        val resolver = context?.contentResolver ?: return longArrayOf(-1, 0, 0)
        return runCatching {
            val columns =
                arrayOf(
                    DocumentsContract.Document.COLUMN_MIME_TYPE,
                    DocumentsContract.Document.COLUMN_SIZE,
                    DocumentsContract.Document.COLUMN_LAST_MODIFIED,
                )
            resolver.query(Uri.parse(path), columns, null, null, null)?.use {
                if (!it.moveToFirst()) return@use null
                val directory = it.getString(0) == DocumentsContract.Document.MIME_TYPE_DIR
                longArrayOf(if (directory) 1 else 0, it.getLong(1), it.getLong(2) / 1000)
            }
        }.getOrNull() ?: longArrayOf(-1, 0, 0)
    }

    /** Returns a detached file descriptor the engine owns, or -1. */
    @JvmStatic fun openFd(
        path: String,
        mode: String,
        create: Boolean,
    ): Int {
        val resolver = context?.contentResolver ?: return -1
        // ParcelFileDescriptor has no "rwa"; reads and writes share one position anyway.
        val androidMode = if (mode == "rwa") "rw" else mode
        return runCatching { resolver.openFileDescriptor(Uri.parse(path), androidMode)?.detachFd() ?: -1 }
            .onFailure { Timber.w(it, "Eden could not open %s (%s)", path, mode) }
            .getOrDefault(-1)
    }

    /** Eden lists game folders through paths, not this provider. */
    @JvmStatic fun listDir(path: String): Array<String> = emptyArray()

    @JvmStatic fun createDir(path: String): Boolean = false

    @JvmStatic fun deletePath(path: String): Boolean = false

    @JvmStatic fun renamePath(
        from: String,
        to: String,
    ): Boolean = false
}
