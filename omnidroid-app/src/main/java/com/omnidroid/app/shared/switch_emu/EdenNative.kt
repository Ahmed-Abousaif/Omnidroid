// Retain the established switch_emu package for existing imports.
@file:Suppress("ktlint:standard:package-name")

package com.omnidroid.app.shared.switch_emu

import android.view.Surface

/** JNI surface of libomnidroid-eden.so (modules/host/common/jni_adapter.h). Loaded on demand. */
internal object EdenNative {
    external fun open()

    external fun initialize(
        root: String,
        cache: String,
        callbacks: Class<*>,
        storage: Class<*>?,
    ): Boolean

    external fun boot(target: String): Int

    external fun state(): Int

    external fun control(action: Int)

    external fun surface(
        surface: Surface?,
        width: Int,
        height: Int,
    )

    external fun displayRate(hz: Float)

    external fun input(
        port: Int,
        buttons: Int,
        lx: Int,
        ly: Int,
        rx: Int,
        ry: Int,
        l2: Int,
        r2: Int,
    )

    external fun touch(
        panel: Int,
        pointer: Int,
        action: Int,
        x: Float,
        y: Float,
    )

    external fun sensor(
        kind: Int,
        x: Float,
        y: Float,
        z: Float,
        timestampNs: Long,
    )

    external fun setting(
        key: String,
        value: String,
    ): Boolean

    external fun settings(key: String): String?

    external fun probe(
        path: String,
        icon: String,
    ): String?

    external fun install(
        kind: Int,
        fd: Int,
        path: String,
        argument: String,
        id: Long,
    ): Int

    external fun dialogResult(
        token: Long,
        status: Int,
        text: String,
    ): Boolean

    external fun supportsSnapshots(): Boolean

    external fun stateSlot(
        save: Boolean,
        slot: Int,
    ): Boolean
}
