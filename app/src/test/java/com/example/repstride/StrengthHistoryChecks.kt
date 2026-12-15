package com.example.repstride
object StrengthHistoryChecks {
    private val legacy=ActivityRecord("legacy-id",1797030000000L,workout=FitnessCalculator.analyzeWorkout(listOf(ExerciseInput("Push-up",3,10,listOf(12,10),listOf(0,null)),ExerciseInput("Plank",null,null,listOf(40)))))
    private val w=legacy.workout!!
    private fun rejects(f:()->Unit){check(runCatching(f).exceptionOrNull() is IllegalArgumentException)}
    fun cases():List<Pair<String,()->Unit>> = listOf(
        "rename preserves legacy exercises" to {val renamed=StrengthHistory.rename(w,"AM Monday");check(renamed.exercises==w.exercises&&renamed.session!!.name=="AM Monday")},
        "blank name rejected" to {rejects{StrengthHistory.rename(w,"  ")}},
        "missing RIR distinguished from zero" to {check(StrengthHistory.setText(w.exercises.first().input,0).contains("RIR not recorded"));check(StrengthHistory.setText(w.exercises.first().input.copy(rirBySet=listOf(0,null)),0).contains("0 RIR"))},
        "hold rows omit RIR" to {check(!StrengthHistory.setText(w.exercises.last().input,0).contains("RIR"))},
        "explicit zero resistance and unknown preserved" to {val rows=StrengthHistory.rows(w.exercises.first().input);check(rows[0].load=="0"&&rows[1].load=="")},
        "edit preserves targets and exercise identities" to {val new=StrengthHistory.edit(w,"AM Monday","note",listOf(listOf(StrengthHistory.SetEdit("13","0","2")),listOf(StrengthHistory.SetEdit("50","",""))));check(new.exercises.first().input.targetSets==3&&new.exercises.first().input.targetReps==10&&new.actual==13&&new.holdSeconds==50&&new.session!!.notes=="note")},
        "edit rejects invalid quantities and resistance" to {rejects{StrengthHistory.edit(w,"AM","",listOf(listOf(StrengthHistory.SetEdit("0","0","")),StrengthHistory.rows(w.exercises.last().input)))};rejects{StrengthHistory.edit(w,"AM","",listOf(listOf(StrengthHistory.SetEdit("10","-2","")),StrengthHistory.rows(w.exercises.last().input)))}},
        "repeat creates new ID and blank measurements" to {val next=StrengthHistory.repeat(legacy,1797031000000L);check(next.id!=legacy.id&&next.timestamp!=legacy.timestamp&&next.exercises.size==2&&next.exercises.flatMap{it.sets}.all{it==DraftStrengthSet()})},
        "repeat excludes notes and bodyweight" to {val named=legacy.copy(workout=w.copy(session=WorkoutSessionInfo("AM Monday",notes="old",bodyweightCentiKg=6500)));val next=StrengthHistory.repeat(named);check(next.name=="AM Monday"&&next.notes==""&&next.bodyweight=="")},
        "unknown loads prevent comparable session claim" to {check(!StrengthHistory.comparablePlan(w,w))},
        "same variation load and set count comparable" to {val e=ExerciseInput("Push-up",null,null,listOf(10,12),listOf(0,0),variation="Close");val a=FitnessCalculator.analyzeWorkout(listOf(e));val b=FitnessCalculator.analyzeWorkout(listOf(e.copy(actualReps=listOf(12,12))));check(StrengthHistory.comparablePlan(a,b));check(!StrengthHistory.comparablePlan(a,FitnessCalculator.analyzeWorkout(listOf(e.copy(variation="Wide")))))},
        "same day independent IDs" to {val other=legacy.copy(id="other-id",workout=StrengthHistory.rename(w,"PM Monday"));check(other.id!=legacy.id&&other.timestamp==legacy.timestamp&&legacy.title!=other.title)}
    )
    @JvmStatic fun main(args:Array<String>){cases().forEach{(n,f)->f();println("PASS $n")};println("${cases().size}/${cases().size} strength history checks passed")}
}
