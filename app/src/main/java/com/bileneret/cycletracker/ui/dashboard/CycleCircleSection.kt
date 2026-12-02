package com.bileneret.cycletracker.ui.dashboard

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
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
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bileneret.cycletracker.services.CyclePhase
import com.bileneret.cycletracker.ui.dashboard.state.DashboardHeroState
import com.bileneret.cycletracker.ui.theme.FollicularSage
import com.bileneret.cycletracker.ui.theme.FollicularSageAccent
import com.bileneret.cycletracker.ui.theme.LutealAmber
import com.bileneret.cycletracker.ui.theme.MenstrualRed
import com.bileneret.cycletracker.ui.theme.MenstrualRedSoft
import com.bileneret.cycletracker.ui.theme.OvulationCyan
import com.bileneret.cycletracker.ui.theme.PcosMuted
import com.bileneret.cycletracker.ui.theme.SurfaceCard
import com.bileneret.cycletracker.ui.theme.TextPrimary
import com.bileneret.cycletracker.ui.theme.TextSecondary
import com.bileneret.cycletracker.viewmodel.DashboardUiState
import kotlin.math.abs

/**
 * Преміальний Hero-компонент природного менструального циклу (Dashboard 2.0 Flo-Style):
 * - Живий радіальний фон «Dynamic Phase Breathing» з інтерполяцією кольорів фаз
 * - Монолітна райдужна неонова дуга циклу (Multi-Phase SweepGradient) із заокругленням StrokeCap.Round
 * - Захисний режим затримки циклу (Over-cycle) з янтарною пульсацією
 * - Строгий контекстний чип продовження менструації з 2-го дня (+ Позначити виділення, із захистом від випадкового стирання)
 * - Інтерактивна тактильна поверхня кола для швидкого переходу до журналу
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun CycleCircleSection(
    state: DashboardHeroState.NaturalCycle,
    onTogglePeriod: () -> Unit,
    onOpenDetailedLog: () -> Unit = {},
    onOpenPeriodEditor: () -> Unit = onOpenDetailedLog,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current

    // 1. Кольори поточної та наступної фази для плавного градієнтного змішування (lerp)
    val (currentPhaseColor, nextPhaseColor) = when (state.currentPhase) {
        CyclePhase.MENSTRUAL -> MenstrualRed to FollicularSageAccent
        CyclePhase.FOLLICULAR -> FollicularSageAccent to OvulationCyan
        CyclePhase.OVULATORY -> OvulationCyan to LutealAmber
        CyclePhase.LUTEAL -> LutealAmber to MenstrualRed
        CyclePhase.DELAYED -> (if (state.pregnancyChanceText != null) PcosMuted else LutealAmber) to MenstrualRed
        CyclePhase.HORMONAL_PROTECTION -> FollicularSage to FollicularSage
        CyclePhase.WITHDRAWAL_BLEEDING -> MenstrualRed to MenstrualRed
    }

    // Відносний прогрес усередині фази (0.0..1.0)
    val p = state.phaseProgress.coerceIn(0f, 1f)

    // Динаміка глибини кольору: на початку 0.08, до середини 0.22, до кінця м'який спад
    val dynamicAlpha = 0.08f + 0.14f * (1f - 2f * abs(p - 0.5f)).coerceIn(0f, 1f)

    // Змішування з наступним фазовим кольором при наближенні до межі (progress > 0.7)
    val blendedBaseColor = if (p > 0.7f) {
        val blendRatio = ((p - 0.7f) / 0.3f).coerceIn(0f, 1f)
        lerp(currentPhaseColor, nextPhaseColor, blendRatio)
    } else {
        currentPhaseColor
    }

    val targetBreathingColor = blendedBaseColor.copy(alpha = dynamicAlpha)
    val animatedBreathingColor by animateColorAsState(
        targetValue = targetBreathingColor,
        animationSpec = tween(500),
        label = "phase_breathing_color"
    )

    val animatedPhaseColor by animateColorAsState(
        targetValue = currentPhaseColor,
        animationSpec = tween(500),
        label = "active_phase_color"
    )

    // 2. Райдужна шкала фаз (SweepGradient Angular Stops із гарантованою строгою монотонністю для Skia)
    val cycleLen = state.cycleLengthDays.takeIf { it > 0 }?.toFloat() ?: 28f
    val s0 = 0.0f
    val s1 = ((state.periodDurationDays * 0.75f) / cycleLen).coerceIn(0.04f, 0.22f)
    val s2 = (state.periodDurationDays.toFloat() / cycleLen).coerceIn(s1 + 0.02f, 0.30f)
    val s3 = (((state.periodDurationDays + state.follicularDurationDays) * 0.85f) / cycleLen).coerceIn(s2 + 0.02f, 0.58f)
    val s4 = ((state.periodDurationDays + state.follicularDurationDays).toFloat() / cycleLen).coerceIn(s3 + 0.02f, 0.68f)
    val s5 = ((state.periodDurationDays + state.follicularDurationDays + state.ovulationDurationDays).toFloat() / cycleLen).coerceIn(s4 + 0.02f, 0.78f)
    val s6 = (s5 + (1f - s5) * 0.25f).coerceIn(s5 + 0.02f, 0.88f)
    val s7 = 0.94f.coerceAtLeast(s6 + 0.02f)
    val s8 = 1.0f

    val sweepStops = remember(s1, s2, s3, s4, s5, s6, s7) {
        arrayOf(
            s0 to MenstrualRed,
            s1 to MenstrualRed,
            s2 to FollicularSageAccent,
            s3 to FollicularSageAccent,
            s4 to OvulationCyan,
            s5 to OvulationCyan,
            s6 to LutealAmber,
            s7 to LutealAmber,
            s8 to MenstrualRed
        )
    }

    val multiPhaseBrush = remember(sweepStops) {
        Brush.sweepGradient(colorStops = sweepStops)
    }

    // Кешовані параметри обводки для Canvas (0 allocations у DrawScope)
    val density = LocalDensity.current
    val haloWidthPx = with(density) { 13.dp.toPx() }
    val trackWidthPx = with(density) { 5.5.dp.toPx() }
    val haloStroke = remember(haloWidthPx) { Stroke(width = haloWidthPx, cap = StrokeCap.Round) }
    val trackStroke = remember(trackWidthPx) { Stroke(width = trackWidthPx, cap = StrokeCap.Round) }
    val bgTrackStroke = remember(trackWidthPx) { Stroke(width = trackWidthPx) }

    // Прогрес дуги
    val safeProgress = if (state.isDelayed) {
        1f
    } else if (state.progress.isFinite() && !state.progress.isNaN()) {
        state.progress.coerceIn(0.03f, 1f)
    } else {
        0.03f
    }

    val animatedProgress by animateFloatAsState(
        targetValue = safeProgress,
        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessLow),
        label = "cycle_progress"
    )

    // Пульсація янтарного ореолу при затримці циклу (активна лише при затримці)
    val pulseAlpha: Float
    val pulseWidthPx: Float
    if (state.isDelayed) {
        val infiniteTransition = rememberInfiniteTransition(label = "delay_pulse")
        val alpha by infiniteTransition.animateFloat(
            initialValue = 0.30f,
            targetValue = 0.90f,
            animationSpec = infiniteRepeatable(
                animation = tween(1200, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "delay_pulse_alpha"
        )
        val pulseWidthDp by infiniteTransition.animateFloat(
            initialValue = 6f,
            targetValue = 10f,
            animationSpec = infiniteRepeatable(
                animation = tween(1200, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "delay_pulse_width"
        )
        pulseAlpha = alpha
        pulseWidthPx = with(density) { pulseWidthDp.dp.toPx() }
    } else {
        pulseAlpha = 0f
        pulseWidthPx = 0f
    }

    // Тактильний пружинний ефект натискання на поверхню кола
    val circleInteractionSource = remember { MutableInteractionSource() }
    val isCirclePressed by circleInteractionSource.collectIsPressedAsState()
    val circleScale by animateFloatAsState(
        targetValue = if (isCirclePressed) 0.97f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
        label = "circle_scale"
    )

    // Перевірка відображення чипа: строго з 2-го дня менструації
    val showContinuationChip = (state.canExtendPeriod || (state.isPeriodYesterday && state.isPeriodToday)) && state.isPeriodButtonAllowed

    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp),
            contentAlignment = Alignment.Center
        ) {
            // Зовнішнє ембієнт-свічення (260 dp)
            Box(
                modifier = Modifier
                    .size(260.dp)
                    .clip(CircleShape)
                    .background(
                        Brush.radialGradient(
                            colors = listOf(animatedPhaseColor.copy(alpha = 0.20f), Color.Transparent)
                        )
                    )
            )

            // Двошаровий неоновий Canvas-рендеринг (242 dp) — чиста монолітна дуга
            Canvas(modifier = Modifier.size(242.dp)) {
                val safeSweep = (animatedProgress.coerceIn(0f, 1f)) * 360f

                // 0. Фоновий трек (360°, сірий графіт)
                drawArc(
                    color = Color(0xFF30363D).copy(alpha = 0.35f),
                    startAngle = -90f,
                    sweepAngle = 360f,
                    useCenter = false,
                    style = bgTrackStroke
                )

                // Поворот на -90°, щоб 0° відповідав 12 годинам
                rotate(degrees = -90f, pivot = center) {
                    if (safeSweep > 0.5f) {
                        // 1. Нижній шар: неоновий ореол збільшеної товщини (alpha = 0.25)
                        drawArc(
                            brush = multiPhaseBrush,
                            startAngle = 0f,
                            sweepAngle = safeSweep,
                            useCenter = false,
                            alpha = 0.25f,
                            style = haloStroke
                        )

                        // 2. Верхній шар: чіткий трек спектрального градієнта з акуратним StrokeCap.Round
                        drawArc(
                            brush = multiPhaseBrush,
                            startAngle = 0f,
                            sweepAngle = safeSweep,
                            useCenter = false,
                            style = trackStroke
                        )
                    }

                    // 3. Поведінка при затримці (Over-cycle): пульсуючий янтарний контур
                    if (state.isDelayed) {
                        drawArc(
                            color = LutealAmber.copy(alpha = pulseAlpha),
                            startAngle = 0f,
                            sweepAngle = 360f,
                            useCenter = false,
                            style = Stroke(width = pulseWidthPx, cap = StrokeCap.Round)
                        )
                    }
                }
            }

            // Інтерактивне тіло циферблата (226 dp) з тактильним відгуком Flo-style
            Surface(
                shape = CircleShape,
                color = SurfaceCard,
                border = BorderStroke(1.5.dp, animatedPhaseColor.copy(alpha = 0.45f)),
                shadowElevation = 8.dp,
                modifier = Modifier
                    .size(226.dp)
                    .graphicsLayer {
                        scaleX = circleScale
                        scaleY = circleScale
                    }
                    .clip(CircleShape)
                    .combinedClickable(
                        interactionSource = circleInteractionSource,
                        indication = null,
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onOpenDetailedLog()
                        },
                        onLongClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            onOpenPeriodEditor()
                        }
                    )
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.radialGradient(
                                colors = listOf(animatedBreathingColor, SurfaceCard)
                            )
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        // 1. Номер дня циклу (Великий 42sp Bold)
                        Text(
                            text = "${state.cycleDayNumber}",
                            fontSize = 42.sp,
                            fontWeight = FontWeight.Bold,
                            color = TextPrimary,
                            lineHeight = 44.sp,
                            textAlign = TextAlign.Center
                        )

                        // Лаконічний трекінг "ДЕНЬ ЦИКЛУ"
                        Text(
                            text = "ДЕНЬ ЦИКЛУ",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = 1.5.sp,
                            color = TextSecondary,
                            textAlign = TextAlign.Center
                        )

                        Spacer(modifier = Modifier.height(4.dp))

                        // 2. Назва фази циклу (автоперенос, захист від обрізання)
                        Text(
                            text = state.phaseText,
                            fontSize = if (state.phaseText.length > 22) 13.sp else 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = animatedPhaseColor,
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            lineHeight = 17.sp
                        )

                        // 3. Контекстний чип продовження менструації з 2-го дня АБО підзаголовок
                        if (showContinuationChip) {
                            Spacer(modifier = Modifier.height(6.dp))

                            Surface(
                                onClick = {
                                    if (!state.isPeriodToday) {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onTogglePeriod()
                                    }
                                },
                                enabled = !state.isPeriodToday,
                                shape = RoundedCornerShape(16.dp),
                                color = if (state.isPeriodToday) MenstrualRed.copy(alpha = 0.22f) else MenstrualRed.copy(alpha = 0.12f),
                                border = BorderStroke(
                                    width = 1.dp,
                                    color = if (state.isPeriodToday) MenstrualRed.copy(alpha = 0.6f) else MenstrualRed.copy(alpha = 0.5f)
                                ),
                                modifier = Modifier
                                    .height(32.dp)
                                    .wrapContentWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .padding(horizontal = 12.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    if (state.isPeriodToday) {
                                        Icon(
                                            imageVector = Icons.Default.Check,
                                            contentDescription = null,
                                            tint = MenstrualRedSoft,
                                            modifier = Modifier.size(13.dp)
                                        )
                                        Text(
                                            text = "Позначено",
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MenstrualRedSoft
                                        )
                                    } else {
                                        Icon(
                                            imageVector = Icons.Default.WaterDrop,
                                            contentDescription = null,
                                            tint = MenstrualRed,
                                            modifier = Modifier.size(13.dp)
                                        )
                                        Text(
                                            text = "Позначити виділення",
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = MenstrualRedSoft
                                        )
                                    }
                                }
                            }
                        } else {
                            val subtitleText = when {
                                !state.pregnancyChanceText.isNullOrBlank() -> state.pregnancyChanceText
                                state.isDelayed && state.delayDays > 0 -> "Затримка ${state.delayDays} дн."
                                state.daysUntilPeriod != null && state.daysUntilPeriod > 0 -> "Менструація через ${state.daysUntilPeriod} дн."
                                else -> null
                            }

                            subtitleText?.let { text ->
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = text,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = TextSecondary,
                                    textAlign = TextAlign.Center,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Перевантаження для зворотної сумісності з фасадним DashboardUiState.
 */
@Composable
fun CycleCircleSection(
    uiState: DashboardUiState,
    onTogglePeriodDay: () -> Unit,
    onToggleQuickNotes: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val naturalHero = DashboardHeroState.NaturalCycle(
        cycleDayText = uiState.cycleDayText,
        formattedDateText = uiState.selectedDate.toString(),
        phaseText = uiState.phaseText,
        currentPhase = uiState.currentPhase,
        pregnancyChanceText = null,
        progress = 0.05f,
        isPeriodToday = uiState.isPeriodToday,
        isSpotting = false,
        isPeriodButtonAllowed = !uiState.isArchivedPreCoc
    )
    CycleCircleSection(
        state = naturalHero,
        onTogglePeriod = onTogglePeriodDay,
        onOpenDetailedLog = onToggleQuickNotes,
        modifier = modifier
    )
}
