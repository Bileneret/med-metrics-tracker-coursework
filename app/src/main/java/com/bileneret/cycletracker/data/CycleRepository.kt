package com.bileneret.cycletracker.data

import com.bileneret.cycletracker.data.local.CycleDao
import com.bileneret.cycletracker.data.local.CycleEntity
import com.bileneret.cycletracker.data.local.SyncQueueEntity
import com.bileneret.cycletracker.data.local.toDailyDocument
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/**
 * Репозиторій для операцій імпорту, злиття, експорту й реактивного спостереження даних циклу.
 * Усі важкі дискові та парсинг-операції виконуються строго на Dispatchers.IO.
 */
class CycleRepository(
    private val cycleDao: CycleDao,
    private val context: android.content.Context? = null
) {

    /**
     * Реактивне спостереження за всіма локальними циклами Room.
     */
    fun observeCycles(): Flow<List<CycleEntity>> = cycleDao.getAllCycles()

    /**
     * Реактивне спостереження за всіма добовими документами Room.
     */
    fun observeDailyDocuments(): Flow<List<DailyDocument>> = cycleDao.getAllDailies().map { entities ->
        entities.map { it.toDailyDocument() }
    }

    /**
     * Реактивне спостереження за добовими документами Room з дати cutoffDate (оптимізоване часове вікно).
     */
    fun observeDailyDocumentsAfter(cutoffDate: String): Flow<List<DailyDocument>> =
        cycleDao.getDailiesAfter(cutoffDate).map { entities ->
            entities.map { it.toDailyDocument() }
        }

    /**
     * Політика приватності активного користувача для формування shared-payload.
     * null означає «не можна ставити задачі в хмару» (Ghost-режим, немає профілю, Emergency Mute).
     */
    private fun resolveCloudPolicy(): SharingPolicy? {
        val ctx = context ?: return null
        val session = runCatching { SessionManager(ctx.applicationContext) }.getOrNull() ?: return null
        if (session.isGhostMode()) return null
        // Політику не вгадуємо: без профілю задачі в хмару не ставимо (POLICY-01, fail-closed).
        val policy = session.getActiveUserAccount()?.sharingPolicy ?: return null
        // Серверного часу тут немає: вважаємо mute активним з допуском clock skew (fail-closed).
        val conservativeNow = System.currentTimeMillis() - SharingPolicy.CLOCK_SKEW_TOLERANCE_MS
        if (policy.isEmergencyMuteActive(currentServerTimeMillis = conservativeNow)) return null
        return policy
    }
}
