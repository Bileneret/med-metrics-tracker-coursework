package com.bileneret.cycletracker.ui

import com.bileneret.cycletracker.ui.dashedBorder

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import com.bileneret.cycletracker.ui.theme.MenstrualRed
import com.bileneret.cycletracker.ui.theme.MenstrualRedBg
import com.bileneret.cycletracker.ui.theme.MenstrualRedBorder
import com.bileneret.cycletracker.ui.theme.MenstrualRedSoft
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.res.stringResource
import com.bileneret.cycletracker.R
import com.bileneret.cycletracker.data.DailyDocument
import com.bileneret.cycletracker.services.CyclePrediction
import com.bileneret.cycletracker.ui.theme.FloBackground
import com.bileneret.cycletracker.ui.theme.FloDivider
import com.bileneret.cycletracker.ui.theme.FloOvulationGold
import com.bileneret.cycletracker.ui.theme.FloOvulationYellow
import com.bileneret.cycletracker.ui.theme.FloPeriodRed
import com.bileneret.cycletracker.ui.theme.FloPeriodRedSoft
import com.bileneret.cycletracker.ui.theme.FloSurface
import com.bileneret.cycletracker.ui.theme.FloSurfaceHigh
import com.bileneret.cycletracker.ui.theme.FloSurfaceVariant
import com.bileneret.cycletracker.ui.theme.FloTextPrimary
import com.bileneret.cycletracker.ui.theme.FloTextSecondary
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.roundToLong

import com.bileneret.cycletracker.data.local.CycleEntity
import com.bileneret.cycletracker.services.CycleMetrics
import com.bileneret.cycletracker.services.PhasePredictor
import com.bileneret.cycletracker.services.CalendarMarkup
import com.bileneret.cycletracker.ui.theme.FertilityTurquoise
import com.bileneret.cycletracker.ui.theme.FertilityTurquoiseBg
import com.bileneret.cycletracker.ui.theme.FertilityTurquoiseBorder
import com.bileneret.cycletracker.ui.theme.FollicularSage
import com.bileneret.cycletracker.ui.theme.FollicularSageAccent
import com.bileneret.cycletracker.ui.theme.OvulationCyan
import com.bileneret.cycletracker.ui.theme.OvulationPeakCyan
import com.bileneret.cycletracker.ui.dashboard.state.TrackPosition
import com.bileneret.cycletracker.ui.theme.LutealAmber
import com.bileneret.cycletracker.ui.theme.TodayGreen
import com.bileneret.cycletracker.ui.calendar.DayCell
import com.bileneret.cycletracker.ui.calendar.DayStateResolver
import com.bileneret.cycletracker.ui.calendar.DayUiModel

/**
 * Тип підсвічування дня в місячному календарі.
 */
enum class CalendarDayType {
    NONE,
    LOGGED_PERIOD,    // Фактична менструація (записана в Room)
    PREDICTED_PERIOD, // Прогнозована менструація
    OVULATION,        // День піку овуляції (акцентна бірюзова/блакитна точка)
    FERTILITY_WINDOW  // Дні підвищеної фертильності (м'яке бірюзове підсвічування)
}

val YearMonthSaver = Saver<YearMonth, String>(
    save = { it.toString() },
    restore = { YearMonth.parse(it) }
)

private val WEEK_DAYS = listOf(
    DayOfWeek.MONDAY,
    DayOfWeek.TUESDAY,
    DayOfWeek.WEDNESDAY,
    DayOfWeek.THURSDAY,
    DayOfWeek.FRIDAY,
    DayOfWeek.SATURDAY,
    DayOfWeek.SUNDAY
)

/**
 * Класична сітка місяця у стилі Flo:
 * - Перемикання місяців назад/вперед
 * - Сітка Пн..Нд
 * - Підсвічування днів менструації (червоний фон), овуляції/фертильності (бірюзово-блакитна гама)
 * - Виділення сьогоднішньої дати та обраного дня
 * - Вибір будь-якої дати для завантаження/редагування з Room
 */
@Composable
fun MonthlyCalendarView(
    selectedDate: LocalDate,
    today: LocalDate = LocalDate.now(),
    calendarMarkup: CalendarMarkup = CalendarMarkup(),
    allDocs: List<DailyDocument> = emptyList(),
    prediction: CyclePrediction? = null,
    onDateSelected: (LocalDate) -> Unit,
    modifier: Modifier = Modifier,
    cycles: List<CycleEntity> = emptyList(),
    metrics: CycleMetrics = CycleMetrics(),
    isPartnerMode: Boolean = false,
    minDisplayMonth: YearMonth? = null,
    maxDisplayMonth: YearMonth? = null
) {
    val effectiveMinMonth = minDisplayMonth ?: if (isPartnerMode) YearMonth.from(today) else null
    val effectiveMaxMonth = maxDisplayMonth ?: if (isPartnerMode) YearMonth.from(today).plusMonths(1) else null

    var currentMonth by rememberSaveable(selectedDate.year, selectedDate.monthValue, stateSaver = YearMonthSaver) {
        val initial = YearMonth.from(selectedDate)
        val coerced = when {
            effectiveMinMonth != null && initial < effectiveMinMonth -> effectiveMinMonth
            effectiveMaxMonth != null && initial > effectiveMaxMonth -> effectiveMaxMonth
            else -> initial
        }
        mutableStateOf(coerced)
    }

    val locale = remember { Locale.forLanguageTag("uk-UA") }
    val monthTitle = remember(currentMonth, locale) {
        val title = currentMonth.format(DateTimeFormatter.ofPattern("LLLL yyyy", locale))
        title.replaceFirstChar { if (it.isLowerCase()) it.titlecase(locale) else it.toString() }
    }

    // Детермінована розмітка календаря: будується за реальною базою циклів Room і не перераховується на клік дати
    val markup = remember(calendarMarkup, cycles, allDocs, metrics) {
        if (!calendarMarkup.isEmpty) {
            calendarMarkup
        } else {
            val predictor = PhasePredictor()
            if (cycles.isNotEmpty() || allDocs.isNotEmpty()) {
                predictor.calculateCalendarMarkup(cycles, allDocs, metrics, today, cyclesAhead = 12)
            } else if (prediction != null) {
                val pPeriods = mutableSetOf<LocalDate>()
                val pOvulations = mutableSetOf<LocalDate>()
                val pFertiles = mutableSetOf<LocalDate>()
                val cycleLen = prediction.averageCycleLength.roundToLong().coerceIn(20, 50)
                val periodDur = prediction.averagePeriodDuration.roundToLong().coerceIn(5L, 10L)
                val basePeriodStart = prediction.predictedNextCycleStartDate
                val baseOvulation = prediction.predictedOvulationDate
                val baseFertStart = prediction.fertilityWindowStart
                val baseFertEnd = prediction.fertilityWindowEnd
                val fertWindowLen = java.time.temporal.ChronoUnit.DAYS.between(baseFertStart, baseFertEnd).coerceIn(1, 14)

                for (cycleOffset in 0..12) {
                    val cycleStart = basePeriodStart.plusDays(cycleOffset * cycleLen)
                    for (d in 0 until periodDur) {
                        val pDate = cycleStart.plusDays(d)
                        if (pDate.isAfter(today)) pPeriods.add(pDate)
                    }
                    val ovDate = baseOvulation.plusDays(cycleOffset * cycleLen)
                    pOvulations.add(ovDate)
                    val fertStart = baseFertStart.plusDays(cycleOffset * cycleLen)
                    for (d in 0..fertWindowLen) {
                        val fDate = fertStart.plusDays(d)
                        if (fDate != ovDate) pFertiles.add(fDate)
                    }
                }
                CalendarMarkup(
                    loggedPeriodDates = emptySet(),
                    predictedPeriodDates = pPeriods,
                    ovulationDates = pOvulations,
                    fertileDates = pFertiles
                )
            } else {
                CalendarMarkup()
            }
        }
    }

    val loggedPeriodDates = markup.loggedPeriodDates
    val predictedPeriodDates = markup.predictedPeriodDates
    val ovulationDates = markup.ovulationDates
    val fertileDates = markup.fertileDates

    val allDocsMap = remember(allDocs) { allDocs.associateBy { it.date } }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        // 1. Хедер навігації за місяцями (< Вересень 2026 >)
        val canGoPrev = effectiveMinMonth == null || currentMonth > effectiveMinMonth
        val canGoNext = effectiveMaxMonth == null || currentMonth < effectiveMaxMonth

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = { if (canGoPrev) currentMonth = currentMonth.minusMonths(1) },
                enabled = canGoPrev,
                modifier = Modifier
                    .size(36.dp)
                    .background(
                        if (canGoPrev) FloSurfaceVariant else FloSurfaceVariant.copy(alpha = 0.4f),
                        CircleShape
                    )
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                    contentDescription = "Попередній місяць",
                    tint = if (canGoPrev) FloTextPrimary else FloTextSecondary.copy(alpha = 0.4f)
                )
            }

            Text(
                text = monthTitle,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                color = FloTextPrimary,
                textAlign = TextAlign.Center
            )

            IconButton(
                onClick = { if (canGoNext) currentMonth = currentMonth.plusMonths(1) },
                enabled = canGoNext,
                modifier = Modifier
                    .size(36.dp)
                    .background(
                        if (canGoNext) FloSurfaceVariant else FloSurfaceVariant.copy(alpha = 0.4f),
                        CircleShape
                    )
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = "Наступний місяць",
                    tint = if (canGoNext) FloTextPrimary else FloTextSecondary.copy(alpha = 0.4f)
                )
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // 2. Дні тижня: Пн, Вт, Ср, Чт, Пт, Сб, Нд
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            WEEK_DAYS.forEach { dow ->
                Text(
                    text = dow.getDisplayName(TextStyle.SHORT, locale).uppercase(),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = FloTextSecondary,
                    modifier = Modifier.weight(1f),
                    textAlign = TextAlign.Center
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        // 3. Сітка днів місяця
        val firstDayOfMonth = currentMonth.atDay(1)
        val daysInMonth = currentMonth.lengthOfMonth()
        // DayOfWeek: MONDAY = 1 ... SUNDAY = 7
        val leadingEmptyCells = firstDayOfMonth.dayOfWeek.value - 1
        val totalCells = leadingEmptyCells + daysInMonth
        val numRows = (totalCells + 6) / 7

        val isCycleDelayed = prediction?.currentPhase == com.bileneret.cycletracker.services.CyclePhase.DELAYED
        val delayedThresholdDate = prediction?.predictedNextCycleStartDate

        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            for (row in 0 until numRows) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    for (col in 0..6) {
                        val cellIndex = row * 7 + col
                        val dayNumber = cellIndex - leadingEmptyCells + 1

                        if (dayNumber in 1..daysInMonth) {
                            val date = currentMonth.atDay(dayNumber)
                            val doc = allDocsMap[date.toString()]

                            val currentState = DayStateResolver.resolveClinicalState(
                                date = date,
                                today = today,
                                doc = doc,
                                calendarMarkup = markup,
                                prediction = prediction
                            )

                            val prevDate = date.minusDays(1)
                            val prevDoc = allDocsMap[prevDate.toString()]
                            val prevState = DayStateResolver.resolveClinicalState(
                                date = prevDate,
                                today = today,
                                doc = prevDoc,
                                calendarMarkup = markup,
                                prediction = prediction
                            )

                            val nextDate = date.plusDays(1)
                            val nextDoc = allDocsMap[nextDate.toString()]
                            val nextState = DayStateResolver.resolveClinicalState(
                                date = nextDate,
                                today = today,
                                doc = nextDoc,
                                calendarMarkup = markup,
                                prediction = prediction
                            )

                            val hasPrev = (col > 0) && (dayNumber > 1) && DayStateResolver.areSameTrack(prevState, currentState)
                            val hasNext = (col < 6) && (dayNumber < daysInMonth) && DayStateResolver.areSameTrack(nextState, currentState)
                            val trackPosition = DayStateResolver.resolveTrackPosition(hasPrev, hasNext, currentState)

                            val dayUiModel = DayUiModel(
                                date = date,
                                dayNumber = dayNumber,
                                state = currentState,
                                trackPosition = trackPosition,
                                isSelected = (date == selectedDate),
                                isToday = (date == today),
                                hasEntries = DayStateResolver.hasEntries(doc)
                            )

                            val isAllowed = MonthlyCalendarHelper.isDateSelectable(
                                date = date,
                                today = today,
                                isPartnerMode = isPartnerMode,
                                minDisplayMonth = effectiveMinMonth,
                                maxDisplayMonth = effectiveMaxMonth
                            )

                            DayCell(
                                model = dayUiModel,
                                onClick = {
                                    if (isAllowed) {
                                        onDateSelected(date)
                                    }
                                },
                                modifier = Modifier.weight(1f),
                                showDayOfWeek = false
                            )
                        } else {
                            // Порожня клітинка-заповнювач
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .aspectRatio(1f)
                            )
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // 4. Легенда кольорів
        CalendarLegend(
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(modifier = Modifier.height(8.dp))

        // Кнопка швидкого повернення до сьогоднішнього дня
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center
        ) {
            OutlinedButton(
                onClick = {
                    currentMonth = YearMonth.from(today)
                    onDateSelected(today)
                },
                border = BorderStroke(1.dp, FollicularSage),
                shape = RoundedCornerShape(12.dp)
            ) {
                Text(
                    text = "${stringResource(R.string.jump_to_today)} (${today.dayOfMonth} ${today.format(DateTimeFormatter.ofPattern("MMM", locale))})",
                    color = FollicularSageAccent,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}



/**
 * Легенда позначень календаря.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CalendarLegend(
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = FloSurfaceVariant,
        modifier = modifier
    ) {
        FlowRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Менструація
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .background(MenstrualRed, CircleShape)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = stringResource(R.string.legend_period),
                    fontSize = 11.sp,
                    color = FloTextSecondary
                )
            }

            // Мажучі виділення (Spotting)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .background(Color(0x28FF8A65), CircleShape)
                        .border(1.dp, Color(0xFFFF8A65), CircleShape)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "Мажучі",
                    fontSize = 11.sp,
                    color = FloTextSecondary
                )
            }

            // Прогноз менструації
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(MenstrualRed.copy(alpha = 0.2f))
                        .dashedBorder(1.dp, MenstrualRed, 5.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "Прогноз",
                    fontSize = 11.sp,
                    color = FloTextSecondary
                )
            }

            // Пік овуляції
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .background(OvulationCyan, CircleShape)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "Пік овуляції",
                    fontSize = 11.sp,
                    color = FloTextSecondary
                )
            }

            // Фертильне вікно
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .background(OvulationCyan.copy(alpha = 0.35f), CircleShape)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "Фертильність",
                    fontSize = 11.sp,
                    color = FloTextSecondary
                )
            }

            // Обрано
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .border(1.5.dp, FloTextPrimary, CircleShape)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = stringResource(R.string.legend_selected),
                    fontSize = 11.sp,
                    color = FloTextSecondary
                )
            }
        }
    }
}

/**
 * Хелпер для валідації доступності дат календаря, зокрема для екрана партнера.
 */
object MonthlyCalendarHelper {
    /**
     * Перевіряє доступність вибору дати для екрана партнера.
     * Дозволений діапазон: строго [today, today + 1 місяць] і місяці [YearMonth.now(), YearMonth.now() + 1].
     */
    fun isDateAllowedForPartner(date: LocalDate, today: LocalDate = LocalDate.now()): Boolean {
        val minMonth = YearMonth.from(today)
        val maxMonth = minMonth.plusMonths(1)
        val dateMonth = YearMonth.from(date)
        if (dateMonth < minMonth || dateMonth > maxMonth) return false
        val maxDate = today.plusMonths(1)
        return !date.isBefore(today) && !date.isAfter(maxDate)
    }

    /**
     * Загальна перевірка доступності вибору дати з урахуванням режиму та граничних місяців.
     */
    fun isDateSelectable(
        date: LocalDate,
        today: LocalDate = LocalDate.now(),
        isPartnerMode: Boolean = false,
        minDisplayMonth: YearMonth? = null,
        maxDisplayMonth: YearMonth? = null
    ): Boolean {
        if (isPartnerMode) {
            return isDateAllowedForPartner(date, today)
        }
        val dateMonth = YearMonth.from(date)
        if (minDisplayMonth != null && dateMonth < minDisplayMonth) return false
        if (maxDisplayMonth != null && dateMonth > maxDisplayMonth) return false
        return true
    }
}


