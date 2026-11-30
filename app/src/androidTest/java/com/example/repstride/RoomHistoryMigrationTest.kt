package com.example.repstride

import android.content.ContentValues
import android.content.Context
import androidx.room.Room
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
class RoomHistoryMigrationTest {
    private lateinit var db: RepStrideDatabase
    private val context: Context get() = InstrumentationRegistry.getInstrumentation().targetContext
    @Before fun setup() { db = Room.inMemoryDatabaseBuilder(context, RepStrideDatabase::class.java).build() }
    @After fun cleanup() { db.close() }

    private fun workout(id: String = "legacy-workout") = ActivityRecord(id, 1000L,
        workout = FitnessCalculator.analyzeWorkout(listOf(
            ExerciseInput("Pike Push-up", 3, 10, listOf(10, 8, 7)),
            ExerciseInput("Plank", 3, 60, listOf(60, 45, 40)))))
    private fun run() = ActivityRecord("legacy-run", 2000L,
        run = RunningCalculator.analyze(RunInput("Easy run", 500, 35, 30, 600)))
    private fun raw(vararg records: ActivityRecord) = JSONArray().apply {
        records.forEach { put(ActivityRecordCodec.encode(it)) }
    }.toString()

    @Test fun migratesOriginalValuesAndDoesNotChangeLegacySource() = runBlocking {
        val original = raw(workout(), run())
        val prefs = context.getSharedPreferences("rs_test_${java.util.UUID.randomUUID()}", Context.MODE_PRIVATE)
        try {
            assertTrue(prefs.edit().putString("records_v1", original).commit())
            val migration = LegacyHistoryMigration(db) { prefs.getString("records_v1", null) }
            val guest = LocalActivityRepository(db.activities(), "guest")
            assertEquals(2, migration.migrate())
            assertEquals(listOf(run(), workout()), guest.load())
            assertEquals(145, guest.load().last().workout!!.holdSeconds)
            assertEquals(0, migration.migrate())
            assertEquals(original, prefs.getString("records_v1", null))
        } finally { prefs.edit().clear().commit() }
    }

    @Test fun deletionDoesNotReappearFromLegacyBackup() = runBlocking {
        val migration = LegacyHistoryMigration(db) { raw(workout(), run()) }
        val guest = LocalActivityRepository(db.activities(), "guest")
        assertEquals(2, migration.migrate())
        assertTrue(guest.delete(workout().id))
        assertEquals(0, migration.migrate())
        assertEquals(listOf(run()), guest.load())
    }

    @Test fun invalidLegacyDataDoesNotCommitMarkerOrPartialRows() = runBlocking {
        val invalid = JSONArray().put(ActivityRecordCodec.encode(workout())).put("bad").toString()
        val migration = LegacyHistoryMigration(db) { invalid }
        try { migration.migrate(); fail("Invalid input should fail") } catch (_: org.json.JSONException) { }
        assertEquals(0, db.activities().count("guest"))
        assertEquals(0, db.activities().migrationCount(LegacyHistoryMigration.LEGACY_KEY))
        assertEquals(1, LegacyHistoryMigration(db) { raw(workout()) }.migrate())
    }

    @Test fun conflictingLegacyRowRollsBackEarlierInsert() = runBlocking {
        val guest = LocalActivityRepository(db.activities(), "guest")
        val conflict = workout().copy(timestamp = 9999L)
        assertTrue(guest.save(conflict))
        val migration = LegacyHistoryMigration(db) { raw(run(), workout()) }
        try { migration.migrate(); fail("Conflict should fail") } catch (_: IllegalStateException) { }
        assertEquals(listOf(conflict), guest.load())
        assertEquals(0, db.activities().migrationCount(LegacyHistoryMigration.LEGACY_KEY))
    }

    @Test fun guestCopyIsExplicitAndOneTimePerAccount() = runBlocking {
        val migration = LegacyHistoryMigration(db) { raw(workout(), run()) }
        migration.migrate()
        val a = LocalActivityRepository(db.activities(), "uid:a")
        val b = LocalActivityRepository(db.activities(), "uid:b")
        val guest = LocalActivityRepository(db.activities(), "guest")
        assertEquals(0, a.count())
        assertEquals(2, migration.copyGuestOnce("uid:a").inserted)
        assertEquals(2, a.count())
        assertEquals(0, b.count())
        assertEquals(2, guest.count())
        assertTrue(a.delete(workout().id))
        assertTrue(migration.copyGuestOnce("uid:a").alreadyImported)
        assertEquals(1, a.count())
        assertEquals(2, guest.count())
    }

    @Test fun upgradesVersionOneDatabaseWithoutLosingRows() = runBlocking {
        val name = "rs_migration_${java.util.UUID.randomUUID()}.db"
        try {
            val old = context.openOrCreateDatabase(name, Context.MODE_PRIVATE, null)
            try {
                old.execSQL("CREATE TABLE IF NOT EXISTS `local_activities` (`ownerKey` TEXT NOT NULL, `recordId` TEXT NOT NULL, `savedAt` INTEGER NOT NULL, `payloadJson` TEXT NOT NULL, PRIMARY KEY(`ownerKey`, `recordId`))")
                old.execSQL("CREATE INDEX IF NOT EXISTS `index_local_activities_ownerKey_savedAt_recordId` ON `local_activities` (`ownerKey`, `savedAt`, `recordId`)")
                old.insertOrThrow("local_activities", null, ContentValues().apply {
                    put("ownerKey", "guest"); put("recordId", workout().id)
                    put("savedAt", workout().timestamp); put("payloadJson", ActivityRecordCodec.encode(workout()).toString())
                })
                old.version = 1
            } finally { old.close() }
            val upgraded = Room.databaseBuilder(context, RepStrideDatabase::class.java, name)
                .addMigrations(RepStrideDatabase.MIGRATION_1_2, RepStrideDatabase.MIGRATION_2_3, RepStrideDatabase.MIGRATION_3_4).build()
            try {
                assertEquals(listOf(workout()), LocalActivityRepository(upgraded.activities(), "guest").load())
                assertEquals(0, upgraded.activities().migrationCount(LegacyHistoryMigration.LEGACY_KEY))
                assertEquals(0, LegacyHistoryMigration(upgraded) { raw(workout()) }.migrate())
                assertEquals(1, upgraded.activities().migrationCount(LegacyHistoryMigration.LEGACY_KEY))
            } finally { upgraded.close() }
        } finally { context.deleteDatabase(name) }
    }
}
