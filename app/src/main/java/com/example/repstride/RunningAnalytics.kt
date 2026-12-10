package com.example.repstride

import kotlin.math.sqrt
import java.util.Locale

enum class MetricSource { RECORDED, DERIVED, ESTIMATED }
/** Coverage counts refer to completed rounds (not planned rounds). */
data class RunMetric(val value: Double, val source: MetricSource, val coveredRounds: Int, val completedRounds: Int) {
    val partial get() = coveredRounds < completedRounds
}
data class IntervalStatistics(val weightedPace: RunMetric?, val fastestPace: Double?, val slowestPace: Double?,
    val hardSeconds: RunMetric?, val workMetres: RunMetric?, val completionPercent: Double,
    val workToRecoveryRatio: Double?, val deteriorationPercent: Double?, val paceCvPercent: Double?,
    val weightedWorkHr: RunMetric?)

data class RunningVolume(val sessions: Int, val distanceMetres: Long, val durationSeconds: Long,
    val weightedPaceSeconds: Double?, val weightedAverageHr: Double?, val hrRecordedSeconds: Long,
    val trainingLoad: Double?, val rpeRecordedSessions: Int)

object RunningAnalytics {
    /** Running-only volume; walking remains visible in existing hybrid widgets and history. */
    fun volume(records: List<ActivityRecord>, range: HistoryRange = HistoryRange(), type: String? = null): RunningVolume {
        val runs = records.asSequence().filter { it.timestamp >= range.from && it.timestamp < range.until }
            .mapNotNull { it.run }.filter { it.input.type != "Brisk Walking" && (type == null || it.input.type == type) }.toList()
        val metres = runs.sumOf { it.input.distanceCentiKm.toLong() * 10 }
        val seconds = runs.sumOf { it.durationSeconds.toLong() }
        val hrRuns = runs.filter { it.input.avgHr != null }
        val hrSeconds = hrRuns.sumOf { it.durationSeconds.toLong() }
        val loads = runs.mapNotNull { it.trainingLoad }
        return RunningVolume(runs.size, metres, seconds, pace(seconds.toDouble(), metres.toDouble()),
            if (hrSeconds == 0L) null else hrRuns.sumOf { it.durationSeconds.toDouble() * it.input.avgHr!! } / hrSeconds,
            hrSeconds, if (loads.isEmpty()) null else loads.sum(), loads.size)
    }
    fun trainingLoad(durationSeconds: Int, rpe: Int?): Double? =
        if (durationSeconds > 0 && rpe != null && rpe in 1..10) durationSeconds / 60.0 * rpe else null
    fun pace(seconds: Double, metres: Double): Double? =
        if (seconds.isFinite() && metres.isFinite() && seconds > 0 && metres > 0) (seconds * 1000 / metres).takeIf { it.isFinite() } else null
    fun durationText(seconds: Int): String = String.format(Locale.US, "%02d:%02d:%02d", seconds / 3600, seconds / 60 % 60, seconds % 60)
    fun rpeLabel(rpe: Int): String = when (rpe) {
        1,2 -> "Very Easy"; 3,4 -> "Easy"; 5,6 -> "Moderate"; 7,8 -> "Hard"; 9 -> "Very Hard"; 10 -> "Maximum Effort"; else -> error("RPE must be 1–10")
    }
    fun intervalStats(config: IntervalConfiguration, rows: List<IntervalPerformance>): IntervalStatistics {
        require(rows.map { it.round }.distinct().size == rows.size && rows.all { it.round <= config.completedRounds })
        val n = config.completedRounds
        val phases = rows.sortedBy { it.round }.map { it.work }
        fun metric(values: List<Pair<Double, Boolean>>): RunMetric? = if (values.isEmpty()) null else RunMetric(values.sumOf { it.first },
            if (values.any { it.second }) MetricSource.DERIVED else MetricSource.RECORDED, values.size, n)
        val durations = phases.mapNotNull { p -> p.resolvedSeconds?.let { it to (p.seconds == null) } }
        val distances = phases.mapNotNull { p -> p.resolvedMetres?.let { it to (p.metres == null) } }
        val hard = metric(durations) ?: if (n > 0 && config.work.unit == IntervalUnit.TIME)
            RunMetric(n.toDouble() * config.work.value, MetricSource.ESTIMATED, 0, n) else null
        val paired = phases.filter { (it.resolvedSeconds ?: 0.0) > 0 && (it.resolvedMetres ?: 0.0) > 0 }
        val weighted = if (paired.isEmpty()) null else RunMetric(pace(paired.sumOf { it.resolvedSeconds!! }, paired.sumOf { it.resolvedMetres!! })!!,
            if (paired.any { it.seconds == null || it.metres == null }) MetricSource.DERIVED else MetricSource.RECORDED, paired.size,n)
        val paces = phases.mapNotNull { it.resolvedPace }
        val cv = if (paces.size >= 2) { val mean = paces.average(); sqrt(paces.sumOf { (it-mean)*(it-mean) } / paces.size) / mean * 100 } else null
        val first = rows.firstOrNull { it.round == 1 }?.work?.resolvedPace
        val last = rows.firstOrNull { it.round == n }?.work?.resolvedPace
        val deterioration = if (n >= 2 && first != null && last != null) (last-first)/first*100 else null
        val hr = phases.filter { it.avgHr != null && (it.resolvedSeconds ?: 0.0) > 0 }
        val weightedHr = if (hr.isEmpty()) null else RunMetric(hr.sumOf { it.avgHr!! * it.resolvedSeconds!! } / hr.sumOf { it.resolvedSeconds!! },
            if (hr.any { it.seconds == null }) MetricSource.DERIVED else MetricSource.RECORDED, hr.size,n)
        // Only calculate ratio when every applicable actual/derived phase duration is present.
        val expectedRecoveries = config.finalRecovery?.let { if (it) n else (n-1).coerceAtLeast(0) }
        val recoveryRows = rows.filter { it.round < n || config.finalRecovery == true }
        val recoveryDurations = recoveryRows.mapNotNull { it.recovery?.resolvedSeconds }
        val ratio = if (n > 0 && durations.size == n && expectedRecoveries != null && expectedRecoveries > 0 && recoveryDurations.size == expectedRecoveries && recoveryDurations.sum() > 0) durations.sumOf { it.first } / recoveryDurations.sum() else null
        return IntervalStatistics(weighted,paces.minOrNull(),paces.maxOrNull(),hard,metric(distances),n * 100.0 / config.plannedRounds,ratio,deterioration,cv,weightedHr)
    }
    /** Refuse comparisons between legacy intervals lacking configurations or non-equivalent plans. */
    fun comparable(current: RunInput, previous: RunInput): Boolean = current.type == previous.type &&
        (current.type != "Interval run" || current.details?.interval?.let { a -> previous.details?.interval?.let(a::equivalentTo) } == true)
}
