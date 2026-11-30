package com.example.repstride

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

@Dao
interface LocalActivityDao {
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

    @Query("SELECT * FROM local_activities WHERE ownerKey = :owner ORDER BY savedAt DESC, recordId DESC")
    suspend fun load(owner: String): List<LocalActivityEntity>

    @Query("SELECT * FROM local_activities WHERE ownerKey = :owner ORDER BY savedAt DESC, recordId DESC LIMIT :limit OFFSET :offset")
    suspend fun page(owner: String, limit: Int, offset: Int): List<LocalActivityEntity>

    @Query("SELECT COUNT(*) FROM local_activities WHERE ownerKey = :owner")
    suspend fun count(owner: String): Int

    @Query("DELETE FROM local_activities WHERE ownerKey = :owner AND recordId = :id")
    suspend fun delete(owner: String, id: String): Int
}
