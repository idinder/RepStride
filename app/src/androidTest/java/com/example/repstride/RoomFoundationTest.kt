package com.example.repstride

import android.content.Context
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RoomFoundationTest {
    private lateinit var db: RepStrideDatabase
    private val context: Context get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Before fun setUp() {
        db = Room.inMemoryDatabaseBuilder(context, RepStrideDatabase::class.java).build()
    }
    @After fun tearDown() { db.close() }

    private fun record(i: Int) = ActivityRecord("test-$i", 1000L + i,
        workout = FitnessCalculator.analyzeWorkout(listOf(
            ExerciseInput("Pike Push-up", 3, 10, listOf(10, 8, 7)),
            ExerciseInput("Plank", 3, 60, listOf(60, 45, 40)))))

    @Test fun retainsMoreThan100AndPagesInOrder() = runBlocking {
        val repo = LocalActivityRepository(db.activities(), "guest")
        for (i in 1..150) assertTrue(repo.save(record(i)))
        assertEquals(150, repo.count())
        assertEquals(record(150), repo.load().first())
        assertEquals(record(1), repo.load().last())
        assertEquals((100 downTo 51).map { "test-$it" }, repo.page(50, 50).map { it.id })
    }

    @Test fun duplicatesAndOwnersAreIsolated() = runBlocking {
        val a = LocalActivityRepository(db.activities(), "uid:a")
        val b = LocalActivityRepository(db.activities(), "uid:b")
        val guest = LocalActivityRepository(db.activities(), "guest")
        assertTrue(a.save(record(1)))
        assertFalse(a.save(record(1).copy(timestamp = 9000)))
        assertEquals(record(1), a.load().single())
        assertTrue(b.save(record(1)))
        assertTrue(guest.save(record(1)))
        assertTrue(a.delete("test-1"))
        assertFalse(a.delete("test-1"))
        assertEquals(0, a.count())
        assertEquals(1, b.count())
        assertEquals(1, guest.count())
    }

    @Test fun codecsPreserveUnitsAndRunningInputs() = runBlocking {
        val repo = LocalActivityRepository(db.activities(), "guest")
        val workout = record(1)
        val run = ActivityRecord("run-1", 2000L, run = RunningCalculator.analyze(
            RunInput("Easy run", 500, 35, 30, 600)))
        assertTrue(repo.save(workout))
        assertTrue(repo.save(run))
        assertEquals(run, repo.load().first())
        val restored = repo.load().last()
        assertEquals(workout, restored)
        assertEquals(25, restored.workout!!.actual)
        assertEquals(145, restored.workout!!.holdSeconds)
    }

    @Test fun diskDatabaseSurvivesCloseAndReopen() = runBlocking {
        val name = "repstride_room_test_${java.util.UUID.randomUUID()}.db"
        try {
            val first = Room.databaseBuilder(context, RepStrideDatabase::class.java, name).build()
            try { assertTrue(LocalActivityRepository(first.activities(), "guest").save(record(1))) }
            finally { first.close() }
            val second = Room.databaseBuilder(context, RepStrideDatabase::class.java, name).build()
            try { assertEquals(record(1), LocalActivityRepository(second.activities(), "guest").load().single()) }
            finally { second.close() }
        } finally { context.deleteDatabase(name) }
    }
}
