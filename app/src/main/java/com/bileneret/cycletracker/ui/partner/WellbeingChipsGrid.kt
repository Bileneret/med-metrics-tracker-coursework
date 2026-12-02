package com.bileneret.cycletracker.ui.partner

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bileneret.cycletracker.data.SharingPolicy
import com.bileneret.cycletracker.ui.theme.*
import com.bileneret.cycletracker.viewmodel.PartnerUiState
import com.bileneret.cycletracker.viewmodel.PartnerWellbeingSummary
import com.bileneret.cycletracker.viewmodel.WELLBEING_ALL_OK_TEXT
import com.bileneret.cycletracker.viewmodel.WELLBEING_HIDDEN_TEXT

private val PainAccentColor = Color(0xFFF43F5E)  // Кораловий для чипа дискомфорту

internal fun hasPainComplaints(sosSymptom: String): Boolean {
    return sosSymptom.isNotBlank()
        && sosSymptom != WELLBEING_ALL_OK_TEXT
        && sosSymptom != WELLBEING_HIDDEN_TEXT
}

internal fun resolvePlaceholderText(partnerName: String): String {
    val name = partnerName.ifBlank { "Партнерка" }
    return "$name поки не відзначала сьогоднішній день • Дані оновляться після позначки"
}

/**
 * B5-P2-03: дані є, але приховані політикою/режимом тиші.
 * Не можна показувати «не відзначала» — це хибна картина стосунків.
 */
internal fun resolveHiddenPlaceholderText(): String =
    "Дані приховані налаштуваннями приватності • Партнерка веде щоденник, але не ділиться цією категорією"

internal fun resolvePillsChipLabel(): String = "💊 Обезболювальне прийнято"
internal fun resolveWaterChipLabel(waterCount: Int): String = "💧 Вода: $waterCount скл."
internal fun resolveBbtChipLabel(bbtReading: String): String = "🌡️ БТТ: $bbtReading"
internal fun resolveSleepChipLabel(sleepHours: String): String = "💤 Сон: $sleepHours"
internal fun resolveMoodChipLabel(moodEmoji: String, moodTitle: String): String = "$moodEmoji Настрій: $moodTitle"

/**
 * WellbeingChipsGrid — адаптивна сітка чипів самопочуття.
 *
 * Логіка відображення (критичні інваріанти):
 * 1. Якщо isDataHidden = true → показати «Приховано налаштуваннями приватності» (дані є, але не дозволені)
 * 2. Якщо hasDataToday = false → показати заглушку з динамічним ім'ям
 * 3. Чип дискомфорту: ЛИШЕ коли sosSymptom не порожній і не є службовим значенням «немає скарг»/«приховано»
 * 4. Чип настрою: коли moodTitle не службове «приховано»/«—» і дозволено shareMood
 * 5. Чип води: коли waterCount > 0 і дозволено shareHabits
 * 6. Чип таблеток: коли pillsCount > 0 і дозволено sharePills
 * 7. Чип БТТ: коли bbtReading != null і дозволено shareBbt
 * 8. Чип сну: коли sleepHours != null і дозволено shareSleep
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WellbeingChipsGrid(
    partnerName: String,
    wellbeing: PartnerWellbeingSummary,
    bbtReading: String? = null,
    sleepHours: String? = null,
    sharingPolicy: SharingPolicy = SharingPolicy.failClosed(),
    isDataHidden: Boolean = false,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = SurfaceCard,
        border = BorderStroke(1.dp, BorderSubtle),
        modifier = modifier
            .fillMaxWidth()
            .testTag("wellbeing_chips_grid")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Заголовок картки
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Стан $partnerName",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary,
                    modifier = Modifier.testTag("wellbeing_title")
                )
                if (wellbeing.isPeriodDay && sharingPolicy.sharePhase) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MenstrualRed.copy(alpha = 0.15f),
                        border = BorderStroke(1.dp, MenstrualRed.copy(alpha = 0.5f))
                    ) {
                        Text(
                            text = "🩸 Менструація",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MenstrualRed,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
            }

            if (isDataHidden) {
                // ── Дані приховані політикою/тишею, а не відсутні ──────────
                HiddenWellbeingPlaceholder(
                    modifier = Modifier.testTag("wellbeing_hidden_placeholder")
                )
            } else if (!wellbeing.hasDataToday) {
                // ── Заглушка — динамічне ім'я ──────────────────────────────
                EmptyWellbeingPlaceholder(
                    partnerName = partnerName,
                    modifier = Modifier.testTag("wellbeing_empty_placeholder")
                )
            } else {
                // ── Сітка чипів ─────────────────────────────────────────────
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    // 1. Дискомфорт/Біль: ЛИШЕ за реальних скарг
                    val hasPain = hasPainComplaints(wellbeing.sosSymptom)

                    if (hasPain) {
                        WellbeingChip(
                            label = "🩹 ${wellbeing.sosSymptom}",
                            accentBorder = PainAccentColor,
                            testTag = "chip_pain"
                        )
                    }

                    // 2. Настрій
                    if (sharingPolicy.shareMood
                        && wellbeing.moodTitle.isNotBlank()
                        && wellbeing.moodTitle != WELLBEING_HIDDEN_TEXT
                        && wellbeing.moodTitle != "—"
                        && wellbeing.moodTitle != "Не вказано"
                    ) {
                        WellbeingChip(
                            label = resolveMoodChipLabel(wellbeing.moodEmoji, wellbeing.moodTitle),
                            testTag = "chip_mood"
                        )
                    }

                    // 3. Сон — лише за окремою згодою shareSleep
                    if (sleepHours != null && sharingPolicy.shareSleep) {
                        WellbeingChip(
                            label = resolveSleepChipLabel(sleepHours),
                            testTag = "chip_sleep"
                        )
                    }

                    // 4. Вода — лише за окремою згодою shareHabits (B5-P2-06)
                    if (wellbeing.waterCount > 0 && sharingPolicy.shareHabits) {
                        WellbeingChip(
                            label = resolveWaterChipLabel(wellbeing.waterCount),
                            testTag = "chip_water"
                        )
                    }

                    // 5. Таблетки (маскований факт приймання, B5-P2-06/P1-03)
                    if (wellbeing.pillsCount > 0 && sharingPolicy.sharePills) {
                        WellbeingChip(
                            label = resolvePillsChipLabel(),
                            testTag = "chip_pills"
                        )
                    }

                    // 6. БТТ — лише за окремою згодою shareBbt
                    if (bbtReading != null && sharingPolicy.shareBbt) {
                        WellbeingChip(
                            label = resolveBbtChipLabel(bbtReading),
                            testTag = "chip_bbt"
                        )
                    }
                }
            }
        }
    }
}

/** Єдиний компактний стиль чипа в сітці самопочуття (без розривів рядків). */
@Composable
private fun WellbeingChip(
    label: String,
    accentBorder: Color? = null,
    testTag: String
) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = SurfaceSubtle,
        border = BorderStroke(
            width = if (accentBorder != null) 1.5.dp else 1.dp,
            color = accentBorder ?: BorderSubtle
        ),
        modifier = Modifier.testTag(testTag)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                color = TextPrimary
            )
        }
    }
}

/** Заглушка за відсутності даних за сьогодні. */
@Composable
private fun EmptyWellbeingPlaceholder(
    partnerName: String,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(text = "✨", fontSize = 16.sp)
        Text(
            text = resolvePlaceholderText(partnerName),
            fontSize = 12.sp,
            color = TextSecondary,
            lineHeight = 18.sp,
            modifier = Modifier.testTag("wellbeing_placeholder_text")
        )
    }
}

/** Заглушка, коли дані існують, але приховані політикою приватності або режимом тиші. */
@Composable
private fun HiddenWellbeingPlaceholder(
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(text = "🔒", fontSize = 16.sp)
        Text(
            text = resolveHiddenPlaceholderText(),
            fontSize = 12.sp,
            color = TextSecondary,
            lineHeight = 18.sp,
            modifier = Modifier.testTag("wellbeing_hidden_placeholder_text")
        )
    }
}
