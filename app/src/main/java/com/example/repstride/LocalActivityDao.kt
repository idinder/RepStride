package com.example.repstride

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface LocalActivityDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun ensureSyncState(state: LocalSyncState): Long

    @Query("SELECT * FROM local_sync_state WHERE ownerKey = :owner")
    suspend fun syncState(owner: String): LocalSyncState?

    @Query("SELECT * FROM local_sync_state WHERE ownerKey = :owner")
    fun observeSyncState(owner: String): Flow<LocalSyncState?>

    @Query("UPDATE local_sync_state SET revision = revision + 1 WHERE ownerKey = :owner")
    suspend fun markSyncDirty(owner: String): Int

    @Query("UPDATE local_sync_state SET acknowledged = MAX(acknowledged, :generation), lastSuccessAt = :now, lastError = NULL WHERE ownerKey = :owner AND revision >= :generation")
    suspend fun acknowledgeSync(owner: String, generation: Long, now: Long): Int

    @Query("UPDATE local_sync_state SET lastError = :message WHERE ownerKey = :owner")
    suspend fun recordSyncError(owner: String, message: String): Int

    // Room invalidates this query when activity rows change, even if count is unchanged.
    @Query("SELECT COUNT(*) FROM local_activities WHERE ownerKey = :owner")
    fun observeActivityChanges(owner: String): Flow<Int>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun markDeleted(row: LocalDeletion): Long

    @Query("SELECT * FROM local_deletions WHERE ownerKey = :owner")
    suspend fun deletions(owner: String): List<LocalDeletion>

    @Query("SELECT COUNT(*) FROM local_deletions WHERE ownerKey = :owner AND recordId = :id")
    suspend fun deletionCount(owner: String, id: String): Int

    @Query("SELECT * FROM local_activities WHERE ownerKey = :owner AND recordId = :id")
    suspend fun find(owner: String, id: String): LocalActivityEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun markMigration(marker: LocalMigrationMarker): Long

    @Query("SELECT COUNT(*) FROM local_migrations WHERE migrationKey = :key")
    suspend fun migrationCount(key: String): Int

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(row: LocalActivityEntity): Long

    @Query("UPDATE local_activities SET savedAt = :timestamp, payloadJson = :payload WHERE ownerKey = :owner AND recordId = :id")
    suspend fun updateActivity(owner: String, id: String, timestamp: Long, payload: String): Int

    @Query("SELECT * FROM local_activities WHERE ownerKey = :owner ORDER BY savedAt DESC, recordId DESC")
    suspend fun load(owner: String): List<LocalActivityEntity>

    @Query("SELECT * FROM local_activities WHERE ownerKey = :owner ORDER BY savedAt DESC, recordId DESC LIMIT :limit OFFSET :offset")
    suspend fun page(owner: String, limit: Int, offset: Int): List<LocalActivityEntity>

    // Stable keyset pagination; equal timestamps are ordered by record ID.
    @Query("SELECT * FROM local_activities WHERE ownerKey = :owner AND savedAt >= :from AND savedAt < :until ORDER BY savedAt DESC, recordId DESC LIMIT :limit")
    suspend fun historyFirst(owner: String, from: Long, until: Long, limit: Int): List<LocalActivityEntity>

    @Query("SELECT * FROM local_activities WHERE ownerKey = :owner AND savedAt >= :from AND savedAt < :until AND (savedAt < :beforeTime OR (savedAt = :beforeTime AND recordId < :beforeId)) ORDER BY savedAt DESC, recordId DESC LIMIT :limit")
    suspend fun historyAfter(owner: String, from: Long, until: Long, beforeTime: Long, beforeId: String, limit: Int): List<LocalActivityEntity>

    @Query("SELECT COUNT(*) FROM local_activities WHERE ownerKey = :owner")
    suspend fun count(owner: String): Int

    @Query("DELETE FROM local_activities WHERE ownerKey = :owner AND recordId = :id")
    suspend fun delete(owner: String, id: String): Int
}
