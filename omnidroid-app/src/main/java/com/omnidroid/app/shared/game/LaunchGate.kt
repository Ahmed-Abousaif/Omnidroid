package com.omnidroid.app.shared.game

/**
 * Whether a game launch has to wait for background work.
 *
 * A save sync holds back every game, so none starts from a save that's about to change. Other
 * library work (scans, core downloads) only holds back games whose core isn't installed yet, so one
 * core that can't download doesn't block the rest. [coreInstalled] is only checked while busy.
 */
internal suspend fun mustWaitToLaunch(
    savesSyncing: () -> Boolean,
    libraryBusy: Boolean,
    coreInstalled: suspend () -> Boolean,
): Boolean {
    if (savesSyncing()) return true
    if (!libraryBusy) return false
    return !coreInstalled() || savesSyncing()
}
