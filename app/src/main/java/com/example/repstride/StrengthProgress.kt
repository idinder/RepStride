package com.example.repstride

import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

/** Exercise variation identity; an unspecified variation is not assumed to be a named variation. */
data class StrengthExerciseKey(val name:String,val variation:String) {
    val label get()=if(variation.isBlank()) name else "$name · $variation"
    companion object { fun of(e:ExerciseInput)=StrengthExerciseKey(e.name.trim().lowercase(Locale.ROOT),e.variation.orEmpty().trim().lowercase(Locale.ROOT)) }
}
enum class MuscleGroup(val label:String) { CHEST("Chest"), BACK("Back"), SHOULDERS("Shoulders"), BICEPS("Biceps"), TRICEPS("Triceps"), QUADS("Quadriceps"), HAMSTRINGS("Hamstrings"), GLUTES("Glutes"), CALVES("Calves"), CORE("Core") }
data class MuscleMapping(val direct:Set<MuscleGroup>,val indirect:Set<MuscleGroup> = emptySet())
/** Approximate catalog classification, not a measure of activation or effective hypertrophy sets. */
object StrengthMuscles {
    fun of(name:String):MuscleMapping? {
        fun map(d:Set<MuscleGroup>,i:Set<MuscleGroup> = emptySet())=MuscleMapping(d,i-d)
        val c=MuscleGroup.CHEST;val b=MuscleGroup.BACK;val s=MuscleGroup.SHOULDERS;val bi=MuscleGroup.BICEPS;val t=MuscleGroup.TRICEPS;val q=MuscleGroup.QUADS;val h=MuscleGroup.HAMSTRINGS;val g=MuscleGroup.GLUTES;val ca=MuscleGroup.CALVES;val co=MuscleGroup.CORE
        return when(name.trim().lowercase(Locale.ROOT)) {
            "push-up","decline push-up" -> map(setOf(c),setOf(t,s,co))
            "diamond push-up" -> map(setOf(t,c),setOf(s,co))
            "dip" -> map(setOf(c,t),setOf(s))
            "pike push-up" -> map(setOf(s),setOf(t,co))
            "pull-up","chin-up","australian pull-up","backpack row" -> map(setOf(b),setOf(bi,s))
            "backpack bicep curl" -> map(setOf(bi))
            "squat","lunge","split squat","bulgarian split squat" -> map(setOf(q,g),setOf(h,co))
            "backpack romanian deadlift" -> map(setOf(h,g),setOf(b,co))
            "calf raises" -> map(setOf(ca))
            "sit-up","leg raise","hanging knee raise","plank","hollow body hold" -> map(setOf(co))
            else -> null
        }
    }
}
enum class StrengthMetric(val label:String) { BEST("Best set at selected load"), TOTAL("Total at selected load"), SETS("Recorded sets (all loads)"), MAX_LOAD("Heaviest recorded added load"), RIR("Mean recorded RIR (5+ counted as 5)"), BODYWEIGHT("Bodyweight at session"), SESSION_RPE("Session RPE"), SESSION_DURATION("Recorded session duration") }
data class MuscleSets(val direct:Long=0,val indirect:Long=0)
data class StrengthWeek(val label:String,val sessions:Long,val sets:Long)
data class StrengthProgressSnapshot(val sessions:Long,val sets:Long,val reps:Long,val holdSeconds:Long,
    val selectedSessions:Long,val selectedSets:Long,val selectedRirCount:Long,val rirCounts:List<Long>,val exerciseKeys:List<StrengthExerciseKey>,val key:StrengthExerciseKey?,
    val loads:List<Int>,val load:Int?,val bestQuantity:Int?,val maxLoad:Int?,val latestBodyweight:Int?,
    val series:Map<StrengthMetric,List<ProgressPoint>>,val weeks:List<StrengthWeek>,val muscles:Map<MuscleGroup,MuscleSets>,val unmappedSets:Long,val clippedKeys:Boolean,val clippedLoads:Boolean)

/** Newest-first snapshot. Totals cover the whole range; charts retain only recent points. -1 = unknown load. */
class StrengthProgressAccumulator(private val range:HistoryRange,private val zone:TimeZone,
    requestedKey:StrengthExerciseKey?=null,requestedLoad:Int?=null) {
    private var key=requestedKey;private var load=requestedLoad
    private val keys=linkedSetOf<StrengthExerciseKey>();private val loads=linkedSetOf<Int>()
    private var clippedKeys=false;private var clippedLoads=false
    private var sessions=0L;private var sets=0L;private var reps=0L;private var holds=0L
    private var selectedSessions=0L;private var selectedSets=0L;private var rirCount=0L;private val rirs=LongArray(6)
    private var best:Int?=null;private var maxLoad:Int?=null;private var latestWeight:Int?=null
    private val series=mutableMapOf<StrengthMetric,MutableList<ProgressPoint>>()
    private val weeks=linkedMapOf<String,StrengthWeek>();private val muscles=mutableMapOf<MuscleGroup,MuscleSets>();private var unmapped=0L
    fun accept(record:ActivityRecord) {
        val w=record.workout?:return
        if(record.timestamp !in range.from until range.until)return
        val day=HistoryDay.at(record.timestamp,zone);val date=ProgressFormat.iso(day)
        val monday=day.calendar(zone).apply { add(Calendar.DAY_OF_MONTH,-((get(Calendar.DAY_OF_WEEK)+5)%7)) }
        val week=ProgressFormat.iso(HistoryDay.from(monday))
        sessions++;sets+=w.sets;reps+=w.actual;holds+=w.holdSeconds
        if(week in weeks || weeks.size<24) { val prev=weeks[week]?:StrengthWeek(week,0,0);weeks[week]=prev.copy(sessions=prev.sessions+1,sets=prev.sets+w.sets) }
        fun add(metric:StrengthMetric,value:Double,qualifier:String="") { val list=series.getOrPut(metric){mutableListOf()};if(list.size<24)list.add(ProgressPoint(date,value,qualifier)) }
        w.session?.bodyweightCentiKg?.let { if(latestWeight==null)latestWeight=it;add(StrengthMetric.BODYWEIGHT,it/100.0) }
        w.session?.rpe?.let { add(StrengthMetric.SESSION_RPE,it.toDouble()) }
        w.session?.durationSeconds?.let { add(StrengthMetric.SESSION_DURATION,it.toDouble()) }
        for(result in w.exercises) {
            val e=result.input;val n=e.actualReps.size;val k=StrengthExerciseKey.of(e)
            val mapping=StrengthMuscles.of(e.name)
            if(mapping==null)unmapped+=n else {
                for(m in mapping.direct){val old=muscles[m]?:MuscleSets();muscles[m]=old.copy(direct=old.direct+n)}
                for(m in mapping.indirect){val old=muscles[m]?:MuscleSets();muscles[m]=old.copy(indirect=old.indirect+n)}
            }
            if(k in keys || keys.size<100 || k==key)keys.add(k) else clippedKeys=true
            if(key==null)key=k
            if(key!=k)continue
            selectedSessions++;selectedSets+=n
            val rowLoads=e.actualReps.indices.map { e.loadsCentiKg.getOrNull(it)?:-1 }
            if(load==null)load=rowLoads.firstOrNull{it>=0}?:-1
            for(l in rowLoads) if(l in loads || loads.size<100 || l==load)loads.add(l) else clippedLoads=true
            val quantities=e.actualReps.filterIndexed { i,_->rowLoads[i]==load }
            val unit=if(e.timed)"sec" else if(e.perLeg)"reps/leg" else "reps"
            if(quantities.isNotEmpty()) {
                val high=quantities.maxOrNull()!!;best=maxOf(best?:0,high)
                val note="${quantities.size} matching set(s) · $unit"
                add(StrengthMetric.BEST,high.toDouble(),note);add(StrengthMetric.TOTAL,quantities.sum().toDouble(),note)
            }
            add(StrengthMetric.SETS,n.toDouble())
            rowLoads.filter{it>=0}.maxOrNull()?.let { maxLoad=maxOf(maxLoad?:0,it);add(StrengthMetric.MAX_LOAD,it/100.0,"not a strength estimate") }
            val measured=e.rirBySet.filterNotNull().takeUnless { e.timed }.orEmpty()
            for(r in measured){rirs[r]++;rirCount++}
            if(measured.isNotEmpty())add(StrengthMetric.RIR,measured.average(),"${measured.size}/$n sets recorded; 5+ capped")
        }
    }
    fun finish()=StrengthProgressSnapshot(sessions,sets,reps,holds,selectedSessions,selectedSets,rirCount,rirs.toList(),keys.toList().sortedBy{it.label},key,
        loads.sorted(),load,best,maxLoad,latestWeight,series.mapValues{it.value.asReversed().toList()},weeks.values.toList().asReversed(),muscles.toMap(),unmapped,clippedKeys,clippedLoads)
}
