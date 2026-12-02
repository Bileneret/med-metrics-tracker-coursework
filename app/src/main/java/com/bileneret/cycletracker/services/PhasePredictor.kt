package com.bileneret.cycletracker.services

import com.bileneret.cycletracker.data.DailyDocument
import com.bileneret.cycletracker.data.UserAccount
import com.bileneret.cycletracker.data.local.CycleEntity
import com.bileneret.cycletracker.data.model.log.BleedingIntensity
import com.bileneret.cycletracker.domain.trends.AcogClinicalProfile
import com.bileneret.cycletracker.domain.trends.CycleTrendMetrics
import com.bileneret.cycletracker.domain.trends.PrePmsAlert
import com.bileneret.cycletracker.domain.trends.SymptomPhaseFrequency
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlin.math.sqrt
import com.bileneret.cycletracker.domain.contraception.CocRegimen
import com.bileneret.cycletracker.domain.contraception.BlisterState
import com.bileneret.cycletracker.domain.contraception.BlisterPill
import com.bileneret.cycletracker.domain.contraception.PillStatus
import com.bileneret.cycletracker.domain.contraception.MissedPillEngine
import com.bileneret.cycletracker.domain.contraception.MissedPillRecommendation
import com.bileneret.cycletracker.domain.contraception.MissedPillSeverity
import java.time.Duration
import java.time.LocalDateTime
import java.time.LocalTime

/**
 * Фази менструального циклу.
 */
@androidx.annotation.Keep
enum class CyclePhase(val stringResKey: String, val titleResId: Int) {
    MENSTRUAL("phase_menstrual", com.bileneret.cycletracker.R.string.phase_menstrual),   // Менструація
    FOLLICULAR("phase_follicular", com.bileneret.cycletracker.R.string.phase_follicular), // Фолікулярна фаза
    OVULATORY("phase_ovulatory", com.bileneret.cycletracker.R.string.phase_ovulatory),   // Овуляторне / фертильне вікно
    LUTEAL("phase_luteal", com.bileneret.cycletracker.R.string.phase_luteal),         // Лютеїнова фаза (ПМС)
    DELAYED("phase_delayed", com.bileneret.cycletracker.R.string.phase_delayed),        // Затримка (поточна дата перевищила прогноз)
    HORMONAL_PROTECTION("phase_hormonal_protection", com.bileneret.cycletracker.R.string.phase_hormonal_protection), // Гормональний захист (активна фаза)
    WITHDRAWAL_BLEEDING("phase_withdrawal_bleeding", com.bileneret.cycletracker.R.string.phase_withdrawal_bleeding)  // Кровотеча відміни (перерва/плацебо)
}

/**
 * Градація ймовірності зачаття (фертильності).
 */
@androidx.annotation.Keep
enum class FertilityProbability(val stringResKey: String, val titleResId: Int) {
    LOW("fertility_prob_low", com.bileneret.cycletracker.R.string.fertility_prob_low),
    MEDIUM("fertility_prob_medium", com.bileneret.cycletracker.R.string.fertility_prob_medium),
    HIGH("fertility_prob_high", com.bileneret.cycletracker.R.string.fertility_prob_high),
    PEAK("fertility_prob_peak", com.bileneret.cycletracker.R.string.fertility_prob_peak),
    UNKNOWN("fertility_prob_low", com.bileneret.cycletracker.R.string.fertility_prob_low)
}

/**
 * Клінічна градація шансу зачаття за стандартом Flo Health (Chance of Pregnancy).
 */
@androidx.annotation.Keep
enum class PregnancyChance(val titleResId: Int) {
    VERY_LOW(com.bileneret.cycletracker.R.string.fertility_prob_very_low),
    LOW(com.bileneret.cycletracker.R.string.fertility_prob_low),
    MEDIUM(com.bileneret.cycletracker.R.string.fertility_prob_medium),
    HIGH(com.bileneret.cycletracker.R.string.fertility_prob_high)
}

/**
 * Персоналізовані клінічні метрики менструального циклу (Flo/ACOG стандарт).
 */
data class CycleMetrics(
    val averageCycleLength: Int = 28,
    val averagePeriodLength: Int = 5,
    val cycleVariabilityDays: Int = 0,
    val isIrregular: Boolean = false,
    val minCycleLength: Int = 28,
    val maxCycleLength: Int = 28,
    val lutealPhaseLength: Int = 14
)

/**
 * Проєкція майбутнього менструального циклу.
 */
data class PredictedCycle(
    val cycleIndex: Int,
    val startDate: LocalDate,
    val endDate: LocalDate,
    val ovulationDate: LocalDate,
    val fertilityWindowStart: LocalDate,
    val fertilityWindowEnd: LocalDate
)

/**
 * Підсумковий результат розрахунку й прогнозу циклу.
 */
data class CyclePrediction(
    val lastPeriodStartDate: LocalDate,
    val predictedNextCycleStartDate: LocalDate,
    val predictedOvulationDate: LocalDate,
    val fertilityWindowStart: LocalDate,
    val fertilityWindowEnd: LocalDate,
    val currentPhase: CyclePhase,
    val averageCycleLength: Double,
    val averagePeriodDuration: Double,
    val daysUntilNextCycle: Long,
    val currentCycleDay: Int,
    val isIrregular: Boolean,
    val fertilityProbability: FertilityProbability = FertilityProbability.LOW,
    val isOvulationConfirmedByBiomarkers: Boolean = false,
    val isPcosMode: Boolean = false,
    val cycleVariationRangeDays: Int = 0,
    val pregnancyChance: PregnancyChance = PregnancyChance.VERY_LOW,
    val isOvulationPeak: Boolean = false
)

/**
 * Модель даних незмінної календарної розмітки місяця/тижня.
 */
data class CalendarMarkup(
    val loggedPeriodDates: Set<LocalDate> = emptySet(),
    val predictedPeriodDates: Set<LocalDate> = emptySet(),
    val ovulationDates: Set<LocalDate> = emptySet(),
    val fertileDates: Set<LocalDate> = emptySet(),
    val confirmedOvulationDates: Set<LocalDate> = emptySet()
) {
    val isEmpty: Boolean
        get() = loggedPeriodDates.isEmpty() && predictedPeriodDates.isEmpty() && ovulationDates.isEmpty() && fertileDates.isEmpty() && confirmedOvulationDates.isEmpty()
}

/**
 * Точка базальної температури тіла на симптомотермальному графіку.
 */
data class BbtPoint(
    val date: LocalDate,
    val cycleDay: Int,
    val temp: Double,
    val isOutlier: Boolean,
    val isPostShift: Boolean
)

/**
 * Модель даних для інтерактивного двофазного графіка БТТ.
 */
data class BbtChartModel(
    val points: List<BbtPoint>,
    val coverline: Double?, // лінія прикриття (максимальна з 6 низьких за Sensiplan)
    val ovulationDay: Int?,
    val minTemp: Double = 35.8,
    val maxTemp: Double = 37.6
)

/**
 * Ізольований сервіс математики й прогнозування циклу на основі DailyDocument і UserAccount.
 */
class PhasePredictor(
    private val defaultCycleLength: Int = 28,
    private val defaultPeriodDuration: Int = 5,
    private val standardLutealPhaseDays: Int = 14
) {

    companion object {
        private val DATE_FORMATTER = DateTimeFormatter.ISO_LOCAL_DATE
        const val MAX_MENSTRUAL_GAP_DAYS = 2L
        const val MIN_CYCLE_LENGTH_DAYS = 16L
        const val MAX_MENSTRUAL_EPISODE_DAYS = 9L
        private const val MIN_PHYSIOLOGICAL_CYCLE = 18L
        private const val MAX_PHYSIOLOGICAL_CYCLE = 55L
    }

    /**
     * Аналізує історію документів дня та/або дані профілю для побудови прогнозу.
     * Підтримує як реальні цикли Room (CycleEntity), так і історичні DailyDocument.
     */
    fun analyze(
        entries: List<DailyDocument>,
        userAccount: UserAccount? = null,
        today: LocalDate = LocalDate.now(),
        cycles: List<CycleEntity> = emptyList(),
        isContraceptiveMode: Boolean = false
    ): CyclePrediction? {
        val effectiveContraceptiveMode = isContraceptiveMode || userAccount?.isContraceptiveMode == true
        val periodStarts = extractPeriodStartDates(entries)

        // 1. Холодний старт: якщо історія порожня (немає реальних логів менструації й немає циклів)
        if (periodStarts.isEmpty() && cycles.isEmpty()) {
            val lastPeriodDateStr = userAccount?.lastPeriodDate?.trim()
            if (lastPeriodDateStr.isNullOrBlank()) return null

            val lastPeriodStart = parseDate(lastPeriodDateStr) ?: return null

            val cycleLen = (userAccount.averageCycleLength.takeIf { it in 18..55 } ?: defaultCycleLength)
            val periodLen = (userAccount.averagePeriodLength.toDouble().takeIf { it in 2.0..9.0 } ?: defaultPeriodDuration.toDouble())

            val cycleLengthDays = cycleLen.toLong()
            var predictedNextCycleStart = lastPeriodStart.plusDays(cycleLengthDays)

            // Перевіряємо симптомотермальні біомаркери (тест на овуляцію або БТТ)
            val confirmedOvulation = if (effectiveContraceptiveMode) null else detectConfirmedOvulation(entries, lastPeriodStart)
            val isOvulationConfirmed = confirmedOvulation != null

            val predictedOvulationDate = confirmedOvulation ?: lastPeriodStart.plusDays((cycleLen - 14).toLong())
            val fertileMucusDays = if (effectiveContraceptiveMode) emptyList() else extractFertileMucusDates(entries, lastPeriodStart)
            val earliestFertileDate = fertileMucusDays.firstOrNull()
            val nominalFertilityStart = predictedOvulationDate.minusDays(5)
            val fertilityWindowStart = if (earliestFertileDate != null && earliestFertileDate < nominalFertilityStart) {
                earliestFertileDate
            } else {
                nominalFertilityStart
            }
            val fertilityWindowEnd = predictedOvulationDate.plusDays(1)

            if (isOvulationConfirmed) {
                predictedNextCycleStart = predictedOvulationDate.plusDays(standardLutealPhaseDays.toLong())
            }

            val daysUntilNext = ChronoUnit.DAYS.between(today, predictedNextCycleStart)
            val currentCycleDay = (ChronoUnit.DAYS.between(lastPeriodStart, today) + 1).toInt().coerceAtLeast(1)

            val currentPhase = if (effectiveContraceptiveMode) {
                // Фаза КОК строго за реальною схемою користувачки, а не за жорсткою схемою 21/7 (B2-02)
                resolveContraceptivePhase(
                    regimen = CocRegimen.fromString(userAccount?.cocRegimen),
                    packStartDate = lastPeriodStart,
                    targetDate = today,
                    entries = entries
                )
            } else {
                detectCurrentPhase(
                    today = today,
                    lastPeriodStart = lastPeriodStart,
                    avgPeriodDuration = periodLen,
                    predictedNextCycleStart = predictedNextCycleStart,
                    fertilityStart = fertilityWindowStart,
                    fertilityEnd = fertilityWindowEnd,
                    isPeriodToday = isPeriodToday(entries, today),
                    entries = entries,
                    isContraceptiveMode = false
                )
            }

            val effectiveFertilityWindowEnd = if (!effectiveContraceptiveMode && currentPhase == CyclePhase.DELAYED && !isOvulationConfirmed) {
                if (today > fertilityWindowEnd) today else fertilityWindowEnd
            } else {
                fertilityWindowEnd
            }

            val todayEntry = entries.firstOrNull { it.date == today.format(DATE_FORMATTER) }
            val isOvulationPeak = if (effectiveContraceptiveMode) false else if (currentPhase == CyclePhase.DELAYED && !isOvulationConfirmed) false else today == predictedOvulationDate
            val pregnancyChance = if (effectiveContraceptiveMode) PregnancyChance.VERY_LOW else if (currentPhase == CyclePhase.DELAYED && !isOvulationConfirmed) {
                if (isFertileMucus(todayEntry?.cervicalMucus)) PregnancyChance.HIGH else PregnancyChance.MEDIUM
            } else {
                calculatePregnancyChance(today, predictedOvulationDate, fertilityWindowStart, effectiveFertilityWindowEnd, todayEntry?.cervicalMucus)
            }
            val fertilityProb = if (effectiveContraceptiveMode) FertilityProbability.LOW else if (currentPhase == CyclePhase.DELAYED && !isOvulationConfirmed) {
                if (isFertileMucus(todayEntry?.cervicalMucus)) FertilityProbability.HIGH else FertilityProbability.MEDIUM
            } else {
                calculateFertilityProbability(today, predictedOvulationDate, todayEntry?.cervicalMucus)
            }
            val isPcos = userAccount.isPcosMode

            return CyclePrediction(
                lastPeriodStartDate = lastPeriodStart,
                predictedNextCycleStartDate = predictedNextCycleStart,
                predictedOvulationDate = predictedOvulationDate,
                fertilityWindowStart = fertilityWindowStart,
                fertilityWindowEnd = effectiveFertilityWindowEnd,
                currentPhase = currentPhase,
                averageCycleLength = cycleLen.toDouble(),
                averagePeriodDuration = periodLen,
                daysUntilNextCycle = daysUntilNext,
                currentCycleDay = currentCycleDay,
                isIrregular = false,
                fertilityProbability = fertilityProb,
                isOvulationConfirmedByBiomarkers = isOvulationConfirmed,
                isPcosMode = isPcos,
                cycleVariationRangeDays = 0,
                pregnancyChance = pregnancyChance,
                isOvulationPeak = isOvulationPeak
            )
        }

        // 2. Розрахунок за історичними циклами або накопиченими документами
        val lastPeriodStart = findLastPeriodStart(today, cycles, entries)
            ?: periodStarts.lastOrNull()
            ?: parseDate(userAccount?.lastPeriodDate.orEmpty())
            ?: return null

        val (cycleLen, periodLen, isIrregular, variationDays) = if (cycles.isNotEmpty()) {
            val metrics = calculateMetrics(cycles, entries)
            Tuple4(metrics.averageCycleLength.toDouble(), metrics.averagePeriodLength.toDouble(), metrics.isIrregular, metrics.cycleVariabilityDays)
        } else {
            val cycleLengths = calculateHistoricalCycleLengths(periodStarts)
            val defaultCycle = userAccount?.averageCycleLength?.takeIf { it in 18..55 } ?: defaultCycleLength
            val rollingAvg = if (cycleLengths.isEmpty()) defaultCycle.toDouble() else calculateRollingAverageCycleLength(cycleLengths)
            val defaultPeriod = userAccount?.averagePeriodLength?.toDouble()?.takeIf { it in 3.0..9.0 } ?: defaultPeriodDuration.toDouble()
            val calculatedAvgPeriod = calculateAveragePeriodDuration(entries)
            val avgPeriod = if (calculatedAvgPeriod >= defaultPeriod || cycleLengths.isNotEmpty()) calculatedAvgPeriod else defaultPeriod
            val irregular = isCycleIrregular(cycleLengths)
            val varDays = if (cycleLengths.size >= 2) {
                ((cycleLengths.maxOrNull() ?: 28) - (cycleLengths.minOrNull() ?: 28)) / 2
            } else 0
            Tuple4(rollingAvg, avgPeriod, irregular, varDays)
        }

        val metricsForCalculation = if (cycles.isNotEmpty()) {
            calculateMetrics(cycles, entries)
        } else {
            val cycleLengths = calculateHistoricalCycleLengths(periodStarts)
            val minLen = cycleLengths.minOrNull() ?: cycleLen.roundToInt()
            val maxLen = cycleLengths.maxOrNull() ?: cycleLen.roundToInt()
            CycleMetrics(
                averageCycleLength = cycleLen.roundToInt(),
                averagePeriodLength = periodLen.roundToInt(),
                cycleVariabilityDays = variationDays,
                isIrregular = isIrregular,
                minCycleLength = minLen,
                maxCycleLength = maxLen
            )
        }

        val cycleLengthDays = cycleLen.roundToLong().coerceAtLeast(MIN_PHYSIOLOGICAL_CYCLE)
        var predictedNextCycleStart = lastPeriodStart.plusDays(cycleLengthDays)

        val (adaptiveFertStart, adaptiveFertEnd, adaptivePeakOv) = calculateAdaptiveFertilityWindow(lastPeriodStart, metricsForCalculation)

        // Перевіряємо симптомотермальні біомаркери (тест на овуляцію або стрибок БТТ)
        val confirmedOvulation = if (effectiveContraceptiveMode) null else detectConfirmedOvulation(entries, lastPeriodStart)
        val isOvulationConfirmed = confirmedOvulation != null

        val predictedOvulationDate = confirmedOvulation ?: adaptivePeakOv
        val fertileMucusDays = if (effectiveContraceptiveMode) emptyList() else extractFertileMucusDates(entries, lastPeriodStart)
        val earliestFertileDate = fertileMucusDays.firstOrNull()
        val nominalFertilityStart = predictedOvulationDate.minusDays(5)
        val fertilityWindowStart = if (earliestFertileDate != null && earliestFertileDate < nominalFertilityStart) {
            earliestFertileDate
        } else {
            nominalFertilityStart
        }
        val fertilityWindowEnd = predictedOvulationDate.plusDays(1)

        // Якщо овуляцію підтверджено біомаркерами, перераховуємо дату наступної менструації
        if (isOvulationConfirmed) {
            predictedNextCycleStart = predictedOvulationDate.plusDays(metricsForCalculation.lutealPhaseLength.toLong())
        }

        val daysUntilNext = ChronoUnit.DAYS.between(today, predictedNextCycleStart)
        val currentCycleDay = (ChronoUnit.DAYS.between(lastPeriodStart, today) + 1).toInt().coerceAtLeast(1)

        val currentPhase = if (effectiveContraceptiveMode) {
            // Фаза КОК строго за реальною схемою користувачки (21/7, 21/0, 24/4, 28/0) — B2-02
            resolveContraceptivePhase(
                regimen = CocRegimen.fromString(userAccount?.cocRegimen),
                packStartDate = lastPeriodStart,
                targetDate = today,
                entries = entries
            )
        } else if (cycles.isNotEmpty()) {
            detectCurrentPhase(
                targetDate = today,
                lastPeriodStart = lastPeriodStart,
                metrics = metricsForCalculation,
                entries = entries,
                isContraceptiveMode = false
            )
        } else {
            detectCurrentPhase(
                today = today,
                lastPeriodStart = lastPeriodStart,
                avgPeriodDuration = periodLen,
                predictedNextCycleStart = predictedNextCycleStart,
                fertilityStart = fertilityWindowStart,
                fertilityEnd = fertilityWindowEnd,
                isPeriodToday = isPeriodToday(entries, today),
                entries = entries,
                isContraceptiveMode = false
            )
        }

        val effectiveFertilityWindowEnd = if (!effectiveContraceptiveMode && currentPhase == CyclePhase.DELAYED && !isOvulationConfirmed) {
            if (today > fertilityWindowEnd) today else fertilityWindowEnd
        } else {
            fertilityWindowEnd
        }

        val isPcos = userAccount?.isPcosMode == true
        val todayEntry = entries.firstOrNull { it.date == today.format(DATE_FORMATTER) }
        val isOvulationPeak = if (effectiveContraceptiveMode) false else if (currentPhase == CyclePhase.DELAYED && !isOvulationConfirmed) false else today == predictedOvulationDate
        val pregnancyChance = if (effectiveContraceptiveMode) PregnancyChance.VERY_LOW else if (currentPhase == CyclePhase.DELAYED && !isOvulationConfirmed) {
            if (isFertileMucus(todayEntry?.cervicalMucus)) PregnancyChance.HIGH else PregnancyChance.MEDIUM
        } else {
            calculatePregnancyChance(today, predictedOvulationDate, fertilityWindowStart, effectiveFertilityWindowEnd, todayEntry?.cervicalMucus)
        }
        val fertilityProb = if (effectiveContraceptiveMode) FertilityProbability.LOW else if (currentPhase == CyclePhase.DELAYED && !isOvulationConfirmed) {
            if (isFertileMucus(todayEntry?.cervicalMucus)) FertilityProbability.HIGH else FertilityProbability.MEDIUM
        } else {
            calculateFertilityProbability(today, predictedOvulationDate, todayEntry?.cervicalMucus)
        }

        return CyclePrediction(
            lastPeriodStartDate = lastPeriodStart,
            predictedNextCycleStartDate = predictedNextCycleStart,
            predictedOvulationDate = predictedOvulationDate,
            fertilityWindowStart = fertilityWindowStart,
            fertilityWindowEnd = effectiveFertilityWindowEnd,
            currentPhase = currentPhase,
            averageCycleLength = cycleLen,
            averagePeriodDuration = periodLen,
            daysUntilNextCycle = daysUntilNext,
            currentCycleDay = currentCycleDay,
            isIrregular = isIrregular,
            fertilityProbability = fertilityProb,
            isOvulationConfirmedByBiomarkers = isOvulationConfirmed,
            isPcosMode = isPcos,
            cycleVariationRangeDays = variationDays,
            pregnancyChance = pregnancyChance,
            isOvulationPeak = isOvulationPeak
        )
    }

    private data class Tuple4<A, B, C, D>(val a: A, val b: B, val c: C, val d: D)

    // Перевантаження для сумісності
    fun analyze(entries: List<DailyDocument>, today: LocalDate, isContraceptiveMode: Boolean = false): CyclePrediction? {
        return analyze(entries, null, today, emptyList(), isContraceptiveMode)
    }

    /**
     * Розрахунок персональних метрик циклу за стандартом Flo Health (медіана + відсікання аномалій).
     */
    fun calculateMetrics(
        cycles: List<CycleEntity>,
        docs: List<DailyDocument> = emptyList()
    ): CycleMetrics {
        // 1. Сортування циклів за датою початку (Вимога 4)
        val sortedCycles = cycles.mapNotNull { cycle ->
            parseDate(cycle.startDate)?.let { it to cycle }
        }.sortedBy { it.first }

        val rawIntervals = mutableListOf<Pair<LocalDate, Int>>()

        if (sortedCycles.size >= 2) {
            for (i in 0 until sortedCycles.size - 1) {
                val start1 = sortedCycles[i].first
                val start2 = sortedCycles[i + 1].first
                val delta = ChronoUnit.DAYS.between(start1, start2).toInt()
                rawIntervals.add(start1 to delta)
            }
        } else if (docs.isNotEmpty()) {
            val starts = extractPeriodStartDates(docs)
            for (i in 0 until starts.size - 1) {
                val delta = ChronoUnit.DAYS.between(starts[i], starts[i + 1]).toInt()
                rawIntervals.add(starts[i] to delta)
            }
        }

        // 2. Фільтрація артефактів: виключаємо затримки/аномалії (< 18 днів і > 55 днів)
        val validCyclePairs = rawIntervals.filter {
            it.second in MIN_PHYSIOLOGICAL_CYCLE.toInt()..MAX_PHYSIOLOGICAL_CYCLE.toInt()
        }
        val validIntervals = validCyclePairs.map { it.second }

        // 3. МЕДІАНА довжини циклу (ACOG / FIGO стандарт: відсікання викидів < 21 і > 45 днів, стійкість до зсувів)
        val averageCycleLength = when {
            validIntervals.size >= 3 -> {
                val sorted = validIntervals.sorted()
                if (sorted.size % 2 == 1) {
                    sorted[sorted.size / 2]
                } else {
                    val mid1 = sorted[sorted.size / 2 - 1]
                    val mid2 = sorted[sorted.size / 2]
                    ((mid1 + mid2) / 2.0).roundToInt()
                }
            }
            validIntervals.isNotEmpty() -> {
                validIntervals.average().roundToInt()
            }
            else -> {
                defaultCycleLength
            }
        }

        // 4. Тривалість менструації: медіанна тривалість кровотечі (за Flo — 5 днів, відсікання викидів)
        val periodDurations = mutableListOf<Int>()
        for (pair in sortedCycles) {
            val start = pair.first
            val end = pair.second.endDate?.let { parseDate(it) }
            if (end != null && !end.isBefore(start)) {
                val dur = ChronoUnit.DAYS.between(start, end).toInt() + 1
                if (dur in 2..10) {
                    periodDurations.add(dur)
                }
            }
        }

        val averagePeriodLength = when {
            periodDurations.size >= 3 -> {
                val sorted = periodDurations.sorted()
                if (sorted.size % 2 == 1) sorted[sorted.size / 2] else ((sorted[sorted.size / 2 - 1] + sorted[sorted.size / 2]) / 2.0).roundToInt()
            }
            periodDurations.isNotEmpty() -> {
                periodDurations.average().roundToInt().coerceIn(3, 9)
            }
            docs.isNotEmpty() -> {
                calculateAveragePeriodDuration(docs).roundToInt().coerceIn(3, 9)
            }
            else -> {
                defaultPeriodDuration
            }
        }

        // 5. Нерегулярність: якщо різниця між max і min за останні 6 місяців >= 8 днів -> isIrregular = true
        val latestDate = sortedCycles.lastOrNull()?.first
            ?: validCyclePairs.lastOrNull()?.first
            ?: LocalDate.now()
        val sixMonthsAgo = latestDate.minusMonths(6)
        val twelveMonthsAgo = latestDate.minusMonths(12)
        val recentIntervals = validCyclePairs.filter { it.first >= sixMonthsAgo }.map { it.second }
        val pastYearIntervals = validCyclePairs.filter { it.first >= twelveMonthsAgo }.map { it.second }

        val variabilitySource = if (recentIntervals.size >= 2) recentIntervals else validIntervals
        val variabilityDays = if (variabilitySource.isNotEmpty()) {
            (variabilitySource.max() - variabilitySource.min())
        } else 0

        val isIrregular = if (recentIntervals.size >= 2) {
            (recentIntervals.max() - recentIntervals.min()) >= 8
        } else if (validIntervals.size >= 3) {
            isCycleIrregular(validIntervals)
        } else {
            false
        }

        val analysisIntervals = when {
            recentIntervals.size >= 2 -> recentIntervals
            pastYearIntervals.size >= 2 -> pastYearIntervals
            validIntervals.isNotEmpty() -> validIntervals
            else -> emptyList()
        }

        val minCycle = if (analysisIntervals.isNotEmpty()) analysisIntervals.min() else averageCycleLength
        val maxCycle = if (analysisIntervals.isNotEmpty()) analysisIntervals.max() else averageCycleLength

        // 6. Лютеїнова фаза: індивідуальний розрахунок за підтвердженими овуляціями або клінічний стандарт 14 днів
        val recordedLutealPhases = mutableListOf<Int>()
        for (i in 0 until sortedCycles.size - 1) {
            val curStart = sortedCycles[i].first
            val nextStart = sortedCycles[i + 1].first
            val cycleDocs = docs.filter { doc ->
                parseDate(doc.date)?.let { it >= curStart && it < nextStart } == true
            }
            val ov = detectConfirmedOvulation(cycleDocs, curStart)
            if (ov != null && ov > curStart && ov < nextStart) {
                val luteal = ChronoUnit.DAYS.between(ov, nextStart).toInt()
                if (luteal in 10..17) {
                    recordedLutealPhases.add(luteal)
                }
            }
        }
        val lutealPhase = if (recordedLutealPhases.isNotEmpty()) {
            val sorted = recordedLutealPhases.sorted()
            sorted[sorted.size / 2]
        } else {
            standardLutealPhaseDays
        }

        return CycleMetrics(
            averageCycleLength = averageCycleLength,
            averagePeriodLength = averagePeriodLength,
            cycleVariabilityDays = variabilityDays,
            isIrregular = isIrregular,
            minCycleLength = minCycle,
            maxCycleLength = maxCycle,
            lutealPhaseLength = lutealPhase
        )
    }

    /**
     * Клінічний розрахунок овуляції й компактного фертильного вікна (Flo Health / Luteal Backward Calculation):
     * 1. Дата початку наступного циклу: nextPeriodStart = lastPeriodStart + averageCycleLength
 * 2. Зворотний відлік овуляції від кінця циклу: ovulationDate = nextPeriodStart - lutealPhaseLength
     * 3. Компактне вікно рівно в 7 днів: [ovulationDate - 5 .. ovulationDate + 1]
     */
    fun calculateAdaptiveFertilityWindow(
        lastPeriodStart: LocalDate,
        metrics: CycleMetrics
    ): Triple<LocalDate, LocalDate, LocalDate> {
        val nextPeriodStart = lastPeriodStart.plusDays(metrics.averageCycleLength.toLong())
        val peakOvulation = nextPeriodStart.minusDays(metrics.lutealPhaseLength.toLong())
        val fertStart = peakOvulation.minusDays(5)
        val fertEnd = peakOvulation.plusDays(1)
        return Triple(fertStart, fertEnd, peakOvulation)
    }

    fun calculateAdaptiveFertilityWindow(
        lastPeriodStart: LocalDate,
        metrics: CycleMetrics,
        isContraceptiveMode: Boolean
    ): Triple<LocalDate, LocalDate, LocalDate>? {
        if (isContraceptiveMode) return null
        return calculateAdaptiveFertilityWindow(lastPeriodStart, metrics)
    }

    /**
     * Перевантаження з перевіркою затримки циклу:
     * Якщо затримка перевищує 7 днів відносно очікуваної довжини циклу,
     * календарне ретроспективне вікно вважається недостовірним і повертається null.
     */
    fun calculateAdaptiveFertilityWindow(
        lastPeriodStart: LocalDate,
        metrics: CycleMetrics,
        targetDate: LocalDate,
        isContraceptiveMode: Boolean = false
    ): Triple<LocalDate, LocalDate, LocalDate>? {
        if (isContraceptiveMode) return null
        val delayDays = ChronoUnit.DAYS.between(lastPeriodStart, targetDate) - metrics.averageCycleLength
        if (delayDays > 7) {
            return null
        }
        return calculateAdaptiveFertilityWindow(lastPeriodStart, metrics)
    }

    /**
     * Градація ймовірності зачаття (Flo Chance of Pregnancy):
     * - 3–0 днів до піку (включно з днем овуляції): HIGH (Висока / Пік)
     * - 5–4 дні до піку: MEDIUM (Середня)
     * - 1 день після піку: LOW (Низька)
     * - Поза вікном: VERY_LOW (Низька)
     */
    fun calculatePregnancyChance(
        targetDate: LocalDate,
        peakOvulationDate: LocalDate,
        fertilityWindowStart: LocalDate,
        fertilityWindowEnd: LocalDate,
        cervicalMucus: String? = null
    ): PregnancyChance {
        val isFertile = isFertileMucus(cervicalMucus)

        if (targetDate < fertilityWindowStart || targetDate > fertilityWindowEnd) {
            return if (isFertile) PregnancyChance.MEDIUM else PregnancyChance.VERY_LOW
        }

        val daysToPeak = ChronoUnit.DAYS.between(targetDate, peakOvulationDate)
        return when {
            daysToPeak in 0..3 -> PregnancyChance.HIGH
            daysToPeak in 4..5 -> if (isFertile) PregnancyChance.HIGH else PregnancyChance.MEDIUM
            daysToPeak == -1L -> PregnancyChance.LOW
            else -> if (isFertile) PregnancyChance.MEDIUM else PregnancyChance.VERY_LOW
        }
    }

    /**
     * Пошук останнього старту менструації для будь-якої дати (включно з архівними 2021-2025 рр.) (Вимога 3).
     */
    fun findLastPeriodStart(
        targetDate: LocalDate,
        cycles: List<CycleEntity>,
        entries: List<DailyDocument> = emptyList()
    ): LocalDate? {
        val cycleStarts = cycles.mapNotNull { parseDate(it.startDate) }
            .filter { !it.isAfter(targetDate) }
        val entryStarts = extractPeriodStartDates(entries)
            .filter { !it.isAfter(targetDate) }
        return (cycleStarts + entryStarts).maxOrNull()
    }

    /**
     * Проєкція дат майбутніх менструацій і адаптивних фертильних вікон на N циклів уперед.
     */
    fun generateFuturePredictions(
        lastPeriodStart: LocalDate,
        metrics: CycleMetrics,
        cyclesAhead: Int = 3
    ): List<PredictedCycle> {
        val predictions = mutableListOf<PredictedCycle>()
        val cycleLen = metrics.averageCycleLength.toLong()
        val periodLen = (metrics.averagePeriodLength.toLong() - 1).coerceAtLeast(0)

        var prevCycleStart = lastPeriodStart
        for (i in 1..cyclesAhead) {
            val cycleStart = prevCycleStart.plusDays(cycleLen)
            val cycleEnd = cycleStart.plusDays(periodLen)
            val (fertStart, fertEnd, ovulation) = calculateAdaptiveFertilityWindow(cycleStart, metrics)

            predictions.add(
                PredictedCycle(
                    cycleIndex = i,
                    startDate = cycleStart,
                    endDate = cycleEnd,
                    ovulationDate = ovulation,
                    fertilityWindowStart = fertStart,
                    fertilityWindowEnd = fertEnd
                )
            )
            prevCycleStart = cycleStart
        }
        return predictions
    }

    /**
     * Фаза КОК строго за фактичною схемою приймання (B2-02).
     *
     * День упаковки відраховується від дати старту упаковки ([packStartDate]), а не від жорстко зашитого
     * циклу 21/7:
     * - `SCHEME_28_0` — усі дні упаковки гормональний захист (кровотечі відміни немає);
     * - `SCHEME_24_4` — дні 1..24 гормональний захист, 25..28 кровотеча відміни;
     * - `SCHEME_21_7` / `SCHEME_21_0` — дні 1..21 гормональний захист, 22..28 кровотеча відміни.
     */
    private fun resolveContraceptivePhase(
        regimen: CocRegimen,
        packStartDate: LocalDate,
        targetDate: LocalDate,
        entries: List<DailyDocument>
    ): CyclePhase {
        val targetDateStr = targetDate.format(DATE_FORMATTER)
        val targetDoc = entries.firstOrNull { it.date == targetDateStr }
        // Для безперервної схеми 28/0 кровотечі відміни немає взагалі: будь-яка кровотеча — проривна,
        // гормональний захист при цьому зберігається
        if (regimen != CocRegimen.SCHEME_28_0 && targetDoc != null && isPeriodDayEntry(targetDoc)) {
            return CyclePhase.WITHDRAWAL_BLEEDING
        }

        val daysFromStart = ChronoUnit.DAYS.between(packStartDate, targetDate)
        if (daysFromStart < 0) return CyclePhase.HORMONAL_PROTECTION

        // Для схем із перервою (21/0) повний цикл упаковки включає 7 днів без таблеток
        val cycleLength = if (regimen.hasBreakDays) regimen.activePills + 7 else regimen.totalPills
        val dayInPack = (daysFromStart % cycleLength).toInt() + 1

        return if (dayInPack <= regimen.activePills) {
            CyclePhase.HORMONAL_PROTECTION
        } else {
            CyclePhase.WITHDRAWAL_BLEEDING
        }
    }

    /**
     * Динамічний розрахунок поточної фази з урахуванням персоналізованих метрик і адаптивного вікна.
     */
    fun detectCurrentPhase(
        targetDate: LocalDate,
        lastPeriodStart: LocalDate,
        metrics: CycleMetrics,
        entries: List<DailyDocument> = emptyList(),
        isContraceptiveMode: Boolean = false,
        cocRegimen: CocRegimen = CocRegimen.SCHEME_21_7
    ): CyclePhase {
        if (isContraceptiveMode) {
            // Жодного хардкоду 21/7: фаза береться з реальної схеми користувачки (B2-02)
            return resolveContraceptivePhase(cocRegimen, lastPeriodStart, targetDate, entries)
        }

        val cycleDay = ChronoUnit.DAYS.between(lastPeriodStart, targetDate).toInt() + 1
        if (cycleDay < 1) {
            return CyclePhase.FOLLICULAR
        }

        val targetDateStr = targetDate.format(DATE_FORMATTER)
        val targetDoc = entries.firstOrNull { it.date == targetDateStr }
        val isPeriodToday = targetDoc != null && isPeriodDayEntry(targetDoc)

        // 1. Дні фактичної кровотечі - строго Менструальна фаза
        if (isPeriodToday) {
            return CyclePhase.MENSTRUAL
        }

        val periodEndEstimate = lastPeriodStart.plusDays(metrics.averagePeriodLength.toLong() - 1)

        // 2. Перевіряємо кровотечі в поточному циклі
        val periodDatesInCycle = entries
            .filter { isPeriodDayEntry(it) }
            .mapNotNull { parseDate(it.date) }
            .filter { !it.isBefore(lastPeriodStart) && !it.isAfter(targetDate) }
            .sorted()

        val lastBleedingDate = periodDatesInCycle.maxOrNull()
        val isBleedingActive = if (lastBleedingDate != null) {
            // Клінічне автозавершення: з наступного дня після останньої зафіксованої кровотечі
            // менструальна фаза вважається завершеною й переходить у фолікулярну
            !targetDate.isAfter(lastBleedingDate)
        } else {
            targetDate <= periodEndEstimate
        }

        if (isBleedingActive && targetDate <= periodEndEstimate) {
            return CyclePhase.MENSTRUAL
        }

        // Перевіряємо, чи є targetDate паузою всередині менструального епізоду (Split Bleeding)
        val allPeriodDatesInCycle = entries
            .filter { isPeriodDayEntry(it) }
            .mapNotNull { parseDate(it.date) }
            .filter { !it.isBefore(lastPeriodStart) }
            .sorted()

        val prevBleed = allPeriodDatesInCycle.filter { !it.isAfter(targetDate) }.maxOrNull()
        val nextBleed = allPeriodDatesInCycle.filter { it.isAfter(targetDate) }.minOrNull()

        val isSplitBleedingPause = prevBleed != null && nextBleed != null &&
                ChronoUnit.DAYS.between(prevBleed, nextBleed) - 1 <= MAX_MENSTRUAL_GAP_DAYS &&
                ChronoUnit.DAYS.between(lastPeriodStart, nextBleed) < MIN_CYCLE_LENGTH_DAYS &&
                ChronoUnit.DAYS.between(lastPeriodStart, targetDate) < MAX_MENSTRUAL_EPISODE_DAYS

        if (isSplitBleedingPause) {
            return CyclePhase.MENSTRUAL
        }

        // 3-4. Овуляція й затримка.
        // За підтвердженої овуляції очікувана менструація = овуляція + лютеїнова фаза,
        // тому фаза залишається LUTEAL до цієї дати (B2-04), навіть якщо середня довжина
        // циклу вже «вичерпана». За непідтвердженої овуляції працює календарна оцінка.
        val confirmedOvulation = detectConfirmedOvulation(entries, lastPeriodStart)
        val expectedNextCycleStart = if (confirmedOvulation != null) {
            confirmedOvulation.plusDays(metrics.lutealPhaseLength.toLong())
        } else {
            lastPeriodStart.plusDays(metrics.averageCycleLength.toLong())
        }
        if (targetDate >= expectedNextCycleStart) {
            return CyclePhase.DELAYED
        }

        // 5. Овуляторне вікно й фази
        val (fertStart, fertEnd, peakOv) = if (confirmedOvulation != null) {
            Triple(confirmedOvulation.minusDays(5), confirmedOvulation.plusDays(1), confirmedOvulation)
        } else {
            calculateAdaptiveFertilityWindow(lastPeriodStart, metrics)
        }

        return when {
            targetDate < fertStart -> CyclePhase.FOLLICULAR
            targetDate in fertStart..fertEnd -> {
                // Клінічне правило Flo: овуляторна фаза — це день піку овуляції.
                // Дні до піку у вікні зачаття належать до пізньої фолікулярної фази (за винятком дня піку ЛГ).
                val isPositiveLhToday = entries.any { doc ->
                    parseDate(doc.date) == targetDate && (doc.ovulationTestResult == "+" ||
                    doc.ovulationTestResult?.equals("POSITIVE", ignoreCase = true) == true)
                }
                if (targetDate == peakOv || (confirmedOvulation != null && targetDate == confirmedOvulation) || isPositiveLhToday) {
                    CyclePhase.OVULATORY
                } else if (targetDate > peakOv) {
                    CyclePhase.LUTEAL
                } else {
                    CyclePhase.FOLLICULAR
                }
            }
            targetDate < expectedNextCycleStart -> CyclePhase.LUTEAL
            else -> CyclePhase.DELAYED
        }
    }

    /**
     * Побудова незмінної календарної розмітки для місяця/тижня.
     * Не залежить від вибраного дня (selectedDate), гарантуючи стабільність інтерфейсу.
     */
    fun calculateCalendarMarkup(
        cycles: List<CycleEntity>,
        docs: List<DailyDocument>,
        metrics: CycleMetrics,
        today: LocalDate = LocalDate.now(),
        cyclesAhead: Int = 6
    ): CalendarMarkup {
        val loggedPeriods = mutableSetOf<LocalDate>()
        val predictedPeriods = mutableSetOf<LocalDate>()
        val ovulationDates = mutableSetOf<LocalDate>()
        val fertileDates = mutableSetOf<LocalDate>()
        val confirmedOvulationDates = mutableSetOf<LocalDate>()

        // 1. Дні менструації з документів (кешуємо розібрані дати один раз)
        val parsedDocsWithDates = docs.mapNotNull { doc ->
            parseDate(doc.date)?.let { date -> date to doc }
        }

        for ((date, doc) in parsedDocsWithDates) {
            if (isPeriodDayEntry(doc)) {
                loggedPeriods.add(date)
            }
        }

        // 2. Менструації з підтверджених сутностей циклів (наприклад, факт з 22 по 26 травня 2026)
        val sortedCycles = cycles.mapNotNull { cycle ->
            parseDate(cycle.startDate)?.let { it to cycle }
        }.sortedBy { it.first }

        for (pair in sortedCycles) {
            val start = pair.first
            if (!start.isAfter(today)) {
                val periodDuration = metrics.averagePeriodLength.coerceIn(3, 7)
                val periodEnd = start.plusDays(periodDuration.toLong() - 1)
                val limit = if (periodEnd.isAfter(today)) today else periodEnd
                // Прогноз днів менструації вимикають лише документи з даними про кровотечу.
                // Порожній запис (вода, настрій, сон) не повинен перетворювати менструацію в 1 день (B2-15).
                val hasBleedingDataInWindow = parsedDocsWithDates.any { (date, doc) ->
                    date >= start && date <= periodEnd && hasBleedingRelatedData(doc)
                }
                if (!hasBleedingDataInWindow) {
                    var d = start
                    while (!d.isAfter(limit)) {
                        loggedPeriods.add(d)
                        d = d.plusDays(1)
                    }
                } else {
                    val docAtStart = parsedDocsWithDates.firstOrNull { it.first == start }?.second
                    if (docAtStart == null || isPeriodDayEntry(docAtStart)) {
                        loggedPeriods.add(start)
                    }
                }
            }

            // Межі циклу: не обрізаємо пошук овуляції кінцем менструації з Flo/хмари (B2-14).
            // Пріоритет — наступний старт циклу; інакше endDate (лише якщо це реальний кінець циклу),
            // інакше розрахункова довжина циклу.
            val nextCycleStart = sortedCycles.map { it.first }.firstOrNull { it.isAfter(start) }
            val rawEndDate = pair.second.endDate?.let { parseDate(it) }
            val isPeriodEndSemantics = rawEndDate != null && rawEndDate.isBefore(start.plusDays(15))
            val cycleEnd = when {
                nextCycleStart != null -> nextCycleStart
                rawEndDate != null && !isPeriodEndSemantics -> rawEndDate.plusDays(1)
                else -> start.plusDays(metrics.averageCycleLength.toLong())
            }
            val cycleDocs = parsedDocsWithDates
                .filter { (date, _) -> date >= start && date < cycleEnd }
                .map { it.second }
            val confirmedOv = detectConfirmedOvulation(cycleDocs, start, nextCycleStart = nextCycleStart)
            if (confirmedOv != null) {
                confirmedOvulationDates.add(confirmedOv)
            }
            val isCurrentActiveCycle = !start.isAfter(today) && sortedCycles.none { it.first > start && !it.first.isAfter(today) }
            val isDelayed = isCurrentActiveCycle && today >= start.plusDays(metrics.averageCycleLength.toLong())

            if (isDelayed && confirmedOv == null) {
                // За затримки без підтвердженої овуляції фертильне вікно НЕ закривається!
                // Усі дні від початку розрахункового фертильного вікна до сьогоднішнього дня позначаються як потенційно фертильні
                val (fertStart, _, _) = calculateAdaptiveFertilityWindow(start, metrics)
                var fd = fertStart
                while (!fd.isAfter(today)) {
                    if (!loggedPeriods.contains(fd)) {
                        fertileDates.add(fd)
                    }
                    fd = fd.plusDays(1)
                }
                continue
            }

            val (fertStart, fertEnd, peakOv) = if (confirmedOv != null) {
                Triple(confirmedOv.minusDays(5), confirmedOv.plusDays(1), confirmedOv)
            } else {
                calculateAdaptiveFertilityWindow(start, metrics)
            }
            if (confirmedOv != null || !isCurrentActiveCycle || peakOv.isAfter(today)) {
                ovulationDates.add(peakOv)
            }
            var fd = fertStart
            while (!fd.isAfter(fertEnd)) {
                if (!loggedPeriods.contains(fd)) {
                    fertileDates.add(fd)
                }
                fd = fd.plusDays(1)
            }
        }

        val lastCycleStart = findLastPeriodStart(today, cycles, docs)
            ?: sortedCycles.lastOrNull()?.first?.takeIf { !it.isAfter(today) }

        if (lastCycleStart != null) {
            // 3.1. Прогноз днів менструації поточного активного циклу (Flo-style):
            // Залишкові незалоговані дні поточної менструації до досягнення середньої тривалості
            val currentPeriodDuration = metrics.averagePeriodLength.coerceIn(3, 7)
            val currentPeriodEnd = lastCycleStart.plusDays(currentPeriodDuration.toLong() - 1)
            var curD: LocalDate = lastCycleStart
            while (!curD.isAfter(currentPeriodEnd)) {
                if (!loggedPeriods.contains(curD)) {
                    predictedPeriods.add(curD)
                }
                curD = curD.plusDays(1)
            }

        // Якщо поточний активний цикл ще не завершено (немає в sortedCycles), розраховуємо його овуляцію й фертильне вікно
        val hasCurrentCycleInSorted = sortedCycles.any { it.first == lastCycleStart }
        val latestCycleDocs = parsedDocsWithDates
            .filter { (date, _) -> date >= lastCycleStart }
            .map { it.second }
        val latestConfirmedOv = detectConfirmedOvulation(latestCycleDocs, lastCycleStart)
        if (latestConfirmedOv != null) {
            confirmedOvulationDates.add(latestConfirmedOv)
        }
        val isLatestCycleDelayed = lastCycleStart <= today && today >= lastCycleStart.plusDays(metrics.averageCycleLength.toLong())

        if (!hasCurrentCycleInSorted) {
            if (isLatestCycleDelayed && latestConfirmedOv == null) {
                // За затримки без підтвердженої овуляції фертильне вікно залишається відкритим
                val (fertStart, _, _) = calculateAdaptiveFertilityWindow(lastCycleStart, metrics)
                var fd = fertStart
                while (!fd.isAfter(today)) {
                    if (!loggedPeriods.contains(fd)) {
                        fertileDates.add(fd)
                    }
                    fd = fd.plusDays(1)
                }
            } else {
                val (fertStart, fertEnd, peakOv) = if (latestConfirmedOv != null) {
                    Triple(latestConfirmedOv.minusDays(5), latestConfirmedOv.plusDays(1), latestConfirmedOv)
                } else {
                    calculateAdaptiveFertilityWindow(lastCycleStart, metrics)
                }
                if (latestConfirmedOv != null || peakOv.isAfter(today)) {
                    ovulationDates.add(peakOv)
                }
                var fd = fertStart
                while (!fd.isAfter(fertEnd)) {
                    if (!loggedPeriods.contains(fd)) {
                        fertileDates.add(fd)
                    }
                    fd = fd.plusDays(1)
                }
            }
        }

        if (!isLatestCycleDelayed || latestConfirmedOv != null) {
            val futureCycles = generateFuturePredictions(lastCycleStart, metrics, cyclesAhead = cyclesAhead)
            val periodDuration = metrics.averagePeriodLength.coerceIn(3, 7)
            for (pc in futureCycles) {
                var d = pc.startDate
                val periodEnd = pc.startDate.plusDays(periodDuration.toLong() - 1)
                while (!d.isAfter(periodEnd)) {
                    if (d.isAfter(today) && !loggedPeriods.contains(d)) {
                        predictedPeriods.add(d)
                    }
                    d = d.plusDays(1)
                }

                if (pc.ovulationDate.isAfter(today)) {
                    ovulationDates.add(pc.ovulationDate)
                }
                var fd = pc.fertilityWindowStart
                while (!fd.isAfter(pc.fertilityWindowEnd)) {
                    if (fd.isAfter(today) && !loggedPeriods.contains(fd) && !predictedPeriods.contains(fd)) {
                        fertileDates.add(fd)
                    }
                    fd = fd.plusDays(1)
                }
            }
        }
    }

        return CalendarMarkup(
            loggedPeriodDates = loggedPeriods,
            predictedPeriodDates = predictedPeriods,
            ovulationDates = ovulationDates,
            fertileDates = fertileDates,
            confirmedOvulationDates = confirmedOvulationDates
        )
    }

    /**
     * Зважене ковзне середнє (EMA-подібне): недавні цикли отримують більшу вагу.
     */
    fun calculateRollingAverageCycleLength(cycleLengths: List<Int>): Double {
        if (cycleLengths.isEmpty()) return defaultCycleLength.toDouble()
        val validLengths = cycleLengths.filter {
            it in MIN_PHYSIOLOGICAL_CYCLE.toInt()..MAX_PHYSIOLOGICAL_CYCLE.toInt()
        }.ifEmpty { cycleLengths }
        val relevantCycles = if (validLengths.size > 6) validLengths.takeLast(6) else validLengths

        var weightedSum = 0.0
        var totalWeight = 0.0
        for (i in relevantCycles.indices) {
            val weight = (i + 1).toDouble() // 1..N: останній цикл має найбільшу вагу
            weightedSum += relevantCycles[i] * weight
            totalWeight += weight
        }
        return if (totalWeight > 0) weightedSum / totalWeight else relevantCycles.average()
    }

    /**
     * Пошук підтвердженої овуляції в активному циклі за строгою ієрархією доказів (Hierarchy of Evidence):
     * 1. Пріоритет 1 (Прямий гормональний пік): позитивний експрес-тест на овуляцію (LH Surge: "+").
     *    Овуляція настає через 24-36 годин після піку ЛГ (testDate + 1 день).
     * 2. Пріоритет 2 (Симптомотермальний метод): адаптивне правило 3/6 для БТТ (Sensiplan),
     *    з валідацією за цервікальним слизом ("EGG_WHITE" / "WATERY").
     *    Овуляція = день напередодні першого підйому температури.
     * 3. Пріоритет 3 (Цервікальний слиз без БТТ): останній день фертильного слизу («День Пік») + 1 день.
     * 4. Пріоритет 4 (Календарне EMA): повертає null для подальшого календарного розрахунку.
     */
    fun detectConfirmedOvulation(
        entries: List<DailyDocument>,
        currentCycleStart: LocalDate,
        isContraceptiveMode: Boolean = false,
        nextCycleStart: LocalDate? = null
    ): LocalDate? {
        if (isContraceptiveMode) return null
        // Верхня межа сканування: наступний старт циклу. Без неї овуляція наступного
        // циклу приписується архівному (B2-03). Якщо межу не передано — визначаємо її
        // за календарними стартами менструацій усередині тих самих документів, відкидаючи «старти»
        // ближче 16 днів (це дні тієї самої менструації, а не новий цикл).
        val autoNextCycleStart = extractPeriodStartDates(entries).firstOrNull { candidate ->
            candidate.isAfter(currentCycleStart) &&
                ChronoUnit.DAYS.between(currentCycleStart, candidate) >= MIN_CYCLE_LENGTH_DAYS
        }
        val upperBoundExclusive = nextCycleStart ?: autoNextCycleStart
        val cycleEntries = entries
            .mapNotNull { doc -> parseDate(doc.date)?.let { date -> date to doc } }
            .filter { (date, _) -> !date.isBefore(currentCycleStart) && (upperBoundExclusive == null || date < upperBoundExclusive) }
            .sortedBy { it.first }

        if (cycleEntries.isEmpty()) return null

        // 1. Пріоритет 1 (Прямий гормональний пік): позитивний тест на овуляцію (LH Surge: "+")
        // Овуляція настає через 24-36 годин після піку ЛГ (testDate + 1 день)
        val positiveLhEntry = cycleEntries.firstOrNull { (_, doc) ->
            doc.ovulationTestResult == "+" ||
            doc.ovulationTestResult?.equals("POSITIVE", ignoreCase = true) == true
        }
        if (positiveLhEntry != null) {
            return positiveLhEntry.first.plusDays(1)
        }

        // 2. Пріоритет 2 (Симптомотермальний метод): адаптивне доказове правило 3/6 для БТТ (Sensiplan)
        // Виключаємо точки з перешкодами (isDisturbedBbt) з аналізу овуляторного зсуву
        val validBbtEntries = cycleEntries.filter { (_, doc) ->
            doc.bbt != null && doc.bbt!! in 35.0..38.0 && !isDisturbedBbt(doc)
        }
        val thermalShift = findThermalShift(validBbtEntries)
        if (thermalShift != null) {
            return thermalShift.ovulationDate
        }

        // 3. Пріоритет 3 (Цервікальний слиз без БТТ): "День Пік" + 3 наступні дні сухості/нефертильного слизу (Sensiplan Peak Day Rule)
        // Peak Day — це ретроспективний діагноз: останній день високофертильного слизу,
        // після якого зафіксовано мінімум 3 послідовні дні сухості або нефертильного слизу.
        // Документи дедуплікуються за календарною датою: дублікати однієї дати (злиття локальних
        // і хмарних даних) не повинні закривати правило «3 сухих дні» за 2 дні (B2-23).
        val uniqueEntriesByDate = cycleEntries.associateBy { it.first }
        val fertileMucusEntries = uniqueEntriesByDate.values.filter { (_, doc) -> isFertileMucus(doc.cervicalMucus) }
            .sortedBy { it.first }
        if (fertileMucusEntries.isNotEmpty()) {
            for (candidate in fertileMucusEntries.asReversed()) {
                val peakDate = candidate.first
                val d1 = peakDate.plusDays(1)
                val d2 = peakDate.plusDays(2)
                val d3 = peakDate.plusDays(3)
                val postPeakDates = uniqueEntriesByDate.keys.filter { it in d1..d3 }
                val noMoreFertileAfter = uniqueEntriesByDate.values.none {
                    it.first > peakDate && isFertileMucus(it.second.cervicalMucus)
                }
                val postPeakAllDry = postPeakDates.all { date ->
                    !isFertileMucus(uniqueEntriesByDate[date]?.second?.cervicalMucus)
                }
                if (postPeakDates.size >= 3 && postPeakAllDry && noMoreFertileAfter) {
                    return peakDate.plusDays(1)
                }
            }
        }

        return null
    }

    /**
     * Перевірка, чи є тип слизу фертильним (EGG_WHITE або WATERY).
     */
    fun isFertileMucus(mucusStr: String?, isContraceptiveMode: Boolean = false): Boolean {
        if (isContraceptiveMode || mucusStr.isNullOrBlank()) return false
        val trimmed = mucusStr.trim()
        if (trimmed.equals("Eggwhite", ignoreCase = true) ||
            trimmed.equals("Egg white", ignoreCase = true) ||
            trimmed.equals("EGG_WHITE", ignoreCase = true) ||
            trimmed.equals("WATERY", ignoreCase = true)) {
            return true
        }
        val type = com.bileneret.cycletracker.data.model.log.CervicalMucusType.fromValue(mucusStr)
        return type == com.bileneret.cycletracker.data.model.log.CervicalMucusType.EGG_WHITE ||
               type == com.bileneret.cycletracker.data.model.log.CervicalMucusType.WATERY
    }

    /**
     * Витяг відсортованих дат із фертильним слизом поточного циклу.
     */
    fun extractFertileMucusDates(
        entries: List<DailyDocument>,
        currentCycleStart: LocalDate,
        isContraceptiveMode: Boolean = false
    ): List<LocalDate> {
        if (isContraceptiveMode) return emptyList()
        return entries
            .mapNotNull { doc -> parseDate(doc.date)?.let { date -> date to doc } }
            .filter { (date, doc) -> !date.isBefore(currentCycleStart) && isFertileMucus(doc.cervicalMucus, isContraceptiveMode) }
            .map { it.first }
            .sorted()
    }

    /**
     * Розрахунок ймовірності зачаття на задану дату з урахуванням типу цервікального слизу.
     */
    fun calculateFertilityProbability(
        today: LocalDate,
        ovulationDate: LocalDate,
        todayMucus: String? = null
    ): FertilityProbability {
        val mucusType = com.bileneret.cycletracker.data.model.log.CervicalMucusType.fromValue(todayMucus)
        if (mucusType == com.bileneret.cycletracker.data.model.log.CervicalMucusType.EGG_WHITE) {
            return FertilityProbability.PEAK
        }
        if (mucusType == com.bileneret.cycletracker.data.model.log.CervicalMucusType.WATERY) {
            return FertilityProbability.HIGH
        }

        val daysToOvulation = ChronoUnit.DAYS.between(today, ovulationDate)
        return when {
            daysToOvulation in 0L..1L -> FertilityProbability.PEAK
            daysToOvulation in 2L..3L -> FertilityProbability.HIGH
            daysToOvulation in 4L..5L || daysToOvulation == -1L -> FertilityProbability.MEDIUM
            else -> FertilityProbability.LOW
        }
    }

    fun calculateFertilityProbability(
        today: LocalDate,
        ovulationDate: LocalDate
    ): FertilityProbability = calculateFertilityProbability(today, ovulationDate, null)

    fun extractPeriodStartDates(entries: List<DailyDocument>): List<LocalDate> {
        val periodDates = entries
            .filter { isPeriodDayEntry(it) }
            .mapNotNull { parseDate(it.date) }
            .sorted()

        if (periodDates.isEmpty()) return emptyList()

        val startDates = mutableListOf<LocalDate>()
        var currentEpisodeStart = periodDates.first()
        var lastDateInEpisode = currentEpisodeStart

        startDates.add(currentEpisodeStart)

        for (i in 1 until periodDates.size) {
            val date = periodDates[i]
            val dryGap = ChronoUnit.DAYS.between(lastDateInEpisode, date) - 1
            val daysFromCycleStart = ChronoUnit.DAYS.between(currentEpisodeStart, date)
            if (dryGap > MAX_MENSTRUAL_GAP_DAYS) {
                if (daysFromCycleStart >= MIN_CYCLE_LENGTH_DAYS) {
                    currentEpisodeStart = date
                    startDates.add(currentEpisodeStart)
                    lastDateInEpisode = date
                }
            } else {
                lastDateInEpisode = date
            }
        }

        return startDates
    }

    fun calculateHistoricalCycleLengths(periodStarts: List<LocalDate>): List<Int> {
        if (periodStarts.size < 2) return emptyList()
        val lengths = mutableListOf<Int>()
        for (i in 0 until periodStarts.size - 1) {
            val length = ChronoUnit.DAYS.between(periodStarts[i], periodStarts[i + 1]).toInt()
            if (length in MIN_PHYSIOLOGICAL_CYCLE..MAX_PHYSIOLOGICAL_CYCLE) {
                lengths.add(length)
            }
        }
        return lengths
    }

    fun calculateAveragePeriodDuration(entries: List<DailyDocument>): Double {
        val periodDates = entries
            .filter { isPeriodDayEntry(it) }
            .mapNotNull { parseDate(it.date) }
            .sorted()

        if (periodDates.isEmpty()) return defaultPeriodDuration.toDouble()

        val episodeLengths = mutableListOf<Int>()
        var currentEpisodeLength = 1
        var lastDate = periodDates.first()

        for (i in 1 until periodDates.size) {
            val date = periodDates[i]
            val dryGap = ChronoUnit.DAYS.between(lastDate, date) - 1
            if (dryGap <= MAX_MENSTRUAL_GAP_DAYS) {
                currentEpisodeLength += (dryGap + 1).toInt()
            } else {
                episodeLengths.add(currentEpisodeLength)
                currentEpisodeLength = 1
            }
            lastDate = date
        }
        episodeLengths.add(currentEpisodeLength)

        val effectiveEpisodes = if (episodeLengths.size == 1 && episodeLengths[0] < defaultPeriodDuration) {
            listOf(defaultPeriodDuration)
        } else {
            episodeLengths
        }

        return effectiveEpisodes.average().coerceIn(3.0, 9.0)
    }

    fun detectCurrentPhase(
        today: LocalDate,
        lastPeriodStart: LocalDate,
        avgPeriodDuration: Double,
        predictedNextCycleStart: LocalDate,
        fertilityStart: LocalDate,
        fertilityEnd: LocalDate,
        isPeriodToday: Boolean,
        entries: List<DailyDocument> = emptyList(),
        isContraceptiveMode: Boolean = false,
        cocRegimen: CocRegimen = CocRegimen.SCHEME_21_7
    ): CyclePhase {
        if (isContraceptiveMode) {
            // Фаза КОК за реальною схемою користувачки (B2-02), а не за хардкодом 21/7
            return resolveContraceptivePhase(cocRegimen, lastPeriodStart, today, entries)
        }

        // 1. Дні фактичної кровотечі - строго Менструальна фаза
        if (isPeriodToday) {
            return CyclePhase.MENSTRUAL
        }

        // 2. Перевищення очікуваної дати початку циклу без кровотечі - Затримка
        if (today >= predictedNextCycleStart) {
            return CyclePhase.DELAYED
        }

        // 3. Аналіз зафіксованих логів кровотечі поточного циклу
        val periodEntriesInCycle = entries.filter {
            isPeriodDayEntry(it) && parseDate(it.date)?.let { d -> !d.isBefore(lastPeriodStart) && !d.isAfter(today) } == true
        }
        val lastBleedingDate = periodEntriesInCycle.mapNotNull { parseDate(it.date) }.maxOrNull()

        // Перевіряємо, чи є today паузою всередині менструального епізоду (Split Bleeding)
        val allPeriodDatesInCycle = entries
            .filter { isPeriodDayEntry(it) }
            .mapNotNull { parseDate(it.date) }
            .filter { !it.isBefore(lastPeriodStart) }
            .sorted()

        val prevBleed = allPeriodDatesInCycle.filter { !it.isAfter(today) }.maxOrNull()
        val nextBleed = allPeriodDatesInCycle.filter { it.isAfter(today) }.minOrNull()

        val isSplitBleedingPause = prevBleed != null && nextBleed != null &&
                ChronoUnit.DAYS.between(prevBleed, nextBleed) - 1 <= MAX_MENSTRUAL_GAP_DAYS &&
                ChronoUnit.DAYS.between(lastPeriodStart, nextBleed) < MIN_CYCLE_LENGTH_DAYS &&
                ChronoUnit.DAYS.between(lastPeriodStart, today) < MAX_MENSTRUAL_EPISODE_DAYS

        if (isSplitBleedingPause) {
            return CyclePhase.MENSTRUAL
        }

        // 4. Клінічне автозавершення: з наступного дня після останньої зафіксованої кровотечі
        // менструальна фаза вважається завершеною й переходить у фолікулярну
        val bleedingEnded = when {
            lastBleedingDate != null -> today.isAfter(lastBleedingDate)
            entries.any { it.date == today.format(DATE_FORMATTER) && !isPeriodDayEntry(it) } -> true
            else -> {
                // Холодний старт без записів (лише профіль)
                val daysSinceStart = ChronoUnit.DAYS.between(lastPeriodStart, today)
                daysSinceStart >= avgPeriodDuration.roundToLong()
            }
        }

        if (!bleedingEnded && !today.isBefore(lastPeriodStart)) {
            val daysSinceStart = ChronoUnit.DAYS.between(lastPeriodStart, today)
            if (daysSinceStart in 0 until avgPeriodDuration.roundToLong()) {
                return CyclePhase.MENSTRUAL
            }
        }

        val cycleDay = ChronoUnit.DAYS.between(lastPeriodStart, today).toInt() + 1

        // 5. Овуляторна фаза (фертильне вікно) - у перші 5 днів циклу клінічно неможлива
        if (!today.isBefore(fertilityStart) && !today.isAfter(fertilityEnd)) {
            if (cycleDay > 5) {
                val confirmedOvulation = detectConfirmedOvulation(entries, lastPeriodStart)
                val peakOv = confirmedOvulation ?: fertilityEnd.minusDays(1)
                val isPositiveLhToday = entries.any { doc ->
                    parseDate(doc.date) == today && (doc.ovulationTestResult == "+" ||
                    doc.ovulationTestResult?.equals("POSITIVE", ignoreCase = true) == true)
                }
                return when {
                    today == peakOv || isPositiveLhToday -> CyclePhase.OVULATORY
                    today > peakOv -> CyclePhase.LUTEAL
                    else -> CyclePhase.FOLLICULAR
                }
            }
        }

        // 6. Фолікулярна фаза (від закінчення менструації до овуляторного вікна)
        if (today.isBefore(fertilityStart) || cycleDay <= 5) {
            return CyclePhase.FOLLICULAR
        }

        // 7. Лютеїнова фаза (від овуляції до наступної менструації)
        return CyclePhase.LUTEAL
    }

    fun detectCurrentPhase(
        today: LocalDate,
        lastPeriodStart: LocalDate,
        avgPeriodDuration: Double,
        predictedNextCycleStart: LocalDate,
        fertilityStart: LocalDate,
        fertilityEnd: LocalDate,
        isPeriodToday: Boolean,
        isContraceptiveMode: Boolean
    ): CyclePhase = detectCurrentPhase(
        today, lastPeriodStart, avgPeriodDuration, predictedNextCycleStart,
        fertilityStart, fertilityEnd, isPeriodToday, emptyList(), isContraceptiveMode
    )

    fun detectCurrentPhase(
        today: LocalDate,
        lastPeriodStart: LocalDate,
        avgPeriodDuration: Double,
        predictedNextCycleStart: LocalDate,
        fertilityStart: LocalDate,
        fertilityEnd: LocalDate,
        isPeriodToday: Boolean
    ): CyclePhase = detectCurrentPhase(
        today, lastPeriodStart, avgPeriodDuration, predictedNextCycleStart,
        fertilityStart, fertilityEnd, isPeriodToday, emptyList(), false
    )

    fun isCycleIrregular(cycleLengths: List<Int>): Boolean {
        if (cycleLengths.size < 3) return false
        val max = cycleLengths.maxOrNull() ?: return false
        val min = cycleLengths.minOrNull() ?: return false
        // ACOG: нерегулярність — варіація БІЛЬШЕ 7 днів (рівно 7 — варіант норми), B2-33
        if ((max - min) > 7) return true
        // Статистичний критерій вводиться лише на достатній вибірці (n >= 6),
        // інакше стандартне відхилення на 3 циклах нестабільне
        if (cycleLengths.size < 6) return false

        val mean = cycleLengths.average()
        val sumSquaredDiffs = cycleLengths.sumOf { (it - mean) * (it - mean) }
        val sampleVariance = sumSquaredDiffs / (cycleLengths.size - 1)
        val sampleStdDev = sqrt(sampleVariance)

        return sampleStdDev > 3.0
    }

    private fun isPeriodToday(entries: List<DailyDocument>, today: LocalDate): Boolean {
        val todayStr = today.format(DATE_FORMATTER)
        return entries.any { it.date == todayStr && isPeriodDayEntry(it) }
    }

    fun isPeriodDayEntry(doc: DailyDocument): Boolean {
        return if (doc.flowIntensity.isNotBlank()) {
            // Єдиний предикат: SPOTTING / "NONE" / «кровотечі немає» ніколи не є менструацією,
            // навіть якщо в legacy-документі залишився застарілий прапорець isPeriodDay = true
            BleedingIntensity.fromValue(doc.flowIntensity).isPeriod
        } else {
            doc.isPeriodDay
        }
    }

    /**
     * Чи є в документі дані про кровотечу (прапорець або явна інтенсивність).
     * Потрібен, щоб записи лише про воду/настрій/сон не вимикали прогноз менструації (B2-15).
     */
    private fun hasBleedingRelatedData(doc: DailyDocument): Boolean =
        doc.isPeriodDay || doc.flowIntensity.isNotBlank()

    /**
     * Фільтрація перешкод вимірювання БТТ (Sensiplan Outlier Filtering).
     * Повертає true, якщо вимірювання було здійснено за нетипових умов:
     * виставлено явний прапорець isDisturbedTemp або у факторах зсуву зафіксовано
     * об'єктивні перешкоди: "нічна зміна", "алкоголь", "безсоння", "пізній підйом", "хвороба/жар".
     *
     * ВАЖЛИВО (B2-31): звичайні симптоми дня (зокрема тег «стрес») НЕ вимикають Sensiplan 3/6 —
     * інакше користувачка, яка регулярно відмічає стрес, назавжди втрачає термічне підтвердження овуляції.
     */
    fun isDisturbedBbt(doc: DailyDocument): Boolean {
        if (doc.isDisturbedTemp) return true
        if (doc.bbt != null && doc.bbt!! >= 38.0) return true
        val disturbanceKeywords = listOf(
            "нічна зміна",
            "night shift",
            "алкоголь",
            "alcohol",
            "hangover",
            "похмілля",
            "безсоння",
            "insomnia",
            "недосип",
            "lack of sleep",
            "пізній підйом",
            "late awakening",
            "хвороба",
            "illness",
            "лихоманк",
            "жар",
            "fever",
            "застуда",
            "cold"
        )
        // Оцінюються лише фактори зсуву (shiftFactors), а не повсякденні симптоми дня
        return doc.shiftFactors.any { factor ->
            val lower = factor.lowercase().trim()
            disturbanceKeywords.any { kw -> lower.contains(kw) }
        }
    }

    data class ThermalShiftResult(
        val shiftDate: LocalDate,
        val highestBaseline: Double,
        val ovulationDate: LocalDate
    )

    /**
     * Пошук першого підтвердженого овуляторного термічного зсуву за правилом Sensiplan 3/6.
     * Базис: строго 6 вимірювань низької температури, безпосередньо перед першим днем підйому.
     * Безперервність базису: діапазон дат 6 вимірювань не повинен перевищувати 8 календарних днів.
     * Зсув: 3 послідовні вимірювання вище максимуму базису (coverline).
     * Контрольна 3-тя точка обов'язково має бути >= coverline + 0.20°C (з машинною точністю 1e-4).
     * Обробка винятків Sensiplan 1 (3-тя точка < +0.20) і 2 (одне падіння) з 4-ю контрольною точкою.
     */
    fun findThermalShift(
        validBbtEntries: List<Pair<LocalDate, DailyDocument>>,
        isContraceptiveMode: Boolean = false
    ): ThermalShiftResult? {
        if (isContraceptiveMode) return null
        // Порядок входу не повинен впливати на Sensiplan 3/6: CycleDao.getAllDailies() віддає ORDER BY date DESC
        val sortedEntries = validBbtEntries.sortedBy { it.first }
        if (sortedEntries.size < 9) return null
        val eps = 1e-4

        for (i in 6 until sortedEntries.size) {
            val baselineEntries = sortedEntries.subList(i - 6, i)
            val baselineTemps = baselineEntries.mapNotNull { it.second.bbt }
            if (baselineTemps.size != 6) continue

            // Валідація безперервності 6 базових днів (не більше 8 днів між першим і останнім вимірюванням)
            val baselineSpanDays = ChronoUnit.DAYS.between(baselineEntries.first().first, baselineEntries.last().first)
            if (baselineSpanDays > 8) continue

            // Стрибок має безпосередньо йти за базисом (не більше 2 днів від останнього базового)
            val dayGapToShift = ChronoUnit.DAYS.between(baselineEntries.last().first, sortedEntries[i].first)
            if (dayGapToShift > 2) continue

            val highestBaseline = baselineTemps.maxOrNull() ?: continue

            // Перевіряємо 3 точки зсуву
            if (i + 3 > sortedEntries.size) break
            val next3Entries = sortedEntries.subList(i, i + 3)
            val next3Temps = next3Entries.mapNotNull { it.second.bbt }
            if (next3Temps.size < 3) continue

            val highSpanDays = ChronoUnit.DAYS.between(next3Entries.first().first, next3Entries.last().first)
            if (highSpanDays > 3) continue

            val t1 = next3Temps[0]
            val t2 = next3Temps[1]
            val t3 = next3Temps[2]

            // Стандартне правило Sensiplan:
            // Усі 3 точки СТРОГО вище лінії прикриття (рівність не вважається підйомом, B2-06),
            // і 3-тя точка >= лінії прикриття + 0.20°C
            val standardRule = t1 > highestBaseline + eps &&
                t2 > highestBaseline + eps &&
                t3 > highestBaseline + eps &&
                t3 >= highestBaseline + 0.20 - eps

            if (standardRule) {
                val shiftDate = sortedEntries[i].first
                return ThermalShiftResult(
                    shiftDate = shiftDate,
                    highestBaseline = highestBaseline,
                    ovulationDate = shiftDate.minusDays(1)
                )
            }

            // Виняток 1 Sensiplan:
            // Усі 3 точки вище лінії прикриття, але 3-тя точка не досягла +0.20°C.
            // Потрібна 4-та контрольна точка, яка також має бути строго вище лінії прикриття.
            if (t1 > highestBaseline + eps && t2 > highestBaseline + eps && t3 > highestBaseline + eps) {
                if (i + 4 <= sortedEntries.size) {
                    val p4Entry = sortedEntries[i + 3]
                    val t4 = p4Entry.second.bbt
                    val span4Days = ChronoUnit.DAYS.between(next3Entries.first().first, p4Entry.first)
                    if (t4 != null && span4Days <= 4 && t4 > highestBaseline + eps) {
                        val shiftDate = sortedEntries[i].first
                        return ThermalShiftResult(
                            shiftDate = shiftDate,
                            highestBaseline = highestBaseline,
                            ovulationDate = shiftDate.minusDays(1)
                        )
                    }
                }
            }

            // Виняток 2 Sensiplan:
            // Одна з перших двох точок впала на або нижче лінії прикриття,
            // але 3-тя вище. Потрібна 4-та точка, і вона має бути >= coverline + 0.20°C.
            val dropCount = (if (t1 <= highestBaseline + eps) 1 else 0) + (if (t2 <= highestBaseline + eps) 1 else 0)
            if (dropCount == 1 && t3 > highestBaseline + eps) {
                if (i + 4 <= sortedEntries.size) {
                    val p4Entry = sortedEntries[i + 3]
                    val t4 = p4Entry.second.bbt
                    val span4Days = ChronoUnit.DAYS.between(next3Entries.first().first, p4Entry.first)
                    if (t4 != null && span4Days <= 4 && t4 >= highestBaseline + 0.20 - eps) {
                        val shiftDate = sortedEntries[i].first
                        return ThermalShiftResult(
                            shiftDate = shiftDate,
                            highestBaseline = highestBaseline,
                            ovulationDate = shiftDate.minusDays(1)
                        )
                    }
                }
            }
        }
        return null
    }

    /**
     * Підготовка моделі даних для інтерактивного двофазного графіка БТТ.
     * Сортує вимірювання поточного циклу за датою, розмічає викиди (isDisturbedBbt),
     * знаходить лінію прикриття (coverline) за 6 базовими точками перед термічним стрибком,
     * і визначає день овуляції.
     */
    fun prepareBbtChartModel(
        entries: List<DailyDocument>,
        cycleStart: LocalDate,
        today: LocalDate = LocalDate.now()
    ): BbtChartModel {
        val cycleEntries = entries
            .mapNotNull { doc -> parseDate(doc.date)?.let { date -> date to doc } }
            .filter { (date, doc) -> !date.isBefore(cycleStart) && !date.isAfter(today) && doc.bbt != null && doc.bbt!! in 34.0..42.0 }
            .sortedBy { it.first }

        if (cycleEntries.isEmpty()) {
            return BbtChartModel(
                points = emptyList(),
                coverline = null,
                ovulationDay = null,
                minTemp = 35.0,
                maxTemp = 38.5
            )
        }

        val validEntries = cycleEntries.filter { !isDisturbedBbt(it.second) }
        val shiftResult = findThermalShift(validEntries)

        val points = cycleEntries.map { (date, doc) ->
            val day = ChronoUnit.DAYS.between(cycleStart, date).toInt() + 1
            val outlier = isDisturbedBbt(doc)
            val postShift = if (shiftResult != null) !date.isBefore(shiftResult.shiftDate) else false
            BbtPoint(
                date = date,
                cycleDay = day,
                temp = doc.bbt!!,
                isOutlier = outlier,
                isPostShift = postShift
            )
        }

        val ovulationDay = shiftResult?.let {
            ChronoUnit.DAYS.between(cycleStart, it.ovulationDate).toInt() + 1
        }

        val minTempCalculated = minOf(35.0, (points.minOfOrNull { it.temp } ?: 36.2) - 0.2)
        val maxTempCalculated = maxOf(38.5, (points.maxOfOrNull { it.temp } ?: 37.2) + 0.2)

        return BbtChartModel(
            points = points,
            coverline = shiftResult?.highestBaseline,
            ovulationDay = ovulationDay,
            minTemp = minTempCalculated,
            maxTemp = maxTempCalculated
        )
    }

    /**
     * Розрахунок агрегованих трендових метрик за завершеними історичними циклами.
     * Виключає активний (незавершений) цикл.
     * Лютеїнову фазу й овуляцію розраховує строго за циклами з підтвердженим стрибком БТТ або тестом ЛГ.
     */
    fun calculateCycleTrendMetrics(
        cycles: List<CycleEntity>,
        docs: List<DailyDocument> = emptyList()
    ): CycleTrendMetrics {
        val sortedCycles = cycles.mapNotNull { cycle ->
            parseDate(cycle.startDate)?.let { it to cycle }
        }.sortedBy { it.first }

        val completedCycles = mutableListOf<Pair<LocalDate, CycleEntity>>()
        val completedLengths = mutableListOf<Int>()

        if (sortedCycles.isNotEmpty()) {
            for (i in sortedCycles.indices) {
                val (startDate, cycle) = sortedCycles[i]
                if (i < sortedCycles.size - 1) {
                    val nextStart = sortedCycles[i + 1].first
                    val calculatedLen = ChronoUnit.DAYS.between(startDate, nextStart).toInt()
                    // Реальні закриті історичні цикли (включно з клінічними довгими циклами при СПКЯ/олігоменореї).
                    // Якщо cycleLength == null (наприклад, пропуск ведення у FloDataParser > 90 дн.), виключаємо аномальний геп.
                    val len = cycle.cycleLength ?: calculatedLen.takeIf { it in 18..90 }
                    if (len != null && len >= MIN_PHYSIOLOGICAL_CYCLE) {
                        completedCycles.add(startDate to cycle.copy(cycleLength = len))
                        completedLengths.add(len)
                    }
                } else {
                    // Останній цикл у списку:
                    // Завершеним вважається ЛИШЕ якщо в нього явно задано endDate і cycleLength (закритий цикл).
                    // Якщо endDate == null або cycleLength == null — це поточний незавершений (активний) цикл,
                    // який виключається з історичних трендів.
                    if (cycle.endDate != null && cycle.cycleLength != null && cycle.cycleLength >= MIN_PHYSIOLOGICAL_CYCLE) {
                        completedCycles.add(startDate to cycle)
                        completedLengths.add(cycle.cycleLength)
                    }
                }
            }
        } else if (docs.isNotEmpty()) {
            val periodStarts = extractPeriodStartDates(docs)
            for (i in 0 until periodStarts.size - 1) {
                val len = ChronoUnit.DAYS.between(periodStarts[i], periodStarts[i + 1]).toInt()
                if (len >= MIN_PHYSIOLOGICAL_CYCLE) {
                    completedLengths.add(len)
                    completedCycles.add(
                        periodStarts[i] to CycleEntity(
                            startDate = periodStarts[i].format(DATE_FORMATTER),
                            endDate = periodStarts[i].plusDays(defaultPeriodDuration.toLong() - 1).format(DATE_FORMATTER),
                            cycleLength = len
                        )
                    )
                }
            }
        }

        if (completedLengths.isEmpty()) {
            return CycleTrendMetrics(
                averageCycleLength = defaultCycleLength,
                cycleLengthVariance = null,
                minCycleLength = defaultCycleLength,
                maxCycleLength = defaultCycleLength,
                averagePeriodLength = defaultPeriodDuration,
                typicalOvulationDay = null,
                averageLutealPhaseLength = null,
                isLutealPhaseStable = false,
                historicalCycles = emptyList()
            )
        }

        val minCycle = completedLengths.min()
        val maxCycle = completedLengths.max()
        val variance = if (completedLengths.size >= 3) maxCycle - minCycle else null

        // Розрахунок медіани довжини циклу (ACOG): для фізіологічного прогнозу відсікаємо патологічні викиди > 55 днів
        val physiologicalLengths = completedLengths.filter { it in MIN_PHYSIOLOGICAL_CYCLE..MAX_PHYSIOLOGICAL_CYCLE }
        val lengthsForMedian = if (physiologicalLengths.isNotEmpty()) physiologicalLengths else completedLengths
        val sortedLengths = lengthsForMedian.sorted()
        val avgCycle = if (sortedLengths.size % 2 == 1) {
            sortedLengths[sortedLengths.size / 2]
        } else {
            val m1 = sortedLengths[sortedLengths.size / 2 - 1]
            val m2 = sortedLengths[sortedLengths.size / 2]
            ((m1 + m2) / 2.0).roundToInt()
        }

        // Розрахунок середньої тривалості менструації
        val periodLengths = mutableListOf<Int>()
        for ((start, cycle) in completedCycles) {
            val end = cycle.endDate?.let { parseDate(it) }
            if (end != null && !end.isBefore(start)) {
                val dur = ChronoUnit.DAYS.between(start, end).toInt() + 1
                if (dur in 2..12) {
                    periodLengths.add(dur)
                }
            } else if (docs.isNotEmpty()) {
                val cycleEnd = start.plusDays(cycle.cycleLength?.toLong() ?: avgCycle.toLong())
                val bleedDays = docs.count { doc ->
                    isPeriodDayEntry(doc) && parseDate(doc.date)?.let { it >= start && it < cycleEnd } == true
                }
                if (bleedDays in 2..12) {
                    periodLengths.add(bleedDays)
                }
            }
        }
        val avgPeriod = if (periodLengths.isNotEmpty()) periodLengths.average().roundToInt() else defaultPeriodDuration

        // Розрахунок овуляції й лютеїнової фази СТРОГО за підтвердженим стрибком БТТ або тестом ЛГ
        val ovulationDays = mutableListOf<Int>()
        val lutealLengths = mutableListOf<Int>()

        for (i in completedCycles.indices) {
            val (curStart, cycle) = completedCycles[i]
            val nextStart = if (i < completedCycles.size - 1) {
                completedCycles[i + 1].first
            } else {
                curStart.plusDays(cycle.cycleLength?.toLong() ?: avgCycle.toLong())
            }
            val cycleDocs = docs.filter { doc ->
                parseDate(doc.date)?.let { it >= curStart && it < nextStart } == true
            }

            // 1. Позитивний експрес-тест на овуляцію (LH Surge: "+")
            // B3: docs можуть приходити з Room у довільному порядку — беремо найраніший "+".
            val sortedCycleDocs = cycleDocs.sortedBy { it.date }
            val positiveLhEntry = sortedCycleDocs.firstOrNull { doc ->
                doc.ovulationTestResult == "+" ||
                doc.ovulationTestResult?.equals("POSITIVE", ignoreCase = true) == true
            }
            val lhOvulation = positiveLhEntry?.let { parseDate(it.date)?.plusDays(1) }

            // 2. Термічний зсув БТТ за правилом Sensiplan 3/6
            // Сортування обов'язкове: docs приходять з Room у порядку ORDER BY date DESC (B8A-01)
            val validBbtEntries = cycleDocs
                .filter { doc -> doc.bbt != null && doc.bbt!! in 35.0..38.0 && !isDisturbedBbt(doc) }
                .mapNotNull { doc -> parseDate(doc.date)?.let { d -> d to doc } }
                .sortedBy { it.first }
            val bbtShift = findThermalShift(validBbtEntries)
            val bbtOvulation = bbtShift?.ovulationDate

            val confirmedOvulation = lhOvulation ?: bbtOvulation

            if (confirmedOvulation != null && confirmedOvulation > curStart && confirmedOvulation < nextStart) {
                val ovDay = ChronoUnit.DAYS.between(curStart, confirmedOvulation).toInt() + 1
                val lutealLen = ChronoUnit.DAYS.between(confirmedOvulation, nextStart).toInt()
                if (lutealLen in 10..16) {
                    ovulationDays.add(ovDay)
                    lutealLengths.add(lutealLen)
                }
            }
        }

        val typicalOvulation = if (ovulationDays.isNotEmpty()) ovulationDays.average().roundToInt() else null
        val avgLuteal = if (lutealLengths.isNotEmpty()) lutealLengths.average().roundToInt() else null

        // Стабільність лютеїнової фази: відхилення за підтвердженими овуляціями <= 1.5 дня (і розкид <= 2 днів)
        val isLutealStable = if (lutealLengths.size >= 2) {
            val spread = lutealLengths.max() - lutealLengths.min()
            val mean = lutealLengths.average()
            val maxDev = lutealLengths.maxOf { abs(it - mean) }
            spread <= 2 && maxDev <= 1.5
        } else false

        return CycleTrendMetrics(
            averageCycleLength = avgCycle,
            cycleLengthVariance = variance,
            minCycleLength = minCycle,
            maxCycleLength = maxCycle,
            averagePeriodLength = avgPeriod,
            typicalOvulationDay = typicalOvulation,
            averageLutealPhaseLength = avgLuteal,
            isLutealPhaseStable = isLutealStable,
            historicalCycles = completedCycles.map { it.second }
        )
    }

    /**
     * Розрахунок матриці розподілу симптомів за 4 фазами циклу:
     * - Менструальна: дні справжньої кровотечі (isPeriodDay = true)
     * - Фолікулярна: від закінчення менструації до овуляторного вікна
     * - Овуляторна: фертильне вікно зачаття
     * - Лютеїнова: від овуляції до кінця циклу
     */
    fun calculateSymptomPhaseFrequency(
        cycles: List<CycleEntity>,
        docs: List<DailyDocument>
    ): List<SymptomPhaseFrequency> {
        if (docs.isEmpty()) return emptyList()

        val sortedCycles = cycles.mapNotNull { cycle ->
            parseDate(cycle.startDate)?.let { it to cycle }
        }.sortedBy { it.first }

        val cycleStarts = if (sortedCycles.isNotEmpty()) {
            sortedCycles.map { it.first }
        } else {
            extractPeriodStartDates(docs)
        }

        val metrics = calculateMetrics(cycles, docs)

        // symptomName -> IntArray(4) [MENSTRUAL, FOLLICULAR, OVULATORY, LUTEAL]
        val frequencyMap = mutableMapOf<String, IntArray>()

        for (doc in docs) {
            val symptoms = (doc.symptoms + doc.quickSymptoms)
                .map { it.trim() }
                .filter { it.isNotBlank() }
                .distinct()

            if (symptoms.isEmpty()) continue

            val docDate = parseDate(doc.date) ?: continue

            val isBleeding = isPeriodDayEntry(doc)

            val phaseIndex = if (isBleeding) {
                0 // MENSTRUAL
            } else {
                val currentCycleStart = cycleStarts.filter { !it.isAfter(docDate) }.maxOrNull()
                if (currentCycleStart == null) {
                    1 // FOLLICULAR
                } else {
                    val nextCycleStart = cycleStarts.filter { it.isAfter(currentCycleStart) }.minOrNull()
                    val cycleDocs = docs.filter { d ->
                        parseDate(d.date)?.let { it >= currentCycleStart && (nextCycleStart == null || it < nextCycleStart) } == true
                    }

                    val confirmedOv = detectConfirmedOvulation(cycleDocs, currentCycleStart)
                    val (fertStart, fertEnd) = if (confirmedOv != null) {
                        confirmedOv.minusDays(5) to confirmedOv.plusDays(1)
                    } else {
                        val (fStart, fEnd, _) = calculateAdaptiveFertilityWindow(currentCycleStart, metrics)
                        fStart to fEnd
                    }

                    when {
                        docDate < fertStart -> 1 // FOLLICULAR
                        docDate in fertStart..fertEnd -> 2 // OVULATORY
                        else -> 3 // LUTEAL
                    }
                }
            }

            for (symptom in symptoms) {
                val counts = frequencyMap.getOrPut(symptom) { IntArray(4) }
                counts[phaseIndex]++
            }
        }

        return frequencyMap.map { (symptom, counts) ->
            val menstrual = counts[0]
            val follicular = counts[1]
            val ovulatory = counts[2]
            val luteal = counts[3]
            SymptomPhaseFrequency(
                symptomName = symptom,
                menstrualCount = menstrual,
                follicularCount = follicular,
                ovulatoryCount = ovulatory,
                lutealCount = luteal,
                totalOccurrences = menstrual + follicular + ovulatory + luteal
            )
        }.sortedByDescending { it.totalOccurrences }
    }

    /**
     * Детекція випереджального радара ПМС (Pre-PMS Alert):
     * - Перевіряє активний цикл і вікно 2–4 дні до прогнозованого старту менструації
     * - Guard: якщо поточний цикл перебуває у фазі затримки (DELAYED), повертає null
     * - Відбирає симптоми з ретроспективною частотою в лютеїновій фазі минулих циклів >= 60%
     */
    fun detectPrePmsAlert(
        currentCycle: CycleEntity?,
        metrics: CycleMetrics,
        docs: List<DailyDocument>,
        today: LocalDate = LocalDate.now(),
        allCycles: List<CycleEntity> = emptyList()
    ): PrePmsAlert? {
        if (currentCycle == null) return null
        val cycleStart = parseDate(currentCycle.startDate) ?: return null

        // 1. Перевіряємо овуляцію поточного циклу для точного розрахунку старту
        val currentCycleDocs = docs.filter { doc ->
            parseDate(doc.date)?.let { it >= cycleStart && !it.isAfter(today) } == true
        }
        val confirmedOv = detectConfirmedOvulation(currentCycleDocs, cycleStart)
        val predictedNextCycleStart = if (confirmedOv != null) {
            confirmedOv.plusDays(metrics.lutealPhaseLength.toLong())
        } else {
            cycleStart.plusDays(metrics.averageCycleLength.toLong())
        }

        // 2. Guard: затримка (DELAYED)
        val daysUntilExpectedPms = ChronoUnit.DAYS.between(today, predictedNextCycleStart).toInt()
        if (today >= predictedNextCycleStart || daysUntilExpectedPms <= 0) {
            return null
        }

        val currentPhase = detectCurrentPhase(today, cycleStart, metrics, docs)
        if (currentPhase == CyclePhase.DELAYED) {
            return null
        }

        // 3. Перевірка вікна: строго від 2 до 4 днів до прогнозованого старту менструації
        if (daysUntilExpectedPms !in 2..4) {
            return null
        }

        // 4. Визначення минулих циклів для ретроспективного аналізу
        val pastCycleIntervals = mutableListOf<Pair<LocalDate, LocalDate>>()
        if (allCycles.isNotEmpty()) {
            val past = allCycles
                .mapNotNull { c -> parseDate(c.startDate)?.let { it to c } }
                .filter { it.first < cycleStart }
                .sortedBy { it.first }
            for (i in past.indices) {
                val start = past[i].first
                val nextStart = if (i < past.size - 1) past[i + 1].first else cycleStart
                pastCycleIntervals.add(start to nextStart)
            }
        } else {
            val periodStarts = extractPeriodStartDates(docs).filter { !it.isAfter(cycleStart) }.sorted()
            for (i in 0 until periodStarts.size - 1) {
                pastCycleIntervals.add(periodStarts[i] to periodStarts[i + 1])
            }
        }

        if (pastCycleIntervals.isEmpty()) {
            return null
        }

        val totalPastCycles = pastCycleIntervals.size
        val symptomCycleOccurrences = mutableMapOf<String, Int>()

        // 5. Аналізуємо вікно лютеїнової фази [nextStart - 4 .. nextStart - 1] у минулих циклах
        for ((_, nextStart) in pastCycleIntervals) {
            val windowStart = nextStart.minusDays(4)
            val windowEnd = nextStart.minusDays(1)

            val windowDocs = docs.filter { doc ->
                parseDate(doc.date)?.let { it in windowStart..windowEnd } == true
            }

            val symptomsInWindow = windowDocs.flatMap { doc ->
                (doc.symptoms + doc.quickSymptoms).map { it.trim() }.filter { it.isNotBlank() }
            }.toSet()

            for (symptom in symptomsInWindow) {
                symptomCycleOccurrences[symptom] = (symptomCycleOccurrences[symptom] ?: 0) + 1
            }
        }

        // 6. Відбір симптомів із частотою >= 60%
        val qualifiedSymptoms = symptomCycleOccurrences.filter { (_, count) ->
            (count.toDouble() / totalPastCycles) >= 0.60
        }.toList().sortedByDescending { it.second }

        if (qualifiedSymptoms.isEmpty()) {
            return null
        }

        val anticipatedSymptoms = qualifiedSymptoms.map { it.first }
        val confidenceScore = (qualifiedSymptoms.first().second.toFloat() / totalPastCycles).coerceIn(0.0f, 1.0f)
        val daysText = when (daysUntilExpectedPms) {
            1 -> "день"
            in 2..4 -> "дні"
            else -> "днів"
        }
        val symptomsSummary = anticipatedSymptoms.joinToString(", ")
        val advisoryText = "Через $daysUntilExpectedPms $daysText можливий спад сил і прояв типових симптомів: $symptomsSummary. Постарайся знизити навантаження й більше відпочивати."

        return PrePmsAlert(
            daysUntilExpectedPms = daysUntilExpectedPms,
            targetDate = predictedNextCycleStart,
            anticipatedSymptoms = anticipatedSymptoms,
            confidenceScore = confidenceScore,
            advisoryText = advisoryText
        )
    }

    /**
     * Довжина конкретного циклу: явна cycleLength, інакше інтервал до наступного старту,
     * інакше дефолтна довжина. Потрібна для клінічних вікон ACOG.
     */
    private fun cycleLengthOf(
        cycleStart: LocalDate,
        sortedCycles: List<Pair<LocalDate, CycleEntity>>
    ): Int {
        val index = sortedCycles.indexOfFirst { it.first == cycleStart }
        if (index < 0) return defaultCycleLength
        // Фактичний інтервал до наступного старту точніший за збережений cycleLength
        val nextStart = sortedCycles.getOrNull(index + 1)?.first
        if (nextStart != null) {
            return ChronoUnit.DAYS.between(cycleStart, nextStart).toInt()
        }
        val explicitLength = sortedCycles[index].second.cycleLength
        if (explicitLength != null && explicitLength > 0) return explicitLength
        return defaultCycleLength
    }

    /**
     * Кінець поточного менструального епізоду (перший безперервний блок днів кровотечі).
     * Повертає null, якщо в документах немає жодного дня кровотечі після старту циклу.
     */
    private fun findMenstrualEpisodeEnd(
        cycleStart: LocalDate,
        docs: List<Pair<LocalDate, DailyDocument>>
    ): LocalDate? {
        val episodeDates = docs
            .filter { (date, doc) ->
                !date.isBefore(cycleStart) &&
                    date.isBefore(cycleStart.plusDays(MAX_MENSTRUAL_EPISODE_DAYS + 1)) &&
                    isPeriodDayEntry(doc)
            }
            .map { it.first }
            .sorted()
        if (episodeDates.isEmpty()) return null

        var episodeEnd = episodeDates.first()
        for (date in episodeDates.drop(1)) {
            val dryGap = ChronoUnit.DAYS.between(episodeEnd, date) - 1
            if (dryGap <= MAX_MENSTRUAL_GAP_DAYS) {
                episodeEnd = date
            } else {
                break
            }
        }
        return episodeEnd
    }

    /**
     * Поглиблений клінічний аналіз ризиків менструального циклу за стандартами ACOG / FIGO.
     * 1. Оцінка обсягу крововтрати та ризик АМК (тривалість > 7 днів підряд або HEAVY).
     * 2. Міжменструальні й аномальні виділення (SPOTTING або кровотеча поза вікном менструації).
     * 3. Психосоматичний кластер ПМС / ПМДР у лютеїновій фазі.
     * 4. Класифікація патологій регулярності циклу (аменорея, олігоменорея, поліменорея, норма).
     */
    fun calculateAcogClinicalProfile(
        cycles: List<CycleEntity>,
        docs: List<DailyDocument>,
        today: LocalDate = LocalDate.now()
    ): AcogClinicalProfile {
        val sortedCycles = cycles.mapNotNull { cycle ->
            parseDate(cycle.startDate)?.let { it to cycle }
        }.sortedBy { it.first }

        // 1. Класифікація патологій регулярності циклу
        var amenorrheaCount = 0
        var oligomenorrheaCount = 0
        var polymenorrheaCount = 0

        for (i in sortedCycles.indices) {
            val (startDate, cycle) = sortedCycles[i]
            val len = if (i < sortedCycles.size - 1) {
                val nextStart = sortedCycles[i + 1].first
                cycle.cycleLength ?: ChronoUnit.DAYS.between(startDate, nextStart).toInt()
            } else {
                if (cycle.endDate != null) {
                    val end = parseDate(cycle.endDate)
                    cycle.cycleLength ?: (if (end != null) ChronoUnit.DAYS.between(startDate, end).toInt() + 1 else null)
                } else {
                    // Реально активний незавершений цикл:
                    val activeDays = ChronoUnit.DAYS.between(startDate, today).toInt() + 1
                    // Якщо activeDays > 38 — реєструємо олігоменорею/аменорею для поточного активного циклу
                    if (activeDays > 38) activeDays else null
                }
            }

            if (len != null) {
                when {
                    len > 90 -> amenorrheaCount++
                    len > 38 -> oligomenorrheaCount++
                    len < 21 -> polymenorrheaCount++
                }
            }
        }

        val totalAbnormal = amenorrheaCount + oligomenorrheaCount + polymenorrheaCount
        val regularityVerdict = when {
            amenorrheaCount > 0 -> "Аменорея: зафіксовано цикл > 90 днів ($amenorrheaCount)"
            oligomenorrheaCount > 0 -> "Олігоменорея: зафіксовано цикли > 38 днів ($oligomenorrheaCount)"
            polymenorrheaCount > 0 -> "Поліменорея: зафіксовано цикли < 21 дня ($polymenorrheaCount)"
            else -> "Фізіологічна норма (ACOG: 21–35 днів)"
        }

        // 2. Оцінка обсягу крововтрати та ризик АМК
        var hasAmkRisk = false

        // Перевіряємо тривалість менструації > 7 днів у циклах.
        // B4: endDate може зберігати кінець ВСЬОГО циклу (формат CycleReconciler), а не менструації —
        // у цьому разі 28-денний інтервал не можна трактувати як 28 днів кровотечі.
        for ((start, cycle) in sortedCycles) {
            val end = cycle.endDate?.let { parseDate(it) }
            if (end != null && end.isBefore(start.plusDays(15))) {
                val dur = ChronoUnit.DAYS.between(start, end).toInt() + 1
                if (dur > 7) {
                    hasAmkRisk = true
                    break
                }
            }
        }

        // Перевіряємо послідовні дні кровотечі в документах
        val sortedDocs = docs.mapNotNull { doc -> parseDate(doc.date)?.let { it to doc } }
            .sortedBy { it.first }

        var consecutiveBleedDays = 0
        var prevBleedDate: LocalDate? = null

        for ((docDate, doc) in sortedDocs) {
            val isBleed = isPeriodDayEntry(doc)
            val isHeavy = doc.flowIntensity.equals("HEAVY", ignoreCase = true) ||
                doc.flowIntensity.equals("VERY_HEAVY", ignoreCase = true) ||
                com.bileneret.cycletracker.data.model.log.BleedingIntensity.fromValue(doc.flowIntensity) == com.bileneret.cycletracker.data.model.log.BleedingIntensity.HEAVY

            val noteOrSymptoms = (doc.symptoms + doc.quickSymptoms + listOfNotNull(doc.notes)).joinToString(" ").lowercase()
            val hasClotsOrHeavySymptoms = noteOrSymptoms.contains("згуст") ||
                noteOrSymptoms.contains("часта зміна") ||
                noteOrSymptoms.contains("протек")

            if (isHeavy || hasClotsOrHeavySymptoms) {
                hasAmkRisk = true
            }

            if (isBleed) {
                if (prevBleedDate != null && ChronoUnit.DAYS.between(prevBleedDate, docDate) == 1L) {
                    consecutiveBleedDays++
                } else {
                    consecutiveBleedDays = 1
                }
                prevBleedDate = docDate
                if (consecutiveBleedDays > 7) {
                    hasAmkRisk = true
                }
            } else {
                consecutiveBleedDays = 0
                prevBleedDate = null
            }
        }

        val amkStatus = if (hasAmkRisk) "⚠️ Ризик гіперменореї / АМК" else "✓ Фізіологічна норма"
        val amkDescription = if (hasAmkRisk) {
            "Зафіксовано кровотечі тривалістю понад 7 днів або підвищену інтенсивність. Рекомендовано консультацію гінеколога."
        } else {
            "Тривалість (≤7 днів) та інтенсивність крововтрати в межах норми."
        }

        // 3. Міжменструальні й аномальні виділення.
        // Вікно починається строго після фактичного закінчення менструального епізоду:
        // 6–8-й день нормальної менструації не є міжменструальною кровотечею (B2-25).
        var intermenstrualBleedingCount = 0

        for ((docDate, doc) in sortedDocs) {
            val matchingCycle = sortedCycles.lastOrNull { it.first <= docDate }
            if (matchingCycle != null) {
                val cycleStart = matchingCycle.first
                val dayOfCycle = ChronoUnit.DAYS.between(cycleStart, docDate).toInt() + 1
                val cycleLengthForDoc = cycleLengthOf(cycleStart, sortedCycles)
                val periodEnd = findMenstrualEpisodeEnd(cycleStart, sortedDocs)
                    ?: matchingCycle.second.endDate?.let { parseDate(it) }
                        ?.takeIf { it.isBefore(cycleStart.plusDays(15)) }
                    ?: cycleStart.plusDays(defaultPeriodDuration.toLong() - 1)
                val intermenstrualWindowStart = ChronoUnit.DAYS.between(cycleStart, periodEnd).toInt() + 2
                // Верхня межа — початок лютеїнового вікна, а не жорсткі 15 днів
                val intermenstrualWindowEnd = maxOf(
                    intermenstrualWindowStart,
                    cycleLengthForDoc - standardLutealPhaseDays
                )

                if (dayOfCycle in intermenstrualWindowStart..intermenstrualWindowEnd) {
                    val isSpotting = doc.flowIntensity.equals("SPOTTING", ignoreCase = true) ||
                        com.bileneret.cycletracker.data.model.log.BleedingIntensity.fromValue(doc.flowIntensity) == com.bileneret.cycletracker.data.model.log.BleedingIntensity.SPOTTING

                    val hasSpottingSymptom = doc.symptoms.any {
                        it.contains("мазн", ignoreCase = true) ||
                        it.contains("spotting", ignoreCase = true) ||
                        it.contains("мажуч", ignoreCase = true)
                    }

                    if (isSpotting || hasSpottingSymptom || isPeriodDayEntry(doc)) {
                        intermenstrualBleedingCount++
                    }
                }
            }
        }

        val intermenstrualStatus = if (intermenstrualBleedingCount > 0) {
            "⚠️ Міжменструальні виділення ($intermenstrualBleedingCount зафіксовано) — виключити поліпи, овуляторні кровотечі або запальний процес."
        } else {
            "✓ Міжменструальних кровотеч не виявлено"
        }

        // 4. Психосоматичний кластер ПМС / ПМДР (у лютеїновій фазі)
        val psychoKeywords = listOf("роздрат", "тривог", "настро", "депрес", "безсон", "плакс", "агрес", "гнів", "апаті")
        val somaticKeywords = listOf("груд", "нагрубан", "здут", "мігрен", "голов", "спазм", "набряк", "тяжкіст")

        var psychoCount = 0
        var somaticCount = 0

        for ((docDate, doc) in sortedDocs) {
            val matchingCycle = sortedCycles.lastOrNull { it.first <= docDate }
            if (matchingCycle != null) {
                val cycleStart = matchingCycle.first
                val dayOfCycle = ChronoUnit.DAYS.between(cycleStart, docDate).toInt() + 1
                val cycleLengthForDoc = cycleLengthOf(cycleStart, sortedCycles)
                // ПМС-кластер — лише останні 14 днів перед кінцем циклу (B2-26),
                // без розтягування на весь 60-денний ановуляторний цикл
                val pmsWindowStart = maxOf(16, cycleLengthForDoc - 13)
                if (dayOfCycle in pmsWindowStart..cycleLengthForDoc) {
                    val allSymptoms = (doc.symptoms + doc.quickSymptoms).map { it.lowercase() }
                    for (sym in allSymptoms) {
                        if (psychoKeywords.any { sym.contains(it) }) psychoCount++
                        if (somaticKeywords.any { sym.contains(it) }) somaticCount++
                    }
                }
            }
        }

        val totalClusterSymptoms = psychoCount + somaticCount
        val (pmsPattern, pmsPercentage) = when {
            totalClusterSymptoms == 0 -> "Симптоми ПМС не виражені" to 0
            psychoCount >= somaticCount -> {
                val pct = ((psychoCount.toDouble() / totalClusterSymptoms) * 100).roundToInt()
                "Переважають психоемоційні симптоми" to pct
            }
            else -> {
                val pct = ((somaticCount.toDouble() / totalClusterSymptoms) * 100).roundToInt()
                "Переважають соматичні симптоми" to pct
            }
        }

        return AcogClinicalProfile(
            hasAmkRisk = hasAmkRisk,
            amkStatus = amkStatus,
            amkDescription = amkDescription,
            intermenstrualBleedingCount = intermenstrualBleedingCount,
            intermenstrualStatus = intermenstrualStatus,
            pmsClusterPattern = pmsPattern,
            pmsDominantPercentage = pmsPercentage,
            regularityVerdict = regularityVerdict,
            abnormalCycleCount = totalAbnormal,
            amenorrheaCyclesCount = amenorrheaCount,
            oligomenorrheaCyclesCount = oligomenorrheaCount,
            polymenorrheaCyclesCount = polymenorrheaCount
        )
    }

    /**
     * Розрахунок стану інтерактивного екранного блістера КОК.
     *
     * @param regimen Схема приймання КОК (21+7, 28, 21, 24+4)
     * @param packStartDate Дата початку упаковки
     * @param today Поточна дата
     * @param takenDates Множина дат, у які зафіксовано приймання таблеток
     */
    fun calculateBlisterState(
        regimen: CocRegimen,
        packStartDate: LocalDate?,
        today: LocalDate,
        takenDates: Set<LocalDate> = emptySet(),
        scheduledTime: LocalTime = LocalTime.of(21, 0),
        checkDateTime: LocalDateTime? = null,
        realToday: LocalDate = today
    ): BlisterState {
        val effectiveStartDate = packStartDate ?: realToday
        val totalPills = regimen.totalPills
        val cycleLength = if (regimen.hasBreakDays) regimen.totalPills + 7 else regimen.totalPills

        val daysElapsed = maxOf(0L, ChronoUnit.DAYS.between(effectiveStartDate, today))
        val packIteration = daysElapsed / cycleLength
        val currentPackStartDate = effectiveStartDate.plusDays(packIteration * cycleLength)

        val effectiveCheckDateTime = checkDateTime ?: if (realToday == LocalDate.now()) LocalDateTime.now() else realToday.atTime(scheduledTime)

        val pills = ArrayList<BlisterPill>(totalPills)

        for (day in 1..totalPills) {
            val pillDate = currentPackStartDate.plusDays((day - 1).toLong())
            val isPlacebo = day > regimen.activePills
            val isTaken = takenDates.contains(pillDate)

            val status = when {
                isTaken -> if (isPlacebo) PillStatus.PLACEBO_TAKEN else PillStatus.TAKEN
                isPlacebo -> PillStatus.PLACEBO
                pillDate > realToday -> PillStatus.FUTURE_ACTIVE
                else -> {
                    val scheduledDateTime = pillDate.atTime(scheduledTime)
                    if (effectiveCheckDateTime.isBefore(scheduledDateTime)) {
                        PillStatus.TODAY_PENDING
                    } else {
                        val delayHours = Duration.between(scheduledDateTime, effectiveCheckDateTime).toHours()
                        if (delayHours < 12) {
                            PillStatus.TODAY_PENDING
                        } else {
                            PillStatus.MISSED
                        }
                    }
                }
            }

            pills.add(
                BlisterPill(
                    dayInPack = day,
                    cycleDayDate = pillDate,
                    isPlacebo = isPlacebo,
                    status = status,
                    // Реальна дата приймання замість фіктивної константи 1L (1970-01-01), B2-45
                    takenTimestamp = if (isTaken) {
                        pillDate.atTime(scheduledTime).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
                    } else {
                        null
                    }
                )
            )
        }

        val rawDay = ((daysElapsed % cycleLength) + 1).toInt()
        val currentDayInPack = if (regimen.hasBreakDays) rawDay else (if (rawDay <= totalPills) rawDay else totalPills)

        val activePillsRemaining = pills.count { !it.isPlacebo && it.status != PillStatus.TAKEN && it.status != PillStatus.TAKEN_LATE }
        val placeboPillsRemaining = pills.count { it.isPlacebo && it.status != PillStatus.PLACEBO_TAKEN }

        val withdrawalBleedingStartDate = currentPackStartDate.plusDays(regimen.activePills.toLong())
        val daysUntilWithdrawalBleeding = if (regimen.placeboPills == 0 && !regimen.hasBreakDays) {
            0
        } else {
            maxOf(0, ChronoUnit.DAYS.between(today, withdrawalBleedingStartDate).toInt())
        }

        val todayPill = pills.firstOrNull { it.cycleDayDate == realToday }

        // Розрахунок клінічної рекомендації при пропуску/затримці:
        // 1) збираємо ВСІ пропущені активні таблетки поточної упаковки за зростанням дати (B2-01);
        // 2) у двигун передається довжина ОСТАННЬОЇ БЕЗПЕРЕРВНОЇ серії пропусків (B1);
        // 3) рекомендація будується за найранішою таблеткою цієї серії (тиждень ризику — за її
        //    позицією в упаковці), при цьому delayHours відраховується від її запланованого часу.
        val missedActivePills = pills
            .filter { !it.isPlacebo && it.status == PillStatus.MISSED }
            .sortedBy { it.cycleDayDate }

        // B1: довжина серії — це ЛИШЕ безперервні підряд пропущені таблетки,
        // а не загальна кількість пропусків за упаковку (пропуски День 2 і День 15 — не серія з 2).
        // Ідемо назад від найсвіжішої пропущеної таблетки, поки сусідні дати різняться рівно на 1 день.
        val latestConsecutiveStreak = mutableListOf<BlisterPill>()
        missedActivePills.lastOrNull()?.let { latestMissed ->
            latestConsecutiveStreak.add(latestMissed)
            for (i in missedActivePills.size - 2 downTo 0) {
                val prev = missedActivePills[i]
                val curr = missedActivePills[i + 1]
                if (ChronoUnit.DAYS.between(prev.cycleDayDate, curr.cycleDayDate) == 1L) {
                    latestConsecutiveStreak.add(0, prev)
                } else {
                    break
                }
            }
        }

        // Цільова таблетка — найраніша в безперервній серії: серія День 7 + День 8
        // оцінюється за Тижнем 1 і зберігає рекомендацію екстреної контрацепції,
        // а одиночний пропуск на День 15 залишається Тижнем 3.
        val latestMissedPill = latestConsecutiveStreak.firstOrNull()

        // Фактична дата останнього приймання (у межах відомих takenDates) потрібна двигуну,
        // щоб відрізнити «пропуск таблетки в середині упаковки» від «не розпочато нову упаковку» (B2-29)
        val lastTakenDateTime = takenDates.maxOrNull()?.atTime(scheduledTime)

        val recommendation = latestMissedPill?.let { targetPill ->
            val rec = MissedPillEngine.evaluateMissedPill(
                regimen = regimen,
                packStartDate = effectiveStartDate,
                scheduledTime = scheduledTime,
                checkDateTime = effectiveCheckDateTime,
                lastTakenDateTime = lastTakenDateTime,
                targetPillDate = targetPill.cycleDayDate,
                consecutiveMissedPills = latestConsecutiveStreak.size
            )
            if (rec.severity != MissedPillSeverity.NONE) rec else null
        }

        return BlisterState(
            regimen = regimen,
            currentDayInPack = currentDayInPack,
            activePillsRemaining = activePillsRemaining,
            placeboPillsRemaining = placeboPillsRemaining,
            daysUntilWithdrawalBleeding = daysUntilWithdrawalBleeding,
            pills = pills,
            todayPill = todayPill,
            recommendation = recommendation
        )
    }

    fun calculateFertilityWindow(
        lastPeriodStart: LocalDate,
        metrics: CycleMetrics,
        isContraceptiveMode: Boolean = false
    ): Triple<LocalDate, LocalDate, LocalDate>? {
        if (isContraceptiveMode) return null
        return calculateAdaptiveFertilityWindow(lastPeriodStart, metrics)
    }

    fun parseDate(dateStr: String): LocalDate? {
        return runCatching { LocalDate.parse(dateStr, DATE_FORMATTER) }.getOrNull()
    }
}
