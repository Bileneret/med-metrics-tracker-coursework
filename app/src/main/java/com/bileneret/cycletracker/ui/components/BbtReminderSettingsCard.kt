package com.bileneret.cycletracker.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccessTime
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TimePickerDefaults
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bileneret.cycletracker.ui.theme.BorderSubtle
import com.bileneret.cycletracker.ui.theme.CanvasBase
import com.bileneret.cycletracker.ui.theme.FollicularSage
import com.bileneret.cycletracker.ui.theme.FollicularSageAccent
import com.bileneret.cycletracker.ui.theme.OvulationAmber
import com.bileneret.cycletracker.ui.theme.OvulationAmberAccent
import com.bileneret.cycletracker.ui.theme.OvulationAmberBg
import com.bileneret.cycletracker.ui.theme.OvulationAmberBorder
import com.bileneret.cycletracker.ui.theme.SurfaceCard
import com.bileneret.cycletracker.ui.theme.SurfaceSubtle
import com.bileneret.cycletracker.ui.theme.TextMuted
import com.bileneret.cycletracker.ui.theme.TextPrimary
import com.bileneret.cycletracker.ui.theme.TextSecondary
import com.bileneret.cycletracker.ui.theme.triggerClick
import java.util.Locale

/**
 * Картка налаштування розумного ранкового нагадування для вимірювання базальної температури (БТТ).
 * Дизайн Midnight Velvet Slate:
 * - Перемикач нагадування
 * - Вибір режиму: за системним будильником (у вікні 04:00–11:00) або фіксований час
 * - Вибір точного часу через діалог Material 3 TimePicker
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BbtReminderSettingsCard(
    enabled: Boolean,
    mode: String,
    time: String,
    onEnabledChange: (Boolean) -> Unit,
    onModeChange: (String) -> Unit,
    onTimeChange: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    var showTimePickerModal by remember { mutableStateOf(false) }

    val (initialHour, initialMinute) = remember(time) {
        val parts = time.split(":")
        val h = parts.getOrNull(0)?.trim()?.toIntOrNull() ?: 7
        val m = parts.getOrNull(1)?.trim()?.toIntOrNull() ?: 0
        Pair(h.coerceIn(0, 23), m.coerceIn(0, 59))
    }

    if (showTimePickerModal) {
        val timePickerState = rememberTimePickerState(
            initialHour = initialHour,
            initialMinute = initialMinute,
            is24Hour = true
        )

        AlertDialog(
            onDismissRequest = { showTimePickerModal = false },
            confirmButton = {
                Button(
                    onClick = {
                        haptic.triggerClick()
                        val formattedTime = String.format(
                            Locale.US,
                            "%02d:%02d",
                            timePickerState.hour,
                            timePickerState.minute
                        )
                        onTimeChange(formattedTime)
                        showTimePickerModal = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = OvulationAmber)
                ) {
                    Text(text = "Готово", color = CanvasBase, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showTimePickerModal = false }) {
                    Text(text = "Скасувати", color = TextSecondary)
                }
            },
            title = {
                Text(
                    text = "Час ранкового нагадування",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary
                )
            },
            text = {
                Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    TimePicker(
                        state = timePickerState,
                        colors = TimePickerDefaults.colors(
                            clockDialColor = SurfaceSubtle,
                            clockDialSelectedContentColor = CanvasBase,
                            clockDialUnselectedContentColor = TextPrimary,
                            selectorColor = OvulationAmber,
                            timeSelectorSelectedContainerColor = OvulationAmber,
                            timeSelectorUnselectedContainerColor = SurfaceSubtle,
                            timeSelectorSelectedContentColor = CanvasBase,
                            timeSelectorUnselectedContentColor = TextPrimary
                        )
                    )
                }
            },
            containerColor = SurfaceCard,
            shape = RoundedCornerShape(20.dp)
        )
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (enabled) OvulationAmberBg.copy(alpha = 0.4f) else CanvasBase,
        border = BorderStroke(1.dp, if (enabled) OvulationAmberBorder.copy(alpha = 0.6f) else BorderSubtle),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Головний перемикач нагадування
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Default.Alarm,
                        contentDescription = null,
                        tint = if (enabled) OvulationAmberAccent else TextMuted,
                        modifier = Modifier.size(20.dp)
                    )
                    Column {
                        Text(
                            text = "Ранкове нагадування БТТ",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (enabled) TextPrimary else TextSecondary
                        )
                        Text(
                            text = if (enabled) "Спрацює до підйому з ліжка" else "Вимкнено",
                            fontSize = 11.sp,
                            color = TextMuted
                        )
                    }
                }

                Switch(
                    checked = enabled,
                    onCheckedChange = { checked ->
                        haptic.triggerClick()
                        onEnabledChange(checked)
                    },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.White,
                        checkedTrackColor = OvulationAmber,
                        uncheckedThumbColor = TextMuted,
                        uncheckedTrackColor = SurfaceSubtle
                    )
                )
            }

            // Розгортуваний блок вибору режиму та часу
            AnimatedVisibility(
                visible = enabled,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut()
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "Режим спрацювання:",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        color = TextSecondary
                    )

                    // Режим 1: За системним будильником
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (mode == "SYSTEM_ALARM") SurfaceCard else SurfaceSubtle,
                        border = BorderStroke(
                            1.dp,
                            if (mode == "SYSTEM_ALARM") OvulationAmberAccent.copy(alpha = 0.8f) else BorderSubtle
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                haptic.triggerClick()
                                onModeChange("SYSTEM_ALARM")
                            }
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(text = if (mode == "SYSTEM_ALARM") "🔘" else "⚪", fontSize = 14.sp)
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "За системним будильником",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (mode == "SYSTEM_ALARM") OvulationAmberAccent else TextPrimary
                                )
                                Text(
                                    text = "Спрацює одночасно з вашим стандартним будильником (вікно 04:00–11:00)",
                                    fontSize = 10.sp,
                                    color = TextSecondary,
                                    lineHeight = 14.sp
                                )
                            }
                        }
                    }

                    // Режим 2: Фіксований час
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (mode == "FIXED_TIME") SurfaceCard else SurfaceSubtle,
                        border = BorderStroke(
                            1.dp,
                            if (mode == "FIXED_TIME") OvulationAmberAccent.copy(alpha = 0.8f) else BorderSubtle
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                haptic.triggerClick()
                                onModeChange("FIXED_TIME")
                            }
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(text = if (mode == "FIXED_TIME") "🔘" else "⚪", fontSize = 14.sp)
                                Column {
                                    Text(
                                        text = "У точний час",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (mode == "FIXED_TIME") OvulationAmberAccent else TextPrimary
                                    )
                                    Text(
                                        text = "Строго за розкладом",
                                        fontSize = 10.sp,
                                        color = TextSecondary
                                    )
                                }
                            }

                            // Кнопка вибору часу
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = if (mode == "FIXED_TIME") OvulationAmberBg else SurfaceSubtle,
                                border = BorderStroke(1.dp, OvulationAmberBorder.copy(alpha = 0.7f)),
                                modifier = Modifier.clickable {
                                    haptic.triggerClick()
                                    showTimePickerModal = true
                                }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.AccessTime,
                                        contentDescription = null,
                                        tint = OvulationAmber,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        text = time,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = OvulationAmber
                                    )
                                }
                            }
                        }
                    }

                    // Клінічна підказка NFP/Sensiplan
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = CanvasBase,
                        border = BorderStroke(1.dp, BorderSubtle),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(8.dp),
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Info,
                                contentDescription = null,
                                tint = FollicularSageAccent,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = "Симптомотермальний метод Sensiplan вимагає вимірювання БТТ до підйому з ліжка. Не відкладайте вимірювання навіть на 15–20 хвилин.",
                                fontSize = 10.sp,
                                color = TextSecondary,
                                lineHeight = 14.sp
                            )
                        }
                    }
                }
            }
        }
    }
}
