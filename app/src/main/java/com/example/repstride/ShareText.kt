package com.example.repstride

/** Builds plain-text reports without account, student, location or device identifiers. */
object ShareText {
    fun activity(record: ActivityRecord): String = buildString {
        appendLine("RepStride | ${record.title}")
        record.run?.let { run ->
            appendLine("Distance: ${ActivityRecord.decimal(run.distanceKm)} km")
            appendLine("Duration: ${run.input.minutes}m ${run.input.seconds}s")
            appendLine("Average pace: ${RunningCalculator.paceText(run.paceSeconds)} min/km")
            appendLine("Average speed: ${ActivityRecord.decimal(run.speedKmh)} km/h")
            appendLine("Target: ${ActivityRecord.decimal(run.targetKm)} km")
            appendLine("Remaining: ${ActivityRecord.decimal(run.remainingKm)} km")
            appendLine("Goal completion: ${ActivityRecord.percent(run.completion)} — ${run.status}")
        }
        record.workout?.let { workout ->
            appendLine("Completed sets: ${workout.sets}")
            appendLine("Total repetitions: ${workout.actual}/${workout.target}")
            appendLine("Goal completion: ${ActivityRecord.percent(workout.completion)} — ${workout.status}")
            appendLine("Remaining reps across exercises: ${workout.remaining}")
            workout.exercises.forEach { exercise ->
                appendLine("${exercise.input.name}: ${exercise.actual}/${exercise.target} reps (${exercise.input.actualReps.size} sets)")
            }
        }
        append("Train. Track. Progress.")
    }

    fun weekly(summary: DashboardSummary, weekLabel: String): String = buildString {
        appendLine("RepStride | Weekly summary")
        appendLine(weekLabel)
        appendLine("Sessions: ${summary.sessions} (${summary.runSessions} runs, ${summary.workoutSessions} workouts)")
        appendLine("Running distance: ${ActivityRecord.decimal(summary.distanceKm)} km")
        appendLine("Running duration: ${summary.durationSeconds / 60}m ${summary.durationSeconds % 60}s")
        val pace = summary.averagePaceSeconds?.let { "${RunningCalculator.paceText(it)} min/km" } ?: "No runs recorded"
        appendLine("Average pace: $pace")
        appendLine("Calisthenics repetitions: ${summary.repetitions}")
        appendLine("Completed sets: ${summary.sets}")
        append("Train. Track. Progress.")
    }
}
