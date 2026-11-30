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

@RunWith(AndroidJUnit4::class)
class CloudLocalStoreTest {
    private lateinit var db: RepStrideDatabase
    @Before fun setup() {
        db = Room.inMemoryDatabaseBuilder(InstrumentationRegistry.getInstrumentation().targetContext,
            RepStrideDatabase::class.java).build()
    }
    @After fun cleanup() { db.close() }
    private fun record(id: String = "hold-1") = ActivityRecord(id, 1000L,
        workout = FitnessCalculator.analyzeWorkout(listOf(ExerciseInput("Plank", 3, 60, listOf(60, 45, 40)))))

    @Test fun repeatedCloudDownloadIsIdempotent() = runBlocking {
        val store = CloudLocalStore(db, "uid:a")
        val item = CloudActivity("hold-1", record())
        assertEquals(1, store.merge(listOf(item)))
        assertEquals(0, store.merge(listOf(item)))
        assertEquals(record(), CloudLocalStore.decode(store.snapshot().first.single()))
    }
    @Test fun localDeletionSurvivesStaleRemoteRecord() = runBlocking {
        val store = CloudLocalStore(db, "uid:a")
        assertTrue(store.save(record()))
        store.delete("hold-1")
        store.merge(listOf(CloudActivity("hold-1", record())))
        assertTrue(store.snapshot().first.isEmpty())
        assertEquals("hold-1", store.snapshot().second.single().recordId)
        assertFalse(store.save(record()))
    }
    @Test fun remoteDeletionWinsAndDoesNotAffectOtherAccount() = runBlocking {
        val a = CloudLocalStore(db, "uid:a")
        val b = CloudLocalStore(db, "uid:b")
        a.save(record()); b.save(record())
        a.merge(listOf(CloudActivity("hold-1", null)))
        assertTrue(a.snapshot().first.isEmpty())
        assertEquals(1, b.snapshot().first.size)
        assertEquals(1, a.snapshot().second.size)
    }
    @Test fun conflictDoesNotOverwriteAndRollsBackPage() = runBlocking {
        val a = CloudLocalStore(db, "uid:a")
        a.save(record())
        try {
            a.merge(listOf(CloudActivity("new", record("new")), CloudActivity("hold-1", record().copy(timestamp = 9000))))
            fail("Expected conflict")
        } catch (_: IllegalStateException) { }
        assertEquals(record(), CloudLocalStore.decode(a.snapshot().first.single()))
    }
    @Test fun cloudCodecPreservesTimedExerciseAndRejectsWrongId() {
        val item = CloudActivity("hold-1", record())
        assertEquals(item, CloudActivity.parse(item.id, item.fields()))
        assertEquals(145, CloudActivity.parse(item.id, item.fields()).record!!.workout!!.holdSeconds)
        try { CloudActivity.parse("wrong-id", item.fields()); fail("Expected invalid ID") }
        catch (_: IllegalArgumentException) { }
        val marker = CloudActivity("hold-1", null)
        assertEquals(marker, CloudActivity.parse(marker.id, marker.fields()))
    }
}
