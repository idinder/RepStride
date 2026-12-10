package com.example.repstride

import java.util.Locale
import java.util.UUID
import kotlin.math.abs
import kotlin.math.roundToInt

/** The original validated inputs are retained; outputs are calculated from them on retrieval. */
data class ActivityRecord(
    val id: String = UUID.randomUUID().toString(),
    val timestamp: Long = System.currentTimeMillis(),
    val workout: WorkoutResult? = null,
    val run: RunResult? = null,
    val revisionTrail: List<String> = emptyList()
) {
    init { require((workout == null) != (run == null)); require(id.isNotBlank() && timestamp > 0); RevisionLineage.validate(revisionTrail); require(revisionTrail.isEmpty() || run != null) }
    val isRun: Boolean get() = run != null
    val title: String get() = run?.input?.type
        ?: workout!!.exercises.joinToString(" + ") { it.input.name.trim() }
    val summary: String get() = run?.let { "${decimal(it.distanceKm)} km • ${RunningCalculator.paceText(it.paceSeconds)} min/km" + (it.input.avgHr?.let { hr -> " • $hr bpm avg" } ?: "") }
        ?: workout!!.let { "${it.exercises.size} exercise(s) • ${it.sets} sets" + (if (it.hasReps) " • ${it.actual} reps" else "") + (if (it.hasHolds) " • ${it.holdSeconds} sec holds" else "") }
    fun details(): String = run?.let {
        "Distance: ${decimal(it.distanceKm)} km\nDuration: ${it.input.minutes}m ${it.input.seconds}s\n" +
        "Average pace: ${RunningCalculator.paceText(it.paceSeconds)} min/km\nAverage speed: ${decimal(it.speedKmh)} km/h" + it.effortText()
    } ?: workout!!.let { w ->
        "${w.totalsText()}\n\n${w.breakdownText()}"
    }
    companion object {
        fun decimal(v: Double) = String.format(Locale.US, "%.2f", v)
        fun percent(v: Double) = String.format(Locale.US, "%.1f%%", v)
    }
}

/** All comparisons are descriptive, not claims about training quality. */
object ActivityComparison {
    fun describe(current: ActivityRecord, earlier: List<ActivityRecord>): String {
        val previous = earlier.filter { it.id != current.id }
        current.run?.let { now ->
            val before = previous.firstNotNullOfOrNull { it.run?.takeIf { r -> RunningAnalytics.comparable(now.input, r.input) } }
                ?: return if (now.input.type == "Interval run") "No earlier interval with an equivalent recorded configuration." else "First saved ${now.input.type.lowercase()} record."
            if (now.input.type == "Interval run") {
                val oldWork = before.intervalStats?.weightedPace?.takeUnless { it.partial }
                val newWork = now.intervalStats?.weightedPace?.takeUnless { it.partial }
                return buildString {
                    if(oldWork==null || newWork==null) append("Equivalent interval configuration found. Complete work-pace data is unavailable for comparison.")
                    else { val delta=(oldWork.value-newWork.value).roundToInt(); append(if(delta==0) "Recorded average work pace unchanged (to the nearest second)." else "Average work pace: ${RunningCalculator.paceText(abs(delta).toDouble())} min/km ${if(delta>0) "faster" else "slower"} than the previous equivalent workout.") }
                    val a=before.intervalStats; val b=now.intervalStats
                    val ac=before.input.details?.interval; val bc=now.input.details?.interval
                    if(ac!=null && bc!=null) append("\nCompleted rounds: ${ac.completedRounds}/${ac.plannedRounds} → ${bc.completedRounds}/${bc.plannedRounds}")
                    fun compareMetric(label:String, old:Double?, new:Double?, unit:String) { if(old!=null && new!=null) append("\n$label: ${ActivityRecord.decimal(old)} → ${ActivityRecord.decimal(new)} $unit") }
                    compareMetric("Average work HR",a?.weightedWorkHr?.takeUnless { it.partial }?.value,b?.weightedWorkHr?.takeUnless { it.partial }?.value,"bpm")
                    compareMetric("Pace deterioration",a?.deteriorationPercent,b?.deteriorationPercent,"%")
                    // CV requires complete observed pace coverage for comparable consistency.
                    if(ac!=null && bc!=null && before.input.details?.intervals?.count { it.work.resolvedPace!=null }==ac.completedRounds && now.input.details?.intervals?.count { it.work.resolvedPace!=null }==bc.completedRounds) compareMetric("Pace variation",a?.paceCvPercent,b?.paceCvPercent,"%")
                    compareMetric("Session RPE",before.input.rpe?.toDouble(),now.input.rpe?.toDouble(),"/10")
                    append("\nDifferences describe recorded performance, not guaranteed fitness changes.")
                }
            }
            val delta = (before.paceSeconds - now.paceSeconds).roundToInt()
            val pace = if (delta == 0) "Recorded pace unchanged (to the nearest second)."
            else "Recorded pace: ${RunningCalculator.paceText(abs(delta).toDouble())} min/km ${if (delta > 0) "faster" else "slower"} than previous ${now.input.type.lowercase()}."
            return "Previous: ${ActivityRecord.decimal(before.distanceKm)} km • ${before.input.minutes}m ${before.input.seconds}s" + before.effortText() + "\n$pace"
        }
        return current.workout!!.exercises.joinToString("\n") { now ->
            val before = previous.firstNotNullOfOrNull { record -> record.workout?.exercises?.firstOrNull { it.input.name.equals(now.input.name, ignoreCase = true) } }
            if (before == null) "${now.input.name}: first saved record."
            else {
                val delta = now.actual - before.actual
                val comparison = if (delta == 0) "${now.input.name}: same ${if (now.input.timed) "hold duration" else "repetitions"} as previous record."
                else "${now.input.name}: ${ActivityRecord.percent(abs(delta) * 100.0 / before.actual)} ${if (delta > 0) "more" else "fewer"} ${if (now.input.timed) "hold seconds" else "repetitions"} than previous record."
                "${now.input.name} — previous: ${before.input.setsText()}\n$comparison"
            }
        }
    }
}
