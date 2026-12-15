package com.example.repstride

/** History presentation and edits operate on original activity boundaries, never on calendar groups. */
object StrengthHistory {
    data class SetEdit(val quantity: String, val load: String, val rir: String)
    fun rows(input: ExerciseInput): List<SetEdit> = input.actualReps.mapIndexed { i, q ->
        SetEdit(q.toString(), input.loadsCentiKg.getOrNull(i)?.let(AddedLoad::text).orEmpty(), input.rirBySet.getOrNull(i)?.toString().orEmpty())
    }
    fun setText(input: ExerciseInput, index: Int): String {
        val unit = if (input.timed) "sec" else if(input.perLeg) "reps/leg" else "reps"
        val load = input.loadsCentiKg.getOrNull(index)?.let { "${AddedLoad.text(it)} kg added" } ?: "Load not recorded"
        val rir = if(input.timed) "" else " · " + (input.rirBySet.getOrNull(index)?.let { if(it==5) "5+ RIR" else "$it RIR" } ?: "RIR not recorded")
        return "Set ${index+1}: ${input.actualReps[index]} $unit · $load$rir"
    }
    fun rename(original: WorkoutResult, name: String): WorkoutResult {
        val session = original.session ?: WorkoutSessionInfo(name.trim())
        return FitnessCalculator.analyzeWorkout(original.exercises.map { it.input }, session.copy(name=name.trim(),kind=if(session.name==name.trim()) session.kind else WorkoutSessionKind.CUSTOM))
    }
    /** An editor entry retains the original input (including historical targets). New entries have no saved sets. */
    data class ExerciseEdit(val base: ExerciseInput, val variation: String = base.variation.orEmpty(), val sets: List<SetEdit> = rows(base))
    fun newExercise(name: String): ExerciseEdit {
        require(name in ExerciseCatalog.names) { "Select an exercise from the catalog." }
        return ExerciseEdit(ExerciseInput(name,null,null,emptyList()), sets=listOf(SetEdit("","","")))
    }
    fun edit(original: WorkoutResult, name: String, notes: String, sets: List<List<SetEdit>>): WorkoutResult {
        require(sets.size==original.exercises.size)
        return editFull(original,name,notes,original.exercises.zip(sets).map { (e,s) -> ExerciseEdit(e.input,sets=s) })
    }
    fun editFull(original: WorkoutResult, name: String, notes: String, edits: List<ExerciseEdit>): WorkoutResult {
        require(edits.size in 1..10) { "Keep between 1 and 10 exercises in the session." }
        val info = rename(original,name).session!!
        val inputs = edits.map { edit ->
            val input=edit.base
            require(original.exercises.any { it.input==input } || (input.name in ExerciseCatalog.names && input==newExercise(input.name).base)) { "Invalid exercise source." }
            val rows=edit.sets
            require(rows.size in 1..10) { "${input.name}: keep between 1 and 10 sets." }
            val variation=edit.variation.trim().ifBlank { null }
            require(variation==null || variation.length<=80) { "${input.name}: variation must be at most 80 characters." }
            val quantities=rows.map { it.quantity.trim().toIntOrNull()?.takeIf { n -> n in 1..ExerciseUnits.max(input.name) } ?: throw IllegalArgumentException("${input.name}: invalid reps or seconds.") }
            val loads=rows.map { if(it.load.isBlank()) null else AddedLoad.parse(it.load) ?: throw IllegalArgumentException("${input.name}: invalid added kg.") }
            val rirs=rows.map { if(input.timed || it.rir.isBlank()) null else it.rir.trim().toIntOrNull()?.takeIf { n -> n in 0..5 } ?: throw IllegalArgumentException("${input.name}: RIR must be 0–5.") }
            // Keep saved targets, but do not carry a technique confirmation across a changed variation.
            input.copy(actualReps=quantities,loadsCentiKg=loads,rirBySet=rirs,variation=variation,
                techniqueConsistent=if(input.variation==variation)input.techniqueConsistent else null)
        }
        return FitnessCalculator.analyzeWorkout(inputs,info.copy(notes=notes.trim().ifBlank { null }))
    }
    fun repeat(record: ActivityRecord, now: Long = System.currentTimeMillis()): StrengthSessionDraft {
        val w=requireNotNull(record.workout)
        // Older/custom catalog names that cannot be selected must not silently turn into another exercise.
        require(w.exercises.all { it.input.name in ExerciseCatalog.names }) { "A legacy exercise is not available in the current catalog." }
        return StrengthSessionDraft.fresh(now).copy(kind=w.session?.kind ?: WorkoutSessionKind.CUSTOM,
            name=record.title.take(100),exercises=w.exercises.map { e ->
                DraftStrengthExercise(e.input.name,e.input.variation.orEmpty(),List(e.input.strengthTarget?.sets ?: e.input.actualReps.size) { DraftStrengthSet() },e.input.strengthTarget)
            })
    }
    fun comparablePlan(a: WorkoutResult,b:WorkoutResult): Boolean = a.exercises.size==b.exercises.size && a.exercises.zip(b.exercises).all { (x,y) ->
        x.input.name.equals(y.input.name,true) && x.input.variation.orEmpty().trim().equals(y.input.variation.orEmpty().trim(),true) && x.input.actualReps.size==y.input.actualReps.size && x.input.loadsCentiKg.isNotEmpty() && x.input.loadsCentiKg.all{it!=null} && x.input.loadsCentiKg==y.input.loadsCentiKg
    }
}
