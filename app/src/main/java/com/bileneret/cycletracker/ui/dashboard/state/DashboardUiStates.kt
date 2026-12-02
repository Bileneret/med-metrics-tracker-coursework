package com.bileneret.cycletracker.ui.dashboard.state

import androidx.compose.runtime.Immutable
import com.bileneret.cycletracker.domain.contraception.BlisterState
import com.bileneret.cycletracker.domain.empathy.ActiveNeedBeacon
import com.bileneret.cycletracker.domain.trends.PrePmsAlert
import com.bileneret.cycletracker.services.CyclePhase
import java.time.LocalDate

/**
 * Кореневий контракт екрана Dashboard 2.0.
 * Декомпозовано на незалежні стабільні сутності для ізоляції рекомпозицій.
 */
@Immutable
data class DashboardRootState(
    val selectedDate: LocalDate = LocalDate.now(),
    val isContraceptiveMode: Boolean = false,
    val topBarState: TopBarState = TopBarState(),
    val weekStripState: WeekStripState = WeekStripState(),
    val heroState: DashboardHeroState = DashboardHeroState.NaturalCycle(),
    val quickActionsState: QuickActionsState = QuickActionsState(),
    val quickNotesState: QuickNotesState = QuickNotesState(),
    val prePmsAlert: PrePmsAlert? = null,
    val isQuickNotesSheetVisible: Boolean = false,
    val isCalendarSheetVisible: Boolean = false,
    val bbtSnippetState: BbtSnippetState? = null,
    val isLoading: Boolean = false
)

@Immutable
data class TopBarState(
    val monthYearTitle: String = "",
    val isPaired: Boolean = false,
    val partnerName: String = "",
    val isOnline: Boolean = true
)

/**
 * Позиція дня всередині безперервного візуального треку-капсули (Flo Capsule Shape).
 */
enum class TrackPosition {
    SINGLE, // Ізольований день (заокруглення 16dp / Circle з усіх боків)
    START,  // Перший день діапазону: заокруглення зліва (topStart = 16dp, bottomStart = 16dp)
    MIDDLE, // День всередині діапазону: заокруглень немає (0dp), безшовне з'єднання
    END     // Останній день діапазону: заокруглення справа (topEnd = 16dp, bottomEnd = 16dp)
}

@Immutable
data class WeekDayItem(
    val date: LocalDate,
    val dayOfWeekShort: String,
    val dayNumber: String,
    val isSelected: Boolean,
    val isToday: Boolean,
    val isLoggedPeriod: Boolean,
    val isPredictedPeriod: Boolean,
    val isOvulation: Boolean,
    val isFertile: Boolean = false,
    val hasEntries: Boolean,
    val trackPosition: TrackPosition = TrackPosition.SINGLE,
    val isDelayed: Boolean = false
)

@Immutable
data class WeekStripState(
    val selectedDate: LocalDate = LocalDate.now(),
    val days: List<WeekDayItem> = emptyList()
)

@Immutable
sealed interface DashboardHeroState {
    @Immutable
    data class NaturalCycle(
        val cycleDayText: String = "День 1",
        val formattedDateText: String = "",
        val phaseText: String = "Фолікулярна фаза",
        val currentPhase: CyclePhase = CyclePhase.FOLLICULAR,
        val pregnancyChanceText: String? = null,
        val progress: Float = 0.05f,
        val isPeriodToday: Boolean = false,
        val isDay1: Boolean = false,
        val isSpotting: Boolean = false,
        val isPeriodButtonAllowed: Boolean = true,
        val isInPredictedPeriodWindow: Boolean = false,
        val cycleDayNumber: Int = 1,
        val phaseProgress: Float = 0.5f,
        val isPeriodYesterday: Boolean = false,
        val canExtendPeriod: Boolean = false,
        val isDelayed: Boolean = false,
        val delayDays: Int = 0,
        val daysUntilPeriod: Int? = null,
        val periodDurationDays: Int = 5,
        val follicularDurationDays: Int = 9,
        val ovulationDurationDays: Int = 2,
        val lutealDurationDays: Int = 14,
        val cycleLengthDays: Int = 28
    ) : DashboardHeroState

    @Immutable
    data class CocBlister(
        val blisterState: BlisterState? = null,
        val currentDayInPack: Int = 1,
        val totalDaysInPack: Int = 28,
        val isProtectedToday: Boolean = true,
        val isTakenToday: Boolean = false,
        val formattedPillTime: String = "21:00",
        val isMissedPill: Boolean = false
    ) : DashboardHeroState
}

@Immutable
data class QuickActionsState(
    val activeBeacon: ActiveNeedBeacon? = null,
    val hasPartner: Boolean = false,
    val currentMoodEmoji: String = "😊",
    val currentEnergyIcon: String = "FULL",
    val isCheckinDoneToday: Boolean = false
)

@Immutable
data class QuickNotesState(
    val moodIndex: Int = -1,
    val energyKey: String = "",
    val waterCount: Int = 0,
    val coffeeCount: Int = 0,
    val pillsCount: Int = 0,
    val foodCount: Int = 0,
    val lastWaterTime: String = "",
    val lastCoffeeTime: String = "",
    val lastPillTime: String = "",
    val lastPillName: String = "",
    val lastFoodTime: String = "",
    val lastFoodType: String = "",
    val selectedSymptoms: List<String> = emptyList(),
    val customSymptoms: List<String> = emptyList(),
    val isPeriodActive: Boolean = false,
    // B4B-01: особиста нотатка дня (DailyDocument.notes), ініціалізується з обраного дня.
    val note: String = ""
)

@Immutable
data class BbtSnippetState(
    val lastTempFormatted: String = "",
    val cycleDay: Int = 1,
    val coverlineFormatted: String? = null,
    val isOvulationConfirmed: Boolean = false
)
