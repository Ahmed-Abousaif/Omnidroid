package com.omnidroid.lib.library

import java.io.Serializable

/** Rewind settings for a core whose save states are small and quick enough to take while playing. */
data class RewindConfig(
    /** Time between snapshots, which is also how far one rewind step goes back. */
    val intervalMs: Long = 1_000L,
    /** The most memory the history may use. Phones with less memory get a lower limit. */
    val memoryLimitMb: Int = 48,
) : Serializable
