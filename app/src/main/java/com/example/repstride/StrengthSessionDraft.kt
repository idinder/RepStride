package com.example.repstride

import java.util.Calendar
import java.util.UUID

/** Raw draft inputs are intentionally separate from validated, saved history. */
data class DraftStrengthSet(val quantity: String = "", val load: String = "", val rir: String = "", val done: Boolean = false)
data class DraftStrengthExercise(val name: String = "", val variation: String = "", val sets: List<DraftStrengthSet> = listOf(DraftStrengthSet()), val target: StrengthTarget? = null, val techniqueConsistent: Boolean? = null)
data class StrengthSessionDraft(
    val id: String = UUID.randomUUID().toString(),
    val timestamp: Long,
    val kind: WorkoutSessionKind,
    val name: String,
    val paused: Boolean = false,
    val notes: String = "",
    val durationMinutes: String = "",
    val rpe: String = "",
    val bodyweight: String = "",
    val exercises: List<DraftStrengthExercise> = listOf(DraftStrengthExercise())
) {
    init {
        require(runCatching { UUID.fromString(id).toString() == id }.getOrDefault(false))
        require(timestamp > 0 && exercises.size in 1..10 && exercises.all { it.sets.size in 1..10 })
    }
    val incompleteSets: Int get() = exercises.sumOf { e -> e.sets.count { !it.done } }
    fun record(): ActivityRecord {
        fun optionalWhole(raw: String, max: Int, label: String): Int? {
            if (raw.isBlank()) return null
            return raw.trim().toIntOrNull()?.takeIf { it in 1..max } ?: throw IllegalArgumentException("$label must be 1–$max.")
        }
        val inputs = exercises.filter { e -> e.sets.any { it.done } }.map { e ->
            require(e.name in ExerciseCatalog.names) { "Select an exercise for each completed set." }
            val done = e.sets.filter { it.done }
            val quantities = done.map { s -> s.quantity.trim().toIntOrNull()?.takeIf { it in 1..ExerciseUnits.max(e.name) } ?: throw IllegalArgumentException("${e.name}: check completed set repetitions or seconds.") }
            val loads = done.map { s -> if(s.load.isBlank()) null else AddedLoad.parse(s.load) ?: throw IllegalArgumentException("${e.name}: enter added weight 0–500 kg or leave blank.") }
            val rirs = done.map { s -> if(ExerciseUnits.timed(e.name) || s.rir.isBlank()) null else s.rir.toIntOrNull()?.takeIf { it in 0..5 } ?: throw IllegalArgumentException("${e.name}: invalid RIR.") }
            ExerciseInput(e.name,null,null,quantities,loads,rirs,e.variation.trim().ifBlank { null }, e.target, e.techniqueConsistent)
        }
        require(inputs.isNotEmpty()) { "Mark at least one set completed before reviewing." }
        require(name.trim().isNotEmpty()) { "Enter a session name." }
        val bw = if(bodyweight.isBlank()) null else AddedLoad.parse(bodyweight)?.takeIf { it > 0 } ?: throw IllegalArgumentException("Bodyweight must be greater than 0 and at most 500 kg.")
        val session = WorkoutSessionInfo(name.trim(),kind,optionalWhole(durationMinutes,1440,"Duration")?.times(60),notes.trim().ifBlank { null },optionalWhole(rpe,10,"RPE"),bw)
        return ActivityRecord(id,timestamp,workout=FitnessCalculator.analyzeWorkout(inputs,session))
    }
    companion object {
        fun fresh(now: Long = System.currentTimeMillis()): StrengthSessionDraft {
            val hour = Calendar.getInstance().apply { timeInMillis=now }.get(Calendar.HOUR_OF_DAY)
            val kind = if(hour < 12) WorkoutSessionKind.AM else WorkoutSessionKind.PM
            return StrengthSessionDraft(timestamp=now,kind=kind,name=requireNotNull(WorkoutSessionInfo.suggestedName(kind,now)))
        }
    }
}
