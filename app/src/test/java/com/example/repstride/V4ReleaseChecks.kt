package com.example.repstride

import java.util.TimeZone

/** Cross-feature regression checks for the cumulative v4 release. No Android or live data. */
object V4ReleaseChecks {
    private val zone = TimeZone.getTimeZone("Asia/Kuala_Lumpur")
    private val now = HistoryDay(2026,12,12).calendar(zone).timeInMillis + 12*3600000L
    private val target = StrengthTarget(3,8,12,1,2,120)
    private fun push(variation:String?=null, load:Int?=0, rir:List<Int?> = listOf(2,2,1)) =
        ExerciseInput("Push-up",null,null,listOf(12,12,12),listOf(load,load,load),rir,variation,target,true)
    private fun workout(id:String,time:Long=now,name:String?=null, inputs:List<ExerciseInput> = listOf(push())) =
        ActivityRecord(id,time,workout=FitnessCalculator.analyzeWorkout(inputs,name?.let { WorkoutSessionInfo(it) }))
    private fun progress(rows:List<ActivityRecord>,key:StrengthExerciseKey?=null,load:Int?=null) =
        StrengthProgressAccumulator(HistoryRange(),zone,key,load).also { a -> rows.sortedByDescending { it.timestamp }.forEach(a::accept) }.finish()
    fun cases():List<Pair<String,()->Unit>> = listOf(
        "Legacy records retain title and boundaries after new sessions" to {
            val legacy=workout("legacy",now-86400000L,inputs=listOf(ExerciseInput("Push-up",3,10,listOf(8,9))))
            val am=workout("am",now-3600000L,"AM Saturday"); val pm=workout("pm",now,"PM Saturday")
            val rows=listOf(legacy,am,pm);val d=DashboardCalculator.summarize(rows,now,zone);val p=progress(rows)
            check(legacy.title=="Push-up"&&legacy.workout!!.session==null&&legacy.workout.exercises.single().input.rirBySet.isEmpty())
            check(d.sessions==3&&d.strength.sessions==3&&d.sets==8&&p.sets==8L&&p.sessions==3L)
            check(rows.map{it.workoutSessionId}.distinct().size==3)
        },
        "Template repeat does not copy actual results or reuse identity" to {
            val original=workout("old",name="AM Saturday")
            val draft=StrengthHistory.repeat(original,now+1)
            check(draft.id!=original.id&&draft.exercises.single().target==target)
            check(draft.exercises.single().sets.all { it==DraftStrengthSet() })
            check(runCatching { draft.record() }.isFailure)
        },
        "Completed-only draft reconciles weekly volume and analytics" to {
            val draft=StrengthSessionDraft.fresh(now).copy(name="PM Saturday",exercises=listOf(
                DraftStrengthExercise("Push-up",sets=listOf(DraftStrengthSet("12","0","0",true),DraftStrengthSet("10","","",true),DraftStrengthSet("12","0","2",false))),
                DraftStrengthExercise("Plank",sets=listOf(DraftStrengthSet("45","0","",true)))))
            val record=draft.record();val d=DashboardCalculator.summarize(listOf(record),now,zone);val p=progress(listOf(record))
            check(record.id==draft.id&&record.workout!!.sets==3&&d.repetitions==22&&d.holdSeconds==45)
            check(d.strength.rirRecordedSets==1&&d.strength.rirOneTwoSets==0&&p.reps==22L&&p.holdSeconds==45L)
        },
        "Rename preserves original exercises and does not alter totals" to {
            val old=workout("saved",name="AM Saturday");val updated=old.copy(workout=StrengthHistory.rename(old.workout!!,"Upper body"))
            check(updated.id==old.id&&updated.timestamp==old.timestamp&&updated.workout!!.exercises==old.workout.exercises)
            check(progress(listOf(updated))==progress(listOf(old)))
        },
        "Correcting a set updates the same session totals" to {
            val old=workout("saved",name="AM Saturday");val rows=StrengthHistory.rows(old.workout!!.exercises.single().input)
            val edited=old.copy(workout=StrengthHistory.edit(old.workout,"AM Saturday","Corrected",listOf(rows.mapIndexed { i,r -> if(i==0)r.copy(quantity="10") else r })))
            val d=DashboardCalculator.summarize(listOf(edited),now,zone)
            check(d.sessions==1&&d.sets==3&&d.repetitions==34&&progress(listOf(edited)).reps==34L)
            check(edited.workout!!.session!!.notes=="Corrected"&&edited.id==old.id)
        },
        "Missing RIR cannot trigger a progression recommendation" to {
            check(StrengthProgression.decision(push(rir=listOf(2,null,1)))==ProgressionDecision.INSUFFICIENT_EVIDENCE)
            check(StrengthProgression.decision(push())==ProgressionDecision.CONSIDER_PROGRESSION)
            check(StrengthProgression.decision(push(load=null))==ProgressionDecision.INSUFFICIENT_EVIDENCE)
        },
        "Variation and added load keep performance records separate" to {
            val standard=workout("standard",now-3,inputs=listOf(push()))
            val weighted=workout("weighted",now-2,inputs=listOf(push(load=500).copy(actualReps=listOf(7,7,7))))
            val decline=workout("variant",now-1,inputs=listOf(push("Close grip").copy(actualReps=listOf(20,20,20))))
            val key=StrengthExerciseKey.of(push());val rows=listOf(standard,weighted,decline)
            check(progress(rows,key,0).bestQuantity==12&&progress(rows,key,500).bestQuantity==7)
            check(!StrengthHistory.comparablePlan(standard.workout!!,weighted.workout!!))
            check(!StrengthHistory.comparablePlan(standard.workout,decline.workout!!))
        },
        "Weekly daily totals match the overview including runs and walking" to {
            val strength=workout("w",inputs=listOf(push(),ExerciseInput("Plank",null,null,listOf(40,30))))
            val run=ActivityRecord("r",now,run=RunningCalculator.analyze(RunInput("Easy run",500,35,0,null)))
            val walk=ActivityRecord("walk",now,run=RunningCalculator.analyze(RunInput("Brisk Walking",200,25,0,null)))
            val d=DashboardCalculator.summarize(listOf(strength,run,walk),now,zone)
            check(d.sessions==3&&d.distanceCentiKm==700&&d.hybrid.runningSessions==1&&d.hybrid.walkingSessions==1)
            check(d.days.sumOf { it.repetitions }==d.repetitions&&d.days.sumOf { it.holdSeconds }==d.holdSeconds&&d.days.sumOf { it.distanceCentiKm }==d.distanceCentiKm)
        }
    )
    @JvmStatic fun main(args:Array<String>) { val tests=cases();tests.forEach{(name,test)->test();println("PASS $name")};println("${tests.size}/${tests.size} v4 release checks passed") }
}
