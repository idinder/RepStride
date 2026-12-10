package com.example.repstride

import java.util.Calendar
import java.util.TimeZone
import java.util.Locale

/** Calendar ranges use local midnight and an exclusive end; no fixed 24h assumptions. */
enum class RunningPeriod(val label: String) {
    WEEK("This Week"), MONTH("This Month"), THREE("Last 3 Months"), SIX("Last 6 Months"), YEAR("This Year"), ALL("All Time"), CUSTOM("Custom Date Range");
    fun range(now: Long, zone: TimeZone, start: HistoryDay? = null, end: HistoryDay? = null): HistoryRange {
        if (this == ALL) return HistoryRange()
        if (this == CUSTOM) return HistoryRange.days(start, end, zone)
        val today = HistoryDay.at(now,zone)
        val first = today.calendar(zone)
        val last = today.calendar(zone)
        when(this) {
            WEEK -> { first.add(Calendar.DAY_OF_MONTH,-((first.get(Calendar.DAY_OF_WEEK)+5)%7)); last.timeInMillis=first.timeInMillis; last.add(Calendar.DAY_OF_MONTH,6) }
            MONTH -> return HistoryRange.days(HistoryDay(today.year,today.month,1),HistoryDay(today.year,today.month,last.getActualMaximum(Calendar.DAY_OF_MONTH)),zone)
            THREE, SIX -> { first.add(Calendar.MONTH,if(this==THREE) -3 else -6) }
            YEAR -> return HistoryRange.days(HistoryDay(today.year,1,1),HistoryDay(today.year,12,31),zone)
            else -> Unit
        }
        // Calendar.add may clamp to the last valid day of the target month.
        return HistoryRange.days(HistoryDay.from(first),HistoryDay.from(last),zone)
    }
}

data class IntervalGroup(val work: IntervalMeasure, val recovery: IntervalMeasure, val rounds: Int,
                         val recoveryType: RecoveryType, val finalRecovery: Boolean) {
    val label: String get() = "$rounds × ${quantity(work)} / ${quantity(recovery)} · ${recoveryType.name.lowercase()} · ${if(finalRecovery) "final recovery" else "no final recovery"}"
    companion object {
        private fun quantity(m: IntervalMeasure) = "${m.value}${if(m.unit==IntervalUnit.TIME) "s" else "m"}"
        fun of(c: IntervalConfiguration?): IntervalGroup? = c?.let { x ->
            val type=x.recoveryType ?: return null; val final=x.finalRecovery ?: return null
            IntervalGroup(x.work,x.recovery,x.plannedRounds,type,final)
        }
    }
}

enum class ProgressMetric(val label:String,val unit:String,val pace:Boolean=false) {
    PACE("Session pace","/km",true), HR("Average heart rate","bpm"), DISTANCE("Session distance","km"), DURATION("Session duration","time"), RPE("Session RPE","/10"), LOAD("Session training load","AU"),
    LONGEST("Longest distance so far","km"), WORK_PACE("Work interval pace","/km",true), FASTEST("Fastest work pace","/km",true), HARD_TIME("Hard running duration","time"), WORK_DISTANCE("Work distance","km"), ROUNDS("Completed rounds","rounds"), COMPLETION("Completion rate","%"), CONSISTENCY("Pace variation (CV)","%"), DETERIORATION("Pace deterioration","%"), WORK_HR("Average work heart rate","bpm"), GROUP_RPE("Equivalent session RPE","/10"), GROUP_LOAD("Equivalent session training load","AU"),
    TEMPO_PACE("Tempo phase pace","/km",true), TEMPO_TIME("Tempo phase duration","time"), TEMPO_HR("Tempo phase average HR","bpm"), TEMPO_DISTANCE("Tempo phase distance","km");
    fun format(value:Double):String = when {
        pace -> "${RunningCalculator.paceText(value)}/km"
        unit=="time" -> ProgressFormat.duration(value.toLong())
        unit=="%" -> String.format(Locale.US,"%.1f%%",value)
        unit=="/10" -> String.format(Locale.US,"%.0f/10",value)
        unit=="rounds" -> value.toInt().toString()
        else -> "${String.format(Locale.US,if(unit=="km") "%.2f" else "%.1f",value)} $unit"
    }
    val interval get()=this in WORK_PACE..GROUP_LOAD
    val tempo get()=this in TEMPO_PACE..TEMPO_DISTANCE
}
object ProgressFormat {
    fun duration(seconds:Long):String = String.format(Locale.US,"%d:%02d:%02d",seconds/3600,seconds/60%60,seconds%60)
    fun iso(day:HistoryDay):String=String.format(Locale.US,"%04d-%02d-%02d",day.year,day.month,day.day)
}
data class ProgressPoint(val label:String,val value:Double,val qualifier:String="")
data class VolumeBucket(val label:String,val sessions:Int,val metres:Long,val seconds:Long,val load:Double?,val loadCount:Int)
data class HrBand(val lower:Int,val count:Int,val earliest:ProgressPoint,val latest:ProgressPoint,val weightedPace:Double)
data class RunningProgressSnapshot(val volume:RunningVolume,val longestKm:Double?,val currentWeekKm:Double,
    val weeks:List<VolumeBucket>,val months:List<VolumeBucket>,val typeCounts:Map<String,Int>,
    val series:Map<ProgressMetric,List<ProgressPoint>>,val hrBands:List<HrBand>,val groups:List<IntervalGroup>,val group:IntervalGroup?,
    val comparison:String?,val comparedDates:String?,val matchedGroupSessions:Int,val clippedGroups:Boolean,val longestDate:String?)

/** Newest-first, one-pass local aggregation. Only recent chart points and two comparison records retained. */
class RunningProgressAccumulator(private val range:HistoryRange, private val now:Long,
    private val zone:TimeZone,private val type:String?=null,private val requestedGroup:IntervalGroup?=null) {
    private class Bucket { var n=0; var m=0L; var s=0L; var load=0.0; var known=0
        fun add(r:RunResult) { n++; m+=r.input.distanceCentiKm*10L; s+=r.durationSeconds; r.trainingLoad?.let { load+=it; known++ } }
        fun out(label:String)=VolumeBucket(label,n,m,s,load.takeIf { known>0 },known)
    }
    private class Band(val latest:ProgressPoint) { var earliest=latest; var count=0; var metres=0L; var seconds=0L }
    private val total=Bucket(); private val weekly=sortedMapOf<String,Bucket>(); private val monthly=sortedMapOf<String,Bucket>(); private val counts=linkedMapOf<String,Int>()
    private val series=mutableMapOf<ProgressMetric,MutableList<ProgressPoint>>(); private val bands=sortedMapOf<Int,Band>()
    private val groups=linkedSetOf<IntervalGroup>(); private var group=requestedGroup; private var clipped=false
    private var matched=0; private var newest:ActivityRecord?=null; private var previous:ActivityRecord?=null
    private var olderLongest=0.0; private var hrTime=0L; private var hrWeighted=0.0; private var longest:Double?=null; private var longestDate:String?=null; private var weekMetres=0L
    private val weekRange=RunningPeriod.WEEK.range(now,zone)
    fun accept(record:ActivityRecord) {
        val r=record.run ?: return
        if(r.input.type=="Brisk Walking" || record.timestamp !in range.from until range.until || (type!=null && r.input.type!=type)) return
        val day=HistoryDay.at(record.timestamp,zone); val date=ProgressFormat.iso(day)
        val monday=day.calendar(zone).apply { add(Calendar.DAY_OF_MONTH,-((get(Calendar.DAY_OF_WEEK)+5)%7)) }
        val week=ProgressFormat.iso(HistoryDay.from(monday)); val month=date.take(7)
        total.add(r); weekly.getOrPut(week){Bucket()}.add(r); monthly.getOrPut(month){Bucket()}.add(r)
        counts[r.input.type]=(counts[r.input.type]?:0)+1
        if(record.timestamp in weekRange.from until weekRange.until) weekMetres+=r.input.distanceCentiKm*10L
        r.input.avgHr?.let { hrTime+=r.durationSeconds; hrWeighted+=it*r.durationSeconds.toDouble() }
        if(longest==null || r.distanceKm>longest!!) { longest=r.distanceKm; longestDate=date }
        fun add(metric:ProgressMetric,value:Double?,qualifier:String="") {
            if(value==null || !value.isFinite()) return
            val list=series.getOrPut(metric){mutableListOf()}; if(list.size<60) list.add(ProgressPoint(date,value,qualifier))
        }
        add(ProgressMetric.PACE,r.paceSeconds); add(ProgressMetric.HR,r.input.avgHr?.toDouble()); if((series[ProgressMetric.DISTANCE]?.size ?: 0)>=60) olderLongest=maxOf(olderLongest,r.distanceKm); add(ProgressMetric.DISTANCE,r.distanceKm)
        add(ProgressMetric.DURATION,r.durationSeconds.toDouble()); add(ProgressMetric.RPE,r.input.rpe?.toDouble()); add(ProgressMetric.LOAD,r.trainingLoad)
        if(r.input.type=="Easy run") r.input.avgHr?.let { hr ->
            val point=ProgressPoint(date,r.paceSeconds,"$hr bpm")
            val b=bands.getOrPut(hr/5*5){Band(point)}; b.earliest=point; b.count++; b.metres+=r.input.distanceCentiKm*10L; b.seconds+=r.durationSeconds
        }
        val config=r.input.details?.interval; val key=IntervalGroup.of(config)
        if(key!=null) {
            if(groups.size<50 || key in groups) groups.add(key) else clipped=true
            if(group==null) group=key
            if(group==key) {
                matched++; if(newest==null) newest=record else if(previous==null) previous=record
                val stat=requireNotNull(r.intervalStats)
                fun measured(metric:ProgressMetric,m:RunMetric?,scale:Double=1.0) { m?.let { add(metric,it.value*scale,when { it.source==MetricSource.ESTIMATED -> "Estimated"; it.partial -> "Partial ${it.coveredRounds}/${it.completedRounds}"; it.source==MetricSource.DERIVED -> "Derived"; else -> "" }) } }
                measured(ProgressMetric.WORK_PACE,stat.weightedPace); measured(ProgressMetric.HARD_TIME,stat.hardSeconds); measured(ProgressMetric.WORK_DISTANCE,stat.workMetres,.001); measured(ProgressMetric.WORK_HR,stat.weightedWorkHr)
                val coverage=r.input.details?.intervals?.count { it.work.resolvedPace!=null }?:0
                val q=if(coverage<config!!.completedRounds) "Partial $coverage/${config.completedRounds}" else ""
                add(ProgressMetric.FASTEST,stat.fastestPace,q); add(ProgressMetric.CONSISTENCY,stat.paceCvPercent,q); add(ProgressMetric.DETERIORATION,stat.deteriorationPercent)
                add(ProgressMetric.ROUNDS,config.completedRounds.toDouble()); add(ProgressMetric.COMPLETION,stat.completionPercent); add(ProgressMetric.GROUP_RPE,r.input.rpe?.toDouble()); add(ProgressMetric.GROUP_LOAD,r.trainingLoad)
            }
        }
        r.input.details?.tempo?.phase?.let { p ->
            add(ProgressMetric.TEMPO_PACE,p.resolvedPace,if(p.paceSecondsPerKm==null) "Derived" else "")
            add(ProgressMetric.TEMPO_TIME,p.resolvedSeconds,if(p.seconds==null) "Derived" else "")
            add(ProgressMetric.TEMPO_DISTANCE,p.resolvedMetres?.div(1000),if(p.metres==null) "Derived" else "")
            add(ProgressMetric.TEMPO_HR,p.avgHr?.toDouble())
        }
    }
    fun finish():RunningProgressSnapshot {
        val trends=series.mapValues { it.value.asReversed().toList() }.toMutableMap()
        // Include earlier records in the running maximum, even beyond the chart display limit.
        var best=olderLongest
        trends[ProgressMetric.LONGEST]=trends[ProgressMetric.DISTANCE].orEmpty().map { best=maxOf(best,it.value); it.copy(value=best) }
        val volume=RunningVolume(total.n,total.m,total.s,RunningAnalytics.pace(total.s.toDouble(),total.m.toDouble()),hrWeighted.div(hrTime.toDouble()).takeIf { hrTime>0 },hrTime,total.load.takeIf { total.known>0 },total.known)
        val comparison=newest?.let { a -> previous?.let { b -> ActivityComparison.describe(a,listOf(b)) } }
        val dates=newest?.let { a -> previous?.let { b -> "${ProgressFormat.iso(HistoryDay.at(b.timestamp,zone))} → ${ProgressFormat.iso(HistoryDay.at(a.timestamp,zone))}" } }
        return RunningProgressSnapshot(volume,longest,weekMetres/1000.0,weekly.map { (k,v)->v.out(k) },monthly.map { (k,v)->v.out(k) },counts.toMap(),trends,
            bands.map { (k,b)->HrBand(k,b.count,b.earliest,b.latest,b.seconds*1000.0/b.metres) },groups.toList(),group,comparison,dates,matched,clipped,longestDate)
    }
}

object ProgressBuckets {
    /** Last 24 periods including empty buckets; missing RPE remains null for nonempty buckets. */
    fun recent(buckets:List<VolumeBucket>,range:HistoryRange,now:Long,zone:TimeZone,monthly:Boolean):List<VolumeBucket>{
        if(buckets.isEmpty()) return emptyList()
        val byLabel=buckets.associateBy{it.label};val end=minOf(range.until-1,now)
        val cursor=HistoryDay.at(end,zone).calendar(zone)
        if(monthly)cursor.add(Calendar.DAY_OF_MONTH,1-cursor.get(Calendar.DAY_OF_MONTH)) else cursor.add(Calendar.DAY_OF_MONTH,-((cursor.get(Calendar.DAY_OF_WEEK)+5)%7))
        val output=mutableListOf<VolumeBucket>()
        repeat(24){
            val label=ProgressFormat.iso(HistoryDay.from(cursor)).let{if(monthly)it.take(7) else it}
            val next=cursor.clone() as Calendar;next.add(if(monthly)Calendar.MONTH else Calendar.DAY_OF_MONTH,if(monthly)1 else 7)
            if(next.timeInMillis<=range.from || (range.from==0L && label<buckets.first().label))return output.asReversed()
            output.add(byLabel[label]?:VolumeBucket(label,0,0,0,null,0));cursor.add(if(monthly)Calendar.MONTH else Calendar.DAY_OF_MONTH,if(monthly)-1 else -7)
        }
        return output.asReversed()
    }
}
