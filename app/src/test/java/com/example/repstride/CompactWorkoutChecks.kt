package com.example.repstride

object CompactWorkoutChecks {
    private fun exercise(name:String,vararg sets:DraftStrengthSet)=DraftStrengthExercise(name,sets=sets.toList())
    fun cases():List<Pair<String,()->Unit>> = listOf(
        "Only one exercise expanded at a time" to { check(CompactWorkout.toggle(null,1,3)==1);check(CompactWorkout.toggle(1,2,3)==2);check(CompactWorkout.toggle(2,2,3)==null) },
        "Invalid selection cannot expose missing card" to {check(CompactWorkout.toggle(1,8,3)==1);check(CompactWorkout.toggle(4,-1,3)==null)},
        "Removing an exercise remaps focus safely" to {check(CompactWorkout.afterRemoval(2,0,2)==1);check(CompactWorkout.afterRemoval(1,1,2)==null);check(CompactWorkout.afterRemoval(0,2,2)==0)},
        "Only pristine default exercise is replaced" to {check(CompactWorkout.reusablePlaceholder(listOf(DraftStrengthExercise())));check(!CompactWorkout.reusablePlaceholder(listOf(DraftStrengthExercise("Push-up"))));check(!CompactWorkout.reusablePlaceholder(listOf(DraftStrengthExercise(sets=listOf(DraftStrengthSet("8"))))));check(!CompactWorkout.reusablePlaceholder(listOf(DraftStrengthExercise(),DraftStrengthExercise())))},
        "Progress counts checked sets, not entered but unchecked measurements" to {val p=CompactWorkout.progress(listOf(exercise("Push-up",DraftStrengthSet("10",done=true),DraftStrengthSet("11")),exercise("Plank",DraftStrengthSet("40",done=true))));check(p.marked==2&&p.total==3&&!p.complete)},
        "Empty progress is not a completed workout" to {check(!CompactWorkout.progress(emptyList()).complete);check(CompactWorkout.progress(listOf(exercise("Push-up",DraftStrengthSet("10",done=true)))).complete)},
        "Focus and progress never mutate draft or saved values" to {val d=StrengthSessionDraft.fresh().copy(exercises=listOf(exercise("Push-up",DraftStrengthSet("12","0","2",true)),exercise("Plank",DraftStrengthSet("45",done=true))));val original=d.copy();val record=d.record();CompactWorkout.toggle(0,1,2);CompactWorkout.progress(d.exercises);check(d==original&&d.record()==record)},
        "New exercises remain blank and uncompleted" to {val d=StrengthSessionDraft.fresh().copy(exercises=listOf(exercise("Push-up",DraftStrengthSet("10",done=true)),DraftStrengthExercise("Pull-up",sets=List(3){DraftStrengthSet()})));check(d.record().workout!!.exercises.size==1&&CompactWorkout.progress(d.exercises).marked==1)}
    )
    @JvmStatic fun main(args:Array<String>){cases().forEach{(n,f)->f();println("PASS $n")};println("${cases().size}/${cases().size} compact workout checks passed")}
}
