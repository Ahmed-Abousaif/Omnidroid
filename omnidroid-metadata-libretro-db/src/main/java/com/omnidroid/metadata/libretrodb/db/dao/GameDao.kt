package com.omnidroid.metadata.libretrodb.db.dao

import androidx.room.Dao
import androidx.room.Query
import com.omnidroid.metadata.libretrodb.db.entity.CandidateRom
import com.omnidroid.metadata.libretrodb.db.entity.LibretroRom

@Dao
interface GameDao {
    @Query(
        """
        SELECT * FROM games
        WHERE system = :system AND crc32 = :crc
        LIMIT 1
        """,
    )
    suspend fun findBySystemAndCrc(
        system: String,
        crc: String,
    ): LibretroRom?

    @Query(
        """
        SELECT * FROM games
        WHERE system = :system AND serial = :serial
        ORDER BY CASE WHEN size = :size THEN 0 ELSE 1 END
        LIMIT 1
        """,
    )
    suspend fun findBySystemAndSerial(
        system: String,
        serial: String,
        size: Long,
    ): LibretroRom?

    @Query(
        """
        SELECT * FROM games
        WHERE system = :system AND code = :code
        ORDER BY CASE WHEN size = :size THEN 0 ELSE 1 END
        LIMIT 1
        """,
    )
    suspend fun findBySystemAndCode(
        system: String,
        code: String,
        size: Long,
    ): LibretroRom?

    @Query(
        """
        SELECT * FROM games
        WHERE system = :system AND romHash = :romHash
        LIMIT 1
        """,
    )
    suspend fun findBySystemAndRomHash(
        system: String,
        romHash: Long,
    ): LibretroRom?

    @Query(
        """
        SELECT * FROM games
        WHERE system = :system AND normalizedName = :normalized
        ORDER BY LENGTH(name), name
        LIMIT 1
        """,
    )
    suspend fun findByNormalizedName(
        system: String,
        normalized: String,
    ): LibretroRom?

    @Query(
        """
        SELECT * FROM games
        WHERE system = :system AND normalizedName LIKE :prefix || '%'
        ORDER BY normalizedName ASC
        LIMIT :limit
        """,
    )
    suspend fun findAllByNormalizedNamePrefix(
        system: String,
        prefix: String,
        limit: Int = 25,
    ): List<LibretroRom>

    @Query(
        """
        SELECT name, system, romHash, normalizedName, rawName FROM games
        WHERE system = :system AND normalizedName LIKE :token || '%'
        ORDER BY normalizedName ASC
        LIMIT :limit
        """,
    )
    suspend fun findCandidatesByTokenPrefix(
        system: String,
        token: String,
        limit: Int = 50,
    ): List<CandidateRom>

    @Query(
        """
        SELECT name, system, romHash, normalizedName, rawName FROM games
        WHERE system = :system AND normalizedName LIKE '% ' || :token || '%'
        ORDER BY normalizedName ASC
        LIMIT :limit
        """,
    )
    suspend fun findCandidatesByTokenWord(
        system: String,
        token: String,
        limit: Int = 50,
    ): List<CandidateRom>

    suspend fun findCandidatesByToken(
        system: String,
        token: String,
    ): List<CandidateRom> {
        val prefixMatches = findCandidatesByTokenPrefix(system, token, MAX_CANDIDATES)
        if (prefixMatches.size >= MAX_CANDIDATES) return prefixMatches
        val wordMatches = findCandidatesByTokenWord(system, token, MAX_CANDIDATES - prefixMatches.size)
        return (prefixMatches + wordMatches).distinctBy { it.name ?: it.rawName }
    }

    companion object {
        /** Enough for a long series, where the right title is easily past the first 50. */
        const val MAX_CANDIDATES = 200
    }
}
