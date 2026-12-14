package com.omnidroid.app.shared.nativehost

import android.content.Context
import timber.log.Timber
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

/**
 * Receives one engine's host-contract callbacks (modules/host/common/jni_host.cpp).
 * Each engine has a small `@Keep` object with the static JNI entry points
 * (onLog, onProgress, onInstalled, onProperty, onDialog, onRumble) that forwards here.
 */
class NativeHostEvents(
    private val engine: String,
    private val preferences: String,
    private val dialogs: GuestDialogHost,
    private val rumble: (port: Int, large: Int, small: Int) -> Unit = { _, _, _ -> },
) {
    private data class Installation(
        val progress: (String) -> Unit,
        val completion: CompletableFuture<String>,
    )

    private val nextId = AtomicLong(1)
    private val installations = ConcurrentHashMap<Long, Installation>()

    @Volatile private var context: Context? = null

    fun attach(context: Context) {
        this.context = context.applicationContext
    }

    fun register(
        progress: (String) -> Unit,
        completion: CompletableFuture<String>,
    ): Long = nextId.getAndIncrement().also { installations[it] = Installation(progress, completion) }

    fun remove(id: Long) {
        installations.remove(id)
    }

    fun log(
        severity: Int,
        message: String,
    ) {
        if (severity <= 1) Timber.e("%s: %s", engine, message) else Timber.i("%s: %s", engine, message)
    }

    fun progress(
        id: Long,
        value: Long,
        maximum: Long,
        message: String,
    ) {
        installations[id]?.progress?.invoke(if (maximum > 0) "$message: ${value * 100 / maximum}%" else message)
    }

    fun installed(
        id: Long,
        result: Int,
        message: String,
    ) {
        installations[id]?.completion?.let {
            if (result == 0) it.complete(message) else it.completeExceptionally(IllegalStateException(message))
        }
    }

    fun property(
        key: String,
        value: String,
    ) {
        context
            ?.getSharedPreferences(preferences, Context.MODE_PRIVATE)
            ?.edit()
            ?.putString(key, value)
            ?.apply()
    }

    fun dialog(
        token: Long,
        kind: Int,
        json: String,
    ) = dialogs.deliver(token, kind, json)

    fun rumble(
        port: Int,
        large: Int,
        small: Int,
    ) = rumble.invoke(port, large, small)
}
