package com.example.repstride

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RunningFoundationPersistenceTest {
    private fun measure(unit: IntervalUnit, value: Int) = IntervalMeasure(unit,value)
    private fun interval(id: String = "new-run", timestamp: Long = 2000L, recovery: Int = 90): ActivityRecord {
        val details = RunningDetails("2026-12-09","Zepp notes", IntervalConfiguration("Track",measure(IntervalUnit.DISTANCE,400),measure(IntervalUnit.TIME,recovery),6,2,300,300,RecoveryType.JOGGING,false),
            listOf(IntervalPerformance(1,PhaseObservation(120,400,avgHr=160,maxHr=170),PhaseObservation(90,100,avgHr=135),8),
                IntervalPerformance(2,PhaseObservation(metres=400,paceSecondsPerKm=310.0))))
        return ActivityRecord(id,timestamp,run=RunningCalculator.analyze(RunInput("Interval run",420,33,0,null,152,175,8,details)))
    }
    @Test fun legacyRunAndStrengthPayloadsRemainReadableAndUnchanged() {
        val legacy = JSONObject("""{"id":"old","timestamp":1000,"type":"run","runType":"Easy run","distance":500,"minutes":40,"seconds":0,"target":600}""")
        val run = ActivityRecordCodec.decode(legacy)
        assertNull(run.run!!.input.details); assertNull(run.run.input.avgHr)
        assertEquals(legacy.toString(),ActivityRecordCodec.encode(run).toString())
        val strength = JSONObject("""{"id":"old-workout","timestamp":1000,"type":"workout","exercises":[{"name":"Push-up","reps":[10,8],"loadsCentiKg":[0,500]}]}""")
        val workout=ActivityRecordCodec.decode(strength)
        assertEquals(18,workout.workout!!.actual); assertEquals(strength.toString(),ActivityRecordCodec.encode(workout).toString())
    }
    @Test fun mixedIntervalsRoundTripThroughJsonAndCloudEnvelope() {
        val record=interval(); val json=ActivityRecordCodec.encode(record)
        assertEquals(record,ActivityRecordCodec.decode(JSONObject(json.toString())))
        val cloud=CloudActivity(record.id,record)
        assertEquals(1L,cloud.fields()["schemaVersion"])
        assertEquals(cloud,CloudActivity.parse(record.id,cloud.fields()))
        assertNull(record.run!!.input.details!!.intervals[1].work.seconds)
        assertEquals(124.0,ActivityRecordCodec.decode(json).run!!.input.details!!.intervals[1].work.resolvedSeconds!!,0.0)
    }
    @Test fun tempoAndMissingOptionalDataRoundTrip() {
        val details=RunningDetails(tempo=TempoDetails(300,PhaseObservation(900,2500),300))
        val record=ActivityRecord("tempo",3000L,run=RunningCalculator.analyze(RunInput("Tempo run",500,32,47,null,details=details)))
        assertEquals(record,ActivityRecordCodec.decode(ActivityRecordCodec.encode(record)))
        assertNull(record.run!!.input.avgHr); assertNull(record.run.trainingLoad)
    }
    @Test fun unsupportedNestedVersionFailsRatherThanSilentlyDiscardingDetails() {
        val json=ActivityRecordCodec.encode(interval()); json.getJSONObject("runningDetails").put("version",99)
        try { ActivityRecordCodec.decode(json); fail("Expected rejection") } catch (_: IllegalArgumentException) {}
    }
    @Test fun roomAndCloudMergePreserveNewDataAndTombstones() = runBlocking {
        val db=Room.inMemoryDatabaseBuilder(InstrumentationRegistry.getInstrumentation().targetContext,RepStrideDatabase::class.java).build()
        try {
            val a=CloudLocalStore(db,"uid:a"); val b=CloudLocalStore(db,"uid:b")
            val record=interval(); assertTrue(a.save(record)); assertTrue(a.save(record))
            assertEquals(record,CloudLocalStore.decode(a.snapshot().first.single()))
            val cloud=CloudActivity.parse(record.id,CloudActivity(record.id,record).fields())
            assertEquals(1,b.merge(listOf(cloud))); assertEquals(0,b.merge(listOf(cloud)))
            assertEquals(record,CloudLocalStore.decode(b.snapshot().first.single()))
            a.delete(record.id); a.merge(listOf(cloud)); assertTrue(a.snapshot().first.isEmpty())
            assertEquals(1,b.snapshot().first.size)
        } finally { db.close() }
    }
    @Test fun historySkipsUnequalIntervals() = runBlocking {
        val db=Room.inMemoryDatabaseBuilder(InstrumentationRegistry.getInstrumentation().targetContext,RepStrideDatabase::class.java).build()
        try {
            val store=CloudLocalStore(db,"uid:a")
            val old=interval("same",1000L); val wrong=interval("different",2000L,120); val now=interval("current",3000L)
            store.save(old); store.save(wrong); store.save(now)
            assertEquals(listOf(old),HistoryReader(db,"uid:a").previous(now))
        } finally { db.close() }
    }
}
