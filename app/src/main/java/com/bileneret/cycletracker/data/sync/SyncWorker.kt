package com.bileneret.cycletracker.data.sync

import android.content.Context
import android.util.Log
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.bileneret.cycletracker.data.SessionManager
import com.bileneret.cycletracker.data.local.CycleDatabase
import com.bileneret.cycletracker.data.local.SyncQueueEntity
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.tasks.await
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * Фоновий воркер безконфліктної синхронізації локальної черги змін (SyncQueueEntity) з Firestore.
 */
class SyncWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    companion object {
        private const val TAG = "SyncWorker"
        private const val UNIQUE_WORK_NAME = "cycle_tracker_offline_sync"

        /** Позначка mute старша за добу гарантовано неактивна (TTL режиму тиші — години). */
        private const val STALE_MUTE_MS = 24 * 60 * 60 * 1000L

        /**
         * Запуск або постановка воркера синхронізації в чергу за наявності мережевого підключення.
         */
        fun enqueue(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()

            val syncRequest = OneTimeWorkRequestBuilder<SyncWorker>()
                .setConstraints(constraints)
                .setBackoffCriteria(
                    BackoffPolicy.EXPONENTIAL,
                    10,
                    TimeUnit.SECONDS
                )
                .build()

            WorkManager.getInstance(context).enqueueUniqueWork(
                UNIQUE_WORK_NAME,
                ExistingWorkPolicy.APPEND_OR_REPLACE,
                syncRequest
            )
        }
    }

    override suspend fun doWork(): Result {
        val sessionManager = SessionManager(applicationContext)
        if (sessionManager.isGhostMode()) {
            Log.d(TAG, "Ghost mode active. Suppressing background sync.")
            return Result.success()
        }

        val database = CycleDatabase.getDatabase(applicationContext)
        val dao = database.cycleDao()

        // SYNC-02: скидання завислих IN_PROGRESS задач перед стартом
        dao.resetInProgressSyncTasks()

        val firestore = try {
            FirebaseFirestore.getInstance()
        } catch (e: Exception) {
            Log.e(TAG, "Firestore instance not available: ${e.message}")
            return Result.retry()
        }

        // ZK-02: захист у глибину — навіть уже наявні в черзі payload'и не надсилаються за mute.
        val policy = sessionManager.getActiveUserAccount()?.sharingPolicy
        if (policy != null && isEmergencyMuteActive(policy, firestore)) {
            Log.d(TAG, "Emergency mute active. Suppressing background sync.")
            return Result.success()
        }

        var hasRevivedOldTasks = false
        var hasTransientFailure = false

        while (true) {
            val pendingTasks = dao.getPendingSyncTasks()
            if (pendingTasks.isEmpty()) {
                if (!hasRevivedOldTasks) {
                    hasRevivedOldTasks = true
                    // SYNC-01: свіжі FAILED теж мають потрапити в обробку під час retry-запуску,
                    // інакше після короткого збою мережі дані не синхронізуються ніколи.
                    val revivedCount = dao.retryFailedSyncTasks()
                    if (revivedCount > 0) {
                        Log.i(TAG, "Revived $revivedCount failed sync tasks, retrying...")
                        continue
                    }
                }
                break
            }

            for (task in pendingTasks) {
                try {
                    // Позначаємо задачу як виконувану
                    dao.updateSyncStatus(task.id, SyncQueueEntity.STATUS_IN_PROGRESS)

                    val cleanPath = task.collectionPath.trim().removePrefix("/").removeSuffix("/")
                    val docRef = firestore.document("$cleanPath/${task.documentId}")

                    when (task.actionType) {
                        SyncQueueEntity.ACTION_DELETE -> {
                            docRef.delete().await()
                        }

                        SyncQueueEntity.ACTION_INSERT,
                        SyncQueueEntity.ACTION_UPDATE -> {
                            val payloadMap = jsonToMap(task.payload)

                            // Точкове оновлення полів через update(mapOf(...)), щоб не затирати дані партнера.
                            // Якщо документа у Firestore ще немає (NOT_FOUND), робимо set().
                            try {
                                docRef.update(payloadMap).await()
                            } catch (e: Exception) {
                                val isNotFound = (e is FirebaseFirestoreException && e.code == FirebaseFirestoreException.Code.NOT_FOUND) ||
                                        (e.message?.contains("NOT_FOUND", ignoreCase = true) == true) ||
                                        (e.message?.contains("No document to update", ignoreCase = true) == true)

                                if (isNotFound) {
                                    docRef.set(payloadMap).await()
                                } else {
                                    throw e
                                }
                            }
                        }
                    }

                    // A4 (CAS): видаляємо задачу лише якщо її не замінила свіжіша ревізія.
                    // Якщо за час відправлення користувачка зберегла нові дані, рядок уже
                    // PENDING з новим timestamp — його не можна видаляти, він піде наступною ітерацією.
                    val removed = dao.deleteSyncTaskIfUnchanged(task.id, task.timestamp)
                    if (removed == 0) {
                        Log.d(TAG, "Task ${task.id} (${task.actionType} for ${task.documentId}) was superseded by a newer revision; keeping it queued")
                    } else {
                        Log.d(TAG, "Task ${task.id} (${task.actionType} for ${task.documentId}) synced successfully")
                    }
                } catch (e: Exception) {
                    if (e is kotlinx.coroutines.CancellationException) throw e
                    Log.w(TAG, "Failed to sync task ${task.id}: ${e.message}")

                    val isFatal = (e is FirebaseFirestoreException && (
                        e.code == FirebaseFirestoreException.Code.PERMISSION_DENIED ||
                        e.code == FirebaseFirestoreException.Code.INVALID_ARGUMENT ||
                        e.code == FirebaseFirestoreException.Code.ALREADY_EXISTS ||
                        e.code == FirebaseFirestoreException.Code.FAILED_PRECONDITION
                    )) || e is org.json.JSONException

                    // SYNC-03 / SYNC-12: за фатальної помилки або вичерпання ліміту — переводимо в DEAD_LETTER з інкрементом retryCount
                    if (isFatal || task.retryCount + 1 >= SyncQueueEntity.MAX_RETRIES) {
                        // A4 (CAS): не караємо свіжішу правку, що прийшла під час відправлення.
                        val updated = dao.incrementRetryIfUnchanged(
                            task.id,
                            task.timestamp,
                            SyncQueueEntity.STATUS_DEAD_LETTER
                        )
                        if (updated == 0) {
                            Log.w(TAG, "Task ${task.id} was superseded during send; skipping DEAD_LETTER for the fresh revision.")
                        } else {
                            Log.e(TAG, "Task ${task.id} quarantined as DEAD_LETTER (fatal=$isFatal, retryCount=${task.retryCount + 1}).")
                        }
                        // Продовжуємо обробку наступних задач у черзі (ліквідація Head-of-Line Blocking)
                        continue
                    } else {
                        // SYNC-09: встановлюємо STATUS_FAILED для подальшого revival через 1 годину
                        val updated = dao.incrementRetryIfUnchanged(
                            task.id,
                            task.timestamp,
                            SyncQueueEntity.STATUS_FAILED
                        )
                        if (updated == 0) {
                            // Свіжа ревізія не вважається фейлом цього відправлення — цикл не перериваємо.
                            Log.w(TAG, "Task ${task.id} was superseded during send; fresh revision stays queued.")
                            continue
                        }
                        hasTransientFailure = true
                        // Перериваємо поточний прохід чергою для застосування Exponential Backoff
                        break
                    }
                }
            }

            if (hasTransientFailure) {
                return Result.retry()
            }
        }

        return Result.success()
    }

    /**
     * ZK-02: чи активний Emergency Mute. Якщо mute ніколи не вмикався — мережу не смикаємо.
     * За неможливості підтвердити серверний час трактуємо mute консервативно
     * (fail-closed для приватності): усе, що спливає не раніше за «зараз − допуск», вважається активним.
     */
    private suspend fun isEmergencyMuteActive(
        policy: com.bileneret.cycletracker.data.SharingPolicy,
        firestore: FirebaseFirestore
    ): Boolean {
        if (policy.emergencyMuteUntil <= 0L) return false
        // Mute живе годинами: якщо позначка старша за добу, калібрування заради неї не виконуємо.
        if (policy.emergencyMuteUntil < System.currentTimeMillis() - STALE_MUTE_MS) return false
        val provider = com.bileneret.cycletracker.data.security.ServerTimeProvider()
        provider.calibrate(firestore)
        return if (provider.isServerTimeCalibrated) {
            policy.isEmergencyMuteActive(provider.currentServerTimeMillis())
        } else {
            policy.emergencyMuteUntil >
                System.currentTimeMillis() - com.bileneret.cycletracker.data.SharingPolicy.CLOCK_SKEW_TOLERANCE_MS
        }
    }

    private fun jsonToMap(jsonStr: String): Map<String, Any?> {        val json = JSONObject(jsonStr)
        val map = mutableMapOf<String, Any?>()
        val keys = json.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            val value = json.get(key)
            map[key] = parseJsonValue(value)
        }
        return map
    }

    private fun parseJsonValue(json: Any): Any? {
        return when (json) {
            JSONObject.NULL -> null
            is JSONObject -> {
                val map = mutableMapOf<String, Any?>()
                val keys = json.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    map[key] = parseJsonValue(json.get(key))
                }
                map
            }
            is JSONArray -> {
                val list = mutableListOf<Any?>()
                for (i in 0 until json.length()) {
                    list.add(parseJsonValue(json.get(i)))
                }
                list
            }
            else -> json
        }
    }
}
