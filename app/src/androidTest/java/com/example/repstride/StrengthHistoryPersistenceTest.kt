package com.example.repstride
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
@RunWith(AndroidJUnit4::class)
class StrengthHistoryPersistenceTest {
    private lateinit var db:RepStrideDatabase
    @Before fun setup(){db=Room.inMemoryDatabaseBuilder(InstrumentationRegistry.getInstrumentation().targetContext,RepStrideDatabase::class.java).build()}
    @After fun cleanup(){db.close()}
    private fun base()=ActivityRecord("legacy-workout",1000L,workout=FitnessCalculator.analyzeWorkout(listOf(ExerciseInput("Push-up",3,10,listOf(10)),ExerciseInput("Plank",null,null,listOf(45)))))
    @Test fun renameRoundTrip()=runBlocking {
        val a=CloudLocalStore(db,"uid:a");val old=base();a.save(old)
        val next=a.editWorkout(old,StrengthHistory.rename(old.workout!!,"AM Monday"))
        assertEquals(old.id,next.id);assertEquals(old.timestamp,next.timestamp);assertEquals(old.workout!!.exercises,next.workout!!.exercises)
        assertEquals(next,ActivityRecordCodec.decode(ActivityRecordCodec.encode(next)))
        assertEquals(CloudActivity(next.id,next),CloudActivity.parse(next.id,CloudActivity(next.id,next).fields()))
        assertEquals(1,a.snapshot().first.size)
    }
    @Test fun forwardSyncAndConflict()=runBlocking {
        val a=CloudLocalStore(db,"uid:a");val b=CloudLocalStore(db,"uid:b");val old=base();a.save(old);b.save(old)
        val edited=a.editWorkout(old,StrengthHistory.rename(old.workout!!,"AM Monday"))
        assertEquals(1,b.merge(listOf(CloudActivity(edited.id,edited))))
        assertEquals(0,b.merge(listOf(CloudActivity(old.id,old))))
        val conflict=RunRevision.editWorkout(old,StrengthHistory.rename(old.workout!!,"Other"))
        try{b.merge(listOf(CloudActivity(conflict.id,conflict)));fail("expected conflict")}catch(_:ActivityRevisionConflict){}
        assertEquals(edited,CloudLocalStore.decode(b.snapshot().first.single()))
    }
    @Test fun deletionAndStaleEditProtection()=runBlocking {
        val a=CloudLocalStore(db,"uid:a");val old=base();a.save(old)
        val edited=a.editWorkout(old,StrengthHistory.rename(old.workout!!,"AM Monday"))
        try{a.editWorkout(old,old.workout!!);fail("expected stale rejection")}catch(_:IllegalStateException){}
        a.delete(old.id);assertEquals(0,a.merge(listOf(CloudActivity(edited.id,edited))));assertTrue(a.snapshot().first.isEmpty())
        try{a.editWorkout(edited,edited.workout!!);fail("expected deletion rejection")}catch(_:IllegalStateException){}
    }
}
