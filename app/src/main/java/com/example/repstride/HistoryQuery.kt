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
    }
}

data class HistoryRange(val from: Long = 0L, val until: Long = Long.MAX_VALUE) {
    init { require(from < until) { "Start date must not be after end date." } }
    companion object {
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
            listOf("Push-up", "Pull-up", "Chin-up", "Dip", "Squat", "Lunge", "Sit-up", "Leg raise", "Australian pull-up", "Diamond push-up", "Plank", "Hollow Body Hold", "Pike Push-up", "Calf Raises").map { HistoryFilter("Exercise: $it", Kind.EXERCISE, it) } +
            RunningCalculator.runTypes.map { HistoryFilter("Run: $it", Kind.RUN_TYPE, it) }
    }
}

data class HistoryCursor(val time: Long, val id: String) {
    companion object { fun of(record: ActivityRecord) = HistoryCursor(record.timestamp, record.id) }
}
data class HistoryPage(val records: List<ActivityRecord>, val next: HistoryCursor?, val totalSaved: Int)
