package com.example.repstride

import java.util.Calendar
import java.util.TimeZone

/** Same local Monday–Sunday window as the Home dashboard. */
object WidgetData {
    fun week(now: Long = System.currentTimeMillis(), zone: TimeZone = TimeZone.getDefault()): HistoryRange {
        val monday = Calendar.getInstance(zone).apply {
            timeInMillis = now
            set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
            add(Calendar.DAY_OF_MONTH, -((get(Calendar.DAY_OF_WEEK) + 5) % 7))
        }
        val start = monday.timeInMillis
        monday.add(Calendar.DAY_OF_MONTH, 7)
        return HistoryRange(start, monday.timeInMillis)
    }
    fun compact(record: ActivityRecord): String = record.run?.let {
        "${ActivityRecord.decimal(it.distanceKm)} km"
    } ?: record.workout!!.let {
        listOfNotNull(if (it.hasReps) "${it.actual} reps" else null,
            if (it.hasHolds) "${it.holdSeconds} sec" else null).joinToString(" · ")
    }
    /** Preserve old compact text API; newer widgets prioritise set counts for short named-session rows. */
    fun sessionCompact(record: ActivityRecord, short: Boolean): String {
        val workout = record.workout ?: return compact(record)
        val sets = "${workout.sets} sets"
        return if (short) sets else "$sets · ${compact(record)}"
    }
    fun weeklyStrengthText(summary: DashboardSummary): String = when {
        summary.repetitions > 0 -> "${summary.repetitions} reps"
        summary.holdSeconds > 0 -> "${summary.holdSeconds}s holds"
        else -> "0 reps"
    }
    fun sessionText(count: Int) = "$count ${if (count == 1) "session" else "sessions"}"
}
