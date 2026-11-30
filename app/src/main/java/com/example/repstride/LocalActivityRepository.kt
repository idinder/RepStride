package com.example.repstride

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** Foundation only. Callers must supply the active owner, never arbitrary account IDs from UI. */
class LocalActivityRepository(private val dao: LocalActivityDao, private val owner: String) {
    init { require(owner == GUEST || (owner.startsWith("uid:") && owner.length > 4)) }

    /** False means this ID already exists; never replace an existing record silently. */
    suspend fun save(record: ActivityRecord): Boolean = withContext(Dispatchers.IO) {
        dao.insert(LocalActivityEntity(owner, record.id, record.timestamp,
            ActivityRecordCodec.encode(record).toString())) != -1L
    }

    suspend fun load(): List<ActivityRecord> = withContext(Dispatchers.IO) {
        dao.load(owner).map(::decode)
    }

    suspend fun page(limit: Int = 50, offset: Int = 0): List<ActivityRecord> = withContext(Dispatchers.IO) {
        require(limit in 1..200 && offset >= 0)
        dao.page(owner, limit, offset).map(::decode)
    }

    suspend fun count(): Int = dao.count(owner)
    suspend fun delete(id: String): Boolean = dao.delete(owner, id) > 0

    private fun decode(row: LocalActivityEntity): ActivityRecord {
        val record = ActivityRecordCodec.decode(JSONObject(row.payloadJson))
        check(record.id == row.recordId && record.timestamp == row.savedAt) { "Inconsistent activity record" }
        return record
    }

    companion object {
        const val GUEST = "guest"
        fun forGuest(context: Context) = LocalActivityRepository(RepStrideDatabase.get(context).activities(), GUEST)
        fun forUid(context: Context, uid: String): LocalActivityRepository {
            require(uid.isNotBlank())
            return LocalActivityRepository(RepStrideDatabase.get(context).activities(), "uid:$uid")
        }
    }
}
