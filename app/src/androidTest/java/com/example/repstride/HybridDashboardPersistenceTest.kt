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

@RunWith(AndroidJUnit4::class)
class HybridDashboardPersistenceTest {
    private lateinit var db:RepStrideDatabase
    private val zone=TimeZone.getTimeZone("UTC")
    private val now=RunActivityDates.parse("2026-12-10").calendar(zone).timeInMillis+43200000L
    private val owner="uid:a"
    private fun record(id:String,time:Long=now,km:Int=500,type:String="Easy run")=ActivityRecord(id,time,run=RunningCalculator.analyze(RunInput(type,km,30,0,null,rpe=4)))
    @Before fun setup(){db=Room.inMemoryDatabaseBuilder(InstrumentationRegistry.getInstrumentation().targetContext,RepStrideDatabase::class.java).build()}
    @After fun close(){db.close()}
    @Test fun batchedDashboardAndWidgetAgree()=runBlocking {
        val repo=LocalActivityRepository(db.activities(),owner)
        for(i in 1..151) repo.save(record("r$i",now-i))
        repo.save(record("walk",now,300,"Brisk Walking"));repo.save(record("older",now-14*86400000L,1000))
        LocalActivityRepository(db.activities(),"uid:b").save(record("other",now,900))
        val reader=HistoryReader(db,owner)
        val home=reader.dashboard(now,zone);val widget=reader.dashboard(now,zone,true)
        assertEquals(152,home.sessions);assertEquals(151,home.hybrid.runningSessions);assertEquals(1,home.hybrid.walkingSessions)
        assertEquals(home.days,widget.days);assertEquals(home.hybrid,widget.hybrid);assertEquals(home.recent,widget.recent)
        assertEquals("older",home.longestRun!!.id);assertEquals(153,db.activities().count(owner))
    }
    @Test fun latestEditAndDeletionAppearInBothSummaries()=runBlocking {
        val store=CloudLocalStore(db,owner);val r=record("original");store.save(r)
        val edited=store.edit(r,RunningCalculator.analyze(r.run!!.input.copy(distanceCentiKm=650)),now)
        val reader=HistoryReader(db,owner)
        assertEquals(650,reader.dashboard(now,zone).distanceCentiKm);assertEquals(edited,reader.dashboard(now,zone,true).recent.single())
        store.delete(r.id);assertEquals(0,reader.dashboard(now,zone).sessions);assertTrue(reader.dashboard(now,zone,true).recent.isEmpty())
    }
    @Test fun dashboardReadDoesNotModifyRecords()=runBlocking {
        val r=record("unchanged");LocalActivityRepository(db.activities(),owner).save(r)
        val before=db.activities().find(owner,r.id);HistoryReader(db,owner).dashboard(now,zone)
        assertEquals(before,db.activities().find(owner,r.id))
    }
}
