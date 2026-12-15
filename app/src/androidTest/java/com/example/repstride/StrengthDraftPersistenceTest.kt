package com.example.repstride

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

/** Uses unique test preference keys and isolated in-memory Room; no real history or Firebase writes. */
@RunWith(AndroidJUnit4::class)
class StrengthDraftPersistenceTest {
    private val context get()=InstrumentationRegistry.getInstrumentation().targetContext
    private fun sample()=StrengthSessionDraft.fresh().copy(name="AM Monday",paused=true,notes="Draft sample",exercises=listOf(
        DraftStrengthExercise("Push-up","Close stance",listOf(DraftStrengthSet("12","0","0",true),DraftStrengthSet("","1.","",false))),
        DraftStrengthExercise("Plank",sets=listOf(DraftStrengthSet("45","","",true)))))
    @Test fun rawDraftRoundTrip(){val d=sample();assertEquals(d,StrengthDraftCodec.decode(JSONObject(StrengthDraftCodec.encode(d).toString())))}
    @Test fun draftProfileIsolationAndConditionalClear(){
        val a="uid:test-${UUID.randomUUID()}";val b="uid:test-${UUID.randomUUID()}";val d=sample();val other=sample()
        val store=StrengthDraftStore(context,a);val second=StrengthDraftStore(context,b)
        try {assertTrue(store.save(d,true));assertTrue(second.save(other,true));assertEquals(d,StrengthDraftStore(context,a).load());assertEquals(other,second.load());assertFalse(store.clearIf(other.id));assertEquals(d,store.load());assertTrue(store.clearIf(d.id));assertNull(store.load());assertEquals(other,second.load())}
        finally {store.clearIf(d.id);second.clearIf(other.id)}
    }
    @Test fun interruptedSaveRetryDoesNotDuplicateOrModifyLegacy()=runBlocking {
        val db=Room.inMemoryDatabaseBuilder(context,RepStrideDatabase::class.java).build()
        try {
            val owner="uid:strength-draft-test";val store=CloudLocalStore(db,owner);val legacy=ActivityRecord("legacy",1000L,workout=FitnessCalculator.analyzeWorkout(listOf(ExerciseInput("Pull-up",null,null,listOf(4)))))
            val r=sample().record();assertTrue(store.save(legacy));val old=db.activities().find(owner,legacy.id)!!.payloadJson
            assertTrue(store.save(r));assertTrue(store.save(r));assertEquals(2,db.activities().count(owner));assertEquals(r,CloudLocalStore.decode(db.activities().find(owner,r.id)!!));assertEquals(old,db.activities().find(owner,legacy.id)!!.payloadJson)
            assertEquals(r,CloudActivity.parse(r.id,CloudActivity(r.id,r).fields()).record)
        } finally {db.close()}
    }
}
