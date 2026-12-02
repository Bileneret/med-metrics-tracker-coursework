package com.bileneret.cycletracker.domain.sanitizer

import android.util.Log
import androidx.annotation.Keep
import kotlinx.serialization.Serializable

@Keep
@Serializable
enum class DiscomfortLevel { NONE, MILD, SEVERE }

@Keep
@Serializable
enum class EnergyLevel { LOW, NORMAL, HIGH }

@Keep
@Serializable
enum class EmotionalTone { CALM, SENSITIVE, IRRITABLE }

private val ALLOWED_KEYS = setOf(
    "discomfort", "energy", "emotionalTone", "hasPhysicalDistress", "isConsecutive", "isConsecutiveDifficultDay"
)

@Keep
@Serializable
data class DailyWellbeingVector(
    val discomfort: DiscomfortLevel = DiscomfortLevel.NONE,
    val energy: EnergyLevel = EnergyLevel.NORMAL,
    val emotionalTone: EmotionalTone = EmotionalTone.CALM,
    val hasPhysicalDistress: Boolean = false,
    val isConsecutiveDifficultDay: Boolean = false
) {
    fun toMap(): Map<String, Any?> = mapOf(
        "discomfort" to discomfort.name,
        "energy" to energy.name,
        "emotionalTone" to emotionalTone.name,
        "hasPhysicalDistress" to hasPhysicalDistress,
        "isConsecutiveDifficultDay" to isConsecutiveDifficultDay
    )

    companion object {
        fun fromMap(map: Map<String, Any?>?): DailyWellbeingVector {
            if (map == null) return empty()
            val unknownKeys = map.keys - ALLOWED_KEYS
            if (unknownKeys.isNotEmpty()) {
                Log.w("DailyWellbeingVector", "ZK ALERT: wellbeingVector contains unknown keys: $unknownKeys — IGNORED")
            }
            return DailyWellbeingVector(
                discomfort = runCatching { DiscomfortLevel.valueOf((map["discomfort"] as String).uppercase()) }.getOrDefault(DiscomfortLevel.NONE),
                energy = runCatching { EnergyLevel.valueOf((map["energy"] as String).uppercase()) }.getOrDefault(EnergyLevel.NORMAL),
                emotionalTone = runCatching { EmotionalTone.valueOf((map["emotionalTone"] as String).uppercase()) }.getOrDefault(EmotionalTone.CALM),
                hasPhysicalDistress = (map["hasPhysicalDistress"] as? Boolean) ?: false,
                isConsecutiveDifficultDay = (map["isConsecutiveDifficultDay"] as? Boolean) ?: (map["isConsecutive"] as? Boolean) ?: false
            )
        }

        fun fromMap(vectorOrMap: Any?): DailyWellbeingVector {
            if (vectorOrMap is DailyWellbeingVector) return vectorOrMap
            if (vectorOrMap is Map<*, *>) {
                @Suppress("UNCHECKED_CAST")
                return fromMap(vectorOrMap as Map<String, Any?>)
            }
            return empty()
        }

        fun empty(): DailyWellbeingVector = DailyWellbeingVector(
            discomfort = DiscomfortLevel.NONE,
            energy = EnergyLevel.NORMAL,
            emotionalTone = EmotionalTone.CALM,
            hasPhysicalDistress = false,
            isConsecutiveDifficultDay = false
        )
    }
}
