package com.omnidroid.app.shared.seasonalicon

import com.omnidroid.app.shared.seasonalicon.SeasonalIcon.CHRISTMAS
import com.omnidroid.app.shared.seasonalicon.SeasonalIcon.DEFAULT
import com.omnidroid.app.shared.seasonalicon.SeasonalIcon.HALLOWEEN
import com.omnidroid.app.shared.seasonalicon.SeasonalIcon.RAMADAN
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Calendar
import java.util.GregorianCalendar
import java.util.TimeZone

// Robolectric provides android.icu (IslamicCalendar) on the JVM.
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], manifest = Config.NONE)
class SeasonalIconRulesTest {
    private fun icon(
        y: Int,
        m: Int,
        d: Int,
    ) = SeasonalIconRules.iconFor(y, m, d)

    /** Gregorian (month, day) pairs in [year] that get the Ramadan icon, in order. */
    private fun ramadanDays(year: Int): List<Pair<Int, Int>> {
        val cal =
            GregorianCalendar(TimeZone.getTimeZone("UTC")).apply {
                clear()
                set(year, 0, 1)
            }
        val days = mutableListOf<Pair<Int, Int>>()
        while (cal.get(Calendar.YEAR) == year) {
            val m = cal.get(Calendar.MONTH) + 1
            val d = cal.get(Calendar.DAY_OF_MONTH)
            if (icon(year, m, d) == RAMADAN) days += m to d
            cal.add(Calendar.DAY_OF_MONTH, 1)
        }
        return days
    }

    @Test fun christmasRunsFromDecemberFirstThroughJanuaryFirst() {
        assertEquals(DEFAULT, icon(2026, 11, 30))
        assertEquals(CHRISTMAS, icon(2026, 12, 1))
        assertEquals(CHRISTMAS, icon(2026, 12, 25))
        assertEquals(CHRISTMAS, icon(2026, 12, 31))
        assertEquals(CHRISTMAS, icon(2027, 1, 1))
        assertEquals(DEFAULT, icon(2027, 1, 2))
    }

    @Test fun halloweenCoversAllOfOctober() {
        assertEquals(DEFAULT, icon(2026, 9, 30))
        assertEquals(HALLOWEEN, icon(2026, 10, 1))
        assertEquals(HALLOWEEN, icon(2026, 10, 31))
        assertEquals(DEFAULT, icon(2026, 11, 1))
    }

    @Test fun ramadanPlusEidIsOneContiguousWindowOf32Or33Days() {
        for (year in 2027..2029) {
            val days = ramadanDays(year)
            // 29 or 30 days of Ramadan + 3 days of Eid al-Fitr.
            assertTrue("$year: ${days.size} days", days.size in 32..33)
            val first = GregorianCalendar(year, days.first().first - 1, days.first().second)
            val last = GregorianCalendar(year, days.last().first - 1, days.last().second)
            val span = ((last.timeInMillis - first.timeInMillis) / 86_400_000L).toInt() + 1
            assertEquals("$year window is not contiguous", days.size, span)
        }
    }

    @Test fun ramadan2027StartsEarlyFebruary() {
        val days = ramadanDays(2027)
        val (m, d) = days.first()
        assertEquals(2, m)
        assertTrue("starts Feb $d", d in 6..10)
        assertEquals(DEFAULT, icon(2027, 1, 20))
        assertEquals(DEFAULT, icon(2027, 4, 1))
    }

    @Test fun ramadanWinsWhenItOverlapsChristmas() {
        // Ramadan 1452 AH begins in late December 2030.
        assertEquals(RAMADAN, icon(2030, 12, 28))
        assertEquals(CHRISTMAS, icon(2030, 12, 5))
    }
}
