package com.bileneret.cycletracker.services

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.bileneret.cycletracker.data.SharingPolicy
import com.bileneret.cycletracker.data.UserAccount
import com.bileneret.cycletracker.data.UserRole
import com.bileneret.cycletracker.data.local.CycleDatabase
import com.bileneret.cycletracker.data.SessionManager
import com.bileneret.cycletracker.data.local.toDailyDocument
import kotlinx.coroutines.flow.first
import org.json.JSONObject
import java.time.Duration
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit
import java.util.concurrent.TimeUnit

/**
 * Фоновий воркер для перевірки фаз циклу й відправлення локального нагадування
 * за 24 години (1 день) до розрахункового старту нового циклу.
 *
 * @deprecated Замінено на точний AlarmManager: [CycleReminderScheduler] і [CycleReminderReceiver].
 */
@Deprecated("Replaced by CycleReminderScheduler and CycleReminderReceiver with exact AlarmManager")
class CycleReminderWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    companion object {
        private const val TAG = "CycleReminderWorker"
        private const val PERIODIC_WORK_NAME = "cycle_reminder_daily_worker"

        /**
         * Планує періодичну перевірку раз на добу о 09:00 ранку з політикою KEEP.
         */
        fun scheduleDailyReminder(context: Context) {
            val zoneId = ZoneId.systemDefault()
            val now = ZonedDateTime.now(zoneId)
            var targetTime = now.withHour(9).withMinute(0).withSecond(0).withNano(0)
            if (now >= targetTime) {
                targetTime = targetTime.plusDays(1)
            }
            val initialDelayMinutes = Duration.between(now, targetTime).toMinutes().coerceAtLeast(0)

            val periodicRequest = PeriodicWorkRequestBuilder<CycleReminderWorker>(
                24, TimeUnit.HOURS,
                1, TimeUnit.HOURS
            )
                .setInitialDelay(initialDelayMinutes, TimeUnit.MINUTES)
                .build()

            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                PERIODIC_WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                periodicRequest
            )
            Log.d(TAG, "CycleReminderWorker scheduled with initial delay of $initialDelayMinutes minutes (target: 09:00 in $zoneId)")
        }
    }

    override suspend fun doWork(): Result {
        return try {
            // B6-02/B6-27: застаріла робота не повинна жити після виходу з акаунта
            // або на пристрої партнера — скасовуємо себе й виходимо без сповіщень.
            if (NotificationService.shouldSuppressLocalReminders(applicationContext)) {
                Log.d(TAG, "Reminders suppressed: cancel legacy periodic work")
                WorkManager.getInstance(applicationContext).cancelUniqueWork(PERIODIC_WORK_NAME)
                return Result.success()
            }

            val database = CycleDatabase.getDatabase(applicationContext)
            val dao = database.cycleDao()

            // 1. Дістаємо історію днів із локальної БД Room
            val allDailies = dao.getAllDailies().first().map { it.toDailyDocument() }

            // 2. Дістаємо локальний профіль користувачки
            val userAccount = getLocalUserProfile(applicationContext)

            // 3. Прогонимо через PhasePredictor (з підтримкою холодного старту з профілю)
            val predictor = PhasePredictor()
            val today = LocalDate.now(ZoneId.systemDefault())
            val prediction = predictor.analyze(allDailies, userAccount, today)

            if (prediction != null) {
                if (prediction.isPcosMode) {
                    Log.d(TAG, "Увімкнено режим СПКЯ / нерегулярного ритму: стандартні алерти наближення циклу вимкнено.")
                } else {
                    val daysUntilNext = ChronoUnit.DAYS.between(today, prediction.predictedNextCycleStartDate)
                    Log.d(TAG, "Прогноз розраховано. Днів до наступного циклу: $daysUntilNext")

                    // Якщо до розрахункової дати наступної менструації залишилося рівно 24 години (1 день)
                    if (daysUntilNext == 1L) {
                        if (!NotificationService.hasNotificationPermission(applicationContext)) {
                            Log.w(TAG, "Notification permission not granted. Skipping reminder.")
                            return Result.success()
                        }
                        NotificationService.showCycleReminderNotification(applicationContext)
                        Log.d(TAG, "Сповіщення про швидкий початок циклу надіслано.")
                    }
                }
            } else {
                Log.d(TAG, "Немає даних для побудови прогнозу (профіль не заповнено).")
            }

            Result.success()
        } catch (e: Exception) {
            Log.e(TAG, "Помилка виконання CycleReminderWorker: ${e.message}", e)
            Result.retry()
        }
    }

    private suspend fun getLocalUserProfile(context: Context): UserAccount? {
        val sessionManager = SessionManager(context)
        val activeUid = sessionManager.getActiveUserId()

        if (activeUid.isBlank()) {
            Log.d(TAG, "Активного користувача не знайдено (сесія відсутня).")
            return null
        }

        if (sessionManager.isGhostMode()) {
            val ghost = sessionManager.getGhostProfile()
            if (ghost != null) return ghost
        }

        val sp = runCatching {
            com.bileneret.cycletracker.data.security.createEncryptedPrefs(context, com.bileneret.cycletracker.data.PREFS_PERSISTENT_USERS)
        }.getOrElse {
            context.getSharedPreferences("cycle_tracker_persistent_users", Context.MODE_PRIVATE)
        }
        val userJson = sp.getString("user_$activeUid", null)
        if (userJson != null) {
            val user = deserializeUserAccount(userJson)
            if (user != null) return user
        }
        return null
    }

    private fun deserializeUserAccount(jsonStr: String): UserAccount? {
        return try {
            val obj = JSONObject(jsonStr)
            val customSympList = mutableListOf<String>()
            val sympArr = obj.optJSONArray("customSymptoms")
            if (sympArr != null) {
                for (i in 0 until sympArr.length()) customSympList.add(sympArr.getString(i))
            }
            val customEventsList = mutableListOf<String>()
            val evArr = obj.optJSONArray("customQuickEvents")
            if (evArr != null) {
                for (i in 0 until evArr.length()) customEventsList.add(evArr.getString(i))
            }

            val pObj = obj.optJSONObject("sharingPolicy")
            val policy = if (pObj != null) {
                SharingPolicy(
                    sharePhase = pObj.optBoolean("sharePhase", true),
                    shareEnergy = pObj.optBoolean("shareEnergy", true),
                    sharePain = pObj.optBoolean("sharePain", true),
                    sharePills = pObj.optBoolean("sharePills", true),
                    shareSymptoms = pObj.optBoolean("shareSymptoms", false),
                    shareNotes = pObj.optBoolean("shareNotes", false),
                    emergencyMuteUntil = pObj.optLong("emergencyMuteUntil", 0L)
                )
            } else {
                SharingPolicy()
            }

            UserAccount(
                uid = obj.optString("uid"),
                email = obj.optString("email"),
                role = obj.optString("role", UserRole.GIRL.name),
                firstName = obj.optString("firstName"),
                lastName = obj.optString("lastName"),
                age = obj.optInt("age"),
                birthDate = obj.optString("birthDate").ifBlank { null },
                avatarUri = obj.optString("avatarUri"),
                inviteCode = obj.optString("inviteCode").ifBlank { null },
                pairId = obj.optString("pairId").ifBlank { null },
                partnerUid = obj.optString("partnerUid").ifBlank { null },
                isOnboardingCompleted = obj.optBoolean("isOnboardingCompleted", true),
                sharingPolicy = policy,
                customSymptoms = customSympList,
                customQuickEvents = customEventsList,
                lastPeriodDate = obj.optString("lastPeriodDate", ""),
                averageCycleLength = obj.optInt("averageCycleLength", 28),
                averagePeriodLength = obj.optInt("averagePeriodLength", 5),
                isPcosMode = obj.optBoolean("isPcosMode", false),
                isContraceptiveMode = obj.optBoolean("isContraceptiveMode", false),
                updatedAt = obj.optLong("updatedAt", System.currentTimeMillis())
            )
        } catch (e: Exception) {
            null
        }
    }
}
