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

    suspend fun page(filter: HistoryFilter, range: HistoryRange, after: HistoryCursor? = null, limit: Int = 50, sort: HistorySort = HistorySort.NEWEST): HistoryPage = withContext(Dispatchers.IO) {
        require(limit in 1..100)
        db.withTransaction {
            if (sort != HistorySort.NEWEST) return@withTransaction sortedPage(filter, range, after, limit, sort)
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

    /** Scan bounded batches; keep just limit+1 best candidates. No JSON SQL extension required. */
    private suspend fun sortedPage(filter: HistoryFilter, range: HistoryRange, after: HistoryCursor?, limit: Int, sort: HistorySort): HistoryPage {
        val comparator = Comparator<ActivityRecord> { a, b -> sort.compare(sort.key(a), sort.key(b)) }
        val best = java.util.PriorityQueue<ActivityRecord>(limit + 1, comparator.reversed())
        var scan: HistoryCursor? = null
        while (true) {
            currentCoroutineContext().ensureActive()
            val batch = rows(range, scan)
            if (batch.isEmpty()) break
            for (row in batch) {
                val record = CloudLocalStore.decode(row)
                if ((!sort.runningOnly || record.isRun) && filter.matches(record) && (after == null || sort.compare(sort.key(record), after) > 0)) {
                    best.add(record)
                    if (best.size > limit + 1) best.poll()
                }
            }
            if (batch.size < batchSize) break
            scan = HistoryCursor(batch.last().savedAt, batch.last().recordId)
        }
        val ordered = best.toList().sortedWith(comparator)
        val visible = ordered.take(limit)
        return HistoryPage(visible, if (ordered.size > limit) sort.key(visible.last()) else null, dao.count(owner))
    }

    /** One consistent local snapshot; only bounded batches and summary state are retained. */
    suspend fun dashboard(now: Long, zone: java.util.TimeZone, weeklyOnly: Boolean = false): DashboardSummary = withContext(Dispatchers.IO) {
        db.withTransaction {
            val accumulator = DashboardAccumulator(now, zone, includeRecords = !weeklyOnly)
            val range = if (weeklyOnly) WidgetData.week(now, zone) else HistoryRange()
            var cursor: HistoryCursor? = null
            while (true) {
                currentCoroutineContext().ensureActive()
                val batch = rows(range, cursor)
                for (row in batch) {
                    currentCoroutineContext().ensureActive()
                    accumulator.accept(CloudLocalStore.decode(row))
                }
                if (batch.size < batchSize) break
                cursor = HistoryCursor(batch.last().savedAt, batch.last().recordId)
            }
            val summary = accumulator.finish()
            if (weeklyOnly) summary.copy(recent = dao.page(owner, 3, 0).map { CloudLocalStore.decode(it) }) else summary
        }
    }

    /** Consistent local snapshot; keyset batches avoid loading lifetime JSON into memory. */
    suspend fun runningProgress(range: HistoryRange, now: Long, zone: java.util.TimeZone, type: String?, group: IntervalGroup?): RunningProgressSnapshot = withContext(Dispatchers.IO) {
        db.withTransaction {
            val accumulator = RunningProgressAccumulator(range, now, zone, type, group)
            var cursor: HistoryCursor? = null
            while (true) {
                currentCoroutineContext().ensureActive()
                val batch = rows(range, cursor)
                for (row in batch) { currentCoroutineContext().ensureActive(); accumulator.accept(CloudLocalStore.decode(row)) }
                if (batch.size < batchSize) break
                cursor = HistoryCursor(batch.last().savedAt, batch.last().recordId)
            }
            accumulator.finish()
        }
    }

    /** Read-only strength analytics, using the same consistent profile-scoped batch scan. */
    suspend fun strengthProgress(range: HistoryRange, zone: java.util.TimeZone, key: StrengthExerciseKey?, load: Int?): StrengthProgressSnapshot = withContext(Dispatchers.IO) {
        db.withTransaction {
            val accumulator = StrengthProgressAccumulator(range, zone, key, load)
            var cursor: HistoryCursor? = null
            while (true) {
                currentCoroutineContext().ensureActive()
                val batch = rows(range, cursor)
                for (row in batch) { currentCoroutineContext().ensureActive(); accumulator.accept(CloudLocalStore.decode(row)) }
                if (batch.size < batchSize) break
                cursor = HistoryCursor(batch.last().savedAt, batch.last().recordId)
            }
            accumulator.finish()
        }
    }

    /** Find only the most recent older record for each exercise/run type, independent of UI filters. */
    /** Find a comparable whole workout, even when more recent individual exercises differ. */
    suspend fun previousStrengthSession(record: ActivityRecord): ActivityRecord? = withContext(Dispatchers.IO) {
        val workout = record.workout ?: return@withContext null
        db.withTransaction {
            var cursor = HistoryCursor.of(record)
            while(true) {
                currentCoroutineContext().ensureActive()
                val batch = rows(HistoryRange(),cursor)
                if(batch.isEmpty()) break
                for(row in batch) {
                    val candidate=CloudLocalStore.decode(row)
                    if(candidate.id!=record.id && candidate.timestamp<record.timestamp && candidate.workout?.let { StrengthHistory.comparablePlan(it,workout) }==true) return@withTransaction candidate
                }
                if(batch.size<batchSize) break
                cursor=HistoryCursor(batch.last().savedAt,batch.last().recordId)
            }
            null
        }
    }

    suspend fun previous(record: ActivityRecord): List<ActivityRecord> = withContext(Dispatchers.IO) {
        db.withTransaction {
            var cursor = HistoryCursor.of(record)
            val remaining = record.workout?.exercises?.map { it.input }?.toMutableList() ?: mutableListOf()
            val runType = record.run?.input?.type
            val matches = mutableListOf<ActivityRecord>()
            var finished = false
            while (!finished) {
                currentCoroutineContext().ensureActive()
                val batch = rows(HistoryRange(), cursor)
                if (batch.isEmpty()) break
                for (row in batch) {
                    val candidate = CloudLocalStore.decode(row)
                    if (candidate.id == record.id) continue
                    if (runType != null) {
                        if (candidate.run?.input?.let { RunningAnalytics.comparable(requireNotNull(record.run).input, it) } == true) { matches.add(candidate); finished = true; break }
                    } else {
                        val found = if (candidate.timestamp < record.timestamp) remaining.filter { now -> candidate.workout?.exercises?.any { StrengthProgression.sameVariation(it.input,now) } == true } else emptyList()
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
