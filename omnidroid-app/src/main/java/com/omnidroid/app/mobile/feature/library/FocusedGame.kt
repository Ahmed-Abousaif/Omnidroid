package com.omnidroid.app.mobile.feature.library

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.setValue

/**
 * The game that had controller focus. It is found by its id, because playing a game can move it, for
 * example to the front of the recently played ones.
 */
@Stable
internal class FocusedGame(
    index: Int = 0,
    gameId: Int? = null,
) {
    var index by mutableIntStateOf(index)
        private set
    private var gameId by mutableStateOf(gameId)

    /** [gameId] is null for Continue, which keeps its place whatever game it shows. */
    fun set(
        index: Int,
        gameId: Int?,
    ) {
        this.index = index
        this.gameId = gameId
    }

    /** Where the game is now among [count] items, or the item in its old place once it is gone. */
    fun indexIn(
        count: Int,
        gameIdAt: (Int) -> Int?,
    ): Int {
        val last = (count - 1).coerceAtLeast(0)
        val id = gameId ?: return index.coerceAtMost(last)
        if (index < count && gameIdAt(index) == id) return index
        return (0 until count).firstOrNull { gameIdAt(it) == id } ?: index.coerceAtMost(last)
    }

    companion object {
        val Saver: Saver<FocusedGame, Any> =
            listSaver(
                save = { listOf(it.index, it.gameId) },
                restore = { FocusedGame(it[0] ?: 0, it[1]) },
            )
    }
}
