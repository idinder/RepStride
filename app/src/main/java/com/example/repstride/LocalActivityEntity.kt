package com.example.repstride

import androidx.room.Entity
import androidx.room.Index

/** ownerKey is guest or uid:<Firebase UID>. IDs are unique within each owner. */
@Entity(tableName = "local_activities", primaryKeys = ["ownerKey", "recordId"],
    indices = [Index(value = ["ownerKey", "savedAt", "recordId"])])
data class LocalActivityEntity(
    val ownerKey: String,
    val recordId: String,
    val savedAt: Long,
    val payloadJson: String
)
