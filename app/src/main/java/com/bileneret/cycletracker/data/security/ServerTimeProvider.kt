package com.bileneret.cycletracker.data.security

import android.os.SystemClock
import android.util.Log
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout
import java.util.concurrent.atomic.AtomicLong

/**
 * Провайдер серверного часу з корекцією clock skew.
 * Під час першого виклику calibrate() синхронізується з Firestore server timestamp.
 * Наступні виклики currentServerTimeMillis() повертають скоригований час
 * на основі кешованого offset і монотонного годинника пристрою.
 *
 * MUTE-01:
 * - калібрування не виконується без авторизованого cloud-користувача та в Ghost-режимі;
 * - неправдоподібний серверний timestamp відхиляється;
 * - результат калібрування живе обмежений час (TTL), після чого потрібне перекалібрування;
 * - база часу — [SystemClock.elapsedRealtime], тому переведення системного годинника
 *   після калібрування не зсуває оцінку серверного часу.
 *
 * @param isGhostModeProvider джерело ознаки Ghost-режиму (local-first).
 */
class ServerTimeProvider(
    initialOffsetMs: Long = 0L,
    private val isGhostModeProvider: () -> Boolean = { false }
) {

    // Offset = serverTime - localTime (може бути від'ємним)
    private val serverOffsetMs = AtomicLong(initialOffsetMs)

    /** Локальний годинник мінус монотонний годинник у момент калібрування. */
    private val wallClockAnchorMs = AtomicLong(0L)

    /** Момент останнього успішного калібрування за монотонним годинником. */
    private val lastCalibrationElapsedRealtimeMs = AtomicLong(-1L)

    @Volatile
    private var isCalibrated = false

    /**
     * true, якщо offset отримано від сервера (або задано явно) і він ще не застарів.
     * Після [CALIBRATION_TTL_MS] потрібне повторне калібрування.
     */
    val isServerTimeCalibrated: Boolean
        get() {
            if (!isCalibrated) return false
            val last = lastCalibrationElapsedRealtimeMs.get()
            if (last < 0L) return true
            return elapsedRealtime() - last <= CALIBRATION_TTL_MS
        }

    /**
     * Калібрування серверного часу через Firestore FieldValue.serverTimestamp().
     * Викликати під час запуску репозиторію / після відновлення з'єднання.
     * У Ghost-режимі та без авторизації — no-op: мережеві метадані не надсилаються.
     */
    suspend fun calibrate(firestore: FirebaseFirestore) {
        // MUTE-01: в offline-режимі та без cloud-сесії калібрування заборонене.
        if (isGhostModeProvider()) {
            Log.d(TAG, "Calibration skipped: Ghost mode")
            return
        }
        val uid = runCatching { FirebaseAuth.getInstance().currentUser?.uid }.getOrNull()
        if (uid.isNullOrBlank()) {
            Log.d(TAG, "Calibration skipped: no authenticated user")
            return
        }

        try {
            // Правила Firestore дозволяють лише probe_<auth.uid> (без випадкових id).
            val probeId = "probe_$uid"
            withTimeout(CALIBRATION_TIMEOUT_MS) {
                val tempDoc = firestore.collection("_time_calibration").document(probeId)
                tempDoc.set(mapOf("ts" to com.google.firebase.firestore.FieldValue.serverTimestamp()))
                    .await()
                val snapshot = tempDoc.get().await()
                val serverTimestamp = snapshot.getTimestamp("ts")?.toDate()?.time
                if (serverTimestamp != null && serverTimestamp >= MIN_PLAUSIBLE_EPOCH_MS) {
                    val localNow = System.currentTimeMillis()
                    wallClockAnchorMs.set(localNow - elapsedRealtime())
                    serverOffsetMs.set(serverTimestamp - localNow)
                    lastCalibrationElapsedRealtimeMs.set(elapsedRealtime())
                    isCalibrated = true
                    Log.d(TAG, "Calibrated: offset = ${serverOffsetMs.get()}ms")
                } else {
                    Log.w(TAG, "Calibration rejected: implausible server timestamp $serverTimestamp")
                }
                runCatching { tempDoc.delete().await() }
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            // Fail-safe: у разі помилки залишається попередній offset (0 за замовчуванням).
            Log.w(TAG, "Calibration failed, using local time: ${e.message}")
        }
    }

    /**
     * Повертає поточний час з урахуванням скоригованого offset.
     *
     * Якщо калібрування було успішним, час обчислюється як `anchor + elapsedRealtime + offset`,
     * тому подальше переведення системного годинника не обходить Emergency Mute.
     * За відсутності калібрування повертається локальний час (fail-open лише для UI,
     * критичні перевірки зобов'язані додатково дивитися на [isServerTimeCalibrated]).
     */
    fun currentServerTimeMillis(): Long {
        val offset = serverOffsetMs.get()
        val anchor = wallClockAnchorMs.get()
        val base = if (isCalibrated && anchor != 0L) anchor + elapsedRealtime() else System.currentTimeMillis()
        return base + offset
    }

    fun setServerOffsetMs(offset: Long) {
        serverOffsetMs.set(offset)
        wallClockAnchorMs.set(System.currentTimeMillis() - elapsedRealtime())
        lastCalibrationElapsedRealtimeMs.set(elapsedRealtime())
        isCalibrated = true
    }

    private fun elapsedRealtime(): Long = SystemClock.elapsedRealtime()

    companion object {
        private const val TAG = "ServerTimeProvider"

        /** Калібрування вважається свіжим 30 хвилин, після чого потрібне перекалібрування. */
        const val CALIBRATION_TTL_MS = 30 * 60 * 1000L

        /** Таймаут мережевого калібрування: offline-запит не повинен зависати. */
        private const val CALIBRATION_TIMEOUT_MS = 5_000L

        /** Неправдоподібно старий timestamp сервера (раніше листопада 2023) відхиляється. */
        const val MIN_PLAUSIBLE_EPOCH_MS = 1_700_000_000_000L
    }
}
