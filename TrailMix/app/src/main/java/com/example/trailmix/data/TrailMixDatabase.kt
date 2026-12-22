package com.example.trailmix.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [Song::class],
    version = 4,
    exportSchema = false
)
abstract class TrailMixDatabase : RoomDatabase() {

    abstract fun songDao(): SongDao

    companion object {

        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE songs ADD COLUMN thumbnail TEXT")
            }
        }

        @Volatile
        private var INSTANCE: TrailMixDatabase? = null

        fun getDatabase(context: Context): TrailMixDatabase {

            return INSTANCE ?: synchronized(this) {

                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    TrailMixDatabase::class.java,
                    "trailmix_database"
                )
                    .addMigrations(MIGRATION_3_4)
                    .fallbackToDestructiveMigration(false)
                    .build()

                INSTANCE = instance

                instance
            }
        }
    }
}