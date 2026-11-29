package com.example.repstride

import kotlin.math.roundToInt

data class WeeklyGoals(val distanceCentiKm: Int, val repetitions: Int, val workouts: Int) {
    init {
        require(distanceCentiKm in 10..20000 && repetitions in 1..100000 && workouts in 1..50)
    }
}

data class GoalProgress(val actual: Int, val target: Int) {
    init { require(actual >= 0 && target > 0) }
    val percent get() = actual * 100.0 / target
    val remaining get() = (target - actual).coerceAtLeast(0)
    val bar get() = percent.coerceIn(0.0, 100.0).roundToInt()
    val status get() = when {
        actual > target -> "Target exceeded"
        actual == target -> "Target achieved"
        else -> "In progress"
    }
}

object GoalCalculator {
    fun distance(text: String): Int? {
        val value = text.trim()
        if (!Regex("[0-9]+(\\.[0-9]{1,2})?").matches(value)) return null
        return value.toBigDecimalOrNull()?.movePointRight(2)?.let {
            try { it.intValueExact().takeIf { n -> n in 10..20000 } }
            catch (_: ArithmeticException) { null }
        }
    }
    fun whole(text: String, maximum: Int): Int? = text.trim().takeIf {
        Regex("[0-9]+").matches(it)
    }?.toIntOrNull()?.takeIf { it in 1..maximum }
}
