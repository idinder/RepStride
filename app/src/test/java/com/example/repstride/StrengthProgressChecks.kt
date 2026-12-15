package com.example.repstride

import java.util.TimeZone

object StrengthProgressChecks {
    private val zone=TimeZone.getTimeZone("UTC")
    private fun e(name:String="Push-up",q:List<Int> = listOf(10,12),loads:List<Int?> = listOf(0,0),rir:List<Int?> = emptyList(),variation:String?=null)=ExerciseInput(name,null,null,q,loads,rir,variation)
    private fun w(id:String,time:Long,vararg exercises:ExerciseInput,info:WorkoutSessionInfo?=null)=ActivityRecord(id,time,workout=FitnessCalculator.analyzeWorkout(exercises.toList(),info))
    private fun data(vararg records:ActivityRecord,range:HistoryRange=HistoryRange(),key:StrengthExerciseKey?=null,load:Int?=null):StrengthProgressSnapshot {
        val a=StrengthProgressAccumulator(range,zone,key,load);records.sortedByDescending{it.timestamp}.forEach(a::accept);return a.finish()
    }
    fun cases():List<Pair<String,()->Unit>> = listOf(
        "empty history" to {val s=data();check(s.sessions==0L&&s.bestQuantity==null&&s.series.isEmpty())},
        "running excluded" to {val s=data(ActivityRecord("run",1000,run=RunningCalculator.analyze(RunInput("Easy run",300,25,0,null))));check(s.sessions==0L)},
        "one multi-exercise session" to {val s=data(w("a",1000,e(),e("Plank",listOf(30,40))));check(s.sessions==1L&&s.sets==4L&&s.reps==22L&&s.holdSeconds==70L)},
        "unilateral reps doubled but sets not doubled" to {val s=data(w("a",1000,e("Split Squat")));check(s.reps==44L&&s.sets==2L&&s.muscles[MuscleGroup.QUADS]?.direct==2L)},
        "date boundaries exclusive end" to {val s=data(w("a",100,e()),w("b",200,e()),w("c",99,e()),range=HistoryRange(100,200));check(s.sessions==1L)},
        "separate variations case insensitive" to {val s=data(w("a",200,e(variation="Wide")),w("b",100,e(variation="wide")),w("c",50,e()));check(s.exerciseKeys.size==2&&s.selectedSessions==2L)},
        "load cohort filters mixed resistance" to {val s=data(w("a",1000,e(q=listOf(10,12,15),loads=listOf(0,200,200))),load=200);check(s.bestQuantity==15&&s.series[StrengthMetric.TOTAL]!!.single().value==27.0)},
        "unknown load distinct from explicit zero" to {val s=data(w("a",1000,e(loads=listOf(null,0))),load=-1);check(s.loads==listOf(-1,0)&&s.bestQuantity==10&&s.maxLoad==0)},
        "legacy missing loads never become zero" to {val s=data(w("a",1000,e(loads=emptyList())));check(s.load==-1&&s.maxLoad==null)},
        "RIR missing and zero distinct" to {val s=data(w("a",1000,e(rir=listOf(0,null))));check(s.selectedRirCount==1L&&s.rirCounts[0]==1L&&s.series[StrengthMetric.RIR]!!.single().value==0.0)},
        "RIR five plus capped and labelled" to {val s=data(w("a",1000,e(rir=listOf(5,1))));check(s.rirCounts[5]==1L&&s.series[StrengthMetric.RIR]!!.single().value==3.0)},
        "hold seconds separate" to {val s=data(w("a",1000,e("Plank",listOf(45,60))));check(s.bestQuantity==60&&s.reps==0L&&s.selectedRirCount==0L)},
        "direct and indirect disjoint" to {val s=data(w("a",1000,e()));check(s.muscles[MuscleGroup.CHEST]==MuscleSets(2,0)&&s.muscles[MuscleGroup.TRICEPS]==MuscleSets(0,2))},
        "all catalog exercises mapped" to {check(ExerciseCatalog.names.all{StrengthMuscles.of(it)!=null&&StrengthMuscles.of(it)!!.direct.intersect(StrengthMuscles.of(it)!!.indirect).isEmpty()})},
        "unclassified exercises counted without invented muscles" to {val s=data(w("a",1000,e("Legacy move")));check(s.unmappedSets==2L&&s.muscles.isEmpty())},
        "bodyweight only from recorded sessions" to {val s=data(w("a",200,e()),w("b",100,e(),info=WorkoutSessionInfo("AM",bodyweightCentiKg=6250)));check(s.latestBodyweight==6250&&s.series[StrengthMetric.BODYWEIGHT]!!.single().value==62.5)},
        "session metadata optional" to {val s=data(w("a",1000,e(),info=WorkoutSessionInfo("AM",durationSeconds=1200,rpe=7)));check(s.series[StrengthMetric.SESSION_RPE]!!.single().value==7.0&&s.series[StrengthMetric.SESSION_DURATION]!!.single().value==1200.0)},
        "bounded charts but full totals and record" to {val rows=(1..100).map{w("$it",it.toLong(),e(q=listOf(if(it==1)99 else 10,12)))};val s=data(*rows.toTypedArray());check(s.sessions==100L&&s.sets==200L&&s.bestQuantity==99&&s.series[StrengthMetric.BEST]!!.size==24)},
        "weekly Monday boundary" to {val mon=HistoryDay(2026,12,7).calendar(zone).timeInMillis;val s=data(w("a",mon,e()),w("b",mon-1,e()));check(s.weeks.map{it.label}==listOf("2026-11-30","2026-12-07"))},
        "same day sessions not merged" to {val s=data(w("am",1000,e()),w("pm",2000,e()));check(s.sessions==2L&&s.selectedSessions==2L&&s.weeks.single().sessions==2L)},
        "explicit exercise selection independent of newest" to {val key=StrengthExerciseKey("pull-up","");val s=data(w("a",200,e()),w("b",100,e("Pull-up")),key=key);check(s.key==key&&s.selectedSessions==1L&&s.sessions==2L)}
    )
    @JvmStatic fun main(args:Array<String>){cases().forEach{(name,test)->test();println("PASS $name")};println("${cases().size}/${cases().size} strength analytics checks passed")}
}
