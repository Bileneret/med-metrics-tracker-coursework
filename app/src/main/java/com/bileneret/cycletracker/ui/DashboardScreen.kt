package com.bileneret.cycletracker.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.automirrored.filled.ShowChart
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import java.time.LocalTime
import com.bileneret.cycletracker.domain.contraception.BlisterPill
import com.bileneret.cycletracker.domain.contraception.MissedPillRecommendation
import com.bileneret.cycletracker.ui.MonthlyCalendarView
import com.bileneret.cycletracker.ui.components.InteractiveBbtChart
import com.bileneret.cycletracker.ui.dashboard.CycleCircleSection
import com.bileneret.cycletracker.data.model.log.BleedingIntensity
import com.bileneret.cycletracker.ui.dashboard.PeriodEditBottomSheet
import com.bileneret.cycletracker.ui.dashboard.PrePmsAlertCard
import com.bileneret.cycletracker.ui.dashboard.SyncStatusDialog
import com.bileneret.cycletracker.ui.dashboard.WeekStripBar
import com.bileneret.cycletracker.ui.dashboard.components.BbtSnippetCard
import com.bileneret.cycletracker.ui.dashboard.components.DashboardTopAppBar
import com.bileneret.cycletracker.ui.dashboard.components.QuickActionBar
import com.bileneret.cycletracker.ui.dashboard.components.QuickNotesBottomSheet
import com.bileneret.cycletracker.ui.dashboard.components.StickyBottomLogBar
import com.bileneret.cycletracker.ui.dashboard.state.DashboardHeroState
import com.bileneret.cycletracker.ui.theme.CanvasBase
import com.bileneret.cycletracker.ui.theme.SurfaceCard
import com.bileneret.cycletracker.ui.theme.SurfaceCardBorder
import com.bileneret.cycletracker.ui.theme.TextMuted
import com.bileneret.cycletracker.ui.theme.TextPrimary
import com.bileneret.cycletracker.ui.theme.TextSecondary
import com.bileneret.cycletracker.ui.theme.triggerClick
import com.bileneret.cycletracker.viewmodel.DashboardViewModel

/**
 * Screen 1 — Головний дашборд дівчини (Dashboard 2.0):
 * Архітектура Scaffold із трьома постійними функціональними зонами:
 * - TopAppBar (48 dp): статус пари, місяць/рік, швидкий календар і профіль.
 * - WeekStripBar (60 dp): тижнева смуга з безпечними полями 16 dp (Anti-Back Gesture).
 * - Hero-домінанта (280 dp): візуальне коло циклу Flo або інтерактивний блістер КОК.
 * - Context Quick-Bar (48 dp): SOS-маяк і плашка швидкого чекину настрою/енергії.
 * - Згорнута плашка БТТ (56 dp): компактний зріз без візуального сміття.
 * - StickyBottomLogBar (56 dp): фіксована Thumb Zone для переходу до детального логу.
 * Особисті нотатки та 500 dp тексту акордеона виключені з вертикального скролу дашборда.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DashboardScreen(
    viewModel: DashboardViewModel,
    pairId: String,
    currentUid: String = "",
    onNavigateToDetailedLog: () -> Unit = {},
    onNavigateToTrends: () -> Unit = {},
    onOpenSettings: (() -> Unit)? = null
) {
    val rootState by viewModel.rootState.collectAsStateWithLifecycle()
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val haptic = LocalHapticFeedback.current

    LaunchedEffect(pairId, currentUid) {
        if (pairId.isNotBlank()) {
            viewModel.loadData(pairId = pairId, uid = currentUid)
        }
    }

    var showBbtSheet by remember { mutableStateOf(false) }
    var showPeriodEditSheet by rememberSaveable { mutableStateOf(false) }
    var showSyncErrorDialog by remember { mutableStateOf(false) }
    val bbtSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    // B4B-09: діалог помилок синхронізації відкривається при появі помилок
    // і доступний повторно за тапом на бейдж у шапці.
    LaunchedEffect(uiState.failedSyncCount) {
        if (uiState.failedSyncCount > 0) {
            showSyncErrorDialog = true
        }
    }

    // B4B-13: єдина постійна шапка — зовнішня (AppNavigation).
    // Внутрішній Scaffold більше не дублює TopAppBar, а системні інсети
    // вже застосовані ззовні (NavHost(Modifier.padding(innerPadding))).
    Scaffold(
        containerColor = CanvasBase,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
            StickyBottomLogBar(
                isFutureSelected = rootState.selectedDate.isAfter(LocalDate.now()),
                onClick = {
                    haptic.triggerClick()
                    onNavigateToDetailedLog()
                }
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(top = 4.dp, bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Компактна шапка дашборда: місяць/рік, статус пари, календар,
                // бейдж помилок синхронізації та налаштування.
                DashboardTopAppBar(
                    state = rootState.topBarState,
                    onOpenCalendar = { viewModel.setCalendarSheetVisible(true) },
                    onOpenSettings = onOpenSettings,
                    syncErrorCount = uiState.failedSyncCount,
                    onOpenSyncStatus = { showSyncErrorDialog = true }
                )

                // 1. Смуга тижня з безпечними полями 16 dp
                WeekStripBar(
                    state = rootState.weekStripState,
                    calendarMarkup = uiState.calendarMarkup,
                    allDocs = uiState.allDocs,
                    prediction = uiState.prediction,
                    onSelectDate = { date ->
                        haptic.triggerClick()
                        viewModel.selectDate(pairId, date)
                    },
                    modifier = Modifier.fillMaxWidth()
                )

                // 2. Hero-домінанта (коло природного циклу)
                val hero = rootState.heroState
                if (hero is DashboardHeroState.NaturalCycle) {
                    CycleCircleSection(
                        state = hero,
                        onTogglePeriod = {
                            haptic.triggerClick()
                            viewModel.togglePeriod(pairId)
                        },
                        onOpenPeriodEditor = {
                            haptic.triggerClick()
                            showPeriodEditSheet = true
                        },
                        onOpenDetailedLog = {
                            haptic.triggerClick()
                            onNavigateToDetailedLog()
                        },
                        modifier = Modifier.padding(horizontal = 16.dp)
                    )
                }

                // 2.5. Радар ПМС: випереджувальний алерт лютеїнового спаду
                val prePmsAlert = rootState.prePmsAlert
                AnimatedVisibility(
                    visible = prePmsAlert != null,
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut()
                ) {
                    if (prePmsAlert != null) {
                        PrePmsAlertCard(
                            alert = prePmsAlert,
                            onDismiss = {
                                haptic.triggerClick()
                                viewModel.dismissPrePmsAlert()
                            },
                            modifier = Modifier.padding(horizontal = 16.dp)
                        )
                    }
                }

                // 3. Контекстна панель швидких дій (нотатки та чекин)
                QuickActionBar(
                    state = rootState.quickActionsState,
                    onOpenQuickNotes = { viewModel.setQuickNotesSheetVisible(true) },
                    modifier = Modifier.padding(horizontal = 16.dp)
                )

                // 1) Аналітика та тренди
                Surface(
                    onClick = {
                        haptic.triggerClick()
                        onNavigateToTrends()
                    },
                    shape = RoundedCornerShape(16.dp),
                    color = SurfaceCard,
                    border = BorderStroke(1.dp, SurfaceCardBorder),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp)
                        .padding(horizontal = 16.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .background(Color(0xFF8B5CF6).copy(alpha = 0.15f), CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.ShowChart,
                                    contentDescription = "Тренди",
                                    tint = Color(0xFFA78BFA),
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            Column {
                                Text(
                                    text = "Аналітика та тренди",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = TextPrimary,
                                    maxLines = 1
                                )
                                Text(
                                    text = "Аналіз циклу, фаз і кореляцій симптомів",
                                    fontSize = 11.5.sp,
                                    color = TextSecondary,
                                    maxLines = 1
                                )
                            }
                        }
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = null,
                            tint = TextMuted,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                // 2) Базальна температура (Sensiplan)
                rootState.bbtSnippetState?.let { bbt ->
                    BbtSnippetCard(
                        state = bbt,
                        onClick = {
                            haptic.triggerClick()
                            showBbtSheet = true
                        },
                        modifier = Modifier.padding(horizontal = 16.dp)
                    )
                }

                // 3) Клінічні підказки прибрано з демо-версії.
            }
        }
    }

    // Модальна шторка швидких нотаток і лічильників
    if (rootState.isQuickNotesSheetVisible) {
        QuickNotesBottomSheet(
            state = rootState.quickNotesState,
            onDismiss = { viewModel.setQuickNotesSheetVisible(false) },
            onIncrementWater = { viewModel.incrementWater(pairId) },
            onDecrementWater = { viewModel.decrementWater(pairId) },
            onIncrementCoffee = { viewModel.incrementCoffee(pairId) },
            onDecrementCoffee = { viewModel.decrementCoffee(pairId) },
            onAddPill = { viewModel.addPill(pairId, it) },
            onDecrementPills = { viewModel.decrementPill(pairId) },
            onAddFood = { viewModel.addFood(pairId, it) },
            onDecrementFood = { viewModel.decrementFood(pairId) },
            onSelectMood = { viewModel.setMood(pairId, it) },
            onSelectEnergy = { viewModel.setEnergy(pairId, it) },
            onToggleSymptom = { viewModel.toggleSymptom(pairId, it) },
            onAddCustomSymptom = { viewModel.addCustomSymptom(pairId, currentUid, it) },
            onEditCustomSymptom = { old, new -> viewModel.editCustomSymptom(pairId, currentUid, old, new) },
            onDeleteCustomSymptom = { viewModel.removeCustomSymptom(pairId, currentUid, it) },
            savedMedications = uiState.savedMedications.ifEmpty { listOf("Ібупрофен", "Но-шпа", "Парацетамол", "Кетонал", "Вітаміни", "Спазмалгон") },
            // B4B-01: нотатка прив'язана до DailyDocument.notes обраного дня.
            initialNote = rootState.quickNotesState.note,
            onNoteChange = { viewModel.updateQuickNote(it) }
        )
    }

    // Модальна шторка графіка базальної температури (Sensiplan)
    if (showBbtSheet) {
        ModalBottomSheet(
            onDismissRequest = { showBbtSheet = false },
            sheetState = bbtSheetState,
            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
            containerColor = SurfaceCard,
            dragHandle = { BottomSheetDefaults.DragHandle() }
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 32.dp)
            ) {
                InteractiveBbtChart(
                    chartModel = uiState.bbtChartModel,
                    onNavigateToLog = {
                        showBbtSheet = false
                        onNavigateToDetailedLog()
                    }
                )
            }
        }
    }

    // Нижня шторка календаря на місяць
    if (rootState.isCalendarSheetVisible) {
        val calendarSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { viewModel.setCalendarSheetVisible(false) },
            sheetState = calendarSheetState,
            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
            containerColor = SurfaceCard,
            dragHandle = { BottomSheetDefaults.DragHandle() }
        ) {
            MonthlyCalendarView(
                selectedDate = rootState.selectedDate,
                calendarMarkup = uiState.calendarMarkup,
                allDocs = uiState.allDocs,
                prediction = uiState.prediction,
                cycles = uiState.cycles,
                metrics = uiState.currentMetrics,
                onDateSelected = { date ->
                    haptic.triggerClick()
                    viewModel.selectDate(pairId, date)
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            )
        }
    }

    // Flo-style шторка «Календар менструацій»
    if (showPeriodEditSheet) {
        val initialPeriodDates = remember(uiState.allDocs) {
            uiState.allDocs.filter { doc ->
                doc.isPeriodDay || BleedingIntensity.fromValue(doc.flowIntensity).isPeriod
            }.mapNotNull { doc ->
                runCatching { LocalDate.parse(doc.date) }.getOrNull()
            }.toSet()
        }
        val spottingDates = remember(uiState.allDocs) {
            uiState.allDocs.filter { doc ->
                !doc.isPeriodDay && (BleedingIntensity.fromValue(doc.flowIntensity) == BleedingIntensity.SPOTTING ||
                        doc.flowIntensity.trim().equals("SPOTTING", ignoreCase = true))
            }.mapNotNull { doc ->
                runCatching { LocalDate.parse(doc.date) }.getOrNull()
            }.toSet()
        }
        PeriodEditBottomSheet(
            initialPeriodDates = initialPeriodDates,
            spottingDates = spottingDates,
            onSave = { updatedPeriodDates, affectedRange ->
                viewModel.savePeriodDaysBatch(pairId, updatedPeriodDates, affectedRange)
                showPeriodEditSheet = false
            },
            onDismissRequest = {
                showPeriodEditSheet = false
            }
        )
    }

    if (showSyncErrorDialog && uiState.failedSyncCount > 0) {
        SyncStatusDialog(
            failedCount = uiState.failedSyncCount,
            onRetry = { viewModel.retrySync() },
            onDismiss = { showSyncErrorDialog = false }
        )
    }
}
