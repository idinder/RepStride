package com.example.repstride

import kotlin.math.abs

object RunningEntryChecks {
    private fun rejects(block: () -> Unit) { try { block(); error("Expected validation failure") } catch (_: IllegalArgumentException) {} }
    private fun near(a: Double, b: Double?) { check(b != null && abs(a-b)<1e-8) { "$a != $b" } }
    private val base = mapOf("workUnit" to "TIME", "work" to "60", "recoveryUnit" to "TIME", "recovery" to "120", "planned" to "6", "completed" to "4", "recoveryType" to "JOGGING", "finalRecovery" to "no")
    private fun details(type: String="Interval run", map: Map<String,String> = base, notes: String="") = RunningEntryInput.details(type,map,"2026-12-10",notes)
    private fun run(type: String, d: RunningDetails, rpe: Int? = null) = RunningCalculator.analyze(RunInput(type,420,33,0,null,rpe=rpe,details=d)).also(RunningEntryInput::validateSession)
    fun cases(): List<Pair<String, () -> Unit>> = listOf(
        "precise hour minute second input" to { check(RunningEntryInput.duration("1","2","47")== (62 to 47)); check(RunningEntryInput.duration("0","32","47")== (32 to 47)) },
        "invalid duration is rejected" to { rejects { RunningEntryInput.duration("0","0","0") }; rejects { RunningEntryInput.duration("0","60","0") }; rejects { RunningEntryInput.duration("10","1","0") }; rejects { RunningEntryInput.duration("0","0","60") } },
        "optional and required whole fields" to { check(RunningEntryInput.whole(" ","HR",30..250)==null); rejects { RunningEntryInput.whole("","HR",30..250,true) }; rejects { RunningEntryInput.whole("0","HR",30..250) }; rejects { RunningEntryInput.whole("150.0","HR",30..250) } },
        "pace parsing" to { near(405.0,RunningEntryInput.pace("6:45","Pace")); check(RunningEntryInput.pace("","Pace")==null); rejects { RunningEntryInput.pace("6:60","Pace") }; rejects { RunningEntryInput.pace("0:00","Pace") } },
        "quick general log" to { val d=details("Easy run",emptyMap(),"  Felt good  "); val r=run("Easy run",d); check(d.notes=="Felt good" && d.activityDate=="2026-12-10" && d.interval==null && r.trainingLoad==null && r.input.avgHr==null) },
        "quick interval with incomplete rounds" to { val d=details(); check(d.interval!!.completedRounds==4 && d.intervals.isEmpty()); val s=run("Interval run",d).intervalStats!!; check(s.hardSeconds!!.source==MetricSource.ESTIMATED); near(240.0,s.hardSeconds.value) },
        "distance and mixed plans" to { val d=details(map=base+mapOf("workUnit" to "DISTANCE","work" to "400","recovery" to "90")); check(d.interval!!.work==IntervalMeasure(IntervalUnit.DISTANCE,400)); check(d.interval.recovery==IntervalMeasure(IntervalUnit.TIME,90)); val e=details(map=base+mapOf("workUnit" to "DISTANCE","work" to "400","recoveryUnit" to "DISTANCE","recovery" to "200")); check(e.interval!!.recovery.unit==IntervalUnit.DISTANCE) },
        "detailed intervals derive distance and time" to { val d=details(map=base+mapOf("round.1.w.sec" to "60","round.1.w.pace" to "5:00","round.2.w.m" to "400","round.2.w.pace" to "6:00")); near(200.0,d.intervals[0].work.resolvedMetres); near(144.0,d.intervals[1].work.resolvedSeconds); check(d.intervals.size==2); run("Interval run",d) },
        "missing HR and zero-distance standing recovery" to { val d=details(map=base+mapOf("round.1.r.sec" to "120","round.1.r.m" to "0")); check(d.intervals.single().recovery!!.metres==0); check(d.intervals.single().work.avgHr==null); run("Interval run",d) },
        "only completed rounds and applicable recoveries saved" to { val d=details(map=base+mapOf("round.4.w.hr" to "165","round.4.r.hr" to "120","round.5.w.hr" to "160")); check(d.intervals.single().round==4 && d.intervals.single().recovery==null) },
        "conflicting pace and impossible HR rejected" to { rejects { details(map=base+mapOf("round.1.w.sec" to "60","round.1.w.m" to "200","round.1.w.pace" to "9:00")) }; rejects { details(map=base+mapOf("round.1.w.hr" to "180","round.1.w.max" to "170")) } },
        "preset does not copy completed results" to { val c=details().interval!!; val p=RunningEntryInput.template(c,"Custom"); check(p.name=="Custom" && p.completedRounds==0 && p.finalRecovery==null && p.work==c.work && p.recovery==c.recovery && p.plannedRounds==c.plannedRounds) },
        "detailed tempo and separate phase pace" to { val d=details("Tempo run",mapOf("tempo.warm" to "300","tempo.sec" to "900","tempo.m" to "2500","tempo.cool" to "300")); val r=run("Tempo run",d); near(360.0,d.tempo!!.phase.resolvedPace); check(r.paceSeconds!=360.0); check(RunningEntryReport.describe(r).contains("Tempo pace: 6:00/km")) },
        "tempo phase total validation" to { rejects { run("Tempo run",details("Tempo run",mapOf("tempo.warm" to "500","tempo.sec" to "1500","tempo.cool" to "300"))) } },
        "training load and estimated preview" to { val r=run("Interval run",details(),8); near(264.0,r.trainingLoad); val text=RunningEntryReport.describe(r); check("estimated from plan" in text && "Completed: 4/6" in text && "Session load: 264.00 AU" in text); check("Average work HR" !in text) },
        "Other run remains filterable and walking preserved" to { val record=ActivityRecord(run=run("Other run",details("Other run",emptyMap()))); check(HistoryFilter.all.any { it.kind==HistoryFilter.Kind.RUN_TYPE && it.matches(record) }); check("Brisk Walking" in RunningCalculator.supportedRunTypes) },
        "missing completed count is not assumed" to { rejects { details(map=base-"completed") } },
        "zero completed intervals remains valid" to { val d=details(map=base+mapOf("completed" to "0")); check(d.intervals.isEmpty()); check(run("Interval run",d).intervalStats!!.hardSeconds==null) }
    )
    @JvmStatic fun main(args: Array<String>) { cases().forEach { (name,test) -> test(); println("PASS $name") }; println("${cases().size}/${cases().size} checks passed") }
}
