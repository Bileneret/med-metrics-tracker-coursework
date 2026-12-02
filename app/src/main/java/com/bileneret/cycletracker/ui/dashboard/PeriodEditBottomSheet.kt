package com.bileneret.cycletracker.ui.dashboard

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bileneret.cycletracker.ui.theme.MenstrualRed
import com.bileneret.cycletracker.ui.theme.SurfaceCard
import com.bileneret.cycletracker.ui.theme.SurfaceCardBorder
import com.bileneret.cycletracker.ui.theme.TextMuted
import com.bileneret.cycletracker.ui.theme.TextPrimary
import com.bileneret.cycletracker.ui.theme.TextSecondary
import com.bileneret.cycletracker.ui.theme.TodayGreen
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.TextStyle
import java.util.Locale

/**
 * B4B-15: набір вибраних дат переживає поворот екрана та фонові оновлення allDocs.
 */
private val LocalDateSetSaver = Saver<Set<LocalDate>, ArrayList<String>>(
    save = { ArrayList(it.map { date -> date.toString() }) },
    restore = { values ->
        values.mapNotNull { value -> runCatching { LocalDate.parse(value) }.getOrNull() }.toSet()
    }
)

/**
 * Flo-style шторка «Календар менструацій» для швидкого інтерактивного
 * редагування днів циклу за кліком на центральне Hero-коло.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PeriodEditBottomSheet(
    initialPeriodDates: Set<LocalDate>,
    spottingDates: Set<LocalDate> = emptySet(),
    onSave: (updatedPeriodDates: Set<LocalDate>, affectedDateRange: ClosedRange<LocalDate>) -> Unit,
    onDismissRequest: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    val today = remember { LocalDate.now() }
    val currentYearMonth = remember(today) { YearMonth.from(today) }
    val startYearMonth = remember(currentYearMonth) { currentYearMonth.minusMonths(5) }

    // Діапазон редагованих дат: за останні 6 місяців до сьогодні
    val rangeStart = remember(startYearMonth) { startYearMonth.atDay(1) }
    val rangeEnd = remember(today) { today }
    val affectedRange = remember(rangeStart, rangeEnd) { rangeStart..rangeEnd }

    // Локальний стан вибраних днів менструації.
    // B4B-15: ініціалізується один раз і не скидається при оновленні allDocs.
    var selectedDates by rememberSaveable(stateSaver = LocalDateSetSaver) {
        mutableStateOf(initialPeriodDates.filter { it in affectedRange }.toSet())
    }
    // B4B-14: підтвердження при спробі зберегти порожній набір.
    var showClearAllConfirm by rememberSaveable { mutableStateOf(false) }

    val months = remember(currentYearMonth) {
        (5 downTo 0).map { currentYearMonth.minusMonths(it.toLong()) }
    }

    val lazyListState = rememberLazyListState(
        initialFirstVisibleItemIndex = (months.size - 1).coerceAtLeast(0)
    )

    if (showClearAllConfirm) {
        AlertDialog(
            onDismissRequest = { showClearAllConfirm = false },
            title = { Text("Зняти всі дні менструації?", fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "Вибрано порожній набір днів. Під час збереження вся розмітка менструації " +
                        "за вибраний період буде видалена, а прогноз циклу перераховано."
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showClearAllConfirm = false
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onSave(emptySet(), affectedRange)
                    }
                ) {
                    Text("Видалити розмітку", color = MenstrualRed, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearAllConfirm = false }) {
                    Text("Скасувати", color = TextSecondary)
                }
            },
            containerColor = SurfaceCard
        )
    }

    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        containerColor = SurfaceCard,
        dragHandle = { BottomSheetDefaults.DragHandle(color = SurfaceCardBorder) }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp)
        ) {
            // Заголовок
            Text(
                text = "Календар менструацій",
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                color = TextPrimary,
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Натисніть на дні, щоб позначити або зняти виділення",
                fontSize = 13.sp,
                color = TextSecondary,
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(16.dp))

            // Прокручувана область з місяцями (до 6 місяців назад) з віртуалізацією LazyColumn
            LazyColumn(
                state = lazyListState,
                modifier = Modifier
                    .weight(1f, fill = false),
                verticalArrangement = Arrangement.spacedBy(20.dp)
            ) {
                items(
                    items = months,
                    key = { it.toString() }
                ) { ym ->
                    MonthSection(
                        yearMonth = ym,
                        today = today,
                        selectedDates = selectedDates,
                        spottingDates = spottingDates,
                        onToggleDate = { date ->
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            selectedDates = if (selectedDates.contains(date)) {
                                selectedDates - date
                            } else {
                                selectedDates + date
                            }
                        }
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Кнопка підтвердження та пакетного збереження
            Button(
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    if (selectedDates.isEmpty()) {
                        // B4B-14: порожній набір стирає всю розмітку — спочатку підтвердження.
                        showClearAllConfirm = true
                    } else {
                        onSave(selectedDates, affectedRange)
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MenstrualRed,
                    contentColor = Color.White
                )
            ) {
                Text(
                    text = "Зберегти",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable
private fun MonthSection(
    yearMonth: YearMonth,
    today: LocalDate,
    selectedDates: Set<LocalDate>,
    spottingDates: Set<LocalDate> = emptySet(),
    onToggleDate: (LocalDate) -> Unit
) {
    val locale = remember { Locale.forLanguageTag("uk-UA") }
    val monthTitle = remember(yearMonth) {
        val name = yearMonth.month.getDisplayName(TextStyle.FULL_STANDALONE, locale)
            .replaceFirstChar { it.titlecase(locale) }
        "$name ${yearMonth.year}"
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = monthTitle,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
            color = TextPrimary,
            modifier = Modifier.padding(bottom = 8.dp)
        )

        // Дні тижня: ПН - НД
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            val daysOfWeek = listOf(
                DayOfWeek.MONDAY,
                DayOfWeek.TUESDAY,
                DayOfWeek.WEDNESDAY,
                DayOfWeek.THURSDAY,
                DayOfWeek.FRIDAY,
                DayOfWeek.SATURDAY,
                DayOfWeek.SUNDAY
            )
            for (dow in daysOfWeek) {
                Text(
                    text = dow.getDisplayName(TextStyle.SHORT, locale).uppercase().take(2),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    color = TextMuted,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        // Сітка днів місяця
        val firstDayOfMonth = yearMonth.atDay(1)
        val daysInMonth = yearMonth.lengthOfMonth()
        val startDayOfWeek = firstDayOfMonth.dayOfWeek.value // 1 (ПН) .. 7 (НД)
        val totalCells = ((startDayOfWeek - 1) + daysInMonth + 6) / 7 * 7

        val weeks = (0 until totalCells / 7).map { weekIndex ->
            (1..7).map { dayOfWeekIndex ->
                val cellIndex = weekIndex * 7 + (dayOfWeekIndex - 1)
                val dayOfMonth = cellIndex - (startDayOfWeek - 1) + 1
                if (dayOfMonth in 1..daysInMonth) {
                    yearMonth.atDay(dayOfMonth)
                } else null
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            for (week in weeks) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    for (date in week) {
                        if (date == null) {
                            Spacer(modifier = Modifier.weight(1f))
                        } else {
                            val isFuture = date.isAfter(today)
                            val isSelected = selectedDates.contains(date)
                            val isSpotting = spottingDates.contains(date) && !isSelected
                            val isToday = (date == today)

                            val cellBg = when {
                                isSelected -> MenstrualRed
                                isSpotting -> Color(0x28FF8A65)
                                else -> Color.Transparent
                            }

                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .aspectRatio(1f)
                                    .padding(2.dp)
                                    .clip(CircleShape)
                                    .background(cellBg)
                                    .then(
                                        when {
                                            isToday && !isSelected -> Modifier.border(1.5.dp, TodayGreen, CircleShape)
                                            isSpotting -> Modifier.border(1.dp, Color(0xFFFF8A65), CircleShape)
                                            else -> Modifier
                                        }
                                    )
                                    .clickable(enabled = !isFuture) {
                                        onToggleDate(date)
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.Center
                                ) {
                                    Text(
                                        text = "${date.dayOfMonth}",
                                        fontSize = 13.sp,
                                        fontWeight = if (isSelected || isToday || isSpotting) FontWeight.Bold else FontWeight.Normal,
                                        color = when {
                                            isSelected -> Color.White
                                            isSpotting -> Color(0xFFFFCCBC)
                                            isFuture -> TextMuted.copy(alpha = 0.4f)
                                            isToday -> TodayGreen
                                            else -> TextPrimary
                                        }
                                    )
                                    if (isSpotting) {
                                        Spacer(modifier = Modifier.height(1.dp))
                                        Box(
                                            modifier = Modifier
                                                .size(3.dp)
                                                .background(Color(0xFFFF8A65), CircleShape)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
