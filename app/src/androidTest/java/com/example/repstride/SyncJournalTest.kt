package com.example.repstride

import android.content.Context
import androidx.room.Room
import androidx.room.withTransaction
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SyncJournalTest {
    private val context: Context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private lateinit var db: RepStrideDatabase
    private val a = "uid:a"
    @Before fun setup() { db = Room.inMemoryDatabaseBuilder(context, RepStrideDatabase::class.java).build() }
    @After fun cleanup() { db.close() }
    private fun record(id: String = "hold") = ActivityRecord(id, 1000L,
        workout = FitnessCalculator.analyzeWorkout(listOf(ExerciseInput("Plank", 3, 60, listOf(60,45,40)))))

    @Test fun initialHistoryNeedsFirstServerPass() = runBlocking {
        val j = SyncJournal(db, a)
        assertEquals(0L, j.begin())
        assertTrue(db.activities().syncState(a)!!.pending)
        assertFalse(j.complete(0L))
        assertTrue(db.activities().syncState(a)!!.lastSuccessAt > 0L)
    }
    @Test fun concurrentLocalChangeRemainsPending() = runBlocking {
        val j = SyncJournal(db, a)
        val store = CloudLocalStore(db, a)
        store.save(record())
        val started = j.begin()
        store.save(record("second"))
        assertTrue(j.complete(started))
        assertEquals(started, db.activities().syncState(a)!!.acknowledged)
        assertFalse(j.complete(j.begin()))
    }
    @Test fun localSaveAndDeleteAreJournaledButDuplicatesAreNot() = runBlocking {
        val store = CloudLocalStore(db, a)
        store.save(record())
        val before = db.activities().syncState(a)!!.revision
        store.save(record())
        assertEquals(before, db.activities().syncState(a)!!.revision)
        store.delete("hold")
        assertEquals(before + 1, db.activities().syncState(a)!!.revision)
        store.delete("hold")
        assertEquals(before + 1, db.activities().syncState(a)!!.revision)
    }
    @Test fun failedPassNeverAcknowledgesPendingWrites() = runBlocking {
        CloudLocalStore(db, a).save(record())
        val j = SyncJournal(db, a)
        j.begin()
        j.failed("Offline")
        val state = db.activities().syncState(a)!!
        assertTrue(state.pending)
        assertEquals(-1L, state.acknowledged)
        assertEquals("Offline", state.lastError)
        j.complete(j.begin())
        assertNull(db.activities().syncState(a)!!.lastError)
    }
    @Test fun guestAndRemoteChangesDoNotDirtyAccount() = runBlocking {
        CloudLocalStore(db, "guest").save(record())
        assertNull(db.activities().syncState("guest"))
        val j = SyncJournal(db, a)
        j.complete(j.begin())
        CloudLocalStore(db, a).merge(listOf(CloudActivity("remote", record("remote"))))
        CloudLocalStore(db, a).merge(listOf(CloudActivity("remote", null)))
        assertFalse(db.activities().syncState(a)!!.pending)
        assertNull(db.activities().syncState("uid:b"))
    }
    @Test fun localChangeAndJournalRollBackTogether() = runBlocking {
        try {
            db.withTransaction {
                CloudLocalStore(db, a).save(record())
                error("Intentional rollback")
            }
            fail("Expected rollback")
        } catch (_: IllegalStateException) { }
        assertEquals(0, db.activities().count(a))
        assertNull(db.activities().syncState(a))
    }
    @Test fun copyingGuestHistoryMarksAccountPending() = runBlocking {
        val raw = JSONArray().put(ActivityRecordCodec.encode(record())).toString()
        val migration = LegacyHistoryMigration(db) { raw }
        migration.migrate()
        SyncJournal(db, a).let { it.complete(it.begin()) }
        assertEquals(1, migration.copyGuestOnce(a).inserted)
        assertTrue(db.activities().syncState(a)!!.pending)
        assertNull(db.activities().syncState("guest"))
    }
    @Test fun journalPersistsAcrossDatabaseReopen() = runBlocking {
        val name = "rs_sync_${java.util.UUID.randomUUID()}.db"
        try {
            val first = Room.databaseBuilder(context, RepStrideDatabase::class.java, name).build()
            try { CloudLocalStore(first, a).save(record()) } finally { first.close() }
            val reopened = Room.databaseBuilder(context, RepStrideDatabase::class.java, name).build()
            try {
                assertTrue(reopened.activities().syncState(a)!!.pending)
                assertEquals(1, reopened.activities().count(a))
            } finally { reopened.close() }
        } finally { context.deleteDatabase(name) }
    }
    @Test fun upgradesVersionThreeWithoutDeletingRecordsOrTombstones() = runBlocking {
        val name = "rs_v3_${java.util.UUID.randomUUID()}.db"
        try {
            context.openOrCreateDatabase(name, Context.MODE_PRIVATE, null).use { old ->
                old.execSQL("CREATE TABLE `local_activities` (`ownerKey` TEXT NOT NULL, `recordId` TEXT NOT NULL, `savedAt` INTEGER NOT NULL, `payloadJson` TEXT NOT NULL, PRIMARY KEY(`ownerKey`, `recordId`))")
                old.execSQL("CREATE INDEX `index_local_activities_ownerKey_savedAt_recordId` ON `local_activities` (`ownerKey`, `savedAt`, `recordId`)")
                old.execSQL("CREATE TABLE `local_migrations` (`migrationKey` TEXT NOT NULL, PRIMARY KEY(`migrationKey`))")
                old.execSQL("CREATE TABLE `local_deletions` (`ownerKey` TEXT NOT NULL, `recordId` TEXT NOT NULL, PRIMARY KEY(`ownerKey`, `recordId`))")
                old.execSQL("INSERT INTO local_activities VALUES (?, ?, ?, ?)", arrayOf(a, "hold", 1000L, ActivityRecordCodec.encode(record()).toString()))
                old.execSQL("INSERT INTO local_deletions VALUES (?, ?)", arrayOf(a, "deleted"))
                old.version = 3
            }
            val file = Room.databaseBuilder(context, RepStrideDatabase::class.java, name)
                .addMigrations(RepStrideDatabase.MIGRATION_3_4).build()
            try {
                assertEquals(record(), LocalActivityRepository(file.activities(), a).load().single())
                assertEquals("deleted", file.activities().deletions(a).single().recordId)
                val j = SyncJournal(file, a)
                j.begin()
                assertTrue(file.activities().syncState(a)!!.pending)
            } finally { file.close() }
        } finally { context.deleteDatabase(name) }
    }
}
