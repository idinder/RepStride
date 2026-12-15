package com.example.repstride

object FullStrengthEditChecks {
    private val push=ExerciseInput("Push-up",3,10,listOf(12,10),listOf(0,null),listOf(2,null),"Standard",StrengthTarget(3,8,12,1,2,120),true)
    private val plank=ExerciseInput("Plank",null,null,listOf(45),listOf(0))
    private val original=FitnessCalculator.analyzeWorkout(listOf(push,plank),WorkoutSessionInfo("AM Monday",notes="Original",bodyweightCentiKg=6200))
    private fun entries()=original.exercises.map{StrengthHistory.ExerciseEdit(it.input)}
    private fun added(name:String="Pull-up",quantity:String="7")=StrengthHistory.newExercise(name).copy(sets=listOf(StrengthHistory.SetEdit(quantity,"0","2")))
    private fun edit(rows:List<StrengthHistory.ExerciseEdit>)=StrengthHistory.editFull(original,"AM Monday","Original",rows)
    private fun reject(f:()->Unit){check(runCatching(f).exceptionOrNull() is IllegalArgumentException)}
    fun cases():List<Pair<String,()->Unit>> = listOf(
        "Add missed exercise retains original measurements and metadata" to {val r=edit(entries()+added());check(r.exercises.take(2)==original.exercises);check(r.session==original.session&&r.actual==29&&r.sets==4&&r.holdSeconds==45)},
        "Remove exercise preserves remaining records" to {val r=edit(entries().drop(1));check(r.exercises==original.exercises.drop(1)&&r.holdSeconds==45)},
        "Reorder preserves inputs" to {check(edit(entries().reversed()).exercises==original.exercises.reversed())},
        "New timed hold ignores repetition RIR" to {val r=edit(entries()+added("Hollow Body Hold","35"));check(r.holdSeconds==80&&r.exercises.last().input.rirBySet.isEmpty())},
        "Variation changes clear technique confirmation" to {val r=edit(listOf(entries().first().copy(variation="Close grip"),entries().last()));check(r.exercises.first().input.variation=="Close grip"&&r.exercises.first().input.techniqueConsistent==null)},
        "Reject empty sessions and invalid or duplicate exercises" to {reject{edit(emptyList())};reject{edit(entries()+added("Push-up"))};reject{edit(entries()+added(quantity=""))};reject{StrengthHistory.newExercise("Not in catalog")}},
        "Missing added resistance and RIR stay missing" to {val r=edit(entries()+added().copy(sets=listOf(StrengthHistory.SetEdit("5","",""))));check(r.exercises.last().input.loadsCentiKg.isEmpty()&&r.exercises.last().input.rirBySet.isEmpty())},
        "No edits preserve original session" to {check(edit(entries())==original)}
    )
    @JvmStatic fun main(args:Array<String>){cases().forEach{(n,f)->f();println("PASS $n")};println("${cases().size}/${cases().size} full edit checks passed")}
}
