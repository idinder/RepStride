package com.example.repstride

import java.util.Locale
import java.util.UUID

/** Templates describe plans, never actual completed performance. */
data class StrengthPlanExercise(val name:String,val variation:String="",val target:StrengthTarget?=null,val sets:Int=target?.sets?:1) {
    init { require(name in ExerciseCatalog.names && variation.length<=80 && sets in 1..10);target?.validateFor(name) }
    fun blank()=DraftStrengthExercise(name,variation,List(target?.sets?:sets){DraftStrengthSet()},target)
}
data class StrengthTemplate(val id:String=UUID.randomUUID().toString(),val name:String,val exercises:List<StrengthPlanExercise>,val description:String="") {
    init { require(runCatching{UUID.fromString(id).toString()==id}.getOrDefault(false));require(name.isNotBlank()&&name==name.trim()&&name.length<=100);require(description.length<=240);require(exercises.size in 1..10&&exercises.map{it.name}.distinct().size==exercises.size) }
    fun start(now:Long=System.currentTimeMillis())=StrengthSessionDraft.fresh(now).copy(kind=WorkoutSessionKind.CUSTOM,name=name,exercises=exercises.map{it.blank()})
    companion object {
        fun fromDraft(name:String,draft:StrengthSessionDraft,id:String=UUID.randomUUID().toString())=StrengthTemplate(id,name.trim(),draft.exercises.map{StrengthPlanExercise(it.name,it.variation,it.target,it.sets.size)})
    }
}
object StrengthPlanRules {
    fun key(name:String,variation:String)=name.trim().lowercase(Locale.ROOT)+"\u001f"+variation.trim().lowercase(Locale.ROOT)
    fun target(name:String,sets:String,min:String,max:String,minRir:String,maxRir:String,rest:String):StrengthTarget {
        fun whole(raw:String,label:String)=raw.trim().toIntOrNull()?:throw IllegalArgumentException("Enter whole numbers for $label.")
        val timed=ExerciseUnits.timed(name)
        val t=StrengthTarget(whole(sets,"sets"),whole(min,"minimum"),whole(max,"maximum"),if(timed||minRir.isBlank())null else whole(minRir,"minimum RIR"),if(timed||maxRir.isBlank())null else whole(maxRir,"maximum RIR"),if(rest.isBlank())null else whole(rest,"rest"))
        t.validateFor(name);require(t.restSeconds==null||t.restSeconds in 5..600){"Rest must be 5–600 seconds."};return t
    }
    fun description(t:StrengthTarget,name:String):String = "${t.sets} sets × ${t.minQuantity}–${t.maxQuantity} ${if(ExerciseUnits.timed(name))"sec" else if(ExerciseCatalog.perLeg(name))"reps/leg" else "reps"}"+(t.minRir?.let{" · $it–${t.maxRir} RIR"}?:"")+(t.restSeconds?.let{" · ${it}s rest"}?:"")
    fun advice(input:ExerciseInput):String=when(StrengthProgression.decision(input)) {
        ProgressionDecision.NO_TARGET -> "No personal target set."
        ProgressionDecision.INSUFFICIENT_SETS -> "Set count differs from target; review before progressing."
        ProgressionDecision.REVIEW_DIFFICULTY -> "Below minimum target. Review difficulty, rest and recovery."
        ProgressionDecision.KEEP_BUILDING -> "Maintain difficulty and work towards the upper target with the intended effort."
        ProgressionDecision.INSUFFICIENT_EVIDENCE -> "Upper target reached; verify consistent technique, recorded resistance and effort before progressing."
        ProgressionDecision.CONSIDER_PROGRESSION -> "Upper target reached with recorded conditions. Consider a small resistance or difficulty increase; maintain technique."
    }
}
