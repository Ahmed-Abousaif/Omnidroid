package com.omnidroid.app.shared.game.viewmodel

/** Tracks physical presses separately from buttons already delivered to the core. */
internal class GamepadRewindShortcut(
    private val onHold: (Boolean) -> Unit,
    private val releaseGameButton: (Int) -> Unit,
) {
    data class Binding(
        val deviceId: Int,
        val keys: Set<Int>,
    )

    data class Button(
        val keyCode: Int,
        val fromAxis: Boolean,
    )

    private var binding: Binding? = null
    private val held = mutableSetOf<Button>()
    private val forwarded = mutableMapOf<Button, Int>()
    private var suppressChord = false
    private var rewinding = false

    fun updateBinding(binding: Binding?) {
        if (binding == this.binding) return
        reset()
        this.binding = binding
    }

    fun consume(
        deviceId: Int,
        button: Button,
        pressed: Boolean,
        canRewind: () -> Boolean,
    ): Set<Int>? {
        val current = binding ?: return null
        if (deviceId != current.deviceId || button.keyCode !in current.keys) return null

        if (pressed) held.add(button) else held.remove(button)
        val shouldRewind = current.keys.all { key -> held.any { it.keyCode == key } } && canRewind()
        if (shouldRewind != rewinding) {
            rewinding = shouldRewind
            if (shouldRewind) {
                suppressChord = true
                releaseForwarded()
            }
            onHold(shouldRewind)
        }
        val consumed = current.keys.takeIf { suppressChord }
        if (held.isEmpty()) suppressChord = false
        return consumed
    }

    fun recordForwarded(
        deviceId: Int,
        button: Button,
        mappedKey: Int,
        pressed: Boolean,
    ) {
        val current = binding ?: return
        if (deviceId != current.deviceId || button.keyCode !in current.keys) return
        if (pressed) forwarded[button] = mappedKey else forwarded.remove(button)
    }

    fun reset() {
        if (rewinding) onHold(false)
        rewinding = false
        suppressChord = false
        held.clear()
        releaseForwarded()
    }

    private fun releaseForwarded() {
        forwarded.values.toSet().forEach(releaseGameButton)
        forwarded.clear()
    }
}
