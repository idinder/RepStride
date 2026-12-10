package com.example.repstride

import kotlin.math.roundToInt

/** Distances are stored in hundredths of a kilometre to compare goals exactly. */
data class RunInput(val type: String, val distanceCentiKm: Int, val minutes: Int,
                    val seconds: Int, val targetCentiKm: Int?, val avgHr: Int? = null,
                    val maxHr: Int? = null, val rpe: Int? = null, val details: RunningDetails? = null) {
    val durationSeconds: Int get() = minutes * 60 + seconds
}

data class RunResult(val input: RunInput) {
    val distanceKm: Double get() = input.distanceCentiKm / 100.0
    val targetKm: Double get() = (input.targetCentiKm ?: 0) / 100.0
    val durationSeconds: Int get() = input.durationSeconds
    val trainingLoad: Double? get() = RunningAnalytics.trainingLoad(durationSeconds, input.rpe)
    val intervalStats: IntervalStatistics? get() = input.details?.interval?.let { config ->
        val stats = RunningAnalytics.intervalStats(config, input.details.intervals)
        // A planned duration is not a measurement. Do not publish an impossible estimate.
        val estimate = stats.hardSeconds?.takeIf { it.source == MetricSource.ESTIMATED }
        val knownRecovery = input.details.intervals.sumOf { it.recovery?.resolvedSeconds ?: 0.0 }
        val available = durationSeconds - (config.warmupSeconds ?: 0) - (config.cooldownSeconds ?: 0) - knownRecovery
        if (estimate != null && estimate.value > available + 2.0) stats.copy(hardSeconds = null) else stats
    }
    val paceSeconds: Double get() = durationSeconds / distanceKm
    val speedKmh: Double get() = distanceKm * 3600.0 / durationSeconds
    val completion: Double get() = input.targetCentiKm?.let { input.distanceCentiKm * 100.0 / it } ?: 0.0
    val remainingKm: Double get() = ((input.targetCentiKm ?: input.distanceCentiKm) - input.distanceCentiKm).coerceAtLeast(0) / 100.0
    val status: String get() = input.targetCentiKm?.let { FitnessCalculator.status(input.distanceCentiKm, it) } ?: "Logged"
    fun effortText(): String = buildString {
        input.avgHr?.let { append("\nAverage HR: $it bpm") }
        input.maxHr?.let { append("\nMaximum HR: $it bpm") }
        input.rpe?.let { append("\nRPE: $it/10") }
    }
}

object RunningCalculator {
    val runTypes = listOf("Easy run", "MAF run", "Recovery run", "Tempo run", "Interval run", "Long run", "Hard run", "Brisk Walking")

    // Phase 2 will expose Other run in the entry UI; keep legacy picker unchanged for this foundation.
    val supportedRunTypes = runTypes + "Other run"

    // Accept up to two decimal places; reject blank, NaN, exponents and out-of-range values.
    fun parseDistance(raw: String): Int? {
        val text = raw.trim()
        if (!Regex("[0-9]+(\\.[0-9]{1,2})?").matches(text)) return null
        val parts = text.split('.')
        val whole = parts[0].toIntOrNull() ?: return null
        if (whole !in 0..100) return null
        val fraction = parts.getOrElse(1) { "" }.padEnd(2, '0').toInt()
        return (whole * 100 + fraction).takeIf { it in 10..10000 }
    }

    fun analyze(input: RunInput): RunResult {
        require(input.type in supportedRunTypes) { "Select a run type." }
        require(input.distanceCentiKm in 10..10000) { "Distance must be 0.10–100 km." }
        require(input.targetCentiKm == null || input.targetCentiKm in 10..10000) { "Target must be 0.10–100 km." }
        require(input.minutes in 0..600 && input.seconds in 0..59) { "Check duration." }
        require(input.minutes * 60 + input.seconds > 0) { "Duration must be greater than zero." }
        require(input.avgHr == null || input.avgHr in 30..250) { "Average HR must be 30–250 bpm." }
        require(input.maxHr == null || input.maxHr in 30..250) { "Maximum HR must be 30–250 bpm." }
        require(input.avgHr == null || input.maxHr == null || input.maxHr >= input.avgHr) { "Maximum HR cannot be below average HR." }
        require(input.rpe == null || input.rpe in 1..10) { "RPE must be 1–10." }
        input.details?.let { d ->
            require(d.interval == null || input.type == "Interval run")
            require(d.tempo == null || input.type == "Tempo run")
            // Reject impossible recorded durations without substituting planned defaults.
            val knownSeconds = d.intervals.sumOf { (it.work.resolvedSeconds ?: 0.0) + (it.recovery?.resolvedSeconds ?: 0.0) }
            require(knownSeconds <= input.durationSeconds + 2.0) { "Recorded interval durations exceed session duration." }
            require((d.tempo?.phase?.resolvedSeconds ?: 0.0) <= input.durationSeconds + 2.0)
            val knownMetres = d.intervals.sumOf { (it.work.resolvedMetres ?: 0.0) + (it.recovery?.resolvedMetres ?: 0.0) }
            require(knownMetres <= input.distanceCentiKm * 10.0 + 10.0) { "Recorded interval distances exceed session distance." }
            require((d.tempo?.phase?.resolvedMetres ?: 0.0) <= input.distanceCentiKm * 10.0 + 10.0)
        }
        return RunResult(input)
    }

    fun paceText(secondsPerKm: Double): String {
        val total = secondsPerKm.roundToInt()
        return "${total / 60}:${(total % 60).toString().padStart(2, '0')}"
    }
}
