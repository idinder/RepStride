package com.example.repstride

object RunningHistoryChecks {
    private fun run(id:String="a", time:Long=1000, distance:Int=420, duration:Int=1980, type:String="Easy run", details:RunningDetails?=null, hr:Int?=null, rpe:Int?=null) =
        ActivityRecord(id,time,run=RunningCalculator.analyze(RunInput(type,distance,duration/60,duration%60,null,avgHr=hr,rpe=rpe,details=details)))
    private val config=IntervalConfiguration("Mixed",IntervalMeasure(IntervalUnit.DISTANCE,400),IntervalMeasure(IntervalUnit.TIME,90),3,2,300,120,RecoveryType.JOGGING,false)
    private val detail=RunningDetails("2026-11-20","Cloudy",config,listOf(IntervalPerformance(1,PhaseObservation(120,400,300.0,160,172),PhaseObservation(90,100,avgHr=130),8),IntervalPerformance(2,PhaseObservation(125,400,avgHr=165),rpe=9)))
    private fun interval()=run(type="Interval run",details=detail,rpe=8)
    private fun reject(block:()->Unit) { try { block(); error("Expected rejection") } catch (_:IllegalArgumentException) {} }
    fun cases():List<Pair<String,()->Unit>> = listOf(
        "revision unchanged" to { check(RevisionLineage.compare(listOf("base","a"),listOf("base","a"))==RevisionLineage.Relation.SAME) },
        "sequential offline revisions" to { check(RevisionLineage.compare(listOf("base","a","b"),listOf("base"))==RevisionLineage.Relation.LOCAL_NEWER) },
        "newer cloud lineage" to { check(RevisionLineage.compare(listOf("base","a"),listOf("base","a","b"))==RevisionLineage.Relation.REMOTE_NEWER) },
        "divergent simultaneous edits" to { check(RevisionLineage.compare(listOf("base","a"),listOf("base","b"))==RevisionLineage.Relation.CONFLICT) },
        "unrelated original IDs cannot converge by trail length" to { check(RevisionLineage.compare(listOf("base1","a","b"),listOf("base2"))==RevisionLineage.Relation.CONFLICT) },
        "revision validation and bounds" to { RevisionLineage.validate(emptyList()); RevisionLineage.validate(listOf("a".repeat(64),"a".repeat(36))); reject { RevisionLineage.validate(listOf("bad")) }; reject { RevisionLineage.validate(listOf("a".repeat(64),"b".repeat(36),"b".repeat(36))) } },
        "edit form round trip preserves measured fields" to { val fields=RunHistoryForm.fields(interval()); check(RunningEntryInput.details("Interval run",fields,"2026-11-20","Cloudy")==detail) },
        "duplicate copies only configuration" to { val fields=RunHistoryForm.fields(interval(),true); check(fields["work"]=="400" && fields["recoveryUnit"]=="TIME" && fields["planned"]=="3"); check(!fields.containsKey("completed") && !fields.containsKey("finalRecovery") && fields.keys.none { it.startsWith("round.") }); check(fields.keys.none { it.contains("hr",true) }) },
        "tempo form round trip" to { val t=RunningDetails("2026-11-20",tempo=TempoDetails(300,PhaseObservation(900,2500,360.0,165),300)); val r=run(type="Tempo run",details=t); check(RunningEntryInput.details("Tempo run",RunHistoryForm.fields(r),"2026-11-20","")==t); check(RunHistoryForm.fields(r,true).isEmpty()) },
        "date-preserving edit retains timestamp" to { val r=interval(); check(RunHistoryForm.editTimestamp(r,"2026-11-20")==r.timestamp); check(RunHistoryForm.editTimestamp(r,null)==r.timestamp) },
        "backdated edit sets selected day" to { val r=interval(); val t=RunHistoryForm.editTimestamp(r,"2025-11-01"); check(HistoryDay.at(t)==HistoryDay(2025,11,1)) },
        "history summary includes actual duration HR RPE" to { val s=RunningSessionReport.summary(run(hr=152,rpe=8).run!!); check(s.contains("00:33:00") && s.contains("152 bpm") && s.contains("RPE 8/10")) },
        "interval report includes configuration and actual rounds" to { val sections=RunningSessionReport.sections(interval(),emptyList()); check(sections.any { it.title=="Individual intervals" && it.lines.any { x->x.contains("Round 2") } }); check(sections.any { it.title=="Calculated interval statistics" && it.lines.any { x->x.contains("Average work pace") } }); check(sections.last().lines==listOf("Cloudy")) },
        "missing cardiovascular metrics omit empty section" to { val s=RunningSessionReport.sections(run(),emptyList()); check(s.none { it.title=="Cardiovascular performance" || it.title=="Personal notes" || it.title=="Individual intervals" }) },
        "estimated hard time explicitly labelled" to { val r=run(type="Interval run",details=RunningDetails(interval=config.copy(work=IntervalMeasure(IntervalUnit.TIME,60)))); check(RunningSessionReport.sections(r,emptyList()).flatMap { it.lines }.any { it.contains("estimated from configuration") }) },
        "newest and oldest stable ties" to { val a=run("a",1000); val b=run("b",1000); check(HistorySort.NEWEST.compare(HistorySort.NEWEST.key(a),HistorySort.NEWEST.key(b))>0); check(HistorySort.OLDEST.compare(HistorySort.OLDEST.key(a),HistorySort.OLDEST.key(b))<0) },
        "distance order independent of time" to { val a=run("a",1000,700); val b=run("b",2000,300); val s=HistorySort.DISTANCE; check(s.compare(s.key(a),s.key(b))<0 && s.runningOnly) },
        "duration order independent of distance" to { val a=run("a",1000,700,1200); val b=run("b",2000,300,1800); val s=HistorySort.DURATION; check(s.compare(s.key(a),s.key(b))>0) },
        "equivalent report compares effort without medical claims" to { val a=interval(); val b=run("old",999,type="Interval run",details=detail,rpe=9); val text=ActivityComparison.describe(a,listOf(b)); check(text.contains("Completed rounds") && text.contains("Session RPE") && text.contains("not guaranteed fitness changes")) }
    )
    @JvmStatic fun main(args:Array<String>) { val tests=cases(); tests.forEach { (n,f)-> f(); println("PASS $n") }; println("${tests.size}/${tests.size} history checks passed") }
}
