package com.bileneret.cycletracker.ui

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.filled.AddAPhoto
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.bileneret.cycletracker.R
import com.bileneret.cycletracker.data.UserRole
import com.bileneret.cycletracker.viewmodel.AuthViewModel
import com.bileneret.cycletracker.viewmodel.PairingUiState
import com.bileneret.cycletracker.viewmodel.PairingViewModel
import java.time.Instant
import java.time.LocalDate
import java.time.Period
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

private val UserRoleSaver = Saver<UserRole?, String>(
    save = { it?.name ?: "" },
    restore = { if (it.isEmpty()) null else runCatching { UserRole.valueOf(it) }.getOrNull() }
)

/** 3B-09/3B-10: допустимий віковий діапазон профілю. */
internal const val MIN_PROFILE_AGE_YEARS = 10
internal const val MAX_PROFILE_AGE_YEARS = 120

/**
 * 3B-09: дата народження зберігається в моделі як ISO `YYYY-MM-DD`, а показується
 * локалізовано `ДД.ММ.РРРР`. Парсер приймає обидва формати (сумісність зі старими профілями).
 */
internal fun parseBirthDate(raw: String): LocalDate? {
    val trimmed = raw.trim()
    if (trimmed.isBlank()) return null
    return runCatching { LocalDate.parse(trimmed) }.getOrNull()
        ?: runCatching {
            LocalDate.parse(trimmed, DateTimeFormatter.ofPattern("dd.MM.yyyy"))
        }.getOrNull()
}

/** Відображення дати народження в полі введення (навіть якщо в моделі ISO). */
internal fun formatBirthDateForDisplay(raw: String): String =
    parseBirthDate(raw)?.format(DateTimeFormatter.ofPattern("dd.MM.yyyy")) ?: raw

/** 3B-10: вік завжди обчислюється з дати народження, а не вводиться незалежно. */
internal fun calculateAgeFromBirthDate(birthDate: LocalDate, today: LocalDate = LocalDate.now()): Int =
    Period.between(birthDate, today).years

/**
 * Екран первинного налаштування (онбордингу).
 * Відцентрований по вертикалі та горизонталі.
 *
 * Особливості:
 * - Кнопка "Назад" для плавного повернення між кроками.
 * - Меню виходу та повного видалення акаунта без проходження онбордингу.
 * - Для дівчини відображається лише 2 кроки: "1 Роль" -> "2 Профіль", після чого одразу перехід у Дашборд.
 * - Для партнера відображається 3 кроки: "1 Роль" -> "2 Профіль" -> "3 Зв'язок".
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OnboardingScreen(
    currentUid: String,
    currentEmail: String,
    authViewModel: AuthViewModel,
    pairingViewModel: PairingViewModel,
    initialStep: Int = 1,
    initialRole: UserRole? = null,
    initialFirstName: String = "",
    initialLastName: String = "",
    initialAgeText: String = "",
    initialBirthDateText: String = "",
    initialAvatarUriString: String = "",
    onOnboardingFinished: () -> Unit
) {
    val context = LocalContext.current
    val pairingState by pairingViewModel.uiState.collectAsStateWithLifecycle()

    var currentStep by rememberSaveable { mutableIntStateOf(initialStep) }
    var selectedRole by rememberSaveable(stateSaver = UserRoleSaver) { mutableStateOf<UserRole?>(initialRole) }

    // Поля профілю
    var firstName by rememberSaveable { mutableStateOf(initialFirstName) }
    var lastName by rememberSaveable { mutableStateOf(initialLastName) }
    var ageText by rememberSaveable { mutableStateOf(initialAgeText) }
    var birthDateText by rememberSaveable { mutableStateOf(initialBirthDateText) }
    var avatarUriString by rememberSaveable { mutableStateOf(initialAvatarUriString) }

    // Поле введення коду для партнера
    var guyInputCode by rememberSaveable { mutableStateOf("") }

    // Стани діалогів
    var showDatePicker by rememberSaveable { mutableStateOf(false) }
    var showMenu by rememberSaveable { mutableStateOf(false) }
    var showDeleteAccountDialog by rememberSaveable { mutableStateOf(false) }

    // Вік для валідації кроку «Зв'язок»: пріоритет у дати народження (3B-10).
    val profileAge = parseBirthDate(birthDateText)?.let { calculateAgeFromBirthDate(it) }
        ?: (ageText.toIntOrNull() ?: 0)

    // 3B-16: системна «Назад» повертає на попередній крок онбордингу,
    // а не закриває застосунок.
    BackHandler(enabled = currentStep > 1) {
        pairingViewModel.resetState()
        currentStep--
    }

    // 3B-09: календар не дає вибрати майбутню або занадто «молоду» дату,
    // початкова дата прив'язана до вже збереженого профілю.
    // C2: нижня межа — мінус MAX_PROFILE_AGE_YEARS, інакше дати народження до 1970
    // (від'ємний epoch millis) були недоступні.
    val maxSelectableDateMillis = remember {
        LocalDate.now().minusYears(MIN_PROFILE_AGE_YEARS.toLong())
            .atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
    }
    val minSelectableDateMillis = remember {
        LocalDate.now().minusYears(MAX_PROFILE_AGE_YEARS.toLong())
            .atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
    }
    val datePickerState = rememberDatePickerState(
        initialSelectedDateMillis = parseBirthDate(initialBirthDateText)
            ?.atStartOfDay(ZoneOffset.UTC)?.toInstant()?.toEpochMilli()
            ?: LocalDate.now().minusYears(20).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
        selectableDates = object : SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long): Boolean =
                utcTimeMillis in minSelectableDateMillis..maxSelectableDateMillis

            override fun isSelectableYear(year: Int): Boolean =
                year in (LocalDate.now().year - MAX_PROFILE_AGE_YEARS)..
                    (LocalDate.now().year - MIN_PROFILE_AGE_YEARS)
        }
    )

    // Скидаємо стан ViewModel при вході на екран, щоб старі стани не впливали на навігацію
    LaunchedEffect(Unit) {
        pairingViewModel.resetState()
    }

    // Фотопікер
    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) {
            // 3B-05: беремо persistable read-grant, інакше аватар відвалиться після
            // перезавантаження пристрою. Photo Picker може не підтримати grant — не падаємо.
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            avatarUriString = uri.toString()
        }
    }

    // Обробка успішного завершення ролі GIRL або зв'язування ролі GUY
    LaunchedEffect(pairingState) {
        when (pairingState) {
            is PairingUiState.CodeGenerated -> {
                if (selectedRole == UserRole.GIRL) {
                    // 3B-18: гасимо стан, інакше при повторному відкритті діалогу
                    // акаунта прилетить stale-подія.
                    pairingViewModel.resetState()
                    // Дівчина одразу переходить на Дашборд
                    onOnboardingFinished()
                }
            }
            is PairingUiState.Connected -> {
                Toast.makeText(context, "Партнерів успішно зв'язано!", Toast.LENGTH_SHORT).show()
                pairingViewModel.resetState()
                onOnboardingFinished()
            }
            else -> {}
        }
    }

    // Діалог календаря
    if (showDatePicker) {
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        datePickerState.selectedDateMillis?.let { millis ->
                            // 3B-09: DatePicker віддає UTC-північ. Перерахунок через
                            // системну зону зсував дату на день західніше UTC.
                            val selectedDate = Instant.ofEpochMilli(millis)
                                .atZone(ZoneOffset.UTC)
                                .toLocalDate()
                            // У модель зберігаємо ISO (YYYY-MM-DD), в UI показуємо ДД.ММ.РРРР.
                            birthDateText = selectedDate.toString()
                            // 3B-10: вік синхронізований з датою народження.
                            val calculatedAge = calculateAgeFromBirthDate(selectedDate)
                            if (calculatedAge > 0) {
                                ageText = calculatedAge.toString()
                            }
                        }
                        showDatePicker = false
                    }
                ) {
                    Text("OK", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) {
                    Text(stringResource(R.string.btn_cancel))
                }
            }
        ) {
            DatePicker(state = datePickerState)
        }
    }

    // Діалог підтвердження видалення акаунта
    if (showDeleteAccountDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteAccountDialog = false },
            title = { Text(stringResource(R.string.delete_account_confirm_title), fontWeight = FontWeight.Bold) },
            text = { Text(stringResource(R.string.delete_account_confirm_desc)) },
            confirmButton = {
                Button(
                    onClick = {
                        showDeleteAccountDialog = false
                        authViewModel.deleteCurrentAccount { result ->
                            if (result.isSuccess) {
                                Toast.makeText(context, "Акаунт успішно видалено", Toast.LENGTH_SHORT).show()
                            } else {
                                Toast.makeText(context, result.exceptionOrNull()?.localizedMessage ?: "Помилка видалення", Toast.LENGTH_LONG).show()
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text(stringResource(R.string.btn_delete), color = Color.White)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteAccountDialog = false }) {
                    Text(stringResource(R.string.btn_cancel))
                }
            }
        )
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            // 1. Верхня панель: Кнопка "Назад", індикатори кроків і меню виходу
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(horizontal = 12.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                // Кнопка "Назад".
                // C2: при повторному спарюванні GUY після unlink профіль порожній (age = 0,
                // firstName порожній), а initialStep = 3. Без «Назад» користувач назавжди
                // замкнений на кроці «Зв'язок» і не може заповнити вік.
                if (currentStep > initialStep ||
                    (currentStep == 3 && (firstName.isBlank() || profileAge <= 0))
                ) {
                    IconButton(onClick = {
                        pairingViewModel.resetState()
                        currentStep--
                    }) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.btn_back),
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }
                } else {
                    Spacer(modifier = Modifier.size(48.dp))
                }

                // Індикатори кроків (для дівчини — 2 кроки, для партнера — 3 кроки)
                Row(
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    StepIndicatorItem(step = 1, currentStep = currentStep, label = "Роль")
                    Spacer(modifier = Modifier.width(14.dp))
                    StepIndicatorItem(step = 2, currentStep = currentStep, label = "Профіль")

                    // Крок "3 Зв'язок" показується ЛИШЕ якщо обрано роль GUY
                    if (selectedRole == UserRole.GUY) {
                        Spacer(modifier = Modifier.width(14.dp))
                        StepIndicatorItem(step = 3, currentStep = currentStep, label = "Зв'язок")
                    }
                }

                // Меню виходу / видалення акаунта
                Box {
                    IconButton(onClick = { showMenu = true }) {
                        Icon(
                            imageVector = Icons.Default.MoreVert,
                            contentDescription = "Опції",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    DropdownMenu(
                        expanded = showMenu,
                        onDismissRequest = { showMenu = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.btn_sign_out_short)) },
                            onClick = {
                                showMenu = false
                                authViewModel.signOut()
                            },
                            leadingIcon = {
                                Icon(Icons.AutoMirrored.Filled.ExitToApp, contentDescription = null)
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.btn_delete_account), color = MaterialTheme.colorScheme.error) },
                            onClick = {
                                showMenu = false
                                showDeleteAccountDialog = true
                            },
                            leadingIcon = {
                                Icon(Icons.Default.DeleteForever, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                            }
                        )
                    }
                }
            }

            // 2. Центральний контент екрана
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 24.dp)
                    .statusBarsPadding()
                    .padding(top = 70.dp, bottom = 24.dp)
                    .imePadding(),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    // Банер помилки за наявності
                    AnimatedVisibility(visible = pairingState is PairingUiState.Error) {
                        val errorMsg = (pairingState as? PairingUiState.Error)?.message.orEmpty()
                        Card(
                            shape = RoundedCornerShape(14.dp),
                            colors = CardDefaults.cardColors(containerColor = Color(0xFF3E1F1F)),
                            modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Default.Warning, contentDescription = null, tint = Color(0xFFEF5350))
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(text = errorMsg, color = Color(0xFFFFCDD2), fontSize = 13.sp)
                            }
                        }
                    }

                    AnimatedContent(targetState = currentStep, label = "OnboardingSteps") { step ->
                        when (step) {
                            1 -> RoleSelectionStep(
                                selectedRole = selectedRole,
                                onRoleSelected = {
                                    selectedRole = it
                                    pairingViewModel.resetState()
                                },
                                onNext = {
                                    if (selectedRole != null) {
                                        currentStep = 2
                                    }
                                }
                            )

                            2 -> ProfileDetailsStep(
                                role = selectedRole ?: UserRole.GIRL,
                                firstName = firstName,
                                onFirstNameChange = { firstName = it },
                                lastName = lastName,
                                onLastNameChange = { lastName = it },
                                ageText = ageText,
                                onAgeChange = { ageText = it },
                                birthDateText = birthDateText,
                                onOpenCalendar = { showDatePicker = true },
                                avatarUri = avatarUriString,
                                onPickPhoto = {
                                    photoPickerLauncher.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                    )
                                },
                                isLoading = pairingState is PairingUiState.Loading,
                                onNext = {
                                    val age = parseBirthDate(birthDateText)
                                        ?.let { calculateAgeFromBirthDate(it) }
                                        ?: (ageText.toIntOrNull() ?: 0)
                                    if ((selectedRole ?: UserRole.GIRL) == UserRole.GIRL) {
                                        pairingViewModel.completeGirlProfile(
                                            uid = currentUid,
                                            email = currentEmail,
                                            firstName = firstName,
                                            lastName = lastName,
                                            age = age,
                                            birthDate = birthDateText.ifBlank { null },
                                            avatarUri = avatarUriString
                                        )
                                    } else {
                                        currentStep = 3
                                    }
                                }
                            )

                            3 -> {
                                GuyPairingInputStep(
                                    code = guyInputCode,
                                    onCodeChange = {
                                        val cleaned = it.trim().replace(" ", "")
                                        if (cleaned.length <= 6) guyInputCode = cleaned
                                    },
                                    isLoading = pairingState is PairingUiState.Loading,
                                    onConnect = {
                                        val age = parseBirthDate(birthDateText)
                                            ?.let { calculateAgeFromBirthDate(it) }
                                            ?: (ageText.toIntOrNull() ?: 0)
                                        pairingViewModel.verifyAndConnectGuy(
                                            guyUid = currentUid,
                                            guyEmail = currentEmail,
                                            firstName = firstName,
                                            lastName = lastName,
                                            age = age,
                                            birthDate = birthDateText.ifBlank { null },
                                            avatarUri = avatarUriString,
                                            inviteCode = guyInputCode
                                        )
                                    }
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
 * Крок 1: Вибір ролі.
 */
@Composable
private fun RoleSelectionStep(
    selectedRole: UserRole?,
    onRoleSelected: (UserRole) -> Unit,
    onNext: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = stringResource(R.string.role_selection_title),
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onBackground
        )

        Spacer(modifier = Modifier.height(6.dp))

        Text(
            text = stringResource(R.string.role_selection_subtitle),
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Spacer(modifier = Modifier.height(28.dp))

        // Я дівчина
        RoleCard(
            title = stringResource(R.string.role_girl_title),
            description = stringResource(R.string.role_girl_desc),
            isSelected = selectedRole == UserRole.GIRL,
            accentColor = Color(0xFFE91E63),
            onClick = { onRoleSelected(UserRole.GIRL) }
        )

        Spacer(modifier = Modifier.height(16.dp))

        // Я партнер
        RoleCard(
            title = stringResource(R.string.role_guy_title),
            description = stringResource(R.string.role_guy_desc),
            isSelected = selectedRole == UserRole.GUY,
            accentColor = Color(0xFF42A5F5),
            onClick = { onRoleSelected(UserRole.GUY) }
        )

        Spacer(modifier = Modifier.height(24.dp))

        // Попередження
        Card(
            shape = RoundedCornerShape(14.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = stringResource(R.string.role_warning),
                style = MaterialTheme.typography.bodySmall,
                color = Color(0xFFFFB74D),
                modifier = Modifier.padding(16.dp),
                textAlign = TextAlign.Center
            )
        }

        Spacer(modifier = Modifier.height(28.dp))

        Button(
            onClick = onNext,
            enabled = selectedRole != null,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth().height(52.dp)
        ) {
            Text(text = stringResource(R.string.btn_continue), fontSize = 16.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun RoleCard(
    title: String,
    description: String,
    isSelected: Boolean,
    accentColor: Color,
    onClick: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isSelected) accentColor.copy(alpha = 0.15f) else MaterialTheme.colorScheme.surface
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .border(
                width = if (isSelected) 2.dp else 1.dp,
                color = if (isSelected) accentColor else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
                shape = RoundedCornerShape(20.dp)
            )
            .clickable(onClick = onClick)
    ) {
        Column(modifier = Modifier.padding(20.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (isSelected) {
                    Box(
                        modifier = Modifier
                            .size(26.dp)
                            .clip(CircleShape)
                            .background(accentColor),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Default.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                    }
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = description,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/**
 * Крок 2: Введення даних профілю.
 */
@Composable
private fun ProfileDetailsStep(
    role: UserRole,
    firstName: String,
    onFirstNameChange: (String) -> Unit,
    lastName: String,
    onLastNameChange: (String) -> Unit,
    ageText: String,
    onAgeChange: (String) -> Unit,
    birthDateText: String,
    onOpenCalendar: () -> Unit,
    avatarUri: String,
    onPickPhoto: () -> Unit,
    isLoading: Boolean,
    onNext: () -> Unit
) {
    // 3B-10: вік обчислюється з дати народження, якщо вона вибрана; інакше — з поля.
    val birthDate = parseBirthDate(birthDateText)
    val calculatedAge = birthDate?.let { calculateAgeFromBirthDate(it) }
    val typedAge = ageText.toIntOrNull()
    val effectiveAge = calculatedAge ?: typedAge ?: 0
    val isAgeValid = effectiveAge in MIN_PROFILE_AGE_YEARS..MAX_PROFILE_AGE_YEARS
    val isFormValid = firstName.isNotBlank() && isAgeValid

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = stringResource(R.string.profile_info_title),
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground
        )

        Spacer(modifier = Modifier.height(18.dp))

        // Аватар
        Box(
            modifier = Modifier
                .size(96.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .border(2.dp, MaterialTheme.colorScheme.primary, CircleShape)
                .clickable(onClick = onPickPhoto),
            contentAlignment = Alignment.Center
        ) {
            if (avatarUri.isNotBlank()) {
                AsyncImage(
                    model = avatarUri,
                    contentDescription = "Avatar",
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop
                )
            } else {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        imageVector = Icons.Default.AddAPhoto,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(30.dp)
                    )
                    Text(
                        text = stringResource(R.string.change_avatar),
                        fontSize = 10.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(20.dp))

        // Ім'я (обов'язково)
        OutlinedTextField(
            value = firstName,
            onValueChange = onFirstNameChange,
            label = { Text(stringResource(R.string.first_name_label)) },
            leadingIcon = { Icon(Icons.Default.Person, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(modifier = Modifier.height(12.dp))

        // Прізвище (необов'язково)
        OutlinedTextField(
            value = lastName,
            onValueChange = onLastNameChange,
            label = { Text(stringResource(R.string.last_name_label)) },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(modifier = Modifier.height(12.dp))

        // Вік (обов'язково)
        OutlinedTextField(
            value = ageText,
            onValueChange = { if (it.all { char -> char.isDigit() } && it.length <= 3) onAgeChange(it) },
            label = { Text(stringResource(R.string.age_label)) },
            placeholder = { Text("Наприклад: 22") },
            isError = !isAgeValid && (ageText.isNotBlank() || birthDate != null),
            supportingText = {
                if (!isAgeValid && (ageText.isNotBlank() || birthDate != null)) {
                    Text(
                        text = "Вік має бути від $MIN_PROFILE_AGE_YEARS до $MAX_PROFILE_AGE_YEARS років",
                        fontSize = 11.sp
                    )
                }
            },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(modifier = Modifier.height(12.dp))

        // Дата народження (строгий формат День.Місяць.Рік через Календар)
        Box(modifier = Modifier.fillMaxWidth()) {
            OutlinedTextField(
                value = formatBirthDateForDisplay(birthDateText),
                onValueChange = {},
                readOnly = true,
                label = { Text(stringResource(R.string.birth_date_label)) },
                placeholder = { Text("Виберіть у календарі (ДД.ММ.РРРР)") },
                trailingIcon = {
                    IconButton(onClick = onOpenCalendar) {
                        Icon(
                            imageVector = Icons.Default.CalendarToday,
                            contentDescription = "Вибрати дату в календарі",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            )
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .clip(RoundedCornerShape(14.dp))
                    .clickable(onClick = onOpenCalendar)
            )
        }

        Spacer(modifier = Modifier.height(26.dp))

        Button(
            onClick = onNext,
            enabled = isFormValid && !isLoading,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth().height(52.dp)
        ) {
            if (isLoading) {
                CircularProgressIndicator(color = Color.White, modifier = Modifier.size(24.dp))
            } else {
                Text(text = stringResource(R.string.btn_continue), fontSize = 16.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

/**
 * Крок 3: Введення 6-значного коду (лише для ролі GUY).
 */
@Composable
private fun GuyPairingInputStep(
    code: String,
    onCodeChange: (String) -> Unit,
    isLoading: Boolean,
    onConnect: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(68.dp)
                .clip(CircleShape)
                .background(Color(0xFF42A5F5).copy(alpha = 0.2f)),
            contentAlignment = Alignment.Center
        ) {
            Text(text = "🔗", fontSize = 34.sp)
        }

        Spacer(modifier = Modifier.height(16.dp))

        Text(
            text = stringResource(R.string.guy_code_title),
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onBackground
        )

        Spacer(modifier = Modifier.height(6.dp))

        Text(
            text = stringResource(R.string.guy_code_subtitle),
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Spacer(modifier = Modifier.height(28.dp))

        OutlinedTextField(
            value = code,
            onValueChange = onCodeChange,
            label = { Text(stringResource(R.string.invite_code_label)) },
            singleLine = true,
            shape = RoundedCornerShape(16.dp),
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.None,
                keyboardType = KeyboardType.Ascii
            ),
            textStyle = androidx.compose.ui.text.TextStyle(
                fontFamily = FontFamily.Monospace,
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 6.sp,
                textAlign = TextAlign.Center
            ),
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(modifier = Modifier.height(28.dp))

        Button(
            onClick = onConnect,
            enabled = code.length == 6 && !isLoading,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth().height(52.dp)
        ) {
            if (isLoading) {
                CircularProgressIndicator(color = Color.White, modifier = Modifier.size(24.dp))
            } else {
                Text(text = stringResource(R.string.btn_connect), fontSize = 16.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun StepIndicatorItem(
    step: Int,
    currentStep: Int,
    label: String
) {
    val isActive = currentStep >= step
    val isCurrent = currentStep == step

    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(28.dp)
                .clip(CircleShape)
                .background(
                    if (isCurrent) MaterialTheme.colorScheme.primary
                    else if (isActive) MaterialTheme.colorScheme.primaryContainer
                    else MaterialTheme.colorScheme.surfaceVariant
                ),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = step.toString(),
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = if (isCurrent) Color.White else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = label,
            fontSize = 13.sp,
            fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal,
            color = if (isActive) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
