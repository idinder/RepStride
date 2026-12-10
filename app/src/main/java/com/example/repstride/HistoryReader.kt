package com.example.repstride

import androidx.room.withTransaction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** Bounded memory, read-only history. SQL narrows owner/date/cursor; JSON fields are decoded in batches. */
class HistoryReader(private val db: RepStrideDatabase, private val owner: String) {
    private val dao = db.activities()
    private val batchSize = 100
    private suspend fun rows(range: HistoryRange, after: HistoryCursor?): List<LocalActivityEntity> =
        if (after == null) dao.historyFirst(owner, range.from, range.until, batchSize)
        else dao.historyAfter(owner, range.from, range.until, after.time, after.id, batchSize)

    suspend fun page(filter: HistoryFilter, range: HistoryRange, after: HistoryCursor? = null, limit: Int = 50): HistoryPage = withContext(Dispatchers.IO) {
        require(limit in 1..100)
        db.withTransaction {
            val result = ArrayList<ActivityRecord>(limit + 1)
            var cursor = after
            while (result.size <= limit) {
                currentCoroutineContext().ensureActive()
                val batch = rows(range, cursor)
                if (batch.isEmpty()) break
                for (row in batch) {
                    val record = CloudLocalStore.decode(row)
                    if (filter.matches(record)) result.add(record)
                    if (result.size > limit) break
                }
                if (result.size > limit || batch.size < batchSize) break
                cursor = HistoryCursor(batch.last().savedAt, batch.last().recordId)
            }
            val visible = result.take(limit)
            HistoryPage(visible, if (result.size > limit) HistoryCursor.of(visible.last()) else null, dao.count(owner))
        }
    }

    /** Find only the most recent older record for each exercise/run type, independent of UI filters. */
    suspend fun previous(record: ActivityRecord): List<ActivityRecord> = withContext(Dispatchers.IO) {
        db.withTransaction {
            var cursor = HistoryCursor.of(record)
            val remaining = record.workout?.exercises?.map { it.input.name.lowercase() }?.toMutableSet() ?: mutableSetOf()
            val runType = record.run?.input?.type
            val matches = mutableListOf<ActivityRecord>()
            var finished = false
            while (!finished) {
                currentCoroutineContext().ensureActive()
                val batch = rows(HistoryRange(), cursor)
                if (batch.isEmpty()) break
                for (row in batch) {
                    val candidate = CloudLocalStore.decode(row)
                    if (runType != null) {
                        if (candidate.run?.input?.let { RunningAnalytics.comparable(requireNotNull(record.run).input, it) } == true) { matches.add(candidate); finished = true; break }
                    } else {
                        val found = candidate.workout?.exercises?.map { it.input.name.lowercase() }?.filter { it in remaining }.orEmpty()
                        if (found.isNotEmpty()) { matches.add(candidate); remaining.removeAll(found.toSet()) }
                        if (remaining.isEmpty()) { finished = true; break }
                    }
                }
                if (batch.size < batchSize) break
                cursor = HistoryCursor(batch.last().savedAt, batch.last().recordId)
            }
            matches.toList()
        }
    }
}
