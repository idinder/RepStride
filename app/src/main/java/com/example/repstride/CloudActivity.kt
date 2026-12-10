package com.example.repstride

import org.json.JSONObject

/** Legacy immutable records, forward running revisions or permanent tombstones. No password, email or student details. */
data class CloudActivity(val id: String, val record: ActivityRecord?) {
    val deleted: Boolean get() = record == null
    init {
        require(id.isNotBlank() && id.length <= 128 && id.matches(Regex("[A-Za-z0-9_-]+")) && !(id.startsWith("__") && id.endsWith("__")))
        require(record == null || record.id == id)
    }
    fun fields(): Map<String, Any> = if (record == null) mapOf("schemaVersion" to 1L, "deleted" to true)
        else mapOf("schemaVersion" to 1L, "deleted" to false, "savedAt" to record.timestamp,
            "payloadJson" to ActivityRecordCodec.encode(record).toString()) +
            (if (record.revisionTrail.isEmpty()) emptyMap() else mapOf("revisionTrail" to record.revisionTrail))

    companion object {
        fun parse(id: String, data: Map<String, Any>): CloudActivity {
            require(data["schemaVersion"] == 1L) { "Unsupported cloud record version." }
            val deleted = data["deleted"] as? Boolean ?: error("Invalid deletion flag.")
            if (deleted) {
                require(data.keys == setOf("schemaVersion", "deleted"))
                return CloudActivity(id, null)
            }
            val required = setOf("schemaVersion", "deleted", "savedAt", "payloadJson")
            require(data.keys == required || data.keys == required + "revisionTrail")
            val json = data["payloadJson"] as? String ?: error("Invalid cloud payload.")
            require(json.length <= 20000)
            val record = ActivityRecordCodec.decode(JSONObject(json))
            require(record.timestamp == data["savedAt"] && record.id == id)
            require(if (record.revisionTrail.isEmpty()) !data.containsKey("revisionTrail") else data["revisionTrail"] == record.revisionTrail)
            return CloudActivity(id, record)
        }
    }
}
