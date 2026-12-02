package com.bileneret.cycletracker

import com.bileneret.cycletracker.data.DailyDocument
import com.bileneret.cycletracker.services.CycleMetrics
import com.bileneret.cycletracker.services.CyclePhase
import com.bileneret.cycletracker.services.FertilityProbability
import com.bileneret.cycletracker.services.PhasePredictor
import com.bileneret.cycletracker.services.PregnancyChance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class PhasePredictorTest {

    private val predictor = PhasePredictor(
        defaultCycleLength = 28,
        defaultPeriodDuration = 5,
        standardLutealPhaseDays = 14
    )

    @Test
    fun testRollingAverageWithIrregularCycles() {
        val entries = listOf(
            DailyDocument(date = "2026-01-01", isPeriodDay = true),
            DailyDocument(date = "2026-01-02", isPeriodDay = true),
            DailyDocument(date = "2026-01-04", isPeriodDay = true),

            DailyDocument(date = "2026-01-31", isPeriodDay = true),
            DailyDocument(date = "2026-02-01", isPeriodDay = true),
            DailyDocument(date = "2026-02-02", isPeriodDay = true),

            DailyDocument(date = "2026-02-26", isPeriodDay = true),
            DailyDocument(date = "2026-02-27", isPeriodDay = true),

            DailyDocument(date = "2026-04-01", isPeriodDay = true),
            DailyDocument(date = "2026-04-02", isPeriodDay = true)
        )

        val prediction = predictor.analyze(entries, today = LocalDate.parse("2026-04-10"))
        assertNotNull(prediction)

        assertEquals(30.67, prediction!!.averageCycleLength, 0.1)
        assertEquals(LocalDate.parse("2026-05-02"), prediction.predictedNextCycleStartDate)
        assertEquals(LocalDate.parse("2026-04-18"), prediction.predictedOvulationDate)
        assertEquals(LocalDate.parse("2026-04-13"), prediction.fertilityWindowStart)
        assertEquals(LocalDate.parse("2026-04-19"), prediction.fertilityWindowEnd)
        assertEquals(CyclePhase.FOLLICULAR, prediction.currentPhase)
        assertTrue(prediction.isIrregular)
    }

    @Test
    fun testPhaseTransitions() {
        val entries = listOf(
            DailyDocument(date = "2026-04-01", isPeriodDay = true),
            DailyDocument(date = "2026-04-02", isPeriodDay = true),
            DailyDocument(date = "2026-04-03", isPeriodDay = true),
            DailyDocument(date = "2026-04-04", isPeriodDay = true)
        )

        val pMenstrual = predictor.analyze(entries, today = LocalDate.parse("2026-04-02"))
        assertEquals(CyclePhase.MENSTRUAL, pMenstrual?.currentPhase)

        val pOvulatory = predictor.analyze(entries, today = LocalDate.parse("2026-04-15"))
        assertEquals(CyclePhase.OVULATORY, pOvulatory?.currentPhase)

        val pLuteal = predictor.analyze(entries, today = LocalDate.parse("2026-04-22"))
        assertEquals(CyclePhase.LUTEAL, pLuteal?.currentPhase)

        val pDelayed = predictor.analyze(entries, today = LocalDate.parse("2026-05-05"))
        assertEquals(CyclePhase.DELAYED, pDelayed?.currentPhase)
    }

    @Test
    fun testColdStartFromUserAccount() {
        // 1. Якщо історія порожня й акаунт без дати - null
        val nullPrediction = predictor.analyze(emptyList(), userAccount = null)
        org.junit.Assert.assertNull(nullPrediction)

        val userEmptyDate = com.bileneret.cycletracker.data.UserAccount(lastPeriodDate = "")
        val nullPrediction2 = predictor.analyze(emptyList(), userAccount = userEmptyDate)
        org.junit.Assert.assertNull(nullPrediction2)

        // 2. Холодний старт з даними профілю
        val userWithData = com.bileneret.cycletracker.data.UserAccount(
            lastPeriodDate = "2026-04-01",
            averageCycleLength = 28,
            averagePeriodLength = 5
        )
        val today = LocalDate.parse("2026-04-10")
        val prediction = predictor.analyze(emptyList(), userAccount = userWithData, today = today)

        assertNotNull(prediction)
        // Поточний день циклу = кількість днів між lastPeriodDate і today + 1 (9 + 1 = 10)
        assertEquals(10, prediction!!.currentCycleDay)
        // Овуляція = lastPeriodDate + (28 - 14) = 2026-04-15
        assertEquals(LocalDate.parse("2026-04-15"), prediction.predictedOvulationDate)
        // Наступний цикл = lastPeriodDate + 28 = 2026-04-29
        assertEquals(LocalDate.parse("2026-04-29"), prediction.predictedNextCycleStartDate)
        // Днів до наступного циклу: 29 - 10 = 19
        assertEquals(19L, prediction.daysUntilNextCycle)
    }

    @Test
    fun testOvulationPredictedByCervicalMucusPeak() {
        // Менструація 1-3 травня. Цервікальний слиз: 4 травня водянистий (WATERY), 12 травня пік - яєчний білок (EGG_WHITE).
        // За правилом Sensiplan Peak Day: підтверджується після 3 послідовних днів сухості (13, 14, 15 травня).
        val entries = listOf(
            DailyDocument(date = "2026-05-01", isPeriodDay = true),
            DailyDocument(date = "2026-05-02", isPeriodDay = true),
            DailyDocument(date = "2026-05-03", isPeriodDay = true),
            DailyDocument(date = "2026-05-04", cervicalMucus = "WATERY"),
            DailyDocument(date = "2026-05-12", cervicalMucus = "EGG_WHITE"),
            DailyDocument(date = "2026-05-13", cervicalMucus = "DRY"),
            DailyDocument(date = "2026-05-14", cervicalMucus = "DRY"),
            DailyDocument(date = "2026-05-15", cervicalMucus = "DRY")
        )

        val prediction = predictor.analyze(entries, today = LocalDate.parse("2026-05-15"))
        assertNotNull(prediction)

        // Пік слизу («День Пік») був 12 травня -> овуляція підтверджена на peakMucusDate + 1 день = 13 травня
        assertEquals(LocalDate.parse("2026-05-13"), prediction!!.predictedOvulationDate)
        // Фертильне вікно розширене до найраннішого дня з фертильним слизом (4 травня)
        assertEquals(LocalDate.parse("2026-05-04"), prediction.fertilityWindowStart)
        assertTrue(prediction.isOvulationConfirmedByBiomarkers)
        // Перерахунок дати наступного циклу за підтвердженою овуляцією (13 травня + 14 = 27 травня)
        assertEquals(LocalDate.parse("2026-05-27"), prediction.predictedNextCycleStartDate)
    }

    @Test
    fun testBbtShiftDetectedWithFewGaps() {
        // Цикл почався 1 червня. Усього 8 вимірювань БТТ з пропусками днів (пропущено 8 червня).
        // Базова лінія (6 вимірювань за стандартом Sensiplan 3/6): 4, 5, 6, 7, 9, 10 червня (~36.3°C, max = 36.35°C).
        // Термічний зсув (3 вимірювання): 12, 13, 14 червня (36.65°C, 36.65°C, 36.70°C).
        val entries = listOf(
            DailyDocument(date = "2026-06-01", isPeriodDay = true),
            DailyDocument(date = "2026-06-02", isPeriodDay = true),
            DailyDocument(date = "2026-06-03", isPeriodDay = true),
            DailyDocument(date = "2026-06-04", bbt = 36.30),
            DailyDocument(date = "2026-06-05", bbt = 36.30),
            DailyDocument(date = "2026-06-06", bbt = 36.30),
            DailyDocument(date = "2026-06-07", bbt = 36.30),
            DailyDocument(date = "2026-06-09", bbt = 36.35),
            DailyDocument(date = "2026-06-10", bbt = 36.30),
            DailyDocument(date = "2026-06-12", bbt = 36.65),
            DailyDocument(date = "2026-06-13", bbt = 36.65),
            DailyDocument(date = "2026-06-14", bbt = 36.70)
        )

        val prediction = predictor.analyze(entries, today = LocalDate.parse("2026-06-14"))
        assertNotNull(prediction)

        // Стрибок почався 12 червня -> овуляція підтверджена на shiftDate - 1 день = 11 червня
        assertTrue(prediction!!.isOvulationConfirmedByBiomarkers)
        assertEquals(LocalDate.parse("2026-06-11"), prediction.predictedOvulationDate)
        // Наступний цикл: 11 червня + 14 днів = 25 червня
        assertEquals(LocalDate.parse("2026-06-25"), prediction.predictedNextCycleStartDate)
    }

    @Test
    fun testPriorityLhOverCalendar() {
        // Початок циклу: 2026-05-01. Календарна овуляція при циклі 28 днів: 15 травня.
        // Але 18 травня фіксується позитивний тест на овуляцію (LH Surge: "+").
        val entries = listOf(
            DailyDocument(date = "2026-05-01", isPeriodDay = true),
            DailyDocument(date = "2026-05-02", isPeriodDay = true),
            DailyDocument(date = "2026-05-03", isPeriodDay = true),
            DailyDocument(date = "2026-05-18", ovulationTestResult = "+")
        )

        val prediction = predictor.analyze(entries, today = LocalDate.parse("2026-05-18"))
        assertNotNull(prediction)

        // Пріоритет 1 (LH) витісняє календарний розрахунок (15 травня): овуляція = 18 травня + 1 день = 19 травня
        assertTrue(prediction!!.isOvulationConfirmedByBiomarkers)
        assertEquals(LocalDate.parse("2026-05-19"), prediction.predictedOvulationDate)
        // Дата наступного циклу: 19 травня + 14 = 2 червня
        assertEquals(LocalDate.parse("2026-06-02"), prediction.predictedNextCycleStartDate)
    }

    @Test
    fun testSpottingDoesNotTriggerNewCycle() {
        // Цикл почався 1 квітня 2026. 16 квітня фіксується міжменструальний споттинг (SPOTTING).
        val entries = listOf(
            DailyDocument(date = "2026-04-01", flowIntensity = "MEDIUM", isPeriodDay = true),
            DailyDocument(date = "2026-04-02", flowIntensity = "MEDIUM", isPeriodDay = true),
            DailyDocument(date = "2026-04-03", flowIntensity = "LIGHT", isPeriodDay = true),
            DailyDocument(date = "2026-04-16", flowIntensity = "SPOTTING", isPeriodDay = false)
        )

        val prediction = predictor.analyze(entries, today = LocalDate.parse("2026-04-16"))
        assertNotNull(prediction)

        // Споттинг не повинен починати новий цикл: старт циклу, як і раніше, 1 квітня
        assertEquals(LocalDate.parse("2026-04-01"), prediction!!.lastPeriodStartDate)
        assertEquals(16, prediction.currentCycleDay)
        // 16-й день циклу не повинен визначатися як менструальна фаза
        org.junit.Assert.assertNotEquals(CyclePhase.MENSTRUAL, prediction.currentPhase)
    }

    @Test
    fun testEarlyPeriodEndTransitionsToFollicular() {
        // Менструація тривала лише 2 дні (1 і 2 квітня). 3 квітня виділень немає (NONE).
        // За замовчуванням defaultPeriodDuration = 5 днів.
        val entries = listOf(
            DailyDocument(date = "2026-04-01", flowIntensity = "HEAVY", isPeriodDay = true),
            DailyDocument(date = "2026-04-02", flowIntensity = "LIGHT", isPeriodDay = true),
            DailyDocument(date = "2026-04-03", flowIntensity = "NONE", isPeriodDay = false)
        )

        // 3 квітня (3-й день циклу) кровотеча вже завершилася -> фаза має динамічно змінитися на FOLLICULAR
        val predictionDay3 = predictor.analyze(entries, today = LocalDate.parse("2026-04-03"))
        assertNotNull(predictionDay3)
        assertEquals(CyclePhase.FOLLICULAR, predictionDay3!!.currentPhase)
        assertEquals(3, predictionDay3.currentCycleDay)
    }

    @Test
    fun testDisturbedBbtExcludedFromCoverline() {
        // Цикл почався 1 червня 2026.
        // Базові вимірювання 36.30-36.35, але 8 червня через алкоголь зафіксовано стрибок 37.20°C (isDisturbedTemp = true).
        // Реальний термічний зсув починається 11 червня (36.65, 36.70, 36.65).
        val entries = listOf(
            DailyDocument(date = "2026-06-01", isPeriodDay = true),
            DailyDocument(date = "2026-06-02", isPeriodDay = true),
            DailyDocument(date = "2026-06-03", isPeriodDay = true),
            DailyDocument(date = "2026-06-04", bbt = 36.30),
            DailyDocument(date = "2026-06-05", bbt = 36.30),
            DailyDocument(date = "2026-06-06", bbt = 36.35),
            DailyDocument(date = "2026-06-07", bbt = 36.30),
            DailyDocument(date = "2026-06-08", bbt = 37.20, isDisturbedTemp = true, shiftFactors = listOf("alcohol")),
            DailyDocument(date = "2026-06-09", bbt = 36.35),
            DailyDocument(date = "2026-06-10", bbt = 36.30),
            DailyDocument(date = "2026-06-11", bbt = 36.65),
            DailyDocument(date = "2026-06-12", bbt = 36.70),
            DailyDocument(date = "2026-06-13", bbt = 36.65)
        )

        val chartModel = predictor.prepareBbtChartModel(entries, LocalDate.parse("2026-06-01"))

        // 1. Перевіряємо, що спотворена точка позначена як викид (isOutlier = true)
        val outlierPoint = chartModel.points.first { it.date == LocalDate.parse("2026-06-08") }
        assertTrue(outlierPoint.isOutlier)

        // 2. Лінія прикриття (coverline) має дорівнювати максимуму істинних базових точок (36.35), а не викиду (37.20)
        assertNotNull(chartModel.coverline)
        assertEquals(36.35, chartModel.coverline!!, 0.001)

        // 3. День овуляції має бути розрахований коректно (10 червня - день перед підйомом 11 червня, тобто 10-й день циклу)
        assertEquals(10, chartModel.ovulationDay)

        // 4. Перевіряємо розрахунок овуляції через analyze
        val prediction = predictor.analyze(entries, today = LocalDate.parse("2026-06-13"))
        assertNotNull(prediction)
        assertTrue(prediction!!.isOvulationConfirmedByBiomarkers)
        assertEquals(LocalDate.parse("2026-06-10"), prediction.predictedOvulationDate)
    }

    @Test
    fun testValidShiftDetectedDespiteShiftWorkOutliers() {
        // Змінний графік роботи (нічні зміни, безсоння) спотворюють вимірювання 7 і 10 липня.
        // Попри це, алгоритм Sensiplan фільтрує завади та виявляє істинний зсув 12-14 липня.
        val entries = listOf(
            DailyDocument(date = "2026-07-01", isPeriodDay = true),
            DailyDocument(date = "2026-07-02", isPeriodDay = true),
            DailyDocument(date = "2026-07-03", isPeriodDay = true),
            DailyDocument(date = "2026-07-04", bbt = 36.30),
            DailyDocument(date = "2026-07-05", bbt = 36.30),
            DailyDocument(date = "2026-07-06", bbt = 36.25),
            DailyDocument(date = "2026-07-07", bbt = 36.90, shiftFactors = listOf("night shift", "insomnia")),
            DailyDocument(date = "2026-07-08", bbt = 36.30),
            DailyDocument(date = "2026-07-09", bbt = 36.35),
            DailyDocument(date = "2026-07-10", bbt = 37.10, isDisturbedTemp = true),
            DailyDocument(date = "2026-07-11", bbt = 36.30),
            DailyDocument(date = "2026-07-12", bbt = 36.65),
            DailyDocument(date = "2026-07-13", bbt = 36.70),
            DailyDocument(date = "2026-07-14", bbt = 36.75)
        )

        // Перевіряємо роботу фільтра завад
        val docNightShift = entries.first { it.date == "2026-07-07" }
        val docDisturbed = entries.first { it.date == "2026-07-10" }
        val docNormal = entries.first { it.date == "2026-07-11" }

        assertTrue(predictor.isDisturbedBbt(docNightShift))
        assertTrue(predictor.isDisturbedBbt(docDisturbed))
        org.junit.Assert.assertFalse(predictor.isDisturbedBbt(docNormal))

        // Аналіз циклу має підтвердити овуляцію 11 липня (день перед зсувом 12 липня)
        val prediction = predictor.analyze(entries, today = LocalDate.parse("2026-07-14"))
        assertNotNull(prediction)
        assertTrue(prediction!!.isOvulationConfirmedByBiomarkers)
        assertEquals(LocalDate.parse("2026-07-11"), prediction.predictedOvulationDate)

        // Графік має мати coverline = 36.35 (максимум із 36.30, 36.25, 36.30, 36.35, 36.30)
        val chartModel = predictor.prepareBbtChartModel(entries, LocalDate.parse("2026-07-01"))
        assertNotNull(chartModel.coverline)
        assertEquals(36.35, chartModel.coverline!!, 0.001)
        assertEquals(11, chartModel.ovulationDay)
    }

    @Test
    fun testMenstrualPhaseAutoEndsAfter48hWithoutBleeding() {
        // Кровотеча зафіксована в Дні 1-3 (2026-08-01, 2026-08-02, 2026-08-03).
        // У День 4 і День 5 (через 24-48 год) позначок немає.
        val entries = listOf(
            DailyDocument(date = "2026-08-01", flowIntensity = "HEAVY", isPeriodDay = true),
            DailyDocument(date = "2026-08-02", flowIntensity = "MEDIUM", isPeriodDay = true),
            DailyDocument(date = "2026-08-03", flowIntensity = "LIGHT", isPeriodDay = true)
        )

        // На День 5 фаза автоматично має завершитися й перейти в FOLLICULAR,
        // а лічильник днів циклу має дорівнювати 5 (неперервний інкремент).
        val predictionDay5 = predictor.analyze(entries, today = LocalDate.parse("2026-08-05"))
        assertNotNull(predictionDay5)
        assertEquals(CyclePhase.FOLLICULAR, predictionDay5!!.currentPhase)
        assertEquals(5, predictionDay5.currentCycleDay)
    }

    @Test
    fun testContinuousCycleDayCounterAcrossAllPhases() {
        // Цикл 28 днів, кровотеча Дні 1-3 (2026-08-01..2026-08-03).
        val entries = listOf(
            DailyDocument(date = "2026-08-01", isPeriodDay = true),
            DailyDocument(date = "2026-08-02", isPeriodDay = true),
            DailyDocument(date = "2026-08-03", isPeriodDay = true)
        )

        // Перевіряємо неперервність лічби днів 1..28 і коректність фаз
        val pDay1 = predictor.analyze(entries, today = LocalDate.parse("2026-08-01"))
        assertEquals(1, pDay1?.currentCycleDay)
        assertEquals(CyclePhase.MENSTRUAL, pDay1?.currentPhase)

        val pDay3 = predictor.analyze(entries, today = LocalDate.parse("2026-08-03"))
        assertEquals(3, pDay3?.currentCycleDay)
        assertEquals(CyclePhase.MENSTRUAL, pDay3?.currentPhase)

        val pDay4 = predictor.analyze(entries, today = LocalDate.parse("2026-08-04"))
        assertEquals(4, pDay4?.currentCycleDay)
        assertEquals(CyclePhase.FOLLICULAR, pDay4?.currentPhase)

        val pDay8 = predictor.analyze(entries, today = LocalDate.parse("2026-08-08"))
        assertEquals(8, pDay8?.currentCycleDay)
        assertEquals(CyclePhase.FOLLICULAR, pDay8?.currentPhase)

        // Фертильне вікно (овуляторна фаза: 15 серпня розрахункова овуляція, вікно 10-16 серпня)
        val pDay10 = predictor.analyze(entries, today = LocalDate.parse("2026-08-10"))
        assertEquals(10, pDay10?.currentCycleDay)
        assertEquals(CyclePhase.FOLLICULAR, pDay10?.currentPhase)

        val pDay15 = predictor.analyze(entries, today = LocalDate.parse("2026-08-15"))
        assertEquals(15, pDay15?.currentCycleDay)
        assertEquals(CyclePhase.OVULATORY, pDay15?.currentPhase)

        // Лютеїнова фаза (після овуляторного вікна до 28 дня)
        val pDay20 = predictor.analyze(entries, today = LocalDate.parse("2026-08-20"))
        assertEquals(20, pDay20?.currentCycleDay)
        assertEquals(CyclePhase.LUTEAL, pDay20?.currentPhase)

        val pDay28 = predictor.analyze(entries, today = LocalDate.parse("2026-08-28"))
        assertEquals(28, pDay28?.currentCycleDay)
        assertEquals(CyclePhase.LUTEAL, pDay28?.currentPhase)

        // День 29 (затримка)
        val pDay29 = predictor.analyze(entries, today = LocalDate.parse("2026-08-29"))
        assertEquals(29, pDay29?.currentCycleDay)
        assertEquals(CyclePhase.DELAYED, pDay29?.currentPhase)
    }
    @Test
    fun testBackwardLutealOvulationCalculation() {
        val lastStart = LocalDate.parse("2026-05-01")
        val metrics = CycleMetrics(
            averageCycleLength = 30,
            averagePeriodLength = 5,
            cycleVariabilityDays = 3,
            isIrregular = false,
            minCycleLength = 29,
            maxCycleLength = 31,
            lutealPhaseLength = 14
        )

        val (fertStart, fertEnd, peakOvulation) = predictor.calculateAdaptiveFertilityWindow(lastStart, metrics)

        // Прогнозований початок наступного циклу: 2026-05-01 + 30 = 2026-05-31
        val expectedNextCycleStart = lastStart.plusDays(metrics.averageCycleLength.toLong())
        assertEquals(LocalDate.parse("2026-05-31"), expectedNextCycleStart)

        // Овуляція розраховується строго назад від кінця циклу на довжину лютеїнової фази: 2026-05-31 - 14 = 2026-05-17
        assertEquals(LocalDate.parse("2026-05-17"), peakOvulation)
        assertEquals(14L, java.time.temporal.ChronoUnit.DAYS.between(peakOvulation, expectedNextCycleStart))
    }

    @Test
    fun testBiomarkerOverrideSlicesFertilityWindow() {
        // Цикл почався 1 травня 2026. За календарем овуляція очікувалася б 17 травня.
        // Але 11 травня користувачка фіксує "Eggwhite" (тягучий цервікальний слиз).
        val entries = listOf(
            DailyDocument(date = "2026-05-01", isPeriodDay = true),
            DailyDocument(date = "2026-05-02", isPeriodDay = true),
            DailyDocument(date = "2026-05-03", isPeriodDay = true),
            DailyDocument(date = "2026-05-11", cervicalMucus = "Eggwhite"),
            DailyDocument(date = "2026-05-12", cervicalMucus = "DRY"),
            DailyDocument(date = "2026-05-13", cervicalMucus = "DRY"),
            DailyDocument(date = "2026-05-14", cervicalMucus = "DRY")
        )

        val prediction = predictor.analyze(entries, today = LocalDate.parse("2026-05-14"))
        assertNotNull(prediction)

        // Пік слизу («День Пік») був 11 травня -> біомаркерна овуляція зміщується на peakDate + 1 = 12 травня
        assertTrue(prediction!!.isOvulationConfirmedByBiomarkers)
        assertEquals(LocalDate.parse("2026-05-12"), prediction.predictedOvulationDate)

        // Фертильне вікно компактно нарізається навколо біомаркерної дати овуляції:
        // [12 травня - 5 днів .. 12 травня + 1 день] -> [7 травня .. 13 травня] (рівно 7 днів)
        assertEquals(LocalDate.parse("2026-05-07"), prediction.fertilityWindowStart)
        assertEquals(LocalDate.parse("2026-05-13"), prediction.fertilityWindowEnd)
        assertEquals(6L, java.time.temporal.ChronoUnit.DAYS.between(prediction.fertilityWindowStart, prediction.fertilityWindowEnd))
    }

    @Test
    fun testCompactFertilityWindowSize() {
        val lastStart = LocalDate.parse("2026-05-01")
        // Навіть при варіабельному циклі (розкид 26-38 днів) вікно не повинно роздуватися до 15-20 днів
        val metrics = CycleMetrics(
            averageCycleLength = 30,
            averagePeriodLength = 5,
            cycleVariabilityDays = 12,
            isIrregular = true,
            minCycleLength = 26,
            maxCycleLength = 38,
            lutealPhaseLength = 14
        )

        val (fertStart, fertEnd, peakOvulation) = predictor.calculateAdaptiveFertilityWindow(lastStart, metrics)

        // Тривалість вікна рівно 7 днів: [ovulation - 5 .. ovulation + 1]
        val durationDays = java.time.temporal.ChronoUnit.DAYS.between(fertStart, fertEnd) + 1
        assertEquals(7L, durationDays)

        // Вікно не тягнеться від закінчення менструації (5 травня): між закінченням менструації та вікном є фолікулярна фаза
        val periodEnd = lastStart.plusDays(5)
        assertTrue("Початок фертильного вікна ($fertStart) має бути пізніше закінчення менструації ($periodEnd)", fertStart.isAfter(periodEnd))

        // Перевіряємо шкалу ймовірності зачаття Flo
        assertEquals(PregnancyChance.HIGH, predictor.calculatePregnancyChance(peakOvulation, peakOvulation, fertStart, fertEnd))
        assertEquals(PregnancyChance.HIGH, predictor.calculatePregnancyChance(peakOvulation.minusDays(3), peakOvulation, fertStart, fertEnd))
        assertEquals(PregnancyChance.MEDIUM, predictor.calculatePregnancyChance(peakOvulation.minusDays(4), peakOvulation, fertStart, fertEnd))
        assertEquals(PregnancyChance.MEDIUM, predictor.calculatePregnancyChance(peakOvulation.minusDays(5), peakOvulation, fertStart, fertEnd))
        assertEquals(PregnancyChance.LOW, predictor.calculatePregnancyChance(peakOvulation.plusDays(1), peakOvulation, fertStart, fertEnd))
        assertEquals(PregnancyChance.VERY_LOW, predictor.calculatePregnancyChance(peakOvulation.plusDays(2), peakOvulation, fertStart, fertEnd))
    }
    @Test
    fun testDelayedCycleWithoutConfirmedOvulationKeepsFertileWindowOpen() {
        val start = LocalDate.parse("2026-04-01")
        val today = LocalDate.parse("2026-05-16") // 45-й день циклу
        val cycle = com.bileneret.cycletracker.data.local.CycleEntity(
            id = "c1",
            startDate = "2026-04-01",
            endDate = "2026-04-05",
            cycleLength = null
        )
        val docs = (1..5).map { day ->
            DailyDocument(date = "2026-04-%02d".format(day), isPeriodDay = true)
        }
        val metrics = CycleMetrics(averageCycleLength = 28, averagePeriodLength = 5)

        val prediction = predictor.analyze(docs, today = today, cycles = listOf(cycle))
        assertNotNull(prediction)
        assertEquals(CyclePhase.DELAYED, prediction!!.currentPhase)
        org.junit.Assert.assertFalse(prediction.isOvulationPeak)
        // За стандартом Sensiplan/NFP при затримці без підтверджених біомаркерів шанс зачаття підвищений (вікно не закрито)
        assertEquals(FertilityProbability.MEDIUM, prediction.fertilityProbability)
        assertEquals(PregnancyChance.MEDIUM, prediction.pregnancyChance)
        assertTrue("Кінець фертильного вікна має розширюватися до сьогодні при затримці", prediction.fertilityWindowEnd >= today)

        val markup = predictor.calculateCalendarMarkup(listOf(cycle), docs, metrics, today = today)
        val fertileInMay = markup.fertileDates.filter { it.monthValue == today.monthValue }
        assertTrue("fertileDates для затриманого циклу без підтвердження овуляції НЕ закривається", fertileInMay.isNotEmpty())
        assertTrue("fertileDates містить дні затримки", markup.fertileDates.contains(today))
    }

    @Test
    fun testSpottingNeverOpensCycleInCalendarMarkup() {
        // Клінічний інваріант: BleedingIntensity.SPOTTING.isPeriod == false, spotting never opens a cycle (SENSI-01)
        val docs = listOf(
            DailyDocument(date = "2026-04-01", isPeriodDay = true, flowIntensity = "MEDIUM"),
            DailyDocument(date = "2026-04-02", isPeriodDay = true, flowIntensity = "MEDIUM"),
            DailyDocument(date = "2026-04-20", isPeriodDay = false, flowIntensity = "SPOTTING")
        )
        val metrics = CycleMetrics(averageCycleLength = 28, averagePeriodLength = 5)
        val markup = predictor.calculateCalendarMarkup(emptyList(), docs, metrics, today = LocalDate.parse("2026-04-25"))

        org.junit.Assert.assertFalse(
            "Мажучі виділення (SPOTTING) не повинні потрапляти в loggedPeriodDates менструації",
            markup.loggedPeriodDates.contains(LocalDate.parse("2026-04-20"))
        )
        assertTrue(markup.loggedPeriodDates.contains(LocalDate.parse("2026-04-01")))
        assertTrue(markup.loggedPeriodDates.contains(LocalDate.parse("2026-04-02")))
    }

    @Test
    fun testCalendarMarkupPeriodIsNotEntireCycle() {
        // Перевірка: менструальний цикл != менструація. У loggedPeriods і predictedPeriods
        // не повинні потрапляти всі 28 днів циклу!
        val cycle = com.bileneret.cycletracker.data.local.CycleEntity(
            id = "c1",
            startDate = "2026-04-01",
            endDate = "2026-04-28",
            cycleLength = 28
        )
        val docs = listOf(
            DailyDocument(date = "2026-04-01", isPeriodDay = true, flowIntensity = "MEDIUM"),
            DailyDocument(date = "2026-04-02", isPeriodDay = true, flowIntensity = "MEDIUM"),
            DailyDocument(date = "2026-04-03", isPeriodDay = true, flowIntensity = "LIGHT"),
            DailyDocument(date = "2026-04-04", isPeriodDay = true, flowIntensity = "LIGHT")
        )
        val metrics = CycleMetrics(averageCycleLength = 28, averagePeriodLength = 4)
        val today = LocalDate.parse("2026-04-15")
        val markup = predictor.calculateCalendarMarkup(listOf(cycle), docs, metrics, today = today, cyclesAhead = 2)

        // Фактична менструація: лише 4 дні
        assertEquals(4, markup.loggedPeriodDates.size)
        assertTrue(markup.loggedPeriodDates.contains(LocalDate.parse("2026-04-01")))
        assertTrue(markup.loggedPeriodDates.contains(LocalDate.parse("2026-04-04")))
        org.junit.Assert.assertFalse("День 10 циклу не повинен бути в loggedPeriods", markup.loggedPeriodDates.contains(LocalDate.parse("2026-04-10")))
        org.junit.Assert.assertFalse("День 20 циклу не повинен бути в loggedPeriods", markup.loggedPeriodDates.contains(LocalDate.parse("2026-04-20")))

        // Майбутній прогнозований цикл: має мати рівно 4 дні прогнозу менструації, а не 28 днів!
        // Наступний цикл починається 2026-04-29
        val futurePeriodsInNextCycle = markup.predictedPeriodDates.filter { it >= LocalDate.parse("2026-04-29") && it <= LocalDate.parse("2026-05-26") }
        assertEquals("Прогноз менструації в майбутньому циклі має бути 4 дні, а не 28 днів", 4, futurePeriodsInNextCycle.size)
        assertTrue(futurePeriodsInNextCycle.contains(LocalDate.parse("2026-04-29")))
        assertTrue(futurePeriodsInNextCycle.contains(LocalDate.parse("2026-05-02")))
        org.junit.Assert.assertFalse("День 10 наступного циклу не повинен бути червоним прогнозом", futurePeriodsInNextCycle.contains(LocalDate.parse("2026-05-09")))
    }

    @Test
    fun testCocBlisterStateProtocols() {
        // COC-08: Режим 28/0 ніколи не перебуває у фазі кровотечі відміни
        val state28 = predictor.calculateBlisterState(
            regimen = com.bileneret.cycletracker.domain.contraception.CocRegimen.SCHEME_28_0,
            packStartDate = LocalDate.parse("2026-05-01"),
            scheduledTime = java.time.LocalTime.of(21, 0),
            today = LocalDate.parse("2026-05-15")
        )
        org.junit.Assert.assertFalse(state28.isInWithdrawalBleedingPhase)

        // COC-10: Перехід через опівніч при затримці < 12 год не позначається як MISSED
        val stateMidnight = predictor.calculateBlisterState(
            regimen = com.bileneret.cycletracker.domain.contraception.CocRegimen.SCHEME_21_7,
            packStartDate = LocalDate.parse("2026-05-01"),
            scheduledTime = java.time.LocalTime.of(22, 0),
            today = LocalDate.parse("2026-05-02"),
            checkDateTime = java.time.LocalDateTime.parse("2026-05-02T02:00:00") // 4 години затримки від 2026-05-01T22:00
        )
        val pill1 = stateMidnight.pills.first { it.dayInPack == 1 }
        assertEquals(
            "Таблетка із затримкою 4 години (< 12 год) уночі не повинна бути MISSED",
            com.bileneret.cycletracker.domain.contraception.PillStatus.TODAY_PENDING,
            pill1.status
        )

        // COC-05: оцінюється найсвіжіший НЕсуміжний пропуск (Тиждень 3), а не давній пропуск першого тижня.
        // Дні 2..16 випито, тому пропущені лише день 1 і день 17 — неперервної серії немає.
        val stateMissed = predictor.calculateBlisterState(
            regimen = com.bileneret.cycletracker.domain.contraception.CocRegimen.SCHEME_21_7,
            packStartDate = LocalDate.parse("2026-05-01"),
            scheduledTime = java.time.LocalTime.of(21, 0),
            today = LocalDate.parse("2026-05-18"),
            checkDateTime = java.time.LocalDateTime.parse("2026-05-18T23:00:00"),
            takenDates = (2..16).map { LocalDate.of(2026, 5, it) }.toSet() // день 1 пропущено, день 17 пропущено
        )
        assertNotNull(stateMissed.recommendation)
        assertEquals(
            "Рекомендація має будуватися для Тижня 3 (останній пропуск), а не Тижня 1",
            3,
            stateMissed.recommendation?.packWeek
        )
    }

    @Test
    fun testAcogClinicalProfileActiveCycleOligomenorrhea() {
        // ANALYTICS-09: Активний цикл > 38 днів має детектувати олігоменорею
        val activeCycle = com.bileneret.cycletracker.data.local.CycleEntity(
            id = "c_active",
            startDate = "2026-04-01",
            endDate = null,
            cycleLength = null
        )
        val profile = predictor.calculateAcogClinicalProfile(
            cycles = listOf(activeCycle),
            docs = emptyList(),
            today = LocalDate.parse("2026-05-15") // 45 днів від 1 квітня (> 38)
        )
        assertEquals(1, profile.oligomenorrheaCyclesCount)
        assertTrue("Вердикт має згадувати поріг 38 днів", profile.regularityVerdict.contains("38"))
    }

    @Test
    fun testCurrentActivePeriodContinuationPrediction() {
        // Перевірка вимоги Flo:
        // Користувачка позначила менструацію на 19, 20, 21 вересня.
        // Сьогодні 21 вересня. При середній довжині 5 днів залишкові дні (22 і 23 вересня)
        // мають відображатися в календарі як PREDICTED_PERIOD (прогноз).
        val docs = listOf(
            DailyDocument(date = "2026-09-19", isPeriodDay = true),
            DailyDocument(date = "2026-09-20", isPeriodDay = true),
            DailyDocument(date = "2026-09-21", isPeriodDay = true)
        )
        val cycle = com.bileneret.cycletracker.data.local.CycleEntity(
            id = "cycle_sep_19",
            startDate = "2026-09-19",
            endDate = null,
            cycleLength = null
        )
        val today = LocalDate.parse("2026-09-21")
        val metrics = CycleMetrics(averageCycleLength = 28, averagePeriodLength = 5, lutealPhaseLength = 14)

        val markup = predictor.calculateCalendarMarkup(
            cycles = listOf(cycle),
            docs = docs,
            metrics = metrics,
            today = today
        )

        // Прогноз менструації має містити 22 і 23 вересня
        assertTrue(markup.predictedPeriodDates.contains(LocalDate.parse("2026-09-22")))
        assertTrue(markup.predictedPeriodDates.contains(LocalDate.parse("2026-09-23")))

        // Розв'язання клінічного стану через DayStateResolver
        val state22 = com.bileneret.cycletracker.ui.calendar.DayStateResolver.resolveClinicalState(
            date = LocalDate.parse("2026-09-22"),
            today = today,
            doc = null,
            calendarMarkup = markup,
            prediction = null
        )
        assertEquals(com.bileneret.cycletracker.ui.calendar.ClinicalDayState.PREDICTED_PERIOD, state22)

        // Перевірка фертильного вікна та піку овуляції
        val statePeak = com.bileneret.cycletracker.ui.calendar.DayStateResolver.resolveClinicalState(
            date = LocalDate.parse("2026-10-03"),
            today = today,
            doc = null,
            calendarMarkup = markup,
            prediction = null
        )
        assertEquals(com.bileneret.cycletracker.ui.calendar.ClinicalDayState.FERTILE_PEAK, statePeak)

        val stateFertile = com.bileneret.cycletracker.ui.calendar.DayStateResolver.resolveClinicalState(
            date = LocalDate.parse("2026-09-28"),
            today = today,
            doc = null,
            calendarMarkup = markup,
            prediction = null
        )
        assertEquals(com.bileneret.cycletracker.ui.calendar.ClinicalDayState.FERTILE_WINDOW, stateFertile)
    }

    @Test
    fun testUserReportedScenario_18SepPeriodToday22Sep() {
        // Сьогодні 22.09. Користувачка встановила 1 день менструації на 18.09.
        val docs = listOf(
            DailyDocument(date = "2026-09-18", isPeriodDay = true, flowIntensity = "MEDIUM")
        )
        val today = LocalDate.parse("2026-09-22")
        val metrics = CycleMetrics(averageCycleLength = 28, averagePeriodLength = 5, lutealPhaseLength = 14)

        val markup = predictor.calculateCalendarMarkup(
            cycles = emptyList(),
            docs = docs,
            metrics = metrics,
            today = today
        )

        // Прогноз менструації ЗОБОВ'ЯЗАНИЙ пунктиром продовжити поточний цикл на 19, 20, 21, 22 вересня
        assertTrue("19.09 має бути в прогнозі", markup.predictedPeriodDates.contains(LocalDate.parse("2026-09-19")))
        assertTrue("20.09 має бути в прогнозі", markup.predictedPeriodDates.contains(LocalDate.parse("2026-09-20")))
        assertTrue("21.09 має бути в прогнозі", markup.predictedPeriodDates.contains(LocalDate.parse("2026-09-21")))
        assertTrue("22.09 має бути в прогнозі", markup.predictedPeriodDates.contains(LocalDate.parse("2026-09-22")))

        // 19.09 позначено менструацією -> перевіряємо розділення фолікулярної фази та піку овуляції
        val docs19 = listOf(
            DailyDocument(date = "2026-09-19", isPeriodDay = true, flowIntensity = "MEDIUM")
        )
        val pFollicular = predictor.analyze(docs19, today = LocalDate.parse("2026-09-28"))
        assertEquals(CyclePhase.FOLLICULAR, pFollicular?.currentPhase)

        val pOvulationPeak = predictor.analyze(docs19, today = LocalDate.parse("2026-10-03"))
        assertEquals(CyclePhase.OVULATORY, pOvulationPeak?.currentPhase)
    }

    @Test
    fun testIsPeriodDayEntryPriority() {
        // 1. Explicit SPOTTING flow intensity overrides isPeriodDay = true
        val spottingDoc = DailyDocument(date = "2026-09-01", isPeriodDay = true, flowIntensity = "SPOTTING")
        org.junit.Assert.assertFalse(predictor.isPeriodDayEntry(spottingDoc))

        // 2. Explicit MEDIUM flow intensity overrides isPeriodDay = false
        val mediumDoc = DailyDocument(date = "2026-09-02", isPeriodDay = false, flowIntensity = "MEDIUM")
        assertTrue(predictor.isPeriodDayEntry(mediumDoc))

        // 3. Blank flow intensity falls back to isPeriodDay flag
        val blankPeriodDoc = DailyDocument(date = "2026-09-03", isPeriodDay = true, flowIntensity = "")
        assertTrue(predictor.isPeriodDayEntry(blankPeriodDoc))

        val blankNonPeriodDoc = DailyDocument(date = "2026-09-04", isPeriodDay = false, flowIntensity = "")
        org.junit.Assert.assertFalse(predictor.isPeriodDayEntry(blankNonPeriodDoc))
    }

    @Test
    fun testCalculateRollingAverageIncludesCyclesUpTo55Days() {
        // Цикли довжиною 50 днів (у діапазоні 18..55) не повинні відфільтровуватися як артефакти
        val cycleLengths = listOf(28, 50, 30)
        val avg = predictor.calculateRollingAverageCycleLength(cycleLengths)
        // Якби 50 відфільтрувалося в 21..45, то середнє бралося б по (28, 30) ~ 29.3
        // З 50 днями зважене середнє: (28*1 + 50*2 + 30*3) / (1 + 2 + 3) = (28 + 100 + 90) / 6 = 218 / 6 = 36.33
        assertEquals(36.33, avg, 0.1)
    }

    @Test
    fun testGenerateFuturePredictionsChainsIteratively() {
        val start = LocalDate.parse("2026-09-01")
        val metrics = CycleMetrics(averageCycleLength = 30, averagePeriodLength = 5, lutealPhaseLength = 14)
        val predictions = predictor.generateFuturePredictions(start, metrics, cyclesAhead = 3)

        assertEquals(3, predictions.size)
        assertEquals(LocalDate.parse("2026-10-01"), predictions[0].startDate)
        assertEquals(LocalDate.parse("2026-10-31"), predictions[1].startDate)
        assertEquals(LocalDate.parse("2026-11-30"), predictions[2].startDate)
    }

    @Test
    fun testLateConfirmedOvulationPreventsFalseDelayedPhase() {
        // B2-04: овуляція підтверджена тестом ЛГ 5 червня -> очікувані місячні 6 червня + 14 = 20 червня.
        // Середня довжина циклу (28) уже «вичерпана», але затримки ще немає.
        val cycle = com.bileneret.cycletracker.data.local.CycleEntity(
            id = "c1",
            startDate = "2026-05-01",
            endDate = null,
            cycleLength = null
        )
        val docs = listOf(
            DailyDocument(date = "2026-05-01", isPeriodDay = true),
            DailyDocument(date = "2026-05-02", isPeriodDay = true),
            DailyDocument(date = "2026-05-03", isPeriodDay = true),
            DailyDocument(date = "2026-06-05", ovulationTestResult = "+")
        )

        val prediction = predictor.analyze(
            entries = docs,
            today = LocalDate.parse("2026-06-12"),
            cycles = listOf(cycle)
        )

        assertNotNull(prediction)
        assertTrue(prediction!!.isOvulationConfirmedByBiomarkers)
        assertEquals(LocalDate.parse("2026-06-06"), prediction.predictedOvulationDate)
        org.junit.Assert.assertNotEquals(
            "При підтвердженій овуляції не можна показувати затримку до дати овуляція + лютеїнова фаза",
            CyclePhase.DELAYED,
            prediction.currentPhase
        )
        assertEquals(CyclePhase.LUTEAL, prediction.currentPhase)
        assertTrue(prediction.daysUntilNextCycle > 0)
    }
}
