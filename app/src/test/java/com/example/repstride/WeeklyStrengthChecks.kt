package com.example.repstride
import java.util.TimeZone
object WeeklyStrengthChecks {
    private val zone = TimeZone.getTimeZone("Asia/Kuala_Lumpur")
    private fun at(day:Int,hour:Int=10)=HistoryDay(2026,12,day).calendar(zone).timeInMillis+hour*3600000L
    private val now=at(12)
    private fun e(name:String="Push-up",q:List<Int> = listOf(8,10),rir:List<Int?> = emptyList())=ExerciseInput(name,null,null,q,rirBySet=rir)
    private fun w(id:String,time:Long=now,inputs:List<ExerciseInput> = listOf(e()),info:WorkoutSessionInfo?=null)=ActivityRecord(id,time,workout=FitnessCalculator.analyzeWorkout(inputs,info))
    private fun run(id:String="run",type:String="Easy run")=ActivityRecord(id,now,run=RunningCalculator.analyze(RunInput(type,500,30,0,null)))
    private fun summary(vararg rows:ActivityRecord)=DashboardCalculator.summarize(rows.toList(),now,zone)
    fun cases():List<Pair<String,()->Unit>> = listOf(
        "Empty weekly strength has unknown measurements" to {check(summary().strength==WeeklyStrength())},
        "Mixed multi-exercise session counts once" to {val s=summary(w("a",inputs=listOf(e(),e("Plank",listOf(30,40)))));check(s.strength.sessions==1&&s.strength.sets==4&&s.strength.repSets==2&&s.holdSeconds==70&&s.repetitions==18)},
        "Same day AM and PM count separately" to {val s=summary(w("am",at(12,8),info=WorkoutSessionInfo("AM Saturday")),w("pm",at(12,9),info=WorkoutSessionInfo("PM Saturday")));check(s.sessions==2&&s.strength.sessions==2&&s.strength.latestSessionName=="PM Saturday")},
        "Run and walk excluded from strength" to {val s=summary(run(),run("walk","Brisk Walking"),w("a"));check(s.sessions==3&&s.strength.sessions==1&&s.hybrid.runningSessions==1&&s.hybrid.walkingSessions==1)},
        "Missing RIR distinct from measured zero" to {val s=summary(w("a",inputs=listOf(e(q=listOf(8,9,10,11,12),rir=listOf(null,0,1,2,5))))).strength;check(s.repSets==5&&s.rirRecordedSets==4&&s.rirOneTwoSets==2)},
        "Timed sets excluded from RIR denominator" to {val s=summary(w("a",inputs=listOf(e(rir=listOf(1,2)),e("Plank",listOf(30),listOf(null))))).strength;check(s.sets==3&&s.repSets==2&&s.rirRecordedSets==2)},
        "Unilateral sets counted once" to {val s=summary(w("a",inputs=listOf(e("Split Squat"))));check(s.repetitions==36&&s.strength.sets==2&&s.strength.repSets==2)},
        "Latest measured weekly weight not overwritten by missing weight" to {val s=summary(w("a",at(12,9),info=WorkoutSessionInfo("AM")),w("b",at(11),info=WorkoutSessionInfo("PM",bodyweightCentiKg=6200)),w("c",at(10),info=WorkoutSessionInfo("FULL",bodyweightCentiKg=6100))).strength;check(s.latestBodyweightCentiKg==6200&&s.latestSessionName=="AM")},
        "Duration coverage not inferred from absent records" to {val s=summary(w("a",info=WorkoutSessionInfo("AM",durationSeconds=600)),w("b"),w("c",info=WorkoutSessionInfo("PM",durationSeconds=1200))).strength;check(s.recordedDurationSeconds==1800L&&s.durationSessions==2&&s.sessions==3)},
        "Weekly bounds exclude old and next week" to {val s=summary(w("a",at(6),info=WorkoutSessionInfo("old",bodyweightCentiKg=7000)),w("b",at(7)),w("c",at(14)));check(s.strength.sessions==1&&s.strength.latestBodyweightCentiKg==null&&s.exerciseBests.isNotEmpty())},
        "Weekly-only accumulator omits lifetime maxima but retains totals" to {val rows=listOf(w("a"),run(),w("b",at(6)));val a=DashboardAccumulator(now,zone,includeRecords=false);rows.forEach(a::accept);val full=summary(*rows.toTypedArray());val quick=a.finish();check(quick.strength==full.strength&&quick.days==full.days&&quick.hybrid==full.hybrid&&quick.exerciseBests.isEmpty()&&quick.longestRun==null)},
        "Short widget shows saved session set count" to {val r=w("a",info=WorkoutSessionInfo("AM Saturday"));check(r.title=="AM Saturday"&&WidgetData.sessionCompact(r,true)=="2 sets"&&WidgetData.sessionCompact(r,false)=="2 sets · 18 reps")},
        "Hold-only widget does not display zero reps for recorded holds" to {val r=w("a",inputs=listOf(e("Plank",listOf(45,45))));check(WidgetData.weeklyStrengthText(summary(r))=="90s holds"&&WidgetData.sessionCompact(r,false)=="2 sets · 90 sec")},
        "Running and legacy compact widget labels retained" to {check(WidgetData.sessionCompact(run(),true)=="5.00 km"&&WidgetData.compact(w("a"))=="18 reps"&&WidgetData.weeklyStrengthText(summary())=="0 reps")},
        "Bounded weekly aggregation does not mutate inputs" to {val r=w("a",info=WorkoutSessionInfo("AM"));val before=r.copy();val a=DashboardAccumulator(now,zone,false);repeat(500){a.accept(r.copy(id="r$it"))};check(a.finish().strength.sessions==500&&a.finish().recent.size==3&&r==before)}
    )
    @JvmStatic fun main(args:Array<String>){cases().forEach{(name,test)->test();println("PASS $name")};println("${cases().size}/${cases().size} weekly strength integration checks passed")}
}
