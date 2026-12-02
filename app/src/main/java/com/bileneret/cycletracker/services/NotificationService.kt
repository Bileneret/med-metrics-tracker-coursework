package com.bileneret.cycletracker.services

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.bileneret.cycletracker.data.AppCoroutineScope
import com.bileneret.cycletracker.data.GHOST_USER_UID
import com.bileneret.cycletracker.data.SessionManager
import com.bileneret.cycletracker.data.SettingsManager
import com.bileneret.cycletracker.data.UserAccount
import com.bileneret.cycletracker.data.UserRole
import com.bileneret.cycletracker.domain.empathy.ActiveNeedBeacon
import com.bileneret.cycletracker.domain.empathy.BeaconType
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull

/**
 * D2: результат fail-closed валідації вхідного SOS-push.
 *
 * @property pairId нормалізований `pairId` (гарантовано збігається з парою поточного акаунта)
 * @property beaconType `null` лише для вже дозволеного маяка ([isResolved] == true)
 * @property createdAtEpochMs `0L` лише для вже дозволеного маяка
 */
internal data class ValidatedSosPayload(
    val pairId: String,
    val beaconType: BeaconType?,
    val createdAtEpochMs: Long,
    val createdByUid: String,
    val note: String?,
    val isResolved: Boolean
)

/**
 * D2: чиста (без побічних ефектів) валідація SOS-push.
 *
 * Fail-closed правила:
 * 1. маяк адресований лише ролі GUY;
 * 2. `pairId` обов'язковий і має СТРОГО збігатися з активною парою (відв'язаний GUY не отримує SOS);
 * 3. self-echo (маяк створено цим самим uid) відкидається;
 * 4. тип береться з `typeId`, `beacon_type` або `type`, причому порожній рядок не повинен
 *    «глушити» наступне непорожнє поле (.takeIf { it.isNotBlank() });
 * 5. `createdAtEpochMs` обов'язковий і строго `> 0L`: підстановка `System.currentTimeMillis()`
 *    обходила б `isExpired()` і показувала прострочені offline-push'і як актуальний SOS.
 *
 * @return валідований payload або `null`, якщо push треба мовчки відкинути.
 */
internal fun validateSosPayload(
    data: Map<String, String>,
    currentUid: String,
    currentPairId: String,
    isGuy: Boolean
): ValidatedSosPayload? {
    if (!isGuy) return null

    val cleanCurrentPair = SettingsManager.sanitizePairId(currentPairId)
    val cleanIncomingPair = SettingsManager.sanitizePairId(data["pairId"])
    if (cleanCurrentPair.isEmpty() || cleanIncomingPair.isEmpty() || cleanIncomingPair != cleanCurrentPair) {
        return null
    }

    val createdByUid = data["createdByUid"].orEmpty()
    if (createdByUid.isNotBlank() && createdByUid == currentUid) return null

    // Маяк уже дозволено: тип і timestamp для скасування сповіщення не потрібні.
    if (data["isResolved"].equals("true", ignoreCase = true)) {
        return ValidatedSosPayload(
            pairId = cleanIncomingPair,
            beaconType = null,
            createdAtEpochMs = 0L,
            createdByUid = createdByUid,
            note = data["note"],
            isResolved = true
        )
    }

    val typeId = data["typeId"]?.takeIf { it.isNotBlank() }
        ?: data["beacon_type"]?.takeIf { it.isNotBlank() }
        ?: data["type"]?.takeIf { it.isNotBlank() }
    val beaconType = BeaconType.fromId(typeId) ?: return null

    val createdAtEpochMs = data["createdAtEpochMs"]?.trim()?.toLongOrNull() ?: 0L
    if (createdAtEpochMs <= 0L) return null

    return ValidatedSosPayload(
        pairId = cleanIncomingPair,
        beaconType = beaconType,
        createdAtEpochMs = createdAtEpochMs,
        createdByUid = createdByUid,
        note = data["note"],
        isResolved = false
    )
}

/**
 * Служба Firebase Cloud Messaging (FCM) для обробки вхідних хмарних push-сповіщень
 * і координації локальних нагадувань про прогнозований старт циклу.
 */
class NotificationService : FirebaseMessagingService() {

    companion object {
        private const val TAG = "NotificationService"

        const val CHANNEL_PARTNER_EVENTS_ID = "partner_events_channel"
        const val CHANNEL_CYCLE_REMINDERS_ID = "cycle_reminders_channel"
        const val CHANNEL_COC_REMINDERS_ID = "coc_reminders_channel"
        const val CHANNEL_SOS_ID = "sos_beacon_channel"

        const val NOTIFICATION_ID_PARTNER_ALERT = 1001
        const val NOTIFICATION_ID_LOCAL_PREDICTION = 1002
        const val NOTIFICATION_ID_COC_REMINDER = 1003
        const val NOTIFICATION_ID_COC_FOLLOWUP = 1004
        const val NOTIFICATION_ID_BEACON_ALERT = 1005

        // Ключі даних FCM payload
        const val KEY_ACTION = "action"
        const val ACTION_PERIOD_STARTED = "PERIOD_STARTED"
        const val ACTION_SOS_BEACON = "SOS_BEACON"
        const val KEY_TITLE = "title"
        const val KEY_BODY = "body"

        /** Ціль deep link для SOS-сповіщення (має збігатися з AppNavigation). */
        const val NAV_TARGET_PARTNER_DASHBOARD = "partner_dashboard"

        /** Максимальний розмір in-memory наборів дедуплікації (B6-28). */
        private const val DEDUPE_MAX_ENTRIES = 200

        private const val SESSION_CHECK_TIMEOUT_MS = 2_000L

        /**
         * Єдина перевірка можливості показу сповіщень (B6-01).
         *
         * На Android 13+ (API 33) потрібен runtime-дозвіл POST_NOTIFICATIONS,
         * а на Android 9–12 (API 28–32) такого дозволу немає — там перевіряється
         * загальний системний перемикач сповіщень застосунку.
         */
        fun hasNotificationPermission(context: Context): Boolean {
            return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                ActivityCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS
                ) == PackageManager.PERMISSION_GRANTED
            } else {
                NotificationManagerCompat.from(context).areNotificationsEnabled()
            }
        }

        val notifiedBeaconKeys = java.util.Collections.synchronizedSet(mutableSetOf<String>())
        val notifiedActionIds = java.util.Collections.synchronizedSet(mutableSetOf<String>())

        /**
         * Додає ключі дедуплікації лише після фактичного показу сповіщення
         * і обмежує розмір набору (B6-28: захист від зростання без TTL у довгоживучому процесі).
         */
        private fun rememberBounded(target: MutableSet<String>, keys: Collection<String>) {
            if (keys.isEmpty()) return
            synchronized(target) {
                target.addAll(keys)
                if (target.size > DEDUPE_MAX_ENTRIES) {
                    val iterator = target.iterator()
                    while (target.size > DEDUPE_MAX_ENTRIES && iterator.hasNext()) {
                        iterator.next()
                        iterator.remove()
                    }
                }
            }
        }

        /** Видаляє ключі, що потрапили в набір до фактичного показу (сповіщення не відбулося). */
        private fun forgetKeys(target: MutableSet<String>, predicate: (String) -> Boolean) {
            synchronized(target) { target.removeAll(predicate) }
        }

        /**
         * Ключі дедуплікації одного SOS-маяка (B6-04/B6-09).
         *
         * Перший ключ збігається з ключем локального Firestore-слухача
         * (`pairId_TYPE_NAME_createdAtEpochMs`), тому FCM і listener не дублюють
         * те саме сповіщення. Другий ключ — хвилинний бакет за typeId,
         * стійкий до порожнього payload-поля `type` з Cloud Function.
         */
        fun beaconDedupeKeys(pairId: String, type: BeaconType, createdAtEpochMs: Long): List<String> {
            // Той самий формат pairId, що й у локального Firestore-слухача.
            val cleanPairId = SettingsManager.sanitizePairId(pairId)
            return listOf(
                "${cleanPairId}_${type.name}_$createdAtEpochMs",
                "${cleanPairId}_${type.id}_${createdAtEpochMs / 60_000L}"
            )
        }

        fun isBeaconAlreadyNotified(pairId: String, type: BeaconType, createdAtEpochMs: Long): Boolean {
            val keys = beaconDedupeKeys(pairId, type, createdAtEpochMs)
            return synchronized(notifiedBeaconKeys) { keys.any { it in notifiedBeaconKeys } }
        }

        /** Реєструє ключі маяка після успішного показу сповіщення. */
        fun rememberBeaconNotified(pairId: String, type: BeaconType, createdAtEpochMs: Long) {
            rememberBounded(notifiedBeaconKeys, beaconDedupeKeys(pairId, type, createdAtEpochMs))
        }

        /**
         * Скасовує всі показані сповіщення й очищає набори дедуплікації.
         * Викликається під час виходу з акаунта/видалення профілю або дозволу маяка (B6-02/B6-12).
         */
        fun cancelAllNotifications(context: Context) {
            runCatching {
                NotificationManagerCompat.from(context.applicationContext).cancelAll()
            }.onFailure { Log.w(TAG, "cancelAll failed: ${it.message}") }
            synchronized(notifiedBeaconKeys) { notifiedBeaconKeys.clear() }
            synchronized(notifiedActionIds) { notifiedActionIds.clear() }
        }

        /** Скасовує лише сповіщення активного SOS-маяка (B6-12). */
        fun cancelBeaconNotification(context: Context) {
            runCatching {
                NotificationManagerCompat.from(context.applicationContext)
                    .cancel(NOTIFICATION_ID_BEACON_ALERT)
            }.onFailure { Log.w(TAG, "cancelBeaconNotification failed: ${it.message}") }
        }

        /**
         * Чи треба пригнічувати локальні нагадування (B6-02/B6-26).
         *
         * true — користувачка вийшла з акаунта або має роль партнера (GUY):
         * медичні нагадування й сповіщення не повинні показуватися.
         */
        suspend fun shouldSuppressLocalReminders(context: Context): Boolean {
            val appContext = context.applicationContext
            val settingsManager = SettingsManager(appContext)
            if (!settingsManager.isLoggedIn.first()) return true

            val settingsRole = settingsManager.userRole.first()
            val accountRole = runCatching {
                SessionManager(appContext).getActiveUserAccount()?.role
            }.getOrNull()
            return UserRole.fromString(settingsRole ?: accountRole) == UserRole.GUY
        }

        /**
         * Ініціалізує канали сповіщень для Android 8.0+ (API 26+).
         */
        fun createNotificationChannels(context: Context) {
            val notificationManager =
                context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return

            // 1. Канал для миттєвих сповіщень від партнера (високий пріоритет)
            val partnerChannel = NotificationChannel(
                CHANNEL_PARTNER_EVENTS_ID,
                "Сповіщення партнера / Partner Updates",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Миттєві оповіщення про початок циклу від партнера"
                enableVibration(true)
            }

            // 2. Канал для локальних нагадувань про прогноз (стандартний пріоритет)
            val remindersChannel = NotificationChannel(
                CHANNEL_CYCLE_REMINDERS_ID,
                "Нагадування циклу / Cycle Reminders",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Локальні попередження про прогнозований старт циклу"
            }

            // 3. Канал для щоденних нагадувань про приймання КОК (високий пріоритет)
            val cocChannel = NotificationChannel(
                CHANNEL_COC_REMINDERS_ID,
                "Нагадування КОК / Birth Control Pill Reminders",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Щоденні точні нагадування про приймання протизаплідних таблеток"
                enableVibration(true)
            }

            // 4. Канал для екстрених SOS-сигналів турботи (високий пріоритет)
            val sosChannel = NotificationChannel(
                CHANNEL_SOS_ID,
                "Сигнали SOS / Emergency Beacons",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Екстрені оповіщення SOS-маяка від партнерки"
                enableVibration(true)
            }

            notificationManager.createNotificationChannel(partnerChannel)
            notificationManager.createNotificationChannel(remindersChannel)
            notificationManager.createNotificationChannel(cocChannel)
            notificationManager.createNotificationChannel(sosChannel)
        }

        /**
         * Виводить локальне системне сповіщення підтримки від партнера (Serverless Actions).
         *
         * @return true, якщо сповіщення було фактично показано.
         */
        fun showLocalSupportNotification(
            context: Context,
            title: String,
            body: String,
            actionId: String? = null
        ): Boolean {
            // B6-28: спочатку перевіряємо дозвіл, і лише після успішного показу фіксуємо ключ.
            if (!hasNotificationPermission(context)) {
                Log.w(TAG, "POST_NOTIFICATIONS not granted, support notification skipped")
                if (actionId != null) {
                    forgetKeys(notifiedActionIds) { it == actionId }
                }
                return false
            }

            createNotificationChannels(context)

            val launchIntent = AppCoroutineScope.createMainActivityIntent(context).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP
            }

            // B6-29: стабільний ID за actionId замість ID на основі часу.
            val notificationId = actionId?.hashCode() ?: System.currentTimeMillis().toInt()

            val pendingIntent = PendingIntent.getActivity(
                context,
                notificationId,
                launchIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val notification = NotificationCompat.Builder(context, CHANNEL_PARTNER_EVENTS_ID)
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle(title)
                .setContentText(body)
                .setStyle(NotificationCompat.BigTextStyle().bigText(body))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setAutoCancel(true)
                .setContentIntent(pendingIntent)
                .build()

            return runCatching {
                NotificationManagerCompat.from(context).notify(notificationId, notification)
                if (actionId != null) {
                    rememberBounded(notifiedActionIds, listOf(actionId))
                }
                true
            }.getOrElse {
                Log.w(TAG, "Failed to show support notification: ${it.message}")
                false
            }
        }

        /**
         * Виводить екстрене системне сповіщення SOS-маяка від дівчини.
         *
         * @return true, якщо сповіщення було фактично показано.
         */
        fun showLocalBeaconNotification(
            context: Context,
            beacon: ActiveNeedBeacon,
            partnerName: String = "Партнерці"
        ): Boolean {
            if (!hasNotificationPermission(context)) {
                Log.w(TAG, "POST_NOTIFICATIONS not granted, beacon notification skipped")
                // Ключ міг бути доданий стороною виклику до перевірки дозволу (B6-28).
                val suffix = "_${beacon.type.name}_${beacon.createdAtEpochMs}"
                forgetKeys(notifiedBeaconKeys) { it.endsWith(suffix) }
                return false
            }

            createNotificationChannels(context)

            val launchIntent = AppCoroutineScope.createMainActivityIntent(context).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP
                putExtra(AppCoroutineScope.EXTRA_NAVIGATE_TO, NAV_TARGET_PARTNER_DASHBOARD)
            }

            val pendingIntentToPartnerDashboard = PendingIntent.getActivity(
                context,
                NOTIFICATION_ID_BEACON_ALERT,
                launchIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val contentText = if (beacon.note.isNullOrBlank()) {
                beacon.type.title
            } else {
                "${beacon.type.title}: ${beacon.note}"
            }

            val builder = NotificationCompat.Builder(context, CHANNEL_SOS_ID)
                .setSmallIcon(android.R.drawable.ic_dialog_alert)
                .setContentTitle("Партнерці потрібна допомога! ${beacon.type.emoji}")
                .setContentText(contentText)
                .setStyle(NotificationCompat.BigTextStyle().bigText(contentText))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setCategory(NotificationCompat.CATEGORY_ALARM)
                .setOnlyAlertOnce(true)
                .setVibrate(longArrayOf(0, 400, 200, 400, 200, 600))
                .setAutoCancel(true)
                .setContentIntent(pendingIntentToPartnerDashboard)

            return runCatching {
                NotificationManagerCompat.from(context).notify(
                    NOTIFICATION_ID_BEACON_ALERT,
                    builder.build()
                )
                true
            }.getOrElse {
                Log.w(TAG, "Failed to show beacon notification: ${it.message}")
                false
            }
        }

        /**
         * Показує локальне системне оповіщення за 24 години (1 день) до старту нового циклу.
         */
        fun showCycleReminderNotification(context: Context) {
            if (!hasNotificationPermission(context)) {
                Log.w(TAG, "POST_NOTIFICATIONS permission not granted")
                return
            }

            createNotificationChannels(context)

            val launchIntent = AppCoroutineScope.createMainActivityIntent(context).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP
            }

            val pendingIntent = PendingIntent.getActivity(
                context,
                0,
                launchIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val title = "Прогноз циклу"
            val message = "Скоро почнеться новий цикл. Не забудьте взяти із собою необхідні засоби."

            val notification = NotificationCompat.Builder(context, CHANNEL_CYCLE_REMINDERS_ID)
                .setSmallIcon(android.R.drawable.ic_popup_reminder)
                .setContentTitle(title)
                .setContentText("Скоро почнеться новий цикл")
                .setStyle(NotificationCompat.BigTextStyle().bigText(message))
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .setAutoCancel(true)
                .setContentIntent(pendingIntent)
                .build()

            NotificationManagerCompat.from(context)
                .notify(NOTIFICATION_ID_LOCAL_PREDICTION, notification)
        }

        /**
         * Показує системне оповіщення про необхідність приймання таблетки КОК (або повторне нагадування).
         */
        fun showCocReminderNotification(
            context: Context,
            title: String,
            body: String,
            notificationId: Int = NOTIFICATION_ID_COC_REMINDER
        ) {
            if (!hasNotificationPermission(context)) {
                Log.w(TAG, "POST_NOTIFICATIONS permission not granted")
                return
            }

            createNotificationChannels(context)

            val launchIntent = AppCoroutineScope.createMainActivityIntent(context).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP
            }

            val pendingIntent = PendingIntent.getActivity(
                context,
                notificationId,
                launchIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val notification = NotificationCompat.Builder(context, CHANNEL_COC_REMINDERS_ID)
                .setSmallIcon(android.R.drawable.ic_popup_reminder)
                .setContentTitle(title)
                .setContentText(body)
                .setStyle(NotificationCompat.BigTextStyle().bigText(body))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setAutoCancel(true)
                .setContentIntent(pendingIntent)
                .build()

            NotificationManagerCompat.from(context)
                .notify(notificationId, notification)
        }
    }

    override fun onCreate() {
        super.onCreate()
        createNotificationChannels(this)
    }

    /**
     * Обробка вхідного хмарного push-сповіщення від FCM.
     */
    override fun onMessageReceived(remoteMessage: RemoteMessage) {
        super.onMessageReceived(remoteMessage)
        Log.d(TAG, "FCM Message received from: ${remoteMessage.from}")

        val data = remoteMessage.data
        val action = data[KEY_ACTION].orEmpty()

        // B6-02/B6-03: без активної авторизованої сесії push не показуємо.
        if (!hasActiveSession()) {
            Log.w(TAG, "Push ignored: no active authorized session")
            return
        }

        val account = currentAccount()
        val currentUid = account?.uid.orEmpty()
        val currentPairId = account?.pairId.orEmpty()
        val isGuy = UserRole.fromString(account?.role) == UserRole.GUY

        // Перевіряємо вхідний push сигналу SOS-маяка
        if (action.equals(ACTION_SOS_BEACON, ignoreCase = true) ||
            data["type"].equals("sos_beacon", ignoreCase = true)
        ) {
            handleSosBeacon(data = data, currentUid = currentUid, currentPairId = currentPairId, isGuy = isGuy)
            return
        }

        // Перевіряємо прапорець ручної відмітки початку циклу
        if (action.equals(ACTION_PERIOD_STARTED, ignoreCase = true) ||
            data["type"].equals("period_start_manual", ignoreCase = true)
        ) {
            // D2: «Партнерка відмітила початок циклу» адресовано лише партнеру-GUY своєї пари.
            if (!isGuy) {
                Log.w(TAG, "PERIOD_STARTED push ignored: current role is not GUY")
                return
            }
            val cleanCurrentPair = SettingsManager.sanitizePairId(currentPairId)
            val cleanIncomingPair = SettingsManager.sanitizePairId(data["pairId"])
            if (cleanCurrentPair.isEmpty()) {
                Log.w(TAG, "PERIOD_STARTED push ignored: no active pair")
                return
            }
            if (cleanIncomingPair.isNotEmpty() && cleanIncomingPair != cleanCurrentPair) {
                Log.w(TAG, "PERIOD_STARTED push ignored: pairId mismatch")
                return
            }
            val createdByUid = data["createdByUid"].orEmpty()
            if (createdByUid.isNotBlank() && createdByUid == currentUid) {
                Log.w(TAG, "PERIOD_STARTED push ignored: self-echo")
                return
            }

            val title = data[KEY_TITLE] ?: remoteMessage.notification?.title ?: "Новий цикл"
            val body = data[KEY_BODY] ?: remoteMessage.notification?.body ?: "Партнерка відмітила початок циклу сьогодні"

            showImmediatePartnerNotification(title, body)
            return
        }

        // Загальна обробка вхідних push'ів за наявності блоку notification
        remoteMessage.notification?.let { notification ->
            val title = notification.title ?: "Оновлення трекера"
            val body = notification.body ?: ""
            showImmediatePartnerNotification(title, body)
        }
    }

    /**
     * Обробляє SOS-push із перевірками ролі, пари, свіжості й дедуплікації (B6-04/B6-09/B6-10).
     *
     * D2: уся ідентифікація push'а (роль, строгий збіг пари, тип, timestamp) винесена
     * в чистий [validateSosPayload] і працює fail-closed.
     */
    private fun handleSosBeacon(
        data: Map<String, String>,
        currentUid: String,
        currentPairId: String,
        isGuy: Boolean
    ) {
        val payload = validateSosPayload(
            data = data,
            currentUid = currentUid,
            currentPairId = currentPairId,
            isGuy = isGuy
        )
        if (payload == null) {
            Log.w(TAG, "SOS push ignored: role/pair/type/timestamp validation failed")
            return
        }

        if (payload.isResolved) {
            // B6-12: маяк дозволено — прибираємо залишкове сповіщення SOS.
            cancelBeaconNotification(this)
            Log.d(TAG, "SOS push: beacon already resolved")
            return
        }

        val beaconType = payload.beaconType ?: return

        val beacon = ActiveNeedBeacon(
            type = beaconType,
            createdByUid = payload.createdByUid,
            note = payload.note,
            createdAtEpochMs = payload.createdAtEpochMs
        )

        // Свіжість: застарілий (offline/відкладений) push не повинен показувати актуальний SOS.
        if (beacon.isExpired()) {
            Log.w(TAG, "SOS push ignored: beacon expired")
            return
        }

        // Дедуплікація з локальним Firestore-слухачем (B6-09).
        if (isBeaconAlreadyNotified(payload.pairId, beaconType, payload.createdAtEpochMs)) {
            Log.d(TAG, "SOS push ignored: already notified")
            return
        }

        val shown = showLocalBeaconNotification(this, beacon)
        Log.d(TAG, "SOS push shown=$shown type=${beaconType.id}")
        if (shown) {
            rememberBeaconNotified(payload.pairId, beaconType, payload.createdAtEpochMs)
        }
    }

    /** Перевіряє наявність активної авторизованої сесії з таймаутом, щоб не блокувати FCM-потік. */
    private fun hasActiveSession(): Boolean = runBlocking {
        withTimeoutOrNull(SESSION_CHECK_TIMEOUT_MS) {
            SettingsManager(applicationContext).isLoggedIn.first()
        } ?: false
    }

    /** Поточний локальний профіль (без мережевих запитів). */
    private fun currentAccount(): UserAccount? = runCatching {
        SessionManager(applicationContext).getActiveUserAccount()
    }.getOrNull()

    /**
     * B6-37: під час переповнення черги FCM частина повідомлень може бути втрачена.
     * Фіксуємо це в логах; актуальний активний маяк буде перечитано
     * локальним Firestore-слухачем під час наступного відкриття застосунку.
     */
    override fun onDeletedMessages() {
        super.onDeletedMessages()
        Log.w(TAG, "FCM messages deleted (queue overflow): possible lost partner push")
    }

    /**
     * Оновлення FCM-токена пристрою.
     * Негайно зберігає токен локально й надсилає в профіль Firestore через репозиторій.
     */
    override fun onNewToken(token: String) {
        super.onNewToken(token)
        Log.d(TAG, "Отримано оновлений FCM Token пристрою")
        // Токен зберігається у SharedPreferences / репозиторії для подальшої синхронізації
        getSharedPreferences("tracker_prefs", Context.MODE_PRIVATE)
            .edit()
            .putString("fcm_token", token)
            .apply()

        val currentUid = AppCoroutineScope.getSessionManager(applicationContext).getActiveUserId()
            .ifBlank { com.google.firebase.auth.FirebaseAuth.getInstance().currentUser?.uid.orEmpty() }

        if (currentUid.isNotBlank() && currentUid != GHOST_USER_UID) {
            val repository = AppCoroutineScope.getRepository(applicationContext)
            com.bileneret.cycletracker.data.AppCoroutineScope.launch {
                repository.updateFcmToken(currentUid, token)
            }
        }
    }

    /**
     * Виводить системне сповіщення на екран під час події від партнера.
     */
    private fun showImmediatePartnerNotification(title: String, body: String) {
        if (!hasNotificationPermission(this)) {
            Log.w(TAG, "POST_NOTIFICATIONS permission not granted")
            return
        }

        val launchIntent = AppCoroutineScope.createMainActivityIntent(this).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_CLEAR_TOP or
                Intent.FLAG_ACTIVITY_SINGLE_TOP
        }

        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(this, CHANNEL_PARTNER_EVENTS_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(title)
            .setContentText(body)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_EVENT)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        NotificationManagerCompat.from(this).notify(NOTIFICATION_ID_PARTNER_ALERT, notification)
    }
}
