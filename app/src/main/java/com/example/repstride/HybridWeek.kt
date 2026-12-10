package com.example.repstride

/** Running-only workload alongside separate strength and walking counts. Null means unavailable. */
data class HybridWeek(
    val strengthSessions: Int = 0, val runningSessions: Int = 0, val walkingSessions: Int = 0,
    val runningMetres: Long = 0, val runningSeconds: Long = 0,
    val runningLoad: Double? = null, val loadSessions: Int = 0,
    val hardSeconds: Double? = null, val hardSessions: Int = 0, val hardKnownSessions: Int = 0,
    val hardEstimatedSessions: Int = 0, val hardPartialSessions: Int = 0,
    val activeDays: Int = 0, val daysWithoutLoggedActivity: Int = 0
) {
    val runningPace: Double? get() = RunningAnalytics.pace(runningSeconds.toDouble(), runningMetres.toDouble())
    val runningKm: Double get() = runningMetres / 1000.0
}

/** Accept only records in the current local week, passed in by DashboardAccumulator. */
internal class HybridWeekAccumulator(now: Long, boundaries: List<Long>) {
    private val elapsed = (0..6).count { boundaries[it] <= now }
    private val active = BooleanArray(7)
    private var strength = 0; private var running = 0; private var walking = 0
    private var metres = 0L; private var seconds = 0L
    private var load = 0.0; private var loadCount = 0
    private var hard = 0.0; private var hardCount = 0; private var hardKnown = 0; private var estimated = 0; private var partial = 0

    fun accept(record: ActivityRecord, day: Int) {
        if (day < elapsed) active[day] = true
        val r = record.run
        if (r == null) { strength++; return }
        if (r.input.type == "Brisk Walking") { walking++; return }
        running++; metres += r.input.distanceCentiKm * 10L; seconds += r.durationSeconds
        r.trainingLoad?.let { load += it; loadCount++ }
        // Hard work = interval work phases and tempo phases only. Legacy Hard run may not
        // identify the hard phase; never treat its whole duration as hard work.
        when (r.input.type) {
            "Interval run" -> {
                hardCount++
                val config = r.input.details?.interval
                if (config?.completedRounds == 0) { hardKnown++; return }
                val m = r.intervalStats?.hardSeconds ?: return
                hard += m.value; hardKnown++
                if (m.source == MetricSource.ESTIMATED) estimated++ else if (m.partial) partial++
            }
            "Tempo run" -> {
                hardCount++
                r.input.details?.tempo?.phase?.resolvedSeconds?.let { hard += it; hardKnown++ }
            }
            "Hard run" -> hardCount++
        }
    }
    fun finish(): HybridWeek {
        val activeCount = active.count { it }
        return HybridWeek(strength, running, walking, metres, seconds, load.takeIf { loadCount > 0 }, loadCount,
            hard.takeIf { hardKnown > 0 }, hardCount, hardKnown, estimated, partial, activeCount, elapsed-activeCount)
    }
}
