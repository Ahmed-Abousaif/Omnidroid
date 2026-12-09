package com.omnidroid.app.mobile.feature.profile

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class, manifest = Config.NONE)
class SessionStreakDayTest {
    private val day = TimeUnit.DAYS.toMillis(1)

    @Test
    fun creditsTheDayTheSessionWasPlayedNotTheDayItWasRecorded() {
        val store = UserProfileStore(ApplicationProvider.getApplicationContext())
        val now = System.currentTimeMillis()

        // Played two days ago, then a session that ended yesterday but is recorded today.
        store.recordSessionStreak(playedAt = now - 2 * day, commit = true)
        store.recordSessionStreak(playedAt = now - day, commit = true)
        assertEquals(2, store.getCurrentStreak())

        // A later session on the same day as the last one does not count twice.
        store.recordSessionStreak(playedAt = now - day, commit = true)
        assertEquals(2, store.getCurrentStreak())
    }
}
