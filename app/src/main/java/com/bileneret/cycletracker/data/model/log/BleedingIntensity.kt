package com.bileneret.cycletracker.data.model.log

import kotlinx.serialization.Serializable

/**
 * Інтенсивність менструальної кровотечі.
 *
 * ВАЖЛИВО (клінічне правило):
 * Мажучі кров'янисті виділення (SPOTTING) НЕ є початком менструації (isPeriod = false).
 * Перший день циклу (Day 1) відраховується строго від першого дня справжньої кровотечі (LIGHT, MEDIUM, HEAVY).
 */
@androidx.annotation.Keep
@Serializable
enum class BleedingIntensity(val title: String, val isPeriod: Boolean) {
    NONE("✕ Кровотечі немає", false),
    SPOTTING("🩸 Мажучі кров'янисті (Spotting)", false),
    LIGHT("🩸 Легка кровотеча (1–2 прокладки/тампони на день)", true),
    MEDIUM("🩸 Помірна кровотеча (звичайна менструація)", true),
    HEAVY("🩸 Рясна кровотеча (часта зміна засобів гігієни)", true);

    companion object {
        fun fromValue(value: String?): BleedingIntensity {
            if (value.isNullOrBlank()) return NONE
            val trimmed = value.trim()
            val normalized = trimmed.lowercase()
            return when {
                // SPOTTING перевіряється ПЕРЕД усіма іншими гілками: мазня ніколи не є менструацією.
                // Заперечні формулювання («No spotting») мазнею не вважаються (B2-40).
                normalized == "spotting" ||
                    (normalized.contains("spotting") &&
                        !normalized.startsWith("no ")) -> SPOTTING
                normalized == "very_heavy" || normalized == "very heavy" -> HEAVY
                normalized == "heavy" -> HEAVY
                normalized == "medium" -> MEDIUM
                normalized == "light" -> LIGHT
                normalized == "none" -> NONE
                else -> entries.firstOrNull {
                    it.name.equals(trimmed, ignoreCase = true) || it.title.equals(trimmed, ignoreCase = true)
                } ?: NONE
            }
        }

        fun fromTitle(title: String?): BleedingIntensity = fromValue(title)
    }
}
