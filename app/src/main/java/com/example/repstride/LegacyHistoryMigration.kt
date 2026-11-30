package com.example.repstride

import androidx.room.withTransaction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray

/** Original preferences are read-only. Both inserts and the completion marker commit together. */
class LegacyHistoryMigration(private val db: RepStrideDatabase, private val readLegacy: () -> String?) {
    data class ImportResult(val inserted: Int, val alreadyImported: Boolean)

    suspend fun migrate(): Int = withContext(Dispatchers.IO) {
        db.withTransaction {
            val dao = db.activities()
            if (dao.migrationCount(LEGACY_KEY) > 0) return@withTransaction 0
            val raw = readLegacy()
            val array = if (raw == null) JSONArray() else JSONArray(raw)
            val records = (0 until array.length()).map { ActivityRecordCodec.decode(array.getJSONObject(it)) }
            require(records.map { it.id }.distinct().size == records.size) { "Duplicate legacy IDs" }
            val existing = dao.load(LocalActivityRepository.GUEST).associateBy { it.recordId }
            var inserted = 0
            for (record in records) {
                val row = LocalActivityEntity(LocalActivityRepository.GUEST, record.id, record.timestamp,
                    ActivityRecordCodec.encode(record).toString())
                val previous = existing[record.id]
                if (previous == null) {
                    check(dao.insert(row) != -1L)
                    inserted++
                } else {
                    check(previous.savedAt == record.timestamp &&
                        ActivityRecordCodec.decode(org.json.JSONObject(previous.payloadJson)) == record) {
                        "Conflicting legacy record"
                    }
                }
            }
            check(dao.markMigration(LocalMigrationMarker(LEGACY_KEY)) != -1L)
            inserted
        }
    }

    /** Explicit one-time COPY for each account; guest history remains independent. */
    suspend fun copyGuestOnce(owner: String): ImportResult = withContext(Dispatchers.IO) {
        require(owner.startsWith("uid:") && owner.length > 4)
        migrate()
        db.withTransaction {
            val dao = db.activities()
            val key = "guest_copy_v1:$owner"
            if (dao.migrationCount(key) > 0) return@withTransaction ImportResult(0, true)
            val guest = dao.load(LocalActivityRepository.GUEST)
            if (guest.isEmpty()) return@withTransaction ImportResult(0, false)
            val account = dao.load(owner).associateBy { it.recordId }
            var inserted = 0
            for (row in guest) {
                if (dao.deletionCount(owner, row.recordId) > 0) continue
                val previous = account[row.recordId]
                if (previous == null) {
                    check(dao.insert(row.copy(ownerKey = owner)) != -1L)
                    inserted++
                } else {
                    check(previous.savedAt == row.savedAt && previous.payloadJson == row.payloadJson) {
                        "Conflicting account record"
                    }
                }
            }
            check(dao.markMigration(LocalMigrationMarker(key)) != -1L)
            if (inserted > 0) SyncJournal(db, owner).changed()
            ImportResult(inserted, false)
        }
    }

    companion object { const val LEGACY_KEY = "shared_preferences_history_v1" }
}
