package com.example.repstride
import java.util.TimeZone
object ReleaseRegressionChecks {
    private val zone = TimeZone.getTimeZone("Asia/Kuala_Lumpur")
    private val now = RunActivityDates.parse("2026-12-10").calendar(zone).timeInMillis + 12 * 3600000L
    private fun run(id: String, input: RunInput) = ActivityRecord(id,now,run=RunningCalculator.analyze(input))
    private fun easy(id: String, km: Int = 420, rpe: Int? = 8) = run(id,RunInput("Easy run",km,33,0,null,152,null,rpe))
    private fun config(work: Int=60, done: Int=4, warm: Int?=null, cool: Int?=null) = IntervalConfiguration(work=IntervalMeasure(IntervalUnit.TIME,work),recovery=IntervalMeasure(IntervalUnit.TIME,120),plannedRounds=6,completedRounds=done,warmupSeconds=warm,cooldownSeconds=cool,recoveryType=RecoveryType.JOGGING,finalRecovery=true)
    private fun interval(id: String,c: IntervalConfiguration, seconds: Int=1980, rows: List<IntervalPerformance> = emptyList()) = run(id,RunInput("Interval run",420,seconds/60,seconds%60,null,details=RunningDetails(interval=c,intervals=rows)))
    private fun progress(records: List<ActivityRecord>) = RunningProgressAccumulator(WidgetData.week(now,zone),now,zone).also { a -> records.sortedByDescending { it.timestamp }.forEach(a::accept) }.finish()
    fun cases(): List<Pair<String,()->Unit>> = listOf(
        "Impossible planned hard duration omitted across reports" to {
            val r=interval("impossible",config(240,6),900)
            check(r.run!!.intervalStats!!.hardSeconds==null)
            check(DashboardCalculator.summarize(listOf(r),now,zone).hybrid.hardSeconds==null)
            check(progress(listOf(r)).series[ProgressMetric.HARD_TIME].isNullOrEmpty())
        },
        "Warm-up and cool-down constrain estimated hard duration" to {
            val r=interval("warm",config(120,4,300,300),1000)
            check(r.run!!.intervalStats!!.hardSeconds==null)
        },
        "Known recovery constrains estimated hard duration" to {
            val r=interval("recovery",config(120,4),600,listOf(IntervalPerformance(1,recovery=PhaseObservation(seconds=180))))
            check(r.run!!.intervalStats!!.hardSeconds==null)
        },
        "Plausible plan stays estimated" to {
            val r=interval("valid",config(),1200)
            val metric=checkNotNull(r.run!!.intervalStats!!.hardSeconds)
            check(metric.value==240.0&&metric.source==MetricSource.ESTIMATED)
        },
        "Actual partial work remains partial" to {
            val r=interval("partial",config(240,6),900,listOf(IntervalPerformance(1,PhaseObservation(seconds=60,metres=150))))
            val metric=checkNotNull(r.run!!.intervalStats!!.hardSeconds)
            check(metric.value==60.0&&metric.partial&&metric.source==MetricSource.RECORDED)
        },
        "Replacement record reconciles dashboard and analytics" to {
            val original=easy("same");val edited=easy("same",450)
            val records=listOf(edited)
            val dashboard=DashboardCalculator.summarize(records,now,zone);val analytics=progress(records)
            check(original.id==edited.id&&dashboard.sessions==1&&analytics.volume.sessions==1)
            check(dashboard.hybrid.runningMetres==4500L&&analytics.volume.distanceMetres==4500L)
            check(WidgetData.compact(edited)=="4.50 km")
        },
        "Hybrid history reconciles running-only and widget totals" to {
            val records=listOf(easy("run"),run("walk",RunInput("Brisk Walking",300,35,0,null)),ActivityRecord("strength",now,workout=FitnessCalculator.analyzeWorkout(listOf(ExerciseInput("Pull-up",null,null,listOf(8,5))))))
            val d=DashboardCalculator.summarize(records,now,zone);val p=progress(records)
            check(d.sessions==3&&d.distanceCentiKm==720&&d.repetitions==13&&p.volume.sessions==1)
            check(d.hybrid.runningMetres==p.volume.distanceMetres&&d.hybrid.runningLoad==p.volume.trainingLoad)
            check(d.hybrid.activeDays==1&&d.hybrid.daysWithoutLoggedActivity==3)
        },
        "Unknown RPE excluded consistently" to {
            val records=listOf(easy("known"),easy("missing",rpe=null))
            val d=DashboardCalculator.summarize(records,now,zone).hybrid;val p=progress(records).volume
            check(d.loadSessions==1&&p.rpeRecordedSessions==1&&d.runningLoad==264.0&&p.trainingLoad==264.0)
        }
    )
    @JvmStatic fun main(args:Array<String>) { val cases=cases();cases.forEach{(name,check)->check();println("PASS $name")};println("${cases.size}/${cases.size} release checks passed") }
}
