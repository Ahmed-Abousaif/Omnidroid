package com.omnidroid.lib.game

class GameLoaderException(
    val error: GameLoaderError,
) : RuntimeException("Game Loader error: $error")

sealed class GameLoaderError {
    object GLIncompatible : GameLoaderError()

    object Generic : GameLoaderError()

    /** Neither the emulator nor the device offers another way to draw. */
    object VulkanUnavailable : GameLoaderError()

    object LoadCore : GameLoaderError()

    object LoadGame : GameLoaderError()

    data class MissingAssets(
        val coreID: com.omnidroid.lib.library.CoreID,
    ) : GameLoaderError()

    object CoreUninstalled : GameLoaderError()

    /** The emulator is missing, and the player chose to download only on Wi-Fi. Null when its size is unknown. */
    data class WaitingForWifi(
        val downloadBytes: Long?,
    ) : GameLoaderError()

    object Saves : GameLoaderError()

    object UnsupportedArchitecture : GameLoaderError()

    data class MissingBiosFiles(
        val missingFiles: List<String>,
    ) : GameLoaderError()

    data class NotEnoughSpace(
        val requiredBytes: Long,
    ) : GameLoaderError()

    data class ArchiveError(
        val reason: String,
    ) : GameLoaderError()
}
