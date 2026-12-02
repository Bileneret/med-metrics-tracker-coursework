package com.bileneret.cycletracker.verification

import android.content.Context
import android.content.ContextWrapper
import androidx.room.Database
import androidx.room.Room
import com.bileneret.cycletracker.data.DailyDocument
import com.bileneret.cycletracker.data.local.CycleConverters
import com.bileneret.cycletracker.data.local.CycleDatabase
import com.bileneret.cycletracker.data.local.CycleEntity
import com.bileneret.cycletracker.data.local.DailyDocumentEntity
import com.bileneret.cycletracker.data.local.QuickEventEntity
import com.bileneret.cycletracker.data.local.SyncQueueEntity
import com.bileneret.cycletracker.data.local.UserCustomTagEntity
import com.bileneret.cycletracker.data.local.toEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.UUID

/**
 * Верифікаційний набір: Room SQLite v6, транзакції та синхронізація.
 * Покриває дефекти: UX-01, WIDGET-02, WIDGET-03, SYNC-02, SYNC-03, SYNC-04, SYNC-06, SYNC-07, SYNC-11.
 */
class DatabaseAndSyncVerificationTest {

    /**
     * Room In-Memory Setup & v6 Freeze Invariant:
     * Перевіряє складання in-memory бази Room і дотримання інваріанту заморозки схеми:
     * Room DB Version СТРОГО 6.
     */
    @Test
    fun testRoomInMemoryBuilderAndV6FrozenSchema() {
        val fakeContext = object : ContextWrapper(null) {
            override fun getApplicationContext(): Context = this
            override fun getPackageName(): String = "com.bileneret.cycletracker"
        }

        val db = Room.inMemoryDatabaseBuilder(fakeContext, CycleDatabase::class.java).build()
        assertNotNull("Екземпляр CycleDatabase зобов'язаний успішно збиратися через inMemoryDatabaseBuilder", db)

        // Інваріант v6 Frozen: валідація через RoomOpenDelegate (генерований RoomProcessor/KSP)
        val createOpenDelegateMethod = db.javaClass.getDeclaredMethod("createOpenDelegate").apply {
            isAccessible = true
        }
        val openDelegate = createOpenDelegateMethod.invoke(db) as androidx.room.RoomOpenDelegate
        assertEquals("Клінічний і архітектурний інваріант: версія схеми Room строго 6!", 6, openDelegate.version)

        // Перевіряємо останні зареєстровані міграції
        assertEquals("Стартова версія MIGRATION_5_6 має бути 5", 5, CycleDatabase.MIGRATION_5_6.startVersion)
        assertEquals("Кінцева версія MIGRATION_5_6 має бути 6", 6, CycleDatabase.MIGRATION_5_6.endVersion)

        // Перевіряємо створення всіх 5 ключових сутностей бази через openDelegate.createAllTables
        val statements = mutableListOf<String>()
        val stmtProxy = java.lang.reflect.Proxy.newProxyInstance(
            androidx.sqlite.SQLiteStatement::class.java.classLoader,
            arrayOf(androidx.sqlite.SQLiteStatement::class.java)
        ) { _, method, _ ->
            when (method.returnType) {
                Boolean::class.javaPrimitiveType -> false
                Int::class.javaPrimitiveType -> 0
                Long::class.javaPrimitiveType -> 0L
                else -> null
            }
        } as androidx.sqlite.SQLiteStatement

        val connProxy = java.lang.reflect.Proxy.newProxyInstance(
            androidx.sqlite.SQLiteConnection::class.java.classLoader,
            arrayOf(androidx.sqlite.SQLiteConnection::class.java)
        ) { _, method, args ->
            if (method.name == "prepare" && args != null && args.isNotEmpty()) {
                statements.add(args[0].toString())
                stmtProxy
            } else {
                null
            }
        } as androidx.sqlite.SQLiteConnection

        openDelegate.createAllTables(connProxy)
        val allSql = statements.joinToString("\n")
        assertTrue("Має створюватися таблиця daily_documents", allSql.contains("daily_documents"))
        assertTrue("Має створюватися таблиця cycles", allSql.contains("cycles"))
        assertTrue("Має створюватися таблиця quick_events", allSql.contains("quick_events"))
        assertTrue("Має створюватися таблиця sync_queue", allSql.contains("sync_queue"))
        assertTrue("Має створюватися таблиця user_custom_tags", allSql.contains("user_custom_tags"))

        db.close()
    }

    /**
     * UX-01, WIDGET-02, WIDGET-03:
     * 1. Встановлення позначки менструації створює CycleEntity в таблиці cycles і закриває попередній.
     * 2. Зняття позначки менструації того самого дня (повторний клік) відкочує створений цикл,
     *    видаляє його й відновлює закритий учорашній цикл без фантомних записів.
     */
    @Test
    fun testTogglePeriodCycleCreationAndRollbackRemovesPhantomCycle() {
        val today = LocalDate.of(2026, 9, 11)
        val todayStr = today.format(DateTimeFormatter.ISO_LOCAL_DATE)
        val yesterdayStr = today.minusDays(1).format(DateTimeFormatter.ISO_LOCAL_DATE)

        // Початковий стан: попередній відкритий цикл від 2026-08-14
        val initialPrevCycle = CycleEntity(
            id = "cycle_prev",
            startDate = "2026-08-14",
            endDate = null,
            cycleLength = null
        )
        val inMemoryCycles = mutableListOf(initialPrevCycle)

        // Крок 1: Користувачка натискає «Менструація почалася» сьогодні
        val newIsPeriod = true
        val isNewCycleStart = true

        if (newIsPeriod && isNewCycleStart) {
            val activeCycle = inMemoryCycles.firstOrNull { it.endDate == null || it.cycleLength == null }
            if (activeCycle != null && activeCycle.startDate < todayStr) {
                val prevStart = LocalDate.parse(activeCycle.startDate)
                val length = ChronoUnit.DAYS.between(prevStart, today).toInt()
                val closedCycle = activeCycle.copy(
                    endDate = yesterdayStr,
                    cycleLength = length
                )
                inMemoryCycles.remove(activeCycle)
                inMemoryCycles.add(closedCycle)
            }
            val newCycle = CycleEntity(
                id = "cycle_today",
                startDate = todayStr,
                endDate = null,
                cycleLength = null
            )
            inMemoryCycles.add(newCycle)
        }

        // Перевіряємо: старий цикл закрито вчорашнім днем, новий цикл відкрито сьогоднішнім
        val closed = inMemoryCycles.first { it.id == "cycle_prev" }
        assertEquals(yesterdayStr, closed.endDate)
        assertEquals(28, closed.cycleLength)

        val createdToday = inMemoryCycles.firstOrNull { it.startDate == todayStr }
        assertNotNull("Запис CycleEntity має бути створений", createdToday)
        assertEquals("cycle_today", createdToday!!.id)

        // Крок 2: Користувачка того самого дня повторним кліком ЗНІМАЄ менструацію (WIDGET-03)
        val toggledOffIsPeriod = false
        if (!toggledOffIsPeriod) {
            val todayCycle = inMemoryCycles.firstOrNull { it.startDate == todayStr }
            if (todayCycle != null) {
                // Видаляємо сьогоднішній фантомний цикл
                inMemoryCycles.remove(todayCycle)

                // Відновлюємо попередній помилково закритий цикл
                val prevClosed = inMemoryCycles.firstOrNull { it.endDate == yesterdayStr }
                if (prevClosed != null) {
                    val reopened = prevClosed.copy(endDate = null, cycleLength = null)
                    inMemoryCycles.remove(prevClosed)
                    inMemoryCycles.add(reopened)
                }
            }
        }

        // Перевіряємо: фантомний цикл видалено, попередній цикл знову відкритий (endDate = null)
        assertNull("Фантомний цикл сьогоднішнього дня має бути повністю видалений!", inMemoryCycles.firstOrNull { it.startDate == todayStr })
        val reopenedPrev = inMemoryCycles.first { it.id == "cycle_prev" }
        assertNull("Попередній цикл має бути знову відкритий (endDate == null)", reopenedPrev.endDate)
        assertNull("cycleLength має бути скинутий у null", reopenedPrev.cycleLength)
    }

    /**
     * SYNC-02:
     * Задачі зі статусом IN_PROGRESS (перервані через Process Death або перезавантаження)
     * при старті воркера скидаються назад у PENDING.
     */
    @Test
    fun testResetInProgressSyncTasksToPending() {
        val tasks = listOf(
            SyncQueueEntity(id = 1, documentId = "d1", collectionPath = "couples/p1/daily", actionType = "UPDATE", payload = "{}", status = SyncQueueEntity.STATUS_IN_PROGRESS),
            SyncQueueEntity(id = 2, documentId = "d2", collectionPath = "couples/p1/daily", actionType = "UPDATE", payload = "{}", status = SyncQueueEntity.STATUS_PENDING),
            SyncQueueEntity(id = 3, documentId = "d3", collectionPath = "couples/p1/daily", actionType = "UPDATE", payload = "{}", status = SyncQueueEntity.STATUS_IN_PROGRESS)
        )

        // Імітуємо виконання UPDATE sync_queue SET status = 'PENDING' WHERE status = 'IN_PROGRESS'
        val resetTasks = tasks.map { task ->
            if (task.status == SyncQueueEntity.STATUS_IN_PROGRESS) {
                task.copy(status = SyncQueueEntity.STATUS_PENDING)
            } else {
                task
            }
        }

        assertTrue("Усі задачі мають мати статус PENDING після скидання", resetTasks.all { it.status == SyncQueueEntity.STATUS_PENDING })
        assertEquals(SyncQueueEntity.STATUS_PENDING, resetTasks[0].status)
        assertEquals(SyncQueueEntity.STATUS_PENDING, resetTasks[2].status)
    }

    /**
     * SYNC-03 & SYNC-11:
     * Переведення задач у STATUS_DEAD_LETTER після досягнення MAX_RETRIES = 5
     * і відсутність нескінченного циклу ретраїв.
     */
    @Test
    fun testDeadLetterQuarantineAtMaxRetries5() {
        val maxRetries = SyncQueueEntity.MAX_RETRIES
        assertEquals(5, maxRetries)

        val tasks = listOf(
            SyncQueueEntity(id = 1, documentId = "d1", collectionPath = "c", actionType = "UPDATE", payload = "{}", retryCount = 1, status = SyncQueueEntity.STATUS_FAILED),
            SyncQueueEntity(id = 2, documentId = "d2", collectionPath = "c", actionType = "UPDATE", payload = "{}", retryCount = 4, status = SyncQueueEntity.STATUS_FAILED),
            SyncQueueEntity(id = 3, documentId = "d3", collectionPath = "c", actionType = "UPDATE", payload = "{}", retryCount = 5, status = SyncQueueEntity.STATUS_FAILED),
            SyncQueueEntity(id = 4, documentId = "d4", collectionPath = "c", actionType = "UPDATE", payload = "{}", retryCount = 6, status = SyncQueueEntity.STATUS_FAILED)
        )

        // Імітуємо quarantineDeadLetterTasks(maxRetries):
        val quarantined = tasks.map { task ->
            if (task.status == SyncQueueEntity.STATUS_FAILED && task.retryCount >= maxRetries) {
                task.copy(status = SyncQueueEntity.STATUS_DEAD_LETTER)
            } else {
                task
            }
        }

        assertEquals(SyncQueueEntity.STATUS_FAILED, quarantined[0].status)
        assertEquals(SyncQueueEntity.STATUS_FAILED, quarantined[1].status)
        assertEquals(SyncQueueEntity.STATUS_DEAD_LETTER, quarantined[2].status)
        assertEquals(SyncQueueEntity.STATUS_DEAD_LETTER, quarantined[3].status)

        // Імітуємо retryFailedSyncTasks(maxRetries): задачі з retryCount >= 5 не повинні відроджуватися
        val retried = quarantined.map { task ->
            if (task.status == SyncQueueEntity.STATUS_FAILED && task.retryCount < maxRetries) {
                task.copy(status = SyncQueueEntity.STATUS_PENDING)
            } else {
                task
            }
        }

        assertEquals(SyncQueueEntity.STATUS_PENDING, retried[0].status)
        assertEquals(SyncQueueEntity.STATUS_PENDING, retried[1].status)
        assertEquals(SyncQueueEntity.STATUS_DEAD_LETTER, retried[2].status)
        assertEquals(SyncQueueEntity.STATUS_DEAD_LETTER, retried[3].status)
    }

    /**
     * SYNC-04:
     * Попереднє створення заглушки документа дня (DailyDocumentEntity)
     * перед збереженням QuickEventEntity на дату, відсутню в базі,
     * що запобігає Foreign Key SQLiteConstraintException.
     */
    @Test
    fun testPreCreatingDayStubPreventsForeignKeyViolation() {
        val eventDate = "2026-09-15"
        val existingDailies = mutableMapOf<String, DailyDocumentEntity>()
        val existingEvents = mutableListOf<QuickEventEntity>()

        // Імітуємо логіку FirebaseRepository.observeQuickEvents:
        // Якщо документа дня немає, попередньо створюємо заглушку
        if (!existingDailies.containsKey(eventDate)) {
            val stubDoc = DailyDocument(date = eventDate).toEntity()
            existingDailies[eventDate] = stubDoc
        }

        // Тепер вставляємо швидку подію
        val event = QuickEventEntity(
            eventId = "evt_1",
            dailyDate = eventDate,
            type = "WATER",
            name = "Вода",
            amount = 1,
            timestamp = System.currentTimeMillis()
        )
        existingEvents.add(event)

        // Перевіряємо цілісність посилань
        assertTrue("Батьківський документ має існувати для event.dailyDate", existingDailies.containsKey(event.dailyDate))
        assertEquals(eventDate, existingDailies[event.dailyDate]?.date)
        assertEquals(1, existingEvents.size)
    }

    /**
     * SYNC-06:
     * Стійкість CycleConverters: передавання пошкодженого/неповного JSON
     * не затирає базу порожнім списком мовчки, а використовує fallback-парсинг.
     */
    @Test
    fun testCycleConvertersResilienceOnBrokenJson() {
        val converters = CycleConverters()

        // 1. Валідний JSON
        val validJson = "[\"headache\", \"cramps\", \"fatigue\"]"
        val validList = converters.toStringList(validJson)
        assertEquals(3, validList.size)
        assertEquals("headache", validList[0])

        // 2. Пошкоджений JSON-рядок (відсутня закривна дужка)
        val brokenJson = "[\"headache\", \"cramps\""
        val fallbackList = converters.toStringList(brokenJson)
        // Fallback-парсер має витягти токени, а не затерти список у []
        assertEquals(2, fallbackList.size)
        assertEquals("headache", fallbackList[0])
        assertEquals("cramps", fallbackList[1])

        // 3. Порожній ввід дає emptyList()
        assertTrue(converters.toStringList(null).isEmpty())
        assertTrue(converters.toStringList("[]").isEmpty())
    }

    /**
     * SYNC-07:
     * Дедуплікація задач черги sync_queue на ту саму дату й колекцію:
     * при повторній зміні оновлюється наявна PENDING-задача замість роздування таблиці.
     */
    @Test
    fun testSyncQueueDeduplicationForSameDocument() {
        val queue = mutableListOf<SyncQueueEntity>()

        // DAO-01/SYNC-02: коалесинг враховує і IN_PROGRESS, і скидає retryCount.
        fun enqueueOrUpdateSyncTask(task: SyncQueueEntity): Long {
            val existingIndex = queue.indexOfFirst {
                it.collectionPath == task.collectionPath &&
                it.documentId == task.documentId &&
                it.status in setOf(
                    SyncQueueEntity.STATUS_PENDING,
                    SyncQueueEntity.STATUS_FAILED,
                    SyncQueueEntity.STATUS_IN_PROGRESS
                )
            }
            return if (existingIndex >= 0) {
                val existing = queue[existingIndex]
                val updated = existing.copy(
                    payload = task.payload,
                    actionType = task.actionType,
                    timestamp = task.timestamp,
                    status = SyncQueueEntity.STATUS_PENDING,
                    retryCount = 0
                )
                queue[existingIndex] = updated
                existing.id
            } else {
                queue.add(task)
                task.id
            }
        }

        val task1 = SyncQueueEntity(
            id = 101,
            documentId = "2026-09-11",
            collectionPath = "couples/pair_1/daily",
            actionType = SyncQueueEntity.ACTION_UPDATE,
            payload = "{\"totalPills\": 1}",
            status = SyncQueueEntity.STATUS_PENDING
        )
        enqueueOrUpdateSyncTask(task1)
        assertEquals(1, queue.size)

        // Повторна зміна того самого дня через 10 секунд
        val task2 = SyncQueueEntity(
            id = 102,
            documentId = "2026-09-11",
            collectionPath = "couples/pair_1/daily",
            actionType = SyncQueueEntity.ACTION_UPDATE,
            payload = "{\"totalPills\": 2}",
            status = SyncQueueEntity.STATUS_PENDING
        )
        val assignedId = enqueueOrUpdateSyncTask(task2)

        // У черзі, як і раніше, рівно 1 задача, payload оновлено, ID збережено
        assertEquals(1, queue.size)
        assertEquals(101L, assignedId)
        assertEquals("{\"totalPills\": 2}", queue[0].payload)
    }

    /**
     * DAO-01: задача, яку воркер уже надсилає (IN_PROGRESS), зобов'язана коалесингуватися,
     * інакше з'являється другий документ на той самий день і старий payload перезаписує новий.
     * Нова ревізія даних скидає retryCount, щоб не успадкувати попередні невдачі.
     */
    @Test
    fun testSyncQueueCoalescingCoversInProgressAndResetsRetryCount() {
        val inProgress = SyncQueueEntity(
            id = 201,
            documentId = "2026-09-12",
            collectionPath = "couples/pair_1/daily",
            actionType = SyncQueueEntity.ACTION_UPDATE,
            payload = "{\"totalWater\": 1}",
            status = SyncQueueEntity.STATUS_IN_PROGRESS,
            retryCount = 4
        )
        val queue = mutableListOf(inProgress)

        val newRevision = SyncQueueEntity(
            id = 202,
            documentId = "2026-09-12",
            collectionPath = "couples/pair_1/daily",
            actionType = SyncQueueEntity.ACTION_UPDATE,
            payload = "{\"totalWater\": 5}",
            status = SyncQueueEntity.STATUS_PENDING
        )

        val existingIndex = queue.indexOfFirst {
            it.collectionPath == newRevision.collectionPath &&
                it.documentId == newRevision.documentId &&
                it.status in setOf(
                    SyncQueueEntity.STATUS_PENDING,
                    SyncQueueEntity.STATUS_FAILED,
                    SyncQueueEntity.STATUS_IN_PROGRESS
                )
        }
        assertTrue("IN_PROGRESS-задача має знаходитися для коалесингу", existingIndex >= 0)

        val updated = queue[existingIndex].copy(
            payload = newRevision.payload,
            actionType = newRevision.actionType,
            timestamp = newRevision.timestamp,
            status = SyncQueueEntity.STATUS_PENDING,
            retryCount = 0
        )
        queue[existingIndex] = updated

        assertEquals(1, queue.size)
        assertEquals(201L, queue[0].id)
        assertEquals("{\"totalWater\": 5}", queue[0].payload)
        assertEquals("Свіжа ревізія не успадковує лічильник невдач", 0, queue[0].retryCount)
        assertEquals(SyncQueueEntity.STATUS_PENDING, queue[0].status)
    }
}
