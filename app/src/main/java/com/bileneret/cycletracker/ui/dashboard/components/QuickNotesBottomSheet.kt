package com.bileneret.cycletracker.ui.dashboard.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.LocalCafe
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Medication
import androidx.compose.material.icons.filled.Opacity
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.toRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bileneret.cycletracker.ui.VerticalEnergyBatteryIcon
import com.bileneret.cycletracker.ui.dashboard.state.QuickNotesState
import com.bileneret.cycletracker.ui.splitStickerAndTitle
import com.bileneret.cycletracker.ui.theme.FloCoffeeBrown
import com.bileneret.cycletracker.ui.theme.FloDivider
import com.bileneret.cycletracker.ui.theme.FloPeriodRed
import com.bileneret.cycletracker.ui.theme.FloPeriodRedSoft
import com.bileneret.cycletracker.ui.theme.FloPillGreen
import com.bileneret.cycletracker.ui.theme.FloSurface
import com.bileneret.cycletracker.ui.theme.FloSurfaceHigh
import com.bileneret.cycletracker.ui.theme.FloSurfaceVariant
import com.bileneret.cycletracker.ui.theme.FloWaterBlue
import com.bileneret.cycletracker.ui.theme.SurfaceCard
import com.bileneret.cycletracker.ui.theme.SurfaceCardBorder
import com.bileneret.cycletracker.ui.theme.TextPrimary
import com.bileneret.cycletracker.ui.theme.TextSecondary
import com.bileneret.cycletracker.ui.theme.triggerClick

const val MAX_NOTE_LENGTH = 500

fun sanitizePrivateNote(input: String): String {
    return if (input.length <= MAX_NOTE_LENGTH) input else input.take(MAX_NOTE_LENGTH)
}

fun formatPrivateNoteCounter(length: Int): String {
    val safeLength = length.coerceIn(0, MAX_NOTE_LENGTH)
    return "$safeLength/$MAX_NOTE_LENGTH • 🔒 Zero-Knowledge"
}

/**
 * Створює інтерцептор вкладеного скролу для ModalBottomSheet:
 * перехоплює залишкову дельту та швидкість свайпу вгору (y < 0),
 * запобігаючи конфлікту анімації та паразитному смиканню (джитер) шторки.
 */
fun createBottomSheetScrollInterceptor(): NestedScrollConnection =
    object : NestedScrollConnection {
        override fun onPostScroll(
            consumed: Offset,
            available: Offset,
            source: NestedScrollSource
        ): Offset {
            return if (available.y < 0f) Offset(0f, available.y) else Offset.Zero
        }

        override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
            return if (available.y < 0f) available else Velocity.Zero
        }
    }

/**
 * Модальна шторка «Швидкі нотатки» (Dashboard 2.0):
 * - Блок вибору настрою (6 емодзі: ч/б у спокійному стані, кольорові з обводкою при виборі)
 * - Блок рівня енергії (5 іконок: блискавка, 3 вертикальні батарейки, хрестик)
 * - Лічильники води, кави, ліків і їжі зі свайпом (LazyRow) у класичному дизайні
 * - Симптоми: попередньо задані + створення, редагування та видалення кастомних
 * - Особиста нотатка: обмеження 500 символів із Zero-Knowledge гарантією
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QuickNotesBottomSheet(
    state: QuickNotesState,
    onDismiss: () -> Unit,
    onIncrementWater: () -> Unit,
    onDecrementWater: () -> Unit,
    onIncrementCoffee: () -> Unit,
    onDecrementCoffee: () -> Unit,
    onSelectMood: (Int) -> Unit,
    onSelectEnergy: (String) -> Unit,
    onToggleSymptom: (String) -> Unit,
    onAddPill: (String) -> Unit = {},
    onDecrementPills: () -> Unit = {},
    onAddFood: (String) -> Unit = {},
    onDecrementFood: () -> Unit = {},
    onAddCustomSymptom: (String) -> Unit = {},
    onEditCustomSymptom: (String, String) -> Unit = { _, _ -> },
    onDeleteCustomSymptom: (String) -> Unit = {},
    savedMedications: List<String> = listOf("Ібупрофен", "Но-шпа", "Парацетамол", "Кетонал", "Вітаміни", "Спазмалгон"),
    initialNote: String = "",
    onNoteChange: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current

    var privateNote by rememberSaveable { mutableStateOf(initialNote) }

    // C5: при зміні дня / повторному відкритті шторки показуємо актуальну нотатку,
    // а не текст, збережений у локальному стані з минулої дати.
    LaunchedEffect(initialNote) {
        if (privateNote != initialNote) {
            privateNote = initialNote
        }
    }

    var showAddSymptomDialog by rememberSaveable { mutableStateOf(false) }
    var editingCustomSymptom by rememberSaveable { mutableStateOf<String?>(null) }
    var showPillDialog by rememberSaveable { mutableStateOf(false) }
    var showFoodDialog by rememberSaveable { mutableStateOf(false) }

    if (showAddSymptomDialog) {
        AddCustomItemDialog(
            title = "Додати симптом",
            onDismiss = { showAddSymptomDialog = false },
            onSave = { symptom ->
                onAddCustomSymptom(symptom)
                showAddSymptomDialog = false
            }
        )
    }

    editingCustomSymptom?.let { symptomToEdit ->
        EditCustomSymptomDialog(
            symptom = symptomToEdit,
            onDismiss = { editingCustomSymptom = null },
            onSave = { newTitle ->
                onEditCustomSymptom(symptomToEdit, newTitle)
                editingCustomSymptom = null
            },
            onDelete = {
                onDeleteCustomSymptom(symptomToEdit)
                editingCustomSymptom = null
            }
        )
    }

    if (showPillDialog) {
        AddPillDialog(
            savedMedications = savedMedications,
            onDismiss = { showPillDialog = false },
            onSelectPill = { pillName ->
                onAddPill(pillName)
                showPillDialog = false
            }
        )
    }

    if (showFoodDialog) {
        AddFoodDialog(
            onDismiss = { showFoodDialog = false },
            onSaveFood = { foodType ->
                onAddFood(foodType)
                showFoodDialog = false
            }
        )
    }

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    // Запобігає смиканню / розгойдуванню шторки при швидкому свайпі вгору:
    // поглинає надлишкову дельту та швидкість свайпу вгору, не передаючи їх у ModalBottomSheet
    val nestedScrollConnection = remember { createBottomSheetScrollInterceptor() }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        containerColor = SurfaceCard,
        dragHandle = { BottomSheetDefaults.DragHandle(color = SurfaceCardBorder) },
        modifier = modifier
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .nestedScroll(nestedScrollConnection)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .imePadding()
                    .verticalScroll(rememberScrollState())
                    .padding(vertical = 8.dp)
                    .padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp)
            ) {
            // Заголовок
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "Швидкі нотатки",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary
                    )
                    Text(
                        text = "Настрій, заряд сил і лічильники",
                        fontSize = 12.sp,
                        color = TextSecondary
                    )
                }

                IconButton(
                    onClick = {
                        haptic.triggerClick()
                        onDismiss()
                    },
                    modifier = Modifier.size(40.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Закрити",
                        tint = TextSecondary,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }

            // 1. Настрій: ряд із 6 емодзі
            MoodEmojiRow(
                currentMood = state.moodIndex,
                onMoodSelected = { index ->
                    haptic.triggerClick()
                    onSelectMood(index)
                }
            )

            // 2. Рівень енергії: 5 іконок
            EnergyLevelRow(
                currentEnergy = state.energyKey,
                onEnergySelected = { key ->
                    haptic.triggerClick()
                    onSelectEnergy(key)
                }
            )

            // 3. Лічильники за день (Вода, Кава, Таблетки, Їжа) зі свайпом
            CountersSection(
                isPeriodActive = state.isPeriodActive,
                waterCount = state.waterCount,
                coffeeCount = state.coffeeCount,
                pillsCount = state.pillsCount,
                foodCount = state.foodCount,
                lastWaterTime = state.lastWaterTime,
                lastCoffeeTime = state.lastCoffeeTime,
                lastPillTime = state.lastPillTime,
                lastPillName = state.lastPillName,
                lastFoodTime = state.lastFoodTime,
                lastFoodType = state.lastFoodType,
                onIncrementWater = {
                    haptic.triggerClick()
                    onIncrementWater()
                },
                onDecrementWater = {
                    haptic.triggerClick()
                    onDecrementWater()
                },
                onIncrementCoffee = {
                    haptic.triggerClick()
                    onIncrementCoffee()
                },
                onDecrementCoffee = {
                    haptic.triggerClick()
                    onDecrementCoffee()
                },
                onOpenPillDialog = {
                    haptic.triggerClick()
                    showPillDialog = true
                },
                onDecrementPills = {
                    haptic.triggerClick()
                    onDecrementPills()
                },
                onOpenFoodDialog = {
                    haptic.triggerClick()
                    showFoodDialog = true
                },
                onDecrementFood = {
                    haptic.triggerClick()
                    onDecrementFood()
                }
            )

            // 4. Симптоми дня (множинний вибір + додавання/редагування)
            SymptomsSection(
                selectedSymptoms = state.selectedSymptoms,
                customSymptoms = state.customSymptoms,
                onToggleSymptom = { symptom ->
                    haptic.triggerClick()
                    onToggleSymptom(symptom)
                },
                onOpenAddDialog = {
                    haptic.triggerClick()
                    showAddSymptomDialog = true
                },
                onCustomSymptomLongClick = { customSymptom ->
                    haptic.triggerClick()
                    editingCustomSymptom = customSymptom
                }
            )

            // 5. Особиста нотатка (приватно): ліміт 500 символів і Zero-Knowledge
            Column(modifier = Modifier.padding(horizontal = 20.dp)) {
                OutlinedTextField(
                    value = privateNote,
                    onValueChange = { input ->
                        if (input.length <= 500) {
                            privateNote = input
                            onNoteChange(input)
                        }
                    },
                    label = { Text("Особиста нотатка (приватно)") },
                    placeholder = { Text("Лише для тебе • не передається партнеру") },
                    supportingText = {
                        Text("${privateNote.length}/500 • 🔒 Zero-Knowledge")
                    },
                    trailingIcon = {
                        Icon(
                            imageVector = Icons.Default.Lock,
                            contentDescription = "Приватно"
                        )
                    },
                    maxLines = 6,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = FloPeriodRedSoft,
                        unfocusedBorderColor = FloDivider,
                        focusedContainerColor = FloSurfaceVariant,
                        unfocusedContainerColor = FloSurfaceVariant,
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}
}

/**
 * 1. Настрій:
 * - Усі смайли спочатку сірі (ч/б)
 * - При натисканні смайл набуває кольору, обводка загоряється відповідним кольором і масштаб 1.22x
 */
@Composable
fun MoodEmojiRow(
    currentMood: Int,
    onMoodSelected: (Int) -> Unit
) {
    val emojis = listOf("😊", "🙂", "😐", "😔", "😣", "😫")
    val borderColors = listOf(
        Color(0xFFAB47BC), // 0: Фіолетовий
        Color(0xFF29B6F6), // 1: Блакитний
        Color(0xFF66BB6A), // 2: Зелений
        Color(0xFFFFA726), // 3: Помаранчевий
        Color(0xFFEF5350), // 4: Червоний
        Color(0xFF424242)  // 5: Темний
    )

    val grayscalePaint = remember {
        android.graphics.Paint().apply {
            val matrix = android.graphics.ColorMatrix().apply { setSaturation(0f) }
            colorFilter = android.graphics.ColorMatrixColorFilter(matrix)
            alpha = (0.45f * 255).toInt()
        }
    }

    Column(modifier = Modifier.padding(horizontal = 20.dp)) {
        Text(
            text = "Настрій",
            color = TextSecondary,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold
        )
        Spacer(modifier = Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            emojis.forEachIndexed { index, emoji ->
                val isSelected = index == currentMood
                val scale by animateFloatAsState(if (isSelected) 1.22f else 1f, label = "emojiScale")
                val activeBorderColor = borderColors.getOrElse(index) { FloPeriodRedSoft }

                Box(
                    modifier = Modifier
                        .size(46.dp)
                        .scale(scale)
                        .clip(CircleShape)
                        .background(if (isSelected) activeBorderColor.copy(alpha = 0.16f) else FloSurface)
                        .border(
                            width = if (isSelected) 2.5.dp else 1.dp,
                            color = if (isSelected) activeBorderColor else FloDivider.copy(alpha = 0.5f),
                            shape = CircleShape
                        )
                        .clickable { onMoodSelected(index) },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = emoji,
                        fontSize = 20.sp,
                        modifier = Modifier.drawWithContent {
                            if (isSelected) {
                                drawContent()
                            } else {
                                drawIntoCanvas { canvas ->
                                    canvas.nativeCanvas.saveLayer(0f, 0f, size.width, size.height, grayscalePaint)
                                    drawContent()
                                    canvas.nativeCanvas.restore()
                                }
                            }
                        }
                    )
                }
            }
        }
    }
}

private enum class EnergyIconType {
    BOLT, BATTERY_FULL, BATTERY_HALF, BATTERY_EMPTY, CROSS
}

private data class EnergyItem(
    val key: String,
    val label: String,
    val color: Color,
    val iconType: EnergyIconType
)

/**
 * 2. Рівень енергії:
 * 1) Блискавка
 * 2) Повна батарея
 * 3) Половина батареї
 * 4) Майже порожня батарея
 * 5) Червоний хрестик
 */
@Composable
fun EnergyLevelRow(
    currentEnergy: String,
    onEnergySelected: (String) -> Unit
) {
    val items = listOf(
        EnergyItem("LIGHTNING", "Блискавка", Color(0xFFFFD54F), EnergyIconType.BOLT),
        EnergyItem("FULL", "Повна батарея", Color(0xFF66BB6A), EnergyIconType.BATTERY_FULL),
        EnergyItem("HALF", "Половина батареї", Color(0xFF42A5F5), EnergyIconType.BATTERY_HALF),
        EnergyItem("EMPTY", "Майже порожня батарея", Color(0xFFFFA726), EnergyIconType.BATTERY_EMPTY),
        EnergyItem("CROSSED", "Червоний хрестик", Color(0xFFEF5350), EnergyIconType.CROSS)
    )

    Column(modifier = Modifier.padding(horizontal = 20.dp)) {
        Text(
            text = "Рівень енергії",
            color = TextSecondary,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold
        )
        Spacer(modifier = Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items.forEach { item ->
                val isSelected = currentEnergy == item.key
                val iconTint = if (isSelected) item.color else TextSecondary.copy(alpha = 0.4f)
                val borderColor = if (isSelected) item.color else FloDivider.copy(alpha = 0.5f)
                val bgColor = if (isSelected) item.color.copy(alpha = 0.14f) else FloSurface

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(46.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(bgColor)
                        .border(
                            width = if (isSelected) 2.dp else 1.dp,
                            color = borderColor,
                            shape = RoundedCornerShape(12.dp)
                        )
                        .clickable { onEnergySelected(item.key) },
                    contentAlignment = Alignment.Center
                ) {
                    when (item.iconType) {
                        EnergyIconType.BOLT -> Icon(
                            imageVector = Icons.Default.Bolt,
                            contentDescription = item.label,
                            tint = iconTint,
                            modifier = Modifier.size(22.dp)
                        )
                        EnergyIconType.BATTERY_FULL -> VerticalEnergyBatteryIcon(
                            fillFraction = 1.0f,
                            tint = iconTint,
                            modifier = Modifier.size(16.dp, 22.dp)
                        )
                        EnergyIconType.BATTERY_HALF -> VerticalEnergyBatteryIcon(
                            fillFraction = 0.5f,
                            tint = iconTint,
                            modifier = Modifier.size(16.dp, 22.dp)
                        )
                        EnergyIconType.BATTERY_EMPTY -> VerticalEnergyBatteryIcon(
                            fillFraction = 0.2f,
                            tint = iconTint,
                            modifier = Modifier.size(16.dp, 22.dp)
                        )
                        EnergyIconType.CROSS -> Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = item.label,
                            tint = iconTint,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }
        }
    }
}

private fun formatRussianCount(count: Int, one: String, few: String, many: String): String {
    val rem10 = count % 10
    val rem100 = count % 100
    val unit = when {
        rem100 in 11..14 -> many
        rem10 == 1 -> one
        rem10 in 2..4 -> few
        else -> many
    }
    return "$count $unit"
}

/**
 * 3. Лічильники за день із горизонтальним свайпом (LazyRow):
 * Вода - Кава - Ліки - Їжа
 */
@Composable
fun CountersSection(
    isPeriodActive: Boolean = false,
    waterCount: Int,
    coffeeCount: Int,
    pillsCount: Int,
    foodCount: Int = 0,
    lastWaterTime: String = "",
    lastCoffeeTime: String = "",
    lastPillTime: String = "",
    lastPillName: String = "",
    lastFoodTime: String = "",
    lastFoodType: String = "",
    onIncrementWater: () -> Unit,
    onDecrementWater: () -> Unit,
    onIncrementCoffee: () -> Unit,
    onDecrementCoffee: () -> Unit,
    onOpenPillDialog: () -> Unit,
    onDecrementPills: () -> Unit,
    onOpenFoodDialog: () -> Unit = {},
    onDecrementFood: () -> Unit = {}
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = "Лічильники за день",
            color = TextSecondary,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 20.dp)
        )
        Spacer(modifier = Modifier.height(10.dp))

        LazyRow(
            contentPadding = PaddingValues(horizontal = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item(key = "cnt_water") {
                CounterBlock(
                    title = "Вода",
                    value = formatRussianCount(waterCount, "склянка", "склянки", "склянок"),
                    icon = Icons.Default.Opacity,
                    iconColor = FloWaterBlue,
                    lastTimeText = lastWaterTime,
                    onMinus = onDecrementWater,
                    onPlus = onIncrementWater,
                    modifier = Modifier.width(116.dp)
                )
            }

            item(key = "cnt_coffee") {
                CounterBlock(
                    title = "Кава",
                    value = formatRussianCount(coffeeCount, "чашка", "чашки", "чашок"),
                    icon = Icons.Default.LocalCafe,
                    iconColor = FloCoffeeBrown,
                    lastTimeText = lastCoffeeTime,
                    onMinus = onDecrementCoffee,
                    onPlus = onIncrementCoffee,
                    modifier = Modifier.width(116.dp)
                )
            }

            item(key = "cnt_pills") {
                CounterBlock(
                    title = "Ліки",
                    value = "$pillsCount табл.",
                    icon = Icons.Default.Medication,
                    iconColor = FloPillGreen,
                    lastTimeText = lastPillTime,
                    subInfoText = lastPillName,
                    onSubInfoClick = onOpenPillDialog,
                    onMinus = onDecrementPills,
                    onPlus = onOpenPillDialog,
                    modifier = Modifier.width(116.dp)
                )
            }

            item(key = "cnt_food") {
                CounterBlock(
                    title = "Їжа",
                    value = formatRussianCount(foodCount, "прийом", "прийоми", "прийомів"),
                    icon = Icons.Default.Restaurant,
                    iconColor = Color(0xFFFFB74D),
                    lastTimeText = lastFoodTime,
                    subInfoText = lastFoodType,
                    onSubInfoClick = onOpenFoodDialog,
                    onMinus = onDecrementFood,
                    onPlus = onOpenFoodDialog,
                    modifier = Modifier.width(116.dp)
                )
            }
        }
    }
}

@Composable
fun CounterBlock(
    title: String,
    value: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    iconColor: Color,
    lastTimeText: String = "",
    subInfoText: String = "",
    onSubInfoClick: (() -> Unit)? = null,
    onMinus: () -> Unit,
    onPlus: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = FloSurface,
        modifier = modifier.border(1.dp, FloDivider, RoundedCornerShape(14.dp))
    ) {
        Column(
            modifier = Modifier
                .fillMaxHeight()
                .padding(horizontal = 4.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(imageVector = icon, contentDescription = title, tint = iconColor, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.height(2.dp))
                Text(text = title, fontSize = 11.sp, color = TextSecondary)
                Text(text = value, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = TextPrimary, maxLines = 1)
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(FloSurfaceVariant)
                            .clickable(onClick = onMinus),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Default.Remove, contentDescription = "Мінус", tint = TextSecondary, modifier = Modifier.size(16.dp))
                    }

                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(iconColor)
                            .clickable(onClick = onPlus),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Default.Add, contentDescription = "Плюс", tint = Color.White, modifier = Modifier.size(16.dp))
                    }
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = if (lastTimeText.isNotBlank()) "Ост.: $lastTimeText" else " ",
                    fontSize = 9.sp,
                    color = TextSecondary,
                    textAlign = TextAlign.Center,
                    maxLines = 1
                )
                Text(
                    text = if (subInfoText.isNotBlank()) subInfoText else " ",
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Medium,
                    color = if (onSubInfoClick != null && subInfoText.isNotBlank()) iconColor else TextPrimary,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    modifier = if (onSubInfoClick != null && subInfoText.isNotBlank()) Modifier.clickable { onSubInfoClick() } else Modifier
                )
            }
        }
    }
}

/**
 * 4. Симптоми: множинний вибір і кастомний елемент (+) з можливістю редагування/видалення
 */
@Composable
fun SymptomsSection(
    selectedSymptoms: List<String>,
    customSymptoms: List<String>,
    onToggleSymptom: (String) -> Unit,
    onOpenAddDialog: () -> Unit,
    onCustomSymptomLongClick: (String) -> Unit = {}
) {
    val defaultSymptoms = listOf(
        "Все добре" to "👍",
        "Тягне низ" to "⚡",
        "Мігрень" to "🤕",
        "Нудота" to "🤢",
        "Гуде спина/ноги" to "🦵"
    )

    Column {
        Text(
            text = "Симптоми",
            color = TextSecondary,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 20.dp)
        )
        Spacer(modifier = Modifier.height(8.dp))
        LazyRow(
            contentPadding = PaddingValues(horizontal = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            items(defaultSymptoms, key = { "def_symp_${it.first}" }) { (name, icon) ->
                val isSelected = selectedSymptoms.contains(name)
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = if (isSelected) FloSurfaceHigh else FloSurface,
                    modifier = Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .border(
                            width = if (isSelected) 1.5.dp else 1.dp,
                            color = if (isSelected) FloPeriodRedSoft else FloDivider,
                            shape = RoundedCornerShape(14.dp)
                        )
                        .clickable { onToggleSymptom(name) }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(text = icon, fontSize = 16.sp)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = name,
                            fontSize = 13.sp,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                            color = if (isSelected) TextPrimary else TextSecondary
                        )
                    }
                }
            }

            items(customSymptoms, key = { "custom_symp_$it" }) { customItem ->
                val isSelected = selectedSymptoms.contains(customItem)
                val (icon, title) = splitStickerAndTitle(customItem)
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = if (isSelected) FloSurfaceHigh else FloSurface,
                    modifier = Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .border(
                            width = if (isSelected) 1.5.dp else 1.dp,
                            color = if (isSelected) FloPeriodRedSoft else FloDivider,
                            shape = RoundedCornerShape(14.dp)
                        )
                        .combinedClickable(
                            onClick = { onToggleSymptom(customItem) },
                            onLongClick = { onCustomSymptomLongClick(customItem) }
                        )
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (icon.isNotBlank()) {
                            Text(text = icon, fontSize = 16.sp)
                            Spacer(modifier = Modifier.width(8.dp))
                        }
                        Text(
                            text = if (title.isNotBlank()) title else customItem,
                            fontSize = 13.sp,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                            color = if (isSelected) TextPrimary else TextSecondary
                        )
                    }
                }
            }

            item(key = "add_symptom_btn") {
                Surface(
                    shape = CircleShape,
                    color = FloSurfaceVariant,
                    modifier = Modifier
                        .size(42.dp)
                        .clip(CircleShape)
                        .border(1.dp, FloDivider, CircleShape)
                        .clickable { onOpenAddDialog() }
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = "Додати симптом",
                            tint = TextSecondary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }
    }
}

/**
 * Діалог створення нового симптому
 */
@Composable
fun AddCustomItemDialog(
    title: String = "Додати симптом",
    onDismiss: () -> Unit,
    onSave: (String) -> Unit
) {
    val haptic = LocalHapticFeedback.current
    var selectedSticker by rememberSaveable { mutableStateOf("✅") }
    var itemText by rememberSaveable { mutableStateOf("") }
    var showEmojiPicker by rememberSaveable { mutableStateOf(false) }

    if (showEmojiPicker) {
        DeviceEmojiPickerDialog(
            currentEmoji = selectedSticker,
            onDismiss = { showEmojiPicker = false },
            onEmojiSelected = { emoji ->
                selectedSticker = emoji
                showEmojiPicker = false
            }
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = FloSurface,
        title = {
            Text(
                text = title,
                fontWeight = FontWeight.Bold,
                color = TextPrimary,
                fontSize = 18.sp
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = FloSurfaceVariant,
                        border = BorderStroke(1.5.dp, FloPeriodRedSoft),
                        modifier = Modifier
                            .size(54.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .clickable {
                                haptic.triggerClick()
                                showEmojiPicker = true
                            }
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(text = selectedSticker, fontSize = 26.sp)
                        }
                    }

                    OutlinedTextField(
                        value = itemText,
                        onValueChange = { itemText = it },
                        placeholder = {
                            Text(
                                text = "Стікер і назва",
                                fontSize = 12.sp,
                                color = TextSecondary.copy(alpha = 0.5f)
                            )
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = FloPeriodRedSoft,
                            unfocusedBorderColor = FloDivider,
                            focusedContainerColor = FloSurfaceVariant,
                            unfocusedContainerColor = FloSurfaceVariant,
                            focusedTextColor = TextPrimary,
                            unfocusedTextColor = TextPrimary
                        ),
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    haptic.triggerClick()
                    val titleTrimmed = itemText.trim()
                    if (titleTrimmed.isNotBlank()) {
                        val result = "$selectedSticker $titleTrimmed"
                        onSave(result)
                    }
                },
                enabled = itemText.trim().isNotBlank(),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = FloPeriodRed,
                    contentColor = Color.White
                )
            ) {
                Text("Зберегти", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Скасувати", color = TextSecondary)
            }
        }
    )
}

/**
 * Діалог редагування або видалення кастомного симптому
 */
@Composable
fun EditCustomSymptomDialog(
    symptom: String,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
    onDelete: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val (initialSticker, initialTitle) = remember(symptom) { splitStickerAndTitle(symptom) }
    var selectedSticker by rememberSaveable { mutableStateOf(if (initialSticker.isNotBlank()) initialSticker else "✅") }
    var itemText by rememberSaveable { mutableStateOf(if (initialTitle.isNotBlank()) initialTitle else symptom) }
    var showEmojiPicker by rememberSaveable { mutableStateOf(false) }

    if (showEmojiPicker) {
        DeviceEmojiPickerDialog(
            currentEmoji = selectedSticker,
            onDismiss = { showEmojiPicker = false },
            onEmojiSelected = { emoji ->
                selectedSticker = emoji
                showEmojiPicker = false
            }
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = FloSurface,
        title = {
            Text(
                text = "Симптом",
                fontWeight = FontWeight.Bold,
                color = TextPrimary,
                fontSize = 18.sp
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = FloSurfaceVariant,
                        border = BorderStroke(1.5.dp, FloPeriodRedSoft),
                        modifier = Modifier
                            .size(54.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .clickable {
                                haptic.triggerClick()
                                showEmojiPicker = true
                            }
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(text = selectedSticker, fontSize = 26.sp)
                        }
                    }

                    OutlinedTextField(
                        value = itemText,
                        onValueChange = { itemText = it },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = FloPeriodRedSoft,
                            unfocusedBorderColor = FloDivider,
                            focusedContainerColor = FloSurfaceVariant,
                            unfocusedContainerColor = FloSurfaceVariant,
                            focusedTextColor = TextPrimary,
                            unfocusedTextColor = TextPrimary
                        ),
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(
                    onClick = {
                        haptic.triggerClick()
                        onDelete()
                    }
                ) {
                    Icon(Icons.Default.Delete, contentDescription = "Видалити", tint = FloPeriodRedSoft, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Видалити", color = FloPeriodRedSoft)
                }

                Button(
                    onClick = {
                        haptic.triggerClick()
                        val titleTrimmed = itemText.trim()
                        if (titleTrimmed.isNotBlank()) {
                            onSave("$selectedSticker $titleTrimmed")
                        }
                    },
                    enabled = itemText.trim().isNotBlank(),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = FloPeriodRed,
                        contentColor = Color.White
                    )
                ) {
                    Text("Зберегти", fontWeight = FontWeight.Bold)
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Скасувати", color = TextSecondary)
            }
        }
    )
}

/**
 * Вікно вибору стікера із системної клавіатури телефона
 */
@Composable
fun DeviceEmojiPickerDialog(
    currentEmoji: String,
    onDismiss: () -> Unit,
    onEmojiSelected: (String) -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val focusRequester = remember { FocusRequester() }
    var customInput by rememberSaveable { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = FloSurface,
        title = {
            Text(
                text = "Стікер з клавіатури",
                fontWeight = FontWeight.Bold,
                fontSize = 18.sp,
                color = TextPrimary
            )
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text(
                    text = "Виберіть будь-який стікер або емодзі на клавіатурі телефона ⌨️",
                    fontSize = 13.sp,
                    color = TextSecondary,
                    textAlign = TextAlign.Center
                )

                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = FloSurfaceVariant,
                    border = BorderStroke(2.dp, FloPeriodRedSoft),
                    modifier = Modifier.size(72.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = if (customInput.isNotBlank()) customInput.trim() else currentEmoji,
                            fontSize = 36.sp
                        )
                    }
                }

                OutlinedTextField(
                    value = customInput,
                    onValueChange = { input ->
                        customInput = input
                        if (input.trim().isNotBlank()) {
                            haptic.triggerClick()
                            onEmojiSelected(input.trim())
                        }
                    },
                    placeholder = {
                        Text(
                            text = "Натисніть для введення смайлика",
                            fontSize = 12.sp,
                            color = TextSecondary.copy(alpha = 0.5f),
                            textAlign = TextAlign.Center
                        )
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = FloPeriodRedSoft,
                        unfocusedBorderColor = FloDivider,
                        focusedContainerColor = FloSurfaceVariant,
                        unfocusedContainerColor = FloSurfaceVariant,
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(focusRequester)
                )

                LaunchedEffect(Unit) {
                    focusRequester.requestFocus()
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    haptic.triggerClick()
                    if (customInput.trim().isNotBlank()) {
                        onEmojiSelected(customInput.trim())
                    } else {
                        onDismiss()
                    }
                },
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = FloPeriodRed,
                    contentColor = Color.White
                )
            ) {
                Text("Вибрати", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Скасувати", color = TextSecondary)
            }
        }
    )
}

/**
 * Діалог додавання таблетки
 */
@Composable
fun AddPillDialog(
    savedMedications: List<String>,
    onDismiss: () -> Unit,
    onSelectPill: (String) -> Unit
) {
    val haptic = LocalHapticFeedback.current
    var customPill by rememberSaveable { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = FloSurface,
        title = {
            Text(
                text = "Додати ліки",
                fontWeight = FontWeight.Bold,
                fontSize = 18.sp,
                color = TextPrimary
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Виберіть зі збережених або введіть своє:",
                    fontSize = 12.sp,
                    color = TextSecondary
                )

                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(savedMedications) { med ->
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = FloSurfaceVariant,
                            border = BorderStroke(1.dp, FloDivider),
                            modifier = Modifier.clickable {
                                haptic.triggerClick()
                                onSelectPill(med)
                            }
                        ) {
                            Text(
                                text = med,
                                fontSize = 12.sp,
                                color = TextPrimary,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = customPill,
                    onValueChange = { customPill = it },
                    placeholder = { Text("Назва ліків", fontSize = 12.sp, color = TextSecondary.copy(alpha = 0.5f)) },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = FloPillGreen,
                        unfocusedBorderColor = FloDivider,
                        focusedContainerColor = FloSurfaceVariant,
                        unfocusedContainerColor = FloSurfaceVariant,
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    haptic.triggerClick()
                    val trimmed = customPill.trim()
                    if (trimmed.isNotBlank()) {
                        onSelectPill(trimmed)
                    }
                },
                enabled = customPill.trim().isNotBlank(),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = FloPillGreen,
                    contentColor = Color.White
                )
            ) {
                Text("Додати", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Скасувати", color = TextSecondary)
            }
        }
    )
}

/**
 * Діалог додавання прийому їжі
 */
@Composable
fun AddFoodDialog(
    onDismiss: () -> Unit,
    onSaveFood: (String) -> Unit
) {
    val haptic = LocalHapticFeedback.current
    var foodType by rememberSaveable { mutableStateOf("") }
    val defaultTypes = listOf("Сніданок", "Обід", "Вечеря", "Перекус")

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = FloSurface,
        title = {
            Text(
                text = "Прийом їжі",
                fontWeight = FontWeight.Bold,
                fontSize = 18.sp,
                color = TextPrimary
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    defaultTypes.forEach { type ->
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (foodType == type) Color(0xFFFFB74D).copy(alpha = 0.2f) else FloSurfaceVariant,
                            border = BorderStroke(1.dp, if (foodType == type) Color(0xFFFFB74D) else FloDivider),
                            modifier = Modifier
                                .weight(1f)
                                .clickable {
                                    haptic.triggerClick()
                                    foodType = type
                                }
                        ) {
                            Text(
                                text = type,
                                fontSize = 11.sp,
                                textAlign = TextAlign.Center,
                                color = TextPrimary,
                                modifier = Modifier.padding(vertical = 8.dp)
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = foodType,
                    onValueChange = { foodType = it },
                    placeholder = { Text("Або введіть своє (наприклад: Салат)", fontSize = 12.sp, color = TextSecondary.copy(alpha = 0.5f)) },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = Color(0xFFFFB74D),
                        unfocusedBorderColor = FloDivider,
                        focusedContainerColor = FloSurfaceVariant,
                        unfocusedContainerColor = FloSurfaceVariant,
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    haptic.triggerClick()
                    val trimmed = foodType.trim()
                    if (trimmed.isNotBlank()) {
                        onSaveFood(trimmed)
                    }
                },
                enabled = foodType.trim().isNotBlank(),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color(0xFFFFB74D),
                    contentColor = Color.Black
                )
            ) {
                Text("Записати", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Скасувати", color = TextSecondary)
            }
        }
    )
}
