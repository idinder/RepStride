package com.example.repstride

object QuickSetLoggerChecks {
    fun cases():List<Pair<String,()->Unit>> = listOf(
        "Rep controls bounded and blank preserved at zero" to {check(QuickSetLogger.step("Push-up","",1)=="1");check(QuickSetLogger.step("Push-up","1",-1)=="");check(QuickSetLogger.step("Push-up","100",1)=="100")},
        "Hold controls use five seconds and clamp at limit" to {check(QuickSetLogger.step("Plank","",1)=="5");check(QuickSetLogger.step("Plank","598",1)=="600");check(QuickSetLogger.step("Plank","3",-1)=="")},
        "Invalid entries are not silently overwritten" to {check(QuickSetLogger.step("Push-up","101",-1)==null);check(QuickSetLogger.step("Push-up","bad",1)==null);check(QuickSetLogger.step("", "2",1)==null)},
        "Only valid measured sets may be checked" to {check(!QuickSetLogger.valid("Push-up",DraftStrengthSet()));check(!QuickSetLogger.valid("Push-up",DraftStrengthSet("10","501","2")));check(!QuickSetLogger.valid("Push-up",DraftStrengthSet("10","0","6")));check(QuickSetLogger.valid("Push-up",DraftStrengthSet("10","0","0")))},
        "Copy never auto-completes or overwrites a completed set" to {val a=DraftStrengthSet("12","2.5","0",true);check(QuickSetLogger.copy("Push-up",a,DraftStrengthSet())==a.copy(done=false));check(QuickSetLogger.copy("Push-up",a,a)==null);check(QuickSetLogger.copy("Push-up",a.copy(done=false),DraftStrengthSet())==null)},
        "Copy keeps missing versus explicit zero load distinct" to {for(w in listOf("","0")){val s=DraftStrengthSet("8",w,"",true);check(QuickSetLogger.copy("Pull-up",s,DraftStrengthSet())?.load==w)}},
        "Timed copying does not copy repetition RIR" to {check(QuickSetLogger.copy("Plank",DraftStrengthSet("45","0","2",true),DraftStrengthSet())==DraftStrengthSet("45","0","",false))},
        "Added set carries only valid load, not quantity or RIR" to {check(QuickSetLogger.newSet(DraftStrengthSet("10","2.5","1",true))==DraftStrengthSet(load="2.5"));check(QuickSetLogger.newSet(DraftStrengthSet(load="0")).load=="0");check(QuickSetLogger.newSet(DraftStrengthSet(load="999")).load=="");check(QuickSetLogger.newSet(null)==DraftStrengthSet())},
        "Focus navigation respects boundaries" to {check(QuickSetLogger.next(0,-1,3)==null);check(QuickSetLogger.next(1,1,3)==2);check(QuickSetLogger.next(2,1,3)==null);check(QuickSetLogger.next(null,1,3)==null)},
        "Rest duration uses valid exercise preference or current manual value" to {check(QuickSetLogger.restSeconds(180,"60")==180);check(QuickSetLogger.restSeconds(null,"60")==60);check(QuickSetLogger.restSeconds(null,"4")==null);check(QuickSetLogger.restSeconds(601,"60")==null)},
        "Unchecked copied measurements cannot enter saved history" to {val a=DraftStrengthSet("12","0","2",true);val b=requireNotNull(QuickSetLogger.copy("Push-up",a,DraftStrengthSet()));val d=StrengthSessionDraft.fresh().copy(exercises=listOf(DraftStrengthExercise("Push-up",sets=listOf(a,b))));val record=d.record();check(record.id==d.id);check(record.workout!!.exercises.single().input.actualReps==listOf(12));check(d.incompleteSets==1)}
    )
    @JvmStatic fun main(args:Array<String>){cases().forEach{(n,f)->f();println("PASS $n")};println("${cases().size}/${cases().size} quick logger checks passed")}
}
