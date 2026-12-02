package com.bileneret.cycletracker.ui.trends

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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Spa
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.material3.Text
import com.bileneret.cycletracker.ui.components.StandardTopAppBar
import androidx.compose.runtime.Composable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bileneret.cycletracker.data.local.CycleEntity
import com.bileneret.cycletracker.domain.trends.TrendsMode
import com.bileneret.cycletracker.domain.trends.TrendsUiState
import com.bileneret.cycletracker.ui.theme.CanvasBase
import com.bileneret.cycletracker.ui.theme.FollicularSage
import com.bileneret.cycletracker.ui.theme.FollicularSageAccent
import com.bileneret.cycletracker.ui.theme.FollicularSageBg
import com.bileneret.cycletracker.ui.theme.FollicularSageBorder
import com.bileneret.cycletracker.ui.theme.MenstrualRedSoft
import com.bileneret.cycletracker.ui.theme.OvulationAmber
import com.bileneret.cycletracker.ui.theme.OvulationAmberBg
import com.bileneret.cycletracker.ui.theme.SurfaceCard
import com.bileneret.cycletracker.ui.theme.SurfaceCardBorder
import com.bileneret.cycletracker.ui.theme.SurfaceCardBorderSubtle
import com.bileneret.cycletracker.ui.theme.TextMuted
import com.bileneret.cycletracker.ui.theme.TextPrimary
import com.bileneret.cycletracker.ui.theme.TextSecondary
import com.bileneret.cycletracker.viewmodel.TrendsViewModel

/**
 * Відмінювання числівників для днів (наприклад: «32 дні», «21 день», «28 днів»).
 */
fun formatDaysPlural(days: Int): String {
    val abs = kotlin.math.abs(days) % 100
    val rem = abs % 10
    return when {
        abs in 11..19 -> "$days днів"
        rem == 1 -> "$days день"
        rem in 2..4 -> "$days дні"
        else -> "$days днів"
    }
}

/**
 * Поріг ACOG/FIGO для регулярності циклу: розкид довжини (max − min) понад 7 днів.
 */
private const val ACOG_MAX_SPREAD_DAYS = 7

/**
 * Головний екран аналітики та трендів циклів (CycleTrendsScreen).
 * Надає два режими сприйняття:
 * 1. Зрозумілий (HUMAN): наочні картки та матриця симптомів.
 * 2. Клінічний (CLINICAL): гістограма на чистому Canvas, стабільність лютеїнової фази та коридори норми.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CycleTrendsScreen(
    viewModel: TrendsViewModel,
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
    showTopBar: Boolean = false,
    onCycleClick: (CycleEntity) -> Unit = {},
    onNavigateToDailyLog: () -> Unit = {}
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    Scaffold(
        containerColor = CanvasBase,
        topBar = {
            if (showTopBar) {
                StandardTopAppBar(
                    title = "Аналітика та тренди",
                    onNavigateBack = onNavigateBack
                )
            }
        }
    ) { innerPadding ->
        if (uiState.isLoading) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(color = FollicularSageAccent)
            }
        } else {
            Column(
                modifier = modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(horizontal = 16.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // 1. Перемикач режиму: Зрозумілий vs Клінічний
                ModeSwitchTabRow(
                    selectedMode = uiState.selectedMode,
                    onModeSelected = { viewModel.selectMode(it) }
                )

                // 2. Контент залежно від наявності даних і вибраного режиму
                if (uiState.cycleMetrics.historicalCycles.isEmpty()) {
                    TrendsEmptyStateCard(onNavigateToDailyLog = onNavigateToDailyLog)
                } else if (uiState.selectedMode == TrendsMode.HUMAN) {
                    HumanTrendsContent(
                        uiState = uiState,
                        onNavigateToDailyLog = onNavigateToDailyLog
                    )
                } else {
                    ClinicalTrendsContent(
                        uiState = uiState,
                        onCycleClick = onCycleClick
                    )
                }

                Spacer(modifier = Modifier.height(48.dp).navigationBarsPadding())
            }
        }
    }
}

/**
 * Перемикач режимів сприйняття даних.
 */
@Composable
private fun ModeSwitchTabRow(
    selectedMode: TrendsMode,
    onModeSelected: (TrendsMode) -> Unit
) {
    val modes = listOf(
        TrendsMode.HUMAN to "✨ Зрозумілий",
        TrendsMode.CLINICAL to "🩺 Клінічний"
    )
    val selectedIndex = modes.indexOfFirst { it.first == selectedMode }

    TabRow(
        selectedTabIndex = selectedIndex,
        containerColor = SurfaceCard,
        contentColor = FollicularSageAccent,
        indicator = { tabPositions ->
            if (selectedIndex in tabPositions.indices) {
                TabRowDefaults.SecondaryIndicator(
                    modifier = Modifier.tabIndicatorOffset(tabPositions[selectedIndex]),
                    color = FollicularSageAccent,
                    height = 3.dp
                )
            }
        },
        divider = {
            Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(SurfaceCardBorder))
        },
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .border(1.dp, SurfaceCardBorder, RoundedCornerShape(12.dp))
    ) {
        modes.forEachIndexed { index, (mode, title) ->
            val isSelected = selectedIndex == index
            Tab(
                selected = isSelected,
                onClick = { onModeSelected(mode) },
                text = {
                    Text(
                        text = title,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                        color = if (isSelected) FollicularSageAccent else TextSecondary,
                        fontSize = 14.sp
                    )
                }
            )
        }
    }
}

private data class RegularityStatusConfig(
    val text: String,
    val bg: Color,
    val color: Color,
    val border: Color
)

/**
 * Контент "Зрозумілого" режиму: великі картки та теплова карта симптомів.
 */
@Composable
private fun HumanTrendsContent(
    uiState: TrendsUiState,
    onNavigateToDailyLog: () -> Unit = {}
) {
    val metrics = uiState.cycleMetrics

    // Картка середнього циклу
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, SurfaceCardBorder, RoundedCornerShape(16.dp)),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = SurfaceCard)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp)
        ) {
            Text(
                text = "Твій середній цикл",
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary
            )
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                verticalAlignment = Alignment.Bottom
            ) {
                Text(
                    text = "${metrics.averageCycleLength}",
                    fontSize = 38.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary
                )
                val dayUnit = formatDaysPlural(metrics.averageCycleLength).substringAfter(' ')
                Text(
                    text = " $dayUnit",
                    fontSize = 20.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = TextSecondary,
                    modifier = Modifier.padding(bottom = 6.dp, start = 4.dp)
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Статус регулярності: єдиний поріг ACOG/FIGO — розкид (max − min) > 7 днів
            // вважається нерегулярним циклом в обох режимах екрана (B8A-11).
            val variance = metrics.cycleLengthVariance
            val isAbnormalRange = metrics.minCycleLength < 21 || metrics.maxCycleLength > 35
            val isIrregular = variance != null && (variance > ACOG_MAX_SPREAD_DAYS || isAbnormalRange)

            val statusConfig = when {
                // За менш ніж трьох циклів розкид не визначений: не можна інтерполювати
                // «±null дн.» у клінічний текст (B8A-21).
                variance == null -> RegularityStatusConfig(
                    text = if (isAbnormalRange) {
                        "Регулярність не оцінена (потрібно мінімум 3 завершені цикли). Довжина циклу ${metrics.minCycleLength}–${metrics.maxCycleLength} дн. поза коридором 21–35."
                    } else {
                        "Недостатньо завершених циклів для оцінки регулярності (потрібно мінімум 3)"
                    },
                    bg = if (isAbnormalRange) OvulationAmberBg else FollicularSageBg,
                    color = if (isAbnormalRange) OvulationAmber else FollicularSageAccent,
                    border = if (isAbnormalRange) OvulationAmber.copy(alpha = 0.5f) else FollicularSageBorder.copy(alpha = 0.5f)
                )
                isIrregular -> RegularityStatusConfig(
                    text = "Нерегулярний: розкид довжини циклу ${metrics.minCycleLength}–${metrics.maxCycleLength} дн. (max − min = $variance дн., поріг ACOG — 7)",
                    bg = Color(0xFFE5534B).copy(alpha = 0.15f),
                    color = Color(0xFFE5534B),
                    border = Color(0xFFE5534B).copy(alpha = 0.5f)
                )
                else -> RegularityStatusConfig(
                    text = "Регулярний: розкид довжини циклу $variance дн. (норма ACOG — не більше 7)",
                    bg = FollicularSageBg,
                    color = FollicularSageAccent,
                    border = FollicularSageBorder.copy(alpha = 0.5f)
                )
            }

            Surface(
                shape = RoundedCornerShape(8.dp),
                color = statusConfig.bg,
                border = androidx.compose.foundation.BorderStroke(1.dp, statusConfig.border)
            ) {
                Text(
                    text = statusConfig.text,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    color = statusConfig.color,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                )
            }
        }
    }

    // Дві компактні картки в ряд: Овуляція та Менструація
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Вікно овуляції
        Card(
            modifier = Modifier
                .weight(1f)
                .border(1.dp, SurfaceCardBorder, RoundedCornerShape(16.dp)),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = SurfaceCard)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp)
            ) {
                Text(
                    text = "Вікно овуляції",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
                Spacer(modifier = Modifier.height(6.dp))
                // Без підтверджених овуляцій не можна показувати «14-й день» як факт (B8A-23)
                val confirmedOvulationDay = metrics.typicalOvulationDay
                Text(
                    text = confirmedOvulationDay?.let { "${it}-й день" } ?: "Немає даних",
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (confirmedOvulationDay != null) FollicularSageAccent else TextMuted
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = when {
                        confirmedOvulationDay != null && metrics.averageLutealPhaseLength != null ->
                            "Друга фаза: ${formatDaysPlural(metrics.averageLutealPhaseLength)}"
                        confirmedOvulationDay != null -> "За підтвердженими овуляціями"
                        else -> "Овуляцію не підтверджено (потрібні тест ЛГ або БТТ)"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = TextMuted,
                    fontSize = 11.sp
                )
            }
        }

        // Тривалість менструації
        Card(
            modifier = Modifier
                .weight(1f)
                .border(1.dp, SurfaceCardBorder, RoundedCornerShape(16.dp)),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = SurfaceCard)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp)
            ) {
                Text(
                    text = "Менструація",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = formatDaysPlural(metrics.averagePeriodLength),
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    color = MenstrualRedSoft
                )
                Spacer(modifier = Modifier.height(4.dp))
                // «Фізіологічну норму» не можна писати при меноррагії/олігоменореї (B8A-23)
                val isPeriodLengthNormal = metrics.averagePeriodLength in 3..7
                Text(
                    text = if (isPeriodLengthNormal) {
                        "У коридорі 3–7 днів"
                    } else {
                        "Поза коридором 3–7 днів — потребує оцінки лікаря"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isPeriodLengthNormal) TextMuted else OvulationAmber,
                    fontSize = 11.sp
                )
            }
        }
    }

    // Інсайт за характером симптомів (якщо є дані)
    val topLutealSymptom = uiState.symptomFrequencies.maxByOrNull { it.lutealCount }
    if (topLutealSymptom != null && topLutealSymptom.lutealCount > 0) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, FollicularSageBorder.copy(alpha = 0.5f), RoundedCornerShape(16.dp)),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = SurfaceCard)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.Spa,
                    contentDescription = null,
                    tint = FollicularSageAccent,
                    modifier = Modifier.size(24.dp)
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column {
                    Text(
                        text = "Характер передменструальної фази",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "Головний симптом лютеїнової фази: «${topLutealSymptom.symptomName}» (відзначено ${topLutealSymptom.lutealCount} раз).",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                }
            }
        }
    }

    // Картка «Спосіб життя: Сон і спазми» з інтерактивним блоком CTA
    val sleepInsight = uiState.sleepInsight

    val hasSignificantNegativeCorrelation = sleepInsight != null &&
        !sleepInsight.pearsonR.isNaN() &&
        sleepInsight.pearsonR <= -0.3

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, SurfaceCardBorder, RoundedCornerShape(16.dp)),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = SurfaceCard)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.Bedtime,
                    contentDescription = null,
                    tint = FollicularSageAccent,
                    modifier = Modifier.size(24.dp)
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Взаємозв'язок зі сном",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    // Кореляція не доводить причинність: формулюємо як зв'язок і показуємо r/n (B8A-14)
                    val sleepInsightText = if (sleepInsight != null && hasSignificantNegativeCorrelation) {
                        val r = String.format(java.util.Locale.US, "%.2f", sleepInsight.pearsonR)
                        "Сон пов'язаний зі спазмами: r = $r, спостережень — ${sleepInsight.sampleSize}."
                    } else {
                        "Відзначай сон і самопочуття для виявлення прихованих тригерів болю."
                    }
                    Text(
                        text = sleepInsightText,
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                }
            }

            if (!hasSignificantNegativeCorrelation) {
                Spacer(modifier = Modifier.height(12.dp))
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = FollicularSageBg,
                    border = androidx.compose.foundation.BorderStroke(1.dp, FollicularSageBorder.copy(alpha = 0.5f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { onNavigateToDailyLog() }
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 9.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Відзначити сон за сьогодні",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = FollicularSageAccent
                        )
                    }
                }
            }
        }
    }

    // Теплова карта симптомів
    SymptomHeatmapCard(frequencies = uiState.symptomFrequencies)
}

/**
 * Контент "Клінічного" режиму: гістограма Canvas, стабільність лютеїнової фази та показники.
 */
@Composable
private fun ClinicalTrendsContent(
    uiState: TrendsUiState,
    onCycleClick: (CycleEntity) -> Unit = {}
) {
    // У демо-версії клінічний режим показує базову теплову карту симптомів.
    SymptomHeatmapCard(frequencies = uiState.symptomFrequencies)
}

/**
 * Стильна заглушка за відсутності завершених циклів (AMOLED Midnight Velvet Slate).
 */
@Composable
private fun TrendsEmptyStateCard(
    onNavigateToDailyLog: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier
            .fillMaxWidth()
            .border(1.dp, SurfaceCardBorder, RoundedCornerShape(16.dp)),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = SurfaceCard)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(CircleShape)
                    .background(FollicularSageBg),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Info,
                    contentDescription = null,
                    tint = FollicularSageAccent,
                    modifier = Modifier.size(28.dp)
                )
            }
            Spacer(modifier = Modifier.height(16.dp))
            Text(
                text = "Недостатньо даних для аналізу",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = TextPrimary,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "Аналітика стане доступною після завершення першого повного циклу.",
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary,
                textAlign = TextAlign.Center,
                lineHeight = 20.sp
            )
            Spacer(modifier = Modifier.height(16.dp))
            // CTA на щоденник: без нього користувачці із симптомами, але без закритого циклу
            // нікуди подітися з порожнього екрана (B8A-33)
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = FollicularSageBg,
                border = androidx.compose.foundation.BorderStroke(1.dp, FollicularSageBorder.copy(alpha = 0.5f)),
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { onNavigateToDailyLog() }
            ) {
                Text(
                    text = "Заповнити щоденник",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = FollicularSageAccent,
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp)
                )
            }
        }
    }
}
