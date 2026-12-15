package com.example.repstride

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.Assert.*
import org.junit.runner.RunWith

/** Isolated in-memory databases: does not open production history or contact Firebase. */
@RunWith(AndroidJUnit4::class)
class StrengthFoundationPersistenceTest {
    private lateinit var db: RepStrideDatabase
    private val owner = "uid:strength-foundation-test"
    private val old = """{"id":"old","timestamp":1000,"type":"workout","exercises":[{"name":"Push-up","targetSets":2,"targetReps":12,"reps":[12,10],"loadsCentiKg":[0,null]},{"name":"Plank","reps":[30,45]}]}"""
    @Before fun setup() { db=Room.inMemoryDatabaseBuilder(InstrumentationRegistry.getInstrumentation().targetContext,RepStrideDatabase::class.java).build() }
    @After fun cleanup() { db.close() }
    private fun named() = ActivityRecord("new",2000,workout=FitnessCalculator.analyzeWorkout(listOf(
        ExerciseInput("Push-up",null,null,listOf(12,11,10),listOf(0,0,100),listOf(2,null,0),"Close stance",StrengthTarget(3,8,12,1,2,120),true),
        ExerciseInput("Plank",null,null,listOf(50))),WorkoutSessionInfo("AM Monday",WorkoutSessionKind.AM,1800,"Sample only",7,6500)))
    @Test fun legacyRawPayloadPreservedOnRead() = runBlocking {
        assertTrue(db.activities().insert(LocalActivityEntity(owner,"old",1000,old))!=-1L)
        val row=db.activities().find(owner,"old")!!
        val record=CloudLocalStore.decode(row)
        assertEquals("old",record.id);assertEquals(1000L,record.timestamp);assertEquals("Push-up + Plank",record.title)
        assertNull(record.workout!!.session);assertTrue(record.workout.exercises.first().input.rirBySet.isEmpty())
        assertEquals(listOf(0,null),record.workout.exercises.first().input.loadsCentiKg)
        assertEquals(22,record.workout.actual);assertEquals(75,record.workout.holdSeconds)
        assertEquals(old,db.activities().find(owner,"old")!!.payloadJson)
        val encoded=ActivityRecordCodec.encode(record);assertFalse(encoded.has("workoutSession"));assertFalse(encoded.getJSONArray("exercises").getJSONObject(0).has("rirBySet"))
        assertEquals(record,ActivityRecordCodec.decode(encoded))
    }
    @Test fun newSessionRoundTripAndCloudEnvelope() = runBlocking {
        val r=named();val json=ActivityRecordCodec.encode(r)
        assertEquals(r,ActivityRecordCodec.decode(JSONObject(json.toString())))
        assertEquals(r,CloudActivity.parse(r.id,CloudActivity(r.id,r).fields()).record)
        assertTrue(CloudLocalStore(db,owner).save(r));assertEquals(r,CloudLocalStore.decode(db.activities().find(owner,r.id)!!))
        assertEquals(1,db.activities().count(owner));assertEquals(0,db.activities().count("uid:other"))
    }
    @Test fun mixedHistoryAndTombstones() = runBlocking {
        val store=CloudLocalStore(db,owner); val r=named();val legacy=ActivityRecordCodec.decode(JSONObject(old))
        val run=ActivityRecord("run",3000,run=RunningCalculator.analyze(RunInput("Easy run",420,33,0,null,rpe=4)))
        listOf(r,legacy,run).forEach { assertTrue(store.save(it)) }
        assertEquals(3,db.activities().count(owner));assertEquals(run,CloudActivity.parse(run.id,CloudActivity(run.id,run).fields()).record)
        assertEquals(0,store.merge(listOf(CloudActivity(r.id,r))))
        store.delete(r.id);assertEquals(0,store.merge(listOf(CloudActivity(r.id,r))))
        assertEquals(2,db.activities().count(owner));assertEquals(legacy,CloudLocalStore.decode(db.activities().find(owner,legacy.id)!!))
        assertEquals(run,CloudLocalStore.decode(db.activities().find(owner,run.id)!!))
    }
    @Test fun malformedRirRejected() {
        val json=ActivityRecordCodec.encode(named());json.getJSONArray("exercises").getJSONObject(0).put("rirBySet",org.json.JSONArray().put(9))
        assertTrue(runCatching { ActivityRecordCodec.decode(json) }.isFailure)
    }
}
