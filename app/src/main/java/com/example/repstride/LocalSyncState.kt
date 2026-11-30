package com.example.repstride

import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Ignore

/** Acknowledged generation only advances after a complete server-confirmed pass. */
@Entity(tableName = "local_sync_state")
data class LocalSyncState(
    @PrimaryKey val ownerKey: String,
    val revision: Long = 0L,
    val acknowledged: Long = -1L,
    val lastSuccessAt: Long = 0L,
    val lastError: String? = null
) {
    @get:Ignore
    val pending: Boolean get() = revision > acknowledged
}
