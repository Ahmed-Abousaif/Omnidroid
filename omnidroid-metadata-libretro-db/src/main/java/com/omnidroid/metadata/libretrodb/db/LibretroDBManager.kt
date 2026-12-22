package com.omnidroid.metadata.libretrodb.db

import android.content.Context
import androidx.room.Room
import androidx.room.RoomDatabase
import com.omnidroid.metadata.libretrodb.detect.LibretroDetectDatabase

class LibretroDBManager(
    private val context: Context,
) {
    companion object {
        private const val DB_NAME = "libretro-db"
        private const val DETECT_NAME = "libretro-detect"
    }

    val dbInstance: LibretroDatabase by lazy {
        Room
            .databaseBuilder(context, LibretroDatabase::class.java, DB_NAME)
            // Installing a console's database attaches its file. On a WAL database Android reopens the
            // connection for that, which drops Room's temporary change log and crashes the next observer.
            .setJournalMode(RoomDatabase.JournalMode.TRUNCATE)
            .addMigrations(LibretroDatabase.CATALOG_SEED_MIGRATION)
            .fallbackToDestructiveMigration()
            .build()
    }

    /** Size of the merged game database that every console's database is imported into. */
    fun databaseFileBytes(): Long = context.getDatabasePath(DB_NAME).length()

    val detectInstance: LibretroDetectDatabase by lazy {
        Room
            .databaseBuilder(context, LibretroDetectDatabase::class.java, DETECT_NAME)
            .createFromAsset("libretro-detect.sqlite")
            .fallbackToDestructiveMigration()
            .build()
    }
}
