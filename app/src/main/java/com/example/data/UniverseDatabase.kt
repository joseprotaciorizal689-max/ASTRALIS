package com.example.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [AstronomicalEntity::class, BookmarkEntity::class],
    version = 3,
    exportSchema = false
)
abstract class UniverseDatabase : RoomDatabase() {
    abstract fun astronomicalDao(): AstronomicalDao
    abstract fun bookmarkDao(): BookmarkDao

    companion object {
        @Volatile
        private var INSTANCE: UniverseDatabase? = null

        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // Schema unchanged; version bump allows expanded catalog seeding without dropping bookmarks.
            }
        }

        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE astronomical_objects ADD COLUMN redshift REAL")
                db.execSQL("ALTER TABLE astronomical_objects ADD COLUMN bvColorIndex REAL")
                db.execSQL("ALTER TABLE astronomical_objects ADD COLUMN properMotionMasYr REAL")
                db.execSQL("ALTER TABLE astronomical_objects ADD COLUMN discoveryMethod TEXT")
                db.execSQL("ALTER TABLE astronomical_objects ADD COLUMN discoveryYear INTEGER")
                db.execSQL("ALTER TABLE astronomical_objects ADD COLUMN morphology TEXT")
                db.execSQL("ALTER TABLE astronomical_objects ADD COLUMN uncertaintyNote TEXT")
                db.execSQL("ALTER TABLE astronomical_objects ADD COLUMN visualizationType TEXT NOT NULL DEFAULT 'OBSERVED_DATA'")
            }
        }

        fun getInstance(context: Context): UniverseDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    UniverseDatabase::class.java,
                    "astralis_universe.db"
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
                    .fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
