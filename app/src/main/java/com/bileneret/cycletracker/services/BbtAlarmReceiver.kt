package com.bileneret.cycletracker.services

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.bileneret.cycletracker.R
import com.bileneret.cycletracker.data.AppCoroutineScope
import com.bileneret.cycletracker.data.SettingsManager
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Приймач ранкового будильника для вимірювання базальної температури (БТТ)
 * і системних подій перезавантаження/зміни часового поясу.
 */
class BbtAlarmReceiver : BroadcastReceiver() {

    companion object {
        private const val TAG = "BbtAlarmReceiver"
        const val NOTIFICATION_ID_BBT_REMINDER = 2002

        private const val ACTION_BBT_ALARM_LEGACY = "com.bileneret.cycletracker.ACTION_BBT_ALARM"
    }

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        Log.d(TAG, "onReceive action: $action")

        val isAfterAlarmFired = when (action) {
            BbtReminderScheduler.ACTION_BBT_REMINDER,
            ACTION_BBT_ALARM_LEGACY -> true
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_TIMEZONE_CHANGED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            android.app.AlarmManager.ACTION_NEXT_ALARM_CLOCK_CHANGED -> false
            else -> return
        }

        val appContext = context.applicationContext

        // Захист від убивства процесу системою Android під час асинхронного читання DataStore
        val pendingResult = goAsync()
        AppCoroutineScope.launch {
            var suppress = false
            try {
                // B6-02/B6-26: після виходу з акаунта або для ролі партнера медичні
                // нагадування не показуємо й негайно знімаємо будильник.
                suppress = NotificationService.shouldSuppressLocalReminders(appContext)
                if (suppress) {
                    Log.d(TAG, "BBT reminders suppressed: no authorized female session")
                    BbtReminderScheduler.cancelReminder(appContext)
                    // Медичні будильники інших нагадувань також не повинні «висіти»
                    // після виходу з акаунта/зміни ролі на партнера (B6-02).
                    CycleReminderScheduler.cancelDailyReminder(appContext)
                    CocPillReminderScheduler.cancelAllCocReminders(appContext)
                    return@launch
                }
                if (isAfterAlarmFired) {
                    // D2: налаштування могло бути вимкнене вже після постановки будильника —
                    // тоді сповіщення не показуємо й знімаємо застарілий будильник.
                    val bbtReminderEnabled = SettingsManager(appContext).bbtReminderEnabled.first()
                    if (bbtReminderEnabled) {
                        showBbtReminderNotification(appContext)
                    } else {
                        Log.d(TAG, "BBT reminder disabled: notification skipped, alarm cancelled")
                        BbtReminderScheduler.cancelReminder(appContext)
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "Error in BbtAlarmReceiver: ${e.message}", e)
            } finally {
                if (suppress) {
                    pendingResult.finish()
                } else {
                    // scheduleNextReminder сам закриє pendingResult у finally
                    BbtReminderScheduler.scheduleNextReminder(
                        context = appContext,
                        isAfterAlarmFired = isAfterAlarmFired,
                        pendingResult = pendingResult
                    )
                }
            }
        }
    }

    private fun showBbtReminderNotification(context: Context) {
        BbtReminderScheduler.createNotificationChannel(context)

        // B6-01: єдина перевірка дозволу (коректна й на Android 9–12).
        if (!NotificationService.hasNotificationPermission(context)) {
            Log.w(TAG, "Notification permission not granted, skipping notification")
            return
        }

        val launchIntent = AppCoroutineScope.createMainActivityIntent(context).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_CLEAR_TOP or
                Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(AppCoroutineScope.EXTRA_NAVIGATE_TO, AppCoroutineScope.NAV_TARGET_DETAILED_LOG)
        }

        val contentPendingIntent = PendingIntent.getActivity(
            context,
            NOTIFICATION_ID_BBT_REMINDER,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, BbtReminderScheduler.CHANNEL_BBT_REMINDERS_ID)
            .setSmallIcon(R.drawable.ic_peony_monochrome)
            .setContentTitle("🌡️ Час виміряти базальну температуру")
            .setContentText("Виміряйте температуру просто зараз, не встаючи з ліжка, для точного визначення овуляції")
            .setStyle(
                NotificationCompat.BigTextStyle()
                    .bigText("Виміряйте температуру просто зараз, не встаючи з ліжка, для точного визначення овуляції. Запізнення навіть на 15–20 хвилин знижує точність алгоритму Sensiplan.")
            )
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setAutoCancel(true)
            .setContentIntent(contentPendingIntent)
            .build()

        try {
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID_BBT_REMINDER, notification)
            Log.d(TAG, "BBT morning notification displayed successfully")
        } catch (e: SecurityException) {
            Log.w(TAG, "SecurityException while displaying BBT notification", e)
        }
    }
}
