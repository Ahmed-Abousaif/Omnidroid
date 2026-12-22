package com.omnidroid.app.mobile.feature.gamemenu

import com.omnidroid.app.shared.coreoptions.OmnidroidCoreOption
import com.omnidroid.app.shared.game.rewind.RewindUnavailable
import com.omnidroid.lib.library.SystemCoreConfig
import com.omnidroid.lib.library.db.entity.Game

data class GameMenuRequest(
    val coreOptions: List<OmnidroidCoreOption>,
    val advancedCoreOptions: List<OmnidroidCoreOption>,
    val game: Game,
    val coreConfig: SystemCoreConfig,
    val audioEnabled: Boolean,
    val fastForwardSupported: Boolean,
    val frameSpeed: Float,
    val numDisks: Int,
    val currentDisk: Int,
    val rewindSupported: Boolean = false,
    val rewindUnavailable: RewindUnavailable? = null,
    val editTouchControlsSupported: Boolean = true,
    val tiltSensorSupported: Boolean = false,
    val quitLosesProgress: Boolean = false,
)
