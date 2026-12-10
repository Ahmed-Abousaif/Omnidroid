package com.omnidroid.metadata.libretrodb

import com.omnidroid.lib.library.metadata.catalog.CatalogGame

/** One cover candidate from an explicit online search. */
data class CoverSearchResult(
    val title: String,
    val coverUrl: String,
    val score: Int,
    val catalogMatch: CatalogGame? = null,
)
