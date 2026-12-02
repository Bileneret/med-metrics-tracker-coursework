package com.bileneret.cycletracker.data.model.log

import kotlinx.serialization.Serializable

/**
 * Результат експрес-тесту на овуляцію (LH).
 */
@Serializable
enum class OvulationTestResult(val title: String, val symbol: String) {
    NONE("Не робила", ""),
    NEGATIVE("Негативний (-)", "-"),
    POSITIVE("Позитивний (+)", "+");

    companion object {
        fun fromSymbol(symbol: String?): OvulationTestResult {
            val trimmed = symbol?.trim().orEmpty()
            if (trimmed.isEmpty()) return NONE
            return when (trimmed) {
                "+" -> POSITIVE
                "-" -> NEGATIVE
                else -> entries.firstOrNull {
                    it.name.equals(trimmed, ignoreCase = true) || it.title.equals(trimmed, ignoreCase = true)
                } ?: when {
                    // Часткові/локалізовані підписи, які трапляються в legacy- та хмарних даних
                    trimmed.equals("POSITIVE", ignoreCase = true) -> POSITIVE
                    trimmed.equals("NEGATIVE", ignoreCase = true) -> NEGATIVE
                    else -> NONE
                }
            }
        }
    }
}
