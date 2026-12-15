package com.example.repstride

object StrengthPlanChecks {
    private val t=StrengthTarget(3,8,12,1,2,120)
    private fun draft(q:String="12",rir:String="2",load:String="0",technique:Boolean?=true)=StrengthSessionDraft.fresh(1797030000000L).copy(exercises=listOf(DraftStrengthExercise("Push-up","",List(3){DraftStrengthSet(q,load,rir,true)},t,technique)))
    private fun input(q:String="12",rir:String="2",load:String="0",technique:Boolean?=true)=draft(q,rir,load,technique).record().workout!!.exercises.single().input
    private fun rejects(f:()->Unit){check(runCatching(f).exceptionOrNull() is IllegalArgumentException)}
    fun cases():List<Pair<String,()->Unit>> = listOf(
        "target snapshot in completed session" to {check(input().strengthTarget==t&&input().techniqueConsistent==true)},
        "template contains plans not completed results" to {val d=draft();val x=StrengthTemplate.fromDraft("AM Monday",d).start();check(x.id!=d.id&&x.name=="AM Monday"&&x.exercises.single().sets==List(3){DraftStrengthSet()}&&x.exercises.single().techniqueConsistent==null&&x.exercises.single().target==t)},
        "template excludes personal performance context" to {val x=StrengthTemplate.fromDraft("Push",draft().copy(bodyweight="65",notes="fatigue",rpe="8",durationMinutes="30")).start();check(x.bodyweight==""&&x.notes==""&&x.rpe==""&&x.durationMinutes=="")},
        "targetless template retains set count" to {val d=draft().copy(exercises=listOf(DraftStrengthExercise("Pull-up",sets=List(4){DraftStrengthSet()})));check(StrengthTemplate.fromDraft("Pull",d).start().exercises.single().sets.size==4)},
        "template rejects duplicate exercises" to {rejects{StrengthTemplate("00000000-0000-0000-0000-000000000001","Bad",listOf(StrengthPlanExercise("Push-up"),StrengthPlanExercise("Push-up")))}},
        "template rejects unknown exercise" to {rejects{StrengthPlanExercise("Unknown")}},
        "target key distinguishes variations" to {check(StrengthPlanRules.key("Push-up","Close")!=StrengthPlanRules.key("Push-up","Wide"));check(StrengthPlanRules.key("Push-up","Close")==StrengthPlanRules.key("push-up"," close "))},
        "valid target parse" to {check(StrengthPlanRules.target("Push-up","3","8","12","1","2","120")==t)},
        "invalid range and rest rejected" to {rejects{StrengthPlanRules.target("Push-up","3","12","8","1","2","120")};rejects{StrengthPlanRules.target("Push-up","3","8","12","1","2","601")}},
        "timed target has no RIR" to {check(StrengthPlanRules.target("Plank","3","30","60","","","90").minRir==null)},
        "all targets met" to {check(StrengthProgression.decision(input())==ProgressionDecision.CONSIDER_PROGRESSION)},
        "middle range maintain" to {check(StrengthProgression.decision(input(q="10"))==ProgressionDecision.KEEP_BUILDING)},
        "below range review" to {check(StrengthProgression.decision(input(q="6"))==ProgressionDecision.REVIEW_DIFFICULTY)},
        "missing RIR or load not readiness" to {check(StrengthProgression.decision(input(rir=""))==ProgressionDecision.INSUFFICIENT_EVIDENCE);check(StrengthProgression.decision(input(load=""))==ProgressionDecision.INSUFFICIENT_EVIDENCE)},
        "unconfirmed technique not readiness" to {check(StrengthProgression.decision(input(technique=null))==ProgressionDecision.INSUFFICIENT_EVIDENCE)},
        "timed hold progression" to {val e=ExerciseInput("Plank",null,null,listOf(60,60,60),listOf(0,0,0),strengthTarget=StrengthTarget(3,30,60),techniqueConsistent=true);check(StrengthProgression.decision(e)==ProgressionDecision.CONSIDER_PROGRESSION)},
        "incomplete sets not readiness" to {check(StrengthProgression.decision(input().copy(actualReps=listOf(12,12)))==ProgressionDecision.INSUFFICIENT_SETS)}
    )
    @JvmStatic fun main(args:Array<String>){cases().forEach{(n,f)->f();println("PASS $n")};println("${cases().size}/${cases().size} strength plan checks passed")}
}
