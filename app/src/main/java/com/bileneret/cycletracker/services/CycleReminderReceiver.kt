package com.bileneret.cycletracker.services

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.bileneret.cycletracker.data.AppCoroutineScope
import com.bileneret.cycletracker.data.SessionManager
import com.bileneret.cycletracker.data.SettingsManager
import com.bileneret.cycletracker.data.SharingPolicy
import com.bileneret.cycletracker.data.UserAccount
import com.bileneret.cycletracker.data.UserRole
import com.bileneret.cycletracker.data.isCocPillTaken
import com.bileneret.cycletracker.data.local.CycleDatabase
import com.bileneret.cycletracker.data.local.toDailyDocument
import com.bileneret.cycletracker.domain.contraception.CocRegimen
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit

class CycleReminderReceiver : BroadcastReceiver() {

    companion object {
        private const val TAG = "CycleReminderReceiver"

        /** Цільове вікно безпеки приймання КОК, години. */
        private const val SAFE_WINDOW_HOURS = 12L

        /** Значення за замовчуванням, якщо час приймання в налаштуваннях пошкоджено. */
        private val DEFAULT_COC_TIME: LocalTime = LocalTime.of(
            CocPillReminderScheduler.DEFAULT_HOUR,
            CocPillReminderScheduler.DEFAULT_MINUTE
        )

        /**
         * D2: максимальний час, на який broadcast утримується відкритим після перепланування.
         * Обидва планувальники запускають власні корутини на `AppCoroutineScope` і не повертають
         * `Job`, тому без їхнього suspend-API точне очікування неможливе; обмежене вікно
         * покриває читання DataStore і виклики AlarmManager, а також страхує від ANR.
         */
        private const val RESCHEDULE_SETTLE_TIMEOUT_MS = 4_000L

        /**
         * D2: очікуваний час завершення перепланування обох планувальників.
         * Саме до його спливу receiver тримає `pendingResult` невиконаним.
         * Із запасом покриває холодну ініціалізацію WorkManager (скасування legacy-воркерів
         * усередині `CycleReminderScheduler`) і читання DataStore.
         */
        private const val RESCHEDULE_SETTLE_MS = 3_000L
    }

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action
        Log.d(TAG, "onReceive action: $action")

        val appContext = context.applicationContext
        val pendingResult = goAsync()

        AppCoroutineScope.launch {
            var suppress = false
            try {
                // B6-02/B6-26: після виходу з акаунта або для ролі партнера
                // медичні нагадування не показуємо й знімаємо всі будильники.
                suppress = NotificationService.shouldSuppressLocalReminders(appContext)
                if (suppress) {
                    Log.d(TAG, "Reminders suppressed: no authorized female session")
                    cancelAllReminders(appContext)
                    return@launch
                }

                when (action) {
                    CycleReminderScheduler.ACTION_CYCLE_REMINDER -> {
                        checkAndNotifyCycleReminder(appContext)
                    }
                    CocPillReminderScheduler.ACTION_COC_REMINDER -> {
                        checkAndNotifyCocReminder(appContext)
                    }
                    CocPillReminderScheduler.ACTION_COC_FOLLOWUP_REMINDER -> {
                        checkAndNotifyCocFollowUp(appContext, intent)
                    }
                    Intent.ACTION_BOOT_COMPLETED,
                    Intent.ACTION_TIMEZONE_CHANGED,
                    Intent.ACTION_TIME_CHANGED,
                    Intent.ACTION_MY_PACKAGE_REPLACED -> {
                        Log.d(TAG, "System event received ($action), rescheduling reminders")
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "Error in CycleReminderReceiver: ${e.message}", e)
            } finally {
                if (suppress) {
                    pendingResult.finish()
                } else {
                    // D2: переплануємо ОБИДВА медичні нагадування й лише після завершення
                    // обох задач віддаємо pendingResult — інакше система може вбити процес
                    // між finish() і встановленням другого будильника (КОК/цикл).
                    try {
                        rescheduleRemindersAndAwait(appContext)
                    } finally {
                        pendingResult.finish()
                    }
                }
            }
        }
    }

    /**
     * D2: перепланування обох медичних нагадувань з утриманням broadcast'у.
     *
     * `pendingResult` планувальникам НЕ передається: кожен із них завершив би broadcast
     * у своєму `finally`, тобто перший за часом знову «відпускав» би процес до
     * завершення другого перепланування.
     */
    private suspend fun rescheduleRemindersAndAwait(appContext: Context) {
        CycleReminderScheduler.scheduleDailyReminder(
            context = appContext,
            pendingResult = null
        )
        CocPillReminderScheduler.scheduleDailyCocReminder(
            context = appContext,
            pendingResult = null
        )

        // Планувальники не надають suspend-API (їхні файли заморожені), тому
        // дочікуємося обмеженого вікна, свідомо більшого за їхнє читання налаштувань
        // і постановку будильників.
        withTimeoutOrNull(RESCHEDULE_SETTLE_TIMEOUT_MS) {
            delay(RESCHEDULE_SETTLE_MS)
        }
    }

    /** Знімає всі медичні будильники (цикл, КОК, БТТ). */
    private fun cancelAllReminders(appContext: Context) {
        CycleReminderScheduler.cancelDailyReminder(appContext)
        CocPillReminderScheduler.cancelAllCocReminders(appContext)
        BbtReminderScheduler.cancelReminder(appContext)
    }

    private suspend fun checkAndNotifyCycleReminder(appContext: Context) {
        val userAccount = getLocalUserProfile(appContext)
        if (userAccount == null) {
            Log.d(TAG, "No authorized user profile: cycle reminder skipped")
            return
        }

        val database = CycleDatabase.getDatabase(appContext)
        val dao = database.cycleDao()

        val allDailies = dao.getAllDailies().first().map { it.toDailyDocument() }

        val predictor = PhasePredictor()
        val today = LocalDate.now(ZoneId.systemDefault())
        val prediction = predictor.analyze(allDailies, userAccount, today)

        if (prediction == null) {
            Log.d(TAG, "No data for cycle prediction.")
            return
        }
        if (prediction.isPcosMode) {
            Log.d(TAG, "PCOS mode enabled: cycle alert suppressed.")
            return
        }

        val nextStart = prediction.predictedNextCycleStartDate
        val daysUntilNext = ChronoUnit.DAYS.between(today, nextStart)
        Log.d(TAG, "Prediction evaluated. Days until next cycle: $daysUntilNext")

        if (daysUntilNext in 0L..1L) {
            if (!NotificationService.hasNotificationPermission(appContext)) {
                Log.w(TAG, "POST_NOTIFICATIONS permission not granted. Skipping reminder.")
                return
            }
            NotificationService.showCycleReminderNotification(appContext)
            Log.d(TAG, "Cycle reminder notification sent.")
        }
    }

    private suspend fun checkAndNotifyCocReminder(appContext: Context) {
        val settingsManager = SettingsManager(appContext)
        if (!settingsManager.isContraceptiveMode.first()) return

        val regimen = settingsManager.cocRegimen.first()
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)
        val packStart = resolvePackStart(settingsManager)

        // B6-17: без дати старту упаковки або за дати в майбутньому «День 0» не показуємо.
        if (packStart == null || packStart.isAfter(today)) {
            Log.w(TAG, "COC pack start is unknown or in the future: reminder skipped")
            return
        }

        val currentDayInPack = dayInPack(packStart, regimen, today)
        // B6-16: у дні перерви (21/0) і плацебо (21+7, 24+4) не вимагаємо гормональну таблетку.
        if (isNonHormonalDay(currentDayInPack, regimen)) {
            Log.d(TAG, "COC day $currentDayInPack is a break/placebo day: reminder skipped")
            return
        }

        val todayDoc = CycleDatabase.getDatabase(appContext).cycleDao()
            .getDailyByDateSync(today.toString())
            ?.toDailyDocument()

        // B6-05: приймання КОК перевіряємо строго за маркером DailyDocument.isCocPillTaken,
        // інакше ранковий ібупрофен пригнічував би вечірнє нагадування.
        if (todayDoc?.isCocPillTaken == true) {
            Log.d(TAG, "COC pill already taken today")
            return
        }

        val scheduledTime = parseCocTime(settingsManager.cocPillTime.first())
        val scheduledAt = LocalDateTime.of(today, scheduledTime)
        val delayHours = Duration.between(scheduledAt, LocalDateTime.now(zone)).toHours().coerceAtLeast(0L)

        val body = if (delayHours >= 1L) {
            "Час прийняти таблетку КОК (День $currentDayInPack упаковки). Запізнення $delayHours год — прийміть якнайшвидше"
        } else {
            "Час прийняти таблетку КОК (День $currentDayInPack упаковки)"
        }

        NotificationService.showCocReminderNotification(
            context = appContext,
            title = "Приймання КОК",
            body = body,
            notificationId = NotificationService.NOTIFICATION_ID_COC_REMINDER
        )
        // B6-08: передаємо цільову дату й реальний час приймання, а не евристику за годиною.
        CocPillReminderScheduler.scheduleFollowUpReminder(
            context = appContext,
            targetDate = today,
            scheduledDateTime = scheduledAt
        )
    }

    private suspend fun checkAndNotifyCocFollowUp(appContext: Context, intent: Intent) {
        val settingsManager = SettingsManager(appContext)
        if (!settingsManager.isContraceptiveMode.first()) return

        val regimen = settingsManager.cocRegimen.first()
        val zone = ZoneId.systemDefault()
        val now = LocalDateTime.now(zone)
        val today = now.toLocalDate()
        val scheduledTime = parseCocTime(settingsManager.cocPillTime.first())

        // B6-08: цільова таблетка й запланований час приймання беруться з extras,
        // а за їх відсутності (старий будильник) — визначаються за реальним часом приймання.
        val targetDate = intent.getStringExtra(CocPillReminderScheduler.EXTRA_COC_TARGET_DATE)
            ?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
            ?: if (now.toLocalTime().isBefore(scheduledTime)) today.minusDays(1) else today

        val scheduledAt = intent.getLongExtra(CocPillReminderScheduler.EXTRA_COC_SCHEDULED_AT_MS, 0L)
            .takeIf { it > 0L }
            ?.let { Instant.ofEpochMilli(it).atZone(zone).toLocalDateTime() }
            ?: LocalDateTime.of(targetDate, scheduledTime)

        val packStart = resolvePackStart(settingsManager)
        if (packStart == null || packStart.isAfter(targetDate)) {
            Log.w(TAG, "COC pack start is unknown or in the future: follow-up skipped")
            return
        }

        val currentDayInPack = dayInPack(packStart, regimen, targetDate)
        // B6-16: не лякаємо «критичним пропуском» у дні перерви й плацебо.
        if (isNonHormonalDay(currentDayInPack, regimen)) {
            Log.d(TAG, "COC follow-up day $currentDayInPack is a break/placebo day: notification skipped")
            return
        }

        val targetDoc = CycleDatabase.getDatabase(appContext).cycleDao()
            .getDailyByDateSync(targetDate.toString())
            ?.toDailyDocument()

        if (targetDoc?.isCocPillTaken == true) {
            Log.d(TAG, "COC pill for $targetDate already taken")
            return
        }

        val delayHours = Duration.between(scheduledAt, now).toHours().coerceAtLeast(0L)
        val body = if (delayHours < SAFE_WINDOW_HOURS) {
            val hoursLeft = (SAFE_WINDOW_HOURS - delayHours).coerceAtLeast(0L)
            "Ви не відмітили таблетку за $targetDate. До закриття безпечного 12-годинного вікна залишилося $hoursLeft год"
        } else {
            "12-годинне вікно приймання таблетки за $targetDate закрито. Прийміть пропущену таблетку й використовуйте бар'єрну контрацепцію 7 днів"
        }

        NotificationService.showCocReminderNotification(
            context = appContext,
            title = "Нагадування про приймання КОК",
            body = body,
            notificationId = NotificationService.NOTIFICATION_ID_COC_FOLLOWUP
        )
    }

    /**
     * Дата старту поточної упаковки. `null`, якщо налаштування відсутнє або пошкоджене (B6-17).
     */
    private suspend fun resolvePackStart(settingsManager: SettingsManager): LocalDate? {
        val raw = settingsManager.packStartDate.first() ?: return null
        return PhasePredictor().parseDate(raw)
    }

    /** День упаковки (1..cycleLength) для вказаної дати. */
    private fun dayInPack(packStart: LocalDate, regimen: CocRegimen, date: LocalDate): Int =
        CocPillReminderScheduler.dayInPack(packStart, regimen, date)

    /** true, якщо цього дня упаковки гормональна таблетка не потрібна (перерва або плацебо). */
    private fun isNonHormonalDay(dayInPack: Int, regimen: CocRegimen): Boolean =
        CocPillReminderScheduler.isNonHormonalDay(dayInPack, regimen)

    /** Час приймання КОК із налаштувань із захистом від пошкодженого значення (B6-39). */
    private fun parseCocTime(raw: String): LocalTime {
        val parts = raw.split(":")
        val hour = parts.getOrNull(0)?.trim()?.toIntOrNull()
        val minute = parts.getOrNull(1)?.trim()?.toIntOrNull()
        if (hour == null || minute == null || hour !in 0..23 || minute !in 0..59) {
            Log.w(TAG, "Invalid COC time '$raw', falling back to $DEFAULT_COC_TIME")
            return DEFAULT_COC_TIME
        }
        return LocalTime.of(hour, minute)
    }

    /**
     * Локальний профіль активної користувачки.
     *
     * Ghost-профіль допустимий лише в явному локальному режимі: вихід з акаунта
     * відсікається перевіркою isLoggedIn на вході receiver-а (B6-02).
     */
    private suspend fun getLocalUserProfile(context: Context): UserAccount? {
        val sessionManager = SessionManager(context)
        val activeUid = sessionManager.getActiveUserId()
        if (activeUid.isBlank()) {
            Log.d(TAG, "Active user not found.")
            return null
        }

        if (sessionManager.isGhostMode()) {
            return sessionManager.getGhostProfile()
        }

        val sp = runCatching {
            com.bileneret.cycletracker.data.security.createEncryptedPrefs(
                context,
                com.bileneret.cycletracker.data.PREFS_PERSISTENT_USERS
            )
        }.getOrElse {
            context.getSharedPreferences("cycle_tracker_persistent_users", Context.MODE_PRIVATE)
        }
        val userJson = sp.getString("user_$activeUid", null)
        if (userJson != null) {
            return deserializeUserAccount(userJson)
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
