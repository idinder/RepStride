package com.example.repstride

import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

data class DailyActivity(val date: Long, val distanceCentiKm: Int = 0, val repetitions: Int = 0, val holdSeconds: Int = 0)
data class ExerciseBest(val name: String, val sessionReps: Int, val singleSetReps: Int, val maxLoadCentiKg: Int? = null) { val unit get() = if (ExerciseUnits.timed(name)) "sec" else "reps" }
data class DashboardSummary(
    val days: List<DailyActivity>, val sessions: Int, val runSessions: Int,
    val workoutSessions: Int, val sets: Int, val durationSeconds: Int,
    val longestRun: ActivityRecord?, val fastestRun: ActivityRecord?,
    val exerciseBests: List<ExerciseBest>, val recent: List<ActivityRecord>
) {
    val distanceCentiKm get() = days.sumOf { it.distanceCentiKm }
    val distanceKm get() = distanceCentiKm / 100.0
    val holdSeconds get() = days.sumOf { it.holdSeconds }
    val repetitions get() = days.sumOf { it.repetitions }
    val averagePaceSeconds: Double? get() = if (distanceCentiKm == 0) null else durationSeconds / distanceKm
}

/** Pure Kotlin. Calendar handles local day boundaries, including daylight-saving changes. */
object DashboardCalculator {
    fun summarize(records: List<ActivityRecord>, now: Long = System.currentTimeMillis(),
                  zone: TimeZone = TimeZone.getDefault()): DashboardSummary {
        val monday = Calendar.getInstance(zone).apply {
            timeInMillis = now
            set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
            add(Calendar.DAY_OF_MONTH, -((get(Calendar.DAY_OF_WEEK) + 5) % 7))
        }
        val boundaries = (0..7).map { offset ->
            (monday.clone() as Calendar).apply { add(Calendar.DAY_OF_MONTH, offset) }.timeInMillis
        }
        val ordered = records.sortedByDescending { it.timestamp }
        val week = ordered.filter { it.timestamp >= boundaries.first() && it.timestamp < boundaries.last() }
        val days = (0..6).map { index ->
            val daily = week.filter { it.timestamp >= boundaries[index] && it.timestamp < boundaries[index + 1] }
            DailyActivity(boundaries[index], daily.sumOf { it.run?.input?.distanceCentiKm ?: 0 },
                daily.sumOf { it.workout?.actual ?: 0 }, daily.sumOf { it.workout?.holdSeconds ?: 0 })
        }
        val runs = ordered.filter { it.isRun }
        val bests = ordered.flatMap { it.workout?.exercises.orEmpty() }
            .groupBy { it.input.name.trim().lowercase(Locale.ROOT) }
            .values.map { entries -> ExerciseBest(entries.first().input.name,
                entries.maxOf { it.actual }, entries.maxOf { (it.input.actualReps.maxOrNull() ?: 0) * if (it.input.perLeg) 2 else 1 },
                entries.flatMap { it.input.loadsCentiKg }.filterNotNull().maxOrNull()) }
            .sortedBy { it.name.lowercase(Locale.ROOT) }
        return DashboardSummary(days, week.size, week.count { it.isRun }, week.count { !it.isRun },
            week.sumOf { it.workout?.sets ?: 0 }, week.sumOf { it.run?.durationSeconds ?: 0 },
            runs.maxByOrNull { it.run!!.input.distanceCentiKm }, runs.minByOrNull { it.run!!.paceSeconds },
            bests, ordered.take(3))
    }
}
