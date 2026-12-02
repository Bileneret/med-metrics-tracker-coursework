package com.bileneret.cycletracker.domain.partner

import com.bileneret.cycletracker.data.PartnerDashboardStyle

enum class AdviceScenarioId {
    SCENARIO_18, SCENARIO_17, SCENARIO_16, SCENARIO_15,
    SCENARIO_13, SCENARIO_12, SCENARIO_11, SCENARIO_14,
    SCENARIO_10, SCENARIO_09, SCENARIO_08, SCENARIO_07,
    SCENARIO_06, SCENARIO_05, SCENARIO_04, SCENARIO_03,
    SCENARIO_02, SCENARIO_01, DEFAULT,
    SCENARIO_19, // Гормональний захист (КОК)
    SCENARIO_20, // Кровотеча відміни / плацебо
    SCENARIO_21, // Фаза прихована налаштуваннями приватності
    SCENARIO_22  // Немає даних про самопочуття
}

data class AdviceOutput(
    val scenarioId: AdviceScenarioId,
    val lifestyleText: String,
    val clinicalText: String,
    val phaseEmoji: String = ""
) {
    fun getText(style: PartnerDashboardStyle): String = when (style) {
        PartnerDashboardStyle.LIFESTYLE -> lifestyleText
        PartnerDashboardStyle.CLINICAL -> clinicalText
    }
}

/**
 * Шкала відображення рівня енергії на дашборді партнера (перенесена в domain.partner
 * для розриву циклічної залежності між PartnerViewModel і ui.partner.DayInfoCard).
 */
enum class EnergyBarLevel(val fraction: Float, val title: String) {
    VERY_LOW(0.10f, "Сил зовсім немає"),
    LOW(0.25f, "Сил мало"),
    NORMAL(0.50f, "Нормальний рівень сил"),
    HIGH(0.75f, "Хороший тонус"),
    VERY_HIGH(1.00f, "Повна енергії")
}

fun toEnergyBarLevel(rawPercent: Int?): EnergyBarLevel = when {
    rawPercent == null -> EnergyBarLevel.NORMAL
    rawPercent <= 15   -> EnergyBarLevel.VERY_LOW
    rawPercent <= 35   -> EnergyBarLevel.LOW
    rawPercent <= 60   -> EnergyBarLevel.NORMAL
    rawPercent <= 85   -> EnergyBarLevel.HIGH
    else               -> EnergyBarLevel.VERY_HIGH
}

fun toEnergyBarLevel(rawLevel: String?): EnergyBarLevel {
    val intVal = rawLevel?.toIntOrNull()
    if (intVal != null) return toEnergyBarLevel(intVal)
    return when (rawLevel?.uppercase()) {
        "CROSSED", "VERY_LOW", "EXHAUSTED" -> EnergyBarLevel.VERY_LOW
        "EMPTY", "LOW"                     -> EnergyBarLevel.LOW
        "HALF", "NORMAL"                   -> EnergyBarLevel.NORMAL
        "FULL", "HIGH", "GOOD"             -> EnergyBarLevel.HIGH
        "LIGHTNING", "VERY_HIGH"           -> EnergyBarLevel.VERY_HIGH
        else                               -> EnergyBarLevel.NORMAL
    }
}
