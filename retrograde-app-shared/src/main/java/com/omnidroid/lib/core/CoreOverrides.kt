package com.omnidroid.lib.core

import android.content.SharedPreferences
import androidx.core.content.edit
import com.omnidroid.lib.library.CoreID
import com.omnidroid.lib.library.GameSystem
import com.omnidroid.lib.library.SystemCoreConfig
import com.omnidroid.lib.library.SystemID
import com.omnidroid.lib.library.db.entity.Game
import dagger.Lazy
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import timber.log.Timber

/**
 * Per-game core choices that win over the per-system one in [CoresSelection].
 *
 * Today this sends Game Boy Color MBC7 (tilt) cartridges, such as Kirby Tilt 'n' Tumble, to mGBA:
 * Gambatte refuses to load them, and mGBA feeds the libretro accelerometer into the cartridge.
 * The header is read once per game file and the answer kept in [preferences], not in the database.
 */
class CoreOverrides(
    private val preferencesFactory: Lazy<SharedPreferences>,
    private val readHeader: suspend (Game) -> ByteArray?,
) {
    private val preferences by lazy { preferencesFactory.get() }

    /** The core a game launches on: its override, or else the core selected for its system. */
    data class Choice(
        val coreConfig: SystemCoreConfig,
        val overridden: Boolean,
    )

    suspend fun choose(
        game: Game,
        system: GameSystem,
        coresSelection: CoresSelection,
    ): Choice =
        forGame(game, system)?.let { Choice(it, overridden = true) }
            ?: Choice(coresSelection.getCoreConfigForSystem(system), overridden = false)

    /** The core config this game must run on, or null to use the system's selected core. */
    suspend fun forGame(
        game: Game,
        system: GameSystem,
    ): SystemCoreConfig? {
        if (system.id !in TILT_SYSTEMS) return null
        val core = overrideCore(system.id, isTiltCartridge(game)) ?: return null
        return system.systemCoreConfigs.firstOrNull { it.coreID == core }
    }

    /** True when the game is an MBC7 cartridge, which needs the tilt sensor. */
    suspend fun isTiltCartridge(game: Game): Boolean =
        withContext(Dispatchers.IO) {
            val key = cacheKey(game)
            val signature = signature(game)
            preferences.getString(key, null)?.let { cached ->
                parseCached(cached, signature)?.let { return@withContext it }
            }

            val header =
                try {
                    readHeader(game)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    Timber.w(error, "Could not read the ROM header of %s", game.fileName)
                    null
                }
            if (header == null || header.size <= CARTRIDGE_TYPE_OFFSET) {
                // Not cached, so the next launch tries the header again.
                return@withContext isKnownTiltTitle(game.title) || isKnownTiltTitle(game.fileName)
            }
            val result = isMbc7Header(header)
            preferences.edit { putString(key, "$signature|${if (result) 1 else 0}") }
            result
        }

    companion object {
        /** Header byte that holds the cartridge type, and the MBC7 value there. */
        const val CARTRIDGE_TYPE_OFFSET = 0x147
        const val MBC7_CARTRIDGE_TYPE: Byte = 0x22

        /** Bytes [readHeader] needs to return: the header ends at 0x14F. */
        const val HEADER_LENGTH = 0x150

        private val TILT_SYSTEMS = setOf(SystemID.GBC)

        private const val KEY_PREFIX = "gb_mbc7_"

        /** Backup for when the file cannot be read: every MBC7 game that was released. */
        private val KNOWN_TILT_TITLES =
            listOf(
                "kirby tilt n tumble",
                "kirby tilt 'n' tumble",
                "koro koro kirby",
                "korokoro kirby",
                "command master",
            )

        fun isMbc7Header(header: ByteArray): Boolean =
            header.size > CARTRIDGE_TYPE_OFFSET && header[CARTRIDGE_TYPE_OFFSET] == MBC7_CARTRIDGE_TYPE

        fun isKnownTiltTitle(title: String?): Boolean {
            val normalized = title?.lowercase()?.replace(Regex("\\s+"), " ") ?: return false
            return KNOWN_TILT_TITLES.any { normalized.contains(it) }
        }

        /** The core a tilt cartridge needs on [systemID], or null when the selected core is fine. */
        fun overrideCore(
            systemID: SystemID,
            isTiltCartridge: Boolean,
        ): CoreID? = if (isTiltCartridge && systemID in TILT_SYSTEMS) CoreID.MGBA else null

        /**
         * Cores a console needs besides its selected one, because some of its games are sent to
         * them. They are downloaded and updated with the console.
         */
        fun companionCores(systemID: SystemID): List<CoreID> =
            when (systemID) {
                SystemID.GBC -> listOf(CoreID.GAMBATTE, CoreID.MGBA)
                else -> emptyList()
            }

        internal fun cacheKey(game: Game) = "$KEY_PREFIX${game.id}"

        /** Changes when the game's file changes, so a replaced ROM is read again. */
        internal fun signature(game: Game): String =
            listOf(game.fileUri, game.fileName, game.fileSize, game.fileLastModified)
                .joinToString("\u0000")
                .hashCode()
                .toString(16)

        internal fun parseCached(
            cached: String,
            signature: String,
        ): Boolean? {
            val parts = cached.split('|')
            if (parts.size != 2 || parts[0] != signature) return null
            return when (parts[1]) {
                "1" -> true
                "0" -> false
                else -> null
            }
        }
    }
}
