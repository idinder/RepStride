package com.example.repstride

object ExercisePickerChecks {
    fun cases(): List<Pair<String, () -> Unit>> = listOf(
        "Catalogue canonicalization rejects unknown and duplicate names" to { check(ExercisePicker.canonical(listOf(" push-UP ","Push-up","Not an exercise","Plank")) == listOf("Push-up","Plank")) },
        "Search ignores case, hyphens and extra whitespace" to { check(ExercisePicker.visible(ExerciseCatalog.names,"  PUSH up ",emptySet(),emptyList()).contains("Decline Push-up"));check(!ExercisePicker.visible(ExerciseCatalog.names,"push up",emptySet(),emptyList()).contains("Pull-up")) },
        "Favourites filter excludes exercises already used" to { val a=ExercisePicker.available(listOf(DraftStrengthExercise("Push-up")));check(ExercisePicker.visible(a,"",setOf("Push-up","Plank"),emptyList(),ExercisePicker.Section.FAVOURITES)==listOf("Plank")) },
        "Recent filter respects most recent occurrence" to { check(ExercisePicker.visible(ExerciseCatalog.names,"",setOf("Plank"),listOf("Pull-up","Plank","Push-up"),ExercisePicker.Section.RECENT)==listOf("Pull-up","Plank","Push-up")) },
        "All list prioritizes favourite and recent exercises" to { check(ExercisePicker.visible(ExerciseCatalog.names,"",setOf("Plank"),listOf("Pull-up" )).take(2)==listOf("Plank","Pull-up")) },
        "Primary muscle filtering does not count indirect muscle work" to { val result=ExercisePicker.visible(ExerciseCatalog.names,"",emptySet(),emptyList(),muscle=MuscleGroup.BICEPS);check("Backpack Bicep Curl" in result);check("Pull-up" !in result) },
        "Empty placeholder permits ten exercises and is replaced" to { val d=listOf(DraftStrengthExercise());check(ExercisePicker.capacity(d)==10);val out=ExercisePicker.append(d,listOf("Push-up","Plank")){null};check(out.map{it.name}==listOf("Push-up","Plank")) },
        "Populated placeholder is not discarded" to { val d=listOf(DraftStrengthExercise(sets=listOf(DraftStrengthSet("5"))));check(ExercisePicker.capacity(d)==9);check(ExercisePicker.append(d,listOf("Push-up")){null}.first()==d.first()) },
        "Multi-add retains actual measurements and initializes blank targets" to { val d=listOf(DraftStrengthExercise("Push-up",sets=listOf(DraftStrengthSet("12","0","1",true))));val t=StrengthTarget(3,6,10,1,2,120);val out=ExercisePicker.append(d,listOf("Pull-up","Plank")){if(it=="Pull-up")t else null};check(out.first()==d.first());check(out[1].target==t&&out[1].sets==List(3){DraftStrengthSet()});check(out[2].sets==listOf(DraftStrengthSet())) },
        "Reject duplicate, existing, unknown, empty and over-capacity selections" to { val d=listOf(DraftStrengthExercise("Push-up"));for(s in listOf(listOf("Plank","Plank"),listOf("Push-up"),listOf("Fake"),emptyList(),ExerciseCatalog.names.filter{it!="Push-up"}.take(10)))check(runCatching{ExercisePicker.append(d,s){null}}.isFailure) },
        "New unchecked exercises do not enter history or change session identity" to { val d=StrengthSessionDraft.fresh().copy(exercises=listOf(DraftStrengthExercise("Push-up",sets=listOf(DraftStrengthSet("12","0","2",true)))));val next=d.copy(exercises=ExercisePicker.append(d.exercises,listOf("Pull-up","Plank")){null});check(next.record()==d.record());check(next.id==d.id&&next.timestamp==d.timestamp) },
        "Recent exercises are derived from saved strength sessions newest first" to { fun record(name:String,time:Long)=StrengthSessionDraft.fresh(time).copy(exercises=listOf(DraftStrengthExercise(name,sets=listOf(DraftStrengthSet("10",done=true))))).record()
            check(ExercisePicker.recent(listOf(record("Push-up",1000),record("Plank",3000),record("Push-up",2000)))==listOf("Plank","Push-up")) }
    )
    @JvmStatic fun main(args: Array<String>) { cases().forEach { (name, run) -> run();println("PASS $name") };println("${cases().size}/${cases().size} exercise picker checks passed") }
}
