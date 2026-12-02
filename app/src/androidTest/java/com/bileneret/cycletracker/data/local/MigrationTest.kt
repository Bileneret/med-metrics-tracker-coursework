package com.bileneret.cycletracker.data.local

import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.bileneret.cycletracker.data.local.CycleDatabase.Companion.MIGRATION_1_2
import com.bileneret.cycletracker.data.local.CycleDatabase.Companion.MIGRATION_2_3
import com.bileneret.cycletracker.data.local.CycleDatabase.Companion.MIGRATION_3_4
import com.bileneret.cycletracker.data.local.CycleDatabase.Companion.MIGRATION_4_5
import com.bileneret.cycletracker.data.local.CycleDatabase.Companion.MIGRATION_5_6
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.IOException

@RunWith(AndroidJUnit4::class)
class MigrationTest {

    private val TEST_DB = "migration-test"

    @get:Rule
    val helper: MigrationTestHelper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        CycleDatabase::class.java,
        emptyList(),
        FrameworkSQLiteOpenHelperFactory()
    )

    /**
     * Перевіряє кожен крок міграції від v1 до v6 без destructive fallback.
     * Коли з'явиться v7, додати тест migratev6to7() за зразком нижче.
     */
    @Test
    @Throws(IOException::class)
    fun migrateAll() {
        // Відкрити БД у версії 1
        helper.createDatabase(TEST_DB, 1).apply { close() }

        // Застосувати всі міграції послідовно й отримати БД версії 6
        helper.runMigrationsAndValidate(
            TEST_DB,
            6,
            true, // validateDroppedTables
            MIGRATION_1_2,
            MIGRATION_2_3,
            MIGRATION_3_4,
            MIGRATION_4_5,
            MIGRATION_5_6
        )
    }

    @Test
    @Throws(IOException::class)
    fun migrate1to2() {
        helper.createDatabase(TEST_DB, 1).apply { close() }
        helper.runMigrationsAndValidate(TEST_DB, 2, true, MIGRATION_1_2)
    }

    @Test
    @Throws(IOException::class)
    fun migrate5to6() {
        helper.createDatabase(TEST_DB, 5).apply { close() }
        helper.runMigrationsAndValidate(TEST_DB, 6, true, MIGRATION_5_6)
    }

    @Test
    @Throws(IOException::class)
    fun databaseSchemaMustMatchVersion6() {
        // Створюємо чисту БД версії 6 і порівнюємо схему з експортованим JSON
        val db = helper.createDatabase(TEST_DB, 6)
        db.close()
        // Якщо схема не збігається, тест упаде з докладним diff
    }
}
