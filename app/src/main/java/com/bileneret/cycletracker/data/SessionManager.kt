package com.bileneret.cycletracker.data

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import com.bileneret.cycletracker.data.security.createEncryptedPrefsOrNull
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

const val GHOST_USER_UID = "local_ghost_user"
const val GHOST_USER_EMAIL = "offline@local"
const val PREFS_PERSISTENT_USERS = "cycle_tracker_persistent_users"
const val KEY_EXPLICIT_GHOST_MODE = "is_ghost_mode"

/**
 * Менеджер користувацької сесії й автономного режиму (Local-First / Ghost Mode).
 * Централізує авторизацію, перемикає режим роботи між хмарною зв'язкою та ізольованим Room,
 * запобігає мережевим викликам в автономному режимі.
 *
 * STORAGE-01: Keystore/EncryptedSharedPreferences відкриваються ліниво й лише у фоні
 * (suspend-методи йдуть у [Dispatchers.IO]), а не в конструкторі на main thread.
 * Недоступність сховища більше не маскується: вона логується й видима через
 * [isPersistentStorageAvailable]; профілі при цьому живуть в in-memory fallback.
 */
class SessionManager(
    private val context: Context? = null,
    private val sharedPrefs: SharedPreferences? = null,
    private val settingsManager: SettingsManager? = runCatching {
        context?.let { SettingsManager(it) }
    }.getOrNull(),
    private val firebaseAuthSupplier: () -> String? = {
        runCatching {
            com.google.firebase.auth.FirebaseAuth.getInstance().currentUser?.uid
        }.getOrNull()
    }
) {

    companion object {
        private const val TAG = "SessionManager"
        private const val GHOST_PROFILE_KEY = "user_$GHOST_USER_UID"
    }

    // In-memory fallback для ізольованого тестування без SharedPreferences / Context
    private val inMemoryUsers = mutableMapOf<String, String>()
    private var inMemoryExplicitGhostMode: Boolean = false

    @Volatile
    private var storageResolved = false

    @Volatile
    private var cachedPrefs: SharedPreferences? = null

    /**
     * Ліниве відкриття зашифрованого сховища. Жодного Keystore/диска в конструкторі.
     * Помилка відкриття логується один раз; застосунок продовжує працювати на in-memory кеші.
     */
    private fun persistentPrefs(): SharedPreferences? {
        if (storageResolved) return cachedPrefs
        synchronized(this) {
            if (!storageResolved) {
                cachedPrefs = sharedPrefs ?: context?.applicationContext?.let {
                    createEncryptedPrefsOrNull(it, PREFS_PERSISTENT_USERS)
                }
                storageResolved = true
                if (context != null && cachedPrefs == null) {
                    Log.e(
                        TAG,
                        "Persistent profile storage is unavailable; profiles fall back to memory"
                    )
                }
            }
            return cachedPrefs
        }
    }

    /**
     * true, якщо зашифровані профілі реально зберігаються на диск.
     * Виклик ініціалізує сховище, тому не використовувати на main thread без необхідності.
     */
    fun isPersistentStorageAvailable(): Boolean = persistentPrefs() != null

    /**
     * Безпечна ініціалізація профілю Ghost-користувача в SharedPreferences.
     * Гарантує наявність дефолтних фізіологічних метрик у локальному сховищі.
     * Викликається ліниво під час першого читання профілю, а не з конструктора.
     */
    private fun ensureGhostProfileInitialized() {
        runCatching {
            val existing = persistentPrefs()?.getString(GHOST_PROFILE_KEY, null)
                ?: inMemoryUsers[GHOST_PROFILE_KEY]
            if (existing.isNullOrBlank()) {
                saveGhostProfileToStorage(createDefaultGhostUserAccount())
            }
        }.onFailure { e ->
            Log.w(TAG, "Failed to initialize ghost profile: ${e.message}")
        }
    }

    private fun createDefaultGhostUserAccount(role: UserRole = UserRole.GIRL): UserAccount {
        val now = System.currentTimeMillis()
        return UserAccount(
            uid = GHOST_USER_UID,
            email = GHOST_USER_EMAIL,
            role = role.name,
            firstName = if (role == UserRole.GIRL) "Користувач" else "Партнер",
            lastName = "",
            age = 25,
            birthDate = null,
            avatarUri = "",
            inviteCode = null,
            pairId = null,
            partnerUid = null,
            isOnboardingCompleted = true,
            averageCycleLength = 28,
            averagePeriodLength = 5,
            sharingPolicy = SharingPolicy(),
            isPcosMode = false,
            isContraceptiveMode = false,
            createdAt = now,
            updatedAt = now
        )
    }

    private fun saveGhostProfileToStorage(user: UserAccount) {
        val key = "user_${user.uid}"
        val json = user.serializeToJson()
        runCatching {
            persistentPrefs()?.edit()?.putString(key, json)?.apply()
        }
        inMemoryUsers[key] = json
    }

    /**
     * Повертає активний ідентифікатор користувача:
     * - Реальний UID із Firebase Auth, якщо користувач явно авторизований і не ввімкнено примусовий Ghost-режим.
     * - [GHOST_USER_UID] ("local_ghost_user") в усіх інших випадках (офлайн, відсутність сесії, автономний режим).
     */
    fun getActiveUserId(): String {
        if (isGhostMode()) {
            return GHOST_USER_UID
        }
        val cloudUid = firebaseAuthSupplier()
        return if (!cloudUid.isNullOrBlank()) cloudUid else GHOST_USER_UID
    }

    /**
     * Перевіряє, чи був явно активований автономний Ghost-режим користувачем.
     */
    fun isExplicitGhostMode(): Boolean {
        return runCatching {
            persistentPrefs()?.getBoolean(KEY_EXPLICIT_GHOST_MODE, inMemoryExplicitGhostMode)
                ?: inMemoryExplicitGhostMode
        }.getOrDefault(inMemoryExplicitGhostMode)
    }

    /**
     * Перевіряє, чи активний Ghost-режим (Local-First):
     * - Повертає true, якщо користувач явно активував автономний режим
     *   АБО відсутня валідна сесія Firebase Auth.
     */
    fun isGhostMode(): Boolean {
        if (isExplicitGhostMode()) return true
        val cloudUid = firebaseAuthSupplier()
        return cloudUid.isNullOrBlank()
    }

    /**
     * Встановлює прапорець явного перемикання в автономний Ghost-режим.
     */
    fun setGhostMode(enabled: Boolean) {
        inMemoryExplicitGhostMode = enabled
        runCatching {
            persistentPrefs()?.edit()?.putBoolean(KEY_EXPLICIT_GHOST_MODE, enabled)?.apply()
        }
    }

    /**
     * Створює локальний Ghost-профіль або відновлює вже наявний.
     * 3A-03: повторний вхід в автономний режим більше не перезаписує ім'я/вік дефолтами.
     */
    suspend fun createGhostProfile(role: UserRole = UserRole.GIRL): UserAccount =
        withContext(Dispatchers.IO) {
            val existing = readGhostProfile()
            val ghost = existing ?: createDefaultGhostUserAccount(role)
            if (existing == null) {
                saveGhostProfileToStorage(ghost)
            }
            setGhostMode(true)

            persistSessionSafely {
                saveSession(
                    userId = GHOST_USER_UID,
                    email = GHOST_USER_EMAIL,
                    pairId = ghost.pairId ?: ""
                )
                saveUserProfile(
                    role = ghost.userRole,
                    firstName = ghost.firstName,
                    lastName = ghost.lastName,
                    avatarUri = ghost.avatarUri,
                    inviteCode = ghost.inviteCode,
                    pairId = ghost.pairId ?: ""
                )
                setOnboardingCompleted(true)
            }
            ghost
        }

    /**
     * Зчитує поточний Ghost-профіль із SharedPreferences (або in-memory кешу).
     */
    fun getGhostProfile(): UserAccount? {
        ensureGhostProfileInitialized()
        return readGhostProfile()
    }

    /**
     * Профіль активного користувача (без мережевих запитів).
     * Ghost-режим повертає Ghost-профіль; інакше — кешований профіль uid із Firebase Auth.
     * Використовується, коли політику приватності потрібно отримати поза FirebaseRepository
     * (наприклад, під час імпорту Flo в [com.bileneret.cycletracker.data.CycleRepository]).
     */
    fun getActiveUserAccount(): UserAccount? {
        val uid = runCatching { getActiveUserId() }.getOrNull().orEmpty()
        if (uid.isBlank()) return null
        if (uid == GHOST_USER_UID) return getGhostProfile()
        val json = runCatching { persistentPrefs()?.getString("user_$uid", null) }.getOrNull()
            ?: inMemoryUsers["user_$uid"]
        return json?.let { deserializeUserAccount(it) }
    }

    private fun readGhostProfile(): UserAccount? {
        val json = runCatching {
            persistentPrefs()?.getString(GHOST_PROFILE_KEY, null)
        }.getOrNull() ?: inMemoryUsers[GHOST_PROFILE_KEY]
        return json?.let { deserializeUserAccount(it) }
    }

    /**
     * Безшовне перенесення локального профілю на новий Cloud UID під час зв'язування акаунта.
     * COR-01: скасування корутини прокидається, а не ковтається runCatching.
     */
    suspend fun linkCloudAccount(newUid: String, newEmail: String): UserAccount =
        withContext(Dispatchers.IO) {
            setGhostMode(false)
            val existingGhost = getGhostProfile() ?: createDefaultGhostUserAccount()
            val migratedAccount = existingGhost.copy(
                uid = newUid,
                email = newEmail,
                updatedAt = System.currentTimeMillis()
            )
            val key = "user_$newUid"
            val json = migratedAccount.serializeToJson()
            runCatching {
                persistentPrefs()?.edit()?.putString(key, json)?.apply()
            }
            inMemoryUsers[key] = json

            persistSessionSafely {
                saveSession(
                    userId = newUid,
                    email = newEmail,
                    pairId = migratedAccount.pairId ?: ""
                )
                setOnboardingCompleted(true)
            }
            migratedAccount
        }

    /**
     * Запис session-стану не повинен валити вхід через збій диска,
     * але зобов'язаний прокидати скасування корутини.
     */
    private suspend fun persistSessionSafely(block: suspend SettingsManager.() -> Unit) {
        val manager = settingsManager ?: return
        try {
            manager.block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Failed to persist session state: ${e.message}", e)
        }
    }
}
