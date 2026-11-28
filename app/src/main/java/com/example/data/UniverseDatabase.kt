package com.example.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [AstronomicalEntity::class, BookmarkEntity::class],
    version = 1,
    exportSchema = false
)
abstract class UniverseDatabase : RoomDatabase() {
    abstract fun astronomicalDao(): AstronomicalDao
    abstract fun bookmarkDao(): BookmarkDao

    companion object {
        @Volatile
        private var INSTANCE: UniverseDatabase? = null

        fun getInstance(context: Context): UniverseDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    UniverseDatabase::class.java,
                    "astralis_universe.db"
                )
                    .fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
