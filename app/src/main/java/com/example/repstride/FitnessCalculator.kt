package com.example.repstride

/** Names determine units; existing saved exercise names remain compatible. */
object ExerciseUnits {
    fun timed(name: String): Boolean = name.trim().equals("Plank", true) || name.trim().equals("Hollow Body Hold", true)
    fun max(name: String): Int = if (timed(name)) 600 else 100
}

/** Pure Kotlin: no Android classes, so the rules can be unit tested. */
data class ExerciseInput(
    val name: String,
    val targetSets: Int,
    val targetReps: Int,
    val actualReps: List<Int> // Legacy field name: whole seconds for timed exercises.
) {
    val timed: Boolean get() = ExerciseUnits.timed(name)
    val unit: String get() = if (timed) "sec" else "reps"
}

data class ExerciseResult(val input: ExerciseInput) {
    val target: Int get() = input.targetSets * input.targetReps
    val actual: Int get() = input.actualReps.sum()
    val remaining: Int get() = (target - actual).coerceAtLeast(0)
    val completion: Double get() = actual * 100.0 / target
    val status: String get() = FitnessCalculator.status(actual, target)
}

data class WorkoutResult(val exercises: List<ExerciseResult>) {
    private val repExercises get() = exercises.filterNot { it.input.timed }
    private val holdExercises get() = exercises.filter { it.input.timed }
    val hasHolds get() = holdExercises.isNotEmpty()
    val hasReps get() = repExercises.isNotEmpty()
    val target: Int get() = repExercises.sumOf { it.target }
    val actual: Int get() = repExercises.sumOf { it.actual }
    val sets: Int get() = exercises.sumOf { it.input.actualReps.size }
    val remaining: Int get() = repExercises.sumOf { it.remaining }
    val holdTarget: Int get() = holdExercises.sumOf { it.target }
    val holdSeconds: Int get() = holdExercises.sumOf { it.actual }
    val holdRemaining: Int get() = holdExercises.sumOf { it.remaining }
    // Never add seconds to repetitions. Mixed workouts weight exercises equally,
    // capping each at 100% so surplus cannot mask a shortfall.
    val completion: Double get() = when {
        hasHolds && hasReps -> exercises.map { it.completion.coerceAtMost(100.0) }.average()
        hasHolds -> holdSeconds * 100.0 / holdTarget
        else -> actual * 100.0 / target
    }
    val status: String get() = when {
        remaining == 0 && holdRemaining == 0 -> if (exercises.any { it.actual > it.target }) "Target exceeded" else "Target achieved"
        completion >= 75.0 -> "Close to target (exercise targets remain)"
        else -> "Below target"
    }
    fun totalsText(): String = buildString {
        append("Exercises: ${exercises.size}\nCompleted sets: $sets")
        if (hasReps) append("\nTotal repetitions: $actual/$target\nRemaining reps across exercises: $remaining")
        if (hasHolds) append("\nTotal hold time: $holdSeconds/$holdTarget sec\nRemaining hold time: $holdRemaining sec")
        if (hasHolds && hasReps) append("\nMixed goal: mean of individual completion (each capped at 100%)")
    }
    fun breakdownText(): String = exercises.joinToString("\n\n") { e ->
        val unit = e.input.unit
        "${e.input.name}\nTarget: ${e.input.targetSets} × ${e.input.targetReps} $unit\n" +
            "Sets: ${e.input.actualReps.joinToString(", ")} $unit\n" +
            "${e.actual}/${e.target} $unit • ${String.format(java.util.Locale.US, "%.1f%%", e.completion)}\n${e.status} • Remaining: ${e.remaining} $unit"
    }
}

object FitnessCalculator {
    fun analyzeWorkout(inputs: List<ExerciseInput>): WorkoutResult {
        require(inputs.size in 1..10) { "Enter 1–10 exercises." }
        require(inputs.map { it.name.trim().lowercase() }.distinct().size == inputs.size) {
            "Each exercise must be unique."
        }
        inputs.forEach { exercise ->
            require(exercise.name.isNotBlank())
            require(exercise.targetSets in 1..10)
            require(exercise.targetReps in 1..ExerciseUnits.max(exercise.name))
            require(exercise.actualReps.size in 1..10)
            require(exercise.actualReps.all { it in 1..ExerciseUnits.max(exercise.name) })
        }
        return WorkoutResult(inputs.map { ExerciseResult(it.copy(actualReps = it.actualReps.toList())) })
    }

    fun status(actual: Int, target: Int): String {
        require(actual >= 0 && target > 0)
        return when {
            actual > target -> "Target exceeded"
            actual == target -> "Target achieved"
            actual * 100.0 / target >= 75.0 -> "Close to target"
            else -> "Below target"
        }
    }
}
