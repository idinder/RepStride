package com.example.repstride

import kotlin.math.roundToInt

/** Distances are stored in hundredths of a kilometre to compare goals exactly. */
data class RunInput(val type: String, val distanceCentiKm: Int, val minutes: Int,
                    val seconds: Int, val targetCentiKm: Int)

data class RunResult(val input: RunInput) {
    val distanceKm: Double get() = input.distanceCentiKm / 100.0
    val targetKm: Double get() = input.targetCentiKm / 100.0
    val durationSeconds: Int get() = input.minutes * 60 + input.seconds
    val paceSeconds: Double get() = durationSeconds / distanceKm
    val speedKmh: Double get() = distanceKm * 3600.0 / durationSeconds
    val completion: Double get() = input.distanceCentiKm * 100.0 / input.targetCentiKm
    val remainingKm: Double get() = (input.targetCentiKm - input.distanceCentiKm).coerceAtLeast(0) / 100.0
    val status: String get() = FitnessCalculator.status(input.distanceCentiKm, input.targetCentiKm)
}

object RunningCalculator {
    val runTypes = listOf("Easy run", "MAF run", "Recovery run", "Tempo run", "Interval run", "Long run")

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
        require(input.type in runTypes) { "Select a run type." }
        require(input.distanceCentiKm in 10..10000) { "Distance must be 0.10–100 km." }
        require(input.targetCentiKm in 10..10000) { "Target must be 0.10–100 km." }
        require(input.minutes in 0..600 && input.seconds in 0..59) { "Check duration." }
        require(input.minutes * 60 + input.seconds > 0) { "Duration must be greater than zero." }
        return RunResult(input)
    }

    fun paceText(secondsPerKm: Double): String {
        val total = secondsPerKm.roundToInt()
        return "${total / 60}:${(total % 60).toString().padStart(2, '0')}"
    }
}
