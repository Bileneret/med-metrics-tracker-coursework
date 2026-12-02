package com.bileneret.cycletracker.services

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import com.bileneret.cycletracker.data.AppCoroutineScope
import com.bileneret.cycletracker.data.SettingsManager
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId

/**
 * Планувальник ранкових нагадувань для вимірювання базальної температури тіла (БТТ).
 *
 * Клінічні та системні гарантії:
 * 1. Клінічне вікно пробудження (Sanity Window): системний будильник приймається строго в інтервалі 04:00–11:00.
 * 2. Захист від Doze Mode: setExactAndAllowWhileIdle(...) без маскування під системний будильник.
 * 3. Захист від SecurityException (Android 13/14+): перевірка canScheduleExactAlarms() і м'який фолбек.
 * 4. Захист від петлі гонки (now + 3h): зсув порогу під час повторного планування після спрацювання будильника.
 * 5. Власний alarm-clock будильник застосунку (B6-06) не приймається за системний будильник користувача.
 */
object BbtReminderScheduler {

    private const val TAG = "BbtReminderScheduler"

    @Volatile
    private var cachedSettingsManager: SettingsManager? = null

    private fun getSettingsManager(context: Context): SettingsManager =
        cachedSettingsManager ?: synchronized(this) {
            cachedSettingsManager ?: SettingsManager(context.applicationContext).also {
                cachedSettingsManager = it
            }
        }

    const val CHANNEL_BBT_REMINDERS_ID = "bbt_morning_reminders"
    const val ACTION_BBT_REMINDER = "com.bileneret.cycletracker.action.BBT_REMINDER"
    const val REQUEST_CODE_BBT_ALARM = 2001

    val SANITY_WINDOW_START: LocalTime = LocalTime.of(4, 0)
    val SANITY_WINDOW_END: LocalTime = LocalTime.of(11, 0)

    /**
     * Створює виділений канал сповіщень високої важливості для ранкового вимірювання БТТ.
     */
    fun createNotificationChannel(context: Context) {
        val notificationManager =
            context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return

        val channel = NotificationChannel(
            CHANNEL_BBT_REMINDERS_ID,
            "Нагадування БТТ: ранковий вимір",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Ранкові нагадування про необхідність вимірювання базальної температури одразу після пробудження"
            enableVibration(true)
            setShowBadge(true)
        }
        notificationManager.createNotificationChannel(channel)
    }

    /**
     * Чиста функція обчислення часу наступного спрацювання нагадування.
     * Повністю ізольована від системного контексту для детермінованого юніт-тестування.
     *
     * @param currentTimeMillis Поточний час у мілісекундах
     * @param mode Режим ("SYSTEM_ALARM" або "FIXED_TIME")
     * @param fixedTime Фіксований час у форматі "HH:mm" (дефолт "07:00")
     * @param nextSystemAlarmTimeMillis Час наступного будильника з AlarmManager.getNextAlarmClock()
     * @param minThresholdMillis Мінімальний поріг у майбутньому (для захисту від гонок під час snooze/ringing)
     * @param zoneId Часовий пояс користувача
     * @param isOwnAlarmClock true, якщо найближчий alarm-clock встановлено самим застосунком (B6-06):
     *        таке значення не можна приймати за системний будильник користувача.
     */
    fun calculateNextTriggerTime(
        currentTimeMillis: Long,
        mode: String,
        fixedTime: String,
        nextSystemAlarmTimeMillis: Long?,
        minThresholdMillis: Long = currentTimeMillis + 60_000L,
        zoneId: ZoneId = ZoneId.systemDefault(),
        isOwnAlarmClock: Boolean = false
    ): Long {
        Log.d(TAG, "calculateNextTriggerTime: mode=$mode, fixedTime=$fixedTime, nextSystemAlarmTimeMillis=$nextSystemAlarmTimeMillis, minThresholdMillis=$minThresholdMillis, isOwnAlarmClock=$isOwnAlarmClock")
        if (mode == "SYSTEM_ALARM" && nextSystemAlarmTimeMillis != null && !isOwnAlarmClock) {
            if (nextSystemAlarmTimeMillis >= minThresholdMillis) {
                val alarmZdt = Instant.ofEpochMilli(nextSystemAlarmTimeMillis).atZone(zoneId)
                val alarmTime = alarmZdt.toLocalTime()

                // Перевіряємо, чи потрапляє системний будильник у клінічне вікно пробудження (04:00–11:00)
                val isWithinSanityWindow = !alarmTime.isBefore(SANITY_WINDOW_START) && !alarmTime.isAfter(SANITY_WINDOW_END)
                Log.d(TAG, "System alarm at $alarmTime: within 04:00-11:00 window = $isWithinSanityWindow")
                if (isWithinSanityWindow) {
                    Log.d(TAG, "Using system alarm clock trigger: $nextSystemAlarmTimeMillis (${alarmZdt})")
                    return nextSystemAlarmTimeMillis
                } else {
                    Log.d(TAG, "System alarm at $alarmTime is outside clinical sanity window 04:00-11:00, falling back to fixed time")
                }
            } else {
                Log.d(TAG, "System alarm is before min threshold, falling back to fixed time")
            }
        }

        // Фолбек на фіксований ранковий час (дефолт "07:00")
        val (targetHour, targetMinute) = parseHourAndMinute(fixedTime)
        val currentZdt = Instant.ofEpochMilli(currentTimeMillis).atZone(zoneId)
        val candidateToday = currentZdt
            .withHour(targetHour)
            .withMinute(targetMinute)
            .withSecond(0)
            .withNano(0)

        val candidateTodayMillis = candidateToday.toInstant().toEpochMilli()

        val chosenTrigger = if (candidateTodayMillis >= minThresholdMillis) {
            candidateTodayMillis
        } else {
            // На сьогодні час уже минув або менший за допустимий поріг — плануємо на наступний день
            candidateToday.plusDays(1).toInstant().toEpochMilli()
        }
        Log.d(TAG, "Fallback to fixed time $fixedTime: trigger at $chosenTrigger (${Instant.ofEpochMilli(chosenTrigger).atZone(zoneId)})")
        return chosenTrigger
    }

    /**
     * Асинхронно зчитує налаштування з DataStore і ставить точний будильник в AlarmManager.
     *
     * @param context Контекст застосунку
     * @param isAfterAlarmFired true, якщо виклик відбувається одразу після дзвінка будильника (активує поріг now + 3h)
     * @param pendingResult Необов'язковий PendingResult від BroadcastReceiver (goAsync), що звільняється у finally
     */
    fun scheduleNextReminder(
        context: Context,
        isAfterAlarmFired: Boolean = false,
        pendingResult: BroadcastReceiver.PendingResult? = null
    ) {
        val appContext = context.applicationContext
        createNotificationChannel(appContext)

        AppCoroutineScope.launch {
            try {
                // B6-02/B6-26: без авторизованої жіночої сесії будильник не ставимо.
                if (NotificationService.shouldSuppressLocalReminders(appContext)) {
                    Log.d(TAG, "BBT reminders suppressed: no authorized female session")
                    cancelReminder(appContext)
                    return@launch
                }

                val settingsManager = getSettingsManager(appContext)
                val enabled = settingsManager.bbtReminderEnabled.first()
                if (!enabled) {
                    cancelReminder(appContext)
                    return@launch
                }

                val mode = settingsManager.bbtReminderMode.first()
                val fixedTime = settingsManager.bbtReminderTime.first()

                val alarmManager = appContext.getSystemService(Context.ALARM_SERVICE) as? AlarmManager
                if (alarmManager == null) {
                    Log.e(TAG, "AlarmManager is not available")
                    return@launch
                }

                // B6-06: nextAlarmClock повертає найближчий alarm-clock БУДЬ-ЯКОГО застосунку,
                // включно з нашими власними. Власний будильник не вважаємо системним.
                val nextAlarmClock = runCatching { alarmManager.nextAlarmClock }.getOrNull()
                val isOwnAlarmClock = runCatching {
                    nextAlarmClock?.showIntent?.creatorPackage == appContext.packageName
                }.getOrDefault(false)
                val nextSystemAlarmTime = if (isOwnAlarmClock) null else nextAlarmClock?.triggerTime
                val now = System.currentTimeMillis()
                val minThreshold = if (isAfterAlarmFired) {
                    now + 3 * 3600 * 1000L // Мінімум через 3 години, щоб не ловити відлуння поточного дзвінка
                } else {
                    now + 60_000L
                }

                val triggerTime = calculateNextTriggerTime(
                    currentTimeMillis = now,
                    mode = mode,
                    fixedTime = fixedTime,
                    nextSystemAlarmTimeMillis = nextSystemAlarmTime,
                    minThresholdMillis = minThreshold,
                    isOwnAlarmClock = isOwnAlarmClock
                )

                val intent = Intent().setClassName(appContext, "com.bileneret.cycletracker.services.BbtAlarmReceiver").apply {
                    action = ACTION_BBT_REMINDER
                }
                val pendingIntent = PendingIntent.getBroadcast(
                    appContext,
                    REQUEST_CODE_BBT_ALARM,
                    intent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )

                try {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !alarmManager.canScheduleExactAlarms()) {
                        Log.w(TAG, "SCHEDULE_EXACT_ALARM not granted, falling back to setAndAllowWhileIdle")
                        alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerTime, pendingIntent)
                    } else {
                        // B6-06/B6-18: точний будильник без маскування під системний alarm-clock.
                        alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerTime, pendingIntent)
                    }
                    Log.d(TAG, "BBT reminder scheduled for: ${Instant.ofEpochMilli(triggerTime)}")
                } catch (e: SecurityException) {
                    // SENSI-05: У fallback-гілці передаємо розрахований час triggerTime замість System.currentTimeMillis() + 3600_000L
                    Log.w(TAG, "SecurityException while scheduling exact alarm, falling back to setAndAllowWhileIdle", e)
                    runCatching {
                        alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerTime, pendingIntent)
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "Unexpected error in scheduleNextReminder", e)
            } finally {
                pendingResult?.finish()
            }
        }
    }

    /**
     * Скасовує запланований будильник нагадування БТТ.
     */
    fun cancelReminder(context: Context) {
        val appContext = context.applicationContext
        val alarmManager = appContext.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val intent = Intent().setClassName(appContext, "com.bileneret.cycletracker.services.BbtAlarmReceiver").apply {
            action = ACTION_BBT_REMINDER
        }
        val pendingIntent = PendingIntent.getBroadcast(
            appContext,
            REQUEST_CODE_BBT_ALARM,
            intent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        )
        if (pendingIntent != null) {
            alarmManager.cancel(pendingIntent)
            pendingIntent.cancel()
            Log.d(TAG, "BBT reminder alarm cancelled")
        }
    }

    private fun parseHourAndMinute(timeString: String): Pair<Int, Int> {
        return runCatching {
            val parts = timeString.split(":")
            val h = parts[0].trim().toInt().coerceIn(0, 23)
            val m = parts[1].trim().toInt().coerceIn(0, 59)
            Pair(h, m)
        }.getOrDefault(Pair(7, 0))
    }
}
