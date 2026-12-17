package com.omnidroid.app.shared.covers

import android.content.Context
import com.omnidroid.app.OmnidroidApplication
import com.omnidroid.app.shared.library.ArtworkEnrichmentWork
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object CoverRefetch {
    /**
     * Downloads every automatic cover again. Covers the user set by hand, and games they matched by
     * hand, are left alone. Returns how many games will be fetched again.
     */
    suspend fun refetchAutomaticCovers(context: Context): Int =
        withContext(Dispatchers.IO) {
            val application = context.applicationContext as OmnidroidApplication
            val dao = application.retrogradeDb.catalogDao()
            val gameIds = dao.automaticGameIds()
            val cache = CoverUtils.coverCache(application)
            gameIds.forEach(cache::clearGame)
            dao.clearArtworkAttempts()
            dao.resetLookupRetries()
            // Covers already on screen would otherwise keep showing from memory.
            CoverUtils.trimMemory(application)
            ArtworkEnrichmentWork.schedule(application, reset = true, restart = true)
            gameIds.size
        }
}
