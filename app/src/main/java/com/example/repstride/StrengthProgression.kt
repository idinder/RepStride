package com.example.repstride

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/** Existing ActivityRecord.id is the stable session ID. These fields are optional on old records. */
enum class WorkoutSessionKind { AM, PM, FULL, CUSTOM }

data class WorkoutSessionInfo(
    val name: String,
    val kind: WorkoutSessionKind = WorkoutSessionKind.CUSTOM,
    val durationSeconds: Int? = null,
    val notes: String? = null,
    val rpe: Int? = null,
    val bodyweightCentiKg: Int? = null
) {
    init {
        require(name.isNotBlank() && name == name.trim() && name.length <= 100)
        require(durationSeconds == null || durationSeconds in 1..86400)
        require(notes == null || notes.length <= 1000)
        require(rpe == null || rpe in 1..10)
        require(bodyweightCentiKg == null || bodyweightCentiKg in 1..50000)
    }
    companion object {
        fun suggestedName(kind: WorkoutSessionKind, timestamp: Long, zone: TimeZone = TimeZone.getDefault()): String? {
            require(timestamp > 0)
            if (kind == WorkoutSessionKind.CUSTOM) return null
            val day = SimpleDateFormat("EEEE", Locale.ENGLISH).apply { timeZone = zone }.format(Date(timestamp))
            return "${kind.name} $day"
        }
    }
}

/** Quantity is reps (per leg where applicable) or seconds for holds. RIR 5 means 5+. */
data class StrengthTarget(
    val sets: Int,
    val minQuantity: Int,
    val maxQuantity: Int,
    val minRir: Int? = null,
    val maxRir: Int? = null,
    val restSeconds: Int? = null
) {
    init {
        require(sets in 1..10 && minQuantity > 0 && maxQuantity >= minQuantity && maxQuantity <= 600)
        require((minRir == null && maxRir == null) || (minRir != null && maxRir != null && minRir in 0..5 && maxRir in minRir..5))
        require(restSeconds == null || restSeconds in 1..3600)
    }
    fun validateFor(name: String) {
        require(maxQuantity <= ExerciseUnits.max(name))
        require(!ExerciseUnits.timed(name) || minRir == null)
    }
}

/** Null is unknown, not zero. Variation is an optional qualifier on a catalog exercise. */
data class StrengthSetComparison(
    val setNumber: Int,
    val quantityBefore: Int?, val quantityNow: Int?,
    val loadBeforeCentiKg: Int?, val loadNowCentiKg: Int?,
    val rirBefore: Int?, val rirNow: Int?
) {
    val sameRecordedLoad: Boolean get() = loadBeforeCentiKg != null && loadBeforeCentiKg == loadNowCentiKg
    val quantityDelta: Int? get() = if (sameRecordedLoad && quantityBefore != null && quantityNow != null) quantityNow - quantityBefore else null
}

enum class ProgressionDecision { NO_TARGET, INSUFFICIENT_SETS, REVIEW_DIFFICULTY, KEEP_BUILDING, INSUFFICIENT_EVIDENCE, CONSIDER_PROGRESSION }

object StrengthProgression {
    fun sameVariation(a: ExerciseInput, b: ExerciseInput): Boolean =
        a.name.trim().equals(b.name.trim(), true) && a.timed == b.timed && a.perLeg == b.perLeg &&
            a.variation?.trim()?.lowercase(Locale.ROOT) == b.variation?.trim()?.lowercase(Locale.ROOT)

    fun compareSets(before: ExerciseInput, now: ExerciseInput): List<StrengthSetComparison> {
        if (!sameVariation(before, now)) return emptyList()
        return (0 until maxOf(before.actualReps.size, now.actualReps.size)).map { i ->
            StrengthSetComparison(i+1, before.actualReps.getOrNull(i), now.actualReps.getOrNull(i),
                before.loadsCentiKg.getOrNull(i), now.loadsCentiKg.getOrNull(i), before.rirBySet.getOrNull(i), now.rirBySet.getOrNull(i))
        }
    }
    /** Added-load comparisons are descriptive: bodyweight, ROM and technique can still differ. */
    fun decision(input: ExerciseInput): ProgressionDecision {
        val t = input.strengthTarget ?: return ProgressionDecision.NO_TARGET
        t.validateFor(input.name)
        if (input.actualReps.size != t.sets) return ProgressionDecision.INSUFFICIENT_SETS
        if (input.actualReps.any { it < t.minQuantity }) return ProgressionDecision.REVIEW_DIFFICULTY
        if (input.actualReps.any { it < t.maxQuantity }) return ProgressionDecision.KEEP_BUILDING
        val loads = input.loadsCentiKg
        if (input.techniqueConsistent != true || loads.size != t.sets || loads.any { it == null } || loads.distinct().size != 1)
            return ProgressionDecision.INSUFFICIENT_EVIDENCE
        if (!input.timed) {
            val minimum = t.minRir ?: return ProgressionDecision.INSUFFICIENT_EVIDENCE
            val rirs = input.rirBySet
            if (rirs.size != t.sets || rirs.any { it == null }) return ProgressionDecision.INSUFFICIENT_EVIDENCE
            if (rirs.any { it!! < minimum }) return ProgressionDecision.KEEP_BUILDING
        }
        return ProgressionDecision.CONSIDER_PROGRESSION
    }

    fun previousExercise(current: ActivityRecord, input: ExerciseInput, history: List<ActivityRecord>): ExerciseInput? =
        history.asSequence().filter { it.id != current.id && it.timestamp < current.timestamp }
            .sortedByDescending { it.timestamp }.mapNotNull { r -> r.workout?.exercises?.firstOrNull { sameVariation(it.input, input) }?.input }.firstOrNull()

    /** Session names are labels, never keys. Compare a strict ordered exercise/variation configuration. */
    fun sameSessionConfiguration(a: WorkoutResult, b: WorkoutResult): Boolean =
        a.exercises.size == b.exercises.size && a.exercises.zip(b.exercises).all { (x,y) ->
            sameVariation(x.input,y.input) && x.input.strengthTarget == y.input.strengthTarget &&
                x.input.actualReps.size == y.input.actualReps.size &&
                x.input.loadsCentiKg.size == x.input.actualReps.size && x.input.loadsCentiKg.none { it == null } &&
                x.input.loadsCentiKg == y.input.loadsCentiKg
        }
}
