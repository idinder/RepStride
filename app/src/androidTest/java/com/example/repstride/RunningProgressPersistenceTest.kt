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
class RunningProgressPersistenceTest {
    private lateinit var db:RepStrideDatabase
    private lateinit var repo:LocalActivityRepository
    private val zone=TimeZone.getTimeZone("UTC")
    private fun run(id:String,time:Long,type:String="Easy run",hr:Int?=null,rpe:Int?=null)=ActivityRecord(id,time,run=RunningCalculator.analyze(RunInput(type,500,30,0,null,hr,null,rpe)))
    @Before fun setup(){db=Room.inMemoryDatabaseBuilder(InstrumentationRegistry.getInstrumentation().targetContext,RepStrideDatabase::class.java).build();repo=LocalActivityRepository(db.activities(),"uid:a")}
    @After fun close(){db.close()}
    @Test fun fullRangeAcrossBatchesAndAccountIsolation()=runBlocking {
        for(i in 1..151) assertTrue(repo.save(run("a$i",1000L+i,hr=140,rpe=4)))
        repo.save(run("walk",1400,"Brisk Walking")); LocalActivityRepository(db.activities(),"uid:b").save(run("other",1400,hr=200))
        val data=HistoryReader(db,"uid:a").runningProgress(HistoryRange(),2000,zone,null,null)
        assertEquals(151,data.volume.sessions);assertEquals(755000L,data.volume.distanceMetres);assertEquals(140.0,data.volume.weightedAverageHr!!,0.001);assertEquals(60,data.series[ProgressMetric.PACE]!!.size);assertEquals(152,db.activities().count("uid:a"))
    }
    @Test fun dateAndTypeFiltersWithDeletedRecord()=runBlocking {
        repo.save(run("outside",99));repo.save(run("inside",100));repo.save(run("long",101,"Long run"));repo.save(run("end",200));repo.save(run("delete",150))
        db.activities().delete("uid:a","delete")
        val data=HistoryReader(db,"uid:a").runningProgress(HistoryRange(100,200),2000,zone,"Easy run",null)
        assertEquals(1,data.volume.sessions);assertNull(data.volume.trainingLoad);assertNull(data.volume.weightedAverageHr)
    }
    @Test fun readOnlyDoesNotMutateStoredPayload()=runBlocking {
        val r=run("unchanged",1000,hr=145,rpe=4);repo.save(r)
        val before=db.activities().find("uid:a",r.id)
        HistoryReader(db,"uid:a").runningProgress(HistoryRange(),2000,zone,null,null)
        assertEquals(before,db.activities().find("uid:a",r.id))
    }
}
