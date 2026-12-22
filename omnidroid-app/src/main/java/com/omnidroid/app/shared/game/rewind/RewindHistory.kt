package com.omnidroid.app.shared.game.rewind

import java.io.ByteArrayOutputStream
import java.util.zip.Deflater
import java.util.zip.Inflater

/**
 * Bounded in-memory timeline. Only the newest state is kept whole. Each older one is stored as its
 * compressed difference from the state after it, since little changes between two snapshots.
 *
 * It owns the arrays given to [push] and may overwrite them.
 */
internal class RewindHistory(
    private val maxEntries: Int = 30,
    private val maxBytes: Long = 48L * 1024 * 1024,
    /** Bigger states are refused: taking one needs room for a few whole copies. */
    private val maxStateBytes: Long = maxBytes / 3,
) {
    private class Difference(
        val data: ByteArray,
        val stateSize: Int,
        val compressed: Boolean,
    )

    private val older = ArrayDeque<Difference>()
    private var newest: ByteArray? = null
    var bytes: Long = 0
        private set
    val size: Int get() = older.size + if (newest == null) 0 else 1

    /** False when [state] can't be kept, which also clears the history. */
    fun push(state: ByteArray): Boolean {
        if (state.isEmpty() || state.size > maxStateBytes) {
            clear()
            return false
        }
        newest?.let { previous ->
            val difference = difference(previous, state)
            older.addLast(difference)
            bytes += difference.data.size - previous.size
        }
        newest = state
        bytes += state.size
        while (older.isNotEmpty() && (size > maxEntries || bytes > maxBytes)) {
            bytes -= older.removeFirst().data.size
        }
        return true
    }

    fun back(steps: Int = 1): ByteArray? {
        var result: ByteArray? = null
        repeat(steps.coerceAtMost(size)) {
            val state = checkNotNull(newest)
            bytes -= state.size
            newest =
                older.removeLastOrNull()?.let { difference ->
                    bytes -= difference.data.size
                    restore(difference, state).also { bytes += it.size }
                }
            result = state
        }
        return result
    }

    fun clear() {
        older.clear()
        newest = null
        bytes = 0
    }

    private fun difference(
        state: ByteArray,
        next: ByteArray,
    ): Difference {
        applyDifference(state, next)
        val compressed = compress(state)
        return if (compressed.size < state.size) {
            Difference(compressed, state.size, compressed = true)
        } else {
            Difference(state, state.size, compressed = false)
        }
    }

    private fun restore(
        difference: Difference,
        next: ByteArray,
    ): ByteArray {
        val state = if (difference.compressed) decompress(difference) else difference.data
        applyDifference(state, next)
        return state
    }

    /** Turns [state] into its difference from [next], and back again when called a second time. */
    private fun applyDifference(
        state: ByteArray,
        next: ByteArray,
    ) {
        for (index in 0 until minOf(state.size, next.size)) {
            state[index] = (state[index].toInt() xor next[index].toInt()).toByte()
        }
    }

    private fun compress(data: ByteArray): ByteArray {
        val deflater = Deflater(Deflater.BEST_SPEED, true)
        try {
            deflater.setInput(data)
            deflater.finish()
            val output = ByteArrayOutputStream(BUFFER_BYTES)
            val buffer = ByteArray(BUFFER_BYTES)
            while (!deflater.finished()) output.write(buffer, 0, deflater.deflate(buffer))
            return output.toByteArray()
        } finally {
            deflater.end()
        }
    }

    private fun decompress(difference: Difference): ByteArray {
        val inflater = Inflater(true)
        try {
            // Without a header, zlib may want one extra byte at the end of its input.
            inflater.setInput(difference.data.copyOf(difference.data.size + 1))
            val state = ByteArray(difference.stateSize)
            var filled = 0
            while (filled < state.size) {
                val count = inflater.inflate(state, filled, state.size - filled)
                check(count > 0) { "Rewind snapshot is damaged" }
                filled += count
            }
            return state
        } finally {
            inflater.end()
        }
    }

    private companion object {
        const val BUFFER_BYTES = 64 * 1024
    }
}
