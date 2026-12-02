package com.bileneret.cycletracker.ui.calendar

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ripple
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bileneret.cycletracker.ui.dashedBorder
import com.bileneret.cycletracker.ui.theme.FloTextPrimary
import com.bileneret.cycletracker.ui.theme.LutealAmber
import com.bileneret.cycletracker.ui.theme.MenstrualRed
import com.bileneret.cycletracker.ui.theme.OvulationCyan
import com.bileneret.cycletracker.ui.theme.TextMuted
import com.bileneret.cycletracker.ui.theme.TodayGreen

/**
 * Єдиний перевикористовуваний Composable клітинки дня:
 * - Ізольовані дискретні клітинки (RoundedCornerShape 12.dp) без злитих треків.
 * - Строга пошарова Z-index модель у темі Midnight Velvet Slate.
 * - Синхронізована палітра: овуляція та фертильність у бірюзово-блакитній гамі (OvulationCyan).
 * - Насичена акцентна заливка для піку овуляції (CONFIRMED_OVULATION, FERTILE_PEAK).
 * - Виправлений ripple: .clip(cellShape) строго перед .clickable(...).
 * - Єдиний базовий радіус 12.dp для всіх рамок, підкладок і пунктирів.
 */
@Composable
fun DayCell(
    model: DayUiModel,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    showDayOfWeek: Boolean = false
) {
    val state = model.state
    val cellShape = RoundedCornerShape(12.dp)
    val interactionSource = remember { MutableInteractionSource() }

    // Фон клітинки (ізольована форма без злиттів)
    val cellBgColor = when (state) {
        ClinicalDayState.LOGGED_PERIOD -> MenstrualRed
        ClinicalDayState.SPOTTING -> Color(0x28FF8A65)
        ClinicalDayState.PREDICTED_PERIOD -> MenstrualRed.copy(alpha = 0.12f)
        ClinicalDayState.CONFIRMED_OVULATION, ClinicalDayState.FERTILE_PEAK -> OvulationCyan.copy(alpha = 0.40f)
        ClinicalDayState.FERTILE_WINDOW -> OvulationCyan.copy(alpha = 0.10f)
        ClinicalDayState.DELAYED -> LutealAmber.copy(alpha = 0.08f)
        else -> Color.Transparent
    }

    // Текст дня тижня (для тижневої смуги)
    val dayOfWeekColor = when {
        model.isSelected -> Color(0xFFF0F6FC)
        model.isToday -> TodayGreen
        state == ClinicalDayState.LOGGED_PERIOD -> Color.White.copy(alpha = 0.85f)
        state == ClinicalDayState.SPOTTING -> Color(0xFFFF8A65)
        state == ClinicalDayState.CONFIRMED_OVULATION || state == ClinicalDayState.FERTILE_PEAK -> OvulationCyan
        state == ClinicalDayState.FERTILE_WINDOW -> OvulationCyan.copy(alpha = 0.9f)
        state == ClinicalDayState.PREDICTED_PERIOD -> MenstrualRed
        state == ClinicalDayState.DELAYED -> LutealAmber
        else -> TextMuted
    }

    // Текст числа дня (строгий пріоритет читабельності)
    val textColor = when {
        model.isSelected -> Color(0xFFF0F6FC)
        model.isToday -> TodayGreen
        state == ClinicalDayState.LOGGED_PERIOD -> Color.White
        state == ClinicalDayState.SPOTTING -> Color(0xFFFFCCBC)
        state == ClinicalDayState.CONFIRMED_OVULATION || state == ClinicalDayState.FERTILE_PEAK -> Color.White
        state == ClinicalDayState.DELAYED -> LutealAmber
        state == ClinicalDayState.FERTILE_WINDOW -> OvulationCyan
        state == ClinicalDayState.PREDICTED_PERIOD -> MenstrualRed
        else -> FloTextPrimary
    }

    val baseModifier = if (showDayOfWeek) {
        modifier.height(56.dp)
    } else {
        modifier.aspectRatio(1f)
    }

    Box(
        modifier = baseModifier
            .clip(cellShape)
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(color = Color.White.copy(alpha = 0.2f)),
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        // ШАР 0: Фонова заливка ізольованої клітинки
        if (cellBgColor != Color.Transparent) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(cellBgColor, cellShape)
            )
        }

        // Контур фази овуляції / фертильності
        if (state == ClinicalDayState.CONFIRMED_OVULATION || state == ClinicalDayState.FERTILE_PEAK) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .border(1.5.dp, OvulationCyan.copy(alpha = 0.8f), cellShape)
            )
        } else if (state == ClinicalDayState.FERTILE_WINDOW) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .border(1.dp, OvulationCyan.copy(alpha = 0.25f), cellShape)
            )
        } else if (state == ClinicalDayState.SPOTTING) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .border(1.dp, Color(0xFFFF8A65), cellShape)
            )
        }

        // Пунктирний контур прогнозу менструації
        if (state == ClinicalDayState.PREDICTED_PERIOD) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .dashedBorder(1.5.dp, MenstrualRed, 12.dp)
            )
        }

        // Пунктирний контур клінічної затримки
        if (state == ClinicalDayState.DELAYED) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .dashedBorder(1.5.dp, LutealAmber, 12.dp)
            )
        }

        // ШАР 1: Рамка «Сьогодні» (Контур 1.5dp TodayGreen)
        if (model.isToday) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .border(1.5.dp, TodayGreen, cellShape)
            )
        }

        // ШАР 2: Рамка «Обраний день» (Контур 2dp поверх)
        if (model.isSelected) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .border(2.dp, Color(0xFFF0F6FC), cellShape)
            )
        }

        // ШАР 3 і 4: Вміст клітинки (День тижня за потреби + Число + Маркери)
        Column(
            modifier = if (showDayOfWeek) Modifier.fillMaxWidth().padding(vertical = 4.dp) else Modifier,
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            if (showDayOfWeek && model.dayOfWeekShort != null) {
                Text(
                    text = model.dayOfWeekShort,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Medium,
                    color = dayOfWeekColor
                )
            }

            Text(
                text = model.dayNumber.toString(),
                fontSize = if (showDayOfWeek) 15.sp else 13.sp,
                fontWeight = if (
                    model.isSelected ||
                    model.isToday ||
                    state == ClinicalDayState.LOGGED_PERIOD ||
                    state == ClinicalDayState.SPOTTING ||
                    state == ClinicalDayState.CONFIRMED_OVULATION ||
                    state == ClinicalDayState.FERTILE_PEAK
                ) {
                    FontWeight.Bold
                } else if (showDayOfWeek) {
                    FontWeight.SemiBold
                } else {
                    FontWeight.Medium
                },
                color = textColor
            )

            // ШАР 4: Маркери (Овуляція блакитна 4dp / Споттинг коралово-янтарний 3.5dp / Нотатки сірі 3.5dp)
            Spacer(modifier = Modifier.height(2.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(3.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.height(4.dp)
            ) {
                if (state == ClinicalDayState.CONFIRMED_OVULATION || state == ClinicalDayState.FERTILE_PEAK) {
                    Box(
                        modifier = Modifier
                            .size(4.dp)
                            .background(Color.White, CircleShape)
                    )
                }
                if (state == ClinicalDayState.SPOTTING) {
                    Box(
                        modifier = Modifier
                            .size(3.5.dp)
                            .background(Color(0xFFFF8A65), CircleShape)
                    )
                }
                if (model.hasEntries) {
                    Box(
                        modifier = Modifier
                            .size(3.5.dp)
                            .background(
                                if (state == ClinicalDayState.LOGGED_PERIOD || state == ClinicalDayState.CONFIRMED_OVULATION || state == ClinicalDayState.FERTILE_PEAK) {
                                    Color.White.copy(alpha = 0.85f)
                                } else {
                                    Color(0xFF8B949E)
                                },
                                CircleShape
                            )
                    )
                }
            }
        }
    }
}
