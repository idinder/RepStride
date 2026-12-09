package com.example.repstride

import java.util.TimeZone
import org.junit.Assert.*
import org.junit.Test

class DashboardWeekTest {
    private val zone = TimeZone.getTimeZone("Asia/Kuala_Lumpur")
    private fun date(y: Int, m: Int, d: Int, z: TimeZone = zone) = HistoryDay(y, m, d).calendar(z).timeInMillis

    @Test fun selectedWeekMatchesDashboardMondayThroughSunday() {
        val summary = DashboardCalculator.summarize(emptyList(), date(2026, 12, 9), zone)
        val range = HistoryRange.dashboardWeek(summary.days.first().date, summary.days.last().date, zone)
        assertEquals(date(2026, 12, 7), range.from)
        assertEquals(date(2026, 12, 14), range.until)
    }

    @Test fun sundayIsIncludedButNextMondayIsExcluded() {
        val summary = DashboardCalculator.summarize(emptyList(), date(2026, 12, 13), zone)
        val range = HistoryRange.dashboardWeek(summary.days.first().date, summary.days.last().date, zone)
        assertTrue(range.until - 1L in range.from until range.until)
        assertFalse(date(2026, 12, 14) in range.from until range.until)
        assertFalse(range.from - 1L in range.from until range.until)
    }

    @Test fun weekCanCrossCalendarYear() {
        val summary = DashboardCalculator.summarize(emptyList(), date(2027, 1, 1), zone)
        val range = HistoryRange.dashboardWeek(summary.days.first().date, summary.days.last().date, zone)
        assertEquals(date(2026, 12, 28), range.from)
        assertEquals(date(2027, 1, 4), range.until)
    }

    @Test fun daylightSavingWeekUsesCalendarBoundaries() {
        val z = TimeZone.getTimeZone("America/New_York")
        val summary = DashboardCalculator.summarize(emptyList(), date(2026, 3, 8, z), z)
        val range = HistoryRange.dashboardWeek(summary.days.first().date, summary.days.last().date, z)
        assertEquals(date(2026, 3, 2, z), range.from)
        assertEquals(date(2026, 3, 9, z), range.until)
        assertEquals(167L * 60 * 60 * 1000, range.until - range.from)
    }
}
