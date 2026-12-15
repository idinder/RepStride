package com.example.repstride

object StrengthSessionChecks {
    private fun base()=StrengthSessionDraft.fresh(1797030000000L)
    private fun set(q:String="12",load:String="0",rir:String="2",done:Boolean=true)=DraftStrengthSet(q,load,rir,done)
    private fun session(vararg e:DraftStrengthExercise)=base().copy(exercises=e.toList())
    private fun push(vararg sets:DraftStrengthSet)=DraftStrengthExercise("Push-up",sets=sets.toList())
    private fun rejects(block:()->Unit){check(runCatching(block).exceptionOrNull() is IllegalArgumentException)}
    fun cases():List<Pair<String,()->Unit>> = listOf(
        "stable ID and timestamp" to { val d=session(push(set()));check(d.record().id==d.id&&d.record().timestamp==d.timestamp&&d.record()==d.record()) },
        "named multi-exercise session" to { val d=session(push(set()),DraftStrengthExercise("Pull-up",sets=listOf(set("5")))).copy(name="AM Monday",kind=WorkoutSessionKind.AM);val r=d.record();check(r.title=="AM Monday"&&r.workout!!.exercises.size==2&&r.workout!!.sets==2) },
        "unchecked measurements omitted" to { val d=session(push(set("12"),set("not valid",done=false),set("8")),DraftStrengthExercise("",sets=listOf(set(done=false))));val r=d.record().workout!!;check(r.exercises.size==1&&r.exercises[0].input.actualReps==listOf(12,8)&&d.incompleteSets==2) },
        "no completed sets cannot save" to { rejects { base().record() } },
        "checked blank quantity rejected" to { rejects { session(push(set(""))).record() } },
        "invalid load rejected" to { rejects { session(push(set(load="-1"))).record() } },
        "optional versus zero load and RIR" to { val x=session(push(set(load="",rir=""),set(load="0",rir="0"),set(load="1.25",rir="5"))).record().workout!!.exercises.single().input;check(x.loadsCentiKg==listOf(null,0,125)&&x.rirBySet==listOf(null,0,5)) },
        "invalid RIR rejected" to { rejects { session(push(set(rir="6"))).record() } },
        "timed exercise omits repetition RIR" to { val x=session(DraftStrengthExercise("Plank",sets=listOf(set("45")))).record().workout!!;check(x.holdSeconds==45&&x.actual==0&&x.exercises.single().input.rirBySet.isEmpty()) },
        "per-leg totals remain correct" to { val x=session(DraftStrengthExercise("Bulgarian Split Squat",sets=listOf(set("8")))).record().workout!!;check(x.actual==16) },
        "optional session details" to { val d=session(push(set())).copy(notes="  Test  ",durationMinutes="35",rpe="7",bodyweight="65.25");val s=d.record().workout!!.session!!;check(s.notes=="Test"&&s.durationSeconds==2100&&s.rpe==7&&s.bodyweightCentiKg==6525) },
        "invalid optional duration and bodyweight" to { rejects { session(push(set())).copy(durationMinutes="1441").record() };rejects { session(push(set())).copy(bodyweight="0").record() } },
        "custom names and variation" to { val d=session(DraftStrengthExercise("Push-up","Close stance",listOf(set()))).copy(kind=WorkoutSessionKind.CUSTOM,name=" My push day ");val r=d.record();check(r.title=="My push day"&&r.workout!!.exercises.single().input.variation=="Close stance") },
        "duplicate exercise not saved" to { rejects { session(push(set()),push(set())).record() } },
        "paused draft retains values" to { val d=session(push(set())).copy(paused=true);check(d.copy(paused=false).record()==d.record()) },
        "new draft ID differs" to { check(base().id!=base().id) }
    )
    @JvmStatic fun main(args:Array<String>){val tests=cases();tests.forEach{(n,f)->f();println("PASS $n")};println("${tests.size}/${tests.size} strength session checks passed")}
}
