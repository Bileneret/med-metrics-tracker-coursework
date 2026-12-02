package com.bileneret.cycletracker

import com.bileneret.cycletracker.data.DailyDocument
import com.bileneret.cycletracker.data.local.CycleEntity
import com.bileneret.cycletracker.services.PhasePredictor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CycleTrendsCalculationTest {

    private val predictor = PhasePredictor()

    @Test
    fun testCycleTrendMetricsCalculationAndExclusionOfActiveCycle() {
        // Створюємо 3 завершені цикли (26, 28, 32 дні) та 1 активний цикл
        val completed1 = CycleEntity(
            id = "c1",
            startDate = "2026-01-01",
            endDate = "2026-01-05",
            cycleLength = 26
        )
        val completed2 = CycleEntity(
            id = "c2",
            startDate = "2026-01-27",
            endDate = "2026-01-31",
            cycleLength = 28
        )
        val completed3 = CycleEntity(
            id = "c3",
            startDate = "2026-02-24",
            endDate = "2026-03-01",
            cycleLength = 32
        )
        val activeCycle = CycleEntity(
            id = "c_active",
            startDate = "2026-03-28",
            endDate = null,
            cycleLength = null
        )

        val cycles = listOf(completed1, completed2, completed3, activeCycle)
        val metrics = predictor.calculateCycleTrendMetrics(cycles)

        // Активний цикл має бути виключений з історичних завершених метрик
        assertEquals(3, metrics.historicalCycles.size)
        assertEquals(26, metrics.minCycleLength)
        assertEquals(32, metrics.maxCycleLength)
        // Розкид (варіабельність min-max): 32 - 26 = 6
        assertEquals(6, metrics.cycleLengthVariance)
        // Медіана довжини за стандартом ACOG: [26, 28, 32] -> 28
        assertEquals(28, metrics.averageCycleLength)
        // Середня тривалість менструації: (5 + 5 + 6) / 3 = 16 / 3 = 5.33 -> 5
        assertEquals(5, metrics.averagePeriodLength)
    }

    @Test
    fun testLutealPhaseStabilityWithConfirmedOvulations() {
        // Цикл 1: старт 2026-01-01, довжина 28, овуляція на 15 день -> лютеїнова = 14 днів.
        // Цикл 2: старт 2026-01-29, довжина 28, овуляція на 14 день -> лютеїнова = 15 днів.
        val cycles = listOf(
            CycleEntity("c1", "2026-01-01", "2026-01-05", 28),
            CycleEntity("c2", "2026-01-29", "2026-02-02", 28)
        )
        val docs = listOf(
            DailyDocument(date = "2026-01-14", ovulationTestResult = "+"), // овуляція 2026-01-15 (день 15)
            DailyDocument(date = "2026-02-10", ovulationTestResult = "+")  // овуляція 2026-02-11 (день 14)
        )

        val stableMetrics = predictor.calculateCycleTrendMetrics(cycles, docs)
        assertNotNull(stableMetrics.averageLutealPhaseLength)
        assertEquals(15, stableMetrics.typicalOvulationDay)
        assertEquals(15, stableMetrics.averageLutealPhaseLength)
        assertTrue("Лютеїнова фаза стабільна при розкиді <= 1.5 дня", stableMetrics.isLutealPhaseStable)

        // Нестабільна лютеїнова фаза: розкид > 2 днів
        val unstableDocs = listOf(
            DailyDocument(date = "2026-01-14", ovulationTestResult = "+"), // овуляція 2026-01-15 (лютеїнова = 14)
            DailyDocument(date = "2026-02-16", ovulationTestResult = "+")  // овуляція 2026-02-17 (лютеїнова = 9) -> розкид 5 днів
        )
        val unstableMetrics = predictor.calculateCycleTrendMetrics(cycles, unstableDocs)
        assertFalse("Лютеїнова фаза нестабільна при розкиді > 2 днів", unstableMetrics.isLutealPhaseStable)
    }

    @Test
    fun testSymptomDistributionAcrossFourPhases() {
        val cycles = listOf(
            CycleEntity("c1", "2026-01-01", "2026-01-05", 28),
            CycleEntity("c2", "2026-01-29", "2026-02-02", 28)
        )

        val docs = listOf(
            // Симптом у день істинної кровотечі -> строго менструальна фаза
            DailyDocument(date = "2026-01-02", isPeriodDay = true, symptoms = listOf("Спазми")),
            // Симптом у фолікулярній фазі (між менструацією та вікном зачаття)
            DailyDocument(date = "2026-01-07", isPeriodDay = false, symptoms = listOf("Головний біль")),
            // Симптом в овуляторному вікні
            DailyDocument(date = "2026-01-12", isPeriodDay = false, symptoms = listOf("Здуття")),
            // Симптоми в лютеїновій фазі
            DailyDocument(date = "2026-01-22", isPeriodDay = false, symptoms = listOf("Дратівливість", "Спазми")),
            DailyDocument(date = "2026-01-25", isPeriodDay = false, symptoms = listOf("Дратівливість"))
        )

        val frequencies = predictor.calculateSymptomPhaseFrequency(cycles, docs)

        val crampsFreq = frequencies.firstOrNull { it.symptomName == "Спазми" }
        assertNotNull(crampsFreq)
        assertEquals(1, crampsFreq!!.menstrualCount)
        assertEquals(0, crampsFreq.follicularCount)
        assertEquals(0, crampsFreq.ovulatoryCount)
        assertEquals(1, crampsFreq.lutealCount)
        assertEquals(2, crampsFreq.totalOccurrences)

        val headacheFreq = frequencies.firstOrNull { it.symptomName == "Головний біль" }
        assertNotNull(headacheFreq)
        assertEquals(0, headacheFreq!!.menstrualCount)
        assertEquals(1, headacheFreq.follicularCount)
        assertEquals(0, headacheFreq.ovulatoryCount)
        assertEquals(0, headacheFreq.lutealCount)

        val bloatingFreq = frequencies.firstOrNull { it.symptomName == "Здуття" }
        assertNotNull(bloatingFreq)
        assertEquals(1, bloatingFreq!!.ovulatoryCount)

        val irritFreq = frequencies.firstOrNull { it.symptomName == "Дратівливість" }
        assertNotNull(irritFreq)
        assertEquals(2, irritFreq!!.lutealCount)
        assertEquals(2, irritFreq.totalOccurrences)
    }
}
