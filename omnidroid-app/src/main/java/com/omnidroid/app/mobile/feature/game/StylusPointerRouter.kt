package com.omnidroid.app.mobile.feature.game

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import gg.padkit.UnhandledPointer

/** Select one new host pointer inside the visible touchscreen, independently of pad fingers. */
internal class StylusPointerRouter(private val bounds: Rect) {
    enum class Action { DOWN, MOVE, UP }

    data class Event(val action: Action, val position: Offset)

    // PadKit reports on every pointer event; reuse these instead of allocating per event.
    private var previousIds = LongArray(INITIAL_CAPACITY)
    private var previousCount = 0
    private val events = ArrayList<Event>(2)
    private var stylusId: Long? = null
    private var lastPosition = Offset.Zero

    /** The returned list is reused by the next call; consume it before calling again. */
    fun update(pointers: List<UnhandledPointer>): List<Event> {
        events.clear()
        val currentStylus = stylusId
        if (currentStylus != null) {
            val pointer = find(pointers, currentStylus)
            if (pointer == null) {
                cancel()?.let(events::add)
            } else if (pointer.position != lastPosition) {
                lastPosition = pointer.position
                events += Event(Action.MOVE, lastPosition)
            }
        }
        if (stylusId == null) {
            for (index in pointers.indices) {
                val pointer = pointers[index]
                if (pointer.isNew && !wasPressed(pointer.id) && bounds.contains(pointer.position)) {
                    stylusId = pointer.id
                    lastPosition = pointer.position
                    events += Event(Action.DOWN, lastPosition)
                    break
                }
            }
        }
        rememberPressed(pointers)
        return events
    }

    fun cancel(): Event? {
        if (stylusId == null) return null
        stylusId = null
        return Event(Action.UP, lastPosition)
    }

    private fun find(
        pointers: List<UnhandledPointer>,
        id: Long,
    ): UnhandledPointer? {
        for (index in pointers.indices) {
            if (pointers[index].id == id) return pointers[index]
        }
        return null
    }

    private fun wasPressed(id: Long): Boolean {
        for (index in 0 until previousCount) {
            if (previousIds[index] == id) return true
        }
        return false
    }

    private fun rememberPressed(pointers: List<UnhandledPointer>) {
        if (previousIds.size < pointers.size) previousIds = LongArray(pointers.size * 2)
        for (index in pointers.indices) previousIds[index] = pointers[index].id
        previousCount = pointers.size
    }

    private companion object {
        const val INITIAL_CAPACITY = 10
    }
}
