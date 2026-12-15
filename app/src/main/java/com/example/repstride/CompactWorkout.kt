package com.example.repstride

/** Presentation-only state: never mutates a workout draft or saved activity. */
object CompactWorkout {
    data class Progress(val marked: Int, val total: Int) {
        val complete: Boolean get() = total > 0 && marked == total
        val label: String get() = "$marked/$total sets marked done"
    }
    fun progress(exercises: List<DraftStrengthExercise>): Progress =
        Progress(exercises.sumOf { e -> e.sets.count { it.done } }, exercises.sumOf { it.sets.size })
    fun reusablePlaceholder(exercises: List<DraftStrengthExercise>): Boolean =
        exercises.size == 1 && exercises.single() == DraftStrengthExercise()
    fun toggle(current: Int?, tapped: Int, size: Int): Int? =
        if (tapped !in 0 until size) current?.takeIf { it in 0 until size } else if (current == tapped) null else tapped
    fun afterRemoval(current: Int?, removed: Int, remaining: Int): Int? = when {
        current == null || current == removed -> null
        current > removed -> current - 1
        else -> current
    }?.takeIf { it in 0 until remaining }
}
