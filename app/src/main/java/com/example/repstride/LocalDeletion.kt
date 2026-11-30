package com.example.repstride

import androidx.room.Entity

/** Permanent deletion marker, scoped to an owner. Never expires automatically. */
@Entity(tableName = "local_deletions", primaryKeys = ["ownerKey", "recordId"])
data class LocalDeletion(val ownerKey: String, val recordId: String)
