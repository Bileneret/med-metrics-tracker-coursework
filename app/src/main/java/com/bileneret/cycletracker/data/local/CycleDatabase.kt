package com.bileneret.cycletracker.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.withTransaction

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Локальна база даних Room для застосунку CycleTracker.
 * Версія: 6
 * Сутності: DailyDocumentEntity, QuickEventEntity, SyncQueueEntity, UserCustomTagEntity, CycleEntity.
 */
@Database(
    entities = [
        DailyDocumentEntity::class,
        QuickEventEntity::class,
        SyncQueueEntity::class,
        UserCustomTagEntity::class,
        CycleEntity::class
    ],
    version = 6,
    exportSchema = true
)
@TypeConverters(CycleConverters::class)
abstract class CycleDatabase : RoomDatabase() {

    abstract fun cycleDao(): CycleDao

    suspend fun clearAllLocalData() {
        withTransaction {
            val dao = cycleDao()
            dao.clearAllDailyDocuments()
            dao.clearAllCycles()
            dao.clearAllQuickEvents()
            dao.clearSyncQueue()
            dao.clearAllCustomTags()
        }
    }

    companion object {
        @Volatile
        private var INSTANCE: CycleDatabase? = null

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // Ідемпотентна міграція v1 -> v2
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE daily_documents ADD COLUMN intimacyTags TEXT NOT NULL DEFAULT '[]'")
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS user_custom_tags (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        category TEXT NOT NULL,
                        title TEXT NOT NULL
                    )
                """.trimIndent())
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_user_custom_tags_category_title ON user_custom_tags (category, title)")
            }
        }

        val MIGRATION_1_3 = object : Migration(1, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                MIGRATION_1_2.migrate(db)
                MIGRATION_2_3.migrate(db)
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // Ідемпотентний перехід v3 -> v4 без втрати користувацьких даних
            }
        }

        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE daily_documents ADD COLUMN isDisturbedTemp INTEGER NOT NULL DEFAULT 0")
            }
        }

        val MIGRATION_3_5 = object : Migration(3, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                MIGRATION_3_4.migrate(db)
                MIGRATION_4_5.migrate(db)
            }
        }

        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS cycles (
                        id TEXT PRIMARY KEY NOT NULL,
                        startDate TEXT NOT NULL,
                        endDate TEXT,
                        cycleLength INTEGER
                    )
                """.trimIndent())
                db.execSQL("ALTER TABLE daily_documents ADD COLUMN moods TEXT NOT NULL DEFAULT '[]'")
                db.execSQL("ALTER TABLE daily_documents ADD COLUMN weightKg REAL DEFAULT NULL")
            }
        }

        fun getDatabase(context: Context): CycleDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    CycleDatabase::class.java,
                    "cycle_tracker.db"
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_1_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_3_5, MIGRATION_5_6)
                    // Destructive migration fallback removed intentionally.
                    // За несумісної схеми Room викине IllegalStateException — це desired behavior.
                    // Замість мовчазної втрати даних — явна помилка з crash report.
                    .addCallback(object : RoomDatabase.Callback() {
                        override fun onCreate(db: SupportSQLiteDatabase) {
                            super.onCreate(db)
                            db.execSQL("CREATE INDEX IF NOT EXISTS idx_cycles_startDate ON cycles(startDate)")
                            db.execSQL("CREATE INDEX IF NOT EXISTS idx_daily_updatedAt ON daily_documents(updatedAt)")
                        }

                        override fun onOpen(db: SupportSQLiteDatabase) {
                            super.onOpen(db)
                            db.execSQL("CREATE INDEX IF NOT EXISTS idx_cycles_startDate ON cycles(startDate)")
                            db.execSQL("CREATE INDEX IF NOT EXISTS idx_daily_updatedAt ON daily_documents(updatedAt)")
                        }
                    })
                    .build()
                INSTANCE = instance
                instance
            }
        }
    }
}
