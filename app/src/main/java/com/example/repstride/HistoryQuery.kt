package com.example.repstride

import java.util.Calendar
import java.util.TimeZone

/** Local calendar date, not a fixed 24-hour duration (handles DST). */
data class HistoryDay(val year: Int, val month: Int, val day: Int) {
    fun calendar(zone: TimeZone = TimeZone.getDefault()): Calendar = Calendar.getInstance(zone).apply {
        clear()
        isLenient = false
        set(year, month - 1, day, 0, 0, 0)
    }
    companion object {
        fun from(c: Calendar) = HistoryDay(c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH))
        fun at(timestamp: Long, zone: TimeZone = TimeZone.getDefault()) = from(Calendar.getInstance(zone).apply {
            timeInMillis = timestamp
        })
    }
}

data class HistoryRange(val from: Long = 0L, val until: Long = Long.MAX_VALUE) {
    init { require(from < until) { "Start date must not be after end date." } }
    companion object {
        /** Use the exact first and last dates shown by the dashboard, not a rolling seven-day window. */
        fun dashboardWeek(firstDay: Long, lastDay: Long, zone: TimeZone = TimeZone.getDefault()): HistoryRange =
            days(HistoryDay.at(firstDay, zone), HistoryDay.at(lastDay, zone), zone)

        fun days(start: HistoryDay?, end: HistoryDay?, zone: TimeZone = TimeZone.getDefault()): HistoryRange {
            val lower = start?.calendar(zone)?.timeInMillis ?: 0L
            val upper = end?.calendar(zone)?.apply { add(Calendar.DAY_OF_MONTH, 1) }?.timeInMillis ?: Long.MAX_VALUE
            return HistoryRange(lower, upper)
        }
    }
}

data class HistoryFilter(val label: String, val kind: Kind, val name: String = "") {
    enum class Kind { ALL, WORKOUT, RUN, EXERCISE, RUN_TYPE }
    fun matches(record: ActivityRecord): Boolean = when (kind) {
        Kind.ALL -> true
        Kind.WORKOUT -> !record.isRun
        Kind.RUN -> record.isRun
        Kind.EXERCISE -> record.workout?.exercises?.any { it.input.name.trim().equals(name, true) } == true
        Kind.RUN_TYPE -> record.run?.input?.type == name
    }
    companion object {
        val all = listOf(HistoryFilter("All activities", Kind.ALL), HistoryFilter("Calisthenics", Kind.WORKOUT), HistoryFilter("Running", Kind.RUN)) +
            ExerciseCatalog.names.map { HistoryFilter("Exercise: $it", Kind.EXERCISE, it) } +
            RunningCalculator.supportedRunTypes.map { HistoryFilter("Run: $it", Kind.RUN_TYPE, it) }
    }
}

enum class HistorySort(val label: String) {
    NEWEST("Newest first"), OLDEST("Oldest first"), DISTANCE("Distance (longest first)"), DURATION("Duration (longest first)");
    val runningOnly get() = this == DISTANCE || this == DURATION
    fun key(record: ActivityRecord): HistoryCursor = HistoryCursor(record.timestamp, record.id, when (this) {
        DISTANCE -> record.run?.input?.distanceCentiKm ?: 0
        DURATION -> record.run?.durationSeconds ?: 0
        else -> 0
    })
    /** Negative means a appears before b. Stable tie-breakers preserve equal-value records. */
    fun compare(a: HistoryCursor, b: HistoryCursor): Int {
        if (runningOnly) b.metric.compareTo(a.metric).takeIf { it != 0 }?.let { return it }
        val time = if (this == OLDEST) a.time.compareTo(b.time) else b.time.compareTo(a.time)
        return if (time != 0) time else if (this == OLDEST) a.id.compareTo(b.id) else b.id.compareTo(a.id)
    }
}
data class HistoryCursor(val time: Long, val id: String, val metric: Int = 0) {
    companion object { fun of(record: ActivityRecord) = HistoryCursor(record.timestamp, record.id) }
}
data class HistoryPage(val records: List<ActivityRecord>, val next: HistoryCursor?, val totalSaved: Int)
