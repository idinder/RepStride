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
class WeeklyStrengthPersistenceTest {
    private lateinit var db: RepStrideDatabase
    private val zone = TimeZone.getTimeZone("Asia/Kuala_Lumpur")
    private val now = HistoryDay(2026,12,12).calendar(zone).timeInMillis + 12*3600000L
    private val owner = "uid:a"
    private fun workout(id:String,time:Long=now,name:String?=null,rir:List<Int?> = emptyList()) = ActivityRecord(id,time,
        workout=FitnessCalculator.analyzeWorkout(listOf(ExerciseInput("Push-up",null,null,listOf(8,10),rirBySet=rir)),name?.let { WorkoutSessionInfo(it) }))
    @Before fun setup(){db=Room.inMemoryDatabaseBuilder(InstrumentationRegistry.getInstrumentation().targetContext,RepStrideDatabase::class.java).build()}
    @After fun close(){db.close()}
    @Test fun weeklyAndLifetimeReadsAgreeWithoutRewritingPayloads()=runBlocking {
        val repo=LocalActivityRepository(db.activities(),owner)
        val legacy=workout("legacy",now-14*86400000L)
        val am=workout("am",now-3600000L,"AM Saturday",listOf(2,null))
        val pm=workout("pm",now,"PM Saturday",listOf(0,1))
        listOf(legacy,am,pm).forEach { assertTrue(repo.save(it)) }
        LocalActivityRepository(db.activities(),"uid:b").save(workout("other",name="Other profile"))
        val before=db.activities().load(owner)
        val reader=HistoryReader(db,owner)
        val weekly=reader.dashboard(now,zone,true);val full=reader.dashboard(now,zone)
        assertEquals(2,weekly.strength.sessions);assertEquals(4,weekly.strength.sets);assertEquals(3,weekly.strength.rirRecordedSets)
        assertEquals(2,weekly.strength.rirOneTwoSets);assertEquals("PM Saturday",weekly.strength.latestSessionName)
        assertEquals(full.strength,weekly.strength);assertEquals(full.days,weekly.days);assertEquals(full.recent,weekly.recent)
        assertTrue(weekly.exerciseBests.isEmpty());assertTrue(full.exerciseBests.isNotEmpty());assertEquals(before,db.activities().load(owner))
    }
    @Test fun recentIncludesOlderRecordsWhenWeekEmpty()=runBlocking {
        val old=workout("old",now-14*86400000L,"AM Monday")
        LocalActivityRepository(db.activities(),owner).save(old)
        val weekly=HistoryReader(db,owner).dashboard(now,zone,true)
        assertEquals(WeeklyStrength(),weekly.strength);assertEquals(listOf(old),weekly.recent)
    }
    @Test fun editedWorkoutRevisionAndTombstoneRefreshWeeklySummary()=runBlocking {
        val store=CloudLocalStore(db,owner);val reader=HistoryReader(db,owner)
        val original=workout("named",name="AM Saturday",rir=listOf(2,1));assertTrue(store.save(original))
        val edited=RunRevision.editWorkout(original, FitnessCalculator.analyzeWorkout(
            listOf(ExerciseInput("Push-up",null,null,listOf(12,10,9),rirBySet=listOf(2,1,0))),WorkoutSessionInfo("PM Saturday")))
        assertEquals(original.id,edited.id)
        val cloud=CloudActivity(edited.id,edited)
        val roundTrip=CloudActivity.parse(cloud.id,cloud.fields())
        assertEquals(cloud,roundTrip);assertEquals(1,store.merge(listOf(roundTrip)))
        assertEquals(0,store.merge(listOf(CloudActivity(original.id,original))))
        val summary=reader.dashboard(now,zone,true);assertEquals(1,summary.strength.sessions);assertEquals(3,summary.strength.sets);assertEquals("PM Saturday",summary.strength.latestSessionName)
        assertEquals(edited,summary.recent.single());store.delete(edited.id)
        assertEquals(0,store.merge(listOf(CloudActivity(edited.id,edited))));assertEquals(WeeklyStrength(),reader.dashboard(now,zone,true).strength)
    }
}
