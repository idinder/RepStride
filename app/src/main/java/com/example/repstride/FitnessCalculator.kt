package com.example.repstride

/** Names determine units; existing saved exercise names remain compatible. */
object ExerciseCatalog {
    val names = listOf("Push-up", "Pull-up", "Chin-up", "Dip", "Squat", "Lunge", "Sit-up", "Leg raise", "Australian pull-up", "Diamond push-up", "Plank", "Hollow Body Hold", "Pike Push-up", "Calf Raises", "Decline Push-up", "Backpack Romanian Deadlift", "Bulgarian Split Squat", "Split Squat", "Backpack Row", "Backpack Bicep Curl", "Hanging Knee Raise")
    fun perLeg(name: String) = name.equals("Bulgarian Split Squat", true) || name.equals("Split Squat", true)
}

object AddedLoad {
    // Hundredths of a kg; null = not recorded, zero = explicitly no added load.
    const val MAX = 50000
    fun parse(raw: String): Int? {
        val text = raw.trim()
        if (!Regex("[0-9]+(\\.[0-9]{1,2})?").matches(text)) return null
        val parts = text.split('.')
        val whole = parts[0].toIntOrNull()?.takeIf { it in 0..500 } ?: return null
        return (whole * 100 + parts.getOrElse(1) { "" }.padEnd(2, '0').toInt()).takeIf { it in 0..MAX }
    }
    fun text(value: Int): String = java.math.BigDecimal.valueOf(value.toLong(), 2).stripTrailingZeros().toPlainString()
}

object ExerciseUnits {
    fun timed(name: String): Boolean = name.trim().equals("Plank", true) || name.trim().equals("Hollow Body Hold", true)
    fun max(name: String): Int = if (timed(name)) 600 else 100
}

/** Pure Kotlin: no Android classes, so the rules can be unit tested. */
data class ExerciseInput(
    val name: String,
    val targetSets: Int?,
    val targetReps: Int?,
    val actualReps: List<Int>, // Legacy field name: whole seconds for timed exercises.
    val loadsCentiKg: List<Int?> = emptyList(),
    val rirBySet: List<Int?> = emptyList(),
    val variation: String? = null,
    val strengthTarget: StrengthTarget? = null,
    val techniqueConsistent: Boolean? = null
) {
    val timed: Boolean get() = ExerciseUnits.timed(name)
    val unit: String get() = if (timed) "sec" else "reps"
    val perLeg get() = ExerciseCatalog.perLeg(name)
    val hasTarget get() = targetSets != null && targetReps != null
    fun setsText(): String = actualReps.mapIndexed { i, value ->
        val load = loadsCentiKg.getOrNull(i)
        "$value ${if (perLeg) "reps/leg" else unit}" + (load?.let { " @ ${AddedLoad.text(it)} kg" } ?: " (load not logged)") + (rirBySet.getOrNull(i)?.let { " · ${if (it == 5) "5+" else it.toString()} RIR" } ?: "")
    }.joinToString("; ")
}

data class ExerciseResult(val input: ExerciseInput) {
    val target: Int get() = (input.targetSets ?: 0) * (input.targetReps ?: 0) * if (input.perLeg) 2 else 1
    val actual: Int get() = input.actualReps.sum() * if (input.perLeg) 2 else 1
    val remaining: Int get() = (target - actual).coerceAtLeast(0)
    val completion: Double get() = if (target > 0) actual * 100.0 / target else 0.0
    val status: String get() = if (target > 0) FitnessCalculator.status(actual, target) else "Logged"
}

data class WorkoutResult(val exercises: List<ExerciseResult>, val session: WorkoutSessionInfo? = null) {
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
        exercises.any { !it.input.hasTarget } -> 0.0
        hasHolds && hasReps -> exercises.map { it.completion.coerceAtMost(100.0) }.average()
        hasHolds -> holdSeconds * 100.0 / holdTarget
        else -> actual * 100.0 / target
    }
    val status: String get() = when {
        exercises.any { !it.input.hasTarget } -> "Logged"
        remaining == 0 && holdRemaining == 0 -> if (exercises.any { it.actual > it.target }) "Target exceeded" else "Target achieved"
        completion >= 75.0 -> "Close to target (exercise targets remain)"
        else -> "Below target"
    }
    fun totalsText(): String = buildString {
        append("Exercises: ${exercises.size}\nCompleted sets: $sets")
        if (hasReps) append("\nTotal repetitions: $actual")
        if (hasHolds) append("\nTotal hold time: $holdSeconds sec")
    }
    fun breakdownText(): String = exercises.joinToString("\n\n") { e ->
        "${e.input.name}\n${e.input.setsText()}\nTotal: ${e.actual} ${e.input.unit}" +
            (if (e.input.perLeg) " (both legs)" else "")
    }
}

object FitnessCalculator {
    fun analyzeWorkout(inputs: List<ExerciseInput>, session: WorkoutSessionInfo? = null): WorkoutResult {
        require(inputs.size in 1..10) { "Enter 1–10 exercises." }
        require(inputs.map { it.name.trim().lowercase() }.distinct().size == inputs.size) {
            "Each exercise must be unique."
        }
        inputs.forEach { exercise ->
            require(exercise.name.isNotBlank())
            require((exercise.targetSets == null && exercise.targetReps == null) ||
                (exercise.targetSets != null && exercise.targetSets in 1..10 &&
                    exercise.targetReps != null && exercise.targetReps in 1..ExerciseUnits.max(exercise.name)))
            require(exercise.loadsCentiKg.isEmpty() || exercise.loadsCentiKg.size == exercise.actualReps.size)
            require(exercise.loadsCentiKg.all { it == null || it in 0..AddedLoad.MAX })
            require(exercise.rirBySet.isEmpty() || exercise.rirBySet.size == exercise.actualReps.size)
            require(exercise.rirBySet.all { it == null || it in 0..5 })
            require(!exercise.timed || exercise.rirBySet.all { it == null })
            require(exercise.variation == null || (exercise.variation.isNotBlank() && exercise.variation == exercise.variation.trim() && exercise.variation.length <= 80))
            exercise.strengthTarget?.validateFor(exercise.name)
            require(exercise.actualReps.size in 1..10)
            require(exercise.actualReps.all { it in 1..ExerciseUnits.max(exercise.name) })
        }
        return WorkoutResult(inputs.map { ExerciseResult(it.copy(actualReps = it.actualReps.toList(), loadsCentiKg = if (it.loadsCentiKg.all { load -> load == null }) emptyList() else it.loadsCentiKg.toList(),
            rirBySet = if (it.rirBySet.all { r -> r == null }) emptyList() else it.rirBySet.toList())) }, session)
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
