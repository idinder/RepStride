package com.example.repstride

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ActivityNamingPersistenceTest {
    @Test fun existingWorkoutPayloadDisplaysExerciseName() {
        val json = JSONObject("""{"id":"old","timestamp":1000,"type":"workout","exercises":[{"name":"Push-up","targetSets":3,"targetReps":10,"reps":[10,8,7]}]}""")
        val record = ActivityRecordCodec.decode(json)
        assertEquals("Push-up", record.title)
        assertEquals(25, record.workout!!.actual)
        assertEquals(record, ActivityRecordCodec.decode(ActivityRecordCodec.encode(record)))
    }
    @Test fun briskWalkingRoundTripsThroughLocalAndCloudCodecs() {
        val record = ActivityRecord("walk", 2000L, run = RunningCalculator.analyze(RunInput("Brisk Walking", 300, 30, 0, null, 120, 135, 3)))
        assertEquals(record, ActivityRecordCodec.decode(ActivityRecordCodec.encode(record)))
        val item = CloudActivity(record.id, record)
        assertEquals(item, CloudActivity.parse(item.id, item.fields()))
    }
}
