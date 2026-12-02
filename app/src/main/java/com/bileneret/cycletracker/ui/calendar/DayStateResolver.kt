package com.bileneret.cycletracker.ui.calendar

import com.bileneret.cycletracker.data.DailyDocument
import com.bileneret.cycletracker.data.model.log.BleedingIntensity
import com.bileneret.cycletracker.services.CalendarMarkup
import com.bileneret.cycletracker.services.CyclePhase
import com.bileneret.cycletracker.services.CyclePrediction
import com.bileneret.cycletracker.ui.dashboard.state.TrackPosition
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

/**
 * Чистий детермінований резолвер станів днів для календаря та тижневої смуги.
 * Забезпечує єдине джерело істини та суворе дотримання клінічних пріоритетів.
 */
object DayStateResolver {

    private val UA_LOCALE = Locale.forLanguageTag("uk-UA")

    /**
     * Перевірка, чи є документ днем менструації (з дотриманням інваріанта SPOTTING).
     */
    fun isPeriodEntry(doc: DailyDocument?): Boolean {
        if (doc == null) return false
        val intensity = BleedingIntensity.fromValue(doc.flowIntensity)
        if (intensity == BleedingIntensity.SPOTTING ||
            doc.flowIntensity.trim().equals("SPOTTING", ignoreCase = true)
        ) {
            return false
        }
        if (doc.flowIntensity.trim().equals("NONE", ignoreCase = true)) {
            return false
        }
        if (doc.isPeriodDay) {
            return true
        }
        return intensity.isPeriod
    }

    /**
     * Перевірка, чи є документ мажучими виділеннями (SPOTTING).
     */
    fun isSpottingEntry(doc: DailyDocument?): Boolean {
        if (doc == null) return false
        val intensity = BleedingIntensity.fromValue(doc.flowIntensity)
        return intensity == BleedingIntensity.SPOTTING ||
                doc.flowIntensity.trim().equals("SPOTTING", ignoreCase = true)
    }

    /**
     * Перевірка наявності будь-яких користувацьких позначок на день.
     */
    fun hasEntries(doc: DailyDocument?): Boolean {
        if (doc == null) return false
        return doc.notes.isNotBlank() || doc.symptoms.isNotEmpty() || doc.quickSymptoms.isNotEmpty() ||
                doc.moods.isNotEmpty() || doc.moodLevel >= 0 || doc.bbt != null || doc.weightKg != null ||
                doc.sexType.isNotBlank() || doc.intimacyTags.isNotEmpty() || doc.shiftFactors.isNotEmpty() ||
                doc.cervicalMucus.isNotBlank() || doc.ovulationTestResult != null || doc.flowIntensity.isNotBlank() ||
                doc.totalWater > 0 || doc.totalCoffee > 0 || doc.totalPills > 0
    }

    /**
     * Визначення клінічного стану дня зі строгою ієрархією пріоритетів:
     * ФАКТ (Період / Споттинг) > Підтверджена овуляція > Затримка (DELAYED) >
     * Фертильне вікно / Пік > Прогноз менструації > Звичайний день.
     */
    fun resolveClinicalState(
        date: LocalDate,
        today: LocalDate,
        doc: DailyDocument?,
        calendarMarkup: CalendarMarkup,
        prediction: CyclePrediction?
    ): ClinicalDayState {
        // 1. Фактичний лог менструації
        val isLoggedPeriod = isPeriodEntry(doc) || calendarMarkup.loggedPeriodDates.contains(date)
        if (isLoggedPeriod) {
            return ClinicalDayState.LOGGED_PERIOD
        }

        // 2. Фактичний лог мажучих виділень (SPOTTING ніколи не відкриває цикл)
        if (isSpottingEntry(doc)) {
            return ClinicalDayState.SPOTTING
        }

        // 3. Овуляція, підтверджена біомаркерами (Sensiplan 3/6 або тест ЛГ)
        if (calendarMarkup.confirmedOvulationDates.contains(date)) {
            return ClinicalDayState.CONFIRMED_OVULATION
        }

        // 4. Клінічна затримка (DELAYED)
        val isCycleDelayed = prediction?.currentPhase == CyclePhase.DELAYED
        val delayedThresholdDate = prediction?.predictedNextCycleStartDate
        val isDelayed = isCycleDelayed && delayedThresholdDate != null &&
                !date.isBefore(delayedThresholdDate) && !date.isAfter(today)
        if (isDelayed) {
            return ClinicalDayState.DELAYED
        }

        // 5. Фертильне вікно та пік
        // Пік овуляції відображається в майбутньому або якщо підтверджений
        if (calendarMarkup.ovulationDates.contains(date) && (!date.isBefore(today) || calendarMarkup.confirmedOvulationDates.contains(date))) {
            return ClinicalDayState.FERTILE_PEAK
        }
        if (calendarMarkup.fertileDates.contains(date)) {
            return ClinicalDayState.FERTILE_WINDOW
        }

        // 6. Прогноз менструації (за відсутності фактичного логу)
        if (calendarMarkup.predictedPeriodDates.contains(date) && !isLoggedPeriod) {
            return ClinicalDayState.PREDICTED_PERIOD
        }

        return ClinicalDayState.NORMAL
    }

    /**
     * Визначення належності двох станів до одного безперервного треку.
     */
    fun areSameTrack(s1: ClinicalDayState, s2: ClinicalDayState): Boolean = when {
        s1 == ClinicalDayState.NORMAL || s2 == ClinicalDayState.NORMAL -> false
        s1 == ClinicalDayState.SPOTTING || s2 == ClinicalDayState.SPOTTING -> false
        s1 == ClinicalDayState.DELAYED || s2 == ClinicalDayState.DELAYED -> false
        (s1 == ClinicalDayState.LOGGED_PERIOD || s1 == ClinicalDayState.PREDICTED_PERIOD) &&
                (s2 == ClinicalDayState.LOGGED_PERIOD || s2 == ClinicalDayState.PREDICTED_PERIOD) -> true
        (s1 == ClinicalDayState.FERTILE_WINDOW || s1 == ClinicalDayState.FERTILE_PEAK || s1 == ClinicalDayState.CONFIRMED_OVULATION) &&
                (s2 == ClinicalDayState.FERTILE_WINDOW || s2 == ClinicalDayState.FERTILE_PEAK || s2 == ClinicalDayState.CONFIRMED_OVULATION) -> true
        else -> false
    }

    /**
     * Обчислення положення клітинки в треку (START, MIDDLE, END, SINGLE).
     */
    fun resolveTrackPosition(
        hasPrev: Boolean,
        hasNext: Boolean,
        state: ClinicalDayState
    ): TrackPosition {
        if (!state.hasTrack()) return TrackPosition.SINGLE
        return when {
            hasPrev && hasNext -> TrackPosition.MIDDLE
            !hasPrev && hasNext -> TrackPosition.START
            hasPrev && !hasNext -> TrackPosition.END
            else -> TrackPosition.SINGLE
        }
    }

    /**
     * Фасадна функція для отримання повної UI-моделі дня.
     */
    fun resolveDayUiModel(
        date: LocalDate,
        selectedDate: LocalDate,
        today: LocalDate,
        doc: DailyDocument?,
        calendarMarkup: CalendarMarkup,
        prediction: CyclePrediction?,
        hasPrevInRow: Boolean,
        hasNextInRow: Boolean,
        includeDayOfWeek: Boolean = false
    ): DayUiModel {
        val state = resolveClinicalState(date, today, doc, calendarMarkup, prediction)
        val trackPosition = resolveTrackPosition(hasPrevInRow, hasNextInRow, state)
        val dayOfWeekShort = if (includeDayOfWeek) {
            date.dayOfWeek.getDisplayName(TextStyle.SHORT, UA_LOCALE).uppercase().take(2)
        } else null

        return DayUiModel(
            date = date,
            dayNumber = date.dayOfMonth,
            dayOfWeekShort = dayOfWeekShort,
            state = state,
            trackPosition = trackPosition,
            isSelected = (date == selectedDate),
            isToday = (date == today),
            hasEntries = hasEntries(doc)
        )
    }
}
