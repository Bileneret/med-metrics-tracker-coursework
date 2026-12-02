package com.bileneret.cycletracker.services

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import com.bileneret.cycletracker.data.SettingsManager
import com.bileneret.cycletracker.domain.contraception.CocRegimen
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * Планувальник щоденних точних нагадувань про приймання протизаплідних таблеток (КОК)
 * і повторних нагадувань через 2 години в разі пропуску відмітки.
 */
object CocPillReminderScheduler {

    private const val TAG = "CocPillReminderScheduler"

    const val ACTION_COC_REMINDER = "com.bileneret.cycletracker.action.COC_REMINDER"
    const val ACTION_COC_FOLLOWUP_REMINDER = "com.bileneret.cycletracker.action.COC_FOLLOWUP_REMINDER"

    const val REQUEST_CODE_COC_ALARM = 4001
    const val REQUEST_CODE_COC_FOLLOWUP = 4002

    /** Extras повторного нагадування: за яку саме таблетку і коли її було заплановано (B6-08). */
    const val EXTRA_COC_TARGET_DATE = "coc_target_date"
    const val EXTRA_COC_SCHEDULED_AT_MS = "coc_scheduled_at_ms"

    const val DEFAULT_HOUR = 21
    const val DEFAULT_MINUTE = 0

    /**
     * День упаковки (1..cycleLength) для вказаної дати.
     * Використовує floorMod, тому дата в майбутньому відносно старту упаковки не дає «День 0» (B6-17).
     */
    fun dayInPack(packStart: LocalDate, regimen: CocRegimen, date: LocalDate): Int {
        val cycleLength = if (regimen.hasBreakDays) regimen.activePills + 7 else regimen.totalPills
        val daysElapsed = java.time.temporal.ChronoUnit.DAYS.between(packStart, date)
        return (Math.floorMod(daysElapsed, cycleLength.toLong()) + 1L).toInt()
    }

    /** true, якщо цього дня упаковки гормональна таблетка не потрібна (перерва або плацебо, B6-16). */
    fun isNonHormonalDay(dayInPack: Int, regimen: CocRegimen): Boolean {
        return if (regimen.hasBreakDays) {
            dayInPack > regimen.activePills
        } else {
            regimen.placeboPills > 0 && dayInPack > regimen.activePills
        }
    }

    /**
     * Обчислює наступний час спрацювання будильника для вказаної години й хвилини.
     */
    fun calculateNextTriggerTime(
        currentTimeMillis: Long = System.currentTimeMillis(),
        targetHour: Int = DEFAULT_HOUR,
        targetMinute: Int = DEFAULT_MINUTE,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): Long {
        val currentZdt = Instant.ofEpochMilli(currentTimeMillis).atZone(zoneId)
        var targetZdt = currentZdt
            .withHour(targetHour.coerceIn(0, 23))
            .withMinute(targetMinute.coerceIn(0, 59))
            .withSecond(0)
            .withNano(0)

        if (targetZdt.toInstant().toEpochMilli() <= currentTimeMillis + 60_000L) {
            targetZdt = targetZdt.plusDays(1)
        }

        return targetZdt.toInstant().toEpochMilli()
    }

    /**
     * Планує щоденне нагадування на основі часу з SettingsManager.
     */
    fun scheduleDailyCocReminder(
        context: Context,
        pendingResult: BroadcastReceiver.PendingResult? = null
    ) {
        val appContext = context.applicationContext
        NotificationService.createNotificationChannels(appContext)

        com.bileneret.cycletracker.data.AppCoroutineScope.launch {
            try {
                // B6-02/B6-26: без авторизованої жіночої сесії КОК-будильники не ставимо.
                if (NotificationService.shouldSuppressLocalReminders(appContext)) {
                    Log.d(TAG, "COC reminders suppressed: no authorized female session")
                    cancelAllCocReminders(appContext)
                    return@launch
                }

                val settingsManager = SettingsManager(appContext)
                val isCocMode = settingsManager.isContraceptiveMode.first()
                if (!isCocMode) {
                    Log.d(TAG, "Contraceptive mode is disabled. Cancelling COC alarms.")
                    cancelAllCocReminders(appContext)
                    return@launch
                }

                val timeStr = settingsManager.cocPillTime.first().ifBlank { "$DEFAULT_HOUR:$DEFAULT_MINUTE" }
                val parts = timeStr.split(":")
                val hour = parts.getOrNull(0)?.toIntOrNull() ?: DEFAULT_HOUR
                val minute = parts.getOrNull(1)?.toIntOrNull() ?: DEFAULT_MINUTE

                val alarmManager = appContext.getSystemService(Context.ALARM_SERVICE) as? AlarmManager
                if (alarmManager == null) {
                    Log.e(TAG, "AlarmManager unavailable")
                    return@launch
                }

                val triggerTime = calculateNextTriggerTime(
                    targetHour = hour,
                    targetMinute = minute
                )

                val intent = Intent().setClassName(appContext, "com.bileneret.cycletracker.services.CycleReminderReceiver").apply {
                    action = ACTION_COC_REMINDER
                }
                val pendingIntent = PendingIntent.getBroadcast(
                    appContext,
                    REQUEST_CODE_COC_ALARM,
                    intent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !alarmManager.canScheduleExactAlarms()) {
                    Log.w(TAG, "SCHEDULE_EXACT_ALARM not granted, using setAndAllowWhileIdle")
                    alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerTime, pendingIntent)
                } else {
                    // B6-06: точний будильник без участі в системному nextAlarmClock.
                    alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerTime, pendingIntent)
                }

                Log.d(TAG, "Daily COC reminder scheduled for: $triggerTime ($hour:$minute)")
            } catch (e: Exception) {
                Log.e(TAG, "Failed to schedule daily COC reminder: ${e.message}", e)
            } finally {
                pendingResult?.finish()
            }
        }
    }

    /**
     * Обчислює час спрацювання повторного нагадування із захистом Quiet Hours (23:00–08:00).
     * Якщо розрахований час потрапляє в нічний інтервал, нагадування переноситься на 08:00 ранку.
     */
    fun calculateFollowUpTriggerTime(
        currentTimeMillis: Long = System.currentTimeMillis(),
        delayMillis: Long = 2 * 3600 * 1000L,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): Long {
        val initialTrigger = currentTimeMillis + delayMillis
        val triggerZdt = Instant.ofEpochMilli(initialTrigger).atZone(zoneId)
        val hour = triggerZdt.hour

        return when {
            hour >= 23 -> {
                // Перенесення на 08:00 ранку наступного дня
                triggerZdt.plusDays(1).withHour(8).withMinute(0).withSecond(0).withNano(0)
                    .toInstant().toEpochMilli()
            }
            hour < 8 -> {
                // Перенесення на 08:00 ранку поточного дня
                triggerZdt.withHour(8).withMinute(0).withSecond(0).withNano(0)
                    .toInstant().toEpochMilli()
            }
            else -> initialTrigger
        }
    }

    /**
     * Планує повторне нагадування через 2 години за відсутності відмітки про приймання
     * з урахуванням Quiet Hours (перенесення нічних нагадувань на 08:00 ранку).
     *
     * @param targetDate дата таблетки, за яку виставлено нагадування (B6-08)
     * @param scheduledDateTime реальний запланований час приймання цієї таблетки (B6-08)
     */
    fun scheduleFollowUpReminder(
        context: Context,
        delayMillis: Long = 2 * 3600 * 1000L, // 2 години
        targetDate: LocalDate? = null,
        scheduledDateTime: LocalDateTime? = null
    ) {
        val appContext = context.applicationContext
        val alarmManager = appContext.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return

        val triggerTime = calculateFollowUpTriggerTime(
            currentTimeMillis = System.currentTimeMillis(),
            delayMillis = delayMillis
        )

        val intent = Intent().setClassName(appContext, "com.bileneret.cycletracker.services.CycleReminderReceiver").apply {
            action = ACTION_COC_FOLLOWUP_REMINDER
            targetDate?.let { putExtra(EXTRA_COC_TARGET_DATE, it.toString()) }
            scheduledDateTime?.let {
                putExtra(EXTRA_COC_SCHEDULED_AT_MS, it.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli())
            }
        }
        val pendingIntent = PendingIntent.getBroadcast(
            appContext,
            REQUEST_CODE_COC_FOLLOWUP,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !alarmManager.canScheduleExactAlarms()) {
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerTime, pendingIntent)
            } else {
                alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerTime, pendingIntent)
            }
            Log.d(TAG, "COC follow-up reminder scheduled for: $triggerTime (with Quiet Hours protection)")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to schedule COC follow-up reminder: ${e.message}", e)
        }
    }

    /**
     * Скасовує заплановані будильники КОК.
     */
    fun cancelAllCocReminders(context: Context) {
        val appContext = context.applicationContext
        val alarmManager = appContext.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return

        val mainIntent = Intent().setClassName(appContext, "com.bileneret.cycletracker.services.CycleReminderReceiver").apply {
            action = ACTION_COC_REMINDER
        }
        val mainPending = PendingIntent.getBroadcast(
            appContext,
            REQUEST_CODE_COC_ALARM,
            mainIntent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        )
        if (mainPending != null) {
            alarmManager.cancel(mainPending)
            mainPending.cancel()
        }

        val followUpIntent = Intent().setClassName(appContext, "com.bileneret.cycletracker.services.CycleReminderReceiver").apply {
            action = ACTION_COC_FOLLOWUP_REMINDER
        }
        val followUpPending = PendingIntent.getBroadcast(
            appContext,
            REQUEST_CODE_COC_FOLLOWUP,
            followUpIntent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        )
        if (followUpPending != null) {
            alarmManager.cancel(followUpPending)
            followUpPending.cancel()
        }
        Log.d(TAG, "All COC alarms cancelled")
    }
}
