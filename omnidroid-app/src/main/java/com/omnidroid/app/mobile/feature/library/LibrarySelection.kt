package com.omnidroid.app.mobile.feature.library

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.omnidroid.lib.library.db.entity.Game

/**
 * The library's selected game, whose details an extra display shows: the last one a controller
 * focused, the console view centred or a tap picked, or else the first in the list.
 */
class LibrarySelection {
    private var chosen by mutableStateOf<Game?>(null)
    private var first by mutableStateOf<Game?>(null)
    private var list: Any? = null

    val game: Game? get() = chosen ?: first

    fun choose(game: Game) {
        chosen = game
    }

    /** [key] identifies the list, such as its filter and search. Another list starts from its top. */
    fun onListShown(
        key: Any,
        firstGame: Game?,
    ) {
        if (key != list) {
            list = key
            chosen = null
        }
        first = firstGame
    }

    /** For a game that was hidden or deleted. */
    fun forget(game: Game) {
        if (chosen?.id == game.id) chosen = null
        if (first?.id == game.id) first = null
    }
}
