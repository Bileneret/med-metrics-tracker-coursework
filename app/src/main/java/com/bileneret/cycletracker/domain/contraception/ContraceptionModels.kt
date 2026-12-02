package com.bileneret.cycletracker.domain.contraception

import java.time.LocalDate

/**
 * Режими та схеми приймання комбінованих оральних контрацептивів (КОК).
 */
enum class CocRegimen(
    val totalPills: Int,
    val activePills: Int,
    val placeboPills: Int,
    val hasBreakDays: Boolean,
    val displayName: String
) {
    SCHEME_21_7(
        totalPills = 28,
        activePills = 21,
        placeboPills = 7,
        hasBreakDays = false,
        displayName = "21 + 7 (з плацебо)"
    ),
    SCHEME_28_0(
        totalPills = 28,
        activePills = 28,
        placeboPills = 0,
        hasBreakDays = false,
        displayName = "28 (без перерви)"
    ),
    SCHEME_21_0(
        totalPills = 21,
        activePills = 21,
        placeboPills = 0,
        hasBreakDays = true,
        displayName = "21 (7 днів перерви)"
    ),
    SCHEME_24_4(
        totalPills = 28,
        activePills = 24,
        placeboPills = 4,
        hasBreakDays = false,
        displayName = "24 + 4 (Джес та аналоги)"
    );

    companion object {
        fun fromString(value: String?): CocRegimen {
            return entries.firstOrNull { it.name.equals(value, ignoreCase = true) } ?: SCHEME_21_7
        }
    }
}

/**
 * Статус окремої таблетки в блістері.
 */
enum class PillStatus {
    TAKEN,           // Прийнята вчасно
    TAKEN_LATE,      // Прийнята із запізненням (<12 год)
    MISSED,          // Пропущена (>12 год)
    TODAY_PENDING,   // Очікує приймання сьогодні
    FUTURE_ACTIVE,   // Майбутня гормональна таблетка
    PLACEBO,         // Таблетка-пустушка (або день перерви)
    PLACEBO_TAKEN    // Пустушку прийнято
}

/**
 * Модель окремої таблетки блістера.
 */
data class BlisterPill(
    val dayInPack: Int, // 1..totalPills
    val cycleDayDate: LocalDate,
    val isPlacebo: Boolean,
    val status: PillStatus,
    val takenTimestamp: Long? = null
) {
    val dayNumber: Int get() = dayInPack
    val isMissed: Boolean get() = status == PillStatus.MISSED
    val isToday: Boolean get() = status == PillStatus.TODAY_PENDING
}

/**
 * Стан екранного блістера КОК.
 */
data class BlisterState(
    val regimen: CocRegimen,
    val currentDayInPack: Int,
    val activePillsRemaining: Int,
    val placeboPillsRemaining: Int,
    val daysUntilWithdrawalBleeding: Int,
    val pills: List<BlisterPill>,
    val todayPill: BlisterPill?,
    val recommendation: MissedPillRecommendation? = null
) {
    val isInWithdrawalBleedingPhase: Boolean
        get() = regimen != CocRegimen.SCHEME_28_0 &&
            (regimen.placeboPills > 0 || regimen.hasBreakDays) &&
            (daysUntilWithdrawalBleeding == 0 || (todayPill != null && todayPill.isPlacebo) || (regimen.hasBreakDays && currentDayInPack > regimen.activePills))
}

/**
 * Рівень критичності запізнення/пропуску приймання таблетки.
 */
enum class MissedPillSeverity {
    NONE,            // Запізнення немає або пропущено пустушку
    MILD_DELAY,      // Запізнення < 12 год (захист збережено)
    CRITICAL_MISSED  // Запізнення >= 12 год (критичний пропуск)
}

/**
 * Клінічна рекомендація за протоколом ВООЗ / CDC у разі пропуску таблетки.
 */
data class MissedPillRecommendation(
    val severity: MissedPillSeverity,
    val delayHours: Long,
    val packWeek: Int, // 1..4: тиждень упаковки за фактичною схемою (для 28/0 дні 22..28 — 4-й тиждень)
    val takeActionDescription: String,
    val barrierProtectionRequiredDays: Int, // 0 або 7
    val skipPlaceboAndStartNewPack: Boolean = false,
    val emergencyContraceptionAdvised: Boolean = false
) {
    val title: String
        get() = when (severity) {
            MissedPillSeverity.NONE -> "Приймання за графіком"
            MissedPillSeverity.MILD_DELAY -> "Незначне запізнення (<12 год)"
            MissedPillSeverity.CRITICAL_MISSED -> "Пропуск таблетки (>=12 год) • Тиждень $packWeek"
        }

    val instructions: String
        get() = takeActionDescription
}
