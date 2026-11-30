package com.example.repstride

import androidx.room.Entity
import androidx.room.PrimaryKey

/** Transactional marker: prevents replay of an already completed import. */
@Entity(tableName = "local_migrations")
data class LocalMigrationMarker(@PrimaryKey val migrationKey: String)
