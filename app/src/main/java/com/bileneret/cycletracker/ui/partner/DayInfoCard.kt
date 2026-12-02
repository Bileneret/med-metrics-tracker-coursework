package com.bileneret.cycletracker.ui.partner

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bileneret.cycletracker.data.PartnerDashboardStyle
import com.bileneret.cycletracker.services.CyclePhase
import com.bileneret.cycletracker.ui.theme.*
import com.bileneret.cycletracker.viewmodel.PartnerUiState

import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.clipRect

// ── Делегування рівня енергії в domain.partner (зворотна сумісність для UI і тестів) ──
typealias EnergyBarLevel = com.bileneret.cycletracker.domain.partner.EnergyBarLevel

fun toEnergyBarLevel(rawPercent: Int?): EnergyBarLevel =
    com.bileneret.cycletracker.domain.partner.toEnergyBarLevel(rawPercent)

fun toEnergyBarLevel(rawLevel: String?): EnergyBarLevel =
    com.bileneret.cycletracker.domain.partner.toEnergyBarLevel(rawLevel)

enum class EnergyLevel { VERY_LOW, LOW, NORMAL, HIGH, VERY_HIGH }
fun EnergyLevel.toBarLevel(): EnergyBarLevel = when (this) {
    EnergyLevel.VERY_LOW  -> EnergyBarLevel.VERY_LOW
    EnergyLevel.LOW       -> EnergyBarLevel.LOW
    EnergyLevel.NORMAL    -> EnergyBarLevel.NORMAL
    EnergyLevel.HIGH      -> EnergyBarLevel.HIGH
    EnergyLevel.VERY_HIGH -> EnergyBarLevel.VERY_HIGH
}

// ── Hero DayInfoCard ──────────────────────────────────────────────────────────

@Composable
fun DayInfoCard(
    uiState: PartnerUiState,
    modifier: Modifier = Modifier
    // onStyleToggle ВИДАЛЕНО — перемикач перенесено в PartnerSettingsSheet (Спринт 1)
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = SurfaceCard,
        border = androidx.compose.foundation.BorderStroke(1.dp, BorderSubtle),
        modifier = modifier
            .fillMaxWidth()
            .testTag("day_info_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // ── 1. Рядок фази + день циклу ──────────────────────────────
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = if (uiState.isPhaseShared) "ДЕНЬ ЦИКЛУ" else "ЦИКЛ",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 1.5.sp,
                        color = TextSecondary,
                        modifier = Modifier.testTag("day_info_cycle_label")
                    )
                    // B5-P0-02: без явного дозволу номер дня циклу не показується.
                    Text(
                        text = if (uiState.isPhaseShared) "${uiState.cycleDayNumber}" else "—",
                        fontSize = 44.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = if (uiState.isPhaseShared) TextPrimary else TextMuted,
                        lineHeight = 46.sp,
                        modifier = Modifier.testTag("day_info_cycle_number")
                    )
                }
                // Плашка фази (справа)
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (uiState.isPhaseShared) {
                        phaseAccentColor(uiState.currentPhase).copy(alpha = 0.15f)
                    } else {
                        SurfaceSubtle
                    },
                    border = androidx.compose.foundation.BorderStroke(
                        1.dp,
                        if (uiState.isPhaseShared) {
                            phaseAccentColor(uiState.currentPhase).copy(alpha = 0.5f)
                        } else {
                            BorderSubtle
                        }
                    )
                ) {
                    Text(
                        text = uiState.currentPhaseName.ifBlank { "—" },
                        fontSize = if (uiState.isPhaseShared) 12.sp else 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (uiState.isPhaseShared) phaseAccentColor(uiState.currentPhase) else TextMuted,
                        modifier = Modifier
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                            .testTag("day_info_phase_title")
                    )
                }
            }

            // ── 2. Динамічний лічильник днів (орієнтир) ──────────────────
            val orienteerText = buildOrienteerText(uiState)
            if (orienteerText != null) {
                Text(
                    text = orienteerText,
                    fontSize = 13.sp,
                    color = if (uiState.isDelayed) LutealAmber else TextSecondary,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.testTag("days_until_period_text")
                )
            }

            // ── 3. Градієнтний EnergyBar ──────────────────────────────────
            GradientEnergyBar(
                level = uiState.energyLevel,
                hasData = uiState.wellbeing.hasEnergyData,
                modifier = Modifier.testTag("energy_bar")
            )
        }
    }
}

/** Формує рядок орієнтира за правилами специфікації. */
internal fun buildOrienteerText(uiState: PartnerUiState): String? {
    // B5-P0-02: за прихованої фази орієнтири (день/овуляція/затримка) не розкриваються.
    if (!uiState.isPhaseShared) return null
    return when {
        // 1. Затримка — найвищий пріоритет
        uiState.isDelayed -> {
            val delayDays = (uiState.cycleDayNumber - uiState.cycleLengthDays).coerceAtLeast(1)
            "Затримка +$delayDays дн."
        }
        // 2. Менструація — СТРОГО до овуляції, жодних "до овуляції ~14 дн."!
        uiState.currentPhase == CyclePhase.MENSTRUAL -> {
            val duration = uiState.periodDurationDays.takeIf { it > 0 } ?: 5
            "День ${uiState.cycleDayNumber} з $duration менструації"
        }
        // 3. Фолікулярна фаза — лише коли місячні закінчилися
        uiState.currentPhase == CyclePhase.FOLLICULAR &&
            uiState.daysUntilOvulation != null && uiState.daysUntilOvulation > 0 -> {
            "До овуляції ~${uiState.daysUntilOvulation} дн."
        }
        // 4. Овуляторна та лютеїнова фази
        uiState.daysUntilPeriod != null && uiState.daysUntilPeriod > 0 -> {
            "До менструації ~${uiState.daysUntilPeriod} дн."
        }
        else -> null
    }
}

/** Акцентний колір поточної фази (збігається з палітрою теми). */
@Composable
private fun phaseAccentColor(phase: CyclePhase): Color = when (phase) {
    CyclePhase.MENSTRUAL          -> MenstrualRed
    CyclePhase.FOLLICULAR         -> FollicularSage
    CyclePhase.OVULATORY          -> OvulationCyan
    CyclePhase.LUTEAL             -> LutealAmber
    CyclePhase.DELAYED            -> LutealAmber
    CyclePhase.HORMONAL_PROTECTION -> FollicularSage
    CyclePhase.WITHDRAWAL_BLEEDING -> MenstrualRed
}

// ── Градієнтний EnergyBar ─────────────────────────────────────────────────────

private val FullEnergyGradient = Brush.horizontalGradient(
    0.00f to Color(0xFFFF5C5C), // Червоний
    0.35f to Color(0xFFE2B93B), // Янтарний перехід
    0.65f to Color(0xFF4EBA87), // Зелений
    1.00f to Color(0xFF4DD0E1)  // Бірюзовий
)

private val EnergyInactiveColor = Color(0xFF30363D)

internal fun resolveEnergyTargetFraction(hasData: Boolean, level: EnergyBarLevel): Float =
    if (!hasData) 0f else level.fraction

internal fun resolveEnergyCaption(hasData: Boolean, level: EnergyBarLevel): String =
    if (!hasData) "Очікування позначки дня" else level.title

@Composable
fun GradientEnergyBar(
    level: EnergyBarLevel,
    hasData: Boolean,
    modifier: Modifier = Modifier
) {
    val targetFraction = resolveEnergyTargetFraction(hasData, level)

    val animatedFraction by animateFloatAsState(
        targetValue = targetFraction,
        animationSpec = tween(durationMillis = 600),
        label = "energy_mask"
    )

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(10.dp)
                .clip(RoundedCornerShape(5.dp))
                .background(EnergyInactiveColor.copy(alpha = 0.35f))
                .testTag("energy_bar_track")
        ) {
            if (hasData && animatedFraction > 0f) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .drawWithContent {
                            clipRect(right = size.width * animatedFraction) {
                                this@drawWithContent.drawContent()
                            }
                        }
                        .background(FullEnergyGradient)
                        .testTag("energy_bar_fill")
                )
            }
        }

        // Підпис під баром
        val caption = resolveEnergyCaption(hasData, level)
        Text(
            text = caption,
            fontSize = 11.sp,
            color = if (!hasData) TextMuted else TextSecondary,
            fontWeight = FontWeight.Normal,
            modifier = Modifier.testTag("energy_bar_caption")
        )
    }
}
