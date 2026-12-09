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
class HybridLogPersistenceTest {
    private fun workout() = ActivityRecord("hybrid-w", 1000L, workout = FitnessCalculator.analyzeWorkout(listOf(
        ExerciseInput("Pull-up", null, null, listOf(8,6,5), listOf(0,500,null)),
        ExerciseInput("Plank", null, null, listOf(40,30), listOf(null,250)),
        ExerciseInput("Bulgarian Split Squat", null, null, listOf(10,8), listOf(750,750)))))
    private fun run() = ActivityRecord("hybrid-r", 2000L, run = RunningCalculator.analyze(RunInput("Easy run",500,40,0,null,145,156,4)))

    @Test fun oldPayloadRetainsTargetsAndMissingMeasurements() {
        val old = JSONObject("""{"id":"old","timestamp":1000,"type":"workout","exercises":[{"name":"Push-up","targetSets":3,"targetReps":10,"reps":[10,8,7]}]}""")
        val record = ActivityRecordCodec.decode(old)
        assertEquals(30, record.workout!!.target)
        assertTrue(record.workout.exercises.single().input.loadsCentiKg.isEmpty())
        assertEquals(record, ActivityRecordCodec.decode(ActivityRecordCodec.encode(record)))
        val oldRun = ActivityRecordCodec.decode(JSONObject("""{"id":"oldrun","timestamp":1000,"type":"run","runType":"Easy run","distance":500,"minutes":40,"seconds":0,"target":600}"""))
        assertNull(oldRun.run!!.input.avgHr)
        assertEquals(6.0, oldRun.run.targetKm, 0.0)
    }
    @Test fun newWorkoutAndRunRoundTripThroughCloudCodec() {
        for (record in listOf(workout(), run())) {
            val item = CloudActivity(record.id, record)
            assertEquals(item, CloudActivity.parse(item.id, item.fields()))
            assertEquals(record, ActivityRecordCodec.decode(ActivityRecordCodec.encode(record)))
        }
    }
    @Test fun roomRetainsNewFieldsAndMergeIsIdempotent() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(InstrumentationRegistry.getInstrumentation().targetContext, RepStrideDatabase::class.java).build()
        try {
            val a = CloudLocalStore(db, "uid:hybrid-a")
            val b = CloudLocalStore(db, "uid:hybrid-b")
            val records = listOf(workout(), run())
            records.forEach { assertTrue(a.save(it)) }
            assertEquals(records.toSet(), a.snapshot().first.map { CloudLocalStore.decode(it) }.toSet())
            val cloud = records.map { CloudActivity.parse(it.id, CloudActivity(it.id,it).fields()) }
            assertEquals(2, b.merge(cloud)); assertEquals(0, b.merge(cloud))
            assertEquals(records.toSet(), b.snapshot().first.map { CloudLocalStore.decode(it) }.toSet())
            assertEquals(19 + 36, workout().workout!!.actual)
            assertEquals(70, workout().workout!!.holdSeconds)
        } finally { db.close() }
    }
}
