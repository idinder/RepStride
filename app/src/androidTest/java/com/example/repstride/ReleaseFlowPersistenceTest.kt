package com.example.repstride

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.Assert.*
import org.junit.runner.RunWith
import java.util.TimeZone

/** Simulated two-device transfer uses in-memory Room databases, not real Firebase. */
@RunWith(AndroidJUnit4::class)
class ReleaseFlowPersistenceTest {
    private lateinit var first: RepStrideDatabase
    private lateinit var second: RepStrideDatabase
    private val owner = "uid:release-test"
    private val zone = TimeZone.getTimeZone("Asia/Kuala_Lumpur")
    private val now = RunActivityDates.parse("2026-12-10").calendar(zone).timeInMillis + 43200000L
    @Before fun setup() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        first = Room.inMemoryDatabaseBuilder(context, RepStrideDatabase::class.java).build()
        second = Room.inMemoryDatabaseBuilder(context, RepStrideDatabase::class.java).build()
    }
    @After fun cleanup() { first.close(); second.close() }
    private fun record(id: String, type: String, distance: Int, details: RunningDetails? = null) =
        ActivityRecord(id,now,run=RunningCalculator.analyze(RunInput(type,distance,33,0,null,rpe=8,details=details)))
    private fun envelope(record: ActivityRecord): CloudActivity = CloudActivity.parse(record.id, CloudActivity(record.id,record).fields())
    @Test fun quickToDetailedEditTransferAndDeletionReconcileEveryView() = runBlocking {
        val a=CloudLocalStore(first,owner);val b=CloudLocalStore(second,owner)
        val config=IntervalConfiguration(work=IntervalMeasure(IntervalUnit.TIME,60),recovery=IntervalMeasure(IntervalUnit.TIME,120),plannedRounds=6,completedRounds=4,recoveryType=RecoveryType.JOGGING,finalRecovery=true)
        val quick=record("run","Interval run",420,RunningDetails(interval=config))
        val walk=record("walk","Brisk Walking",300)
        val workout=ActivityRecord("strength",now-1,workout=FitnessCalculator.analyzeWorkout(listOf(ExerciseInput("Pull-up",null,null,listOf(8,5)))))
        listOf(quick,walk,workout).forEach { assertTrue(a.save(it));b.merge(listOf(envelope(it))) }
        val detail=RunningDetails(interval=config,intervals=(1..4).map{IntervalPerformance(it,PhaseObservation(seconds=60,metres=150,avgHr=155))})
        val edited=a.edit(quick,RunningCalculator.analyze(quick.run!!.input.copy(distanceCentiKm=450,details=detail)),now)
        assertEquals(quick.id,edited.id)
        assertEquals(1,b.merge(listOf(envelope(edited))))
        assertEquals(0,b.merge(listOf(envelope(edited),envelope(quick))))
        val reader=HistoryReader(second,owner)
        val home=reader.dashboard(now,zone);val widget=reader.dashboard(now,zone,true)
        val progress=reader.runningProgress(WidgetData.week(now,zone),now,zone,null,null)
        assertEquals(3,home.sessions);assertEquals(750,home.distanceCentiKm);assertEquals(13,home.repetitions)
        assertEquals(home.hybrid,widget.hybrid);assertEquals(home.recent,widget.recent)
        assertEquals(4500L,progress.volume.distanceMetres);assertEquals(1,progress.volume.sessions)
        assertEquals(240.0,home.hybrid.hardSeconds!!,0.001)
        assertEquals(400.0,edited.run!!.intervalStats!!.weightedPace!!.value,0.001)
        assertEquals(edited,reader.page(HistoryFilter.all.first(),HistoryRange()).records.single{it.id==quick.id})
        a.delete(quick.id);b.merge(listOf(CloudActivity(quick.id,null)))
        assertEquals(0,b.merge(listOf(envelope(edited))))
        assertEquals(2,reader.dashboard(now,zone).sessions)
        assertEquals(0,reader.runningProgress(WidgetData.week(now,zone),now,zone,null,null).volume.sessions)
        assertEquals(0,second.activities().count("uid:another-profile"))
    }
}
