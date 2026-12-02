package com.bileneret.cycletracker.ui.dashboard

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bileneret.cycletracker.data.DailyDocument
import com.bileneret.cycletracker.data.local.CycleEntity
import com.bileneret.cycletracker.services.CalendarMarkup
import com.bileneret.cycletracker.services.CycleMetrics
import com.bileneret.cycletracker.services.CyclePhase
import com.bileneret.cycletracker.services.CyclePrediction
import com.bileneret.cycletracker.ui.dashboard.state.WeekDayItem
import com.bileneret.cycletracker.ui.dashboard.state.WeekStripState
import com.bileneret.cycletracker.ui.CalendarDayType
import com.bileneret.cycletracker.ui.dashedBorder
import com.bileneret.cycletracker.ui.getTrackShape
import com.bileneret.cycletracker.ui.dashboard.state.TrackPosition
import com.bileneret.cycletracker.ui.calendar.DayCell
import com.bileneret.cycletracker.ui.calendar.DayStateResolver
import com.bileneret.cycletracker.ui.calendar.DayUiModel
import com.bileneret.cycletracker.ui.theme.FertilityTurquoise
import com.bileneret.cycletracker.ui.theme.FertilityTurquoiseBg
import com.bileneret.cycletracker.ui.theme.FertilityTurquoiseBorder
import com.bileneret.cycletracker.ui.theme.FollicularSageAccent
import com.bileneret.cycletracker.ui.theme.LutealAmber
import com.bileneret.cycletracker.ui.theme.MenstrualRed
import com.bileneret.cycletracker.ui.theme.MenstrualRedBg
import com.bileneret.cycletracker.ui.theme.MenstrualRedBorder
import com.bileneret.cycletracker.ui.theme.MenstrualRedSoft
import com.bileneret.cycletracker.ui.theme.OvulationCyan
import com.bileneret.cycletracker.ui.theme.OvulationPeakCyan
import com.bileneret.cycletracker.ui.theme.OvulationPeakCyanBg
import com.bileneret.cycletracker.ui.theme.SurfaceCard
import com.bileneret.cycletracker.ui.theme.TextMuted
import com.bileneret.cycletracker.ui.theme.TextPrimary
import com.bileneret.cycletracker.ui.theme.TextSecondary
import com.bileneret.cycletracker.ui.theme.TodayGreen
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters
import java.util.Locale

private const val PAGER_CENTER_PAGE = 1000
private const val PAGER_TOTAL_PAGES = 2000

/**
 * Тижнева смуга днів (Dashboard 2.0):
 * - Потижневий горизонтальний свайп через HorizontalPager
 * - Зовнішні поля 16 dp від країв екрана
 * - Клітинка дня: ширина 46 dp, висота 56 dp
 * - Повне кольорове дублювання місячного календаря (Flo-гама)
 */
@Composable
fun WeekStripBar(
    state: WeekStripState,
    onSelectDate: (LocalDate) -> Unit,
    modifier: Modifier = Modifier,
    calendarMarkup: CalendarMarkup = CalendarMarkup(),
    allDocs: List<DailyDocument> = emptyList(),
    prediction: CyclePrediction? = null
) {
    val localeUa = remember { Locale.forLanguageTag("uk-UA") }
    val today = remember { LocalDate.now() }
    val baseMonday = remember { today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)) }

    val selectedMonday = remember(state.selectedDate) {
        state.selectedDate.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
    }
    val targetPage = remember(selectedMonday) {
        PAGER_CENTER_PAGE + ChronoUnit.WEEKS.between(baseMonday, selectedMonday).toInt()
    }

    val pagerState = rememberPagerState(initialPage = targetPage, pageCount = { PAGER_TOTAL_PAGES })

    LaunchedEffect(targetPage) {
        if (pagerState.currentPage != targetPage) {
            pagerState.animateScrollToPage(targetPage)
        }
    }

    val allDocsMap = remember(allDocs) { allDocs.associateBy { it.date } }

    HorizontalPager(
        state = pagerState,
        modifier = modifier.fillMaxWidth()
    ) { page ->
        val pageMonday = remember(page) {
            baseMonday.plusWeeks((page - PAGER_CENTER_PAGE).toLong())
        }

        val days = remember(pageMonday, state.selectedDate, calendarMarkup, allDocsMap, prediction, today) {
            (0..6).map { offset ->
                val d = pageMonday.plusDays(offset.toLong())
                val doc = allDocsMap[d.format(DateTimeFormatter.ISO_LOCAL_DATE)]

                val currentState = DayStateResolver.resolveClinicalState(
                    date = d,
                    today = today,
                    doc = doc,
                    calendarMarkup = calendarMarkup,
                    prediction = prediction
                )

                val prevDate = d.minusDays(1)
                val prevDoc = allDocsMap[prevDate.format(DateTimeFormatter.ISO_LOCAL_DATE)]
                val prevState = DayStateResolver.resolveClinicalState(
                    date = prevDate,
                    today = today,
                    doc = prevDoc,
                    calendarMarkup = calendarMarkup,
                    prediction = prediction
                )

                val nextDate = d.plusDays(1)
                val nextDoc = allDocsMap[nextDate.format(DateTimeFormatter.ISO_LOCAL_DATE)]
                val nextState = DayStateResolver.resolveClinicalState(
                    date = nextDate,
                    today = today,
                    doc = nextDoc,
                    calendarMarkup = calendarMarkup,
                    prediction = prediction
                )

                val hasPrev = (offset > 0) && DayStateResolver.areSameTrack(prevState, currentState)
                val hasNext = (offset < 6) && DayStateResolver.areSameTrack(nextState, currentState)
                val trackPosition = DayStateResolver.resolveTrackPosition(hasPrev, hasNext, currentState)

                DayUiModel(
                    date = d,
                    dayNumber = d.dayOfMonth,
                    dayOfWeekShort = d.dayOfWeek.getDisplayName(java.time.format.TextStyle.SHORT, localeUa).uppercase().take(2),
                    state = currentState,
                    trackPosition = trackPosition,
                    isSelected = (d == state.selectedDate),
                    isToday = (d == today),
                    hasEntries = DayStateResolver.hasEntries(doc)
                )
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            days.forEach { item ->
                DayCell(
                    model = item,
                    onClick = { onSelectDate(item.date) },
                    modifier = Modifier.weight(1f),
                    showDayOfWeek = true
                )
            }
        }
    }
}

/**
 * Перевантаження для зворотної сумісності.
 */
@Composable
fun WeekStripBar(
    selectedDate: LocalDate,
    onSelectDate: (LocalDate) -> Unit,
    onOpenCalendar: () -> Unit,
    calendarMarkup: CalendarMarkup = CalendarMarkup(),
    allDocs: List<DailyDocument> = emptyList(),
    prediction: CyclePrediction? = null,
    cycles: List<CycleEntity> = emptyList(),
    metrics: CycleMetrics = CycleMetrics(),
    modifier: Modifier = Modifier
) {
    WeekStripBar(
        state = WeekStripState(selectedDate = selectedDate),
        onSelectDate = onSelectDate,
        calendarMarkup = calendarMarkup,
        allDocs = allDocs,
        prediction = prediction,
        modifier = modifier
    )
}

