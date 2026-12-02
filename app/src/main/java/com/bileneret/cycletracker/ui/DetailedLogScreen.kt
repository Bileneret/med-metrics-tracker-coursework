package com.bileneret.cycletracker.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.ui.draw.clip
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bloodtype
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.NightsStay
import androidx.compose.material.icons.filled.Thermostat
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TextButton
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.material.icons.filled.Warning
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import com.bileneret.cycletracker.ui.MonthlyCalendarView
import com.bileneret.cycletracker.ui.dashboard.WeekStripBar
import com.bileneret.cycletracker.ui.theme.WarningAmber
import java.time.LocalDate
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import com.bileneret.cycletracker.ui.components.BbtReminderSettingsCard
import com.bileneret.cycletracker.ui.components.StandardTopAppBar
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bileneret.cycletracker.data.local.UserCustomTagEntity
import com.bileneret.cycletracker.data.model.log.BleedingIntensity
import com.bileneret.cycletracker.data.model.log.CervicalMucusType
import com.bileneret.cycletracker.data.model.log.IntimacyType
import com.bileneret.cycletracker.data.model.log.OvulationTestResult
import com.bileneret.cycletracker.data.model.log.TagCategory
import com.bileneret.cycletracker.ui.theme.AccentBlue
import com.bileneret.cycletracker.ui.theme.AccentBlueDark
import com.bileneret.cycletracker.ui.theme.AccentBlueBorder
import com.bileneret.cycletracker.ui.theme.CanvasBase
import com.bileneret.cycletracker.ui.theme.FloHeartPink
import com.bileneret.cycletracker.ui.theme.FollicularSage
import com.bileneret.cycletracker.ui.theme.FollicularSageAccent
import com.bileneret.cycletracker.ui.theme.FollicularSageBg
import com.bileneret.cycletracker.ui.theme.FollicularSageBorder
import com.bileneret.cycletracker.ui.theme.MenstrualRed
import com.bileneret.cycletracker.ui.theme.MenstrualRedBg
import com.bileneret.cycletracker.ui.theme.MenstrualRedBorder
import com.bileneret.cycletracker.ui.theme.MenstrualRedSoft
import com.bileneret.cycletracker.ui.theme.OvulationAmber
import com.bileneret.cycletracker.ui.theme.OvulationAmberAccent
import com.bileneret.cycletracker.ui.theme.OvulationAmberBg
import com.bileneret.cycletracker.ui.theme.OvulationAmberBorder
import com.bileneret.cycletracker.ui.theme.SurfaceCard
import com.bileneret.cycletracker.ui.theme.SurfaceCardBorder
import com.bileneret.cycletracker.ui.theme.SurfaceCardBorderSubtle
import com.bileneret.cycletracker.ui.theme.TextMuted
import com.bileneret.cycletracker.ui.theme.TextPrimary
import com.bileneret.cycletracker.ui.theme.TextSecondary
import com.bileneret.cycletracker.ui.theme.triggerClick
import com.bileneret.cycletracker.viewmodel.DetailedLogViewModel

private val BBT_INPUT_REGEX = Regex("""^\d{0,2}([.,]\d{0,2})?$""")

private val TagCategorySaver = Saver<TagCategory?, String>(
    save = { it?.name ?: "" },
    restore = { if (it.isEmpty()) null else runCatching { TagCategory.valueOf(it) }.getOrNull() }
)

private val UserCustomTagEntitySaver = Saver<UserCustomTagEntity?, List<Any>>(
    save = { entity ->
        entity?.let { listOf(it.id, it.category.name, it.title) } ?: emptyList()
    },
    restore = { list ->
        if (list.isEmpty()) null
        else UserCustomTagEntity(
            id = list[0] as Long,
            category = TagCategory.valueOf(list[1] as String),
            title = list[2] as String
        )
    }
)

/**
 * Екран «Детальний лог дня» (DetailedLogScreen).
 * Побудований у суворій відповідності до клінічних стандартів і дизайн-коду «Midnight Velvet Slate».
 *
 * Секції:
 * 1. Інтенсивність кровотечі (Мажучі != початок циклу; лише легка/помірна/рясна починає менструацію)
 * 2. Цервікальний слиз і виділення (5 станів із медичними підказками)
 * 3. Фізіологічні біомаркери (БТТ із кроком ±0.1 і тест на овуляцію LH)
 * 4. Симптоми ПМС і самопочуття (10 типових + кастомні теги з Room)
 * 5. Фактори зсуву циклу (9 типових + кастомні теги з Room)
 * 6. Інтимна близькість (Zero-Knowledge, бейдж приватності, 4 типи + 6 контекстних чипів)
 */
@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun DetailedLogScreen(
    viewModel: DetailedLogViewModel,
    onNavigateBack: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    var isCalendarSheetVisible by rememberSaveable { mutableStateOf(false) }
    var currentManagingCategory by rememberSaveable(stateSaver = TagCategorySaver) { mutableStateOf<TagCategory?>(null) }

    androidx.activity.compose.BackHandler {
        viewModel.flushPendingSave()
        onNavigateBack()
    }

    Scaffold(
        containerColor = CanvasBase,
        topBar = {
            StandardTopAppBar(
                title = "Детальний лог",
                onNavigateBack = {
                    haptic.triggerClick()
                    viewModel.flushPendingSave()
                    onNavigateBack()
                },
                actions = {
                    AnimatedVisibility(
                        visible = uiState.isSavedIndicatorVisible || uiState.isSaving,
                        enter = fadeIn(),
                        exit = fadeOut()
                    ) {
                        Row(
                            modifier = Modifier.padding(end = 16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.Check,
                                contentDescription = if (uiState.isSaving) "Запис..." else "Збережено",
                                tint = FollicularSageAccent,
                                modifier = Modifier.size(18.dp)
                            )
                            if (uiState.isSaving) {
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = "Запис...",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = FollicularSageAccent
                                )
                            }
                        }
                    }
                }
            )
        }
    ) { innerPadding ->
        val scrollState = rememberScrollState()
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .imePadding()
                .pointerInput(Unit) {
                    detectTapGestures(onTap = {
                        focusManager.clearFocus()
                        keyboardController?.hide()
                    })
                }
                .verticalScroll(scrollState)
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // ==========================================
            // Компактна смуга навігації за датами: [ ‹ ] 12 вересня, Сб [ › ]
            // ==========================================
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = SurfaceCard,
                border = androidx.compose.foundation.BorderStroke(1.dp, SurfaceCardBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    IconButton(
                        onClick = {
                            haptic.triggerClick()
                            focusManager.clearFocus()
                            keyboardController?.hide()
                            viewModel.flushPendingSave()
                            val prevDate = uiState.selectedDate.minusDays(1)
                            viewModel.loadDate(prevDate, uiState.pairId)
                        },
                        modifier = Modifier.size(38.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Попередній день",
                            tint = TextSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                    }

                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = SurfaceCardBorderSubtle,
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .clickable {
                                haptic.triggerClick()
                                focusManager.clearFocus()
                                keyboardController?.hide()
                                isCalendarSheetVisible = true
                            }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (uiState.selectedDate == LocalDate.now()) "Сьогодні • ${uiState.formattedDateTitle}"
                                else uiState.formattedDateTitle,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = TextPrimary
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "📅",
                                fontSize = 12.sp
                            )
                        }
                    }

                    val canGoForward = !uiState.selectedDate.plusDays(1).isAfter(LocalDate.now())
                    IconButton(
                        onClick = {
                            if (canGoForward) {
                                haptic.triggerClick()
                                focusManager.clearFocus()
                                keyboardController?.hide()
                                viewModel.flushPendingSave()
                                val nextDate = uiState.selectedDate.plusDays(1)
                                viewModel.loadDate(nextDate, uiState.pairId)
                            }
                        },
                        enabled = canGoForward,
                        modifier = Modifier.size(38.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                            contentDescription = "Наступний день",
                            tint = if (canGoForward) TextSecondary else TextMuted,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

        // ==========================================
        // Жорсткий бар'єр для майбутніх дат (Hard Barrier)
        // ==========================================
        if (uiState.isFutureDate || uiState.selectedDate.isAfter(LocalDate.now())) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = WarningAmber.copy(alpha = 0.15f),
                border = androidx.compose.foundation.BorderStroke(1.dp, WarningAmber.copy(alpha = 0.6f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.Warning,
                        contentDescription = null,
                        tint = WarningAmber,
                        modifier = Modifier.size(24.dp)
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Text(
                        text = "Не можна заповнювати лог на майбутні дати. Виберіть сьогоднішню або минулу дату для внесення симптомів.",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = TextPrimary
                    )
                }
            }
        }

        // ==========================================
        // Секція 1: Інтенсивність кровотечі
        // ==========================================
        BleedingSectionCard(
            bleedingIntensity = uiState.bleedingIntensity,
            onSelectIntensity = { viewModel.setBleedingIntensity(it) }
        )

        // ==========================================
        // Секція 2: Цервікальний слиз і виділення
        // ==========================================
        CervicalMucusSectionCard(
            cervicalMucus = uiState.cervicalMucus,
            onSelectMucus = { viewModel.setCervicalMucus(it) }
        )

        // ==========================================
        // Секція 3: Фізіологічні біомаркери (БТТ і Овуляція)
        // ==========================================
        BiomarkersSectionCard(
            bbtInputText = uiState.bbtInputText,
            isDisturbedTemp = uiState.isDisturbedTemp,
            ovulationTest = uiState.ovulationTest,
            onBbtInputChanged = { viewModel.onBbtInputChanged(it) },
            onAdjustBbt = { viewModel.adjustBbt(it) },
            onToggleDisturbedTemp = { viewModel.toggleDisturbedTemp(it) },
            onFlushPendingBbtSave = { viewModel.flushPendingSave() },
            onSetOvulationTest = { viewModel.setOvulationTest(it) }
        )

        // B4C-08 / B6-15: розумне ранкове нагадування про вимірювання БТТ.
        BbtReminderSettingsCard(
            enabled = uiState.bbtReminderEnabled,
            mode = uiState.bbtReminderMode,
            time = uiState.bbtReminderTime,
            onEnabledChange = { viewModel.setBbtReminderEnabled(it, context) },
            onModeChange = { viewModel.setBbtReminderMode(it, context) },
            onTimeChange = { viewModel.setBbtReminderTime(it, context) }
        )

        // ==========================================
        // Секція 4: Симптоми ПМС і самопочуття
        // ==========================================
        SymptomsSectionCard(
            selectedSymptoms = uiState.selectedSymptoms,
            customSymptoms = uiState.customSymptoms,
            onToggleSymptom = { viewModel.toggleSymptom(it) },
            onEditList = { currentManagingCategory = TagCategory.SYMPTOM }
        )

        // ==========================================
        // Секція 5: Фактори зсуву циклу
        // ==========================================
        ShiftFactorsSectionCard(
            selectedShiftFactors = uiState.selectedShiftFactors,
            customShiftFactors = uiState.customShiftFactors,
            onToggleShiftFactor = { viewModel.toggleShiftFactor(it) },
            onEditList = { currentManagingCategory = TagCategory.SHIFT_FACTOR }
        )

        // ==========================================
        // Секція 6: Інтимна близькість (Zero-Knowledge)
        // ==========================================
        IntimacySectionCard(
            intimacyType = uiState.intimacyType,
            selectedIntimacyTags = uiState.selectedIntimacyTags,
            onSelectIntimacyType = { viewModel.setIntimacyType(it) },
            onToggleIntimacyTag = { viewModel.toggleIntimacyTag(it) }
        )

        // ==========================================
        // Нижня кнопка: Завершити / Назад
        // ==========================================
        Button(
            onClick = {
                haptic.triggerClick()
                viewModel.flushPendingSave()
                onNavigateBack()
            },
            shape = RoundedCornerShape(16.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = MenstrualRed,
                contentColor = Color.White
            ),
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp)
        ) {
            Text(
                text = "Готово",
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold
            )
        }

        Spacer(modifier = Modifier.height(24.dp))
    }
}

    if (isCalendarSheetVisible) {
        ModalBottomSheet(
            onDismissRequest = { isCalendarSheetVisible = false },
            containerColor = SurfaceCard,
            dragHandle = { BottomSheetDefaults.DragHandle() }
        ) {
            MonthlyCalendarView(
                selectedDate = uiState.selectedDate,
                allDocs = uiState.allDocs,
                prediction = null,
                onDateSelected = { date ->
                    haptic.triggerClick()
                    focusManager.clearFocus()
                    keyboardController?.hide()
                    viewModel.flushPendingSave()
                    viewModel.loadDate(date, uiState.pairId)
                    isCalendarSheetVisible = false
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            )
        }
    }

    // --- ДІАЛОГ КЕРУВАННЯ КАСТОМНИМИ ТЕГАМИ ---
    currentManagingCategory?.let { category ->
        TagManagementDialog(
            category = category,
            customTags = if (category == TagCategory.SYMPTOM) uiState.customSymptoms else uiState.customShiftFactors,
            onAddTag = { text ->
                viewModel.addCustomTag(category, text)
            },
            onUpdateTag = { tag, newTitle ->
                viewModel.updateCustomTag(tag, newTitle)
            },
            onDeleteTag = { tag ->
                viewModel.removeCustomTag(tag)
            },
            onDismiss = { currentManagingCategory = null }
        )
    }
}

/**
 * Картка секції в палітрі Midnight Velvet Slate.
 */
@Composable
private fun LogSectionCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    iconTint: Color,
    content: @Composable () -> Unit
) {
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = SurfaceCard),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, SurfaceCardBorder, RoundedCornerShape(20.dp))
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = iconTint.copy(alpha = 0.15f),
                    modifier = Modifier.size(36.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = iconTint,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                }
            }
            Spacer(modifier = Modifier.height(16.dp))
            content()
        }
    }
}

/**
 * Діалог повного керування користувацькими тегами (додати / перейменувати / видалити).
 */
@Composable
private fun TagManagementDialog(
    category: TagCategory,
    customTags: List<UserCustomTagEntity>,
    onAddTag: (String) -> Unit,
    onUpdateTag: (UserCustomTagEntity, String) -> Unit,
    onDeleteTag: (UserCustomTagEntity) -> Unit,
    onDismiss: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    var newTagText by rememberSaveable { mutableStateOf("") }
    var tagToEdit by rememberSaveable(stateSaver = UserCustomTagEntitySaver) { mutableStateOf<UserCustomTagEntity?>(null) }
    var editTagText by rememberSaveable { mutableStateOf("") }

    val categoryTitle = if (category == TagCategory.SYMPTOM) "Керування симптомами" else "Керування факторами зсуву"
    val accentColor = if (category == TagCategory.SYMPTOM) FollicularSageAccent else AccentBlue
    val inputPlaceholder = if (category == TagCategory.SYMPTOM) "Новий симптом..." else "Новий фактор..."

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SurfaceCard,
        title = {
            Column {
                Text(
                    text = categoryTitle,
                    color = TextPrimary,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Додавання, перейменування та видалення своїх тегів",
                    color = TextSecondary,
                    fontSize = 12.sp
                )
            }
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Поле та кнопка додавання нового тегу
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = newTagText,
                        onValueChange = { newTagText = it },
                        placeholder = { Text(inputPlaceholder, color = TextMuted, fontSize = 13.sp) },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = accentColor,
                            unfocusedBorderColor = SurfaceCardBorder,
                            focusedTextColor = TextPrimary,
                            unfocusedTextColor = TextPrimary,
                            focusedContainerColor = SurfaceCardBorderSubtle,
                            unfocusedContainerColor = SurfaceCardBorderSubtle
                        ),
                        modifier = Modifier.weight(1f)
                    )

                    Button(
                        onClick = {
                            if (newTagText.isNotBlank()) {
                                haptic.triggerClick()
                                onAddTag(newTagText.trim())
                                newTagText = ""
                            }
                        },
                        enabled = newTagText.isNotBlank(),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = accentColor,
                            contentColor = Color.White,
                            disabledContainerColor = SurfaceCardBorderSubtle,
                            disabledContentColor = TextMuted
                        ),
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = "Додати",
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                HorizontalDivider(color = SurfaceCardBorder)

                // Список користувацьких тегів
                Text(
                    text = "Ваші додані теги (${customTags.size}):",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = TextPrimary
                )

                if (customTags.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "У вас поки немає своїх тегів.\nВи можете додати їх через поле вище.",
                            color = TextMuted,
                            fontSize = 12.sp,
                            textAlign = TextAlign.Center
                        )
                    }
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 240.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        customTags.forEach { tag ->
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = SurfaceCardBorderSubtle,
                                border = androidx.compose.foundation.BorderStroke(1.dp, SurfaceCardBorder),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = tag.title,
                                        color = TextPrimary,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Medium,
                                        modifier = Modifier.weight(1f)
                                    )

                                    // Кнопка редагування (перейменування)
                                    IconButton(
                                        onClick = {
                                            haptic.triggerClick()
                                            tagToEdit = tag
                                            editTagText = tag.title
                                        },
                                        modifier = Modifier.size(32.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Edit,
                                            contentDescription = "Змінити",
                                            tint = TextSecondary,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }

                                    // Кнопка видалення
                                    IconButton(
                                        onClick = {
                                            haptic.triggerClick()
                                            onDeleteTag(tag)
                                        },
                                        modifier = Modifier.size(32.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Delete,
                                            contentDescription = "Видалити",
                                            tint = MenstrualRedSoft,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onDismiss,
                colors = ButtonDefaults.buttonColors(
                    containerColor = SurfaceCardBorderSubtle,
                    contentColor = TextPrimary
                ),
                shape = RoundedCornerShape(12.dp)
            ) {
                Text("Готово")
            }
        }
    )

    // Вкладений діалог перейменування тегу
    if (tagToEdit != null) {
        AlertDialog(
            onDismissRequest = { tagToEdit = null },
            containerColor = SurfaceCard,
            title = {
                Text(
                    text = "Змінити назву",
                    color = TextPrimary,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                OutlinedTextField(
                    value = editTagText,
                    onValueChange = { editTagText = it },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = accentColor,
                        unfocusedBorderColor = SurfaceCardBorder,
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary,
                        focusedContainerColor = SurfaceCardBorderSubtle,
                        unfocusedContainerColor = SurfaceCardBorderSubtle
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val current = tagToEdit
                        if (current != null && editTagText.isNotBlank()) {
                            haptic.triggerClick()
                            onUpdateTag(current, editTagText.trim())
                            tagToEdit = null
                        }
                    },
                    enabled = editTagText.isNotBlank(),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = accentColor,
                        contentColor = Color.White
                    ),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text("Зберегти")
                }
            },
            dismissButton = {
                TextButton(onClick = { tagToEdit = null }) {
                    Text("Скасувати", color = TextSecondary)
                }
            }
        )
    }
}

// ==========================================
// Модульні декомпозовані секції (Task 3.3)
// ==========================================

@Composable
private fun BleedingSectionCard(
    bleedingIntensity: BleedingIntensity,
    onSelectIntensity: (BleedingIntensity) -> Unit
) {
    val haptic = LocalHapticFeedback.current
    LogSectionCard(
        title = "Інтенсивність кровотечі",
        subtitle = "Клінічне правило: мажучі виділення (spotting) не починають новий цикл",
        icon = Icons.Default.Bloodtype,
        iconTint = MenstrualRed
    ) {
        val row1 = listOf(
            BleedingIntensity.NONE to "Немає",
            BleedingIntensity.SPOTTING to "Мажучі",
            BleedingIntensity.LIGHT to "Скудні"
        )
        val row2 = listOf(
            BleedingIntensity.MEDIUM to "Помірні",
            BleedingIntensity.HEAVY to "Рясні"
        )

        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                row1.forEach { (option, label) ->
                    val isSelected = bleedingIntensity == option
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (isSelected) MenstrualRedBg else SurfaceCardBorderSubtle,
                        border = androidx.compose.foundation.BorderStroke(
                            width = if (isSelected) 1.5.dp else 1.dp,
                            color = if (isSelected) MenstrualRedBorder else SurfaceCardBorder
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable {
                                haptic.triggerClick()
                                onSelectIntensity(option)
                            }
                    ) {
                        Box(
                            modifier = Modifier.padding(vertical = 12.dp, horizontal = 4.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = label,
                                fontSize = 12.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                color = if (isSelected) MenstrualRedSoft else TextPrimary,
                                maxLines = 1,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                row2.forEach { (option, label) ->
                    val isSelected = bleedingIntensity == option
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (isSelected) MenstrualRedBg else SurfaceCardBorderSubtle,
                        border = androidx.compose.foundation.BorderStroke(
                            width = if (isSelected) 1.5.dp else 1.dp,
                            color = if (isSelected) MenstrualRedBorder else SurfaceCardBorder
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable {
                                haptic.triggerClick()
                                onSelectIntensity(option)
                            }
                    ) {
                        Box(
                            modifier = Modifier.padding(vertical = 12.dp, horizontal = 4.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = label,
                                fontSize = 12.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                color = if (isSelected) MenstrualRedSoft else TextPrimary,
                                maxLines = 1,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CervicalMucusSectionCard(
    cervicalMucus: CervicalMucusType?,
    onSelectMucus: (CervicalMucusType) -> Unit
) {
    val haptic = LocalHapticFeedback.current
    LogSectionCard(
        title = "Цервікальний слиз і виділення",
        subtitle = "Біомаркер активності естрогену та вікна максимальної фертильності",
        icon = Icons.Default.WaterDrop,
        iconTint = FollicularSageAccent
    ) {
        val options = listOf(
            CervicalMucusType.DRY to "Сухо",
            CervicalMucusType.STICKY to "Липкий",
            CervicalMucusType.CREAMY to "Кремовий",
            CervicalMucusType.EGG_WHITE to "Яєчний білок",
            CervicalMucusType.WATERY to "Водянистий"
        )
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            options.forEach { (option, label) ->
                val isSelected = cervicalMucus == option
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (isSelected) FollicularSageBg else SurfaceCardBorderSubtle,
                    border = androidx.compose.foundation.BorderStroke(
                        width = if (isSelected) 1.5.dp else 1.dp,
                        color = if (isSelected) FollicularSageBorder else SurfaceCardBorder
                    ),
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .clickable {
                            haptic.triggerClick()
                            onSelectMucus(option)
                        }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = label,
                            fontSize = 13.sp,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            color = if (isSelected) FollicularSageAccent else TextPrimary
                        )
                        if (isSelected) {
                            Spacer(modifier = Modifier.width(6.dp))
                            Icon(
                                imageVector = Icons.Default.Check,
                                contentDescription = null,
                                tint = FollicularSageAccent,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BiomarkersSectionCard(
    bbtInputText: String,
    isDisturbedTemp: Boolean,
    ovulationTest: OvulationTestResult,
    onBbtInputChanged: (String) -> Unit,
    onAdjustBbt: (Double) -> Unit,
    onToggleDisturbedTemp: (Boolean) -> Unit,
    onFlushPendingBbtSave: () -> Unit,
    onSetOvulationTest: (OvulationTestResult) -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current

    var tempText by rememberSaveable { mutableStateOf(bbtInputText) }

    LaunchedEffect(bbtInputText) {
        if (tempText.replace(',', '.') != bbtInputText.replace(',', '.')) {
            tempText = bbtInputText
        }
    }

    LogSectionCard(
        title = "Фізіологічні біомаркери",
        subtitle = "Базальна температура тіла та LH експрес-тест",
        icon = Icons.Default.Thermostat,
        iconTint = OvulationAmber
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text(
                text = "Базальна температура тіла (БТТ)",
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = TextPrimary
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = SurfaceCardBorderSubtle,
                    border = androidx.compose.foundation.BorderStroke(1.dp, SurfaceCardBorder),
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable {
                            haptic.triggerClick()
                            onAdjustBbt(-0.1)
                        }
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = "−",
                            fontSize = 24.sp,
                            fontWeight = FontWeight.Bold,
                            color = OvulationAmber
                        )
                    }
                }

                OutlinedTextField(
                    value = tempText,
                    onValueChange = { input ->
                        if (input.isEmpty() || input.matches(BBT_INPUT_REGEX)) {
                            tempText = input
                            val clean = input.replace(',', '.')
                            val parsed = clean.toDoubleOrNull()
                            if (input.isEmpty()) {
                                onBbtInputChanged("")
                            } else if (parsed != null && parsed in 35.0..42.0) {
                                onBbtInputChanged(clean)
                            }
                        }
                    },
                    placeholder = { Text("36.6", color = TextMuted) },
                    trailingIcon = { Text("°C", color = TextSecondary, fontWeight = FontWeight.Bold) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Decimal,
                        imeAction = ImeAction.Done
                    ),
                    keyboardActions = KeyboardActions(
                        onDone = {
                            focusManager.clearFocus()
                            keyboardController?.hide()
                            val clean = tempText.replace(',', '.')
                            val trimmed = clean.trimEnd('.')
                            val parsed = trimmed.toDoubleOrNull()
                            if (parsed != null && parsed in 35.0..42.0) {
                                onBbtInputChanged(trimmed)
                            }
                            onFlushPendingBbtSave()
                        }
                    ),
                    shape = RoundedCornerShape(12.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = OvulationAmber,
                        unfocusedBorderColor = SurfaceCardBorder,
                        focusedContainerColor = SurfaceCardBorderSubtle,
                        unfocusedContainerColor = SurfaceCardBorderSubtle,
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary
                    ),
                    modifier = Modifier.weight(1f)
                )

                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = SurfaceCardBorderSubtle,
                    border = androidx.compose.foundation.BorderStroke(1.dp, SurfaceCardBorder),
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable {
                            haptic.triggerClick()
                            onAdjustBbt(0.1)
                        }
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = "+",
                            fontSize = 24.sp,
                            fontWeight = FontWeight.Bold,
                            color = OvulationAmber
                        )
                    }
                }
            }

            Text(
                text = "💡 Вимірюється вранці одразу після пробудження до підйому з ліжка",
                fontSize = 11.sp,
                color = TextMuted
            )

            Surface(
                shape = RoundedCornerShape(12.dp),
                color = if (isDisturbedTemp) OvulationAmberBg else SurfaceCardBorderSubtle,
                border = androidx.compose.foundation.BorderStroke(
                    width = 1.dp,
                    color = if (isDisturbedTemp) OvulationAmberBorder else SurfaceCardBorder
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .clickable {
                        haptic.triggerClick()
                        onToggleDisturbedTemp(!isDisturbedTemp)
                    }
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "⚠️ Нетипові умови (нічна зміна / алкоголь / недосип / стрес)",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (isDisturbedTemp) OvulationAmber else TextPrimary
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "Значення БТТ буде збережено, але виключено алгоритмом Sensiplan з розрахунку овуляції та лінії прикриття",
                            fontSize = 11.sp,
                            color = if (isDisturbedTemp) OvulationAmber.copy(alpha = 0.85f) else TextSecondary
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Switch(
                        checked = isDisturbedTemp,
                        onCheckedChange = { checked ->
                            haptic.triggerClick()
                            onToggleDisturbedTemp(checked)
                        },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.White,
                            checkedTrackColor = OvulationAmber,
                            uncheckedThumbColor = TextMuted,
                            uncheckedTrackColor = SurfaceCardBorderSubtle
                        )
                    )
                }
            }

            Spacer(modifier = Modifier.height(4.dp))

            Text(
                text = "Експрес-тест на овуляцію (LH)",
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = TextPrimary
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OvulationTestResult.entries.forEach { option ->
                    val isSelected = ovulationTest == option
                    val isPositive = option == OvulationTestResult.POSITIVE && isSelected
                    val (iconSymbol, displayLabel) = when (option) {
                        OvulationTestResult.NONE -> "⚪" to "Не робила"
                        OvulationTestResult.NEGATIVE -> "➖" to "Негат. (-)"
                        OvulationTestResult.POSITIVE -> "➕" to "Позитив. (+)"
                    }

                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = when {
                            isPositive -> OvulationAmberBg
                            isSelected -> SurfaceCardBorder
                            else -> SurfaceCardBorderSubtle
                        },
                        border = androidx.compose.foundation.BorderStroke(
                            width = if (isSelected) 1.5.dp else 1.dp,
                            color = when {
                                isPositive -> OvulationAmberBorder
                                isSelected -> TextPrimary
                                else -> SurfaceCardBorder
                            }
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable {
                                haptic.triggerClick()
                                onSetOvulationTest(option)
                            }
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Text(
                                text = iconSymbol,
                                fontSize = 14.sp
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = displayLabel,
                                fontSize = 10.5.sp,
                                lineHeight = 13.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                color = when {
                                    isPositive -> OvulationAmberAccent
                                    isSelected -> TextPrimary
                                    else -> TextSecondary
                                },
                                textAlign = TextAlign.Center,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SymptomsSectionCard(
    selectedSymptoms: Set<String>,
    customSymptoms: List<UserCustomTagEntity>,
    onToggleSymptom: (String) -> Unit,
    onEditList: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    LogSectionCard(
        title = "Симптоми ПМС і самопочуття",
        subtitle = "Фіксація фізичних і психоемоційних проявів",
        icon = Icons.Default.Favorite,
        iconTint = MenstrualRedSoft
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                TextButton(
                    onClick = {
                        haptic.triggerClick()
                        onEditList()
                    },
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = "✏️ Редагувати список",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = FollicularSageAccent
                    )
                }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                DetailedLogViewModel.DEFAULT_SYMPTOMS.forEach { symptom ->
                    val isSelected = selectedSymptoms.contains(symptom)
                    FilterChip(
                        selected = isSelected,
                        onClick = {
                            haptic.triggerClick()
                            onToggleSymptom(symptom)
                        },
                        modifier = Modifier.wrapContentHeight(),
                        label = {
                            Text(
                                text = symptom,
                                fontSize = 12.sp,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                lineHeight = 15.sp
                            )
                        },
                        leadingIcon = if (isSelected) {
                            { Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(14.dp)) }
                        } else null,
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = SurfaceCardBorderSubtle,
                            labelColor = TextSecondary,
                            selectedContainerColor = MenstrualRedBg,
                            selectedLabelColor = MenstrualRedSoft
                        ),
                        border = FilterChipDefaults.filterChipBorder(
                            enabled = true,
                            selected = isSelected,
                            borderColor = SurfaceCardBorder,
                            selectedBorderColor = MenstrualRedBorder
                        ),
                        shape = RoundedCornerShape(12.dp)
                    )
                }

                for (tagEntity in customSymptoms) {
                    val isSelected = selectedSymptoms.contains(tagEntity.title)
                    FilterChip(
                        selected = isSelected,
                        onClick = {
                            haptic.triggerClick()
                            onToggleSymptom(tagEntity.title)
                        },
                        modifier = Modifier.wrapContentHeight(),
                        label = {
                            Text(
                                text = tagEntity.title,
                                fontSize = 12.sp,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                lineHeight = 15.sp
                            )
                        },
                        leadingIcon = if (isSelected) {
                            { Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(14.dp)) }
                        } else null,
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = SurfaceCardBorderSubtle,
                            labelColor = TextSecondary,
                            selectedContainerColor = MenstrualRedBg,
                            selectedLabelColor = MenstrualRedSoft
                        ),
                        border = FilterChipDefaults.filterChipBorder(
                            enabled = true,
                            selected = isSelected,
                            borderColor = SurfaceCardBorder,
                            selectedBorderColor = MenstrualRedBorder
                        ),
                        shape = RoundedCornerShape(12.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun ShiftFactorsSectionCard(
    selectedShiftFactors: Set<String>,
    customShiftFactors: List<UserCustomTagEntity>,
    onToggleShiftFactor: (String) -> Unit,
    onEditList: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    LogSectionCard(
        title = "Фактори зсуву циклу",
        subtitle = "Зовнішні події та тригери, що впливають на фазу овуляції",
        icon = Icons.Default.NightsStay,
        iconTint = AccentBlue
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                TextButton(
                    onClick = {
                        haptic.triggerClick()
                        onEditList()
                    },
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = "✏️ Редагувати список",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = AccentBlue
                    )
                }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                DetailedLogViewModel.DEFAULT_SHIFT_FACTORS.forEach { factor ->
                    val isSelected = selectedShiftFactors.contains(factor)
                    FilterChip(
                        selected = isSelected,
                        onClick = {
                            haptic.triggerClick()
                            onToggleShiftFactor(factor)
                        },
                        modifier = Modifier.wrapContentHeight(),
                        label = {
                            Text(
                                text = factor,
                                fontSize = 12.sp,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                lineHeight = 15.sp
                            )
                        },
                        leadingIcon = if (isSelected) {
                            { Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(14.dp)) }
                        } else null,
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = SurfaceCardBorderSubtle,
                            labelColor = TextSecondary,
                            selectedContainerColor = AccentBlueDark,
                            selectedLabelColor = AccentBlue
                        ),
                        border = FilterChipDefaults.filterChipBorder(
                            enabled = true,
                            selected = isSelected,
                            borderColor = SurfaceCardBorder,
                            selectedBorderColor = AccentBlueBorder
                        ),
                        shape = RoundedCornerShape(12.dp)
                    )
                }

                for (tagEntity in customShiftFactors) {
                    val isSelected = selectedShiftFactors.contains(tagEntity.title)
                    FilterChip(
                        selected = isSelected,
                        onClick = {
                            haptic.triggerClick()
                            onToggleShiftFactor(tagEntity.title)
                        },
                        modifier = Modifier.wrapContentHeight(),
                        label = {
                            Text(
                                text = tagEntity.title,
                                fontSize = 12.sp,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                lineHeight = 15.sp
                            )
                        },
                        leadingIcon = if (isSelected) {
                            { Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(14.dp)) }
                        } else null,
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = SurfaceCardBorderSubtle,
                            labelColor = TextSecondary,
                            selectedContainerColor = AccentBlueDark,
                            selectedLabelColor = AccentBlue
                        ),
                        border = FilterChipDefaults.filterChipBorder(
                            enabled = true,
                            selected = isSelected,
                            borderColor = SurfaceCardBorder,
                            selectedBorderColor = AccentBlueBorder
                        ),
                        shape = RoundedCornerShape(12.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun IntimacySectionCard(
    intimacyType: IntimacyType,
    selectedIntimacyTags: Set<String>,
    onSelectIntimacyType: (IntimacyType) -> Unit,
    onToggleIntimacyTag: (String) -> Unit
) {
    val haptic = LocalHapticFeedback.current
    LogSectionCard(
        title = "Інтимна близькість",
        subtitle = "Захищеність контакту, лібідо та відчуття",
        icon = Icons.Default.Lock,
        iconTint = FloHeartPink
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            // Стриманий ZK бейдж конфіденційності
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = AccentBlueDark,
                border = androidx.compose.foundation.BorderStroke(1.dp, AccentBlueBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.Lock,
                        contentDescription = null,
                        tint = AccentBlue,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "🔒 Конфіденційно • Не передається партнеру",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = AccentBlue
                    )
                }
            }

            Text(
                text = "Тип контакту:",
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = TextPrimary
            )

            // Сітка 2x2 у строгому клінічному порядку без обрізання тексту:
            // [Не було] [Захищений]
            // [Незахищений] [Соло / Мастурбація]
            val row1 = listOf(
                IntimacyType.NONE to "Не було",
                IntimacyType.PROTECTED to "Захищений"
            )
            val row2 = listOf(
                IntimacyType.UNPROTECTED to "Незахищений",
                IntimacyType.MASTURBATION to "Соло / Мастурбація"
            )

            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf(row1, row2).forEach { rowItems ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        rowItems.forEach { (option, label) ->
                            val isSelected = intimacyType == option
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = if (isSelected) MenstrualRedBg else SurfaceCardBorderSubtle,
                                border = androidx.compose.foundation.BorderStroke(
                                    width = if (isSelected) 1.5.dp else 1.dp,
                                    color = if (isSelected) FloHeartPink else SurfaceCardBorder
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable {
                                        haptic.triggerClick()
                                        onSelectIntimacyType(option)
                                    }
                            ) {
                                Box(
                                    modifier = Modifier.padding(vertical = 12.dp, horizontal = 4.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = label,
                                        fontSize = 12.5.sp,
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                        color = if (isSelected) FloHeartPink else TextPrimary,
                                        maxLines = 1,
                                        textAlign = TextAlign.Center
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (intimacyType != IntimacyType.NONE) {
                Text(
                    text = "Відчуття та контекст (множинний вибір):",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = TextPrimary
                )

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    DetailedLogViewModel.INTIMACY_DETAILS.forEach { tag ->
                        val isSelected = selectedIntimacyTags.contains(tag)
                        FilterChip(
                            selected = isSelected,
                            onClick = {
                                haptic.triggerClick()
                                onToggleIntimacyTag(tag)
                            },
                            label = { Text(tag, fontSize = 12.sp) },
                            leadingIcon = if (isSelected) {
                                { Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(14.dp)) }
                            } else null,
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = SurfaceCardBorderSubtle,
                                labelColor = TextSecondary,
                                selectedContainerColor = MenstrualRedBg,
                                selectedLabelColor = FloHeartPink
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = isSelected,
                                borderColor = SurfaceCardBorder,
                                selectedBorderColor = FloHeartPink
                            ),
                            shape = RoundedCornerShape(12.dp)
                        )
                    }
                }
            }
        }
    }
}
