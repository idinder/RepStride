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
    val run: RunResult? = null
) {
    init { require((workout == null) != (run == null)); require(id.isNotBlank() && timestamp > 0) }
    val isRun: Boolean get() = run != null
    val title: String get() = run?.input?.type ?: "Calisthenics workout"
    val summary: String get() = run?.let { "${decimal(it.distanceKm)} km • ${RunningCalculator.paceText(it.paceSeconds)} min/km" }
        ?: workout!!.let { "${it.exercises.size} exercise(s) • ${it.sets} sets • ${it.actual} reps" }
    fun details(): String = run?.let {
        "Distance: ${decimal(it.distanceKm)} km\nDuration: ${it.input.minutes}m ${it.input.seconds}s\n" +
        "Average pace: ${RunningCalculator.paceText(it.paceSeconds)} min/km\nAverage speed: ${decimal(it.speedKmh)} km/h\n" +
        "Target: ${decimal(it.targetKm)} km\nRemaining: ${decimal(it.remainingKm)} km\n" +
        "Goal completion: ${percent(it.completion)}\n${it.status}"
    } ?: workout!!.let { w ->
        "Exercises: ${w.exercises.size}\nCompleted sets: ${w.sets}\nTotal repetitions: ${w.actual}\n" +
        "Target repetitions: ${w.target}\nRemaining reps across exercises: ${w.remaining}\n" +
        "Goal completion: ${percent(w.completion)}\n${w.status}\n\n" +
        w.exercises.joinToString("\n\n") { e ->
            "${e.input.name}\nTarget: ${e.input.targetSets} × ${e.input.targetReps}\nSets: ${e.input.actualReps.joinToString(", ")}\n" +
            "${e.actual}/${e.target} reps • ${percent(e.completion)}\n${e.status} • Remaining: ${e.remaining}"
        }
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
            val before = previous.firstNotNullOfOrNull { it.run?.takeIf { r -> r.input.type == now.input.type } }
                ?: return "First saved ${now.input.type.lowercase()} record."
            val delta = (before.paceSeconds - now.paceSeconds).roundToInt()
            return if (delta == 0) "Recorded pace unchanged (to the nearest second)."
            else "Recorded pace: ${RunningCalculator.paceText(abs(delta).toDouble())} min/km ${if (delta > 0) "faster" else "slower"} than previous ${now.input.type.lowercase()}."
        }
        return current.workout!!.exercises.joinToString("\n") { now ->
            val before = previous.firstNotNullOfOrNull { record -> record.workout?.exercises?.firstOrNull { it.input.name.equals(now.input.name, ignoreCase = true) } }
            if (before == null) "${now.input.name}: first saved record."
            else {
                val delta = now.actual - before.actual
                if (delta == 0) "${now.input.name}: same repetitions as previous record."
                else "${now.input.name}: ${ActivityRecord.percent(abs(delta) * 100.0 / before.actual)} ${if (delta > 0) "more" else "fewer"} repetitions than previous record."
            }
        }
    }
}
