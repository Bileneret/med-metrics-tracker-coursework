package com.bileneret.cycletracker.data.model.log

import kotlinx.serialization.Serializable

/**
 * Типи цервікального слизу та виділень.
 * Біомаркер естрогенової активності й вікна фертильності.
 */
@Serializable
enum class CervicalMucusType(val title: String, val description: String) {
    DRY("Сухо / Без виділень", "Рання фолікулярна фаза після менструації"),
    STICKY("Клейка / Липка", "Густа, грудкувата, низька ймовірність зачаття"),
    CREAMY("Кремоподібна / Біла", "Схожа на лосьйон, наближення фертильного вікна"),
    EGG_WHITE("Прозора тягуча («Яєчний білок»)", "Максимальна фертильність, напередодні овуляції"),
    WATERY("Водяниста / Рідка рясна", "Висока фертильність");

    companion object {
        fun fromValue(value: String?): CervicalMucusType? {
            if (value.isNullOrBlank()) return null
            val trimmed = value.trim()
            val normalized = trimmed.lowercase()
            return when {
                normalized == "dry" -> DRY
                normalized == "creamy" -> CREAMY
                normalized == "egg_white" || normalized == "eggwhite" || normalized == "egg white" -> EGG_WHITE
                normalized == "sticky" -> STICKY
                normalized == "watery" -> WATERY
                else -> entries.firstOrNull {
                    it.name.equals(trimmed, ignoreCase = true) || it.title.equals(trimmed, ignoreCase = true)
                }
            }
        }
    }
}
