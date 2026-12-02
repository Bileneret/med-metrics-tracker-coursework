package com.bileneret.cycletracker.services

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import androidx.work.WorkManager
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId

/**
 * Планувальник точних щоденних нагадувань про наближення нового циклу.
 *
 * Архітектурні гарантії:
 * 1. Використання точного AlarmManager (setExactAndAllowWhileIdle) замість неточного WorkManager.
 * 2. Захист від Doze Mode і фонових обмежень Android 12-15.
 * 3. Підтримка canScheduleExactAlarms() і безпечний fallback за SecurityException.
 * 4. Застарілий періодичний WorkManager-воркер скасовується під час кожного планування (B6-27).
 */
object CycleReminderScheduler {

    private const val TAG = "CycleReminderScheduler"

    const val ACTION_CYCLE_REMINDER = "com.bileneret.cycletracker.action.CYCLE_REMINDER"
    const val REQUEST_CODE_CYCLE_ALARM = 3001
    const val REMINDER_HOUR = 9
    const val REMINDER_MINUTE = 0

    /** Імена застарілих унікальних робіт, які могли залишитися в користувача після оновлення. */
    private val LEGACY_WORK_NAMES = listOf(
        "cycle_reminder_daily_worker",
        "CycleReminderWork"
    )

    /**
     * Обчислює точний час наступного запуску нагадування (09:00).
     */
    fun calculateNextTriggerTime(
        currentTimeMillis: Long = System.currentTimeMillis(),
        targetHour: Int = REMINDER_HOUR,
        targetMinute: Int = REMINDER_MINUTE,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): Long {
        val currentZdt = Instant.ofEpochMilli(currentTimeMillis).atZone(zoneId)
        var targetZdt = currentZdt
            .withHour(targetHour)
            .withMinute(targetMinute)
            .withSecond(0)
            .withNano(0)

        if (targetZdt.toInstant().toEpochMilli() <= currentTimeMillis + 60_000L) {
            targetZdt = targetZdt.plusDays(1)
        }

        return targetZdt.toInstant().toEpochMilli()
    }

    /**
     * Скасовує застарілі унікальні роботи WorkManager (B6-27).
     */
    fun cancelLegacyWorkers(context: Context) {
        runCatching {
            val workManager = WorkManager.getInstance(context.applicationContext)
            LEGACY_WORK_NAMES.forEach { workManager.cancelUniqueWork(it) }
        }.onFailure {
            Log.w(TAG, "Failed to cancel legacy cycle reminder workers: ${it.message}")
        }
    }

    /**
     * Планує наступний щоденний будильник на 09:00.
     */
    fun scheduleDailyReminder(
        context: Context,
        pendingResult: BroadcastReceiver.PendingResult? = null
    ) {
        val appContext = context.applicationContext
        NotificationService.createNotificationChannels(appContext)

        com.bileneret.cycletracker.data.AppCoroutineScope.launch {
            try {
                // B6-27: застарілий Worker може давати паралельну щоденну перевірку.
                cancelLegacyWorkers(appContext)

                // B6-02/B6-26: без авторизованої жіночої сесії нагадування про цикл не плануємо.
                if (NotificationService.shouldSuppressLocalReminders(appContext)) {
                    Log.d(TAG, "Cycle reminders suppressed: no authorized female session")
                    cancelDailyReminder(appContext)
                    return@launch
                }

                val alarmManager = appContext.getSystemService(Context.ALARM_SERVICE) as? AlarmManager
                if (alarmManager == null) {
                    Log.e(TAG, "AlarmManager is not available")
                    return@launch
                }

                val triggerTime = calculateNextTriggerTime()

                val intent = Intent().setClassName(appContext, "com.bileneret.cycletracker.services.CycleReminderReceiver").apply {
                    action = ACTION_CYCLE_REMINDER
                }
                val pendingIntent = PendingIntent.getBroadcast(
                    appContext,
                    REQUEST_CODE_CYCLE_ALARM,
                    intent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !alarmManager.canScheduleExactAlarms()) {
                    Log.w(TAG, "SCHEDULE_EXACT_ALARM not granted, falling back to setAndAllowWhileIdle")
                    alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerTime, pendingIntent)
                } else {
                    // B6-06: точний будильник без участі в системному nextAlarmClock.
                    alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerTime, pendingIntent)
                }
                Log.d(TAG, "Cycle reminder alarm scheduled for: ${Instant.ofEpochMilli(triggerTime)}")
            } catch (e: SecurityException) {
                Log.w(TAG, "SecurityException while scheduling exact alarm, falling back to setAndAllowWhileIdle", e)
                runCatching {
                    val alarmManager = appContext.getSystemService(Context.ALARM_SERVICE) as? AlarmManager
                    val intent = Intent().setClassName(appContext, "com.bileneret.cycletracker.services.CycleReminderReceiver").apply {
                        action = ACTION_CYCLE_REMINDER
                    }
                    val pendingIntent = PendingIntent.getBroadcast(
                        appContext,
                        REQUEST_CODE_CYCLE_ALARM,
                        intent,
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                    )
                    alarmManager?.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, calculateNextTriggerTime(), pendingIntent)
                }
            } catch (e: Exception) {
                Log.e(TAG, "Unexpected error in scheduleDailyReminder", e)
            } finally {
                pendingResult?.finish()
            }
        }
    }

    /**
     * Скасовує заплановане нагадування про цикл.
     */
    fun cancelDailyReminder(context: Context) {
        val appContext = context.applicationContext
        val alarmManager = appContext.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val intent = Intent().setClassName(appContext, "com.bileneret.cycletracker.services.CycleReminderReceiver").apply {
            action = ACTION_CYCLE_REMINDER
        }
        val pendingIntent = PendingIntent.getBroadcast(
            appContext,
            REQUEST_CODE_CYCLE_ALARM,
            intent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        )
        if (pendingIntent != null) {
            alarmManager.cancel(pendingIntent)
            pendingIntent.cancel()
            Log.d(TAG, "Cycle reminder alarm cancelled")
        }
    }
}
