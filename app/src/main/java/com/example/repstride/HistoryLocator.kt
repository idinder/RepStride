package com.example.repstride

/** Read-only lookup by immutable ID, not title or date. Keeps existing keyset pagination. */
data class HistoryLocation(val page: HistoryPage, val cursors: List<HistoryCursor?>, val found: Boolean)

object HistoryLocator {
    suspend fun find(recordId: String, readPage: suspend (HistoryCursor?) -> HistoryPage): HistoryLocation {
        val first = readPage(null)
        val cursors = mutableListOf<HistoryCursor?>(null)
        var page = first
        while (true) {
            if (page.records.any { it.id == recordId }) return HistoryLocation(page, cursors.toList(), true)
            val next = page.next ?: break
            // A valid keyset reader always advances. Guard against a malformed/repeated cursor.
            if (next in cursors) break
            cursors.add(next)
            page = readPage(next)
        }
        return HistoryLocation(first, listOf(null), false)
    }
}
