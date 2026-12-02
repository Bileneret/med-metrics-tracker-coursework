package com.bileneret.cycletracker.domain.empathy

import androidx.annotation.Keep
import androidx.compose.runtime.Immutable

/**
 * Типи SOS-сигналів потреб (Need Beacon) для швидкої невербальної комунікації.
 */
@Keep
enum class BeaconType(
    val id: String,
    val title: String,
    val emoji: String,
    val subtitle: String,
    val defaultActionTitle: String
) {
    CRAMPS_EMERGENCY(
        id = "cramps_emergency",
        title = "Помираю від спазмів / потрібна допомога",
        emoji = "🆘",
        subtitle = "Гострий больовий криз. Потрібна негайна фізична допомога.",
        defaultActionTitle = "Знайти грілку, знеболювальне, принести чай"
    ),
    EMOTIONAL_SUPPORT(
        id = "emotional_support",
        title = "Мені морально важко / побудь поруч",
        emoji = "🫂",
        subtitle = "Емоційне виснаження. Потрібна присутність без зайвих слів.",
        defaultActionTitle = "Відкласти справи й просто побути поруч"
    ),
    BUY_PAINKILLER(
        id = "buy_painkiller",
        title = "Купи знеболювальне / щось смачне",
        emoji = "💊",
        subtitle = "Потрібна допомога з аптеки або магазину.",
        defaultActionTitle = "Купити ібупрофен або улюблені ласощі"
    ),
    PICK_ME_UP(
        id = "pick_me_up",
        title = "Забери мене додому",
        emoji = "🚗",
        subtitle = "Немає сил дістатися самостійно.",
        defaultActionTitle = "Приїхати й забрати просто зараз"
    ),
    NEED_SILENCE(
        id = "need_silence",
        title = "Хочу побути в тишині",
        emoji = "🤫",
        subtitle = "Сенсорне перевантаження. Потрібна тиша без запитань.",
        defaultActionTitle = "Забезпечити тишу й не ставити зайвих запитань"
    ),
    HUG_ME(
        id = "hug_me",
        title = "Просто міцно обійми",
        emoji = "💛",
        subtitle = "Потрібен фізичний контакт, відчуття тепла й безпеки.",
        defaultActionTitle = "Обійняти міцно й не відпускати"
    );

    companion object {
        fun fromId(id: String?): BeaconType? =
            entries.firstOrNull { it.id.equals(id?.trim(), ignoreCase = true) }
    }
}

/**
 * Активний SOS-маяк потреб дівчини.
 * Синхронізується через віддалений документ пари в Cloud Firestore (pairs/{pairId}).
 */
@Keep
@Immutable
data class ActiveNeedBeacon(
    val type: BeaconType,
    val createdAtEpochMs: Long = System.currentTimeMillis(),
    val createdByUid: String,
    val note: String? = null,
    val isResolved: Boolean = false,
    val resolvedAtEpochMs: Long? = null
) {
    /**
     * Перевіряє, чи минув строк дії маяка (за замовчуванням 12 годин).
     *
     * B5-P2-20/B5-P2-21: маяк з відсутнім/невалідним часом створення (`<= 0L`)
     * або «з майбутнього» далі за допустимий clock skew вважається недійсним:
     * інакше пошкоджений або підмінений timestamp продовжує життя сигналу безкінечно.
     */
    fun isExpired(
        maxAgeMs: Long = EXPIRATION_DURATION_MS,
        currentTimeMs: Long = System.currentTimeMillis()
    ): Boolean {
        if (createdAtEpochMs <= 0L) return true
        if (createdAtEpochMs > currentTimeMs + MAX_FUTURE_SKEW_MS) return true
        return (currentTimeMs - createdAtEpochMs) > maxAgeMs
    }

    /**
     * Серіалізує маяк у Map для запису в Cloud Firestore.
     */
    fun toMap(): Map<String, Any?> {
        return mapOf(
            "typeId" to type.id,
            "createdAtEpochMs" to createdAtEpochMs,
            "createdByUid" to createdByUid,
            "note" to note,
            "isResolved" to isResolved,
            "resolvedAtEpochMs" to resolvedAtEpochMs
        )
    }

    /**
     * Серіалізує маяк у JSON-рядок.
     */
    fun toJson(): String {
        val json = org.json.JSONObject()
        json.put("typeId", type.id)
        json.put("createdAtEpochMs", createdAtEpochMs)
        json.put("createdByUid", createdByUid)
        note?.let { json.put("note", it) }
        json.put("isResolved", isResolved)
        resolvedAtEpochMs?.let { json.put("resolvedAtEpochMs", it) }
        return json.toString()
    }

    companion object {
        /** Стандартний час життя маяка: 12 годин */
        const val EXPIRATION_DURATION_MS = 12 * 60 * 60 * 1000L

        /** Допустимий зсув годинника вперед: маяк «з майбутнього» далі за це — недійсний. */
        const val MAX_FUTURE_SKEW_MS = 5 * 60 * 1000L

        /**
         * Безпечна десеріалізація з Map, отриманого з Firestore.
         * B5-P2-20: без валідного createdAtEpochMs маяк не створюється — не можна підставляти
         * поточний час, інакше пошкоджений сигнал ніколи не завершиться.
         */
        fun fromMap(map: Map<String, Any?>?): ActiveNeedBeacon? {
            if (map == null || map.isEmpty()) return null
            return runCatching {
                val typeId = (map["typeId"] as? String)
                    ?: (map["type"] as? String)
                    ?: return null
                val type = BeaconType.fromId(typeId) ?: return null
                val createdByUid = (map["createdByUid"] as? String).orEmpty()
                val createdAt = (map["createdAtEpochMs"] as? Number)?.toLong()
                    ?.takeIf { it > 0L }
                    ?: return null
                val note = map["note"] as? String
                val isResolved = (map["isResolved"] as? Boolean) ?: false
                val resolvedAt = (map["resolvedAtEpochMs"] as? Number)?.toLong()

                ActiveNeedBeacon(
                    type = type,
                    createdAtEpochMs = createdAt,
                    createdByUid = createdByUid,
                    note = note,
                    isResolved = isResolved,
                    resolvedAtEpochMs = resolvedAt
                )
            }.getOrNull()
        }

        /**
         * Безпечна десеріалізація з JSON-рядка.
         * B5-P2-20: відсутній/невалідний час створення робить маяк недійсним.
         */
        fun fromJson(jsonStr: String?): ActiveNeedBeacon? {
            if (jsonStr.isNullOrBlank()) return null
            return runCatching {
                val json = org.json.JSONObject(jsonStr)
                val typeId = json.optString("typeId").ifBlank { json.optString("type") }
                val type = BeaconType.fromId(typeId) ?: return null
                val createdByUid = json.optString("createdByUid")
                val createdAt = json.optLong("createdAtEpochMs", 0L).takeIf { it > 0L }
                    ?: return null
                val note = if (json.has("note") && !json.isNull("note")) json.getString("note") else null
                val isResolved = json.optBoolean("isResolved", false)
                val resolvedAt = if (json.has("resolvedAtEpochMs") && !json.isNull("resolvedAtEpochMs")) json.getLong("resolvedAtEpochMs") else null

                ActiveNeedBeacon(
                    type = type,
                    createdAtEpochMs = createdAt,
                    createdByUid = createdByUid,
                    note = note,
                    isResolved = isResolved,
                    resolvedAtEpochMs = resolvedAt
                )
            }.getOrNull()
        }
    }
}

/**
 * Градація клінічної важливості / терміновості підтримки.
 */
@Keep
enum class SeverityLevel {
    NORMAL,
    MODERATE,
    HIGH,
    MUTE
}

/**
 * Типи конкретних дій турботи для екрана партнера.
 */
@Keep
enum class SupportActionType {
    FOOD,
    TEA,
    REST,
    WARMTH,
    MEDICINE,
    MASSAGE,
    HUG,
    ACTIVE_DATE,
    WALK,
    ROMANCE,
    SPACE
}

/**
 * Конкретна дія турботи з міткою та emoji.
 */
@Keep
@Immutable
data class EmpathySupportAction(
    val type: SupportActionType,
    val label: String,
    val emoji: String
)

/**
 * Вхідний контекст для роботи емпатичного радара.
 */
@Keep
@Immutable
data class EmpathyContext(
    val phase: com.bileneret.cycletracker.services.CyclePhase,
    val cycleDay: Int,
    val todayDoc: com.bileneret.cycletracker.data.DailyDocument?,
    val sharingPolicy: com.bileneret.cycletracker.data.SharingPolicy,
    val isEmergencyMute: Boolean
)

/**
 * Вихідні дані для відображення картки емпатії на екрані партнера.
 */
@Keep
@Immutable
data class EmpathyRadarData(
    val statusTitle: String,
    val adviceText: String,
    val recommendedActions: List<EmpathySupportAction>,
    val severityLevel: SeverityLevel = SeverityLevel.NORMAL
)

