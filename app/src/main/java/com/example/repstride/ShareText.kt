package com.example.repstride

/** Builds plain-text reports without account, student, location or device identifiers. */
object ShareText {
    fun activity(record: ActivityRecord): String = buildString {
        appendLine("RepStrides | ${record.title}")
        appendLine(record.details())
        append("Train. Track. Progress.")
    }

    fun weekly(summary: DashboardSummary, weekLabel: String): String = buildString {
        appendLine("RepStrides | Weekly summary")
        appendLine(weekLabel)
        appendLine("Sessions: ${summary.sessions} (${summary.runSessions} runs, ${summary.workoutSessions} workouts)")
        appendLine("Running distance: ${ActivityRecord.decimal(summary.distanceKm)} km")
        appendLine("Running duration: ${summary.durationSeconds / 60}m ${summary.durationSeconds % 60}s")
        val pace = summary.averagePaceSeconds?.let { "${RunningCalculator.paceText(it)} min/km" } ?: "No runs recorded"
        appendLine("Average pace: $pace")
        appendLine("Calisthenics repetitions: ${summary.repetitions}")
        appendLine("Calisthenics hold time: ${summary.holdSeconds} sec")
        appendLine("Completed sets: ${summary.sets}")
        append("Train. Track. Progress.")
    }
}
