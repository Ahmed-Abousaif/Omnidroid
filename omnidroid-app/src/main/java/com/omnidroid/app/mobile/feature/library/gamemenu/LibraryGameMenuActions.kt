package com.omnidroid.app.mobile.feature.library.gamemenu

import android.net.Uri
import com.omnidroid.lib.library.db.entity.Game
import com.omnidroid.lib.savesync.GameCloudSyncOverride
import com.omnidroid.metadata.libretrodb.CoverSearchResult

/** Library effects stay at the host boundary; rows only describe intent. */
data class LibraryGameMenuActions(
    val play: (Game) -> Unit,
    val restart: (Game) -> Unit,
    val favorite: (Game, Boolean) -> Unit,
    val cloudOverride: (Game, GameCloudSyncOverride) -> Unit,
    val frameSpeed: (Game, Float) -> Unit,
    val syncNow: (Game) -> Unit,
    val setThumbnail: (Game, Uri) -> Unit,
    val removeThumbnail: (Game) -> Unit,
    val setCoverUrl: (Game, CoverSearchResult) -> Unit,
    val fixMatch: (Game, CoverSearchResult) -> Unit,
    val setName: (Game, String) -> Unit,
    val removeName: (Game) -> Unit,
    val hide: (Game) -> Unit,
    /** The files are gone; the argument tells whether some saves could not be deleted. */
    val deleted: (Game, Boolean) -> Unit,
    /** Null when the launcher has no shortcuts. */
    val addShortcut: ((Game) -> Unit)?,
)
