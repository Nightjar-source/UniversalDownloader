package com.karrar.downloadmanager.core.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [DownloadEntity::class, LibraryEntity::class],
    version = 3,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun downloadDao(): DownloadDao
    abstract fun libraryDao(): LibraryDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        /**
         * v1 -> v2 adds the two facts a resumed transfer needs. Without them a
         * retry after process death dropped `needsAudioMerge` (silent video) and
         * the CDN request headers (403). An additive migration keeps the user's
         * existing history instead of wiping it with a destructive fallback.
         */
        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE downloads ADD COLUMN needsAudioMerge INTEGER NOT NULL DEFAULT 0"
                )
                db.execSQL("ALTER TABLE downloads ADD COLUMN requestHeaders TEXT")
            }
        }

        /**
         * v2 -> v3 stores the real pixel size of the chosen format so the
         * downloads list and the player can show the quality tier next to the
         * numeric resolution. Additive, so history survives.
         */
        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE downloads ADD COLUMN width INTEGER")
                db.execSQL("ALTER TABLE downloads ADD COLUMN height INTEGER")
            }
        }

        fun get(context: Context): AppDatabase = INSTANCE ?: synchronized(this) {
            INSTANCE ?: Room.databaseBuilder(
                context.applicationContext,
                AppDatabase::class.java,
                "downloader.db"
            )
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
                .fallbackToDestructiveMigration()
                .build()
                .also { INSTANCE = it }
        }
    }
}
