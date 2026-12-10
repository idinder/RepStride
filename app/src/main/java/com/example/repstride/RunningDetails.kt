package com.example.repstride

import java.util.Calendar
import java.util.TimeZone

/** Planned quantities: seconds for TIME, metres for DISTANCE. */
enum class IntervalUnit { TIME, DISTANCE }
enum class RecoveryType { WALKING, JOGGING, STANDING, MIXED }
data class IntervalMeasure(val unit: IntervalUnit, val value: Int) {
    init { require(value in 1..if (unit == IntervalUnit.TIME) 36059 else 100000) }
}
data class IntervalConfiguration(
    val name: String? = null, val work: IntervalMeasure, val recovery: IntervalMeasure,
    val plannedRounds: Int, val completedRounds: Int, val warmupSeconds: Int? = null,
    val cooldownSeconds: Int? = null, val recoveryType: RecoveryType? = null,
    val finalRecovery: Boolean? = null
) {
    init {
        require(name == null || name.length <= 100)
        require(plannedRounds in 1..60 && completedRounds in 0..60)
        require(warmupSeconds == null || warmupSeconds in 0..36059)
        require(cooldownSeconds == null || cooldownSeconds in 0..36059)
    }
    /** Unknown recovery context cannot establish equivalence. Preset name and completion are not the plan. */
    fun equivalentTo(other: IntervalConfiguration): Boolean =
        recoveryType != null && finalRecovery != null && work == other.work && recovery == other.recovery &&
        plannedRounds == other.plannedRounds && recoveryType == other.recoveryType && finalRecovery == other.finalRecovery
}

/** Entered observations only. Null is unknown. A configured default must not be saved here until confirmed. */
data class PhaseObservation(val seconds: Int? = null, val metres: Int? = null,
    val paceSecondsPerKm: Double? = null, val avgHr: Int? = null, val maxHr: Int? = null) {
    init {
        require(seconds == null || seconds in 1..36059)
        require(metres == null || metres in 0..100000)
        require(paceSecondsPerKm == null || (paceSecondsPerKm.isFinite() && paceSecondsPerKm in 1.0..36059000.0))
        require(avgHr == null || avgHr in 30..250)
        require(maxHr == null || maxHr in 30..250)
        require(avgHr == null || maxHr == null || maxHr >= avgHr)
        require(metres != 0 || paceSecondsPerKm == null) { "Zero distance cannot have a pace." }
        // With measured time and distance, their ratio is authoritative. Tolerate display rounding (2 sec/km).
        if (seconds != null && metres != null && metres > 0 && paceSecondsPerKm != null)
            require(kotlin.math.abs(seconds * 1000.0 / metres - paceSecondsPerKm) <= 2.0) { "Pace conflicts with duration and distance." }
    }
    val resolvedSeconds: Double? get() = seconds?.toDouble() ?: if (metres != null && metres > 0 && paceSecondsPerKm != null) metres * paceSecondsPerKm / 1000.0 else null
    val resolvedMetres: Double? get() = metres?.toDouble() ?: if (seconds != null && paceSecondsPerKm != null) seconds * 1000.0 / paceSecondsPerKm else null
    val resolvedPace: Double? get() = if (seconds != null && metres != null && metres > 0) seconds * 1000.0 / metres else paceSecondsPerKm
}
data class IntervalPerformance(val round: Int, val work: PhaseObservation = PhaseObservation(),
    val recovery: PhaseObservation? = null, val rpe: Int? = null) {
    init { require(round in 1..60); require(rpe == null || rpe in 1..10) }
}
data class TempoDetails(val warmupSeconds: Int? = null, val phase: PhaseObservation = PhaseObservation(), val cooldownSeconds: Int? = null) {
    init { require(warmupSeconds == null || warmupSeconds in 0..36059); require(cooldownSeconds == null || cooldownSeconds in 0..36059) }
}
data class RunningDetails(val activityDate: String? = null, val notes: String? = null,
    val interval: IntervalConfiguration? = null, val intervals: List<IntervalPerformance> = emptyList(), val tempo: TempoDetails? = null) {
    init {
        activityDate?.let { RunActivityDates.parse(it) }
        require(notes == null || notes.length <= 1000)
        require(interval == null || tempo == null)
        require(intervals.isEmpty() || interval != null)
        require(intervals.map { it.round }.distinct().size == intervals.size)
        require(intervals.all { it.round <= (interval?.completedRounds ?: 0) })
        require(interval?.finalRecovery != false || intervals.none { it.round == interval.completedRounds && it.recovery != null })
    }
}
/** ISO local date is retained in the payload; legacy history index uses a local timestamp. */
object RunActivityDates {
    fun parse(raw: String): HistoryDay {
        require(Regex("[0-9]{4}-[0-9]{2}-[0-9]{2}").matches(raw)) { "Use YYYY-MM-DD." }
        val (y,m,d) = raw.split('-').map { it.toInt() }
        require(y in 1970..9999)
        return HistoryDay(y,m,d).also { it.calendar(TimeZone.getTimeZone("UTC")).timeInMillis }
    }
    fun timestamp(raw: String?, now: Long = System.currentTimeMillis(), zone: TimeZone = TimeZone.getDefault()): Long {
        if (raw == null) return now
        val day = parse(raw)
        require(day.calendar(zone).timeInMillis <= now) { "Activity date cannot be in the future." }
        return (if (day == HistoryDay.at(now, zone)) now else day.calendar(zone).apply { set(Calendar.HOUR_OF_DAY, 12) }.timeInMillis).also { require(it > 0) }
    }
}

data class IntervalPreset(val name: String, val work: IntervalMeasure?, val recovery: IntervalMeasure?, val rounds: Int?)
object IntervalPresets {
    private fun t(s: Int) = IntervalMeasure(IntervalUnit.TIME, s)
    private fun d(m: Int) = IntervalMeasure(IntervalUnit.DISTANCE, m)
    val builtIn = listOf(
        IntervalPreset("Beginner Intervals", t(60), t(120), 6),
        IntervalPreset("Intermediate Intervals", t(120), t(120), 6),
        IntervalPreset("Short Speed Intervals", t(30), t(90), 8),
        IntervalPreset("Aerobic Intervals", t(180), t(120), 5),
        IntervalPreset("Norwegian 4×4", t(240), t(180), 4),
        IntervalPreset("Track Intervals", d(400), d(200), 6),
        IntervalPreset("Custom Intervals", null, null, null)
    )
}
