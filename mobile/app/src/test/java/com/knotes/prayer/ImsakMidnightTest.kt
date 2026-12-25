package com.knotes.prayer

import org.junit.Assert.assertEquals
import org.junit.Test

/** Imsak and the middle of the night, against a Beirut calendar for 2026-12-25. */
class ImsakMidnightTest {

    private fun hm(h: Double): String {
        val m = Math.round(h * 60.0).toInt()
        return "%02d:%02d".format((m / 60) % 24, m % 60)
    }

    @Test
    fun beirutChristmasDay() {
        val t = PrayerTimes.compute(2026, 12, 25, 33.8938, 35.5018, 2.0, CalcMethod.JAFARI, AsrSchool.STANDARD)
        val fajr = t.getValue(Prayer.FAJR)
        assertEquals(fajr - 8 / 60.0, t.getValue(Prayer.IMSAK), 1e-9)
        // The middle of the night sits between Isha and the next Fajr. Beirut calendars printed
        // 05:13 / 05:21 / 06:41 / 11:38 / 14:17 for this day.
        assertEquals("06:41", hm(t.getValue(Prayer.SUNRISE)))
        assertEquals("11:38", hm(t.getValue(Prayer.DHUHR)))
        val mid = t.getValue(Prayer.MIDNIGHT)
        assert(mid > t.getValue(Prayer.ISHA) && mid < fajr + 24)
    }
}
