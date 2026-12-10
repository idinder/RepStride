package com.example.repstride
import java.util.TimeZone
import kotlin.math.abs

object HybridWeekChecks {
    private val zone = TimeZone.getTimeZone("Asia/Kuala_Lumpur")
    private fun at(date:String) = RunActivityDates.parse(date).calendar(zone).timeInMillis + 12*3600000L
    private val now = at("2026-12-10")
    private fun run(date:String="2026-12-10",type:String="Easy run",km:Int=500,sec:Int=1800,rpe:Int?=null,details:RunningDetails?=null,id:String=java.util.UUID.randomUUID().toString()) =
        ActivityRecord(id,at(date),run=RunningCalculator.analyze(RunInput(type,km,sec/60,sec%60,null,rpe=rpe,details=details)))
    private fun strength(date:String="2026-12-10",reps:List<Int> = listOf(8,5),load:Int?=null,name:String="Pull-up") = ActivityRecord(timestamp=at(date),workout=FitnessCalculator.analyzeWorkout(listOf(ExerciseInput(name,null,null,reps,reps.map{load}))))
    private fun summary(vararg r:ActivityRecord) = DashboardCalculator.summarize(r.toList(),now,zone)
    private fun config(unit:IntervalUnit=IntervalUnit.TIME,done:Int=2)=IntervalConfiguration(work=IntervalMeasure(unit,60),recovery=IntervalMeasure(IntervalUnit.TIME,120),plannedRounds=3,completedRounds=done,recoveryType=RecoveryType.JOGGING,finalRecovery=true)
    private fun interval(c:IntervalConfiguration=config(),rows:List<IntervalPerformance> = emptyList())=run(type="Interval run",details=RunningDetails(interval=c,intervals=rows))
    private fun near(a:Double?,b:Double){check(a!=null&&abs(a-b)<0.00001){"Expected $b got $a"}}
    fun cases():List<Pair<String,()->Unit>> = listOf(
        "Empty week keeps unknown metrics absent and counts elapsed days" to {val h=summary().hybrid; check(h.activeDays==0&&h.daysWithoutLoggedActivity==4&&h.runningLoad==null&&h.hardSeconds==null&&h.runningPace==null)},
        "Run, walk and strength separated; legacy widget totals unchanged" to {val s=summary(run(),run(type="Brisk Walking",km=300),strength());val h=s.hybrid;check(s.sessions==3&&s.runSessions==2&&s.distanceCentiKm==800&&s.repetitions==13);check(h.runningSessions==1&&h.walkingSessions==1&&h.strengthSessions==1&&h.runningMetres==5000L&&h.runningSeconds==1800L)},
        "Weighted pace excludes walking" to {val h=summary(run(km=300,sec=1800),run(km=700,sec=2100),run(type="Brisk Walking",sec=3600)).hybrid;near(h.runningPace,390.0)},
        "RPE coverage excludes missing values and walks" to {val h=summary(run(rpe=4),run(sec=3600,rpe=5),run(),run(type="Brisk Walking",rpe=9)).hybrid;near(h.runningLoad,420.0);check(h.loadSessions==2&&h.runningSessions==3)},
        "Measured and estimated interval hard phase distinguished" to {val h=summary(interval(rows=listOf(IntervalPerformance(1,PhaseObservation(seconds=55)),IntervalPerformance(2,PhaseObservation(seconds=65)))),interval()).hybrid;near(h.hardSeconds,240.0);check(h.hardSessions==2&&h.hardKnownSessions==2&&h.hardEstimatedSessions==1&&h.hardPartialSessions==0)},
        "Partial interval duration not filled with estimates" to {val h=summary(interval(rows=listOf(IntervalPerformance(1,PhaseObservation(seconds=50))))).hybrid;near(h.hardSeconds,50.0);check(h.hardPartialSessions==1&&h.hardEstimatedSessions==0)},
        "Unmeasured distance intervals and legacy Hard run not assumed" to {val h=summary(interval(config(IntervalUnit.DISTANCE)),run(type="Hard run")).hybrid;check(h.hardSeconds==null&&h.hardKnownSessions==0&&h.hardSessions==2)},
        "Tempo phase duration separated from session duration" to {val h=summary(run(type="Tempo run",details=RunningDetails(tempo=TempoDetails(300,PhaseObservation(seconds=900),300)))).hybrid;near(h.hardSeconds,900.0);check(h.runningSeconds==1800L)},
        "Zero completed intervals explicitly known zero" to {val h=summary(interval(config(done=0))).hybrid;near(h.hardSeconds,0.0);check(h.hardKnownSessions==1)},
        "Multiple sessions on one day count as one active day; future days not rest" to {val h=summary(run("2026-12-07"),strength("2026-12-07"),run("2026-12-09",type="Brisk Walking")).hybrid;check(h.activeDays==2&&h.daysWithoutLoggedActivity==2)},
        "Week boundaries exclude older and following week, but lifetime best retained" to {val s=summary(run("2026-12-06",km=900),run("2026-12-07"),run("2026-12-14",km=600));check(s.sessions==1&&s.longestRun!!.run!!.distanceKm==9.0)},
        "Lifetime exercise and load maxima retained" to {val s=summary(strength("2026-12-01",listOf(10,10),500),strength(reps=listOf(8,5),load=250));val b=s.exerciseBests.single();check(b.sessionReps==20&&b.singleSetReps==10&&b.maxLoadCentiKg==500&&s.repetitions==13)},
        "Streaming summary agrees with list implementation across 500 records" to {val r=(1..500).map{run(id="r$it",km=200)};val a=DashboardAccumulator(now,zone);r.forEach(a::accept);check(a.finish()==DashboardCalculator.summarize(r,now,zone));check(a.finish().recent.size==3&&a.finish().sessions==500)},
        "Widget week and dashboard share the same local calendar" to {val s=summary(run());val w=WidgetData.week(now,zone);check(s.days.first().date==w.from&&s.days.last().date==at("2026-12-13")-12*3600000L)}
    )
    @JvmStatic fun main(args:Array<String>){cases().forEach{(n,f)->f();println("PASS $n")};println("${cases().size}/${cases().size} hybrid integration checks passed")}
}
