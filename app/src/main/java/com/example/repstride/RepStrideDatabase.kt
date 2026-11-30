package com.example.repstride

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(entities = [LocalActivityEntity::class], version = 1, exportSchema = true)
abstract class RepStrideDatabase : RoomDatabase() {
    abstract fun activities(): LocalActivityDao

    companion object {
        @Volatile private var instance: RepStrideDatabase? = null

        fun get(context: Context): RepStrideDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(context.applicationContext,
                RepStrideDatabase::class.java, "repstride_local.db")
                // No destructive migration and no main-thread queries.
                .build().also { instance = it }
        }
    }
}
