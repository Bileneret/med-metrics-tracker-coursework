package com.bileneret.cycletracker.data

import android.content.Context
import android.util.Log
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import java.io.IOException
import com.bileneret.cycletracker.domain.contraception.CocRegimen

// Створюємо єдиний екземпляр DataStore Preferences для застосунку
private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "cycle_tracker_settings")

/**
 * Стан App Lock. Помилка читання security-ключа трактується як «блокування ввімкнено»
 * (fail-closed), щоб пошкодження DataStore не відкривало медичний щоденник.
 */
sealed interface AppLockState {
    data class Available(val isEnabled: Boolean) : AppLockState
    data object Unavailable : AppLockState
}

/**
 * Менеджер користувацьких налаштувань і стану авторизації на базі Jetpack DataStore.
 * Забезпечує персистентність (збереження між перезапусками) сесії, ролі та зв'язки пари.
 */
class SettingsManager(val context: Context) : AccountSettingsPort {

    companion object {
        private const val TAG = "SettingsManager"
        private const val WIDGET_CONFIG_PREFIX = "widget_config_"

        private val KEY_IS_LOGGED_IN = booleanPreferencesKey("is_logged_in")
        private val KEY_USER_ID = stringPreferencesKey("user_id")
        private val KEY_USER_EMAIL = stringPreferencesKey("user_email")
        private val KEY_ROLE = stringPreferencesKey("user_role")
        private val KEY_FIRST_NAME = stringPreferencesKey("first_name")
        private val KEY_LAST_NAME = stringPreferencesKey("last_name")
        private val KEY_AVATAR_URI = stringPreferencesKey("avatar_uri")
        private val KEY_INVITE_CODE = stringPreferencesKey("invite_code")
        private val KEY_PAIR_ID = stringPreferencesKey("pair_id")
        private val KEY_PAIR_ID_OWNER_UID = stringPreferencesKey("pair_id_owner_uid")
        private val KEY_ONBOARDING_COMPLETED = booleanPreferencesKey("is_onboarding_completed")
        private val KEY_CUSTOM_SYMPTOMS = stringPreferencesKey("custom_symptoms")
        private val KEY_CUSTOM_QUICK_EVENTS = stringPreferencesKey("custom_quick_events")
        private val KEY_IS_BIOMETRIC_ENABLED = booleanPreferencesKey("is_biometric_enabled")
        private val KEY_IS_PCOS_MODE = booleanPreferencesKey("is_pcos_mode")
        private val KEY_IS_CONTRACEPTIVE_MODE = booleanPreferencesKey("is_contraceptive_mode")
        private val KEY_COC_REGIMEN = stringPreferencesKey("coc_regimen")
        private val KEY_COC_PACK_START_DATE = stringPreferencesKey("coc_pack_start_date")
        private val KEY_COC_PILL_TIME = stringPreferencesKey("coc_pill_time")
        private val KEY_IS_HEALTH_CONNECT_ENABLED = booleanPreferencesKey("is_health_connect_enabled")
        private val KEY_SAVED_MEDICATIONS = stringPreferencesKey("saved_medications")
        private val KEY_BBT_REMINDER_ENABLED = booleanPreferencesKey("bbt_reminder_enabled")
        private val KEY_BBT_REMINDER_MODE = stringPreferencesKey("bbt_reminder_mode")
        private val KEY_BBT_REMINDER_TIME = stringPreferencesKey("bbt_reminder_time")
        private val KEY_DISMISSED_PMS_DATE = stringPreferencesKey("dismissed_pms_date")
        private val KEY_PARTNER_COMPLETED_ACTIONS_DATE = stringPreferencesKey("partner_completed_actions_date")
        private val KEY_PARTNER_COMPLETED_ACTIONS = stringPreferencesKey("partner_completed_actions")
        private val KEY_LAST_UPDATE_CHECK_DATE = stringPreferencesKey("last_update_check_date")
        private val KEY_LAST_KNOWN_USER_ID = stringPreferencesKey("last_known_user_id")
        private val KEY_PARTNER_DASHBOARD_STYLE = stringPreferencesKey("partner_dashboard_style")

        const val DEFAULT_PAIR_ID = ""
        const val LEGACY_DEFAULT_PAIR_ID = "couple_surgical_room_101"

        /**
         * Нормалізує pairId: обрізає пробіли й відкидає legacy/службові значення.
         * Єдина точка правди для всіх шляхів запису у Firestore.
         */
        fun sanitizePairId(raw: String?): String {
            val trimmed = raw?.trim().orEmpty()
            return when {
                trimmed.isEmpty() -> ""
                trimmed.equals("null", ignoreCase = true) -> ""
                trimmed == LEGACY_DEFAULT_PAIR_ID -> ""
                trimmed.contains("local_ghost", ignoreCase = true) -> ""
                else -> trimmed
            }
        }
    }

    /**
     * Єдиний потік читання звичайних налаштувань. Помилка читання не повинна блокувати UI:
     * для не-security ключів деградуємо до порожніх налаштувань із логуванням.
     * Security-ключі читаються окремо через [appLockState] (fail-closed).
     */
    private val prefsFlow: Flow<Preferences> = context.dataStore.data
        .catch { exception ->
            if (exception is IOException) {
                Log.e(TAG, "Settings DataStore read failed, using empty preferences", exception)
                emit(emptyPreferences())
            } else {
                throw exception
            }
        }

    /**
     * Реактивний потік останнього відомого ідентифікатора користувача (зберігається після виходу з акаунта).
     */
    val lastKnownUserId: Flow<String?> = prefsFlow
        .map { preferences ->
            preferences[KEY_LAST_KNOWN_USER_ID]
        }

    suspend fun setLastKnownUserId(uid: String) {
        context.dataStore.edit { preferences ->
            preferences[KEY_LAST_KNOWN_USER_ID] = uid
        }
    }

    /**
     * Реактивний потік статусу авторизації (true — сесія активна).
     */
    val isLoggedIn: Flow<Boolean> = prefsFlow
        .map { preferences ->
            preferences[KEY_IS_LOGGED_IN] ?: false
        }

    /**
     * Реактивний потік ідентифікатора користувача (UID із Firebase).
     */
    val userId: Flow<String?> = prefsFlow
        .map { preferences ->
            preferences[KEY_USER_ID]
        }

    /**
     * Реактивний потік email-адреси авторизованого користувача.
     */
    val userEmail: Flow<String?> = prefsFlow
        .map { preferences ->
            preferences[KEY_USER_EMAIL]
        }

    /**
     * Реактивний потік статусу завершення онбордингу.
     */
    val isOnboardingCompleted: Flow<Boolean> = prefsFlow
        .map { preferences ->
            preferences[KEY_ONBOARDING_COMPLETED] ?: false
        }

    /**
     * Реактивний потік вибраної ролі (GIRL / GUY).
     */
    val userRole: Flow<String?> = prefsFlow
        .map { preferences ->
            preferences[KEY_ROLE]
        }

    /**
     * Реактивний потік імені користувача.
     */
    val firstName: Flow<String?> = prefsFlow
        .map { preferences ->
            preferences[KEY_FIRST_NAME]
        }

    /**
     * Реактивний потік прізвища користувача.
     */
    val lastName: Flow<String?> = prefsFlow
        .map { preferences ->
            preferences[KEY_LAST_NAME]
        }

    /**
     * Реактивний потік шляху/URI аватарки.
     */
    val avatarUri: Flow<String?> = prefsFlow
        .map { preferences ->
            preferences[KEY_AVATAR_URI]
        }

    /**
     * Реактивний потік інвайт-коду (для дівчини).
     */
    val inviteCode: Flow<String?> = prefsFlow
        .map { preferences ->
            preferences[KEY_INVITE_CODE]
        }

    /**
     * Реактивний потік ідентифікатора зв'язки пари (кімнати Firestore).
     * SESS-01: pairId віддається лише власнику (поточному uid), legacy-значення відкидаються.
     */
    val pairId: Flow<String> = prefsFlow
        .map { preferences ->
            val owner = preferences[KEY_PAIR_ID_OWNER_UID]
            val currentUid = preferences[KEY_USER_ID]
            val isOwnedByCurrentUser = owner == null || (currentUid != null && owner == currentUid)
            if (isOwnedByCurrentUser) {
                sanitizePairId(preferences[KEY_PAIR_ID])
            } else {
                ""
            }
        }

    /**
     * Зберігає активну сесію користувача після успішного входу або реєстрації.
     * SESS-01: pairId записується завжди й закріплюється за uid. Значення попереднього
     * користувача не успадковується навіть за порожньої пари в нового акаунта.
     */
    suspend fun saveSession(userId: String, email: String, pairId: String = "") {
        context.dataStore.edit { preferences ->
            val previousUid = preferences[KEY_USER_ID]
            val owner = preferences[KEY_PAIR_ID_OWNER_UID] ?: previousUid
            val isSameUser = owner == null || owner == userId
            val requestedPairId = sanitizePairId(pairId)
            // Для того самого користувача порожній аргумент означає «не змінювати пару» (офлайн-вхід),
            // для нового uid — очистити чужу пару.
            val effectivePairId = when {
                requestedPairId.isNotEmpty() -> requestedPairId
                isSameUser -> sanitizePairId(preferences[KEY_PAIR_ID])
                else -> ""
            }

            preferences[KEY_IS_LOGGED_IN] = true
            preferences[KEY_USER_ID] = userId
            preferences[KEY_USER_EMAIL] = email
            preferences[KEY_PAIR_ID_OWNER_UID] = userId
            if (effectivePairId.isEmpty()) {
                preferences.remove(KEY_PAIR_ID)
            } else {
                preferences[KEY_PAIR_ID] = effectivePairId
            }
        }
    }

    /**
     * Зберігає дані первинного профілю онбордингу.
     */
    suspend fun saveUserProfile(
        role: UserRole,
        firstName: String,
        lastName: String = "",
        avatarUri: String = "",
        inviteCode: String? = null,
        pairId: String? = null,
        isOnboardingCompleted: Boolean = true
    ) {
        context.dataStore.edit { preferences ->
            preferences[KEY_ROLE] = role.name
            preferences[KEY_FIRST_NAME] = firstName.trim()
            preferences[KEY_LAST_NAME] = lastName.trim()
            preferences[KEY_AVATAR_URI] = avatarUri
            if (inviteCode.isNullOrBlank()) {
                preferences.remove(KEY_INVITE_CODE)
            } else {
                preferences[KEY_INVITE_CODE] = inviteCode
            }
            val sanitizedPairId = sanitizePairId(pairId)
            if (sanitizedPairId.isNotEmpty()) {
                preferences[KEY_PAIR_ID] = sanitizedPairId
                preferences[KEY_USER_ID]?.let { preferences[KEY_PAIR_ID_OWNER_UID] = it }
            }
            preferences[KEY_ONBOARDING_COMPLETED] = isOnboardingCompleted
        }
    }

    /**
     * Оновлює статус завершення онбордингу.
     */
    suspend fun setOnboardingCompleted(completed: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[KEY_ONBOARDING_COMPLETED] = completed
        }
    }

    /**
     * Оновлює прив'язку до кімнати пари (pairId).
     */
    suspend fun updatePairId(newPairId: String) {
        context.dataStore.edit { preferences ->
            val sanitizedPairId = sanitizePairId(newPairId)
            if (sanitizedPairId.isEmpty()) {
                preferences.remove(KEY_PAIR_ID)
            } else {
                preferences[KEY_PAIR_ID] = sanitizedPairId
            }
            // Власником пари завжди стає поточний користувач.
            preferences[KEY_USER_ID]?.let { preferences[KEY_PAIR_ID_OWNER_UID] = it }
        }
    }

    override suspend fun updateAvatarUri(uri: String) {
        context.dataStore.edit { preferences ->
            preferences[KEY_AVATAR_URI] = uri
        }
    }

    override suspend fun updateFirstName(name: String) {
        context.dataStore.edit { preferences ->
            preferences[KEY_FIRST_NAME] = name.trim()
        }
    }

    override suspend fun updateLastName(name: String) {
        context.dataStore.edit { preferences ->
            preferences[KEY_LAST_NAME] = name.trim()
        }
    }

    suspend fun updateInviteCode(newCode: String?) {
        context.dataStore.edit { preferences ->
            if (newCode != null) {
                preferences[KEY_INVITE_CODE] = newCode
            } else {
                preferences.remove(KEY_INVITE_CODE)
            }
        }
    }

    /**
     * Реактивний потік кастомних симптомів користувачки.
     */
    val customSymptoms: Flow<List<String>> = prefsFlow
        .map { preferences ->
            preferences[KEY_CUSTOM_SYMPTOMS]?.split("|||")?.filter { it.isNotBlank() } ?: emptyList()
        }

    /**
     * Реактивний потік кастомних швидких подій користувачки.
     */
    val customQuickEvents: Flow<List<String>> = prefsFlow
        .map { preferences ->
            preferences[KEY_CUSTOM_QUICK_EVENTS]?.split("|||")?.filter { it.isNotBlank() } ?: emptyList()
        }

    suspend fun addCustomSymptom(symptom: String) {
        val trimmed = symptom.trim()
        if (trimmed.isBlank()) return
        context.dataStore.edit { preferences ->
            val current = preferences[KEY_CUSTOM_SYMPTOMS]?.split("|||")?.filter { it.isNotBlank() }?.toMutableList() ?: mutableListOf()
            if (!current.contains(trimmed)) {
                current.add(trimmed)
                preferences[KEY_CUSTOM_SYMPTOMS] = current.joinToString("|||")
            }
        }
    }

    suspend fun addCustomQuickEvent(event: String) {
        val trimmed = event.trim()
        if (trimmed.isBlank()) return
        context.dataStore.edit { preferences ->
            val current = preferences[KEY_CUSTOM_QUICK_EVENTS]?.split("|||")?.filter { it.isNotBlank() }?.toMutableList() ?: mutableListOf()
            if (!current.contains(trimmed)) {
                current.add(trimmed)
                preferences[KEY_CUSTOM_QUICK_EVENTS] = current.joinToString("|||")
            }
        }
    }

    suspend fun setCustomSymptoms(list: List<String>) {
        context.dataStore.edit { preferences ->
            preferences[KEY_CUSTOM_SYMPTOMS] = list.filter { it.isNotBlank() }.joinToString("|||")
        }
    }

    suspend fun setCustomQuickEvents(list: List<String>) {
        context.dataStore.edit { preferences ->
            preferences[KEY_CUSTOM_QUICK_EVENTS] = list.filter { it.isNotBlank() }.joinToString("|||")
        }
    }

    /**
     * Security-flow App Lock (SEC-01). На відміну від звичайних налаштувань, помилка читання
     * не підміняється на `false`: стан [AppLockState.Unavailable] означає fail-closed.
     */
    val appLockState: Flow<AppLockState> = context.dataStore.data
        .map<Preferences, AppLockState> { preferences ->
            AppLockState.Available(preferences[KEY_IS_BIOMETRIC_ENABLED] ?: false)
        }
        .catch { exception ->
            if (exception is IOException) {
                Log.e(TAG, "App Lock preferences are unreadable; failing closed", exception)
                emit(AppLockState.Unavailable)
            } else {
                throw exception
            }
        }

    /**
     * Реактивний потік статусу біометричного захисту (App Lock) для UI-налаштувань.
     * На помилці читання теж віддає `true` (fail-closed); критичний гейт — [appLockState].
     */
    val isBiometricEnabled: Flow<Boolean> = appLockState
        .map { state ->
            when (state) {
                is AppLockState.Available -> state.isEnabled
                AppLockState.Unavailable -> true
            }
        }
        .distinctUntilChanged()

    /**
     * Вмикає або вимикає біометричний захист входу (App Lock).
     */
    override suspend fun setBiometricEnabled(enabled: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[KEY_IS_BIOMETRIC_ENABLED] = enabled
        }
    }

    /**
     * Реактивний потік статусу режиму СПКЯ / нерегулярного циклу.
     */
    val isPcosMode: Flow<Boolean> = prefsFlow
        .map { preferences ->
            preferences[KEY_IS_PCOS_MODE] ?: false
        }

    override suspend fun setPcosMode(enabled: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[KEY_IS_PCOS_MODE] = enabled
        }
    }

    /**
     * Реактивний потік статусу режиму оральних контрацептивів (КОК).
     */
    val isContraceptiveMode: Flow<Boolean> = prefsFlow
        .map { preferences ->
            preferences[KEY_IS_CONTRACEPTIVE_MODE] ?: false
        }

    suspend fun setContraceptiveMode(enabled: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[KEY_IS_CONTRACEPTIVE_MODE] = enabled
        }
    }

    /**
     * Реактивний потік вибраної схеми приймання КОК.
     */
    val cocRegimen: Flow<CocRegimen> = prefsFlow
        .map { preferences ->
            val raw = preferences[KEY_COC_REGIMEN] ?: CocRegimen.SCHEME_21_7.name
            runCatching { CocRegimen.valueOf(raw) }.getOrDefault(CocRegimen.SCHEME_21_7)
        }

    suspend fun setCocRegimen(regimen: CocRegimen) {
        context.dataStore.edit { preferences ->
            preferences[KEY_COC_REGIMEN] = regimen.name
        }
    }

    /**
     * Реактивний потік дати старту поточної упаковки КОК (ISO yyyy-MM-dd).
     */
    val packStartDate: Flow<String?> = prefsFlow
        .map { preferences ->
            preferences[KEY_COC_PACK_START_DATE]
        }

    suspend fun setPackStartDate(dateIso: String?) {
        context.dataStore.edit { preferences ->
            if (dateIso != null) {
                preferences[KEY_COC_PACK_START_DATE] = dateIso
            } else {
                preferences.remove(KEY_COC_PACK_START_DATE)
            }
        }
    }

    /**
     * Реактивний потік щоденного часу приймання таблетки (HH:mm, за замовчуванням "21:00").
     */
    val cocPillTime: Flow<String> = prefsFlow
        .map { preferences ->
            preferences[KEY_COC_PILL_TIME] ?: "21:00"
        }

    suspend fun setCocPillTime(time: String) {
        context.dataStore.edit { preferences ->
            preferences[KEY_COC_PILL_TIME] = time
        }
    }

    /**
     * Health Connect видалено з продукту: потік завжди false.
     * Сигнатуру збережено як міжблочний контракт, щоб не ламати компіляцію UI/тестів.
     */
    override val isHealthConnectEnabled: Flow<Boolean> = kotlinx.coroutines.flow.flowOf(false)

    @Deprecated(
        message = "Health Connect видалено з продукту. Метод залишено no-op як міжблочний контракт.",
        level = DeprecationLevel.WARNING
    )
    override suspend fun setHealthConnectEnabled(enabled: Boolean) {
        // No-op: згода на Health Connect більше не зберігається й не використовується.
    }

    /**
     * Реактивний потік списку збережених користувачкою препаратів.
     */
    val savedMedications: Flow<List<String>> = prefsFlow
        .map { preferences ->
            val raw = preferences[KEY_SAVED_MEDICATIONS]
            if (!raw.isNullOrBlank()) {
                raw.split(",").map { it.trim() }.filter { it.isNotBlank() }
            } else {
                listOf("Ібупрофен", "Но-шпа", "Парацетамол", "Кетонал", "Вітаміни", "Спазмалгон")
            }
        }

    suspend fun updateSavedMedications(medications: List<String>) {
        context.dataStore.edit { preferences ->
            preferences[KEY_SAVED_MEDICATIONS] = medications.joinToString(",")
        }
    }

    /**
     * Реактивний потік статусу ранкового нагадування БТТ (увімкнено / вимкнено).
     */
    val bbtReminderEnabled: Flow<Boolean> = prefsFlow
        .map { preferences ->
            preferences[KEY_BBT_REMINDER_ENABLED] ?: false
        }

    suspend fun setBbtReminderEnabled(enabled: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[KEY_BBT_REMINDER_ENABLED] = enabled
        }
    }

    /**
     * Режим нагадування: "SYSTEM_ALARM" (за системним будильником) або "FIXED_TIME" (точний час).
     */
    val bbtReminderMode: Flow<String> = prefsFlow
        .map { preferences ->
            preferences[KEY_BBT_REMINDER_MODE] ?: "SYSTEM_ALARM"
        }

    suspend fun setBbtReminderMode(mode: String) {
        context.dataStore.edit { preferences ->
            preferences[KEY_BBT_REMINDER_MODE] = mode
        }
    }

    /**
     * Фіксований час нагадування у форматі "HH:mm" (за замовчуванням "07:00").
     */
    val bbtReminderTime: Flow<String> = prefsFlow
        .map { preferences ->
            preferences[KEY_BBT_REMINDER_TIME] ?: "07:00"
        }

    suspend fun setBbtReminderTime(time: String) {
        context.dataStore.edit { preferences ->
            preferences[KEY_BBT_REMINDER_TIME] = time
        }
    }

    /**
     * Реактивний потік дати прихованого попередження радара ПМС (у форматі ISO YYYY-MM-DD).
     */
    val dismissedPmsDate: Flow<String?> = prefsFlow
        .map { preferences ->
            preferences[KEY_DISMISSED_PMS_DATE]
        }

    /**
     * Зберігає дату прихованого радара ПМС для уникнення повторного показу.
     */
    suspend fun setDismissedPmsDate(dateStr: String) {
        context.dataStore.edit { preferences ->
            preferences[KEY_DISMISSED_PMS_DATE] = dateStr
        }
    }

    /**
     * Потік дати збереження відміток чек-листа партнера (YYYY-MM-DD).
     */
    val partnerCompletedActionsDate: Flow<String?> = prefsFlow
        .map { preferences ->
            preferences[KEY_PARTNER_COMPLETED_ACTIONS_DATE]
        }

    /**
     * Потік серіалізованих відміток чек-листа партнера (через кому).
     */
    val partnerCompletedActions: Flow<String?> = prefsFlow
        .map { preferences ->
            preferences[KEY_PARTNER_COMPLETED_ACTIONS]
        }

    /**
     * Зберігає відмітки виконаних пунктів чек-листа партнера з прив'язкою до поточної дати.
     */
    suspend fun savePartnerCompletedActions(dateStr: String, actionIds: Set<String>) {
        context.dataStore.edit { preferences ->
            preferences[KEY_PARTNER_COMPLETED_ACTIONS_DATE] = dateStr
            preferences[KEY_PARTNER_COMPLETED_ACTIONS] = actionIds.joinToString(",")
        }
    }

    /**
     * Потік JSON-рядка конфігурації для конкретного віджета (appWidgetId).
     */
    fun getWidgetConfig(appWidgetId: Int): Flow<String?> = prefsFlow
        .map { preferences ->
            preferences[stringPreferencesKey("widget_config_$appWidgetId")]
        }

    /**
     * Зберігає JSON-конфігурацію конкретного віджета (appWidgetId).
     */
    suspend fun saveWidgetConfig(appWidgetId: Int, configJson: String) {
        context.dataStore.edit { preferences ->
            preferences[stringPreferencesKey("widget_config_$appWidgetId")] = configJson
        }
    }

    /**
     * Видаляє конфігурацію віджета, видаленого з екрана.
     */
    suspend fun removeWidgetConfig(appWidgetId: Int) {
        context.dataStore.edit { preferences ->
            preferences.remove(stringPreferencesKey("widget_config_$appWidgetId"))
        }
    }

    /**
     * Реактивний потік дати останньої перевірки OTA-оновлень (ISO YYYY-MM-DD).
     */
    val lastUpdateCheckDate: Flow<String?> = prefsFlow
        .map { preferences ->
            preferences[KEY_LAST_UPDATE_CHECK_DATE]
        }

    /**
     * Зберігає дату успішної перевірки OTA-оновлень для запобігання повторним запитам.
     */
    suspend fun setLastUpdateCheckDate(dateStr: String) {
        context.dataStore.edit { preferences ->
            preferences[KEY_LAST_UPDATE_CHECK_DATE] = dateStr
        }
    }

    /**
     * Очищає весь account-scoped стан під час виходу/зміни користувача (SET-01).
     *
     * Device-scoped ключі навмисно залишаються: `is_biometric_enabled` (захист пристрою),
     * `last_known_user_id` (потрібен для wipe Room під час зміни uid), `last_update_check_date`.
     */
    suspend fun clearSession() {
        context.dataStore.edit { preferences ->
            preferences[KEY_IS_LOGGED_IN] = false
            preferences[KEY_ONBOARDING_COMPLETED] = false
            preferences.remove(KEY_USER_ID)
            preferences.remove(KEY_USER_EMAIL)
            preferences.remove(KEY_ROLE)
            preferences.remove(KEY_FIRST_NAME)
            preferences.remove(KEY_LAST_NAME)
            preferences.remove(KEY_AVATAR_URI)
            preferences.remove(KEY_INVITE_CODE)
            preferences.remove(KEY_PAIR_ID)
            preferences.remove(KEY_PAIR_ID_OWNER_UID)
            preferences.remove(KEY_CUSTOM_SYMPTOMS)
            preferences.remove(KEY_CUSTOM_QUICK_EVENTS)
            preferences.remove(KEY_DISMISSED_PMS_DATE)
            // Медичні та клінічні налаштування: не повинні успадковуватися наступним акаунтом.
            preferences.remove(KEY_IS_PCOS_MODE)
            preferences.remove(KEY_IS_CONTRACEPTIVE_MODE)
            preferences.remove(KEY_COC_REGIMEN)
            preferences.remove(KEY_COC_PACK_START_DATE)
            preferences.remove(KEY_COC_PILL_TIME)
            preferences.remove(KEY_IS_HEALTH_CONNECT_ENABLED)
            preferences.remove(KEY_SAVED_MEDICATIONS)
            preferences.remove(KEY_BBT_REMINDER_ENABLED)
            preferences.remove(KEY_BBT_REMINDER_MODE)
            preferences.remove(KEY_BBT_REMINDER_TIME)
            preferences.remove(KEY_PARTNER_COMPLETED_ACTIONS_DATE)
            preferences.remove(KEY_PARTNER_COMPLETED_ACTIONS)
            preferences.remove(KEY_PARTNER_DASHBOARD_STYLE)
            // Конфігурації віджетів прив'язані до попереднього акаунта/пари.
            preferences.asMap().keys
                .filter { it.name.startsWith(WIDGET_CONFIG_PREFIX) }
                .map { stringPreferencesKey(it.name) }
                .forEach { preferences.remove(it) }
        }
    }

    /**
     * Реактивний потік стилю екрана дашборда партнера (LIFESTYLE / CLINICAL).
     */
    val partnerDashboardStyle: Flow<PartnerDashboardStyle> = prefsFlow
        .map { preferences ->
            when (preferences[KEY_PARTNER_DASHBOARD_STYLE]) {
                PartnerDashboardStyle.CLINICAL.name -> PartnerDashboardStyle.CLINICAL
                else -> PartnerDashboardStyle.LIFESTYLE
            }
        }

    suspend fun setPartnerDashboardStyle(style: PartnerDashboardStyle) {
        context.dataStore.edit { preferences ->
            preferences[KEY_PARTNER_DASHBOARD_STYLE] = style.name
        }
    }

    override suspend fun clearAll() {
        context.dataStore.edit { preferences ->
            preferences.clear()
        }
    }
}
