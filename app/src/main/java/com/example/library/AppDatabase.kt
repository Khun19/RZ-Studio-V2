package com.example.library

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters

@Database(
    entities = [
        TrackEntity::class,
        FolderEntity::class,
        CoverVersionEntity::class,
        ScorecardEntity::class
    ],
    version = 1,
    exportSchema = false
)
@TypeConverters(LibraryTypeConverters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun libraryDao(): LibraryDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        fun getInstance(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "rz_ai_singing_studio.db"
                ).build().also { INSTANCE = it }
            }
        }
    }
}
