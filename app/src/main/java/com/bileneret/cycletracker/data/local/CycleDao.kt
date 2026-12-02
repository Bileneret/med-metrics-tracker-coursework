package com.bileneret.cycletracker.data.local

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

/**
 * Data Access Object (DAO) для роботи з локальною базою даних циклу.
 */
@Dao
interface CycleDao {

    // ==========================================
    // Daily Documents (Дні циклу)
    // ==========================================

    @Upsert
    suspend fun upsertDaily(daily: DailyDocumentEntity)

    @Upsert
    suspend fun upsertDailies(dailies: List<DailyDocumentEntity>)

    @Query("SELECT * FROM daily_documents WHERE date = :date")
    fun getDailyByDate(date: String): Flow<DailyDocumentEntity?>

    @Query("SELECT * FROM daily_documents WHERE date = :date")
    suspend fun getDailyByDateSync(date: String): DailyDocumentEntity?

    @Query("SELECT * FROM daily_documents ORDER BY date DESC")
    fun getAllDailies(): Flow<List<DailyDocumentEntity>>

    @Query("SELECT * FROM daily_documents WHERE date >= :cutoffDate ORDER BY date DESC")
    fun getDailiesAfter(cutoffDate: String): Flow<List<DailyDocumentEntity>>

    @Query("SELECT * FROM daily_documents ORDER BY date ASC")
    suspend fun getAllDailiesSync(): List<DailyDocumentEntity>

    @Query("SELECT * FROM daily_documents WHERE date IN (:dates)")
    suspend fun getDailiesByDatesSync(dates: List<String>): List<DailyDocumentEntity>

    @Delete
    suspend fun deleteDaily(daily: DailyDocumentEntity)

    @Query("DELETE FROM daily_documents WHERE date = :date")
    suspend fun deleteDailyByDate(date: String): Int

    @Query("DELETE FROM daily_documents")
    suspend fun clearAllDailyDocuments(): Int

    // ==========================================
    // Cycles (Менструальні цикли)
    // ==========================================

    @Upsert
    suspend fun upsertCycle(cycle: CycleEntity)

    @Upsert
    suspend fun upsertCycles(cycles: List<CycleEntity>)

    @Query("SELECT * FROM cycles ORDER BY startDate DESC")
    fun getAllCycles(): Flow<List<CycleEntity>>

    @Query("SELECT * FROM cycles ORDER BY startDate DESC")
    suspend fun getAllCyclesSync(): List<CycleEntity>

    @Query("DELETE FROM cycles WHERE id = :id")
    suspend fun deleteCycleById(id: String): Int

    @Query("DELETE FROM cycles")
    suspend fun clearAllCycles(): Int


    /**
     * SYNC-05: Атомарна ротація циклів в єдиній SQLite-транзакції.
     */
    @Transaction
    suspend fun rotateCyclesTransaction(
        closingCycle: CycleEntity?,
        newCycle: CycleEntity,
        closingTask: SyncQueueEntity? = null,
        newTask: SyncQueueEntity? = null
    ) {
        if (closingCycle != null) {
            upsertCycle(closingCycle)
        }
        upsertCycle(newCycle)
        if (closingTask != null) {
            insertSyncTask(closingTask)
        }
        if (newTask != null) {
            insertSyncTask(newTask)
        }
    }

    // ==========================================
    // Quick Events (Точкові події)
    // ==========================================

    @Upsert
    suspend fun upsertQuickEvent(event: QuickEventEntity)

    @Upsert
    suspend fun upsertQuickEvents(events: List<QuickEventEntity>)

    @Query("SELECT * FROM quick_events WHERE dailyDate = :date ORDER BY timestamp ASC")
    fun getEventsForDate(date: String): Flow<List<QuickEventEntity>>

    @Query("SELECT * FROM quick_events WHERE dailyDate = :date ORDER BY timestamp ASC")
    suspend fun getEventsForDateSync(date: String): List<QuickEventEntity>

    @Delete
    suspend fun deleteQuickEvent(event: QuickEventEntity)

    @Query("DELETE FROM quick_events WHERE eventId = :eventId")
    suspend fun deleteQuickEventById(eventId: String): Int

    @Query("DELETE FROM quick_events WHERE dailyDate = :date")
    suspend fun deleteEventsForDate(date: String): Int

    @Query("DELETE FROM quick_events")
    suspend fun clearAllQuickEvents(): Int

    // ==========================================
    // 1-до-багатьох: DailyDocumentWithEvents
    // ==========================================

    @Transaction
    @Query("SELECT * FROM daily_documents WHERE date = :date")
    fun getDailyWithEvents(date: String): Flow<DailyDocumentWithEvents?>

    @Transaction
    @Query("SELECT * FROM daily_documents WHERE date = :date")
    suspend fun getDailyWithEventsSync(date: String): DailyDocumentWithEvents?

    @Transaction
    @Query("SELECT * FROM daily_documents ORDER BY date DESC")
    fun getAllDailyWithEvents(): Flow<List<DailyDocumentWithEvents>>

    // ==========================================
    // Sync Queue (Черга відкладеної синхронізації)
    // ==========================================

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSyncTask(task: SyncQueueEntity): Long

    @Update
    suspend fun updateSyncTask(task: SyncQueueEntity)

    /**
     * SYNC-02/DAO-01: коалесинг зобов'язаний бачити й задачу, яку воркер уже відправив (IN_PROGRESS),
     * інакше нове збереження створює другий документ на той самий день і порядок відправлення ламається.
     * `ORDER BY id DESC` гарантує, що знайдено найсвіжішого кандидата.
     */
    @Query("SELECT * FROM sync_queue WHERE collectionPath = :collectionPath AND documentId = :documentId AND status IN ('PENDING', 'FAILED', 'IN_PROGRESS') ORDER BY id DESC LIMIT 1")
    suspend fun findPendingTaskForDocument(collectionPath: String, documentId: String): SyncQueueEntity?

    /**
     * SYNC-07/DAO-01: Замінює наявну очікувану задачу на той самий документ свіжішим payload'ом.
     * retryCount скидається: це нова ревізія даних, а не продовження минулих невдач.
     *
     * TOCTOU (A4): `timestamp` нової ревізії зобов'язаний бути СТРОГО більшим за попередній, навіть якщо
     * користувачка зберегла дані двічі в одну мілісекунду. Інакше CAS-перевірки
     * [deleteSyncTaskIfUnchanged] / [incrementRetryIfUnchanged] не відрізнили б
     * свіжий рядок від уже відправленого.
     */
    @Transaction
    suspend fun enqueueOrUpdateSyncTask(task: SyncQueueEntity): Long {
        val existing = findPendingTaskForDocument(task.collectionPath, task.documentId)
        return if (existing != null) {
            val nextTimestamp = maxOf(task.timestamp, existing.timestamp + 1L)
            val updated = existing.copy(
                payload = task.payload,
                actionType = task.actionType,
                timestamp = nextTimestamp,
                status = SyncQueueEntity.STATUS_PENDING,
                retryCount = 0
            )
            updateSyncTask(updated)
            existing.id
        } else {
            insertSyncTask(task)
        }
    }

    // SYNC-02: Підтримка задач зі статусом IN_PROGRESS для уникнення зависання
    @Query("SELECT * FROM sync_queue WHERE status IN ('PENDING', 'IN_PROGRESS') ORDER BY timestamp ASC")
    suspend fun getPendingSyncTasks(): List<SyncQueueEntity>

    @Query("SELECT * FROM sync_queue WHERE status = 'PENDING' ORDER BY timestamp ASC")
    fun observePendingSyncTasks(): Flow<List<SyncQueueEntity>>

    @Query("UPDATE sync_queue SET status = :status WHERE id = :id")
    suspend fun updateSyncStatus(id: Long, status: String): Int

    @Query("UPDATE sync_queue SET status = :status, retryCount = retryCount + 1 WHERE id = :id")
    suspend fun incrementRetryAndSetStatus(id: Long, status: String): Int

    @Query("UPDATE sync_queue SET status = 'PENDING' WHERE status = 'IN_PROGRESS'")
    suspend fun resetInProgressSyncTasks(): Int

    /**
     * A4 (CAS): видаляє задачу ЛИШЕ якщо вона все ще `IN_PROGRESS` і має той `timestamp`,
     * який воркер читав перед відправленням.
     *
     * Якщо поки тривав мережевий запит, [enqueueOrUpdateSyncTask] перезаписав рядок свіжішим
     * payload (нова ревізія в `PENDING`), метод поверне `0` і НЕ видалить свіжу правку
     * користувачки. Воркер зобов'язаний у цьому разі просто залишити задачу в черзі.
     *
     * Реалізовано як атомарний [Transaction] поверх наявних примітивів, щоб не
     * розширювати абстрактний контракт [CycleDao] (схема Room v6 заморожена) і не ламати
     * зовнішні реалізації DAO.
     */
    @Transaction
    suspend fun deleteSyncTaskIfUnchanged(id: Long, expectedTimestamp: Long): Int {
        val current = getPendingSyncTasks().firstOrNull { it.id == id } ?: return 0
        if (current.status != SyncQueueEntity.STATUS_IN_PROGRESS) return 0
        if (current.timestamp != expectedTimestamp) return 0
        return deleteSyncTask(id)
    }

    /**
     * A4 (CAS): інкрементує `retryCount` і ставить [status] ЛИШЕ якщо задача все ще
     * `IN_PROGRESS` з очікуваним `timestamp`.
     *
     * Повернення `0` означає, що рядок уже замінено свіжішою ревізією: свіжу правку
     * не можна відправляти в `FAILED`/`DEAD_LETTER` і не можна переривати цикл синхронізації.
     */
    @Transaction
    suspend fun incrementRetryIfUnchanged(id: Long, expectedTimestamp: Long, status: String): Int {
        val current = getPendingSyncTasks().firstOrNull { it.id == id } ?: return 0
        if (current.status != SyncQueueEntity.STATUS_IN_PROGRESS) return 0
        if (current.timestamp != expectedTimestamp) return 0
        return incrementRetryAndSetStatus(id, status)
    }

    @Query("DELETE FROM sync_queue WHERE id = :id")
    suspend fun deleteSyncTask(id: Long): Int

    @Query("DELETE FROM sync_queue WHERE status = 'COMPLETED'")
    suspend fun clearCompletedSyncTasks(): Int

    @Query("DELETE FROM sync_queue")
    suspend fun clearSyncQueue(): Int

    @Query("SELECT COUNT(*) FROM sync_queue WHERE status = 'PENDING'")
    fun getPendingCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM sync_queue WHERE status = 'FAILED'")
    fun observeFailedSyncCount(): Flow<Int>

    /**
     * Скидає FAILED-задачі в PENDING, але лише ті, у яких retryCount < maxRetries.
     * SYNC-11: Параметризований поріг maxRetries.
     */
    @Query("UPDATE sync_queue SET status = 'PENDING' WHERE status = 'FAILED' AND retryCount < :maxRetries")
    suspend fun retryFailedSyncTasks(maxRetries: Int): Int
    suspend fun retryFailedSyncTasks(): Int = retryFailedSyncTasks(SyncQueueEntity.MAX_RETRIES)

    /**
     * Аналог retryFailedSyncTasks() — залишено для зворотної сумісності.
     */
    @Query("UPDATE sync_queue SET status = 'PENDING' WHERE status = 'FAILED' AND retryCount < :maxRetries")
    suspend fun resetFailedSyncTasks(maxRetries: Int): Int
    suspend fun resetFailedSyncTasks(): Int = resetFailedSyncTasks(SyncQueueEntity.MAX_RETRIES)

    /**
     * Скидає лише СТАРІ задачі (за часом), чий retryCount < maxRetries.
     * SYNC-09 / SYNC-11: Параметризований поріг maxRetries.
     */
    @Query("UPDATE sync_queue SET status = 'PENDING' WHERE status = 'FAILED' AND retryCount < :maxRetries AND timestamp < :cutoffTimestamp")
    suspend fun resetFailedSyncTasksOlderThan(cutoffTimestamp: Long, maxRetries: Int): Int
    suspend fun resetFailedSyncTasksOlderThan(cutoffTimestamp: Long): Int = resetFailedSyncTasksOlderThan(cutoffTimestamp, SyncQueueEntity.MAX_RETRIES)

    /**
     * Переводить усі FAILED-задачі з retryCount >= maxRetries у статус DEAD_LETTER.
     * SYNC-11: Параметризований поріг maxRetries.
     */
    @Query("UPDATE sync_queue SET status = 'DEAD_LETTER' WHERE status = 'FAILED' AND retryCount >= :maxRetries")
    suspend fun quarantineDeadLetterTasks(maxRetries: Int): Int
    suspend fun quarantineDeadLetterTasks(): Int = quarantineDeadLetterTasks(SyncQueueEntity.MAX_RETRIES)

    /**
     * Видаляє всі задачі в статусі DEAD_LETTER з черги (для ручного очищення з UI).
     */
    @Query("DELETE FROM sync_queue WHERE status = 'DEAD_LETTER'")
    suspend fun clearDeadLetterTasks(): Int

    /**
     * Flow для відображення лічильника «мертвих» задач в UI (DashboardViewModel).
     */
    @Query("SELECT COUNT(*) FROM sync_queue WHERE status = 'DEAD_LETTER'")
    fun observeDeadLetterCount(): Flow<Int>

    // ==========================================
    // User Custom Tags (Кастомні теги користувача)
    // ==========================================

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertCustomTag(tag: UserCustomTagEntity): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertCustomTags(tags: List<UserCustomTagEntity>): List<Long>

    @Update
    suspend fun updateCustomTag(tag: UserCustomTagEntity): Int

    @Query("SELECT * FROM user_custom_tags WHERE category = :category ORDER BY id ASC")
    fun getCustomTagsByCategory(category: com.bileneret.cycletracker.data.model.log.TagCategory): Flow<List<UserCustomTagEntity>>

    @Query("SELECT * FROM user_custom_tags WHERE category = :category ORDER BY id ASC")
    suspend fun getCustomTagsByCategorySync(category: com.bileneret.cycletracker.data.model.log.TagCategory): List<UserCustomTagEntity>

    @Delete
    suspend fun deleteCustomTag(tag: UserCustomTagEntity): Int

    @Query("DELETE FROM user_custom_tags WHERE id = :id")
    suspend fun deleteCustomTagById(id: Long): Int

    @Query("DELETE FROM user_custom_tags")
    suspend fun clearAllCustomTags(): Int
}
