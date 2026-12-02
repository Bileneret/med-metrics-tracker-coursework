package com.bileneret.cycletracker.data

import android.content.Context
import android.util.Log
import com.google.firebase.firestore.CollectionReference
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.FirebaseFirestoreSettings
import com.google.firebase.firestore.PersistentCacheSettings
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.SetOptions
import com.google.firebase.firestore.Source
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.util.UUID
import com.bileneret.cycletracker.data.local.CycleDao
import com.bileneret.cycletracker.data.local.CycleDatabase
import com.bileneret.cycletracker.data.local.CycleEntity
import com.bileneret.cycletracker.data.local.DailyDocumentEntity
import com.bileneret.cycletracker.data.local.QuickEventEntity
import com.bileneret.cycletracker.data.local.SyncQueueEntity
import com.bileneret.cycletracker.data.local.UserCustomTagEntity
import com.bileneret.cycletracker.data.local.toDailyDocument
import com.bileneret.cycletracker.data.local.toEntity
import com.bileneret.cycletracker.data.local.toQuickEvent
import com.bileneret.cycletracker.data.model.log.BleedingIntensity
import com.bileneret.cycletracker.data.sync.SyncWorker
import com.bileneret.cycletracker.domain.contraception.CocRegimen
import com.bileneret.cycletracker.domain.empathy.ActiveNeedBeacon
import com.bileneret.cycletracker.domain.sanitizer.EdgeSanitizer
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.RequestBody.Companion.toRequestBody

/**
 * Базовий інтерфейс репозиторію для роботи з Firebase Firestore.
 * Підтримує структуру добових документів (DailyDocument), точкових подій (QuickEvent),
 * serverless-дій підтримки (SupportAction) і профілів пари (UserAccount).
 */
interface FirebaseRepository {

    // --- Керування профілем і зв'язуванням пари ---
    suspend fun saveUserAccount(user: UserAccount): Result<Unit>
    suspend fun getUserAccount(uid: String): Result<UserAccount?>
    fun observeUserAccount(uid: String): Flow<UserAccount?>
    fun updateCurrentUserRole(role: UserRole) {}
    suspend fun updateFcmToken(uid: String, token: String): Result<Unit>
    fun syncCurrentFcmToken() {}
    suspend fun linkCouple(uid: String, coupleId: String, role: UserRole): Result<Unit>
    suspend fun findGirlByInviteCode(inviteCode: String): Result<UserAccount?>
    suspend fun linkCoupleByInvite(girlUid: String, guyUid: String, pairId: String): Result<Unit>
    suspend fun unlinkCouple(currentUid: String, newInviteCodeForGirl: String): Result<Unit>
    fun observePartnerAccount(coupleId: String, currentUid: String): Flow<UserAccount?>
    suspend fun addCustomSymptom(uid: String, symptom: String): Result<Unit>
    suspend fun editCustomSymptom(uid: String, oldSymptom: String, newSymptom: String): Result<Unit> = Result.success(Unit)
    suspend fun removeCustomSymptom(uid: String, symptom: String): Result<Unit> = Result.success(Unit)
    suspend fun addCustomQuickEvent(uid: String, eventName: String): Result<Unit>

    // --- Документи дня (DailyDocument) ---
    suspend fun saveDailyDocument(pairId: String, doc: DailyDocument): Result<Unit>
    fun observeDailyDocument(pairId: String, date: String): Flow<DailyDocument?>
    fun observeDailyDocuments(pairId: String): Flow<List<DailyDocument>>
    suspend fun getDailyDocuments(pairId: String, limit: Long = 180): Result<List<DailyDocument>>
    suspend fun deleteDailyDocument(pairId: String, date: String): Result<Unit>
    suspend fun getPartnerSnapshot(
        pairId: String,
        dateStr: String
    ): Result<Pair<UserAccount?, DailyDocument?>> = Result.success(null to null)

    // --- Швидкі події (QuickEvent) ---
    suspend fun addQuickEvent(pairId: String, date: String, event: QuickEvent): Result<Unit>
    fun observeQuickEvents(pairId: String, date: String): Flow<List<QuickEvent>>

    // --- Підтримка партнера (Serverless Notifications через Firestore) ---
    fun observeSupportActions(pairId: String): Flow<List<SupportAction>>
    suspend fun markSupportActionRead(pairId: String, actionId: String): Result<Unit>

    // --- Синхронізація пари й SOS-маяків (Need Beacon) ---
    suspend fun sendNeedBeacon(pairId: String, beacon: ActiveNeedBeacon): Result<Unit> = Result.success(Unit)
    suspend fun resolveNeedBeacon(pairId: String): Result<Unit> = resolveNeedBeacon(pairId, null, null)
    /**
     * Закриває активний маяк. [expectedCreatedAtEpochMs] захищає від закриття новішого SOS
     * застарілим сповіщенням (SOS-01).
     */
    suspend fun resolveNeedBeacon(pairId: String, beaconId: String? = null, expectedCreatedAtEpochMs: Long? = null): Result<Unit> = Result.success(Unit)
    fun triggerSosPushNotification(targetFcmToken: String, title: String, body: String) {}
    fun observePair(pairId: String): Flow<PairData?> = kotlinx.coroutines.flow.flowOf(null)
    suspend fun updatePairCycleSummary(pairId: String, summary: PartnerCycleSummary): Result<Unit> = Result.success(Unit)

    // --- Черга офлайн-синхронізації ---
    fun observeFailedSyncCount(): Flow<Int>
    suspend fun retryFailedSync(): Int
    suspend fun retryFailedSyncs(): Int = retryFailedSync()
    /** Переводить FAILED-задачі з retryCount >= MAX_RETRIES у DEAD_LETTER (Bug 1.2). */
    suspend fun quarantineDeadLetterTasks(): Int
    /** Видаляє всі DEAD_LETTER задачі (для ручного очищення з UI). */
    suspend fun clearDeadLetterTasks(): Int
    /** Flow-лічильник DEAD_LETTER задач для відображення в UI. */
    fun observeDeadLetterCount(): Flow<Int>

    // --- Цикли й кастомні теги (Ізоляція черг синхронізації) ---
    suspend fun saveCycle(pairId: String, cycle: CycleEntity): Result<Unit> = Result.success(Unit)
    suspend fun saveCycle(cycle: CycleEntity): Result<Unit> = saveCycle("", cycle)
    suspend fun saveCustomTag(pairId: String, tag: UserCustomTagEntity): Result<Unit> = Result.success(Unit)
    suspend fun saveCustomTag(tag: UserCustomTagEntity): Result<Unit> = saveCustomTag("", tag)


    // --- Очищення локального кешу сесії та видалення акаунта ---
    fun getUserAccountLocal(uid: String): UserAccount? = null

    /**
     * 3A-02: читає профіль строго з хмари через `Source.SERVER`.
     * `Result.success(null)` означає підтверджену відсутність документа,
     * `Result.failure` — прочитати не вдалося (офлайн, таймаут, правила).
     * Викликаний код зобов'язаний розрізняти ці випадки й не писати дефолтний профіль поверх хмарного.
     */
    suspend fun getUserAccountFromCloud(uid: String): Result<UserAccount?> = getUserAccount(uid)

    /** SESS-01: кешує профіль лише на пристрої, без запису у Firestore. */
    fun cacheUserAccountLocal(user: UserAccount) {}

    /**
     * 3A-02: створює документ профілю лише за підтвердженої відсутності (транзакція).
     * Повертає `true`, якщо документ створено цим викликом, `false` — якщо він уже існував.
     */
    suspend fun createUserAccountIfAbsent(user: UserAccount): Result<Boolean> =
        saveUserAccount(user).map { true }

    fun clearAllLocalData()

    /**
     * DATA-02/DELETE-01: синхронний повний wipe локальних даних акаунта —
     * Room, in-memory профілі/пари/підтримка, зашифрований кеш профілів, listeners
     * і фонові задачі репозиторію. На відміну від [clearAllLocalData] очищає й профілі.
     */
    suspend fun wipeAllLocalData() { clearAllLocalData() }

    fun deleteUserLocalData(uid: String)

    /**
     * DELETE-01/3A-04/3B-03: видалення хмарних даних акаунта.
     * Помилка або недоступність мережі повертаються як [Result.failure] — викликаний код
     * не має права показувати успішне видалення без підтвердження.
     */
    suspend fun deleteAccountCloudData(uid: String, pairId: String? = null, inviteCode: String? = null): Result<Unit> =
        Result.failure(UnsupportedOperationException("Cloud account deletion is not implemented"))

    fun detachAllListeners() {}
}

/**
 * Реалізація FirebaseRepository на базі Firebase Firestore.
 */
class FirebaseRepositoryImpl(
    private val context: Context? = null,
    private val cycleDao: CycleDao? = context?.let { CycleDatabase.getDatabase(it).cycleDao() },
    private val firestore: FirebaseFirestore? = runCatching {
        FirebaseFirestore.getInstance().apply {
            firestoreSettings = FirebaseFirestoreSettings.Builder()
                .setLocalCacheSettings(PersistentCacheSettings.newBuilder().build())
                .build()
        }
    }.getOrNull(),
    private val sessionManager: SessionManager? = context?.let { SessionManager(it) } ?: SessionManager()
) : FirebaseRepository {

    companion object {
        private const val FCM_WORKER_URL = "https://cycletracker-fcm.sashabelik085.workers.dev"
        private const val COLLECTION_USERS = "users"
        private const val COLLECTION_INVITES = "invites"
        private const val COLLECTION_COUPLES = "couples"
        private const val COLLECTION_DAILY = "daily"
        private const val COLLECTION_EVENTS = "events"
        private const val COLLECTION_SUPPORT = "support_actions"
        private const val COLLECTION_CYCLES = "cycles"
        private const val COLLECTION_MEMBERS = "members"

        /** DELETE-01: верхня межа однієї batch-операції Firestore. */
        private const val DELETE_BATCH_SIZE = 400

        /** DELETE-01: повне видалення історії не повинно обриватися на повільній мережі. */
        private const val CLOUD_DELETE_TIMEOUT_MS = 90_000L

        /** DELETE-01: паралельні читання підколекцій днів. */
        private const val DELETE_CONCURRENCY = 4

        /** Допустимий формат інвайт-коду дівчини (Base62, рівно 6 символів). */
        private val INVITE_CODE_REGEX = Regex("^[0-9A-Za-z]{6}$")

        /** Канонічний id пари виду `pair_<код>` — з нього можна відновити інвайт-код. */
        private val PAIR_ID_WITH_CODE_REGEX = Regex("^pair_[0-9A-Za-z]{6}$")
    }

    private val fcmHttpClient by lazy { okhttp3.OkHttpClient() }

    private val sharedPrefs by lazy {
        context?.let { ctx ->
            runCatching {
                com.bileneret.cycletracker.data.security.createEncryptedPrefs(ctx, PREFS_PERSISTENT_USERS)
            }.getOrNull()
        }
    }

    internal var repoJob = SupervisorJob()
    internal var repoScope = CoroutineScope(repoJob + Dispatchers.IO)
    val serverTimeProvider = com.bileneret.cycletracker.data.security.ServerTimeProvider(
        isGhostModeProvider = { sessionManager?.isGhostMode() == true }
    )

    init {
        repoScope.launch {
            firestore?.let { serverTimeProvider.calibrate(it) }
        }
    }

    // Локальне in-memory сховище для користувачів, пар і serverless support actions
    internal val localUsers = java.util.concurrent.ConcurrentHashMap<String, UserAccount>()
    private val localUsersFlow = MutableStateFlow<Map<String, UserAccount>>(emptyMap())

    internal val localPairs = java.util.concurrent.ConcurrentHashMap<String, PairData>()
    private val localPairsFlow = MutableStateFlow<Map<String, PairData>>(emptyMap())
    private val shownBeaconNotificationIds = java.util.Collections.synchronizedSet(mutableSetOf<String>())

    private val activeListeners = java.util.concurrent.CopyOnWriteArrayList<com.google.firebase.firestore.ListenerRegistration>()

    private fun isGhostMode(): Boolean = sessionManager?.isGhostMode() == true

    /**
     * PATH-01/PAIR-01: єдине канонічне посилання на документ пари.
     * Колекція `pairs/{pairId}` закрита правилами (allow read, write: if false),
     * тому SOS-маяк і зріз циклу живуть у `couples/{pairId}`.
     */
    private fun pairDocumentRef(pairId: String): com.google.firebase.firestore.DocumentReference? =
        firestore?.collection(COLLECTION_COUPLES)?.document(pairId)

    /** Результат перевірки права на хмарний запис: очищений pairId і політика дівчини. */
    private data class CloudWriteContext(val pairId: String, val policy: SharingPolicy)

    /** Політика активного користувача; за відсутності профілю повертає null (fail-closed). */
    private suspend fun resolveActiveSharingPolicy(pairId: String): SharingPolicy? {
        val activeUid = runCatching { com.google.firebase.auth.FirebaseAuth.getInstance().currentUser?.uid }.getOrNull()
            ?: sessionManager?.getActiveUserId()?.takeIf { it != GHOST_USER_UID }

        if (!activeUid.isNullOrBlank()) {
            val cached = localUsers[activeUid]
                ?: sharedPrefs?.getString("user_$activeUid", null)?.let { deserializeUserAccount(it) }
            if (cached != null) return cached.sharingPolicy
            val remote = runCatching { getUserAccount(activeUid).getOrNull() }.getOrNull()
            if (remote != null) return remote.sharingPolicy
        }

        // Останній шанс: профіль дівчини цієї пари в локальному кеші.
        // Якщо політику підтвердити нічим — хмарний запис заборонено (POLICY-01).
        return localUsers.values
            .firstOrNull { SettingsManager.sanitizePairId(it.pairId) == pairId && it.isGirl }
            ?.sharingPolicy
    }

    /**
     * ZK-02/DATA-01/POLICY-01: єдиний шлюз хмарних записів приватних даних.
     *
     * Повертає null (дозволено писати лише локально), якщо:
     * - активний Ghost-режим;
     * - pairId порожній/невалідний після нормалізації;
     * - політику приватності отримати не вдалося (fail-closed, дефолт «нічого не шарити»);
     * - активний Emergency Mute за серверним часом.
     */
    private suspend fun cloudWriteContext(pairId: String): CloudWriteContext? {
        if (isGhostMode()) return null
        val cleanPairId = SettingsManager.sanitizePairId(pairId)
        if (cleanPairId.isEmpty()) return null
        // POLICY-01: за відсутності/пошкодження профілю політику не вгадуємо — хмарний
        // запис не виконується взагалі (fail-closed), дані залишаються в Room до наступного збереження.
        val policy = resolveActiveSharingPolicy(cleanPairId) ?: return null
        if (isEmergencyMuteActive(policy)) return null
        return CloudWriteContext(cleanPairId, policy)
    }

    /** Чи активний Emergency Mute. За непідтвердженого серверного часу — консервативно. */
    private fun isEmergencyMuteActive(policy: SharingPolicy): Boolean {
        val serverNow = if (serverTimeProvider.isServerTimeCalibrated) {
            serverTimeProvider.currentServerTimeMillis()
        } else {
            // Захисту від clock skew немає — вважаємо активним усе, що спливає не раніше за «зараз - допуск».
            System.currentTimeMillis() - SharingPolicy.CLOCK_SKEW_TOLERANCE_MS
        }
        return policy.isEmergencyMuteActive(currentServerTimeMillis = serverNow)
    }

    override fun detachAllListeners() {
        activeListeners.forEach { runCatching { it.remove() } }
        activeListeners.clear()
    }

    private val localSupportActions = java.util.concurrent.ConcurrentHashMap<String, MutableList<SupportAction>>() // pairId -> actions
    private val localSupportFlow = MutableStateFlow<Map<String, List<SupportAction>>>(emptyMap())

    @Volatile private var cachedUserRole: UserRole? = null
    private val settingsManager: SettingsManager? by lazy { context?.let { SettingsManager(it) } }

    override fun updateCurrentUserRole(role: UserRole) {
        cachedUserRole = role
    }

    private suspend fun isCurrentUserGuy(): Boolean {
        cachedUserRole?.let { return it == UserRole.GUY }

        val currentUid = sessionManager?.getActiveUserId().orEmpty()
        if (currentUid.isNotBlank()) {
            val user = localUsers[currentUid] ?: sharedPrefs?.getString("user_$currentUid", null)?.let { deserializeUserAccount(it) }
            if (user != null) {
                val role = user.userRole
                cachedUserRole = role
                return role == UserRole.GUY
            }
        }
        val singleUser = localUsers.values.singleOrNull()
        if (singleUser != null) {
            val role = singleUser.userRole
            cachedUserRole = role
            return role == UserRole.GUY
        }
        val ghost = sessionManager?.getGhostProfile()
        if (ghost != null) {
            val role = ghost.userRole
            cachedUserRole = role
            return role == UserRole.GUY
        }
        val dsRole = runCatching {
            settingsManager?.userRole?.firstOrNull()
        }.getOrNull()
        val role = dsRole?.let { UserRole.fromString(it) }
        if (role != null) {
            cachedUserRole = role
            return role == UserRole.GUY
        }
        return false
    }

    /** A6: uid активного користувача (Firebase Auth або локальна сесія), Ghost виключено. */
    private fun resolveActiveUid(): String? {
        val fromAuth = runCatching {
            com.google.firebase.auth.FirebaseAuth.getInstance().currentUser?.uid
        }.getOrNull()
        if (!fromAuth.isNullOrBlank()) return fromAuth
        val fromSession = runCatching { sessionManager?.getActiveUserId() }.getOrNull()
        return fromSession?.takeIf { it.isNotBlank() && it != GHOST_USER_UID }
    }

    /**
     * A6: роль активного користувача з локального кешу.
     * `null` — визначити не вдалося; у цьому разі поля, валідні лише для дівчини
     * (`girlUid`), не надсилаються: правила приймають запис і без них (fail-closed).
     */
    private fun resolveActiveRole(): UserRole? {
        val uid = resolveActiveUid() ?: return null
        localUsers[uid]?.let { return it.userRole }
        sharedPrefs?.getString("user_$uid", null)?.let { deserializeUserAccount(it) }?.let { return it.userRole }
        return null
    }

    init {
        sharedPrefs?.let { sp ->
            val editor = sp.edit()
            var needsCleanup = false

            for ((key, value) in sp.all) {
                if (key == "user_" || (key.startsWith("user_") && key.substring(5).isBlank())) {
                    editor.remove(key)
                    needsCleanup = true
                    continue
                }
                if (key.startsWith("user_") && value is String) {
                    deserializeUserAccount(value)?.let { user ->
                        if (user.uid.isNotBlank()) {
                            localUsers[user.uid] = user
                        } else {
                            editor.remove(key)
                            needsCleanup = true
                        }
                    }
                }
            }

            // Автоматична взаємна синхронізація пари (Self-healing reconciliation)
            for (user in localUsers.values.toList()) {
                val partnerUid = user.partnerUid
                if (!partnerUid.isNullOrBlank()) {
                    val partner = localUsers[partnerUid]
                    if (partner != null && partner.partnerUid != user.uid) {
                        partner.partnerUid = user.uid
                        if (!user.pairId.isNullOrBlank()) partner.pairId = user.pairId
                        editor.putString("user_${partner.uid}", partner.serializeToJson())
                        needsCleanup = true
                    }
                }
            }

            if (needsCleanup) {
                editor.apply()
            }

            if (localUsers.isNotEmpty()) {
                localUsersFlow.value = localUsers.toMap()
                val activeUid = sessionManager?.getActiveUserId().orEmpty()
                if (activeUid.isNotBlank()) {
                    localUsers[activeUid]?.let { cachedUserRole = it.userRole }
                }
            }
        }
    }

    // --- Серіалізація UserAccount ---
    // PROFILE-01/MDL-02: приватні копії серіалізаторів видалено. Єдине джерело правди —
    // top-level UserAccount.serializeToJson()/deserializeUserAccount() з UserAccount.kt.

    // ==================== UserAccount & Pairing ====================

    /**
     * SESS-01: локальний кеш профілю без мережевих викликів.
     * Використовується offline-гілками входу, де запис дефолтного профілю в хмару заборонено (3A-02).
     */
    override fun cacheUserAccountLocal(user: UserAccount) {
        if (user.uid.isBlank()) {
            Log.w("FirebaseRepository", "Ignored cacheUserAccountLocal with blank uid")
            return
        }
        localUsers[user.uid] = user
        localUsersFlow.value = localUsers.toMap()
        val activeUid = sessionManager?.getActiveUserId().orEmpty()
        if (activeUid.isBlank() || activeUid == user.uid) {
            cachedUserRole = user.userRole
        }

        val code = user.inviteCode
        sharedPrefs?.let { sp ->
            try {
                val editor = sp.edit()
                editor.putString("user_${user.uid}", user.serializeToJson())
                if (!code.isNullOrBlank()) {
                    editor.putString("code_$code", user.uid)
                }
                editor.apply()
            } catch (e: Exception) {
                Log.w("FirebaseRepository", "Failed to cache user profile locally: ${e.message}")
            }
        }
    }

    override suspend fun saveUserAccount(user: UserAccount): Result<Unit> = runCatching {
        if (user.uid.isBlank()) {
            Log.w("FirebaseRepository", "Ignored saveUserAccount with blank uid")
            return@runCatching
        }

        // A1: `createdAt` незмінний після першого створення `users/{uid}`.
        // Локально зафіксований час створення має приоритет над «свіжим» об'єктом профілю,
        // інакше онбординг (AuthViewModel -> PairingViewModel) перезаписує його і правило
        // firestore.rules:624 відхиляє весь запис із PERMISSION_DENIED.
        val existingCreatedAt = resolveExistingCreatedAt(user.uid)
        if (existingCreatedAt > 0L && existingCreatedAt != user.createdAt) {
            user.createdAt = existingCreatedAt
        }

        cacheUserAccountLocal(user)

        val code = user.inviteCode
        if (sessionManager?.isExplicitGhostMode() == true || user.uid == GHOST_USER_UID) {
            return@runCatching
        }

        // ZK-02: увімкнення режиму тиші зобов'язане негайно обірвати вже накопичену чергу
        // і затерти опубліковане зведення циклу. Режим тиші — налаштування дівчини.
        if (user.isGirl && isEmergencyMuteActive(user.sharingPolicy)) {
            clearPendingCloudPayloads(user)
        }

        val fs = firestore
        if (fs != null) {
            try {
                // ZK-01/3B-05: у відкритий документ користувачки не потрапляють сирі користувацькі
                // симптоми/події, дата останньої менструації й локальні content:// URI (B6-21).
                // A1: `createdAt` надсилається лише за підтвердженого створення документа.
                val includeCreatedAt = shouldSendCreatedAt(fs, user.uid, existingCreatedAt)
                fs.collection(COLLECTION_USERS)
                    .document(user.uid)
                    .set(buildPublicUserDocument(user, includeCreatedAt), SetOptions.merge())
                    .await()

                // A2: інвайт-документ оновлюється строго за state-machine firestore.rules
                // і НІКОЛИ не пишеться у вже зв'язаної дівчини (ACCEPTED -> ACCEPTED заборонено).
                syncGirlInviteDocument(fs, user, code)

                publishCoupleMember(user)
            } catch (e: Exception) {
                Log.w("FirebaseRepository", "Firestore cloud save warning/offline: ${e.message}")
                val msg = e.message.orEmpty()
                if (msg.contains("RESOURCE_EXHAUSTED", ignoreCase = true) ||
                    msg.contains("Quota exceeded", ignoreCase = true) ||
                    msg.contains("PERMISSION_DENIED", ignoreCase = true)) {
                    throw e
                }
            }
        }
    }

    /** A1: локально відома (уже зафіксована) позначка створення профілю. */
    private fun resolveExistingCreatedAt(uid: String): Long {
        val cached = localUsers[uid]
            ?: sharedPrefs?.getString("user_$uid", null)?.let { deserializeUserAccount(it) }
        return cached?.createdAt?.takeIf { it > 0L } ?: 0L
    }

    /**
     * A1: чи можна надіслати `createdAt` у `users/{uid}`.
     *
     * Правило незмінності застосовується лише до вже наявного документа, тому поле
     * надсилається виключно за ПІДТВЕРДЖЕНОГО створення. Якщо документ уже відомий
     * локально або стан прочитати не вдалося (офлайн/таймаут), поле не надсилається —
     * за `SetOptions.merge()` це зберігає серверне значення й завжди валідно
     * (правила допускають відсутність `createdAt`).
     */
    private suspend fun shouldSendCreatedAt(
        fs: FirebaseFirestore,
        uid: String,
        existingCreatedAt: Long
    ): Boolean {
        if (existingCreatedAt > 0L) return false
        val snapshot = runCatching {
            withTimeoutOrNull(2_000L) {
                fs.collection(COLLECTION_USERS).document(uid).get(Source.SERVER).await()
            }
        }.getOrNull()
        return snapshot?.exists() == false
    }

    /**
     * A2: синхронізація `invites/{code}` без порушення state-machine firestore.rules.
     *
     * - Зв'язана дівчина (`partnerUid` заповнений) не пише інвайт взагалі: він уже `ACCEPTED`,
     *   а перехід `ACCEPTED -> ACCEPTED` правилами заборонено.
     * - Незв'язана дівчина створює `PENDING`-документ один раз (з `createdAt`) і оновлює
     *   лише allowlist-поля; під час update `createdAt` НЕ передається (поле незмінне).
     * - Документи в статусах `ACCEPTED`/`REVOKED` не чіпаються.
     */
    private suspend fun syncGirlInviteDocument(fs: FirebaseFirestore, user: UserAccount, rawCode: String?) {
        val code = rawCode?.trim().orEmpty()
        if (code.isEmpty() || user.role != UserRole.GIRL.name) return
        if (!user.partnerUid.isNullOrBlank()) return
        if (!INVITE_CODE_REGEX.matches(code)) return

        val inviteRef = fs.collection(COLLECTION_INVITES).document(code)
        val payload = mutableMapOf<String, Any?>(
            "code" to code,
            "girlUid" to user.uid,
            "girlName" to user.firstName,
            "pairId" to SettingsManager.sanitizePairId(user.pairId).ifEmpty { "pair_$code" },
            "status" to "PENDING"
        )

        try {
            val snapshot = withTimeoutOrNull(4_000L) { inviteRef.get(Source.SERVER).await() }
            val now = System.currentTimeMillis()
            when {
                snapshot == null -> Log.d(
                    "FirebaseRepository",
                    "invites/$code state unknown (offline); invite sync skipped"
                )
                !snapshot.exists() -> inviteRef.set(
                    payload + mapOf("createdAt" to now, "updatedAt" to now),
                    SetOptions.merge()
                ).await()
                snapshot.getString("status") == "PENDING" && snapshot.getString("girlUid") == user.uid ->
                    inviteRef.set(payload + mapOf("updatedAt" to now), SetOptions.merge()).await()
                else -> Log.d(
                    "FirebaseRepository",
                    "invites/$code is ${snapshot.getString("status")}; leaving it untouched"
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Інвайт не повинен блокувати публікацію профілю й member-зрізу пари: логуємо й ідемо далі.
            Log.w("FirebaseRepository", "invite sync skipped for $code: ${e.message}")
        }
    }

    /**
     * Публічний документ `users/{uid}`: без сирих симптомів, кастомних подій,
     * дати останньої менструації й локальних content:// URI.
     * Поля з приватними значеннями явно видаляються, щоб старі вивантаження не залишалися в хмарі.
     *
     * @param includeCreatedAt A1: під час update поле незмінне й передаватися не повинно.
     */
    internal fun buildPublicUserDocument(
        user: UserAccount,
        includeCreatedAt: Boolean = user.createdAt > 0L
    ): Map<String, Any?> {
        val payload = mutableMapOf<String, Any?>(
            "uid" to user.uid,
            "email" to user.email,
            "role" to user.role,
            "firstName" to user.firstName,
            "lastName" to user.lastName,
            "age" to user.age,
            "birthDate" to user.birthDate,
            "inviteCode" to user.inviteCode,
            "pairId" to SettingsManager.sanitizePairId(user.pairId).ifEmpty { null },
            "partnerUid" to user.partnerUid,
            "isOnboardingCompleted" to user.isOnboardingCompleted,
            "averageCycleLength" to user.averageCycleLength,
            "averagePeriodLength" to user.averagePeriodLength,
            "sharingPolicy" to cloudSharingPolicyMap(user.sharingPolicy),
            "isPcosMode" to user.isPcosMode,
            "isContraceptiveMode" to user.isContraceptiveMode,
            "cocRegimen" to user.cocRegimen,
            // Легаси-профіль без createdAt не повинен затирати серверний час створення
            // (правила вимагають незмінності createdAt після першого створення документа).
            "updatedAt" to user.updatedAt.takeIf { it > 0L }.let { it ?: System.currentTimeMillis() }
        )
        if (includeCreatedAt && user.createdAt > 0L) {
            payload["createdAt"] = user.createdAt
        }
        if (!user.fcmToken.isNullOrBlank()) {
            payload["fcmToken"] = user.fcmToken
        }
        if (user.avatarUri.startsWith("content://") || user.avatarUri.isBlank()) {
            payload["avatarUri"] = FieldValue.delete()
        } else {
            payload["avatarUri"] = user.avatarUri
        }
        payload["customSymptoms"] = FieldValue.delete()
        payload["customQuickEvents"] = FieldValue.delete()
        payload["lastPeriodDate"] = FieldValue.delete()
        return payload
    }

    /**
     * Політика для хмари: лише ключі, дозволені firestore.rules.
     * shareHabits обов'язковий у хмарній копії: інакше партнер не дізнається,
     * чи дозволені вода й звички, і матриця приватності розійдеться з локальною.
     */
    private fun cloudSharingPolicyMap(policy: SharingPolicy): Map<String, Any?> = mapOf(
        "sharePhase" to policy.sharePhase,
        "shareEnergy" to policy.shareEnergy,
        "sharePain" to policy.sharePain,
        "sharePills" to policy.sharePills,
        "shareSymptoms" to policy.shareSymptoms,
        "shareNotes" to policy.shareNotes,
        "shareMood" to policy.shareMood,
        "shareSleep" to policy.shareSleep,
        "shareBbt" to policy.shareBbt,
        "shareHabits" to policy.shareHabits,
        "emergencyMuteUntil" to policy.emergencyMuteUntil
    )

    /**
     * Зворотний розбір політики з публічного зрізу учасника пари.
     * Будь-який відсутній прапорець трактується як `false` (fail-closed):
     * неповний документ не повинен розкривати дані партнеру.
     */
    private fun sharingPolicyFromMemberMap(raw: Any?): SharingPolicy? {
        val map = raw as? Map<*, *> ?: return null
        fun flag(key: String): Boolean = map[key] as? Boolean ?: false
        return SharingPolicy(
            sharePhase = flag("sharePhase"),
            shareEnergy = flag("shareEnergy"),
            sharePain = flag("sharePain"),
            sharePills = flag("sharePills"),
            shareSymptoms = flag("shareSymptoms"),
            shareNotes = flag("shareNotes"),
            shareMood = flag("shareMood"),
            shareSleep = flag("shareSleep"),
            shareBbt = flag("shareBbt"),
            shareHabits = flag("shareHabits"),
            emergencyMuteUntil = (map["emergencyMuteUntil"] as? Number)?.toLong() ?: 0L
        )
    }

    /**
     * Публічний зріз учасника пари в `couples/{pairId}/members/{uid}`.
     * Поля обмежені allowlist правил Firestore; fcmToken не затирається під час merge,
     * якщо новий токен порожній (B6-21).
     *
     * sharingPolicy і режим КОК публікуються тут, бо `users/{uid}` строго
     * owner-only: без них екран партнера не може застосувати матрицю приватності.
     */
    private suspend fun publishCoupleMember(user: UserAccount) {
        val fs = firestore ?: return
        val cleanPairId = SettingsManager.sanitizePairId(user.pairId)
        val payload = buildCoupleMemberPayload(user) ?: return
        runCatching {
            fs.collection(COLLECTION_COUPLES).document(cleanPairId)
                .collection(COLLECTION_MEMBERS).document(user.uid)
                .set(payload, SetOptions.merge())
                .await()
        }.onFailure {
            Log.w("FirebaseRepository", "publishCoupleMember deferred: ${it.message}")
        }
    }

    /**
     * A6: payload `couples/{pairId}/members/{uid}` строго під allowlist і діапазони
     * `isValidCoupleMember` (firestore.rules:585-607), щоб виключити тихий `PERMISSION_DENIED`:
     * - `cocRegimen` — лише канонічне ім'я [CocRegimen] (інакше `SCHEME_21_7`);
     * - `averageCycleLength` — 15..90, `averagePeriodLength` — 1..15;
     * - `updatedAt` — завжди валідний epoch ms (> 0);
     * - `createdAt` у member-документ не входить взагалі.
     *
     * @return `null`, якщо публікувати нічого (немає пари/partnerUid/uid).
     */
    internal fun buildCoupleMemberPayload(user: UserAccount): Map<String, Any?>? {
        val cleanPairId = SettingsManager.sanitizePairId(user.pairId)
        if (cleanPairId.isEmpty() || user.partnerUid.isNullOrBlank() || user.uid.isBlank()) return null

        val payload = mutableMapOf<String, Any?>(
            "uid" to user.uid,
            "role" to user.role,
            "firstName" to user.firstName,
            "updatedAt" to user.updatedAt.takeIf { it > 0L }.let { it ?: System.currentTimeMillis() },
            "sharingPolicy" to cloudSharingPolicyMap(user.sharingPolicy),
            "isPcosMode" to user.isPcosMode,
            "isContraceptiveMode" to user.isContraceptiveMode,
            "cocRegimen" to CocRegimen.fromString(user.cocRegimen).name,
            "averageCycleLength" to user.averageCycleLength.coerceIn(15, 90),
            "averagePeriodLength" to user.averagePeriodLength.coerceIn(1, 15)
        )
        if (user.avatarUri.isNotBlank() && !user.avatarUri.startsWith("content://")) {
            payload["avatarUri"] = user.avatarUri
        }
        if (!user.fcmToken.isNullOrBlank()) {
            payload["fcmToken"] = user.fcmToken
        }
        return payload
    }

    /**
     * Безпечна десеріалізація профілю з `users/{uid}`.
     *
     * `toObject(UserAccount::class.java)` падає з NPE, якщо в документі non-null поле
     * записано як `null` (наприклад, документ створено вручну в консолі Firebase).
     * Тому читаємо поля вручну: кожне значення отримує fail-safe дефолт моделі,
     * а відсутній документ повертає `null`.
     */
    private fun userAccountFromDoc(doc: DocumentSnapshot, fallbackUid: String = doc.id): UserAccount? {
        if (!doc.exists()) return null
        val policy = sharingPolicyFromMemberMap(doc.get("sharingPolicy")) ?: SharingPolicy()
        return UserAccount(
            uid = doc.getString("uid").orEmpty().ifBlank { fallbackUid },
            email = doc.getString("email").orEmpty(),
            role = doc.getString("role") ?: UserRole.GIRL.name,
            firstName = doc.getString("firstName").orEmpty(),
            lastName = doc.getString("lastName").orEmpty(),
            age = (doc.getLong("age") ?: 0L).toInt(),
            birthDate = doc.getString("birthDate"),
            avatarUri = doc.getString("avatarUri").orEmpty(),
            inviteCode = doc.getString("inviteCode"),
            pairId = doc.getString("pairId"),
            partnerUid = doc.getString("partnerUid"),
            isOnboardingCompleted = doc.getBoolean("isOnboardingCompleted") ?: false,
            fcmToken = doc.getString("fcmToken"),
            customSymptoms = (doc.get("customSymptoms") as? List<*>)?.filterIsInstance<String>() ?: emptyList(),
            customQuickEvents = (doc.get("customQuickEvents") as? List<*>)?.filterIsInstance<String>() ?: emptyList(),
            lastPeriodDate = doc.getString("lastPeriodDate").orEmpty(),
            averageCycleLength = (doc.getLong("averageCycleLength") ?: 28L).toInt(),
            averagePeriodLength = (doc.getLong("averagePeriodLength") ?: 5L).toInt(),
            sharingPolicy = policy,
            isPcosMode = doc.getBoolean("isPcosMode") ?: false,
            isContraceptiveMode = doc.getBoolean("isContraceptiveMode") ?: false,
            cocRegimen = doc.getString("cocRegimen") ?: "SCHEME_21_7",
            createdAt = doc.getLong("createdAt") ?: System.currentTimeMillis(),
            updatedAt = doc.getLong("updatedAt") ?: System.currentTimeMillis()
        )
    }

    /**
     * Партнерський акаунт із публічного member-документа.
     * Відсутні поля приватності дають fail-closed політику: партнер не повинен
     * отримувати доступ до даних лише тому, що документ неповний або застарів.
     */
    private fun accountFromMemberDoc(
        doc: DocumentSnapshot,
        memberUid: String,
        pairId: String,
        currentUid: String
    ): UserAccount = UserAccount(
        uid = memberUid,
        role = doc.getString("role") ?: UserRole.GIRL.name,
        firstName = doc.getString("firstName").orEmpty(),
        avatarUri = doc.getString("avatarUri").orEmpty(),
        fcmToken = doc.getString("fcmToken"),
        pairId = pairId,
        partnerUid = currentUid,
        isOnboardingCompleted = true,
        sharingPolicy = sharingPolicyFromMemberMap(doc.get("sharingPolicy"))
            ?: SharingPolicy.failClosed(),
        isPcosMode = doc.getBoolean("isPcosMode") ?: false,
        isContraceptiveMode = doc.getBoolean("isContraceptiveMode") ?: false,
        cocRegimen = doc.getString("cocRegimen") ?: "SCHEME_21_7",
        averageCycleLength = (doc.getLong("averageCycleLength") ?: 28L).toInt(),
        averagePeriodLength = (doc.getLong("averagePeriodLength") ?: 5L).toInt(),
        updatedAt = doc.getLong("updatedAt") ?: 0L
    )

    /**
     * ZK-02: очищення очікуваних хмарних payload'ів щоденника/циклів і публічно опублікованого
     * зведення циклу під час увімкнення Emergency Mute. Локальні дані не зачіпаються.
     */
    private suspend fun clearPendingCloudPayloads(user: UserAccount) {
        runCatching { cycleDao?.clearSyncQueue() }
        val cleanPairId = SettingsManager.sanitizePairId(user.pairId)
        if (cleanPairId.isEmpty()) return
        val fs = firestore ?: return
        runCatching {
            // SOS-маяк навмисно не чіпаємо: режим тиші приховує щоденник, але не повинен
            // вимикати канал екстреної допомоги партнеру.
            pairDocumentRef(cleanPairId)?.set(
                mapOf(
                    "cycleSummary" to FieldValue.delete(),
                    "updatedAt" to System.currentTimeMillis()
                ),
                SetOptions.merge()
            )?.await()
        }.onFailure {
            Log.w("FirebaseRepository", "Mute wipe of couple summary failed: ${it.message}")
        }
        localPairs[cleanPairId]?.let { pair ->
            localPairs[cleanPairId] = pair.copy(cycleSummary = null, cycleSummaryMap = null)
            localPairsFlow.value = localPairs.toMap()
        }
    }

    override suspend fun getUserAccount(uid: String): Result<UserAccount?> = runCatching {
        if (uid.isBlank()) return@runCatching null
        val fs = firestore
        var result: UserAccount? = null
        if (fs != null) {
            try {
                result = withTimeoutOrNull(5_000L) {
                    val snapshot = fs.collection(COLLECTION_USERS).document(uid).get().await()
                    userAccountFromDoc(snapshot)
                }
            } catch (e: Exception) {
                Log.w("FirebaseRepository", "Firestore getUserAccount offline: ${e.message}")
            }
        }
        val local = localUsers[uid] ?: sharedPrefs?.getString("user_$uid", null)?.let { deserializeUserAccount(it) }
        val chosen = if (local != null && result != null) {
            if ((!local.partnerUid.isNullOrBlank() && result.partnerUid.isNullOrBlank()) || local.updatedAt >= result.updatedAt) {
                local
            } else {
                // ZK-01: хмарний профіль не містить сирих симптомів — не затираємо локальні.
                preserveLocalPrivateProfile(local, result)
            }
        } else {
            result ?: local
        }
        if (chosen != null && chosen.uid.isNotBlank()) {
            localUsers[chosen.uid] = chosen
            val currentActiveUid = sessionManager?.getActiveUserId().orEmpty()
            if (currentActiveUid.isBlank() || currentActiveUid == chosen.uid) {
                cachedUserRole = chosen.userRole
            }
        }
        chosen
    }

    /**
     * 3A-02: строге читання з хмари. Кеш Firestore не використовується (`Source.SERVER`),
     * тому офлайн-запуск дає failure, а не «профілю немає».
     */
    override suspend fun getUserAccountFromCloud(uid: String): Result<UserAccount?> {
        if (uid.isBlank()) return Result.success(null)
        val fs = firestore
            ?: return Result.failure(IllegalStateException("Firestore недоступний: профіль неможливо підтвердити"))

        return try {
            val snapshot = fs.collection(COLLECTION_USERS).document(uid).get(Source.SERVER).await()
            val remote = userAccountFromDoc(snapshot)
            if (remote == null) {
                Result.success(null)
            } else {
                // Зберігаємо попередній приоритет локальних змін (partnerUid/updatedAt),
                // але лише після підтвердженого успішного читання хмари.
                val chosen = choosePreferredAccount(getUserAccountLocal(uid), remote) ?: remote
                cacheUserAccountLocal(chosen)
                Result.success(chosen)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("FirebaseRepository", "getUserAccountFromCloud failed", e)
            Result.failure(e)
        }
    }

    /**
     * 3A-02: створення профілю лише за підтвердженої відсутності документа.
     * Транзакція захищає від гонки між двома пристроями: наявний профіль не перезаписується.
     */
    override suspend fun createUserAccountIfAbsent(user: UserAccount): Result<Boolean> {
        if (user.uid.isBlank()) {
            return Result.failure(IllegalArgumentException("Порожній uid профілю"))
        }
        cacheUserAccountLocal(user)

        if (sessionManager?.isExplicitGhostMode() == true || user.uid == GHOST_USER_UID) {
            return Result.success(true)
        }

        val fs = firestore
            ?: return Result.failure(IllegalStateException("Firestore недоступний: профіль неможливо створити"))

        return try {
            val created = fs.runTransaction { transaction ->
                val ref = fs.collection(COLLECTION_USERS).document(user.uid)
                val snapshot = transaction.get(ref)
                if (snapshot.exists()) {
                    false
                } else {
                    // ZK-01: навіть перший документ профілю не містить сирих симптомів і дат.
                    // A1: `createdAt` фіксується рівно один раз — під час створення документа.
                    transaction.set(ref, buildPublicUserDocument(user, includeCreatedAt = true), SetOptions.merge())
                    true
                }
            }.await()
            Result.success(created)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("FirebaseRepository", "createUserAccountIfAbsent failed: ${e.message}")
            Result.failure(e)
        }
    }

    private fun choosePreferredAccount(local: UserAccount?, remote: UserAccount?): UserAccount? {
        return when {
            local != null && remote != null -> {
                if ((!local.partnerUid.isNullOrBlank() && remote.partnerUid.isNullOrBlank()) ||
                    local.updatedAt >= remote.updatedAt
                ) {
                    local
                } else {
                    preserveLocalPrivateProfile(local, remote)
                }
            }
            else -> remote ?: local
        }
    }

    /**
     * ZK-01/ZK-03: приватні поля профілю (сирі симптоми, кастомні події, дата останньої
     * менструації) не публікуються в хмару, тому хмарна копія не повинна їх затирати.
     */
    private fun preserveLocalPrivateProfile(local: UserAccount, remote: UserAccount): UserAccount =
        remote.copy(
            customSymptoms = remote.customSymptoms.ifEmpty { local.customSymptoms },
            customQuickEvents = remote.customQuickEvents.ifEmpty { local.customQuickEvents },
            lastPeriodDate = remote.lastPeriodDate.ifBlank { local.lastPeriodDate }
        )

    override fun getUserAccountLocal(uid: String): UserAccount? {
        if (uid.isBlank()) return null
        return localUsers[uid] ?: sharedPrefs?.getString("user_$uid", null)?.let { deserializeUserAccount(it) }
    }

    override fun observeUserAccount(uid: String): Flow<UserAccount?> {
        if (uid.isBlank()) return kotlinx.coroutines.flow.flowOf(null)
        val fs = firestore
        if (fs == null) {
            return localUsersFlow.map { it[uid] }.distinctUntilChanged()
        }

        return callbackFlow {
            // Єдине джерело правди: локальний StateFlow користувачів
            val localJob = repoScope.launch {
                localUsersFlow.map { it[uid] }.distinctUntilChanged().collect { user ->
                    send(user)
                }
            }

            // Фоновий слухач хмарних оновлень: оновлює лише localUsers, ніколи не шле напряму
            val registration = try {
                if (isGhostMode() || uid.isBlank() || uid.contains("local_ghost")) null else {
                    fs.collection(COLLECTION_USERS)
                        .document(uid)
                        .addSnapshotListener { snapshot, error ->
                            if (error != null) {
                                Log.w("FirebaseRepository", "Firestore observe listener warning: ${error.message}")
                                return@addSnapshotListener
                            }
                            if (snapshot == null || !snapshot.exists()) return@addSnapshotListener
                            if (snapshot.metadata.hasPendingWrites()) return@addSnapshotListener
                            val remoteUser = userAccountFromDoc(snapshot)
                            if (remoteUser != null && remoteUser.uid.isNotBlank()) {
                                val local = localUsers[uid]
                                val isLocalPaired = local != null && !local.partnerUid.isNullOrBlank()
                                val isRemotePaired = !remoteUser.partnerUid.isNullOrBlank()

                                // КРИТИЧНО: застарілий знімок з офлайн-кешу без партнера НЕ повинен затирати наявну пару
                                if (isLocalPaired && !isRemotePaired && remoteUser.updatedAt <= local.updatedAt) {
                                    return@addSnapshotListener
                                }

                                // Оновлюємо локальний стан лише якщо дані строго новіші або локальних немає
                                val shouldUpdate = (local == null) || (remoteUser.updatedAt > local.updatedAt)
                                if (shouldUpdate) {
                                    val mergedRemote = local?.let { preserveLocalPrivateProfile(it, remoteUser) } ?: remoteUser
                                    localUsers[mergedRemote.uid] = mergedRemote
                                    sharedPrefs?.edit()?.putString("user_${mergedRemote.uid}", mergedRemote.serializeToJson())?.apply()
                                    localUsersFlow.value = localUsers.toMap()
                                    val activeUid = sessionManager?.getActiveUserId().orEmpty()
                                    if (activeUid.isBlank() || activeUid == mergedRemote.uid) {
                                        cachedUserRole = mergedRemote.userRole
                                    }
                                }
                            }
                        }
                }
            } catch (e: Exception) {
                null
            }
            registration?.let { activeListeners.add(it) }

            awaitClose {
                localJob.cancel()
                registration?.let {
                    activeListeners.remove(it)
                    it.remove()
                }
            }
        }.distinctUntilChanged()
    }

    override suspend fun updateFcmToken(uid: String, token: String): Result<Unit> = runCatching {
        if (uid.isBlank() || token.isBlank()) return@runCatching
        // CRIT-04/A6: Ghost-режим і службовий uid не мають хмарного каналу доставки.
        if (isGhostMode() || uid == GHOST_USER_UID) return@runCatching

        val now = System.currentTimeMillis()
        val localUser = localUsers[uid]
            ?: sharedPrefs?.getString("user_$uid", null)?.let { deserializeUserAccount(it) }
        localUser?.let {
            it.fcmToken = token
            localUsers[uid] = it
            localUsersFlow.value = localUsers.toMap()
            sharedPrefs?.edit()?.putString("user_$uid", it.serializeToJson())?.apply()
        }

        val fs = firestore
        if (fs == null) return@runCatching

        // A6: update() замість set(merge). Правила не дозволяють create без uid/role/updatedAt,
        // тому на новому акаунті ловимо NOT_FOUND і чекаємо saveUserAccount().
        try {
            fs.collection(COLLECTION_USERS).document(uid)
                .update(mapOf("fcmToken" to token, "updatedAt" to now))
                .await()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val isNotFound = (e is FirebaseFirestoreException &&
                e.code == FirebaseFirestoreException.Code.NOT_FOUND) ||
                e.message?.contains("NOT_FOUND", ignoreCase = true) == true ||
                e.message?.contains("No document to update", ignoreCase = true) == true
            if (!isNotFound) {
                Log.w("FirebaseRepository", "updateFcmToken failed: ${e.message}")
                throw e
            }
            Log.d("FirebaseRepository", "updateFcmToken: users/{uid} not created yet; saveUserAccount will persist token")
        }

        // КРИТИЧНО для SOS-пушів: sendNeedBeacon() читає токен партнера з
        // couples/{pairId}/members/{uid} (users/{uid} закритий owner-only правилами).
        localUsers[uid]?.let { publishCoupleMember(it) }
    }

    override fun syncCurrentFcmToken() {
        val currentUid = sessionManager?.getActiveUserId() ?: return
        // A6/CRIT-04: у Ghost-режимі та для службового профілю хмарної доставки немає.
        if (currentUid.isBlank() || currentUid == GHOST_USER_UID || isGhostMode()) return
        com.google.firebase.messaging.FirebaseMessaging.getInstance().token
            .addOnSuccessListener { token ->
                if (!token.isNullOrBlank()) {
                    repoScope.launch(Dispatchers.IO) {
                        val result = updateFcmToken(currentUid, token)
                        // MISC-02: ніколи не логуємо сам токен і не повідомляємо про успіх без перевірки.
                        if (result.isSuccess) {
                            android.util.Log.d("FCM_TOKEN_SYNC", "FCM token synced to Firestore")
                        } else {
                            android.util.Log.w("FCM_TOKEN_SYNC", "FCM token sync failed")
                        }
                    }
                }
            }
            .addOnFailureListener { e ->
                android.util.Log.e("FCM_TOKEN_SYNC", "Failed to retrieve FCM token", e)
            }
    }

    override suspend fun linkCouple(uid: String, coupleId: String, role: UserRole): Result<Unit> = runCatching {
        val activeUid = sessionManager?.getActiveUserId().orEmpty()
        if (activeUid.isBlank() || activeUid == uid) {
            cachedUserRole = role
        }
        val cleanPairId = SettingsManager.sanitizePairId(coupleId)
        val fs = firestore
        if (fs != null) {
            // PAIR-03: у моделі поле називається pairId; запис coupleId хмарний профіль не оновлював.
            fs.collection(COLLECTION_USERS).document(uid)
                .set(
                    mapOf(
                        "pairId" to cleanPairId.ifEmpty { null },
                        "role" to role.name,
                        "updatedAt" to System.currentTimeMillis()
                    ),
                    SetOptions.merge()
                ).await()
        }
        localUsers[uid]?.let {
            it.pairId = cleanPairId.ifEmpty { null }
            it.role = role.name
            localUsersFlow.value = localUsers.toMap()
        }
    }

    override suspend fun findGirlByInviteCode(inviteCode: String): Result<UserAccount?> = runCatching {
        val cleanCode = inviteCode.trim().replace(" ", "")
        if (cleanCode.length != 6) return@runCatching null

        // 1. Швидкий локальний пошук у пам'яті (< 1 мс).
        // PAIR-02: уже зв'язана дівчина за старим кодом недоступна.
        var candidate = localUsers.values.firstOrNull {
            it.uid.isNotBlank() && it.role == UserRole.GIRL.name && it.inviteCode == cleanCode &&
                it.partnerUid.isNullOrBlank()
        }

        // 2. Локальний пошук у постійному сховищі SharedPreferences
        if (candidate == null) {
            sharedPrefs?.let { sp ->
                val directUid = sp.getString("code_$cleanCode", null)
                if (!directUid.isNullOrBlank()) {
                    val userStr = sp.getString("user_$directUid", null)
                    if (userStr != null) {
                        val user = deserializeUserAccount(userStr)
                        if (user != null && user.uid.isNotBlank() && user.role == UserRole.GIRL.name) {
                            localUsers[user.uid] = user
                            candidate = user
                        }
                    }
                }
                if (candidate == null) {
                    for ((key, value) in sp.all) {
                        if (key.startsWith("user_") && key != "user_" && value is String) {
                            val user = deserializeUserAccount(value)
                            if (user != null && user.uid.isNotBlank() && user.role == UserRole.GIRL.name && user.inviteCode == cleanCode) {
                                localUsers[user.uid] = user
                                candidate = user
                                break
                            }
                        }
                    }
                }
            }
        }

        if (candidate != null) {
            return@runCatching candidate
        }

        // 3. Пошук у хмарному Firestore (за відсутності в локальній пам'яті)
        val fs = firestore
        if (fs != null) {
            // Ешелон 3.1: Прямий пошук O(1) у виділеній колекції invites за точним Base62 ID документа
            var girlFromInvite: UserAccount? = null
            try {
                val inviteDoc = withTimeoutOrNull(4_000L) {
                    val directDoc = fs.collection(COLLECTION_INVITES).document(cleanCode).get().await()
                    if (directDoc.exists()) directDoc else null
                }

                if (inviteDoc != null && inviteDoc.exists()) {
                    val girlUid = inviteDoc.getString("girlUid").orEmpty()
                    val girlName = inviteDoc.getString("girlName").orEmpty()
                    val pairId = inviteDoc.getString("pairId") ?: "pair_$cleanCode"
                    val originalCode = inviteDoc.getString("code") ?: cleanCode
                    // PAIR-02: відкликаний або вже прийнятий іншим партнером код не працює.
                    val status = inviteDoc.getString("status").orEmpty()
                    val inviteGuyUid = inviteDoc.getString("guyUid").orEmpty()
                    val currentUid = sessionManager?.getActiveUserId().orEmpty()
                    val isUsable = status.equals("PENDING", ignoreCase = true) || status.isBlank() ||
                        (status.equals("ACCEPTED", ignoreCase = true) && inviteGuyUid.isNotBlank() && inviteGuyUid == currentUid)

                    if (isUsable && girlUid.isNotBlank()) {
                        val fullUser = try {
                            withTimeoutOrNull(3_000L) {
                                val userDoc = fs.collection(COLLECTION_USERS).document(girlUid).get().await()
                                userAccountFromDoc(userDoc, girlUid)
                            }
                        } catch (_: Exception) {
                            null
                        }

                        girlFromInvite = fullUser ?: UserAccount(
                            uid = girlUid,
                            firstName = girlName,
                            role = UserRole.GIRL.name,
                            inviteCode = originalCode,
                            pairId = pairId,
                            isOnboardingCompleted = true
                        )
                    }
                }
            } catch (e: Exception) {
                Log.w("FirebaseRepository", "Firestore inviteDoc lookup error: ${e.message}")
                val msg = e.message.orEmpty()
                if (msg.contains("Cloud Firestore API has not been used", ignoreCase = true) ||
                    msg.contains("is disabled", ignoreCase = true) ||
                    msg.contains("RESOURCE_EXHAUSTED", ignoreCase = true) ||
                    msg.contains("Quota exceeded", ignoreCase = true)) {
                    throw e
                }
            }

            if (girlFromInvite != null) {
                localUsers[girlFromInvite.uid] = girlFromInvite
                localUsersFlow.value = localUsers.toMap()
                sharedPrefs?.edit()?.putString("user_${girlFromInvite.uid}", girlFromInvite.serializeToJson())
                    ?.putString("code_$cleanCode", girlFromInvite.uid)
                    ?.apply()
                return@runCatching girlFromInvite
            }

            // A6: пошук по колекції `users` (whereEqualTo("inviteCode", ...)) видалено —
            // firestore.rules:616 забороняє list на users (allow list: if false), через що
            // неіснуючий/відкликаний код давав PERMISSION_DENIED замість «Код не знайдено».
            // Єдине джерело — `invites/{code}` (Ешелон 3.1 вище).
        }

        null
    }

    override suspend fun linkCoupleByInvite(girlUid: String, guyUid: String, pairId: String): Result<Unit> = runCatching {
        val cleanPairId = SettingsManager.sanitizePairId(pairId)
        if (girlUid.isBlank() || guyUid.isBlank() || cleanPairId.isEmpty()) {
            throw IllegalArgumentException("UIDs and pairId must not be blank")
        }
        require(girlUid != guyUid) { "Користувач не може утворити пару із самим собою" }

        var girl = localUsers[girlUid] ?: sharedPrefs?.getString("user_$girlUid", null)?.let { deserializeUserAccount(it) }
        var guy = localUsers[guyUid] ?: sharedPrefs?.getString("user_$guyUid", null)?.let { deserializeUserAccount(it) }

        val fs = firestore
        if (girl == null && fs != null) {
            try {
                withTimeoutOrNull(4_000L) {
                    val doc = fs.collection(COLLECTION_USERS).document(girlUid).get().await()
                    girl = userAccountFromDoc(doc, girlUid)
                }
            } catch (e: Exception) {
                Log.w("FirebaseRepository", "Firestore fetch girl for link error: ${e.message}")
            }
        }
        if (guy == null && fs != null) {
            try {
                withTimeoutOrNull(4_000L) {
                    val doc = fs.collection(COLLECTION_USERS).document(guyUid).get().await()
                    guy = userAccountFromDoc(doc, guyUid)
                }
            } catch (e: Exception) {
                Log.w("FirebaseRepository", "Firestore fetch guy for link error: ${e.message}")
            }
        }

        val girlBase = girl ?: UserAccount(uid = girlUid, role = UserRole.GIRL.name)
        val guyBase = guy ?: UserAccount(uid = guyUid, role = UserRole.GUY.name)

        if (girlBase.partnerUid != null && girlBase.partnerUid != guyUid && girlBase.partnerUid?.isNotBlank() == true) {
            throw IllegalStateException("Партнерка вже перебуває в парі з іншим користувачем.")
        }
        if (guyBase.partnerUid != null && guyBase.partnerUid != girlUid && guyBase.partnerUid?.isNotBlank() == true) {
            throw IllegalStateException("Користувач вже перебуває в іншій парі.")
        }

        val now = System.currentTimeMillis()
        // A3: працюємо з копіями — локальні кеші не можна змінювати до підтвердження хмарного batch'у.
        val finalGirl = girlBase.copy(
            uid = girlUid,
            pairId = cleanPairId,
            partnerUid = guyUid,
            updatedAt = now
        )
        val finalGuy = guyBase.copy(
            uid = guyUid,
            pairId = cleanPairId,
            partnerUid = girlUid,
            updatedAt = now
        )

        // 6-символьний код потрібен і в couples/{pairId}.inviteCode (resolveInviteCodeForCouple),
        // і в invites/{code}; за pairId виду `pair_<uid>` з нього код не відновити.
        val code = finalGirl.inviteCode?.trim()?.takeIf { INVITE_CODE_REGEX.matches(it) }
            ?: cleanPairId.takeIf { PAIR_ID_WITH_CODE_REGEX.matches(it) }?.substring(5)

        if (fs != null) {
            try {
                val committed = withTimeoutOrNull(12_000L) {
                    val batch = fs.batch()
                    val guyRef = fs.collection(COLLECTION_USERS).document(guyUid)
                    val coupleRef = fs.collection(COLLECTION_COUPLES).document(cleanPairId)
                    // A3: `createdAt` НЕ передається. Під час create він опційний, а під час повторного
                    // зв'язуванні наявного couples/{pairId} він незмінний (rules:441-442),
                    // як і `pairId`/`girlUid`/`cycleSummary`/`activeBeacon`.
                    val couplePayload = mutableMapOf<String, Any?>(
                        "pairId" to cleanPairId,
                        "girlUid" to girlUid,
                        "guyUid" to guyUid,
                        "updatedAt" to now
                    )
                    if (code != null) {
                        couplePayload["inviteCode"] = code
                    }
                    batch.set(guyRef, mapOf("pairId" to cleanPairId, "partnerUid" to girlUid, "updatedAt" to now), SetOptions.merge())
                    // PATH-01/PAIR-01: єдиний канонічний шлях пари — couples/{pairId}.
                    // Legacy-колекція pairs/** закрита правилами (allow read, write: if false).
                    batch.set(coupleRef, couplePayload, SetOptions.merge())

                    if (code != null) {
                        val inviteRef = fs.collection(COLLECTION_INVITES).document(code)
                        // A3: pairId тут незмінний і вже записаний під час створення інвайта.
                        batch.set(
                            inviteRef,
                            mapOf("status" to "ACCEPTED", "guyUid" to guyUid, "updatedAt" to now),
                            SetOptions.merge()
                        )
                    }
                    batch.commit().await()
                    true
                }
                if (committed != true) {
                    throw IllegalStateException("Зв'язування пари не підтверджено сервером: повторіть спробу")
                }

                // A3: публікуємо member-зріз хлопця, з якого працює партнерський екран і SOS.
                publishCoupleMember(finalGuy)

                // Профіль дівчини правилами Firestore захищено як owner-only, тому запис
                // залишається best-effort: зв'язування підтверджують couples/{pairId} і invites/{code}.
                runCatching {
                    fs.collection(COLLECTION_USERS).document(girlUid)
                        .set(
                            mapOf("pairId" to cleanPairId, "partnerUid" to guyUid, "updatedAt" to now),
                            SetOptions.merge()
                        )
                        .await()
                }.onFailure {
                    Log.w("FirebaseRepository", "Direct write to girl user profile skipped (strict rules): ${it.message}")
                }
            } catch (e: Exception) {
                Log.e("FirebaseRepository", "Firestore link couple error: ${e.message}", e)
                throw e
            }
        }

        // A3: локальні кеші оновлюються лише після успішного хмарного batch'у.
        localUsers[girlUid] = finalGirl
        localUsers[guyUid] = finalGuy

        localPairs[cleanPairId] = PairData(pairId = cleanPairId, girlUid = girlUid, guyUid = guyUid, updatedAt = now)
        localPairsFlow.value = localPairs.toMap()

        localUsersFlow.value = localUsers.toMap()

        sharedPrefs?.let { sp ->
            val editor = sp.edit()
            editor.putString("user_$girlUid", finalGirl.serializeToJson())
            editor.putString("user_$guyUid", finalGuy.serializeToJson())
            for ((key, value) in sp.all) {
                if (key.startsWith("code_") && value == girlUid) {
                    editor.remove(key)
                }
            }
            editor.apply()
        }
    }

    override suspend fun unlinkCouple(currentUid: String, newInviteCodeForGirl: String): Result<Unit> = runCatching {
        if (currentUid.isBlank()) return@runCatching
        var current = localUsers[currentUid] ?: sharedPrefs?.getString("user_$currentUid", null)?.let { deserializeUserAccount(it) }
        val partnerUid = current?.partnerUid
        var partner = if (!partnerUid.isNullOrBlank()) {
            localUsers[partnerUid] ?: sharedPrefs?.getString("user_$partnerUid", null)?.let { deserializeUserAccount(it) }
        } else null

        val fs = firestore
        if (current == null && fs != null) {
            try {
                withTimeoutOrNull(3_000L) {
                    val doc = fs.collection(COLLECTION_USERS).document(currentUid).get().await()
                    current = userAccountFromDoc(doc, currentUid)
                }
            } catch (e: Exception) {
                Log.w("FirebaseRepository", "Fetch current for unlink failed: ${e.message}")
            }
        }
        if (partner == null && !partnerUid.isNullOrBlank() && fs != null) {
            try {
                withTimeoutOrNull(3_000L) {
                    val doc = fs.collection(COLLECTION_USERS).document(partnerUid).get().await()
                    partner = userAccountFromDoc(doc, partnerUid)
                }
            } catch (e: Exception) {
                Log.w("FirebaseRepository", "Fetch partner for unlink failed: ${e.message}")
            }
        }

        val finalCurrent = current
        val finalPartner = partner
        // Запам'ятовуємо стару пару до мутації: за нею відкликається invite і чиститься черга.
        val previousPairId = SettingsManager.sanitizePairId(finalCurrent?.pairId)
        val previousInviteCode = finalCurrent?.inviteCode?.takeIf { it.isNotBlank() }
        val isGirl = finalCurrent?.isGirl == true
        // Дівчина після розриву — або поточна користувачка, або партнер (якщо розриває хлопець).
        val girlUid = if (isGirl) currentUid else partnerUid
        val hasNewInviteCode = INVITE_CODE_REGEX.matches(newInviteCodeForGirl)

        val now = System.currentTimeMillis()
        // A3: мутації виконуються над копіями, щоб локальні кеші залишилися недоторканими під час збою batch'у.
        val updatedCurrent: UserAccount? = finalCurrent?.let { acc ->
            if (isGirl) {
                acc.copy(
                    pairId = "pair_${acc.uid.ifBlank { currentUid }}",
                    partnerUid = null,
                    inviteCode = newInviteCodeForGirl,
                    updatedAt = now
                )
            } else {
                acc.copy(pairId = null, partnerUid = null, inviteCode = null, updatedAt = now)
            }
        }
        val updatedPartner: UserAccount? = finalPartner?.let { acc ->
            if (acc.isGirl) {
                acc.copy(
                    pairId = "pair_${acc.uid}",
                    partnerUid = null,
                    inviteCode = newInviteCodeForGirl,
                    updatedAt = now
                )
            } else {
                acc.copy(pairId = null, partnerUid = null, inviteCode = null, updatedAt = now)
            }
        }

        // ---- 1. Хмара ДО локальних мутацій (інакше збій мережі залишає «напіврозірвану» пару) ----
        if (fs != null) {
            // PAIR-01/3A-07: помилка хмарної транзакції НЕ ковтається — викликаний код
            // зобов'язаний показати неуспіх, а не хибне «пара розірвана».
            // A3: старий інвайт не можна переводити в REVOKED повторно (REVOKED -> REVOKED заборонено),
            // тому стан читаємо заздалегідь і пишемо лише легальний перехід.
            var shouldRevokeInvite = false
            if (!previousInviteCode.isNullOrBlank()) {
                val inviteSnapshot = runCatching {
                    withTimeoutOrNull(3_000L) {
                        fs.collection(COLLECTION_INVITES).document(previousInviteCode).get(Source.SERVER).await()
                    }
                }.getOrNull()
                shouldRevokeInvite = inviteSnapshot != null && inviteSnapshot.exists() &&
                    inviteSnapshot.getString("girlUid") == currentUid &&
                    inviteSnapshot.getString("status") != "REVOKED"
            }

            val committed = withTimeoutOrNull(6_000L) {
                val batch = fs.batch()
                val currentRef = fs.collection(COLLECTION_USERS).document(currentUid)
                // A1/A3: `createdAt` в update не передається (поле незмінне).
                if (isGirl) {
                    batch.set(currentRef, mapOf(
                        "pairId" to "pair_$currentUid",
                        "partnerUid" to null,
                        "inviteCode" to newInviteCodeForGirl,
                        "updatedAt" to now
                    ), SetOptions.merge())
                } else {
                    batch.set(currentRef, mapOf(
                        "pairId" to null,
                        "partnerUid" to null,
                        "inviteCode" to null,
                        "updatedAt" to now
                    ), SetOptions.merge())
                }

                // Чужий профіль users/{partnerUid} правилами заборонено (owner-only),
                // тому розсинхронізація пари усувається в couples/{pairId}: guyUid = null
                // бачить друга сторона, а власний профіль кожен оновлює сам.
                if (!partnerUid.isNullOrBlank() && previousPairId.isNotEmpty()) {
                    val coupleRef = fs.collection(COLLECTION_COUPLES).document(previousPairId)
                    batch.set(
                        coupleRef,
                        mapOf("guyUid" to null, "updatedAt" to now),
                        SetOptions.merge()
                    )
                }

                // Старий інвайт-код повинен перестати працювати одразу після розриву.
                if (!previousInviteCode.isNullOrBlank() && shouldRevokeInvite) {
                    val inviteRef = fs.collection(COLLECTION_INVITES).document(previousInviteCode)
                    batch.set(inviteRef, mapOf("status" to "REVOKED", "updatedAt" to now), SetOptions.merge())
                }

                // A3: новий код дівчини зобов'язаний існувати в хмарі, інакше повторне
                // зв'язування за ним неможливе (guy створює couples/{pairId} з invites/{code}).
                if (isGirl && hasNewInviteCode && newInviteCodeForGirl != previousInviteCode) {
                    val newInviteRef = fs.collection(COLLECTION_INVITES).document(newInviteCodeForGirl)
                    batch.set(
                        newInviteRef,
                        mapOf(
                            "code" to newInviteCodeForGirl,
                            "girlUid" to currentUid,
                            "girlName" to finalCurrent?.firstName.orEmpty(),
                            "pairId" to "pair_$currentUid",
                            "status" to "PENDING",
                            "createdAt" to now,
                            "updatedAt" to now
                        )
                    )
                }

                batch.commit().await()
                true
            }
            if (committed != true) {
                throw IllegalStateException("Розрив пари не підтверджено сервером: повторіть спробу")
            }
        }

        // ---- 2. Локальні кеші й черга — лише після успішного хмарного batch'у ----
        if (updatedCurrent != null && updatedCurrent.uid.isNotBlank()) {
            localUsers[updatedCurrent.uid] = updatedCurrent
        }
        if (updatedPartner != null && updatedPartner.uid.isNotBlank() && !partnerUid.isNullOrBlank()) {
            localUsers[updatedPartner.uid] = updatedPartner
        }
        localUsersFlow.value = localUsers.toMap()

        sharedPrefs?.let { sp ->
            val editor = sp.edit()
            updatedCurrent?.let { if (it.uid.isNotBlank()) editor.putString("user_${it.uid}", it.serializeToJson()) }
            if (updatedPartner != null && updatedPartner.uid.isNotBlank() && !partnerUid.isNullOrBlank()) {
                editor.putString("user_${updatedPartner.uid}", updatedPartner.serializeToJson())
            }
            if (!girlUid.isNullOrBlank()) {
                // Анулюємо всі старі інвайт-коди дівчини
                for ((key, value) in sp.all) {
                    if (key.startsWith("code_") && value == girlUid) {
                        editor.remove(key)
                    }
                }
                // Записуємо новий згенерований інвайт-код
                editor.putString("code_$newInviteCodeForGirl", girlUid)
            }
            editor.apply()
        }

        // Черга старої пари не повинна «наздогнати» екс-партнера після розриву.
        runCatching { cycleDao?.clearSyncQueue() }
        if (previousPairId.isNotEmpty()) {
            localPairs.remove(previousPairId)
            localPairsFlow.value = localPairs.toMap()
        }
        detachAllListeners()
    }

    /**
     * PAIR-03/PAIR-01: партнер визначається строго за протилежною роллю в документі пари,
     * а не «перший користувач із цим pairId». Читання йде за канонічним шляхом
     * couples/{pairId} і його members-підколекції (users/{uid} закритий правилами owner-only).
     */
    override fun observePartnerAccount(coupleId: String, currentUid: String): Flow<UserAccount?> {
        val cleanCoupleId = SettingsManager.sanitizePairId(coupleId)
        if (cleanCoupleId.isEmpty()) return kotlinx.coroutines.flow.flowOf(null)
        val fs = firestore
        if (fs == null || isGhostMode()) {
            return localUsersFlow.map { map ->
                map.values.firstOrNull {
                    SettingsManager.sanitizePairId(it.pairId) == cleanCoupleId &&
                        it.uid.isNotBlank() && it.uid != currentUid
                }
            }.distinctUntilChanged()
        }

        return callbackFlow {
            val localJob = repoScope.launch {
                localUsersFlow.map { map ->
                    map.values.firstOrNull {
                        SettingsManager.sanitizePairId(it.pairId) == cleanCoupleId &&
                            it.uid.isNotBlank() && it.uid != currentUid
                    }
                }.distinctUntilChanged().collect { partner ->
                    send(partner)
                }
            }

            // A6: live-listener на публічний зріз партнера. Без нього зміни
            // sharingPolicy / isContraceptiveMode / cocRegimen / isPcosMode / firstName
            // приходили партнеру лише після перезапуску застосунку.
            var memberRegistration: com.google.firebase.firestore.ListenerRegistration? = null
            var listeningPartnerUid: String? = null

            fun applyMemberSnapshot(snapshot: DocumentSnapshot?) {
                if (snapshot == null || !snapshot.exists()) return
                if (snapshot.metadata.hasPendingWrites()) return
                val partnerUid = snapshot.id.takeIf { it.isNotBlank() } ?: listeningPartnerUid ?: return
                val remotePartner = accountFromMemberDoc(
                    doc = snapshot,
                    memberUid = partnerUid,
                    pairId = cleanCoupleId,
                    currentUid = currentUid
                )
                val local = localUsers[partnerUid]
                val remoteIsNewer = local == null || remotePartner.updatedAt >= local.updatedAt
                if (!remoteIsNewer) return

                // Приватність і режим КОК беремо з member-документа,
                // інші локальні поля не затираємо.
                val merged = local?.copy(
                    role = remotePartner.role.ifBlank { local.role },
                    firstName = remotePartner.firstName.ifBlank { local.firstName },
                    avatarUri = remotePartner.avatarUri.ifBlank { local.avatarUri },
                    fcmToken = remotePartner.fcmToken ?: local.fcmToken,
                    pairId = cleanCoupleId,
                    sharingPolicy = remotePartner.sharingPolicy,
                    isPcosMode = remotePartner.isPcosMode,
                    isContraceptiveMode = remotePartner.isContraceptiveMode,
                    cocRegimen = remotePartner.cocRegimen,
                    averageCycleLength = remotePartner.averageCycleLength,
                    averagePeriodLength = remotePartner.averagePeriodLength,
                    updatedAt = remotePartner.updatedAt
                ) ?: remotePartner
                localUsers[partnerUid] = merged
                sharedPrefs?.edit()?.putString("user_$partnerUid", merged.serializeToJson())?.apply()
                localUsersFlow.value = localUsers.toMap()
            }

            fun attachMemberListener(partnerUid: String) {
                if (partnerUid == listeningPartnerUid && memberRegistration != null) return
                memberRegistration?.let {
                    runCatching { it.remove() }
                    activeListeners.remove(it)
                }
                listeningPartnerUid = partnerUid
                memberRegistration = try {
                    fs.collection(COLLECTION_COUPLES).document(cleanCoupleId)
                        .collection(COLLECTION_MEMBERS).document(partnerUid)
                        .addSnapshotListener { snapshot, error ->
                            if (error != null) {
                                Log.w("FirebaseRepository", "partner member listener warning: ${error.message}")
                                return@addSnapshotListener
                            }
                            applyMemberSnapshot(snapshot)
                        }
                } catch (e: Exception) {
                    Log.w("FirebaseRepository", "Failed to attach partner member listener: ${e.message}")
                    null
                }
                memberRegistration?.let { activeListeners.add(it) }
            }

            val registration = try {
                fs.collection(COLLECTION_COUPLES)
                    .document(cleanCoupleId)
                    .addSnapshotListener { snapshot, error ->
                        if (error != null) return@addSnapshotListener
                        if (snapshot == null || !snapshot.exists()) return@addSnapshotListener
                        if (snapshot.metadata.hasPendingWrites()) return@addSnapshotListener
                        val partnerUid = resolvePartnerUid(
                            girlUid = snapshot.getString("girlUid"),
                            guyUid = snapshot.getString("guyUid"),
                            currentUid = currentUid
                        ) ?: return@addSnapshotListener

                        // Перепідписуємо member-listener під час зміни партнера (повторне зв'язування).
                        attachMemberListener(partnerUid)

                        repoScope.launch {
                            val memberDoc = runCatching {
                                withTimeoutOrNull(3_000L) {
                                    fs.collection(COLLECTION_COUPLES).document(cleanCoupleId)
                                        .collection(COLLECTION_MEMBERS).document(partnerUid)
                                        .get().await()
                                }
                            }.getOrNull()

                            val local = localUsers[partnerUid]
                            if (memberDoc != null && memberDoc.exists()) {
                                applyMemberSnapshot(memberDoc)
                            } else if (local == null) {
                                // Member-документа ще немає (старий профіль пари): залишаємо локальний кеш.
                                Log.d("FirebaseRepository", "Partner member doc is not available yet")
                            }
                        }
                    }
            } catch (e: Exception) {
                null
            }
            registration?.let { activeListeners.add(it) }

            awaitClose {
                localJob.cancel()
                registration?.let {
                    activeListeners.remove(it)
                    it.remove()
                }
                memberRegistration?.let {
                    runCatching { it.remove() }
                    activeListeners.remove(it)
                }
            }
        }.distinctUntilChanged()
    }

    /** Партнер — учасник пари з uid, відмінним від поточного (приоритет — протилежна роль). */
    private fun resolvePartnerUid(girlUid: String?, guyUid: String?, currentUid: String): String? {
        val girl = girlUid?.takeIf { it.isNotBlank() }
        val guy = guyUid?.takeIf { it.isNotBlank() }
        return when {
            currentUid.isNotBlank() && currentUid == girl -> guy
            currentUid.isNotBlank() && currentUid == guy -> girl
            else -> listOfNotNull(girl, guy).firstOrNull { it != currentUid }
        }
    }

    override suspend fun addCustomSymptom(uid: String, symptom: String): Result<Unit> = runCatching {
        val trimmed = symptom.trim()
        if (trimmed.isBlank()) return@runCatching

        // 1. Локально оновлюємо
        val user = localUsers[uid] ?: sharedPrefs?.getString("user_$uid", null)?.let { deserializeUserAccount(it) }
        if (user != null) {
            if (!user.customSymptoms.contains(trimmed)) {
                user.customSymptoms = user.customSymptoms + trimmed
                user.updatedAt = System.currentTimeMillis()
                localUsers[uid] = user
                localUsersFlow.value = localUsers.toMap()
                sharedPrefs?.edit()?.putString("user_$uid", user.serializeToJson())?.apply()
            }
        }

        // ZK-01: користувацькі назви симптомів залишаються ЛИШЕ на пристрої.
        // У хмару йдуть лише узагальнені категорії (див. serializeSharedJson/EdgeSanitizer).
    }

    override suspend fun editCustomSymptom(uid: String, oldSymptom: String, newSymptom: String): Result<Unit> = runCatching {
        val oldTrimmed = oldSymptom.trim()
        val newTrimmed = newSymptom.trim()
        if (newTrimmed.isBlank() || oldTrimmed == newTrimmed) return@runCatching

        val user = localUsers[uid] ?: sharedPrefs?.getString("user_$uid", null)?.let { deserializeUserAccount(it) }
        if (user != null) {
            user.customSymptoms = user.customSymptoms.map { if (it == oldTrimmed) newTrimmed else it }.distinct()
            user.updatedAt = System.currentTimeMillis()
            localUsers[uid] = user
            localUsersFlow.value = localUsers.toMap()
            sharedPrefs?.edit()?.putString("user_$uid", user.serializeToJson())?.apply()
        }

        // ZK-01: редагування користувацьких симптомів не публікується в хмару.
    }

    override suspend fun removeCustomSymptom(uid: String, symptom: String): Result<Unit> = runCatching {
        val trimmed = symptom.trim()
        if (trimmed.isBlank()) return@runCatching

        val user = localUsers[uid] ?: sharedPrefs?.getString("user_$uid", null)?.let { deserializeUserAccount(it) }
        if (user != null) {
            user.customSymptoms = user.customSymptoms.filter { it != trimmed }
            user.updatedAt = System.currentTimeMillis()
            localUsers[uid] = user
            localUsersFlow.value = localUsers.toMap()
            sharedPrefs?.edit()?.putString("user_$uid", user.serializeToJson())?.apply()
        }

        // ZK-01: видалення користувацького симптому теж виконується лише локально.
    }

    override suspend fun addCustomQuickEvent(uid: String, eventName: String): Result<Unit> = runCatching {
        val trimmed = eventName.trim()
        if (trimmed.isBlank()) return@runCatching

        // 1. Локально оновлюємо
        val user = localUsers[uid] ?: sharedPrefs?.getString("user_$uid", null)?.let { deserializeUserAccount(it) }
        if (user != null) {
            if (!user.customQuickEvents.contains(trimmed)) {
                user.customQuickEvents = user.customQuickEvents + trimmed
                user.updatedAt = System.currentTimeMillis()
                localUsers[uid] = user
                localUsersFlow.value = localUsers.toMap()
                sharedPrefs?.edit()?.putString("user_$uid", user.serializeToJson())?.apply()
            }
        }

        // ZK-01: кастомні швидкі події — теж локальні користувацькі рядки.
    }

    // ==================== DailyDocument ====================

    override suspend fun saveDailyDocument(pairId: String, doc: DailyDocument): Result<Unit> = runCatching {
        // P3-02: не мутуємо об'єкт виклику; позначка часу фіксується в копії для Room/черги.
        val persisted = doc.copy(updatedAt = System.currentTimeMillis())

        // 1. Зберігаємо в локальний Room (SSOT) з усіма приватними полями
        cycleDao?.upsertDaily(persisted.toEntity())

        // 2. ZK-02: єдиний шлюз — Ghost, порожній/legacy pairId, невідома політика, Emergency Mute.
        val gate = cloudWriteContext(pairId) ?: return@runCatching
        val cleanPairId = gate.pairId

        val task = SyncQueueEntity(
            documentId = persisted.date,
            collectionPath = "couples/$cleanPairId/daily",
            actionType = SyncQueueEntity.ACTION_UPDATE,
            payload = persisted.serializeSharedJson(policy = gate.policy),
            status = SyncQueueEntity.STATUS_PENDING,
            timestamp = System.currentTimeMillis()
        )
        cycleDao?.enqueueOrUpdateSyncTask(task)

        // 4. Запуск фонової синхронізації через WorkManager
        context?.let { SyncWorker.enqueue(it) }
    }

    override fun observeDailyDocument(pairId: String, date: String): Flow<DailyDocument?> {
        val cleanPairId = SettingsManager.sanitizePairId(pairId)
        val fs = firestore
        if (fs == null || cleanPairId.isEmpty() || isGhostMode() || date.isBlank()) {
            return cycleDao?.getDailyByDate(date)?.map { it?.toDailyDocument() }?.distinctUntilChanged()
                ?: kotlinx.coroutines.flow.flowOf(null)
        }

        return callbackFlow {
            val localJob = repoScope.launch {
                cycleDao?.getDailyByDate(date)?.map { it?.toDailyDocument() }?.distinctUntilChanged()?.collect { doc ->
                    send(doc)
                }
            }

            val registration = try {
                fs.collection(COLLECTION_COUPLES)
                    .document(cleanPairId)
                    .collection(COLLECTION_DAILY)
                    .document(date)
                    .addSnapshotListener { snapshot, error ->
                        if (error != null) return@addSnapshotListener
                        if (snapshot == null || !snapshot.exists()) return@addSnapshotListener
                        if (snapshot.metadata.hasPendingWrites()) return@addSnapshotListener
                        val remoteDoc = snapshot.toObject(DailyDocument::class.java)
                        if (remoteDoc != null) {
                            repoScope.launch {
                                val localEntity = cycleDao?.getDailyByDateSync(date)
                                if (localEntity == null || remoteDoc.updatedAt > localEntity.updatedAt) {
                                    val isGuy = isCurrentUserGuy()
                                    val mergedEntity = if (isGuy || localEntity == null) {
                                        remoteDoc.toEntity()
                                    } else {
                                        mergeGirlDocumentSafely(localDoc = localEntity, remote = remoteDoc)
                                    }
                                    cycleDao?.upsertDaily(mergedEntity)
                                }
                            }
                        }
                    }
            } catch (e: Exception) {
                Log.w("FirebaseRepository", "Firestore observeDailyDocument error: ${e.message}")
                null
            }
            registration?.let { activeListeners.add(it) }

            awaitClose {
                localJob.cancel()
                registration?.let {
                    activeListeners.remove(it)
                    it.remove()
                }
            }
        }.distinctUntilChanged()
    }

    override fun observeDailyDocuments(pairId: String): Flow<List<DailyDocument>> {
        val cleanPairId = SettingsManager.sanitizePairId(pairId)
        val fs = firestore
        if (fs == null || cleanPairId.isEmpty() || isGhostMode()) {
            return cycleDao?.getAllDailies()?.map { list -> list.map { it.toDailyDocument() } }?.distinctUntilChanged()
                ?: kotlinx.coroutines.flow.flowOf(emptyList())
        }

        return callbackFlow {
            val localJob = repoScope.launch {
                cycleDao?.getAllDailies()?.map { list -> list.map { it.toDailyDocument() } }?.distinctUntilChanged()?.collect { docs ->
                    send(docs)
                }
            }

            val registration = try {
                fs.collection(COLLECTION_COUPLES)
                    .document(cleanPairId)
                    .collection(COLLECTION_DAILY)
                    .orderBy("date", Query.Direction.ASCENDING)
                    .addSnapshotListener { snapshot, error ->
                        if (error != null) return@addSnapshotListener
                        if (snapshot == null || snapshot.metadata.hasPendingWrites()) return@addSnapshotListener
                        val remoteDocs = snapshot.documents.mapNotNull { it.toObject(DailyDocument::class.java) }
                        if (remoteDocs.isNotEmpty()) {
                            repoScope.launch {
                                val isGuy = isCurrentUserGuy()
                                // SYNC-08: Батчинг по 50 записів через getDailiesByDatesSync без N+1 запитів
                                remoteDocs.chunked(50).forEach { chunk ->
                                    val dates = chunk.map { it.date }
                                    val localMap = cycleDao?.getDailiesByDatesSync(dates)?.associateBy { it.date }.orEmpty()
                                    val toUpdate = mutableListOf<DailyDocumentEntity>()
                                    for (rDoc in chunk) {
                                        val local = localMap[rDoc.date]
                                        // Strict > check: only update if remote document is newer than local, or not present locally
                                        if (local == null || rDoc.updatedAt > local.updatedAt) {
                                            if (isGuy || local == null) {
                                                toUpdate.add(rDoc.toEntity())
                                            } else {
                                                toUpdate.add(mergeGirlDocumentSafely(localDoc = local, remote = rDoc))
                                            }
                                        }
                                    }
                                    if (toUpdate.isNotEmpty()) {
                                        cycleDao?.upsertDailies(toUpdate)
                                    }
                                }
                            }
                        }
                    }
            } catch (e: Exception) {
                Log.w("FirebaseRepository", "Firestore observeDailyDocuments error: ${e.message}")
                null
            }
            registration?.let { activeListeners.add(it) }

            awaitClose {
                localJob.cancel()
                registration?.let {
                    activeListeners.remove(it)
                    it.remove()
                }
            }
        }.distinctUntilChanged()
    }

    override suspend fun getDailyDocuments(pairId: String, limit: Long): Result<List<DailyDocument>> = runCatching {
        val cleanPairId = SettingsManager.sanitizePairId(pairId)
        val fs = firestore
        if (fs != null && cleanPairId.isNotEmpty() && !isGhostMode()) {
            try {
                withTimeoutOrNull(3_500L) {
                    val snapshot = fs.collection(COLLECTION_COUPLES)
                        .document(cleanPairId)
                        .collection(COLLECTION_DAILY)
                        .orderBy("date", Query.Direction.DESCENDING)
                        .limit(limit)
                        .get()
                        .await()
                    val remoteDocs = snapshot.documents.mapNotNull { it.toObject(DailyDocument::class.java) }
                    if (remoteDocs.isNotEmpty()) {
                        val isGuy = isCurrentUserGuy()
                        // SYNC-08: Батчинг по 50 записів через getDailiesByDatesSync без N+1 запитів
                        remoteDocs.chunked(50).forEach { chunk ->
                            val dates = chunk.map { it.date }
                            val localMap = cycleDao?.getDailiesByDatesSync(dates)?.associateBy { it.date }.orEmpty()
                            val mergedList = chunk.map { rDoc ->
                                val local = localMap[rDoc.date]
                                if (isGuy || local == null) {
                                    // ZK-03: роль хлопця — shared-документ і є джерело правди.
                                    rDoc.toEntity()
                                } else if (local.updatedAt >= rDoc.updatedAt) {
                                    // Локальний запис новіший — remote не повинен його затирати.
                                    local
                                } else {
                                    // Дівчина: remote ніколи не затирає приватні локальні поля.
                                    mergeGirlDocumentSafely(localDoc = local, remote = rDoc)
                                }
                            }
                            cycleDao?.upsertDailies(mergedList)
                        }
                    }
                }
            } catch (e: Exception) {
                Log.w("FirebaseRepository", "Firestore getDailyDocuments error: ${e.message}")
            }
        }
        cycleDao?.getAllDailies()?.first()?.map { it.toDailyDocument() } ?: emptyList()
    }

    override suspend fun deleteDailyDocument(pairId: String, date: String): Result<Unit> = runCatching {
        cycleDao?.deleteDailyByDate(date)

        // ZK-02: видалення в хмарі — теж мережевий запис, підкоряється єдиному шлюзу.
        val gate = cloudWriteContext(pairId) ?: return@runCatching

        val task = SyncQueueEntity(
            documentId = date,
            collectionPath = "couples/${gate.pairId}/daily",
            actionType = SyncQueueEntity.ACTION_DELETE,
            payload = "",
            status = SyncQueueEntity.STATUS_PENDING,
            timestamp = System.currentTimeMillis()
        )
        cycleDao?.enqueueOrUpdateSyncTask(task)
        context?.let { SyncWorker.enqueue(it) }
    }

    override suspend fun getPartnerSnapshot(
        pairId: String,
        dateStr: String
    ): Result<Pair<UserAccount?, DailyDocument?>> = runCatching {
        val cleanPairId = SettingsManager.sanitizePairId(pairId)
        if (cleanPairId.isEmpty()) return@runCatching null to null
        val currentUid = sessionManager?.getActiveUserId().orEmpty()
        val fs = firestore ?: return@runCatching (
            localUsers.values.firstOrNull {
                SettingsManager.sanitizePairId(it.pairId) == cleanPairId && it.uid != currentUid
            } to null
        )

        // PAIR-03: партнер — строго протилежна роль, а не «перша дівчина в кеші».
        val cachedPair = localPairs[cleanPairId]
        val partnerUid = resolvePartnerUid(cachedPair?.girlUid, cachedPair?.guyUid, currentUid)
            ?: withTimeoutOrNull(3_000L) {
                val coupleDoc = fs.collection(COLLECTION_COUPLES).document(cleanPairId).get().await()
                resolvePartnerUid(coupleDoc.getString("girlUid"), coupleDoc.getString("guyUid"), currentUid)
            }

        val account = partnerUid?.let { uid ->
            val memberAcc = runCatching {
                withTimeoutOrNull(4_000L) {
                    val memberDoc = fs.collection(COLLECTION_COUPLES).document(cleanPairId)
                        .collection(COLLECTION_MEMBERS).document(uid)
                        .get(Source.SERVER).await()
                    if (memberDoc.exists()) {
                        accountFromMemberDoc(
                            doc = memberDoc,
                            memberUid = uid,
                            pairId = cleanPairId,
                            currentUid = currentUid
                        )
                    } else null
                }
            }.getOrNull()
            memberAcc
                ?: localUsers[uid]
                ?: sharedPrefs?.getString("user_$uid", null)?.let { deserializeUserAccount(it) }
        }

        val docDeferred = try {
            withTimeoutOrNull(4_000L) {
                fs.collection(COLLECTION_COUPLES).document(cleanPairId)
                    .collection(COLLECTION_DAILY).document(dateStr)
                    .get(Source.SERVER).await()
                    .toObject(DailyDocument::class.java)
            }
        } catch (_: Exception) {
            null
        }

        account to docDeferred
    }

    // ==================== QuickEvent ====================

    override suspend fun addQuickEvent(pairId: String, date: String, event: QuickEvent): Result<Unit> = runCatching {
        if (event.id.isBlank()) {
            event.id = UUID.randomUUID().toString()
        }

        // 1. Гарантуємо наявність батьківського запису дня в Room (Foreign Key constraint)
        var currentDoc = cycleDao?.getDailyByDateSync(date)?.toDailyDocument()
        if (currentDoc == null) {
            currentDoc = DailyDocument(date = date)
            cycleDao?.upsertDaily(currentDoc.toEntity())
        }

        // 2. Зберігаємо точкову подію в Room
        cycleDao?.upsertQuickEvent(event.toEntity(date))

        // 3. Оновлюємо лічильники дня в Room
        val nowTimeStr = java.time.LocalTime.now().format(java.time.format.DateTimeFormatter.ofPattern("HH:mm"))
        when (event.type) {
            "WATER" -> {
                currentDoc.totalWater = (currentDoc.totalWater + event.amount).coerceAtLeast(0)
                if (event.amount > 0) {
                    currentDoc.lastWaterTime = nowTimeStr
                }
            }
            "COFFEE" -> {
                currentDoc.totalCoffee = (currentDoc.totalCoffee + event.amount).coerceAtLeast(0)
                if (event.amount > 0) {
                    currentDoc.lastCoffeeTime = nowTimeStr
                }
            }
            "PILL" -> {
                currentDoc.totalPills = (currentDoc.totalPills + event.amount).coerceAtLeast(0)
                if (event.name.isNotBlank() && !currentDoc.pillsSummary.contains(event.name)) {
                    currentDoc.pillsSummary = currentDoc.pillsSummary + event.name
                }
                if (event.amount > 0) {
                    currentDoc.lastPillTime = nowTimeStr
                    if (event.name.isNotBlank()) {
                        currentDoc.lastPillName = event.name
                    }
                }
            }
            "MOOD" -> currentDoc.moodLevel = if (event.amount in 0..5) event.amount else -1
            "ENERGY" -> currentDoc.energyLevel = event.name
            "SOS", "SYMPTOM" -> {
                if (event.name.isNotBlank()) {
                    val currentSymptoms = currentDoc.quickSymptoms.toMutableList()
                    if (currentSymptoms.contains(event.name)) {
                        currentSymptoms.remove(event.name)
                    } else {
                        currentSymptoms.add(event.name)
                    }
                    currentDoc.quickSymptoms = currentSymptoms
                    currentDoc.sosSymptom = currentSymptoms.firstOrNull() ?: ""
                }
            }
            "TAG" -> {
                if (event.name.isNotBlank()) {
                    val currentTags = currentDoc.quickEventsTags.toMutableList()
                    if (currentTags.contains(event.name)) {
                        currentTags.remove(event.name)
                    } else {
                        currentTags.add(event.name)
                    }
                    currentDoc.quickEventsTags = currentTags
                }
            }
        }
        currentDoc.updatedAt = System.currentTimeMillis()

        // Зберігаємо агрегований документ дня в Room (з перевіркою Ghost-режиму всередині saveDailyDocument)
        saveDailyDocument(pairId, currentDoc)

        // ZK-02: той самий шлюз, що й для щоденника (Ghost / пара / політика / Emergency Mute).
        val gate = cloudWriteContext(pairId) ?: return@runCatching
        val policy = gate.policy
        val eventType = event.type.trim().uppercase(java.util.Locale.ROOT)

        // Zero-Knowledge: інтимні маркери й особисті нотатки СТРОГО виключаються з мережевої синхронізації подій.
        if (eventType == "INTIMACY" || eventType == "SEX" || eventType == "NOTE") {
            return@runCatching
        }

        // SAN-01: allowlist типів + єдиний санітайзер. Невідомий тип не надсилається взагалі.
        val sanitizedEventName = when (eventType) {
            "PILL" -> {
                if (!policy.sharePills) return@runCatching
                if (event.name.isNotBlank()) maskPillName(event.name) else ""
            }
            "SOS", "SYMPTOM" -> {
                if (!policy.sharePain && !policy.shareSymptoms) return@runCatching
                EdgeSanitizer.maskSymptomsToCategories(listOf(event.name)).firstOrNull().orEmpty()
            }
            "MOOD" -> {
                if (!policy.shareMood) return@runCatching
                "MOOD"
            }
            "ENERGY" -> {
                if (!policy.shareEnergy) return@runCatching
                event.name
            }
            "WATER", "COFFEE" -> {
                if (!policy.shareHabits) return@runCatching
                event.name
            }
            // A5: TAG — користувацький рядок. Гейт строго за shareSymptoms (не shareHabits!)
            // і маскування тим самим контрактом, що й DailyDocument.serializeSharedJson.
            "TAG" -> {
                if (!policy.shareSymptoms) return@runCatching
                EdgeSanitizer.maskSymptomsToCategories(listOf(event.name)).firstOrNull()
                    ?: "GENERAL_MALAISE"
            }
            // A5: FOOD заборонений allowlist'ом firestore.rules:552 — залишається строго локальним.
            else -> return@runCatching
        }

        // 3. Створюємо задачу в черзі синхронізації для самої події
        val eventJson = JSONObject().apply {
            put("id", event.id)
            put("timestamp", event.timestamp)
            put("type", eventType)
            put("name", sanitizedEventName)
            put("amount", event.amount)
        }.toString()

        val eventSyncTask = SyncQueueEntity(
            documentId = event.id,
            collectionPath = "couples/${gate.pairId}/daily/$date/events",
            actionType = SyncQueueEntity.ACTION_INSERT,
            payload = eventJson,
            status = SyncQueueEntity.STATUS_PENDING,
            timestamp = System.currentTimeMillis()
        )
        cycleDao?.enqueueOrUpdateSyncTask(eventSyncTask)

        // 4. Запуск воркера синхронізації
        context?.let { SyncWorker.enqueue(it) }
    }

    // ==================== Cycles & Custom Tags ====================

    override suspend fun saveCycle(pairId: String, cycle: CycleEntity): Result<Unit> = runCatching {
        // 1. Локальний запис у Room зберігається в повному обсязі!
        cycleDao?.upsertCycle(cycle)

        // 2. ZK-02: хмарний запис циклу дозволено лише за пройденого шлюзу.
        val gate = cloudWriteContext(pairId) ?: return@runCatching

        val cycleJson = JSONObject().apply {
            put("id", cycle.id)
            put("startDate", cycle.startDate)
            put("endDate", cycle.endDate ?: JSONObject.NULL)
            put("cycleLength", cycle.cycleLength ?: JSONObject.NULL)
        }.toString()

        val task = SyncQueueEntity(
            documentId = cycle.id,
            collectionPath = "couples/${gate.pairId}/cycles",
            actionType = SyncQueueEntity.ACTION_UPDATE,
            payload = cycleJson,
            status = SyncQueueEntity.STATUS_PENDING,
            timestamp = System.currentTimeMillis()
        )
        cycleDao?.enqueueOrUpdateSyncTask(task)
        context?.let { SyncWorker.enqueue(it) }
    }

    override suspend fun saveCustomTag(pairId: String, tag: UserCustomTagEntity): Result<Unit> = runCatching {
        // A5: користувацький тег — строго локальні дані (Room).
        // Шлях `couples/{pairId}/custom_tags` заборонено правилами (default deny) і порушує
        // Zero-Knowledge (сирі користувацькі рядки), тому задача в sync_queue НЕ ставиться.
        cycleDao?.insertCustomTag(tag)
    }

    override fun observeQuickEvents(pairId: String, date: String): Flow<List<QuickEvent>> {
        val cleanPairId = SettingsManager.sanitizePairId(pairId)
        val fs = firestore
        if (fs == null || cleanPairId.isEmpty() || isGhostMode() || date.isBlank()) {
            return cycleDao?.getEventsForDate(date)?.map { list -> list.map { it.toQuickEvent() } }?.distinctUntilChanged()
                ?: kotlinx.coroutines.flow.flowOf(emptyList())
        }

        return callbackFlow {
            val localJob = repoScope.launch {
                cycleDao?.getEventsForDate(date)?.map { list -> list.map { it.toQuickEvent() } }?.distinctUntilChanged()?.collect { events ->
                    send(events)
                }
            }

            val registration = try {
                fs.collection(COLLECTION_COUPLES)
                    .document(cleanPairId)
                    .collection(COLLECTION_DAILY)
                    .document(date)
                    .collection(COLLECTION_EVENTS)
                    .orderBy("timestamp", Query.Direction.ASCENDING)
                    .addSnapshotListener { snapshot, error ->
                        if (error != null) return@addSnapshotListener
                        if (snapshot == null || snapshot.metadata.hasPendingWrites()) return@addSnapshotListener
                        val remoteEvents = snapshot.documents.mapNotNull { it.toObject(QuickEvent::class.java) }
                        if (remoteEvents.isNotEmpty()) {
                            repoScope.launch {
                                // SYNC-04: Гарантуємо наявність батьківського запису дня в Room (Foreign Key constraint)
                                if (cycleDao?.getDailyByDateSync(date) == null) {
                                    cycleDao?.upsertDaily(DailyDocument(date = date).toEntity())
                                }
                                cycleDao?.upsertQuickEvents(remoteEvents.map { it.toEntity(date) })
                            }
                        }
                    }
            } catch (e: Exception) {
                Log.w("FirebaseRepository", "Firestore observeQuickEvents error: ${e.message}")
                null
            }
            registration?.let { activeListeners.add(it) }

            awaitClose {
                localJob.cancel()
                registration?.let {
                    activeListeners.remove(it)
                    it.remove()
                }
            }
        }.distinctUntilChanged()
    }

    // ==================== Serverless Support Actions ====================


    override fun observeSupportActions(pairId: String): Flow<List<SupportAction>> {
        val cleanPairId = SettingsManager.sanitizePairId(pairId)
        val fs = firestore
        if (fs == null || cleanPairId.isEmpty()) {
            return localSupportFlow.map { it[cleanPairId].orEmpty().filter { a -> !a.isRead } }.distinctUntilChanged()
        }

        return callbackFlow {
            localSupportActions[cleanPairId]?.filter { !it.isRead }?.let { trySend(it) }

            val localJob = repoScope.launch {
                localSupportFlow.collect { map ->
                    trySend(map[cleanPairId].orEmpty().filter { !it.isRead })
                }
            }

            val listenerStartTime = System.currentTimeMillis() - 5000L
            val notifiedActionIds = java.util.Collections.synchronizedSet(mutableSetOf<String>())
            var isInitial = true

            val registration = try {
                fs.collection(COLLECTION_COUPLES)
                    .document(cleanPairId)
                    .collection(COLLECTION_SUPPORT)
                    .whereEqualTo("isRead", false)
                    .addSnapshotListener { snapshot, error ->
                        if (error != null) {
                            Log.w("FirebaseRepository", "observeSupportActions error: ${error.message}")
                            return@addSnapshotListener
                        }
                        if (snapshot == null || snapshot.metadata.hasPendingWrites()) return@addSnapshotListener
                        val actions = snapshot.documents
                            ?.mapNotNull { it.toObject(SupportAction::class.java) }
                            ?.sortedBy { it.timestamp }
                            .orEmpty()
                        localSupportActions[cleanPairId] = actions.toMutableList()
                        trySend(actions)

                        // Serverless notification trigger for incoming partner support actions
                        if (isInitial) {
                            isInitial = false
                            snapshot?.documents?.forEach { doc ->
                                val act = doc.toObject(SupportAction::class.java)
                                if (act != null && act.id.isNotBlank() && act.timestamp < listenerStartTime) {
                                    notifiedActionIds.add(act.id)
                                }
                            }
                        }

                        for (change in snapshot?.documentChanges.orEmpty()) {
                            if (change.type == com.google.firebase.firestore.DocumentChange.Type.ADDED) {
                                val action = change.document.toObject(SupportAction::class.java) ?: continue
                                val currentUid = sessionManager?.getActiveUserId().orEmpty()
                                if (action.id.isNotBlank() && com.bileneret.cycletracker.services.NotificationService.notifiedActionIds.add(action.id) && notifiedActionIds.add(action.id)) {
                                    if (action.senderUid.isNotBlank() && action.senderUid != currentUid) {
                                        context?.let { ctx ->
                                            val title = if (action.senderName.isNotBlank()) "Турбота від ${action.senderName}" else "Турбота від партнера"
                                            val body = if (action.message.isNotBlank()) action.message else action.title.ifBlank { "Партнер надіслав знак уваги ❤️" }
                                            com.bileneret.cycletracker.services.NotificationService.showLocalSupportNotification(ctx, title, body, action.id)
                                        }
                                    }
                                }
                            }
                        }
                    }
            } catch (e: Exception) {
                null
            }
            registration?.let { activeListeners.add(it) }

            awaitClose {
                localJob.cancel()
                registration?.let {
                    activeListeners.remove(it)
                    it.remove()
                }
            }
        }.distinctUntilChanged()
    }

    override suspend fun markSupportActionRead(pairId: String, actionId: String): Result<Unit> = runCatching {
        val cleanPairId = SettingsManager.sanitizePairId(pairId)
        localSupportActions[cleanPairId]?.find { it.id == actionId }?.isRead = true
        localSupportFlow.value = localSupportActions.toMap()

        val fs = firestore
        if (fs != null && cleanPairId.isNotEmpty()) {
            try {
                fs.collection(COLLECTION_COUPLES)
                    .document(cleanPairId)
                    .collection(COLLECTION_SUPPORT)
                    .document(actionId)
                    .update("isRead", true)
                    .await()
            } catch (e: Exception) {
                Log.w("FirebaseRepository", "Firestore markSupportActionRead error: ${e.message}")
            }
        }
    }

    override fun clearAllLocalData() {
        repoJob.cancelChildren()
        repoJob = SupervisorJob()
        repoScope = CoroutineScope(repoJob + Dispatchers.IO)

        cachedUserRole = null
        detachAllListeners()
        localSupportActions.clear()
        localSupportFlow.value = emptyMap()
        localPairs.clear()
        localPairsFlow.value = emptyMap()

        repoScope.launch {
            cycleDao?.clearAllCycles()
            cycleDao?.clearAllDailyDocuments()
            cycleDao?.clearAllQuickEvents()
            cycleDao?.clearSyncQueue()
            cycleDao?.clearAllCustomTags()
        }

        Log.i("FirebaseRepository", "clearAllLocalData: repoScope reset, all local data cleared")
    }

    /**
     * DATA-02/DELETE-01: повний синхронний wipe акаунта на пристрої.
     * На відміну від [clearAllLocalData] дочікується очищення Room і видаляє кеш профілів,
     * щоб наступний користувач не побачив медичні дані попереднього.
     */
    override suspend fun wipeAllLocalData() {
        withContext(Dispatchers.IO) {
            // 1. Спочатку скасовуємо фонові задачі й listeners: вони не повинні встигнути перезаписати кеш.
            detachAllListeners()
            repoJob.cancelChildren()
            repoJob = SupervisorJob()
            repoScope = CoroutineScope(repoJob + Dispatchers.IO)

            // 2. In-memory стан репозиторію.
            cachedUserRole = null
            localUsers.clear()
            localUsersFlow.value = emptyMap()
            localPairs.clear()
            localPairsFlow.value = emptyMap()
            localSupportActions.clear()
            localSupportFlow.value = emptyMap()
            shownBeaconNotificationIds.clear()

            // 3. Зашифрований кеш профілів, інвайт-індекси й прапорець Ghost-режиму.
            runCatching {
                sharedPrefs?.let { prefs ->
                    if (!prefs.edit().clear().commit()) {
                        Log.w("FirebaseRepository", "wipeAllLocalData: encrypted prefs clear returned false")
                    }
                }
            }.onFailure { e ->
                Log.e("FirebaseRepository", "wipeAllLocalData: failed to clear encrypted prefs", e)
            }

            // 4. Застарілий незашифрований файл налаштувань (до міграції).
            runCatching {
                context?.getSharedPreferences("cycle_tracker_prefs", Context.MODE_PRIVATE)
                    ?.edit()?.clear()?.commit()
            }.onFailure { e ->
                Log.w("FirebaseRepository", "wipeAllLocalData: legacy prefs clear failed: ${e.message}")
            }

            // 5. Room: медичні записи, події, черга синхронізації й теги.
            val dao = cycleDao
            if (dao != null) {
                dao.clearAllDailyDocuments()
                dao.clearAllCycles()
                dao.clearAllQuickEvents()
                dao.clearSyncQueue()
                dao.clearAllCustomTags()
            } else if (context != null) {
                CycleDatabase.getDatabase(context).clearAllLocalData()
            } else {
                Log.w("FirebaseRepository", "wipeAllLocalData: Room wipe skipped (no dao/context)")
            }

            Log.i("FirebaseRepository", "wipeAllLocalData: local account data fully wiped")
        }
    }

    // ==================== Need Beacon & Pair Synchronization ====================

    /**
     * Надсилає SOS push-сповіщення через Cloudflare Worker.
     * Додаткові поля маяка (typeId, note, createdByUid, createdAtEpochMs) передаються
     * у data-payload, щоб приймач [NotificationService.onMessageReceived] міг
     * відновити точний тип маяка без фолбеку на CRAMPS_EMERGENCY.
     */
    override fun triggerSosPushNotification(targetFcmToken: String, title: String, body: String) {
        repoScope.launch(Dispatchers.IO) {
            try {
                val json = org.json.JSONObject().apply {
                    put("targetToken", targetFcmToken)
                    put("title", title)
                    put("body", body)
                    put("action", "SOS_BEACON")
                }
                val idToken = runCatching {
                    com.google.firebase.auth.FirebaseAuth.getInstance().currentUser?.getIdToken(false)?.await()?.token
                }.getOrNull()
                val mediaType = "application/json; charset=utf-8".toMediaTypeOrNull()
                val requestBody = json.toString().toRequestBody(mediaType)
                val request = okhttp3.Request.Builder()
                    .url(FCM_WORKER_URL)
                    .apply {
                        if (!idToken.isNullOrBlank()) {
                            addHeader("Authorization", "Bearer $idToken")
                        }
                    }
                    .post(requestBody)
                    .build()

                fcmHttpClient.newCall(request).execute().use { response ->
                    android.util.Log.d("FCM_WORKER", "Push request sent, response code: ${response.code}")
                }
            } catch (e: Exception) {
                android.util.Log.e("FCM_WORKER", "Failed to trigger SOS push via Cloudflare Worker", e)
            }
        }
    }

    /**
     * Перевантаження з повним об'єктом маяка: передає typeId, note і метадані маяка
     * у data-payload разом із динамічно сформованими title/body.
     *
     * R1: `pairId` обов'язковий — [NotificationService.validateSosPayload] на пристрої
     * партнера відкидає push без нього (fail-closed), а на тарифі Spark Worker є
     * єдиним каналом фонової доставки.
     */
    private fun triggerSosPushNotification(
        targetFcmToken: String,
        beacon: ActiveNeedBeacon,
        pairId: String
    ) {
        repoScope.launch(Dispatchers.IO) {
            try {
                val json = buildSosWorkerPayload(targetFcmToken, beacon, pairId)
                val idToken = runCatching {
                    com.google.firebase.auth.FirebaseAuth.getInstance().currentUser?.getIdToken(false)?.await()?.token
                }.getOrNull()
                val mediaType = "application/json; charset=utf-8".toMediaTypeOrNull()
                val requestBody = json.toString().toRequestBody(mediaType)
                val request = okhttp3.Request.Builder()
                    .url(FCM_WORKER_URL)
                    .apply {
                        if (!idToken.isNullOrBlank()) {
                            addHeader("Authorization", "Bearer $idToken")
                        }
                    }
                    .post(requestBody)
                    .build()

                fcmHttpClient.newCall(request).execute().use { response ->
                    android.util.Log.d("FCM_WORKER", "SOS push (beacon) sent, type=${beacon.type.id}, code=${response.code}")
                }
            } catch (e: Exception) {
                android.util.Log.e("FCM_WORKER", "Failed to trigger SOS push (beacon) via Cloudflare Worker", e)
            }
        }
    }

    override suspend fun sendNeedBeacon(pairId: String, beacon: ActiveNeedBeacon): Result<Unit> = runCatching {
        val cleanPairId = SettingsManager.sanitizePairId(pairId)
        if (cleanPairId.isEmpty()) return@runCatching
        // SOS-маяк — єдиний канал, що не підкоряється SharingGate (Fast Path безпеки),
        // але Ghost-режим і відсутність пари блокують і його.

        val now = System.currentTimeMillis()
        val existing = localPairs[cleanPairId] ?: PairData(pairId = cleanPairId)
        val updated = existing.copy(
            activeBeacon = beacon,
            activeBeaconMap = beacon.toMap(),
            updatedAt = now
        )
        localPairs[cleanPairId] = updated
        localPairsFlow.value = localPairs.toMap()

        // CRIT-04: Сувора ізоляція Ghost Mode — блокуємо будь-які мережеві звернення до запуску корутини пушу
        if (isGhostMode()) return@runCatching

        if (!beacon.isResolved) {
            repoScope.launch(Dispatchers.IO) {
                try {
                    val currentUid = sessionManager?.getActiveUserId().orEmpty().ifBlank { beacon.createdByUid }
                    var partnerUid = when {
                        !existing.guyUid.isNullOrBlank() && existing.guyUid != currentUid -> existing.guyUid
                        !existing.girlUid.isNullOrBlank() && existing.girlUid != currentUid -> existing.girlUid
                        else -> null
                    }
                    if (partnerUid.isNullOrBlank()) {
                        partnerUid = localUsers[currentUid]?.partnerUid?.takeIf { it.isNotBlank() }
                    }
                    if (partnerUid.isNullOrBlank() && firestore != null) {
                        try {
                            val coupleDoc = withTimeoutOrNull(3_000L) {
                                firestore.collection(COLLECTION_COUPLES).document(cleanPairId).get().await()
                            }
                            partnerUid = resolvePartnerUid(
                                girlUid = coupleDoc?.getString("girlUid"),
                                guyUid = coupleDoc?.getString("guyUid"),
                                currentUid = currentUid
                            )
                        } catch (e: Exception) {
                            Log.w("FirebaseRepository", "Failed to resolve partnerUid from couple doc: ${e.message}")
                        }
                    }
                    if (partnerUid.isNullOrBlank()) {
                        partnerUid = getUserAccount(currentUid).getOrNull()?.partnerUid?.takeIf { it.isNotBlank() }
                    }
                    if (partnerUid.isNullOrBlank() && firestore != null) {
                        try {
                            partnerUid = firestore.collection(COLLECTION_USERS).document(currentUid).get().await().getString("partnerUid")
                        } catch (e: Exception) {
                            Log.w("FirebaseRepository", "Failed to resolve partnerUid from user doc: ${e.message}")
                        }
                    }

                    if (!partnerUid.isNullOrBlank()) {
                        // FCM-токен партнера зберігається в публічному member-документі пари
                        // (users/{uid} закритий правилами як owner-only).
                        val targetToken = try {
                            firestore?.collection(COLLECTION_COUPLES)?.document(cleanPairId)
                                ?.collection(COLLECTION_MEMBERS)?.document(partnerUid)
                                ?.get()?.await()?.getString("fcmToken")
                        } catch (e: Exception) {
                            android.util.Log.e("FCM_WORKER", "Failed to fetch fresh fcmToken from Firestore", e)
                            null
                        }?.takeIf { it.isNotBlank() } ?: localUsers[partnerUid]?.fcmToken?.takeIf { it.isNotBlank() }

                        if (!targetToken.isNullOrBlank()) {
                            localUsers[partnerUid]?.fcmToken = targetToken
                        }

                        if (!targetToken.isNullOrBlank()) {
                            // CRIT-03: Заборонено виводити сирий FCM-токен і UID партнера в системний Logcat
                            android.util.Log.d("FCM_WORKER", "Attempting SOS push (type=${beacon.type.id}, tokenPresent=true)")
                            triggerSosPushNotification(
                                targetFcmToken = targetToken,
                                beacon = beacon,
                                pairId = cleanPairId
                            )
                        } else {
                            android.util.Log.w("FCM_WORKER", "Aborting push: partner FCM token is null or blank!")
                        }
                    } else {
                        android.util.Log.w("FCM_WORKER", "Partner UID could not be determined for pair")
                    }
                } catch (e: Exception) {
                    android.util.Log.e("FCM_WORKER", "Failed to resolve partner FCM token for SOS push", e)
                }
            }
        }

        val fs = firestore
        if (fs != null) {
            try {
                withTimeoutOrNull(6_000L) {
                    val beaconMap = beacon.toMap()
                    // PAIR-01/PATH-01: маяк публікується в couples/{pairId}, а не в закритій pairs/**.
                    val couplePayload = mutableMapOf<String, Any?>(
                        "pairId" to cleanPairId,
                        "activeBeacon" to beaconMap,
                        "updatedAt" to now
                    )
                    // A6: якщо маяк надсилає дівчина, підтверджуємо авторство полем girlUid
                    // (валідно і під час create, і під час update за isValidGirlCoupleUpdate).
                    val activeUid = resolveActiveUid()
                    if (!activeUid.isNullOrBlank() && resolveActiveRole() == UserRole.GIRL) {
                        couplePayload["girlUid"] = activeUid
                    }
                    fs.collection(COLLECTION_COUPLES)
                        .document(cleanPairId)
                        .set(couplePayload, SetOptions.merge())
                        .await()
                }
            } catch (e: Exception) {
                Log.w("FirebaseRepository", "Firestore sendNeedBeacon error: ${e.message}")
            }
        }
    }

    override suspend fun updatePairCycleSummary(pairId: String, summary: PartnerCycleSummary): Result<Unit> = runCatching {
        val cleanPairId = SettingsManager.sanitizePairId(pairId)
        if (cleanPairId.isEmpty()) return@runCatching

        val now = System.currentTimeMillis()
        val stamped = summary.copy(updatedAt = now)
        val existing = localPairs[cleanPairId] ?: PairData(pairId = cleanPairId)
        val updated = existing.copy(
            cycleSummary = stamped,
            cycleSummaryMap = stamped.toMap(),
            updatedAt = now
        )
        localPairs[cleanPairId] = updated
        localPairsFlow.value = localPairs.toMap()

        if (isGhostMode()) return@runCatching

        // MODEL-01/ZK-02: зведення публікується лише через підтверджену політику дівчини.
        // Якщо політику отримати не вдалося — хмару не оновлюємо (fail-closed, локальні дані цілі).
        val policy = resolveActiveSharingPolicy(cleanPairId) ?: return@runCatching
        val published = stamped.sanitizedForPolicy(policy = policy, isMuted = isEmergencyMuteActive(policy))
            ?: return@runCatching

        val fs = firestore
        if (fs != null) {
            try {
                withTimeoutOrNull(6_000L) {
                    val couplePayload = mutableMapOf<String, Any?>(
                        "pairId" to cleanPairId,
                        "cycleSummary" to published.toMap(),
                        "updatedAt" to now
                    )
                    // A6: зведення циклу публікує дівчина — підтверджуємо авторство girlUid,
                    // щоб запис проходив isValidGirlCoupleUpdate без зайвих читань.
                    val activeUid = resolveActiveUid()
                    if (!activeUid.isNullOrBlank() && resolveActiveRole() == UserRole.GIRL) {
                        couplePayload["girlUid"] = activeUid
                    }
                    fs.collection(COLLECTION_COUPLES)
                        .document(cleanPairId)
                        .set(couplePayload, SetOptions.merge())
                        .await()
                }
            } catch (e: Exception) {
                Log.w("FirebaseRepository", "Firestore updatePairCycleSummary error: ${e.message}")
            }
        }
    }

    override suspend fun resolveNeedBeacon(pairId: String): Result<Unit> = resolveNeedBeacon(pairId, null, null)

    override suspend fun resolveNeedBeacon(
        pairId: String,
        beaconId: String?,
        expectedCreatedAtEpochMs: Long?
    ): Result<Unit> = runCatching {
        val cleanPairId = SettingsManager.sanitizePairId(pairId)
        if (cleanPairId.isEmpty()) return@runCatching

        val now = System.currentTimeMillis()
        val existing = localPairs[cleanPairId]
        var didResolve = false
        if (existing != null) {
            val currentBeacon = existing.activeBeacon
            val matches = when {
                expectedCreatedAtEpochMs != null && currentBeacon != null -> currentBeacon.createdAtEpochMs == expectedCreatedAtEpochMs
                beaconId != null && currentBeacon != null -> currentBeacon.type.id == beaconId || currentBeacon.type.name.equals(beaconId, ignoreCase = true) || currentBeacon.createdAtEpochMs.toString() == beaconId
                else -> true
            }
            if (matches) {
                val resolvedBeacon = existing.activeBeacon?.copy(isResolved = true, resolvedAtEpochMs = now)
                val resolvedMap = existing.activeBeaconMap?.toMutableMap()?.apply {
                    put("isResolved", true)
                    put("resolvedAtEpochMs", now)
                } ?: resolvedBeacon?.toMap()
                val updated = existing.copy(
                    activeBeacon = resolvedBeacon,
                    activeBeaconMap = resolvedMap,
                    updatedAt = now
                )
                localPairs[cleanPairId] = updated
                localPairsFlow.value = localPairs.toMap()
                didResolve = true
            }
        }

        if (isGhostMode()) return@runCatching

        val fs = firestore
        if (fs != null) {
            try {
                withTimeoutOrNull(6_000L) {
                    val coupleRef = fs.collection(COLLECTION_COUPLES).document(cleanPairId)
                    // SOS-01: закриваємо маяк у транзакції й оновлюємо лише два поля.
                    // Так застаріле сповіщення не закриє новіший SOS, а typeId/note
                    // і createdByUid залишаться на місці (контракт firestore.rules).
                    var resolvedRemotely = false
                    fs.runTransaction { transaction ->
                        val snapshot = transaction.get(coupleRef)
                        if (!snapshot.exists()) return@runTransaction
                        val rawBeacon = snapshot.get("activeBeacon") as? Map<*, *> ?: return@runTransaction
                        if (rawBeacon["isResolved"] == true) return@runTransaction
                        val remoteCreatedAt = (rawBeacon["createdAtEpochMs"] as? Number)?.toLong()
                        val shouldResolve = when {
                            expectedCreatedAtEpochMs != null -> remoteCreatedAt == expectedCreatedAtEpochMs
                            beaconId != null -> {
                                val remoteType = rawBeacon["typeId"] as? String
                                remoteType == beaconId || remoteCreatedAt?.toString() == beaconId
                            }
                            else -> true
                        }
                        if (!shouldResolve) return@runTransaction
                        transaction.update(
                            coupleRef,
                            mapOf(
                                "activeBeacon.isResolved" to true,
                                "activeBeacon.resolvedAtEpochMs" to now,
                                "updatedAt" to now
                            )
                        )
                        resolvedRemotely = true
                    }.await()
                    if (resolvedRemotely) didResolve = true
                }
            } catch (e: Exception) {
                Log.w("FirebaseRepository", "Firestore resolveNeedBeacon error: ${e.message}")
            }
        }

        // A6: зависле SOS-сповіщення в шторці закривається разом із маяком.
        if (didResolve) {
            context?.let { com.bileneret.cycletracker.services.NotificationService.cancelBeaconNotification(it) }
        }
    }

    override fun observePair(pairId: String): Flow<PairData?> {
        val cleanPairId = SettingsManager.sanitizePairId(pairId)
        if (cleanPairId.isEmpty() || isGhostMode()) {
            return localPairsFlow.map { it[cleanPairId] }.distinctUntilChanged()
        }

        val fs = firestore
        if (fs == null) {
            return localPairsFlow.map { it[cleanPairId] }.distinctUntilChanged()
        }

        return callbackFlow {
            val localJob = repoScope.launch {
                localPairsFlow.map { it[cleanPairId] }.distinctUntilChanged().collect { pair ->
                    send(pair)
                }
            }

            val registration = try {
                fs.collection(COLLECTION_COUPLES)
                    .document(cleanPairId)
                    .addSnapshotListener { snapshot, error ->
                        if (error != null) {
                            Log.w("FirebaseRepository", "Firestore observePair listener error: ${error.message}")
                            return@addSnapshotListener
                        }
                        if (snapshot == null || !snapshot.exists()) return@addSnapshotListener
                        if (snapshot.metadata.hasPendingWrites()) return@addSnapshotListener

                        val rawBeacon = (snapshot.get("activeBeacon") as? Map<String, Any?>)?.toMutableMap()
                        val isTopLevelResolved = snapshot.getBoolean("activeBeacon.isResolved") == true
                        if (isTopLevelResolved && rawBeacon != null) {
                            rawBeacon["isResolved"] = true
                        }
                        val parsedBeacon = ActiveNeedBeacon.fromMap(rawBeacon)
                        val beacon = if (isTopLevelResolved || rawBeacon?.get("isResolved") == true) {
                            parsedBeacon?.copy(isResolved = true)
                        } else {
                            parsedBeacon
                        }
                        val rawCycleSummary = snapshot.get("cycleSummary") as? Map<String, Any?>
                        val parsedCycleSummary = PartnerCycleSummary.fromMap(rawCycleSummary)

                        val girlUid = snapshot.getString("girlUid")
                        val guyUid = snapshot.getString("guyUid")
                        val updatedAt = snapshot.getLong("updatedAt") ?: 0L

                        val remotePair = PairData(
                            pairId = snapshot.id,
                            girlUid = girlUid,
                            guyUid = guyUid,
                            activeBeaconMap = rawBeacon,
                            activeBeacon = beacon,
                            cycleSummaryMap = rawCycleSummary,
                            cycleSummary = parsedCycleSummary,
                            updatedAt = updatedAt
                        )

                        // Client-to-Client SOS-Маяк (Spark / Zero Cost):
                        // Показ локального системного сповіщення викликається ЛИШЕ на пристрої хлопця (isCurrentUserGuy()).
                        // MODEL-02: вікно свіжості рахується за серверним часом, а не за локальним годинником.
                        val now = serverTimeProvider.currentServerTimeMillis()
                        val activeBeacon = remotePair.getEffectiveBeacon(currentServerTimeMs = now)

                        // A6: закритий маяк зобов'язаний закрити й зависле сповіщення в шторці.
                        if (beacon?.isResolved == true) {
                            context?.let {
                                com.bileneret.cycletracker.services.NotificationService.cancelBeaconNotification(it)
                            }
                        }

                        if (activeBeacon != null && (now - activeBeacon.createdAtEpochMs) < 30 * 60 * 1000L) {
                            repoScope.launch {
                                if (isCurrentUserGuy()) {
                                    val beaconKey = "${cleanPairId}_${activeBeacon.type.name}_${activeBeacon.createdAtEpochMs}"
                                    // A6: єдиний протокол дедуплікації з FCM/Cloud Function —
                                    // ключ запам'ятовується ЛИШЕ після фактичного показу.
                                    val alreadyNotified = com.bileneret.cycletracker.services.NotificationService
                                        .isBeaconAlreadyNotified(cleanPairId, activeBeacon.type, activeBeacon.createdAtEpochMs)
                                    if (!alreadyNotified && !shownBeaconNotificationIds.contains(beaconKey)) {
                                        val shown = context?.let { ctx ->
                                            val partnerName = localUsers[girlUid ?: ""]?.firstName
                                                ?: sharedPrefs?.getString("user_${girlUid ?: ""}", null)?.let { deserializeUserAccount(it) }?.firstName
                                                ?: "Партнерка"
                                            com.bileneret.cycletracker.services.NotificationService.showLocalBeaconNotification(
                                                context = ctx,
                                                beacon = activeBeacon,
                                                partnerName = partnerName
                                            )
                                        } ?: false
                                        if (shown) {
                                            com.bileneret.cycletracker.services.NotificationService
                                                .rememberBeaconNotified(cleanPairId, activeBeacon.type, activeBeacon.createdAtEpochMs)
                                            shownBeaconNotificationIds.add(beaconKey)
                                        }
                                    }
                                }
                            }
                        }

                        // EMPATHY-11: remote snapshot from Firestore is source of truth
                        localPairs[remotePair.pairId] = remotePair
                        localPairsFlow.value = localPairs.toMap()
                    }
            } catch (e: Exception) {
                null
            }
            registration?.let { activeListeners.add(it) }

            awaitClose {
                localJob.cancel()
                registration?.let {
                    activeListeners.remove(it)
                    it.remove()
                }
            }
        }.distinctUntilChanged()
    }

    override fun deleteUserLocalData(uid: String) {
        if (uid == sessionManager?.getActiveUserId()) {
            cachedUserRole = null
        }
        val user = localUsers.remove(uid)
        localUsersFlow.value = localUsers.toMap()

        val code = user?.inviteCode
        sharedPrefs?.let { sp ->
            val editor = sp.edit()
            editor.remove("user_$uid")
            if (!code.isNullOrBlank()) {
                editor.remove("code_$code")
                editor.remove("code_${code.uppercase()}")
            }
            for ((key, value) in sp.all) {
                if (key.startsWith("code_") && value == uid) {
                    editor.remove(key)
                }
            }
            editor.apply()
        }
    }

    /**
     * DELETE-01/3A-04/3B-03: видаляє хмарні дані акаунта й підтверджує результат.
     *
     * Правила Firestore забороняють клієнту чіпати legacy `pairs/{pairId}`, тому:
     * - дівчина видаляє `couples/{pairId}` разом з усіма підколекціями;
     * - хлопець видаляє лише свій member-профіль і власні support actions,
     *   не стираючи дані партнерки (Zero-Knowledge).
     *
     * Будь-яка помилка, таймаут або непідтверджене видалення повертаються як failure:
     * UI не повинен показувати успіх, поки хмара не підтвердила очищення.
     */
    override suspend fun deleteAccountCloudData(
        uid: String,
        pairId: String?,
        inviteCode: String?
    ): Result<Unit> {
        if (uid.isBlank() || uid == GHOST_USER_UID) return Result.success(Unit)

        val fs = firestore
            ?: return Result.failure(
                IllegalStateException("Firestore недоступний: видалення акаунта потребує підключення до мережі")
            )

        return withContext(Dispatchers.IO) {
            try {
                withTimeout(CLOUD_DELETE_TIMEOUT_MS) {
                    val userRef = fs.collection(COLLECTION_USERS).document(uid)
                    val userSnapshot = userRef.get(Source.SERVER).await()
                    val profile = userAccountFromDoc(userSnapshot, uid)

                    val resolvedPairId = sequenceOf(pairId, profile?.pairId)
                        .map { SettingsManager.sanitizePairId(it) }
                        .firstOrNull { it.isNotEmpty() }
                    val resolvedInviteCode = sequenceOf(inviteCode, profile?.inviteCode)
                        .mapNotNull { it?.trim() }
                        .firstOrNull { it.isNotEmpty() }

                    var mustVerifyCoupleDeletion = false

                    if (resolvedPairId != null) {
                        val coupleRef = fs.collection(COLLECTION_COUPLES).document(resolvedPairId)
                        val coupleSnapshot = coupleRef.get(Source.SERVER).await()
                        if (coupleSnapshot.exists()) {
                            val girlUid = coupleSnapshot.getString("girlUid")
                            val guyUid = coupleSnapshot.getString("guyUid")
                            when {
                                girlUid == uid -> {
                                    deleteCoupleSubtree(fs, resolvedPairId)
                                    mustVerifyCoupleDeletion = true
                                }
                                guyUid == uid -> deleteGuyFootprint(fs, resolvedPairId, uid)
                                else -> Log.w(
                                    "FirebaseRepository",
                                    "deleteAccountCloudData: uid is not a member of the couple; couple left intact"
                                )
                            }
                        }
                    }

                    if (resolvedInviteCode != null) {
                        deleteOwnInvite(fs, resolvedInviteCode, uid)
                    }

                    // Профіль видаляємо останнім: до цього кроку повторна спроба зберігає роль/пару.
                    if (userSnapshot.exists()) {
                        userRef.delete().await()
                    }

                    val confirmation = userRef.get(Source.SERVER).await()
                    check(!confirmation.exists()) {
                        "Сервер не підтвердив видалення профілю акаунта"
                    }
                    if (mustVerifyCoupleDeletion && resolvedPairId != null) {
                        val coupleConfirmation = fs.collection(COLLECTION_COUPLES)
                            .document(resolvedPairId)
                            .get(Source.SERVER)
                            .await()
                        check(!coupleConfirmation.exists()) {
                            "Сервер не підтвердив видалення даних пари"
                        }
                    }
                }
                Result.success(Unit)
            } catch (e: TimeoutCancellationException) {
                Log.e("FirebaseRepository", "deleteAccountCloudData timed out", e)
                Result.failure(
                    IllegalStateException(
                        "Видалення хмарних даних не завершилося за ${CLOUD_DELETE_TIMEOUT_MS / 1_000} с. Повторіть спробу.",
                        e
                    )
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("FirebaseRepository", "deleteAccountCloudData failed: ${e.message}", e)
                Result.failure(e)
            }
        }
    }

    /** Видаляє колекцію порціями. Firestore не видаляє підколекції каскадно — обходимо явно. */
    private suspend fun deleteCollection(collection: CollectionReference) {
        while (true) {
            val snapshot = collection.limit(DELETE_BATCH_SIZE.toLong()).get(Source.SERVER).await()
            if (snapshot.isEmpty) return
            val batch = collection.firestore.batch()
            snapshot.documents.forEach { batch.delete(it.reference) }
            batch.commit().await()
            if (snapshot.size() < DELETE_BATCH_SIZE) return
        }
    }

    /**
     * Повне видалення кімнати пари дівчиною: події днів → дні → цикли → підтримка → учасники → пара.
     * Паралелізм обмежений, щоб не впиратися в ліміти мобільної мережі.
     */
    private suspend fun deleteCoupleSubtree(fs: FirebaseFirestore, pairId: String) {
        val coupleRef = fs.collection(COLLECTION_COUPLES).document(pairId)
        val dailyRef = coupleRef.collection(COLLECTION_DAILY)
        val days = dailyRef.get(Source.SERVER).await().documents

        days.chunked(DELETE_CONCURRENCY).forEach { chunk ->
            coroutineScope {
                chunk.map { day ->
                    async(Dispatchers.IO) {
                        deleteCollection(dailyRef.document(day.id).collection(COLLECTION_EVENTS))
                    }
                }.awaitAll()
            }
        }
        deleteCollection(dailyRef)

        listOf(COLLECTION_CYCLES, COLLECTION_SUPPORT, COLLECTION_MEMBERS).forEach { name ->
            deleteCollection(coupleRef.collection(name))
        }
        coupleRef.delete().await()
    }

    /**
     * Вихід хлопця з пари під час видалення акаунта: лише його власні сліди.
     * Щоденники, цикли й підтримка партнерки залишаються недоторканими.
     */
    private suspend fun deleteGuyFootprint(fs: FirebaseFirestore, pairId: String, uid: String) {
        val coupleRef = fs.collection(COLLECTION_COUPLES).document(pairId)
        val memberRef = coupleRef.collection(COLLECTION_MEMBERS).document(uid)
        if (memberRef.get(Source.SERVER).await().exists()) {
            memberRef.delete().await()
        }

        while (true) {
            val ownActions = coupleRef.collection(COLLECTION_SUPPORT)
                .whereEqualTo("senderUid", uid)
                .limit(DELETE_BATCH_SIZE.toLong())
                .get(Source.SERVER)
                .await()
            if (ownActions.isEmpty) break
            val batch = fs.batch()
            ownActions.documents.forEach { batch.delete(it.reference) }
            batch.commit().await()
            if (ownActions.size() < DELETE_BATCH_SIZE) break
        }

        // Відв'язуємо guyUid у couples/{pairId} (дозволено isValidGuyCoupleUpdate),
        // щоб у партнерки не висіло посилання на видалений UID.
        coupleRef.update(
            mapOf(
                "guyUid" to null,
                "updatedAt" to System.currentTimeMillis()
            )
        ).await()
    }

    /** Видаляє invite-документ лише якщо він належить користувачу, якого видаляють. */
    private suspend fun deleteOwnInvite(fs: FirebaseFirestore, code: String, uid: String) {
        val inviteRef = fs.collection(COLLECTION_INVITES).document(code)
        val snapshot = inviteRef.get(Source.SERVER).await()
        if (snapshot.exists() && snapshot.getString("girlUid") == uid) {
            inviteRef.delete().await()
        }
    }

    override fun observeFailedSyncCount(): Flow<Int> {
        return cycleDao?.observeFailedSyncCount() ?: kotlinx.coroutines.flow.flowOf(0)
    }

    override suspend fun retryFailedSync(): Int {
        val count = cycleDao?.retryFailedSyncTasks() ?: 0
        if (count > 0 && context != null) {
            SyncWorker.enqueue(context)
        }
        return count
    }

    override suspend fun retryFailedSyncs(): Int = retryFailedSync()

    override suspend fun quarantineDeadLetterTasks(): Int {
        return cycleDao?.quarantineDeadLetterTasks() ?: 0
    }

    override suspend fun clearDeadLetterTasks(): Int {
        return cycleDao?.clearDeadLetterTasks() ?: 0
    }

    override fun observeDeadLetterCount(): Flow<Int> {
        return cycleDao?.observeDeadLetterCount() ?: kotlinx.coroutines.flow.flowOf(0)
    }

}

/**
 * R1: тіло запиту до Cloudflare Worker для фонового SOS-пуша.
 *
 * `pairId` кладеться в payload, бо [com.bileneret.cycletracker.services.validateSosPayload]
 * на пристрої партнера працює fail-closed і відкидає SOS без точного збігу пари.
 * Title/body формуються тут же, щоб Worker і приймач залишалися узгодженими.
 */
internal fun buildSosWorkerPayload(
    targetFcmToken: String,
    beacon: ActiveNeedBeacon,
    pairId: String
): JSONObject {
    val pushTitle = "Партнерка потребує допомоги ${beacon.type.emoji}"
    val pushBody = if (!beacon.note.isNullOrBlank()) {
        "${beacon.type.title}: ${beacon.note}"
    } else {
        beacon.type.title
    }
    return JSONObject().apply {
        put("targetToken", targetFcmToken)
        put("title", pushTitle)
        put("body", pushBody)
        put("action", "SOS_BEACON")
        if (pairId.isNotBlank()) {
            put("pairId", pairId)
        }
        // Дані маяка — для точного відновлення типу в onMessageReceived
        put("typeId", beacon.type.id)
        put("createdByUid", beacon.createdByUid)
        put("createdAtEpochMs", beacon.createdAtEpochMs)
        beacon.note?.let { put("note", it) }
    }
}

/**
 * Поля, захищені від перезапису з remote для ролі GIRL.
 * Ці дані ZK-очищаються перед записом у Firestore (див. saveDailyDocument),
 * тому remote-версія завжди порожня — не перезаписуємо локальні значення.
 */
internal val GIRL_PRIVATE_FIELDS_NEVER_FROM_REMOTE = setOf(
    "sexType", "intimacyTags", "cervicalMucus", "notes", "quickSymptoms", "sosSymptom",
    "symptoms", "pillsSummary", "bbt", "weightKg", "sleepMinutes", "stepsCount"
)

/** Відомі ZK-категорії симптомів: такі значення в локальному списку — уже маска, а не дані. */
private val KNOWN_MASKED_SYMPTOM_CATEGORIES = setOf(
    "PAIN", "HEAD_SENSITIVITY", "FATIGUE", "MALAISE",
    "EMOTIONAL_SENSITIVITY", "PHYSICAL_DISCOMFORT",
    "SKIN_CHANGES", "SLEEP_DISTURBANCE", "PHYSICAL_MALAISE",
    "GENERAL_MALAISE"
)

private fun List<String>.withoutMaskedCategories(): List<String> =
    filterNot { it.trim().uppercase(java.util.Locale.ROOT) in KNOWN_MASKED_SYMPTOM_CATEGORIES }

/**
     * Безпечне злиття віддаленого Firestore-документа з локальною Room-сутністю для ролі GIRL.
     * ІНВАРІАНТ (ZK-03): приватні поля (інтимність, слиз, нотатки, симптоми, SOS, ліки,
     * біометрія) беруться ЛИШЕ з локальної БД і ніколи не затираються порожніми/замаскованими
 * значеннями shared-документа.
 */
internal fun mergeGirlDocumentSafely(
    localDoc: DailyDocumentEntity,
    remote: DailyDocument
): DailyDocumentEntity {
    val effFlow = remote.flowIntensity.takeIf { !it.isNullOrBlank() } ?: localDoc.flowIntensity
    val isExplicitNonPeriod = effFlow.isNotBlank() && !BleedingIntensity.fromValue(effFlow).isPeriod
    val mergedIsPeriodDay = (remote.isPeriodDay || localDoc.isPeriodDay) && !isExplicitNonPeriod

    // Замасковані категорії з хмари не забруднюють сирі локальні симптоми.
    val mergedSymptoms = (remote.symptoms.withoutMaskedCategories() + localDoc.symptoms).distinct()
    val mergedQuickSymptoms = (remote.quickSymptoms.withoutMaskedCategories() + localDoc.quickSymptoms).distinct()
    // З хмари приймаємо лише КОК-маркери: інші назви препаратів там замасковані.
    val remoteCocMarkers = remote.pillsSummary.filter { it.contains(COC_ACTIVE_PILL_NAME) || it.contains(COC_PLACEBO_PILL_NAME) }
    val mergedPills = (localDoc.pillsSummary + remoteCocMarkers).distinct()

    return localDoc.copy(
        // Поля, які дозволено синхронізувати з remote:
        isPeriodDay    = mergedIsPeriodDay,
        flowIntensity  = effFlow,
        ovulationTestResult = remote.ovulationTestResult.takeIf { !it.isNullOrBlank() } ?: localDoc.ovulationTestResult,
        isDisturbedTemp = remote.isDisturbedTemp || localDoc.isDisturbedTemp,
        symptoms       = mergedSymptoms,
        shiftFactors   = (remote.shiftFactors + localDoc.shiftFactors).distinct(),
        moods          = (remote.moods + localDoc.moods).distinct(),
        quickEventsTags = (remote.quickEventsTags.withoutMaskedCategories() + localDoc.quickEventsTags).distinct(),
        pillsSummary   = mergedPills,
        updatedAt      = if (remote.updatedAt > 0) remote.updatedAt else localDoc.updatedAt,

        // ЗАХИЩЕНІ ПОЛЯ — беремо лише з localDoc, ігноруємо remote:
        sexType       = localDoc.sexType,       // ZK: remote завжди порожній
        intimacyTags  = localDoc.intimacyTags,  // ZK: remote завжди порожній
        cervicalMucus = localDoc.cervicalMucus, // ZK: remote завжди порожній
        notes         = localDoc.notes,         // ZK: remote завжди порожній
        quickSymptoms = mergedQuickSymptoms,
        sosSymptom    = localDoc.sosSymptom,    // ZK: raw SOS не синхронізується
        bbt           = localDoc.bbt,
        weightKg      = localDoc.weightKg,
        sleepMinutes  = localDoc.sleepMinutes,
        stepsCount    = localDoc.stepsCount
    )
}

