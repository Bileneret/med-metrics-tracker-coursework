package com.bileneret.cycletracker.data

import androidx.annotation.Keep
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.PropertyName
import kotlinx.serialization.Serializable
import org.json.JSONArray
import org.json.JSONObject

/**
 * Політика приватності в парі (керується дівчиною).
 * Визначає, які дані видимі партнеру на його екрані.
 */
@Keep
@Serializable
@IgnoreExtraProperties
data class SharingPolicy(
    @get:PropertyName("sharePhase")
    @set:PropertyName("sharePhase")
    var sharePhase: Boolean = true,

    @get:PropertyName("shareEnergy")
    @set:PropertyName("shareEnergy")
    var shareEnergy: Boolean = true,

    @get:PropertyName("sharePain")
    @set:PropertyName("sharePain")
    var sharePain: Boolean = true,

    @get:PropertyName("sharePills")
    @set:PropertyName("sharePills")
    var sharePills: Boolean = true,

    @get:PropertyName("shareSymptoms")
    @set:PropertyName("shareSymptoms")
    var shareSymptoms: Boolean = false,

    @get:PropertyName("shareNotes")
    @set:PropertyName("shareNotes")
    var shareNotes: Boolean = false,

    // Рішення власниці (3.4): настрій за замовчуванням НЕ передається партнеру (fail-closed).
    @get:PropertyName("shareMood")
    @set:PropertyName("shareMood")
    var shareMood: Boolean = false,

    @get:PropertyName("shareSleep")
    @set:PropertyName("shareSleep")
    var shareSleep: Boolean = false,

    @get:PropertyName("shareBbt")
    @set:PropertyName("shareBbt")
    var shareBbt: Boolean = false,

    // Окрема згода на воду/каву/звички (B5-P2-06): не змішується з shareSymptoms.
    @get:PropertyName("shareHabits")
    @set:PropertyName("shareHabits")
    var shareHabits: Boolean = true,

    @get:PropertyName("emergencyMuteUntil")
    @set:PropertyName("emergencyMuteUntil")
    var emergencyMuteUntil: Long = 0L
) {
    val sharePersonalNotes: Boolean
        get() = shareNotes

    /**
     * Перевіряє активність Emergency Mute.
     * @param currentServerTimeMillis ОБОВ'ЯЗКОВО серверний час із [ServerTimeProvider].
     * Використання System.currentTimeMillis() напряму вразливе до clock skew — заборонено.
     */
    fun isEmergencyMuteActive(currentServerTimeMillis: Long): Boolean {
        if (emergencyMuteUntil <= 0L) return false
        return emergencyMuteUntil > currentServerTimeMillis
    }

    /**
     * Backward-compat overload: використовує локальний годинник пристрою.
     * Застаріло — передавайте серверний час із ServerTimeProvider.
     */
    @Deprecated(
        message = "Використання System.currentTimeMillis() напряму вразливе до clock skew. Передавайте актуальний серверний час із ServerTimeProvider.",
        replaceWith = ReplaceWith("isEmergencyMuteActive(currentServerTimeMillis)")
    )
    fun isEmergencyMuteActive(): Boolean = isEmergencyMuteActive(System.currentTimeMillis())

    /**
     * Backward-compat property: використовує локальний годинник пристрою.
     * Застаріло — надавайте перевагу [isEmergencyMuteActive(serverTimeMillis)].
     * Залишено для коду, який не має доступу до серверного часу.
     */
    @Deprecated(
        message = "Use isEmergencyMuteActive(serverTimeMillis) to avoid Clock Skew vulnerability (Bug 1.1).",
        replaceWith = ReplaceWith("isEmergencyMuteActive(serverTimeMillis)")
    )
    val isEmergencyMuteActiveLocal: Boolean
        get() = isEmergencyMuteActive(System.currentTimeMillis())

    companion object {
        /** Максимально допустима різниця між локальним і серверним годинником. */
        const val CLOCK_SKEW_TOLERANCE_MS = 5 * 60 * 1000L // 5 хвилин

        /**
         * Fail-closed політика: жодна категорія даних не передається партнеру.
         * Використовується як єдиний безпечний дефолт за відсутності/пошкодження профілю
         * (POLICY-01) і для скидання приватності (B5-P0-04).
         */
        fun failClosed(): SharingPolicy = SharingPolicy(
            sharePhase = false,
            shareEnergy = false,
            sharePain = false,
            sharePills = false,
            shareSymptoms = false,
            shareNotes = false,
            shareMood = false,
            shareSleep = false,
            shareBbt = false,
            shareHabits = false,
            emergencyMuteUntil = 0L
        )
    }
}

/**
 * Ролі користувачів у застосунку.
 * GIRL - режим ведення щоденника циклу (запис симптомів, фази, календар).
 * GUY - режим спостерігача (перегляд прогнозів, фаз партнерки, сповіщень).
 */
@Keep
enum class UserRole {
    GIRL,
    GUY;

    companion object {
        fun fromString(value: String?): UserRole {
            return entries.firstOrNull { it.name.equals(value, ignoreCase = true) } ?: GIRL
        }
    }
}

/**
 * Модель акаунта користувача для спільної хмарної синхронізації.
 *
 * @property uid Унікальний ідентифікатор користувача (Firebase Auth UID)
 * @property email Email користувача
 * @property role Роль користувача: GIRL або GUY (незмінна після первинного вибору)
 * @property firstName Ім'я користувача (обов'язково)
 * @property lastName Прізвище користувача (опційно)
 * @property age Вік користувача
 * @property birthDate Дата народження у форматі "YYYY-MM-DD" (опційно)
 * @property avatarUri Локальний або віддалений URI аватарки
 * @property inviteCode 6-значний Base62-код для ролі GIRL (для підключення партнера)
 * @property pairId Ідентифікатор спільної кімнати пари
 * @property partnerUid UID прив'язаного партнера
 * @property isOnboardingCompleted Чи завершено процес онбордингу
 * @property fcmToken Токен пристрою для push-сповіщень
 * @property createdAt Час створення профілю
 */
@Keep
@IgnoreExtraProperties
data class UserAccount(
    @get:PropertyName("uid")
    @set:PropertyName("uid")
    var uid: String = "",

    @get:PropertyName("email")
    @set:PropertyName("email")
    var email: String = "",

    @get:PropertyName("role")
    @set:PropertyName("role")
    var role: String = UserRole.GIRL.name,

    @get:PropertyName("firstName")
    @set:PropertyName("firstName")
    var firstName: String = "",

    @get:PropertyName("lastName")
    @set:PropertyName("lastName")
    var lastName: String = "",

    @get:PropertyName("age")
    @set:PropertyName("age")
    var age: Int = 0,

    @get:PropertyName("birthDate")
    @set:PropertyName("birthDate")
    var birthDate: String? = null,

    @get:PropertyName("avatarUri")
    @set:PropertyName("avatarUri")
    var avatarUri: String = "",

    @get:PropertyName("inviteCode")
    @set:PropertyName("inviteCode")
    var inviteCode: String? = null,

    @get:PropertyName("pairId")
    @set:PropertyName("pairId")
    var pairId: String? = null,

    @get:PropertyName("partnerUid")
    @set:PropertyName("partnerUid")
    var partnerUid: String? = null,

    @get:PropertyName("isOnboardingCompleted")
    @set:PropertyName("isOnboardingCompleted")
    var isOnboardingCompleted: Boolean = false,

    @get:PropertyName("fcmToken")
    @set:PropertyName("fcmToken")
    var fcmToken: String? = null,

    // Користувацькі додані симптоми для дівчини
    @get:PropertyName("customSymptoms")
    @set:PropertyName("customSymptoms")
    var customSymptoms: List<String> = emptyList(),

    // Користувацькі додані швидкі події для дівчини
    @get:PropertyName("customQuickEvents")
    @set:PropertyName("customQuickEvents")
    var customQuickEvents: List<String> = emptyList(),

    // Дата останньої менструації ("YYYY-MM-DD") для холодного старту
    @get:PropertyName("lastPeriodDate")
    @set:PropertyName("lastPeriodDate")
    var lastPeriodDate: String = "",

    // Середня довжина циклу в днях (за замовчуванням 28)
    @get:PropertyName("averageCycleLength")
    @set:PropertyName("averageCycleLength")
    var averageCycleLength: Int = 28,

    // Середня тривалість менструації в днях (за замовчуванням 5)
    @get:PropertyName("averagePeriodLength")
    @set:PropertyName("averagePeriodLength")
    var averagePeriodLength: Int = 5,

    // Налаштування приватності для передачі даних партнеру
    @get:PropertyName("sharingPolicy")
    @set:PropertyName("sharingPolicy")
    var sharingPolicy: SharingPolicy = SharingPolicy(),

    // Режим СПКЯ / нерегулярного циклу (вимкнення тривожних алертів)
    @get:PropertyName("isPcosMode")
    @set:PropertyName("isPcosMode")
    var isPcosMode: Boolean = false,

    // Режим оральних контрацептивів (КОК)
    @get:PropertyName("isContraceptiveMode")
    @set:PropertyName("isContraceptiveMode")
    var isContraceptiveMode: Boolean = false,

    // Схема приймання КОК
    @get:PropertyName("cocRegimen")
    @set:PropertyName("cocRegimen")
    var cocRegimen: String = "SCHEME_21_7",

    @get:PropertyName("createdAt")
    @set:PropertyName("createdAt")
    var createdAt: Long = System.currentTimeMillis(),

    @get:PropertyName("updatedAt")
    @set:PropertyName("updatedAt")
    var updatedAt: Long = System.currentTimeMillis()
) {
    val userRole: UserRole
        get() = UserRole.fromString(role)

    val isGirl: Boolean
        get() = userRole == UserRole.GIRL

    val isGuy: Boolean
        get() = userRole == UserRole.GUY

    val isPaired: Boolean
        get() = !pairId.isNullOrBlank() && !partnerUid.isNullOrBlank()

    var coupleId: String
        get() = pairId.orEmpty()
        set(value) {
            pairId = value
        }

    val fullName: String
        get() = if (lastName.isNotBlank()) "$firstName $lastName" else firstName
}

// --- Серіалізація та десеріалізація UserAccount для SharedPreferences / JSON ---

fun UserAccount.serializeToJson(): String {
    val obj = JSONObject()
    obj.put("uid", uid)
    obj.put("email", email)
    obj.put("role", role)
    obj.put("firstName", firstName)
    obj.put("lastName", lastName)
    obj.put("age", age)
    obj.put("birthDate", birthDate ?: "")
    obj.put("avatarUri", avatarUri)
    obj.put("inviteCode", inviteCode ?: "")
    obj.put("pairId", pairId ?: "")
    obj.put("partnerUid", partnerUid ?: "")
    obj.put("isOnboardingCompleted", isOnboardingCompleted)
    // PROFILE-01/MDL-02: FCM-токен обов'язковий для round-trip, інакше push вимикається після перезапуску.
    if (!fcmToken.isNullOrBlank()) {
        obj.put("fcmToken", fcmToken)
    }
    obj.put("customSymptoms", JSONArray(customSymptoms))
    obj.put("customQuickEvents", JSONArray(customQuickEvents))
    obj.put("lastPeriodDate", lastPeriodDate)
    obj.put("averageCycleLength", averageCycleLength)
    obj.put("averagePeriodLength", averagePeriodLength)
    obj.put("isPcosMode", isPcosMode)
    obj.put("isContraceptiveMode", isContraceptiveMode)
    obj.put("cocRegimen", cocRegimen)
    obj.put("sharingPolicy", sharingPolicy.toJsonObject())
    obj.put("createdAt", createdAt)
    obj.put("updatedAt", updatedAt)
    return obj.toString()
}

/** Єдина серіалізація політики приватності: усі поля, включно з shareHabits. */
fun SharingPolicy.toJsonObject(): JSONObject = JSONObject().apply {
    put("sharePhase", sharePhase)
    put("shareEnergy", shareEnergy)
    put("sharePain", sharePain)
    put("sharePills", sharePills)
    put("shareSymptoms", shareSymptoms)
    put("shareNotes", shareNotes)
    put("shareMood", shareMood)
    put("shareSleep", shareSleep)
    put("shareBbt", shareBbt)
    put("shareHabits", shareHabits)
    put("emergencyMuteUntil", emergencyMuteUntil)
}

/**
 * Десеріалізація політики. Дефолти fail-closed: відсутнє поле ніколи не вмикає шаринг.
 * Єдиний виняток — shareHabits=true (значення за замовчуванням у моделі).
 */
fun deserializeSharingPolicy(pObj: JSONObject?): SharingPolicy {
    if (pObj == null) return SharingPolicy()
    return SharingPolicy(
        sharePhase = pObj.optBoolean("sharePhase", false),
        shareEnergy = pObj.optBoolean("shareEnergy", false),
        sharePain = pObj.optBoolean("sharePain", false),
        sharePills = pObj.optBoolean("sharePills", false),
        shareSymptoms = pObj.optBoolean("shareSymptoms", false),
        shareNotes = pObj.optBoolean("shareNotes", false),
        shareMood = pObj.optBoolean("shareMood", false),
        shareSleep = pObj.optBoolean("shareSleep", false),
        shareBbt = pObj.optBoolean("shareBbt", false),
        shareHabits = pObj.optBoolean("shareHabits", true),
        emergencyMuteUntil = pObj.optLong("emergencyMuteUntil", 0L)
    )
}

fun deserializeUserAccount(jsonStr: String): UserAccount? {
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

        val policy = deserializeSharingPolicy(obj.optJSONObject("sharingPolicy"))

        UserAccount(
            uid = obj.optCleanString("uid"),
            email = obj.optCleanString("email"),
            role = obj.optCleanString("role", UserRole.GIRL.name),
            firstName = obj.optCleanString("firstName"),
            lastName = obj.optCleanString("lastName"),
            age = obj.optInt("age"),
            birthDate = obj.optCleanString("birthDate").ifBlank { null },
            avatarUri = obj.optCleanString("avatarUri"),
            inviteCode = obj.optCleanString("inviteCode").ifBlank { null },
            pairId = obj.optCleanString("pairId").ifBlank { null },
            partnerUid = obj.optCleanString("partnerUid").ifBlank { null },
            // PROFILE-01: пошкоджений/старий JSON не повинен вважатися завершеним онбордингом.
            isOnboardingCompleted = obj.optBoolean("isOnboardingCompleted", false),
            fcmToken = obj.optCleanString("fcmToken").ifBlank { null },
            sharingPolicy = policy,
            customSymptoms = customSympList,
            customQuickEvents = customEventsList,
            lastPeriodDate = obj.optCleanString("lastPeriodDate"),
            averageCycleLength = obj.optInt("averageCycleLength", 28),
            averagePeriodLength = obj.optInt("averagePeriodLength", 5),
            isPcosMode = obj.optBoolean("isPcosMode", false),
            isContraceptiveMode = obj.optBoolean("isContraceptiveMode", false),
            cocRegimen = obj.optCleanString("cocRegimen", "SCHEME_21_7"),
            // IMPORT-01/MDL-02: відсутня позначка створення не повинна ставати «зараз».
            // Для legacy-JSON без createdAt консервативно беремо updatedAt як нижню межу.
            createdAt = obj.optLong("createdAt", 0L).takeIf { it > 0L }
                ?: obj.optLong("updatedAt", 0L).takeIf { it > 0L }
                ?: System.currentTimeMillis(),
            updatedAt = obj.optLong("updatedAt", 0L)
        )
    } catch (e: Exception) {
        null
    }
}
