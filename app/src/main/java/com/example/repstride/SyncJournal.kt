package com.example.repstride

import androidx.room.withTransaction

/** Mutations call changed() inside the same Room transaction as the activity change. */
class SyncJournal(private val db: RepStrideDatabase, private val owner: String) {
    private val dao = db.activities()
    init { require(owner.startsWith("uid:") && owner.length > 4) }

    suspend fun changed() = db.withTransaction {
        dao.ensureSyncState(LocalSyncState(owner))
        check(dao.markSyncDirty(owner) == 1)
    }

    suspend fun begin(): Long = db.withTransaction {
        dao.ensureSyncState(LocalSyncState(owner))
        requireNotNull(dao.syncState(owner)).revision
    }

    /** A change made during a sync is left pending, even if that pass happened to upload it. */
    suspend fun complete(generation: Long): Boolean = db.withTransaction {
        check(dao.acknowledgeSync(owner, generation, System.currentTimeMillis()) == 1)
        requireNotNull(dao.syncState(owner)).pending
    }

    suspend fun failed(message: String) = db.withTransaction {
        dao.ensureSyncState(LocalSyncState(owner))
        check(dao.recordSyncError(owner, message) == 1)
    }
}
