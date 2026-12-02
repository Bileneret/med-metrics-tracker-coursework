package com.bileneret.cycletracker.ui.calendar

import androidx.compose.runtime.Immutable
import com.bileneret.cycletracker.ui.dashboard.state.TrackPosition
import java.time.LocalDate

/**
 * Клінічний стан клітинки дня в календарі.
 * Пріоритети:
 * 1. Фактичний лог (Період)
 * 2. Фактичний лог (Споттинг / Мажучі)
 * 3. Підтверджена овуляція (біомаркери: Sensiplan 3/6 або тест ЛГ)
 * 4. Клінічна затримка (DELAYED)
 * 5. Розрахунковий пік фертильності (FERTILE_PEAK)
 * 6. Вікно фертильності (FERTILE_WINDOW)
 * 7. Прогноз менструації (PREDICTED_PERIOD)
 * 8. Звичайний день (NORMAL)
 */
@androidx.annotation.Keep
enum class ClinicalDayState(val priority: Int) {
    LOGGED_PERIOD(1),
    SPOTTING(2),
    CONFIRMED_OVULATION(3),
    DELAYED(4),
    FERTILE_PEAK(5),
    FERTILE_WINDOW(6),
    PREDICTED_PERIOD(7),
    NORMAL(8);

    fun hasTrack(): Boolean = when (this) {
        LOGGED_PERIOD, PREDICTED_PERIOD, FERTILE_WINDOW, FERTILE_PEAK, CONFIRMED_OVULATION -> true
        SPOTTING, DELAYED, NORMAL -> false
    }
}

/**
 * Єдина модель представлення клітинки дня для MonthlyCalendarView і WeekStripBar.
 */
@Immutable
data class DayUiModel(
    val date: LocalDate,
    val dayNumber: Int,
    val dayOfWeekShort: String? = null,
    val state: ClinicalDayState,
    val trackPosition: TrackPosition = TrackPosition.SINGLE,
    val isSelected: Boolean = false,
    val isToday: Boolean = false,
    val hasEntries: Boolean = false
)
