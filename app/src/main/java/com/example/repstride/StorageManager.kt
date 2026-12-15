package com.example.repstride

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Room-backed, profile-scoped replacement for the old bounded SharedPreferences store. */
class StorageManager(context: Context, val owner: String = ActiveProfile.key()) {
    private val app = context.applicationContext
    private val db = RepStrideDatabase.get(app)
    private val repository = LocalActivityRepository(db.activities(), owner)
    private val cloudLocal = CloudLocalStore(db, owner)
    private val migration = LegacyHistoryMigration(db) {
        app.getSharedPreferences("repstride_history", Context.MODE_PRIVATE).getString("records_v1", null)
    }

    /** Migrate without materializing all records (cloud sync and dashboard only need preparation). */
    suspend fun prepareHistory() = withContext(Dispatchers.IO) {
        ActiveProfile.requireCurrent(owner)
        migration.migrate()
        ActiveProfile.requireCurrent(owner)
    }

    suspend fun dashboard(now: Long = System.currentTimeMillis(), zone: java.util.TimeZone = java.util.TimeZone.getDefault(), weeklyOnly: Boolean = false): DashboardSummary = withContext(Dispatchers.IO) {
        prepareHistory()
        HistoryReader(db, owner).dashboard(now, zone, weeklyOnly).also { ActiveProfile.requireCurrent(owner) }
    }

    suspend fun load(): List<ActivityRecord> = withContext(Dispatchers.IO) {
        ActiveProfile.requireCurrent(owner)
        migration.migrate()
        repository.load().also { ActiveProfile.requireCurrent(owner) }
    }

    suspend fun historyPage(filter: HistoryFilter, range: HistoryRange, after: HistoryCursor?, sort: HistorySort = HistorySort.NEWEST): HistoryPage = withContext(Dispatchers.IO) {
        ActiveProfile.requireCurrent(owner)
        migration.migrate()
        HistoryReader(db, owner).page(filter, range, after, sort = sort).also { ActiveProfile.requireCurrent(owner) }
    }

    suspend fun runningProgress(range: HistoryRange, now: Long, zone: java.util.TimeZone, type: String?, group: IntervalGroup?): RunningProgressSnapshot = withContext(Dispatchers.IO) {
        ActiveProfile.requireCurrent(owner)
        migration.migrate()
        HistoryReader(db, owner).runningProgress(range, now, zone, type, group).also { ActiveProfile.requireCurrent(owner) }
    }

    suspend fun strengthProgress(range: HistoryRange, zone: java.util.TimeZone, key: StrengthExerciseKey?, load: Int?): StrengthProgressSnapshot = withContext(Dispatchers.IO) {
        prepareHistory()
        HistoryReader(db, owner).strengthProgress(range, zone, key, load).also { ActiveProfile.requireCurrent(owner) }
    }

    suspend fun previousFor(record: ActivityRecord): List<ActivityRecord> = withContext(Dispatchers.IO) {
        ActiveProfile.requireCurrent(owner)
        migration.migrate()
        HistoryReader(db, owner).previous(record).also { ActiveProfile.requireCurrent(owner) }
    }

    suspend fun previousStrengthSession(record: ActivityRecord): ActivityRecord? = withContext(Dispatchers.IO) {
        prepareHistory()
        HistoryReader(db,owner).previousStrengthSession(record).also { ActiveProfile.requireCurrent(owner) }
    }

    suspend fun save(record: ActivityRecord): Boolean = withContext(Dispatchers.IO) {
        ActiveProfile.requireCurrent(owner)
        migration.migrate()
        ActiveProfile.requireCurrent(owner)
        // Explicit run dates use the selected day; legacy and strength logs keep save-time semantics.
        cloudLocal.save(record.copy(timestamp = RunActivityDates.timestamp(record.run?.input?.details?.activityDate))).also {
            if (it) { SyncScheduler.request(app, owner); WidgetRefresh.request(app) }
        }
    }

    /** Read-only recovery check for an interrupted named-session save. */
    suspend fun savedSession(id: String): ActivityRecord? = withContext(Dispatchers.IO) {
        prepareHistory()
        db.activities().find(owner,id)?.let { CloudLocalStore.decode(it) }.also { ActiveProfile.requireCurrent(owner) }
    }

    /** Preserve the selected activity timestamp and stable draft ID on retries. */
    suspend fun saveWorkoutSession(record: ActivityRecord): Boolean = withContext(Dispatchers.IO) {
        require(record.workout?.session != null)
        prepareHistory()
        ActiveProfile.requireCurrent(owner)
        val ok = cloudLocal.save(record)
        val saved = db.activities().find(owner,record.id)?.let { CloudLocalStore.decode(it) }
        if (ok && saved == record) {
            SyncScheduler.request(app,owner); WidgetRefresh.request(app)
            true
        } else false
    }

    suspend fun editRun(original: ActivityRecord, result: RunResult): ActivityRecord = withContext(Dispatchers.IO) {
        ActiveProfile.requireCurrent(owner)
        migration.migrate()
        ActiveProfile.requireCurrent(owner)
        val timestamp = RunHistoryForm.editTimestamp(original, result.input.details?.activityDate)
        cloudLocal.edit(original, result, timestamp).also {
            SyncScheduler.request(app, owner); WidgetRefresh.request(app)
        }
    }

    suspend fun editWorkout(original: ActivityRecord,result: WorkoutResult): ActivityRecord = withContext(Dispatchers.IO) {
        prepareHistory()
        ActiveProfile.requireCurrent(owner)
        cloudLocal.editWorkout(original,result).also { SyncScheduler.request(app,owner); WidgetRefresh.request(app) }
    }

    suspend fun delete(id: String): Boolean = withContext(Dispatchers.IO) {
        ActiveProfile.requireCurrent(owner)
        migration.migrate()
        ActiveProfile.requireCurrent(owner)
        cloudLocal.delete(id)
        SyncScheduler.request(app, owner)
        WidgetRefresh.request(app)
        true // An already absent ID is also a successful deletion.
    }

    suspend fun copyGuestOnce(): LegacyHistoryMigration.ImportResult = withContext(Dispatchers.IO) {
        ActiveProfile.requireCurrent(owner)
        migration.copyGuestOnce(owner).also { if (it.inserted > 0) { SyncScheduler.request(app, owner); WidgetRefresh.request(app) } }
    }
}
