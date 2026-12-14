package com.omnidroid.lib.library.scan

interface ChdSectors : UserSectors, AutoCloseable {
    val dreamcast: Boolean
    val firstDataTrackOffset: Int get() = 0
}

fun interface ChdOpener {
    fun open(): ChdSectors?
}
