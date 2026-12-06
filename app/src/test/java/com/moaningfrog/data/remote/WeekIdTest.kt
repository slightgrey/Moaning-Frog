package com.moaningfrog.data.remote

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.Instant
import java.time.ZoneOffset

class WeekIdTest {
    private fun ms(iso: String) = Instant.parse(iso).toEpochMilli()

    @Test
    fun weeksStartOnMondayUtc() {
        val sunday = WeekId.of(ms("2026-12-06T23:59:59Z"))
        val monday = WeekId.of(ms("2026-12-07T00:00:00Z"))
        assertEquals(sunday + 1, monday)
        assertEquals(monday, WeekId.of(ms("2026-12-13T23:59:59Z")))
    }

    @Test
    fun startIsAMondayMidnight() {
        val week = WeekId.of(ms("2026-12-09T15:00:00Z"))
        val start = Instant.ofEpochMilli(WeekId.startMs(week)).atZone(ZoneOffset.UTC)
        assertEquals(DayOfWeek.MONDAY, start.dayOfWeek)
        assertEquals(0, start.hour)
        assertEquals(week, WeekId.of(WeekId.startMs(week)))
        assertEquals(week + 1, WeekId.of(WeekId.endMs(week)))
    }

    @Test
    fun epochWeekIsZeroAndBeforeItIsNegative() {
        assertEquals(0L, WeekId.of(0))
        assertEquals(1L, WeekId.of(ms("1970-01-05T00:00:00Z")))
        assertTrue(WeekId.of(ms("1969-12-28T12:00:00Z")) < 0)
    }

    @Test
    fun resetCountdownText() {
        assertEquals("Resets in 1d 0h", WeekId.resetsIn(ms("2026-12-06T00:00:00Z")))
        assertEquals("Resets in 5h 30m", WeekId.resetsIn(ms("2026-12-06T18:30:00Z")))
        assertEquals("Resets in 1m", WeekId.resetsIn(ms("2026-12-06T23:59:30Z")))
        assertEquals("Resets in 7d 0h", WeekId.resetsIn(ms("2026-12-07T00:00:00Z")))
    }
}
