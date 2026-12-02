package com.bileneret.cycletracker.domain

import com.bileneret.cycletracker.data.DailyDocument
import java.util.Locale
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Сила кореляційного зв'язку за Пірсоном (|r|).
 */
enum class CorrelationStrength {
    WEAK,       // |r| < 0.3
    MODERATE,   // 0.3 <= |r| < 0.5
    STRONG,     // |r| >= 0.5
    UNDEFINED   // нульова дисперсія — неможливо обчислити
}

/**
 * Семантичне значення впливу фактора на самопочуття / симптом.
 */
enum class CorrelationImpact {
    PROTECTIVE,             // Захисний фактор (знижує вираженість небажаного симптому)
    RISK_FACTOR,            // Провокуючий фактор (підсилює небажаний симптом)
    PARADOXICAL_PROTECTIVE, // Парадоксальний захист
    PARADOXICAL_RISK,       // Парадоксальний ризик
    NEUTRAL                 // Слабкий або відсутній зв'язок (|r| < 0.3)
}

/**
 * Одиничний біометричний висновок за парою (Фактор, Симптом).
 */
data class CorrelationInsight(
    val factorTitle: String,
    val factorEmoji: String,
    val targetTitle: String,
    val targetEmoji: String,
    val pearsonR: Double,
    val sampleSize: Int,
    val strength: CorrelationStrength,
    val impact: CorrelationImpact,
    val summaryText: String,
    val recommendation: String
)

/**
 * Результат кореляційного аналізу за всією вибіркою.
 */
sealed class CorrelationAnalysisResult {
    data class InsufficientData(
        val requiredDays: Int = 14,
        val availableDays: Int
    ) : CorrelationAnalysisResult()

    data class Success(
        val insights: List<CorrelationInsight>,
        val totalAnalyzedDays: Int
    ) : CorrelationAnalysisResult()
}

/**
 * Біометричний двигун пошуку статистичних зв'язків між звичками (сон, вода, кофеїн)
 * і симптомами циклу (спазми, втома, дратівливість, коливання БТТ).
 *
 * Архітектурні гарантії:
 * 1. Суворий поріг попарних спостережень: N >= 14 (Pairwise Complete Observations).
 * 2. Повний захист від ділення на нуль за нульової дисперсії (sigma <= 10^-9 -> r = 0.0).
 * 3. Відсутність антинаукової конвертації коефіцієнта Пірсона у відсотки ризику.
 */
class BiometricCorrelationEngine {

    companion object {
        const val MIN_REQUIRED_OBSERVATIONS = 14
        private const val EPSILON = 1e-9
    }

    /**
     * Обчислення коефіцієнта кореляції Пірсона r.
     * Захищено від:
     * - Нерівної довжини вибірок або розміру вибірки менше 14
     * - Нульової дисперсії X або Y (константний ряд)
     * - Значень NaN / Infinity
     * - Вихід за межі [-1.0, 1.0] через машинне округлення
     */
    fun calculatePearson(x: List<Double>, y: List<Double>): Double {
        // ANALYTICS-06: Повернення Double.NaN замість 0.0 у разі незбігу довжин або недостатньої вибірки
        if (x.size != y.size || x.size < MIN_REQUIRED_OBSERVATIONS) {
            return Double.NaN
        }

        val n = x.size
        val meanX = x.sum() / n
        val meanY = y.sum() / n

        var sumCovariance = 0.0
        var sumVarX = 0.0
        var sumVarY = 0.0

        for (i in 0 until n) {
            val dx = x[i] - meanX
            val dy = y[i] - meanY
            sumCovariance += dx * dy
            sumVarX += dx * dx
            sumVarY += dy * dy
        }

        if (sumVarX <= EPSILON || sumVarY <= EPSILON) {
            return Double.NaN
        }

        val denominator = sqrt(sumVarX * sumVarY)
        if (denominator <= EPSILON) {
            return Double.NaN
        }

        val r = sumCovariance / denominator
        if (r.isNaN() || r.isInfinite()) {
            return Double.NaN
        }

        return r.coerceIn(-1.0, 1.0)
    }

    /**
     * Аналіз сукупності щоденних документів і генерація клінічно вивірених висновків.
     */
    fun analyzeCorrelations(documents: List<DailyDocument>): CorrelationAnalysisResult {
        if (documents.isEmpty()) {
            return CorrelationAnalysisResult.InsufficientData(
                requiredDays = MIN_REQUIRED_OBSERVATIONS,
                availableDays = 0
            )
        }

        val insights = mutableListOf<CorrelationInsight>()
        var maxPairwiseCount = 0

        // 1. Пара: Вода -> Менструальні спазми.
        // Враховуються лише дні, у які користувачка взагалі вела лог (B2-18):
        // totalWater = 0 — це дефолт, а не факт «випила 0 склянок», інакше вибірка змішується
        // з поведінкою логування й кореляція стає хибною.
        val waterPairs = documents.filter { it.hasAnyLoggedData() }
        maxPairwiseCount = maxOf(maxPairwiseCount, waterPairs.size)
        if (waterPairs.size >= MIN_REQUIRED_OBSERVATIONS) {
            val x = waterPairs.map { it.totalWater.toDouble() }
            val y = waterPairs.map { if (hasCramps(it)) 1.0 else 0.0 }
            val r = calculatePearson(x, y)
            val insight = buildInsight(
                factorTitle = "Гідратація",
                factorEmoji = "💧",
                targetTitle = "Спазми й біль",
                targetEmoji = "🩸",
                pearsonR = r,
                sampleSize = waterPairs.size,
                isFactorBeneficial = true,
                protectiveText = "Виявлено помірний зворотний зв'язок (r = ${formatR(r)}): у дні з достатнім споживанням води спазми реєструються рідше.",
                riskText = "Виявлено прямий зв'язок (r = ${formatR(r)}): спазми частіше реєструються в дні підвищеного споживання води.",
                neutralText = "Суттєвого зв'язку між рівнем гідратації та вираженістю спазмів не виявлено (r = ${formatR(r)}).",
                recommendation = "Підтримання стабільного водного балансу (1.5–2 л води на день) сприяє нормалізації тонусу міометрія й зменшує м'язові спазми."
            )
            insights.add(insight)
        }

        // 2. Пара: Сон -> Утомлюваність і спад енергії (Pairwise Complete Observations - ANALYTICS-05)
        val sleepPairs = documents.filter { it.sleepMinutes != null && it.sleepMinutes!! > 0 }
        maxPairwiseCount = maxOf(maxPairwiseCount, sleepPairs.size)
        if (sleepPairs.size >= MIN_REQUIRED_OBSERVATIONS) {
            val x = sleepPairs.map { it.sleepMinutes!!.toDouble() / 60.0 }
            val y = sleepPairs.map { if (hasFatigue(it)) 1.0 else 0.0 }
            val r = calculatePearson(x, y)
            val insight = buildInsight(
                factorTitle = "Тривалість сну",
                factorEmoji = "🌙",
                targetTitle = "Утомлюваність і спад сил",
                targetEmoji = "🥱",
                pearsonR = r,
                sampleSize = sleepPairs.size,
                isFactorBeneficial = true,
                protectiveText = "Виявлено виражений зворотний зв'язок (r = ${formatR(r)}): достатній сон асоційований зі зниженням скарг на утомлюваність.",
                riskText = "Виявлено прямий зв'язок (r = ${formatR(r)}): довший сон реєструється в дні вираженого безсилля (гіперсомнія).",
                neutralText = "Зв'язок між тривалістю сну й утомлюваністю перебуває в межах норми (r = ${formatR(r)}).",
                recommendation = "Регулярний нічний відпочинок тривалістю не менше 7.5 годин підвищує стійкість до коливань гормонального фону в другій фазі."
            )
            insights.add(insight)
        }

        // 3. Пара: Кава -> Дратівливість і порушення сну
        val coffeePairs = documents.filter { it.hasAnyLoggedData() }
        maxPairwiseCount = maxOf(maxPairwiseCount, coffeePairs.size)
        if (coffeePairs.size >= MIN_REQUIRED_OBSERVATIONS) {
            val x = coffeePairs.map { it.totalCoffee.toDouble() }
            val y = coffeePairs.map { if (hasIrritabilityOrInsomnia(it)) 1.0 else 0.0 }
            val r = calculatePearson(x, y)
            val insight = buildInsight(
                factorTitle = "Споживання кави",
                factorEmoji = "☕",
                targetTitle = "Дратівливість і стрес",
                targetEmoji = "⚡",
                pearsonR = r,
                sampleSize = coffeePairs.size,
                isFactorBeneficial = false,
                protectiveText = "Виявлено парадоксальний зворотний зв'язок (r = ${formatR(r)}): кофеїн асоційований зі зниженням дратівливості.",
                riskText = "Виявлено прямий зв'язок (r = ${formatR(r)}): надлишок кофеїну асоційований з підвищеною дратівливістю або порушеннями сну.",
                neutralText = "Прямого впливу кофеїну на рівень стресу й дратівливості не зафіксовано (r = ${formatR(r)}).",
                recommendation = "У лютеїнову фазу метаболізм кофеїну сповільнюється. Обмежтеся 1–2 чашками до 14:00 для зниження вегетативного навантаження."
            )
            insights.add(insight)
        }

        // 4. Пара: Перешкоди/змінний графік -> Стрибки базальної температури
        val bbtPairs = documents.filter { it.bbt != null && it.bbt!! in 35.0..40.0 }
        maxPairwiseCount = maxOf(maxPairwiseCount, bbtPairs.size)
        if (bbtPairs.size >= MIN_REQUIRED_OBSERVATIONS) {
            val undisturbedBbt = bbtPairs.filter { !it.isDisturbedTemp && it.shiftFactors.isEmpty() }.map { it.bbt!! }
            val baseline = if (undisturbedBbt.isNotEmpty()) undisturbedBbt.average() else bbtPairs.map { it.bbt!! }.average()
            val x = bbtPairs.map { if (it.isDisturbedTemp || it.shiftFactors.isNotEmpty()) 1.0 else 0.0 }
            val y = bbtPairs.map { abs(it.bbt!! - baseline) }
            val r = calculatePearson(x, y)
            val insight = buildInsight(
                factorTitle = "Змінний графік і перешкоди",
                factorEmoji = "⏱️",
                targetTitle = "Флуктуації БТТ",
                targetEmoji = "🌡️",
                pearsonR = r,
                sampleSize = bbtPairs.size,
                isFactorBeneficial = false,
                protectiveText = "Відмітки перешкод не викликають артефактів у температурній кривій (r = ${formatR(r)}).",
                riskText = "Виявлено значущий зв'язок (r = ${formatR(r)}): відмітки про порушений сон корелюють із різкими відхиленнями базальної температури.",
                neutralText = "Температурна крива демонструє стабільність незалежно від відміток перешкод (r = ${formatR(r)}).",
                recommendation = "Використовуйте автоматичну фільтрацію артефактів БТТ, щоб змінний графік не спотворював детекцію овуляції."
            )
            insights.add(insight)
        }

        // 5. Пара: Дефіцит сну за 48 годин -> Спазми й біль
        val docDateMap = documents.filter { it.date.isNotBlank() }.associateBy { it.date }
        val sleepPainPairs = documents.filter { it.sleepMinutes != null && it.sleepMinutes!! > 0 }
        maxPairwiseCount = maxOf(maxPairwiseCount, sleepPainPairs.size)
        if (sleepPainPairs.size >= MIN_REQUIRED_OBSERVATIONS) {
            val x = sleepPainPairs.mapNotNull { calculateRollingSleepAvg48h(it, docDateMap) }
            val y = sleepPainPairs.map { if (hasCramps(it)) 1.0 else 0.0 }
            if (x.size == y.size && x.size >= MIN_REQUIRED_OBSERVATIONS) {
                val r = calculatePearson(x, y)
                // Семантика: більше сну -> менше спазмів. Отже ВІД'ЄМНИЙ r — захисний зв'язок,
                // а додатний — парадоксальний ризик (B2-21). Раніше знак був інвертований.
                val insight = buildInsight(
                    factorTitle = "Дефіцит сну (48 год)",
                    factorEmoji = "🌙",
                    targetTitle = "Спазми й біль",
                    targetEmoji = "🩸",
                    pearsonR = r,
                    sampleSize = x.size,
                    isFactorBeneficial = true,
                    protectiveText = "Достатня тривалість сну за 48 годин асоційована зі зниженням частоти спазмів (r = ${formatR(r)}).",
                    riskText = "Парадоксальний зв'язок: за тривалішого сну спазми реєструються частіше (r = ${formatR(r)}).",
                    neutralText = "Суттєвого зв'язку між дефіцитом сну за 48 годин і вираженістю спазмів не виявлено (r = ${formatR(r)}).",
                    recommendation = "Спіть не менше 7.5–8 годин за 48 годин до очікуваної менструації. Хронічний недосип знижує больовий поріг і підсилює спастичні реакції міометрія."
                )
                insights.add(insight)
            }
        }

        return if (insights.isEmpty()) {
            CorrelationAnalysisResult.InsufficientData(
                requiredDays = MIN_REQUIRED_OBSERVATIONS,
                availableDays = maxPairwiseCount
            )
        } else {
            // Сортуємо за абсолютною силою взаємозв'язку (|r|), щоб найзначущіші стояли вгорі, а UNDEFINED — внизу
            val sorted = insights.sortedByDescending { if (it.pearsonR.isNaN()) -1.0 else abs(it.pearsonR) }
            CorrelationAnalysisResult.Success(
                insights = sorted,
                totalAnalyzedDays = documents.size
            )
        }
    }

    /**
     * Розрахунок 48-годинного ковзного середнього тривалості сну (в годинах).
     * Якщо дані за попередній день відсутні, використовується тривалість сну поточного дня.
     */
    fun calculateRollingSleepAvg48h(doc: DailyDocument, docMap: Map<String, DailyDocument>): Double? {
        val currentMinutes = doc.sleepMinutes ?: return null
        if (currentMinutes <= 0) return null
        val currentHours = currentMinutes.toDouble() / 60.0
        val prevDateStr = runCatching {
            java.time.LocalDate.parse(doc.date).minusDays(1).toString()
        }.getOrNull()
        val prevMinutes = prevDateStr?.let { docMap[it]?.sleepMinutes }
        return if (prevMinutes != null && prevMinutes > 0) {
            (currentHours + (prevMinutes.toDouble() / 60.0)) / 2.0
        } else {
            currentHours
        }
    }

    private fun buildInsight(
        factorTitle: String,
        factorEmoji: String,
        targetTitle: String,
        targetEmoji: String,
        pearsonR: Double,
        sampleSize: Int,
        isFactorBeneficial: Boolean,
        protectiveText: String,
        riskText: String,
        neutralText: String,
        recommendation: String
    ): CorrelationInsight {
        val absR = abs(pearsonR)
        val strength = when {
            pearsonR.isNaN() -> CorrelationStrength.UNDEFINED
            absR >= 0.5 -> CorrelationStrength.STRONG
            absR >= 0.3 -> CorrelationStrength.MODERATE
            else -> CorrelationStrength.WEAK
        }

        val impact = when {
            strength == CorrelationStrength.UNDEFINED -> CorrelationImpact.NEUTRAL
            strength == CorrelationStrength.WEAK -> CorrelationImpact.NEUTRAL
            isFactorBeneficial -> {
                if (pearsonR <= -0.3) CorrelationImpact.PROTECTIVE
                else CorrelationImpact.PARADOXICAL_RISK
            }
            else -> {
                if (pearsonR >= 0.3) CorrelationImpact.RISK_FACTOR
                else CorrelationImpact.PARADOXICAL_PROTECTIVE
            }
        }

        val summaryText = when {
            strength == CorrelationStrength.UNDEFINED -> "Недостатньо варіативності даних для аналізу зв'язку."
            impact == CorrelationImpact.PROTECTIVE -> protectiveText
            impact == CorrelationImpact.RISK_FACTOR -> riskText
            impact == CorrelationImpact.PARADOXICAL_PROTECTIVE -> protectiveText
            impact == CorrelationImpact.PARADOXICAL_RISK -> riskText
            else -> neutralText
        }

        return CorrelationInsight(
            factorTitle = factorTitle,
            factorEmoji = factorEmoji,
            targetTitle = targetTitle,
            targetEmoji = targetEmoji,
            pearsonR = pearsonR,
            sampleSize = sampleSize,
            strength = strength,
            impact = impact,
            summaryText = summaryText,
            recommendation = recommendation
        )
    }

    private fun formatR(r: Double): String {
        if (r.isNaN()) return "N/A"
        return String.format(Locale.US, "%.2f", r)
    }

    private fun hasCramps(doc: DailyDocument): Boolean {
        val all = (doc.symptoms + doc.quickSymptoms).map { it.lowercase() }
        return all.any { it.contains("спазм") || it.contains("біль внизу") || it.contains("живіт") }
    }

    private fun hasFatigue(doc: DailyDocument): Boolean {
        val energy = doc.energyLevel.uppercase().trim()
        if (energy == "EMPTY" || energy == "CROSSED") return true
        val all = (doc.symptoms + doc.quickSymptoms).map { it.lowercase() }
        return all.any { it.contains("втом") || it.contains("утом") || it.contains("слаб") || it.contains("сонлив") || it.contains("сил") }
    }

    private fun hasIrritabilityOrInsomnia(doc: DailyDocument): Boolean {
        val all = (doc.symptoms + doc.quickSymptoms + doc.shiftFactors).map { it.lowercase() }
        return all.any { it.contains("роздрат") || it.contains("безсон") || it.contains("тривог") || it.contains("стрес") }
    }

    /**
     * Чи вела користувачка лог цього дня.
     *
     * Для пар гідратації та кофеїну нульові значення (`totalWater = 0`, `totalCoffee = 0`) —
     * це дефолт «не заповнено», а не факт «випито 0». Без такого фільтра порожні дні потрапляли
     * у вибірку як нулі, і кореляція вимірювала звичку логувати, а не фізіологію (B2-18).
     */
    private fun DailyDocument.hasAnyLoggedData(): Boolean =
        totalWater > 0 || totalCoffee > 0 || totalPills > 0 ||
            lastWaterTime.isNotBlank() || lastCoffeeTime.isNotBlank() ||
            (sleepMinutes ?: 0L) > 0L || (stepsCount ?: 0L) > 0L ||
            bbt != null || weightKg != null ||
            isPeriodDay || flowIntensity.isNotBlank() || cervicalMucus.isNotBlank() ||
            !ovulationTestResult.isNullOrBlank() ||
            symptoms.isNotEmpty() || quickSymptoms.isNotEmpty() || shiftFactors.isNotEmpty() ||
            moods.isNotEmpty() || intimacyTags.isNotEmpty() || pillsSummary.isNotEmpty() ||
            quickEventsTags.isNotEmpty() ||
            moodLevel >= 0 || energyLevel.isNotBlank() || notes.isNotBlank() ||
            sexType.isNotBlank() || sosSymptom.isNotBlank()
}
