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
    val exerciseBests: List<ExerciseBest>, val recent: List<ActivityRecord>,
    val hybrid: HybridWeek = HybridWeek(),
    val strength: WeeklyStrength = WeeklyStrength()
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
                  zone: TimeZone = TimeZone.getDefault()): DashboardSummary =
        DashboardAccumulator(now, zone).also { a -> records.sortedByDescending { it.timestamp }.forEach(a::accept) }.finish()
}

/** Feed newest-first, using the same ordering as Room history. Retains only seven days,
 * three recent records, two run bests and per-exercise maxima, not lifetime JSON. */
class DashboardAccumulator(now: Long, zone: TimeZone = TimeZone.getDefault(), private val includeRecords: Boolean = true) {
    private val range = WidgetData.week(now, zone)
    private val boundaries = (0..7).map { offset -> Calendar.getInstance(zone).apply {
        timeInMillis = range.from; add(Calendar.DAY_OF_MONTH, offset)
    }.timeInMillis }
    private val days = Array(7) { DailyActivity(boundaries[it]) }
    private val hybrid = HybridWeekAccumulator(now, boundaries)
    private val strength = WeeklyStrengthAccumulator()
    private var sessions = 0; private var runSessions = 0; private var workoutSessions = 0
    private var sets = 0; private var duration = 0
    private var longest: ActivityRecord? = null; private var fastest: ActivityRecord? = null
    private val bests = linkedMapOf<String, ExerciseBest>()
    private val recent = mutableListOf<ActivityRecord>()

    fun accept(record: ActivityRecord) {
        if (recent.size < 3) recent.add(record)
        val run = record.run
        val workout = record.workout
        // Keep the historical dashboard's run/walk personal-best semantics for compatibility.
        if (includeRecords && run != null) {
            if (longest == null || run.input.distanceCentiKm > longest!!.run!!.input.distanceCentiKm) longest = record
            if (fastest == null || run.paceSeconds < fastest!!.run!!.paceSeconds) fastest = record
        }
        if (includeRecords) workout?.exercises?.forEach { e ->
            val key = e.input.name.trim().lowercase(Locale.ROOT)
            val prior = bests[key]
            val single = (e.input.actualReps.maxOrNull() ?: 0) * if (e.input.perLeg) 2 else 1
            val load = listOfNotNull(prior?.maxLoadCentiKg, e.input.loadsCentiKg.filterNotNull().maxOrNull()).maxOrNull()
            bests[key] = ExerciseBest(prior?.name ?: e.input.name, maxOf(prior?.sessionReps ?: 0, e.actual), maxOf(prior?.singleSetReps ?: 0, single), load)
        }
        if (record.timestamp !in range.from until range.until) return
        val index = (0..6).first { record.timestamp < boundaries[it + 1] }
        val old = days[index]
        days[index] = old.copy(distanceCentiKm = old.distanceCentiKm + (run?.input?.distanceCentiKm ?: 0),
            repetitions = old.repetitions + (workout?.actual ?: 0), holdSeconds = old.holdSeconds + (workout?.holdSeconds ?: 0))
        sessions++
        if (run != null) { runSessions++; duration += run.durationSeconds } else { workoutSessions++; sets += workout?.sets ?: 0 }
        hybrid.accept(record, index)
        strength.accept(record)
    }
    fun finish() = DashboardSummary(days.toList(), sessions, runSessions, workoutSessions, sets, duration,
        longest, fastest, bests.values.sortedBy { it.name.lowercase(Locale.ROOT) }, recent.toList(), hybrid.finish(), strength.finish())
}
