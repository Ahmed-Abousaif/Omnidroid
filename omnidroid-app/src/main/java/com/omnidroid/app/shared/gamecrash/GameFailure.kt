package com.omnidroid.app.shared.gamecrash

import androidx.annotation.StringRes
import com.omnidroid.R
import com.omnidroid.lib.library.db.entity.Game
import java.io.Serializable

/**
 * @param message what went wrong, when the game could say so itself. Otherwise [kind] explains it.
 * @param loadSave whether the failed launch asked for the autosave.
 * @param autosaveLoaded whether there was one to restore.
 */
data class GameFailure(
    val kind: Kind,
    val game: Game?,
    val loadSave: Boolean,
    val autosaveLoaded: Boolean = false,
    val message: String? = null,
    val detail: String? = null,
    val missingBios: ArrayList<String> = arrayListOf(),
) : Serializable {
    enum class Kind(
        @StringRes val titleRes: Int,
        @StringRes val messageRes: Int,
    ) {
        COULD_NOT_START(R.string.game_failure_title_start, R.string.game_loader_error_generic),
        CRASHED(R.string.game_failure_title_stopped, R.string.game_failure_crashed),
        FROZEN(R.string.game_failure_title_stopped, R.string.game_failure_frozen),
        OUT_OF_MEMORY(R.string.game_failure_title_stopped, R.string.game_failure_out_of_memory),
    }

    /** Games opened straight from another app are not in the library, so that app has to start them again. */
    val canRetry get() = game != null && game.id != 0

    /** A damaged autosave crashes the game again on every launch, so offer a way past it. */
    val canSkipAutosave get() = canRetry && autosaveLoaded && kind != Kind.OUT_OF_MEMORY
}
