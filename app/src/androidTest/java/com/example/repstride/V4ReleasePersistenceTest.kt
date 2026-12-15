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

/** Synthetic in-memory databases only. No real account, database or Firebase writes. */
@RunWith(AndroidJUnit4::class)
class V4ReleasePersistenceTest {
    private lateinit var first:RepStrideDatabase
    private lateinit var second:RepStrideDatabase
    private val owner="uid:v4-release-fixture"
    private val zone=TimeZone.getTimeZone("Asia/Kuala_Lumpur")
    private val now=HistoryDay(2026,12,12).calendar(zone).timeInMillis+12*3600000L
    @Before fun setup() {
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        first=Room.inMemoryDatabaseBuilder(context,RepStrideDatabase::class.java).build()
        second=Room.inMemoryDatabaseBuilder(context,RepStrideDatabase::class.java).build()
    }
    @After fun cleanup(){first.close();second.close()}
    private fun envelope(r:ActivityRecord)=CloudActivity.parse(r.id,CloudActivity(r.id,r).fields())
    @Test fun legacyReadAndNewSessionEditPreserveUnrelatedRows()=runBlocking {
        val timestamp=now-3600000L
        val raw="""{"id":"legacy","timestamp":$timestamp,"type":"workout","exercises":[{"name":"Push-up","reps":[8,9]},{"name":"Plank","reps":[30]}]}"""
        val row=LocalActivityEntity(owner,"legacy",timestamp,raw)
        assertTrue(first.activities().insert(row)!=-1L)
        val a=CloudLocalStore(first,owner);val b=CloudLocalStore(second,owner)
        val legacy=CloudLocalStore.decode(row)
        val run=ActivityRecord("run",now,run=RunningCalculator.analyze(RunInput("Easy run",500,30,0,null)))
        val draft=StrengthSessionDraft.fresh(now).copy(name="PM Saturday",exercises=listOf(DraftStrengthExercise("Push-up",sets=listOf(DraftStrengthSet("12","0","2",true)))))
        val saved=draft.record()
        assertTrue(a.save(run));assertTrue(a.save(saved));assertTrue(a.save(saved))
        val before=first.activities().load(owner)
        val reader=HistoryReader(first,owner)
        val weekly=reader.dashboard(now,zone,true);val lifetime=reader.dashboard(now,zone)
        val analytics=reader.strengthProgress(WidgetData.week(now,zone),zone,null,null)
        assertEquals(3,weekly.sessions);assertEquals(2,weekly.strength.sessions);assertEquals(29,weekly.repetitions)
        assertEquals(weekly.strength,lifetime.strength);assertEquals(29L,analytics.reps)
        assertEquals(before,first.activities().load(owner));assertEquals(raw,first.activities().find(owner,"legacy")!!.payloadJson)
        listOf(legacy,run,saved).forEach { assertEquals(1,b.merge(listOf(envelope(it)))) }
        val edited=a.editWorkout(saved,StrengthHistory.rename(saved.workout!!,"Evening strength"))
        assertEquals(saved.id,edited.id);assertEquals(saved.timestamp,edited.timestamp)
        assertEquals(1,b.merge(listOf(envelope(edited))));assertEquals(0,b.merge(listOf(envelope(saved))))
        assertEquals(edited,CloudLocalStore.decode(second.activities().find(owner,saved.id)!!))
        a.delete(saved.id);b.merge(listOf(CloudActivity(saved.id,null)))
        assertEquals(0,b.merge(listOf(envelope(edited))))
        assertEquals(raw,first.activities().find(owner,"legacy")!!.payloadJson)
        assertEquals(legacy,CloudLocalStore.decode(second.activities().find(owner,"legacy")!!))
        assertEquals(run,CloudLocalStore.decode(second.activities().find(owner,"run")!!))
        assertEquals(2,second.activities().count(owner));assertEquals(0,second.activities().count("uid:other"))
    }
}
