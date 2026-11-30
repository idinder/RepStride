package com.example.repstride

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(entities = [LocalActivityEntity::class, LocalMigrationMarker::class], version = 2, exportSchema = true)
abstract class RepStrideDatabase : RoomDatabase() {
    abstract fun activities(): LocalActivityDao

    companion object {
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS `local_migrations` (`migrationKey` TEXT NOT NULL, PRIMARY KEY(`migrationKey`))")
            }
        }

        @Volatile private var instance: RepStrideDatabase? = null

        fun get(context: Context): RepStrideDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(context.applicationContext,
                RepStrideDatabase::class.java, "repstride_local.db")
                // No destructive migration and no main-thread queries.
                .addMigrations(MIGRATION_1_2)
                .build().also { instance = it }
        }
    }
}
