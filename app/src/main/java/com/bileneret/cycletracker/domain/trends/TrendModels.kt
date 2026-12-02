package com.bileneret.cycletracker.domain.trends

import com.bileneret.cycletracker.data.DailyDocument
import com.bileneret.cycletracker.data.local.CycleEntity
import com.bileneret.cycletracker.domain.CorrelationInsight
import java.time.LocalDate

/**
 * Режим відображення динаміки циклів:
 * - HUMAN: зрозумілий режим із великими картками та висновками
 * - CLINICAL: клінічний режим для прийому лікаря з гістограмами й графіком стабільності
 */
enum class TrendsMode {
    HUMAN,
    CLINICAL
}

/**
 * Модель агрегованих метрик циклу.
 */
data class CycleTrendMetrics(
    val averageCycleLength: Int = 28,
    val cycleLengthVariance: Int? = null, // розкид min-max, null за недостатньої кількості циклів (<3)
    val minCycleLength: Int = 28,
    val maxCycleLength: Int = 28,
    val averagePeriodLength: Int = 5,
    val typicalOvulationDay: Int? = null,
    val averageLutealPhaseLength: Int? = null,
    val isLutealPhaseStable: Boolean = false, // відхилення за підтвердженими овуляціями <= 1.5 дня
    val historicalCycles: List<CycleEntity> = emptyList()
)

/**
 * Теплова комірка розподілу симптому за 4 фазами циклу.
 */
data class SymptomPhaseFrequency(
    val symptomName: String,
    val menstrualCount: Int = 0,
    val follicularCount: Int = 0,
    val ovulatoryCount: Int = 0,
    val lutealCount: Int = 0,
    val totalOccurrences: Int = 0
)

/**
 * Висновок випереджального радара ПМС.
 */
data class PrePmsAlert(
    val daysUntilExpectedPms: Int,
    val targetDate: LocalDate,
    val anticipatedSymptoms: List<String>,
    val confidenceScore: Float, // 0.0 .. 1.0 на основі частоти в минулих циклах
    val advisoryText: String
)

/**
 * Результат поглибленого клінічного аналізу за стандартами ACOG / FIGO.
 */
data class AcogClinicalProfile(
    // 1. Оцінка обсягу крововтрати та ризик АМК
    val hasAmkRisk: Boolean = false,
    val amkStatus: String = "✓ Фізіологічна норма",
    val amkDescription: String = "Тривалість (≤7 днів) та інтенсивність крововтрати в межах норми.",

    // 2. Міжменструальні та аномальні виділення
    val intermenstrualBleedingCount: Int = 0,
    val intermenstrualStatus: String = "✓ Міжменструальних кровотеч не виявлено",

    // 3. Психосоматичний кластер ПМС / ПМДР
    val pmsClusterPattern: String = "Симптоми ПМС не виражені",
    val pmsDominantPercentage: Int = 0,

    // 4. Класифікація патологій регулярності циклу
    val regularityVerdict: String = "Фізіологічна норма (ACOG: 21–35 днів)",
    val abnormalCycleCount: Int = 0,
    val amenorrheaCyclesCount: Int = 0,
    val oligomenorrheaCyclesCount: Int = 0,
    val polymenorrheaCyclesCount: Int = 0
)

/**
 * UI-стан екрана дворівневої аналітики та трендів.
 */
data class TrendsUiState(
    val isLoading: Boolean = true,
    val selectedMode: TrendsMode = TrendsMode.HUMAN,
    val cycleMetrics: CycleTrendMetrics = CycleTrendMetrics(),
    val symptomFrequencies: List<SymptomPhaseFrequency> = emptyList(),
    val prePmsAlert: PrePmsAlert? = null,
    val activeCycle: CycleEntity? = null,
    val recentDocs: List<DailyDocument> = emptyList(),
    val acogProfile: AcogClinicalProfile = AcogClinicalProfile(),
    val sleepInsight: CorrelationInsight? = null
)
