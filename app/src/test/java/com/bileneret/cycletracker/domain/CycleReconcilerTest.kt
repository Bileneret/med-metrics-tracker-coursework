package com.bileneret.cycletracker.domain

import com.bileneret.cycletracker.data.DailyDocument
import com.bileneret.cycletracker.data.local.CycleEntity
import com.bileneret.cycletracker.data.model.log.BleedingIntensity
import com.bileneret.cycletracker.services.CycleMetrics
import com.bileneret.cycletracker.services.PhasePredictor
import com.bileneret.cycletracker.ui.calendar.ClinicalDayState
import com.bileneret.cycletracker.ui.calendar.DayStateResolver
import com.bileneret.cycletracker.services.CyclePhase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class CycleReconcilerTest {

    @Test
    fun reconcile_isIdempotentAndUsesDeterministicIds() {
        // B2-10: повторна реконсиляція тих самих документів не повинна змінювати ідентичність циклів
        val docs = listOf(
            DailyDocument(date = "2026-03-01", isPeriodDay = true, flowIntensity = "MEDIUM"),
            DailyDocument(date = "2026-03-02", isPeriodDay = true, flowIntensity = "LIGHT"),
            DailyDocument(date = "2026-03-29", isPeriodDay = true, flowIntensity = "MEDIUM"),
            DailyDocument(date = "2026-03-30", isPeriodDay = true, flowIntensity = "LIGHT")
        )

        val first = CycleReconciler.reconcileInternal(emptyList(), docs)
        val second = CycleReconciler.reconcileInternal(first, docs)

        assertEquals(first.size, second.size)
        assertEquals(first.map { it.id }, second.map { it.id })
        assertTrue(
            "Нові цикли мають отримувати детермінований id виду cycle_<ISO-дата>",
            first.any { it.id == "cycle_2026-03-01" } && first.any { it.id == "cycle_2026-03-29" }
        )
    }

    @Test
    fun clinicalInvariant_spottingNeverOpensPeriod() {
        assertFalse("Spotting is strictly non-period", BleedingIntensity.SPOTTING.isPeriod)
    }

    @Test
    fun spottingBleeding_doesNotCreateNewCycleEntity() {
        val existingCycles = listOf(
            CycleEntity(
                id = "c1",
                startDate = "2026-04-01",
                endDate = null,
                cycleLength = null
            )
        )

        // Документ із мажучими виділеннями (SPOTTING)
        val docs = listOf(
            DailyDocument(date = "2026-05-01", isPeriodDay = false, flowIntensity = "SPOTTING")
        )

        val reconciled = CycleReconciler.reconcileInternal(existingCycles, docs)
        assertEquals(1, reconciled.size)
        assertEquals("2026-04-01", reconciled[0].startDate)
        assertNull(reconciled[0].endDate)
    }

    @Test
    fun markingPeriodStart_createsCycleEntityAndClosesPrevious() {
        val existingCycles = listOf(
            CycleEntity(
                id = "c1",
                startDate = "2026-04-01",
                endDate = null,
                cycleLength = null
            )
        )

        val docs = listOf(
            DailyDocument(date = "2026-05-01", isPeriodDay = true, flowIntensity = "MEDIUM"),
            DailyDocument(date = "2026-05-02", isPeriodDay = true, flowIntensity = "LIGHT")
        )

        val reconciled = CycleReconciler.reconcileInternal(existingCycles, docs)
        assertEquals(2, reconciled.size)
        // Перший цикл c1 закрито днем до початку другого
        assertEquals("2026-04-01", reconciled[0].startDate)
        assertEquals("2026-04-30", reconciled[0].endDate)
        assertEquals(30, reconciled[0].cycleLength)

        // Другий цикл відкрито
        assertEquals("2026-05-01", reconciled[1].startDate)
        assertNull(reconciled[1].endDate)
        assertNull(reconciled[1].cycleLength)
    }

    @Test
    fun unmarkingPeriod_rollsBackCycleAndReopensPreviousActiveCycle() {
        val existingCycles = listOf(
            CycleEntity(
                id = "c1",
                startDate = "2026-04-01",
                endDate = "2026-04-30",
                cycleLength = 30
            ),
            CycleEntity(
                id = "c2_phantom",
                startDate = "2026-05-01",
                endDate = null,
                cycleLength = null
            )
        )

        // Користувачка скасувала менструацію на 2026-05-01 (зняла позначку)
        val docs = listOf(
            DailyDocument(date = "2026-05-01", isPeriodDay = false, flowIntensity = "")
        )

        val reconciled = CycleReconciler.reconcileInternal(existingCycles, docs)

        // Фантомний цикл c2 видалено, а c1 знову став єдиним і активним (endDate = null)
        assertEquals(1, reconciled.size)
        assertEquals("2026-04-01", reconciled[0].startDate)
        assertNull(reconciled[0].endDate)
        assertNull(reconciled[0].cycleLength)
    }

    @Test
    fun batchSave_correctlyReconcilesMultipleCycles() {
        val existingCycles = emptyList<CycleEntity>()
        val docs = listOf(
            // Цикл 1: 1 - 4 березня
            DailyDocument(date = "2026-03-01", isPeriodDay = true, flowIntensity = "HEAVY"),
            DailyDocument(date = "2026-03-02", isPeriodDay = true, flowIntensity = "MEDIUM"),
            DailyDocument(date = "2026-03-03", isPeriodDay = true, flowIntensity = "LIGHT"),
            DailyDocument(date = "2026-03-04", isPeriodDay = true, flowIntensity = "LIGHT"),
            // Цикл 2: 29 березня - 1 квітня
            DailyDocument(date = "2026-03-29", isPeriodDay = true, flowIntensity = "MEDIUM"),
            DailyDocument(date = "2026-03-30", isPeriodDay = true, flowIntensity = "LIGHT"),
            DailyDocument(date = "2026-03-31", isPeriodDay = true, flowIntensity = "LIGHT")
        )

        val reconciled = CycleReconciler.reconcileInternal(existingCycles, docs)
        assertEquals(2, reconciled.size)

        assertEquals("2026-03-01", reconciled[0].startDate)
        assertEquals("2026-03-28", reconciled[0].endDate)
        assertEquals(28, reconciled[0].cycleLength)

        assertEquals("2026-03-29", reconciled[1].startDate)
        assertNull(reconciled[1].endDate)
        assertNull(reconciled[1].cycleLength)
    }

    @Test
    fun splitBleeding_oneDryDay_mergesIntoSingleCycle() {
        val existingCycles = emptyList<CycleEntity>()
        // День 1: виділення, День 2: сухо / пауза, День 3: виділення
        val docs = listOf(
            DailyDocument(date = "2026-03-01", isPeriodDay = true, flowIntensity = "MEDIUM"),
            DailyDocument(date = "2026-03-03", isPeriodDay = true, flowIntensity = "LIGHT")
        )

        val reconciled = CycleReconciler.reconcileInternal(existingCycles, docs)
        assertEquals("Пауза в 1 сухий день зобов'язана об'єднуватися в один менструальний цикл", 1, reconciled.size)
        assertEquals("2026-03-01", reconciled[0].startDate)
        assertNull(reconciled[0].endDate)
        assertNull(reconciled[0].cycleLength)
    }

    @Test
    fun splitBleeding_twoDryDays_mergesIntoSingleCycle() {
        val existingCycles = emptyList<CycleEntity>()
        // П'ятниця: виділення, Субота: сухо, Неділя: сухо, Понеділок: виділення (розрив 2 сухих дні)
        val docs = listOf(
            DailyDocument(date = "2026-03-06", isPeriodDay = true, flowIntensity = "HEAVY"),
            DailyDocument(date = "2026-03-09", isPeriodDay = true, flowIntensity = "MEDIUM")
        )

        val reconciled = CycleReconciler.reconcileInternal(existingCycles, docs)
        assertEquals("Розрив у 2 сухі дні має об'єднуватися в один менструальний епізод", 1, reconciled.size)
        assertEquals("2026-03-06", reconciled[0].startDate)
        assertNull(reconciled[0].endDate)
        assertNull(reconciled[0].cycleLength)
    }

    @Test
    fun splitBleeding_preExistingSplitCycleEntities_areDeduplicated() {
        // Ситуація: у БД раніше помилково записалися 2 сутності з розривом 2 дні
        val existingCycles = listOf(
            CycleEntity(id = "c1", startDate = "2026-03-01", endDate = "2026-03-02", cycleLength = 2),
            CycleEntity(id = "c2_split", startDate = "2026-03-03", endDate = null, cycleLength = null)
        )
        val docs = listOf(
            DailyDocument(date = "2026-03-01", isPeriodDay = true, flowIntensity = "MEDIUM"),
            DailyDocument(date = "2026-03-03", isPeriodDay = true, flowIntensity = "LIGHT")
        )

        val reconciled = CycleReconciler.reconcileInternal(existingCycles, docs)
        assertEquals("Помилково розбитий цикл має дедуплікуватися в один", 1, reconciled.size)
        assertEquals("2026-03-01", reconciled[0].startDate)
        assertNull(reconciled[0].endDate)
        assertNull(reconciled[0].cycleLength)
    }

    @Test
    fun ovulationDayPeriod_andRollback_restoresOriginalCycleAndMarkup() {
        val predictor = PhasePredictor()
        val c1 = CycleEntity(id = "c1", startDate = "2026-03-01", endDate = null, cycleLength = null)
        val initialDocs = listOf(
            DailyDocument(date = "2026-03-01", isPeriodDay = true, flowIntensity = "MEDIUM")
        )

        val testToday = LocalDate.parse("2026-03-10")
        val metrics = CycleMetrics(averageCycleLength = 28, averagePeriodLength = 5, lutealPhaseLength = 14)
        val initialMarkup = predictor.calculateCalendarMarkup(listOf(c1), initialDocs, metrics, testToday)
        val ovulationPeakDate = LocalDate.parse("2026-03-15") // 2026-03-01 + 28 - 14 = 2026-03-15

        assertTrue("Спочатку 15 березня є піком овуляції", initialMarkup.ovulationDates.contains(ovulationPeakDate))

        // 1. Помилково ставиться менструація на день овуляції (2026-03-15)
        val errorDoc = DailyDocument(date = "2026-03-15", isPeriodDay = true, flowIntensity = "MEDIUM")
        val errorDocs = initialDocs + listOf(errorDoc)
        val reconciledWithError = CycleReconciler.reconcileInternal(listOf(c1), errorDocs)

        // Попередній цикл закрито днем до нового (якщо довжина >= 16) або об'єднано, але день пофарбований як менструація
        val errorState = DayStateResolver.resolveClinicalState(
            date = ovulationPeakDate,
            today = testToday,
            doc = errorDoc,
            calendarMarkup = predictor.calculateCalendarMarkup(reconciledWithError, errorDocs, metrics, testToday),
            prediction = null
        )
        assertEquals(ClinicalDayState.LOGGED_PERIOD, errorState)

        // 2. Відкат: користувачка знімає менструацію на 2026-03-15 (ставить NONE / isPeriodDay = false)
        val rollbackDoc = DailyDocument(date = "2026-03-15", isPeriodDay = false, flowIntensity = "NONE")
        val rollbackDocs = initialDocs + listOf(rollbackDoc)
        val reconciledRollback = CycleReconciler.reconcileInternal(reconciledWithError, rollbackDocs)

        // Має залишитися рівно один вихідний активний цикл c1
        assertEquals(1, reconciledRollback.size)
        assertEquals("2026-03-01", reconciledRollback[0].startDate)
        assertNull(reconciledRollback[0].endDate)

        val restoredMarkup = predictor.calculateCalendarMarkup(reconciledRollback, rollbackDocs, metrics, testToday)
        assertTrue("Пік овуляції зобов'язаний відновитися в розмітці", restoredMarkup.ovulationDates.contains(ovulationPeakDate))

        val restoredState = DayStateResolver.resolveClinicalState(
            date = ovulationPeakDate,
            today = testToday,
            doc = rollbackDoc,
            calendarMarkup = restoredMarkup,
            prediction = null
        )
        assertEquals("Колір дня зобов'язаний повернутися до бірюзово-блакитного піку овуляції", ClinicalDayState.FERTILE_PEAK, restoredState)
    }

    @Test
    fun midCycleSpotting_doesNotCreateCycleAndKeepsOvulationMarkup() {
        val predictor = PhasePredictor()
        val c1 = CycleEntity(id = "c1", startDate = "2026-03-01", endDate = null, cycleLength = null)
        val docs = listOf(
            DailyDocument(date = "2026-03-01", isPeriodDay = true, flowIntensity = "MEDIUM"),
            // Мазання на 14-й день циклу
            DailyDocument(date = "2026-03-14", isPeriodDay = false, flowIntensity = "SPOTTING")
        )

        val reconciled = CycleReconciler.reconcileInternal(listOf(c1), docs)
        assertEquals("Мазання не створює новий CycleEntity", 1, reconciled.size)
        assertEquals("2026-03-01", reconciled[0].startDate)
        assertNull(reconciled[0].endDate)

        val metrics = CycleMetrics(averageCycleLength = 28, averagePeriodLength = 5, lutealPhaseLength = 14)
        val markup = predictor.calculateCalendarMarkup(reconciled, docs, metrics, LocalDate.parse("2026-03-20"))

        val state = DayStateResolver.resolveClinicalState(
            date = LocalDate.parse("2026-03-14"),
            today = LocalDate.parse("2026-03-20"),
            doc = docs[1],
            calendarMarkup = markup,
            prediction = null
        )
        assertEquals("День мазання має коралово-янтарний статус SPOTTING", ClinicalDayState.SPOTTING, state)
    }

    @Test
    fun midCycleAnomalousBleeding_metrorrhagia_doesNotCreateCycleAndPreservesNextPeriodStart() {
        val predictor = PhasePredictor()
        val c1 = CycleEntity(id = "c1", startDate = "2026-03-01", endDate = null, cycleLength = null)
        val docs = listOf(
            DailyDocument(date = "2026-03-01", isPeriodDay = true, flowIntensity = "HEAVY"),
            DailyDocument(date = "2026-03-02", isPeriodDay = true, flowIntensity = "MEDIUM"),
            DailyDocument(date = "2026-03-03", isPeriodDay = true, flowIntensity = "MEDIUM"),
            DailyDocument(date = "2026-03-04", isPeriodDay = true, flowIntensity = "LIGHT"),
            // День 10: аномальна міжменструальна кровотеча (метроррагія / стрес)
            DailyDocument(date = "2026-03-10", isPeriodDay = true, flowIntensity = "HEAVY"),
            // День 28: настання наступної регулярної менструації
            DailyDocument(date = "2026-03-28", isPeriodDay = true, flowIntensity = "MEDIUM")
        )

        // 1. Перевіряємо екстракцію стартів
        val starts = predictor.extractPeriodStartDates(docs)
        assertEquals("Має бути рівно 2 старти циклу: 1 березня і 28 березня", listOf(LocalDate.parse("2026-03-01"), LocalDate.parse("2026-03-28")), starts)

        // 2. Перевіряємо звірку з CycleEntity
        val reconciled = CycleReconciler.reconcileInternal(listOf(c1), docs)
        assertEquals("Має бути рівно 2 цикли (вихідний і той, що почався 28 березня)", 2, reconciled.size)
        assertEquals("2026-03-01", reconciled[0].startDate)
        assertEquals("2026-03-27", reconciled[0].endDate)
        assertEquals(27, reconciled[0].cycleLength)
        assertEquals("2026-03-28", reconciled[1].startDate)
        assertNull(reconciled[1].endDate)

        // 3. Перевіряємо, що фаза в сухий день 11 не вважається менструальною паузою
        val metrics = CycleMetrics(averageCycleLength = 28, averagePeriodLength = 5, lutealPhaseLength = 14)
        val phaseDay11 = predictor.detectCurrentPhase(
            targetDate = LocalDate.parse("2026-03-11"),
            lastPeriodStart = LocalDate.parse("2026-03-01"),
            metrics = metrics,
            entries = docs
        )
        assertNotEquals("Сухий день 11 не повинен визначатися як менструальна пауза", CyclePhase.MENSTRUAL, phaseDay11)
    }
}
