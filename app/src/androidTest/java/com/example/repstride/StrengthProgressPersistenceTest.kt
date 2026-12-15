package com.example.repstride

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.util.TimeZone

@RunWith(AndroidJUnit4::class)
class StrengthProgressPersistenceTest {
    private lateinit var db:RepStrideDatabase
    private lateinit var repo:LocalActivityRepository
    private val zone=TimeZone.getTimeZone("UTC")
    private fun record(id:String,time:Long,load:Int?=null)=ActivityRecord(id,time,workout=FitnessCalculator.analyzeWorkout(listOf(ExerciseInput("Push-up",null,null,listOf(10,12),listOf(load,load))),WorkoutSessionInfo("AM Monday")))
    @Before fun setup(){db=Room.inMemoryDatabaseBuilder(InstrumentationRegistry.getInstrumentation().targetContext,RepStrideDatabase::class.java).build();repo=LocalActivityRepository(db.activities(),"uid:a")}
    @After fun close(){db.close()}
    @Test fun batchAggregationAndProfileIsolation()=runBlocking {
        for(i in 1..151) assertTrue(repo.save(record("a$i",1000L+i,0)))
        LocalActivityRepository(db.activities(),"uid:b").save(record("other",1400,500))
        val s=HistoryReader(db,"uid:a").strengthProgress(HistoryRange(),zone,null,null)
        assertEquals(151L,s.sessions);assertEquals(302L,s.sets);assertEquals(3322L,s.reps);assertEquals(listOf(0),s.loads);assertEquals(24,s.series[StrengthMetric.BEST]!!.size)
    }
    @Test fun dateAndLoadFiltersAfterDeletion()=runBlocking {
        repo.save(record("outside",99));repo.save(record("inside",100,0));repo.save(record("unknown",101));repo.save(record("end",200));repo.save(record("delete",150,500));db.activities().delete("uid:a","delete")
        val s=HistoryReader(db,"uid:a").strengthProgress(HistoryRange(100,200),zone,null,0)
        assertEquals(2L,s.sessions);assertEquals(listOf(-1,0),s.loads);assertEquals(1,s.series[StrengthMetric.BEST]!!.size);assertEquals(0,s.maxLoad)
    }
    @Test fun analyticsDoesNotRewriteLegacyOrNamedPayloads()=runBlocking {
        val old=record("legacy",1000).let{it.copy(workout=it.workout!!.copy(session=null))};val named=record("named",1001,200);repo.save(old);repo.save(named)
        val a=db.activities().find("uid:a",old.id);val b=db.activities().find("uid:a",named.id)
        HistoryReader(db,"uid:a").strengthProgress(HistoryRange(),zone,null,null)
        assertEquals(a,db.activities().find("uid:a",old.id));assertEquals(b,db.activities().find("uid:a",named.id))
    }
}
