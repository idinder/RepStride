package com.example.repstride

/** Pure Kotlin: no Android classes, so the rules can be unit tested. */
data class ExerciseInput(
    val name: String,
    val targetSets: Int,
    val targetReps: Int,
    val actualReps: List<Int>
)

data class ExerciseResult(val input: ExerciseInput) {
    val target: Int get() = input.targetSets * input.targetReps
    val actual: Int get() = input.actualReps.sum()
    val remaining: Int get() = (target - actual).coerceAtLeast(0)
    val completion: Double get() = actual * 100.0 / target
    val status: String get() = FitnessCalculator.status(actual, target)
}

data class WorkoutResult(val exercises: List<ExerciseResult>) {
    val target: Int get() = exercises.sumOf { it.target }
    val actual: Int get() = exercises.sumOf { it.actual }
    val sets: Int get() = exercises.sumOf { it.input.actualReps.size }
    // A surplus in one exercise cannot erase a shortfall in another.
    val remaining: Int get() = exercises.sumOf { it.remaining }
    val completion: Double get() = actual * 100.0 / target
    val status: String get() = if (remaining == 0) FitnessCalculator.status(actual, target)
        else if (completion >= 75.0) "Close to target (exercise targets remain)"
        else "Below target"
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
            require(exercise.targetReps in 1..100)
            require(exercise.actualReps.size in 1..10)
            require(exercise.actualReps.all { it in 1..100 })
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
