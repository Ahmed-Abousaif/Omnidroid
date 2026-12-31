package com.omnidroid.app.shared.library

import android.app.Application
import android.database.sqlite.SQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import com.omnidroid.metadata.libretrodb.db.LibretroDBManager
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, manifest = Config.NONE)
class ConsoleDatabaseTest {
    @Test
    fun installedDatabasesCanBeWatchedAfterOneWasAttached() =
        runBlocking {
            val context = ApplicationProvider.getApplicationContext<Application>()
            val file = context.getDatabasePath("slice.sqlite").apply { parentFile?.mkdirs() }
            SQLiteDatabase.openOrCreateDatabase(file, null).close()
            val database = LibretroDBManager(context).dbInstance
            try {
                database.openHelper.writableDatabase.run {
                    execSQL("ATTACH DATABASE '${file.path}' AS slice")
                    execSQL("DETACH DATABASE slice")
                }
                val installed = database.sliceDao().observeAll()
                assertTrue(installed.first().isEmpty())
            } finally {
                database.close()
            }
        }
}
