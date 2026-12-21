package com.omnidroid.app.shared.settings

import android.content.Context
import android.view.InputDevice
import android.view.KeyEvent
import androidx.annotation.StringRes
import com.omnidroid.R
import com.omnidroid.app.shared.input.InputKey

data class GameShortcut(
    val type: GameShortcutType,
    val keys: Set<Int>,
) {
    val name: String = keys.joinToString(" + ") { InputKey(it).displayName() }

    val isBound: Boolean
        get() = keys.isNotEmpty()

    companion object {
        /**
         * Default binding for [type]. Types without a default return an unbound shortcut (no keys)
         * rather than null, so they are still listed in Settings and can be bound there.
         */
        fun getDefault(
            inputDevice: InputDevice,
            type: GameShortcutType,
        ): GameShortcut {
            if (type != GameShortcutType.MENU) return GameShortcut(type = type, keys = emptySet())
            return if (inputDevice.hasKeys(KeyEvent.KEYCODE_BUTTON_THUMBL, KeyEvent.KEYCODE_BUTTON_THUMBR).all { it }) {
                GameShortcut(keys = setOf(KeyEvent.KEYCODE_BUTTON_THUMBL, KeyEvent.KEYCODE_BUTTON_THUMBR), type = type)
            } else if (inputDevice.hasKeys(KeyEvent.KEYCODE_BUTTON_SELECT, KeyEvent.KEYCODE_BUTTON_START).all { it }) {
                GameShortcut(keys = setOf(KeyEvent.KEYCODE_BUTTON_SELECT, KeyEvent.KEYCODE_BUTTON_START), type = type)
            } else {
                GameShortcut(type = type, keys = emptySet())
            }
        }
    }
}

enum class GameShortcutType(
    @StringRes private val labelRes: Int,
) {
    MENU(R.string.shortcut_type_menu),
    QUICK_LOAD(R.string.game_shortcut_quick_load),
    QUICK_SAVE(R.string.game_shortcut_quick_save),
    TOGGLE_FAST_FORWARD(R.string.shortcut_type_fast_forward),

    /** Same as the on-screen layout button: DS/3DS dual -> swapped -> top -> bottom; Wii U TV <-> dual. */
    CYCLE_SCREEN_LAYOUT(R.string.shortcut_type_screen_layout),
    HOLD_TO_REWIND(R.string.rewind_hold),
    ;

    fun displayName(context: Context): String = context.getString(labelRes)
}
