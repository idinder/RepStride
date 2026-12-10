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

    suspend fun load(): List<ActivityRecord> = withContext(Dispatchers.IO) {
        ActiveProfile.requireCurrent(owner)
        migration.migrate()
        repository.load().also { ActiveProfile.requireCurrent(owner) }
    }

    suspend fun historyPage(filter: HistoryFilter, range: HistoryRange, after: HistoryCursor?): HistoryPage = withContext(Dispatchers.IO) {
        ActiveProfile.requireCurrent(owner)
        migration.migrate()
        HistoryReader(db, owner).page(filter, range, after).also { ActiveProfile.requireCurrent(owner) }
    }

    suspend fun previousFor(record: ActivityRecord): List<ActivityRecord> = withContext(Dispatchers.IO) {
        ActiveProfile.requireCurrent(owner)
        migration.migrate()
        HistoryReader(db, owner).previous(record).also { ActiveProfile.requireCurrent(owner) }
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
