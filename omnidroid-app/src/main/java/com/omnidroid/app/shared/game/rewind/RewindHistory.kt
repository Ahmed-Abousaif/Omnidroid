package com.omnidroid.app.shared.game.rewind

/** Bounded in-memory timeline. Oversized states are rejected rather than exceeding the budget. */
internal class RewindHistory(
    private val maxEntries: Int = 60,
    private val maxBytes: Long = 48L * 1024 * 1024,
) {
    private val entries = ArrayDeque<ByteArray>()
    var bytes: Long = 0
        private set
    val size: Int get() = entries.size

    fun push(state: ByteArray): Boolean {
        if (state.isEmpty() || state.size > maxBytes) {
            clear()
            return false
        }
        entries.addLast(state)
        bytes += state.size
        while (entries.size > maxEntries || bytes > maxBytes) bytes -= entries.removeFirst().size
        return true
    }

    fun back(steps: Int = 1): ByteArray? {
        var result: ByteArray? = null
        repeat(steps.coerceAtMost(entries.size)) {
            result = entries.removeLast().also { bytes -= it.size }
        }
        return result
    }

    fun clear() {
        entries.clear()
        bytes = 0
    }
}
