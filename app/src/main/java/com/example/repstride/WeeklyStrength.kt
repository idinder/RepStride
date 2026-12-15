package com.example.repstride

/** Descriptive statistics from saved workouts in the local calendar week. Missing values stay unknown. */
data class WeeklyStrength(
    val sessions: Int = 0, val sets: Int = 0, val repSets: Int = 0,
    val rirRecordedSets: Int = 0, val rirOneTwoSets: Int = 0,
    val recordedDurationSeconds: Long = 0, val durationSessions: Int = 0,
    val latestBodyweightCentiKg: Int? = null,
    val latestSessionName: String? = null
)

/** Newest-first input, restricted to the same week as the dashboard. No retained activity list. */
internal class WeeklyStrengthAccumulator {
    private var sessions = 0; private var sets = 0; private var repSets = 0
    private var rirCount = 0; private var rirOneTwo = 0
    private var duration = 0L; private var durationCount = 0
    private var weight: Int? = null; private var name: String? = null
    fun accept(record: ActivityRecord) {
        val workout = record.workout ?: return
        sessions++; sets += workout.sets
        if (name == null) name = record.title
        workout.session?.bodyweightCentiKg?.let { if (weight == null) weight = it }
        workout.session?.durationSeconds?.let { duration += it; durationCount++ }
        for (exercise in workout.exercises) {
            val input = exercise.input
            if (input.timed) continue
            repSets += input.actualReps.size
            for (rir in input.rirBySet.filterNotNull()) {
                rirCount++
                if (rir in 1..2) rirOneTwo++
            }
        }
    }
    fun finish() = WeeklyStrength(sessions, sets, repSets, rirCount, rirOneTwo,
        duration, durationCount, weight, name)
}
