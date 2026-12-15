package com.example.repstride

import androidx.room.withTransaction
import org.json.JSONObject

/** Room is authoritative for offline UI. All deletion and merge operations are atomic. */
class CloudLocalStore(private val db: RepStrideDatabase, private val owner: String) {
    private val dao = db.activities()
    init { require(owner == "guest" || (owner.startsWith("uid:") && owner.length > 4)) }

    suspend fun save(record: ActivityRecord): Boolean = db.withTransaction {
        if (dao.deletionCount(owner, record.id) > 0) return@withTransaction false
        if (dao.find(owner, record.id) == null) {
            check(dao.insert(row(record)) != -1L)
            if (owner != "guest") SyncJournal(db, owner).changed()
        }
        true // A repeated save keeps the first timestamp and original record.
    }

    /** Optimistic edit: the exact record opened by the editor must still be current. */
    suspend fun edit(original: ActivityRecord, result: RunResult, timestamp: Long): ActivityRecord = db.withTransaction {
        val existing = dao.find(owner, original.id)?.let(::decode)
        check(existing == original && dao.deletionCount(owner, original.id) == 0) { "Activity changed or was deleted. Reopen History before editing." }
        val updated = RunRevision.edit(original, result, timestamp)
        if (updated != original) {
            update(updated)
            if (owner != "guest") SyncJournal(db, owner).changed()
        }
        updated
    }

    suspend fun editWorkout(original: ActivityRecord, result: WorkoutResult): ActivityRecord = db.withTransaction {
        val existing=dao.find(owner,original.id)?.let(::decode)
        check(existing==original && dao.deletionCount(owner,original.id)==0) { "Activity changed or was deleted. Reopen History before editing." }
        val updated=RunRevision.editWorkout(original,result)
        if(updated!=original) {
            update(updated)
            if(owner!="guest") SyncJournal(db,owner).changed()
        }
        updated
    }

    private suspend fun update(record: ActivityRecord) {
        val row = row(record)
        check(dao.updateActivity(owner, row.recordId, row.savedAt, row.payloadJson) == 1)
    }

    suspend fun delete(id: String) = db.withTransaction {
        val newMarker = owner != "guest" && dao.markDeleted(LocalDeletion(owner, id)) != -1L
        val removed = dao.delete(owner, id)
        if (owner != "guest" && (newMarker || removed > 0)) SyncJournal(db, owner).changed()
        Unit
    }

    suspend fun snapshot(): Pair<List<LocalActivityEntity>, List<LocalDeletion>> = db.withTransaction {
        dao.load(owner) to dao.deletions(owner)
    }

    /** Remote tombstones win. Only a verified descendant may replace an existing run; divergent revisions are never overwritten. */
    suspend fun merge(items: List<CloudActivity>): Int = db.withTransaction {
        var changed = 0
        for (item in items) {
            if (item.deleted) {
                val marker = dao.markDeleted(LocalDeletion(owner, item.id))
                val removed = dao.delete(owner, item.id)
                if (marker != -1L || removed > 0) changed++
            } else if (dao.deletionCount(owner, item.id) == 0) {
                val incoming = requireNotNull(item.record)
                val existing = dao.find(owner, item.id)
                if (existing == null) {
                    check(dao.insert(row(incoming)) != -1L)
                    changed++
                } else {
                    when (RunRevision.relation(decode(existing), incoming)) {
                        RevisionLineage.Relation.SAME, RevisionLineage.Relation.LOCAL_NEWER -> Unit
                        RevisionLineage.Relation.REMOTE_NEWER -> { update(incoming); changed++ }
                        RevisionLineage.Relation.CONFLICT -> throw ActivityRevisionConflict()
                    }
                }
            }
        }
        changed
    }

    private fun row(record: ActivityRecord) = LocalActivityEntity(owner, record.id, record.timestamp,
        ActivityRecordCodec.encode(record).toString())

    companion object {
        fun decode(row: LocalActivityEntity): ActivityRecord = ActivityRecordCodec.decode(JSONObject(row.payloadJson)).also {
            check(it.id == row.recordId && it.timestamp == row.savedAt) { "Inconsistent local record." }
        }
    }
}
