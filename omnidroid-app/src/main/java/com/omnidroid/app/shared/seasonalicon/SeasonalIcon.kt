package com.omnidroid.app.shared.seasonalicon

import android.icu.util.IslamicCalendar
import android.icu.util.TimeZone
import java.util.Calendar
import java.util.GregorianCalendar

/**
 * Launcher icon variants. [aliasName] must match an `<activity-alias>` in AndroidManifest.xml.
 * Never rename a shipped alias. DEFAULT deliberately keeps the old MainActivity component name so
 * home-screen shortcuts created before seasonal icons existed keep working.
 */
enum class SeasonalIcon(
    val aliasName: String,
) {
    DEFAULT("com.omnidroid.app.mobile.feature.main.MainActivity"),
    CHRISTMAS("com.omnidroid.app.LauncherChristmas"),
    HALLOWEEN("com.omnidroid.app.LauncherHalloween"),
    RAMADAN("com.omnidroid.app.LauncherRamadan"),
}

object SeasonalIconRules {
    /** Eid al-Fitr is celebrated on the first three days of Shawwal. */
    private const val EID_AL_FITR_DAYS = 3

    /**
     * Icon for a civil (Gregorian) date. [month] is 1-12.
     *
     * - Ramadan: every day of Ramadan plus Eid al-Fitr (1-3 Shawwal). Wins over overlaps.
     * - Christmas: Dec 1 through Jan 1.
     * - Halloween: all of October.
     */
    fun iconFor(
        year: Int,
        month: Int,
        day: Int,
    ): SeasonalIcon =
        when {
            isRamadanOrEid(year, month, day) -> SeasonalIcon.RAMADAN
            month == 12 || (month == 1 && day == 1) -> SeasonalIcon.CHRISTMAS
            month == 10 -> SeasonalIcon.HALLOWEEN
            else -> SeasonalIcon.DEFAULT
        }

    fun iconFor(calendar: Calendar): SeasonalIcon =
        iconFor(
            calendar.get(Calendar.YEAR),
            calendar.get(Calendar.MONTH) + 1,
            calendar.get(Calendar.DAY_OF_MONTH),
        )

    internal fun isRamadanOrEid(
        year: Int,
        month: Int,
        day: Int,
    ): Boolean {
        // Evaluate the civil date at noon UTC so the device time zone can't shift the day.
        val utc = java.util.TimeZone.getTimeZone("UTC")
        val civil =
            GregorianCalendar(utc).apply {
                clear()
                set(year, month - 1, day, 12, 0, 0)
            }
        val islamic =
            IslamicCalendar(TimeZone.getTimeZone("UTC")).apply {
                calculationType = IslamicCalendar.CalculationType.ISLAMIC_UMALQURA
                timeInMillis = civil.timeInMillis
            }
        val islamicMonth = islamic.get(IslamicCalendar.MONTH)
        val islamicDay = islamic.get(IslamicCalendar.DAY_OF_MONTH)
        return islamicMonth == IslamicCalendar.RAMADAN ||
            (islamicMonth == IslamicCalendar.SHAWWAL && islamicDay <= EID_AL_FITR_DAYS)
    }
}
