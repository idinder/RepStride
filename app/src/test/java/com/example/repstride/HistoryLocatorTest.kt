package com.example.repstride

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class HistoryLocatorTest {
    private fun record(id: String) = ActivityRecord(id = id, timestamp = 123L,
        run = RunningCalculator.analyze(RunInput("Easy run", 500, 40, 0, null)))
    private val first = record("first")
    private val second = record("second")
    private val last = record("last")
    private val cursor = HistoryCursor.of(second)
    private val initial = HistoryPage(listOf(first, second), cursor, 3)
    private val later = HistoryPage(listOf(last), null, 3)

    @Test fun selectsExactIdEvenWithSameTitleAndTimestamp() = runBlocking {
        var reads = 0
        val result = HistoryLocator.find("second") { reads++; initial }
        assertTrue(result.found)
        assertEquals(listOf<HistoryCursor?>(null), result.cursors)
        assertEquals(1, reads)
        assertEquals("second", result.page.records.single { it.id == "second" }.id)
    }
    @Test fun findsActivityOnLaterPageAndKeepsPreviousCursor() = runBlocking {
        val result = HistoryLocator.find("last") { if (it == null) initial else later }
        assertTrue(result.found)
        assertEquals(listOf(null, cursor), result.cursors)
        assertEquals(later, result.page)
    }
    @Test fun missingActivityReturnsFirstPage() = runBlocking {
        val result = HistoryLocator.find("deleted") { if (it == null) initial else later }
        assertFalse(result.found)
        assertEquals(initial, result.page)
        assertEquals(listOf<HistoryCursor?>(null), result.cursors)
    }
    @Test fun emptyHistoryIsSafe() = runBlocking {
        val empty = HistoryPage(emptyList(), null, 0)
        val result = HistoryLocator.find("missing") { empty }
        assertFalse(result.found)
        assertEquals(empty, result.page)
    }
    @Test fun repeatedCursorStopsLookup() = runBlocking {
        var reads = 0
        val result = HistoryLocator.find("missing") { reads++; initial }
        assertFalse(result.found)
        assertEquals(2, reads)
    }
}
