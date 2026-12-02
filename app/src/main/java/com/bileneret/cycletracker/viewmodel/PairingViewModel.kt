package com.bileneret.cycletracker.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bileneret.cycletracker.data.FirebaseRepository
import com.bileneret.cycletracker.data.SettingsManager
import com.bileneret.cycletracker.data.UserAccount
import com.bileneret.cycletracker.data.UserRole
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.security.SecureRandom

/**
 * Криптографічно стійкий генератор 6-значних кодів запрошення.
 *
 * 3A-24: алфавіт обмежено Base36 у ВЕРХНЬОМУ регістрі. Раніше генератор видавав
 * змішаний регістр (Base62), а пошук у Firestore чутливий до регістру — введення коду
 * в іншому регістрі давало «код не знайдено». Тепер генерація й нормалізація введення
 * (`normalizeInviteCode`) узгоджені: код завжди у верхньому регістрі.
 */
object InviteCodeGenerator {
    private const val ALPHABET = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ"
    private val secureRandom = SecureRandom()

    fun generateCode(length: Int = 6): String {
        return (1..length)
            .map { ALPHABET[secureRandom.nextInt(ALPHABET.length)] }
            .joinToString("")
    }
}

/**
 * Криптографічно стійкий генератор 6-значних числових PIN-кодів [0-9].
 */
object PairingPinGenerator {
    private val secureRandom = SecureRandom()

    fun generatePin(length: Int = 6): String {
        return (1..length)
            .map { secureRandom.nextInt(10) }
            .joinToString("")
    }

    fun isValidPin(pin: String): Boolean {
        return pin.length == 6 && pin.all { it.isDigit() }
    }
}

/**
 * Протокол корисного навантаження (Payload) QR-коду зв'язування пари з TTL 15 хвилин.
 */
data class PairingQrPayload(
    val pairId: String,
    val inviterUid: String,
    val timestamp: Long = System.currentTimeMillis()
) {
    fun toJson(): String {
        return JSONObject().apply {
            put("pairId", pairId)
            put("inviterUid", inviterUid)
            put("timestamp", timestamp)
        }.toString()
    }

    fun isExpired(now: Long = System.currentTimeMillis()): Boolean {
        return Companion.isExpired(timestamp, now)
    }

    companion object {
        const val TTL_MILLIS: Long = 15 * 60 * 1000L // 15 хвилин
        const val CLOCK_SKEW_TOLERANCE_MS: Long = 5 * 60 * 1000L // 5 хвилин

        fun isExpired(timestamp: Long, now: Long = System.currentTimeMillis()): Boolean {
            return (now - timestamp) > TTL_MILLIS || (timestamp - now) > CLOCK_SKEW_TOLERANCE_MS
        }

        fun fromJson(jsonStr: String): PairingQrPayload? {
            return try {
                val obj = JSONObject(jsonStr)
                PairingQrPayload(
                    pairId = obj.getString("pairId"),
                    inviterUid = obj.getString("inviterUid"),
                    timestamp = obj.getLong("timestamp")
                )
            } catch (e: Exception) {
                null
            }
        }
    }
}

/**
 * Стани процесу створення та зв'язування пари.
 */
sealed interface PairingUiState {
    object Idle : PairingUiState
    object Loading : PairingUiState
    data class CodeGenerated(val code: String) : PairingUiState
    data class Connected(val partnerName: String, val pairId: String) : PairingUiState
    object Unlinked : PairingUiState
    data class Error(val message: String) : PairingUiState
}

/**
 * C2: незмінність `createdAt`. Профіль `users/{uid}` створюється один раз (AuthViewModel),
 * а онбординг повторно зберігає профіль уже з іншим `createdAt`, порушуючи
 * `request.resource.data.createdAt == resource.data.createdAt` у firestore.rules.
 */
internal fun resolvePreservedCreatedAt(
    existing: UserAccount?,
    now: Long = System.currentTimeMillis()
): Long = existing?.createdAt?.takeIf { it > 0L } ?: now

/**
 * C2: після `unlinkPair()` GUY потрапляє на крок «Зв'язок» з `age = 0` — вік потрібно
 * підтягнути з уже збереженого профілю `users/{uid}`, а не відхиляти синхронно.
 */
internal fun resolveGuyAge(inputAge: Int, existing: UserAccount?): Int? =
    inputAge.takeIf { it > 0 } ?: existing?.age?.takeIf { it > 0 }

/** C2: ім'я під час повторного зв'язування також підтягується зі збереженого профілю. */
internal fun resolveGuyFirstName(inputFirstName: String, existing: UserAccount?): String =
    inputFirstName.trim().ifBlank { existing?.firstName?.trim().orEmpty() }

/**
 * C2/3B-15: перемикач приватності не повинен відкочувати свіжіший профіль
 * (аватар, СПКЯ, ПІБ), що надійшов з потоку після останнього знімка.
 */
internal fun resolveAccountBaseForPolicy(userAccount: UserAccount, snapshot: UserAccount?): UserAccount {
    val candidate = snapshot?.takeIf { it.uid == userAccount.uid }
    return if (candidate != null && candidate.updatedAt >= userAccount.updatedAt) candidate else userAccount
}

/**
 * ViewModel керування онбордингом, генерацією кодів і зв'язуванням/відв'язуванням пари.
 */
class PairingViewModel(
    private val repository: FirebaseRepository,
    private val settingsManager: SettingsManager
) : ViewModel() {

    companion object {
        /**
         * 3A-24: єдина нормалізація введеного коду запрошення.
         * Пробіли видаляються (код часто копіюють групами), регістр приводиться до верхнього —
         * генератор [InviteCodeGenerator] видає лише верхній регістр.
         */
        fun normalizeInviteCode(raw: String): String = raw.trim().replace(" ", "").uppercase()

        /**
         * 3B-05: локальний `content://` URI Photo Picker не можна надсилати у Firestore —
         * на іншому пристрої/у партнера він гарантовано не відкриється.
         */
        fun cloudSafeAvatarUri(raw: String): String =
            if (raw.startsWith("content://")) "" else raw
    }

    private val _uiState = MutableStateFlow<PairingUiState>(PairingUiState.Idle)
    val uiState: StateFlow<PairingUiState> = _uiState.asStateFlow()

    private val _currentInviteCode = MutableStateFlow<String?>(null)
    val currentInviteCode: StateFlow<String?> = _currentInviteCode.asStateFlow()

    /**
     * 3B-15: останній збережений знімок профілю. Перемикачі приватності надходять
     * із застарілим `userAccount` з композиції; щоб швидкі тапи не затирали
     * паралельні зміни (аватар, СПКЯ, ПІБ), застосовуємо політику до останнього знімка.
     */
    private var latestAccountSnapshot: UserAccount? = null

    /**
     * Завершення налаштування профілю для ролі GIRL:
     * Генерує 6-значний код запрошення (Base36, верхній регістр), зберігає профіль
     * у Firestore і DataStore. Код публікується лише після підтвердженого запису в хмару.
     */
    fun completeGirlProfile(
        uid: String,
        email: String,
        firstName: String,
        lastName: String,
        age: Int,
        birthDate: String?,
        avatarUri: String
    ) {
        if (firstName.isBlank()) {
            _uiState.value = PairingUiState.Error("Ім'я обов'язкове для заповнення")
            return
        }
        if (age <= 0) {
            _uiState.value = PairingUiState.Error("Вік обов'язковий для заповнення")
            return
        }

        viewModelScope.launch {
            _uiState.value = PairingUiState.Loading
            try {
                val code = InviteCodeGenerator.generateCode(6)
                val pairId = "pair_$code"

                val resolvedUid = uid.ifBlank {
                    com.google.firebase.auth.FirebaseAuth.getInstance().currentUser?.uid.orEmpty()
                }.ifBlank {
                    "user_${System.currentTimeMillis()}"
                }

                val resolvedEmail = email.ifBlank {
                    com.google.firebase.auth.FirebaseAuth.getInstance().currentUser?.email.orEmpty()
                }

                // C2: вихідний createdAt профілю має зберегтися, інакше правило
                // `createdAt == resource.data.createdAt` відхилить збереження онбордингу.
                val existingGirlAccount = repository.getUserAccountLocal(resolvedUid)
                    ?: runCatching { repository.getUserAccount(resolvedUid).getOrNull() }.getOrNull()

                val girlAccount = UserAccount(
                    uid = resolvedUid,
                    email = resolvedEmail,
                    role = UserRole.GIRL.name,
                    firstName = firstName.trim(),
                    lastName = lastName.trim(),
                    age = age,
                    birthDate = birthDate,
                    avatarUri = cloudSafeAvatarUri(avatarUri),
                    inviteCode = code,
                    pairId = pairId,
                    partnerUid = null,
                    isOnboardingCompleted = true,
                    createdAt = resolvePreservedCreatedAt(existingGirlAccount)
                )

                // 3A-12: код вважається створеним лише після ПІДТВЕРДЖЕНОГО запису в хмару.
                // Будь-яка помилка (мережа, таймаут, правила, квота) — це Error, а не «код готовий».
                try {
                    kotlinx.coroutines.withTimeout(15_000L) {
                        repository.saveUserAccount(girlAccount).getOrThrow()
                    }
                } catch (e: Exception) {
                    Log.w("PairingViewModel", "Firestore sync failed: ${e.message}")
                    _uiState.value = PairingUiState.Error(describeCodePublishingError(e))
                    return@launch
                }

                // Гарантовано зберігаємо в локальний DataStore
                settingsManager.saveUserProfile(
                    role = UserRole.GIRL,
                    firstName = firstName.trim(),
                    lastName = lastName.trim(),
                    avatarUri = avatarUri,
                    inviteCode = code,
                    pairId = pairId
                )

                _currentInviteCode.value = code
                _uiState.value = PairingUiState.CodeGenerated(code)
                Log.d("PairingViewModel", "Профіль дівчини створено, згенеровано код: $code")
            } catch (e: Exception) {
                Log.e("PairingViewModel", "Помилка під час збереження профілю дівчини", e)
                _uiState.value = PairingUiState.Error(e.localizedMessage ?: "Не вдалося зберегти профіль")
            }
        }
    }

    /**
     * Верифікація та прив'язка для ролі GUY:
     * Хлопець вводить 6-значний код -> шукаємо дівчину у Firestore -> зв'язуємо акаунти.
     */
    fun verifyAndConnectGuy(
        guyUid: String,
        guyEmail: String,
        firstName: String,
        lastName: String,
        age: Int,
        birthDate: String?,
        avatarUri: String,
        inviteCode: String
    ) {
        val cleanCode = normalizeInviteCode(inviteCode)
        if (cleanCode.length != 6) {
            _uiState.value = PairingUiState.Error("Код має містити рівно 6 символів")
            return
        }
        // C2: ім'я та вік більше НЕ відхиляються синхронно. Після `unlinkPair()` GUY
        // потрапляє на крок «Зв'язок» з очищеним профілем (age = 0, ім'я порожнє), але дані
        // збереглися в `users/{uid}` — їх потрібно підтягнути перед валідацією.

        viewModelScope.launch {
            _uiState.value = PairingUiState.Loading
            try {
                val resolvedGuyUid = guyUid.ifBlank {
                    com.google.firebase.auth.FirebaseAuth.getInstance().currentUser?.uid.orEmpty()
                }.ifBlank {
                    "user_${System.currentTimeMillis()}"
                }

                val resolvedGuyEmail = guyEmail.ifBlank {
                    com.google.firebase.auth.FirebaseAuth.getInstance().currentUser?.email.orEmpty()
                }

                val findResult = kotlinx.coroutines.withTimeout(15_000L) {
                    repository.findGirlByInviteCode(cleanCode)
                }

                val girl = findResult.getOrElse { e ->
                    Log.e("PairingViewModel", "Помилка пошуку партнерки", e)
                    val msg = e.message.orEmpty()
                    val userMsg = when {
                        msg.contains("Cloud Firestore API has not been used", ignoreCase = true) ||
                        msg.contains("is disabled", ignoreCase = true) -> {
                            "Cloud Firestore не активовано у Firebase Console. Створіть базу даних у консолі."
                        }
                        msg.contains("PERMISSION_DENIED", ignoreCase = true) -> {
                            "Доступ до бази даних заборонено правилами безпеки Firestore."
                        }
                        msg.contains("RESOURCE_EXHAUSTED", ignoreCase = true) ||
                        msg.contains("Quota exceeded", ignoreCase = true) -> {
                            "Перевищено денну квоту Firebase Firestore (Spark Plan). Сервер тимчасово блокує запити до хмари. Спробуйте пізніше."
                        }
                        msg.contains("UNAVAILABLE", ignoreCase = true) ||
                        e is java.net.UnknownHostException ||
                        e is java.io.IOException -> {
                            "Сервер недоступний. Перевірте підключення до інтернету."
                        }
                        else -> {
                            "Помилка сервера під час пошуку: ${e.localizedMessage ?: msg}"
                        }
                    }
                    _uiState.value = PairingUiState.Error(userMsg)
                    return@launch
                }

                if (girl == null) {
                    _uiState.value = PairingUiState.Error(
                        "Код не знайдено в базі даних. Якщо код було створено нещодавно, можливо, він не зберігся на сервері через вичерпання денного ліміту записів Firebase (Spark Plan: 20,000 writes). Перевірте консоль Firebase або повторіть після скидання квоти."
                    )
                    return@launch
                }

                if (!girl.partnerUid.isNullOrBlank() && girl.partnerUid != resolvedGuyUid) {
                    _uiState.value = PairingUiState.Error("До цієї партнерки вже прив'язано інший акаунт")
                    return@launch
                }

                val pairId = girl.pairId?.ifBlank { "pair_${girl.inviteCode}" } ?: "pair_${cleanCode}"

                // C2: збережений профіль — джерело віку/імені/createdAt під час
                // повторного зв'язування після розриву зв'язку.
                val existingGuyAccount = repository.getUserAccountLocal(resolvedGuyUid)
                    ?: runCatching { repository.getUserAccount(resolvedGuyUid).getOrNull() }.getOrNull()

                val resolvedAge = resolveGuyAge(age, existingGuyAccount)
                if (resolvedAge == null) {
                    _uiState.value = PairingUiState.Error("Вік обов'язковий для заповнення")
                    return@launch
                }
                val resolvedFirstName = resolveGuyFirstName(firstName, existingGuyAccount)
                if (resolvedFirstName.isBlank()) {
                    _uiState.value = PairingUiState.Error("Ім'я обов'язкове для заповнення")
                    return@launch
                }
                val resolvedLastName = lastName.trim()
                    .ifBlank { existingGuyAccount?.lastName?.trim().orEmpty() }

                val guyAccount = UserAccount(
                    uid = resolvedGuyUid,
                    email = resolvedGuyEmail,
                    role = UserRole.GUY.name,
                    firstName = resolvedFirstName,
                    lastName = resolvedLastName,
                    age = resolvedAge,
                    birthDate = birthDate,
                    avatarUri = cloudSafeAvatarUri(avatarUri),
                    inviteCode = null,
                    pairId = pairId,
                    partnerUid = girl.uid,
                    isOnboardingCompleted = true,
                    createdAt = resolvePreservedCreatedAt(existingGuyAccount),
                    // Зберігаємо наявний FCM-токен: інакше merge-запис обнулить його
                    // в users/{uid} і members/{uid}, і SOS-пуш партнерки не дійде
                    // до наступного syncCurrentFcmToken().
                    fcmToken = existingGuyAccount?.fcmToken
                )

                // Зберігаємо профіль хлопця та зв'язуємо обох
                kotlinx.coroutines.withTimeout(15_000L) {
                    repository.saveUserAccount(guyAccount).getOrThrow()
                    repository.linkCoupleByInvite(girlUid = girl.uid, guyUid = resolvedGuyUid, pairId = pairId).getOrThrow()
                }

                settingsManager.saveUserProfile(
                    role = UserRole.GUY,
                    firstName = resolvedFirstName,
                    lastName = resolvedLastName,
                    avatarUri = avatarUri,
                    pairId = pairId
                )
                settingsManager.updatePairId(pairId)
                settingsManager.setOnboardingCompleted(true)

                _uiState.value = PairingUiState.Connected(partnerName = girl.firstName, pairId = pairId)
                Log.d("PairingViewModel", "Пару успішно зв'язано: ${girl.firstName} і $resolvedFirstName")
            } catch (e: Exception) {
                Log.e("PairingViewModel", "Помилка під час зв'язування пари", e)
                val msg = e.message.orEmpty()
                val userMsg = when {
                    msg.contains("Cloud Firestore API has not been used", ignoreCase = true) ||
                    msg.contains("is disabled", ignoreCase = true) -> {
                        "Cloud Firestore не активовано у Firebase Console. Створіть базу даних у консолі."
                    }
                    msg.contains("PERMISSION_DENIED", ignoreCase = true) -> {
                        "Доступ до бази даних заборонено правилами Firestore."
                    }
                    else -> e.localizedMessage ?: "Збій під час підключення до коду"
                }
                _uiState.value = PairingUiState.Error(userMsg)
            }
        }
    }

    /**
     * Розрив зв'язку (Unlink) пари:
     * Обнуляє зв'язку в обох партнерів, а для дівчини миттєво генерує новий код запрошення,
     * назавжди інвалідуючи старий.
     */
    fun unlinkPair(currentUid: String) {
        viewModelScope.launch {
            _uiState.value = PairingUiState.Loading
            try {
                val newCode = InviteCodeGenerator.generateCode(6)
                // 3A-07: помилка хмарної транзакції пробрасується назовні (Block #1),
                // тому локальні дані нижче не чіпаємо до підтвердженого розриву.
                repository.unlinkCouple(currentUid = currentUid, newInviteCodeForGirl = newCode).getOrThrow()

                // Оновлюємо локальний стан DataStore
                val currentAccount = repository.getUserAccount(currentUid).getOrNull()
                val role = currentAccount?.userRole ?: settingsManager.userRole.firstOrNull()?.let {
                    runCatching { UserRole.valueOf(it) }.getOrNull()
                }
                if (role == UserRole.GIRL) {
                    val girlPairId = "pair_$currentUid"
                    settingsManager.updatePairId(girlPairId)
                    settingsManager.updateInviteCode(newCode)
                    _currentInviteCode.value = newCode
                } else {
                    settingsManager.updatePairId("")
                    settingsManager.updateInviteCode(null)
                    _currentInviteCode.value = null
                    // 3A-07: синхронний повний wipe (Room + кеш профілів + listeners),
                    // а не частковий clearAllLocalData(), який залишав профілі та кеш.
                    repository.wipeAllLocalData()
                }
                _uiState.value = PairingUiState.Unlinked
                Log.d("PairingViewModel", "Зв'язок пари розірвано. Для дівчини створено новий код: $newCode")
            } catch (e: Exception) {
                Log.e("PairingViewModel", "Помилка розриву зв'язку", e)
                _uiState.value = PairingUiState.Error(describeUnlinkError(e))
            }
        }
    }

    /**
     * Скидання поточного стану в Idle.
     */
    fun resetState() {
        _uiState.value = PairingUiState.Idle
    }

    /**
     * Оновлення політики приватності для передавання даних партнеру.
     *
     * 3B-15: до застарілого знімка `userAccount` з композиції застосовуємо лише політику
     * й беремо останній збережений профіль, щоб швидкі тапи не «відкочували» аватар,
     * режим СПКЯ або ПІБ, змінені паралельно.
     */
    fun updateSharingPolicy(userAccount: UserAccount, newPolicy: com.bileneret.cycletracker.data.SharingPolicy) {
        // C2/3B-15: база вибирається за свіжістю `updatedAt`, щоб знімок з композиції
        // не відкочував профіль, оновлений з іншого екрана (аватар, СПКЯ, ПІБ).
        val base = resolveAccountBaseForPolicy(userAccount, latestAccountSnapshot)
        val updated = base.copy(sharingPolicy = newPolicy, updatedAt = System.currentTimeMillis())
        latestAccountSnapshot = updated
        viewModelScope.launch {
            repository.saveUserAccount(updated)
        }
    }

    /**
     * Збереження профілю користувача (наприклад, під час зміни режиму СПКЯ).
     */
    fun saveUserAccount(userAccount: UserAccount) {
        latestAccountSnapshot = userAccount
        viewModelScope.launch {
            repository.saveUserAccount(userAccount)
        }
    }

    /**
     * 3A-12: зрозуміле користувачеві пояснення, чому код не було опубліковано.
     * Код не можна показувати партнеру, поки хмара не підтвердила запис.
     */
    private fun describeCodePublishingError(e: Exception): String {
        val msg = e.message.orEmpty()
        return when {
            msg.contains("Cloud Firestore API has not been used", ignoreCase = true) ||
                msg.contains("is disabled", ignoreCase = true) ->
                "Cloud Firestore не активовано у Firebase Console. Створіть базу даних у консолі."

            msg.contains("RESOURCE_EXHAUSTED", ignoreCase = true) ||
                msg.contains("Quota exceeded", ignoreCase = true) ->
                "Перевищено денну квоту записів Firebase (Spark Plan: 20k). Сервер блокує збереження коду в хмарі. Спробуйте пізніше."

            msg.contains("PERMISSION_DENIED", ignoreCase = true) ->
                "Правила Firestore заборонили збереження коду. Перевірте доступ до бази даних."

            e is java.net.UnknownHostException || e is java.io.IOException ||
                msg.contains("UNAVAILABLE", ignoreCase = true) ||
                e is java.util.concurrent.TimeoutException ||
                e is kotlinx.coroutines.TimeoutCancellationException ->
                "Немає зв'язку з хмарою: код не збережено. Підключіться до інтернету та повторіть."

            else -> "Не вдалося зберегти код у хмарі. Повторіть спробу пізніше."
        }
    }

    /**
     * 3A-07/3B-08: розрив пари не повинен виглядати успішним при відмові сервера.
     */
    private fun describeUnlinkError(e: Exception): String {
        val msg = e.message.orEmpty()
        return when {
            msg.contains("PERMISSION_DENIED", ignoreCase = true) ->
                "Сервер заборонив розрив пари. Спробуйте увійти заново."

            msg.contains("UNAVAILABLE", ignoreCase = true) ||
                e is java.net.UnknownHostException || e is java.io.IOException ->
                "Немає з'єднання з сервером. Зв'язок не розірвано."

            else -> e.localizedMessage?.takeIf { it.isNotBlank() }
                ?: "Не вдалося розірвати зв'язок. Повторіть спробу."
        }
    }
}
