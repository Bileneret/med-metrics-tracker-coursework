package com.bileneret.cycletracker.ui

import android.app.Application
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import com.bileneret.cycletracker.R
import com.bileneret.cycletracker.data.DailyDocument
import com.bileneret.cycletracker.data.FirebaseRepository
import com.bileneret.cycletracker.data.SettingsManager
import com.bileneret.cycletracker.data.UserAccount
import com.bileneret.cycletracker.data.UserRole
import com.bileneret.cycletracker.ui.theme.BorderSubtle
import com.bileneret.cycletracker.ui.theme.FollicularSage
import com.bileneret.cycletracker.ui.theme.MenstrualRed
import com.bileneret.cycletracker.ui.theme.PcosMuted
import com.bileneret.cycletracker.ui.theme.SurfaceCard
import com.bileneret.cycletracker.ui.theme.SurfaceSubtle
import com.bileneret.cycletracker.ui.theme.TextPrimary
import com.bileneret.cycletracker.ui.theme.TextSecondary
import com.bileneret.cycletracker.viewmodel.AccountDeletionState
import com.bileneret.cycletracker.viewmodel.AccountViewModel
import com.bileneret.cycletracker.viewmodel.PairingUiState
import com.bileneret.cycletracker.viewmodel.PairingViewModel

/**
 * Діалог керування акаунтом:
 * - Клікабельний аватар (фотопікер)
 * - Олівець біля імені: редагування імені та прізвища (вік/дата народження
 *   задаються в онбордингу — 3B-23)
 * - Статус спарювання в парі та інвайт-код
 * - Біометрія (відбиток пальця / Face ID / PIN)
 * - Режим СПКЯ
 * - Розрив зв'язку з партнером
 *
 * Google Health Connect видалено (рішення власника, п. 3.6): інтеграція не підтримується.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AccountManagementDialog(
    userAccount: UserAccount?,
    partnerAccount: UserAccount? = null,
    pairingViewModel: PairingViewModel,
    fallbackInviteCode: String? = null,
    settingsManager: SettingsManager? = null,
    allEntries: List<DailyDocument> = emptyList(),
    repository: FirebaseRepository? = null,
    onDismiss: () -> Unit,
    onSignOut: () -> Unit = {},
    accountViewModel: AccountViewModel = viewModel(
        factory = AccountViewModel.provideFactory(
            LocalContext.current.applicationContext as Application,
            settingsManager ?: SettingsManager(LocalContext.current.applicationContext),
            repository ?: com.bileneret.cycletracker.data.FirebaseRepositoryImpl(LocalContext.current.applicationContext)
        )
    )
) {
    val context = LocalContext.current
    val clipboardManager = LocalClipboardManager.current
    val pairingState by pairingViewModel.uiState.collectAsStateWithLifecycle()
    val deletionState by accountViewModel.accountDeletionState.collectAsStateWithLifecycle()
    val manager = settingsManager ?: remember { SettingsManager(context.applicationContext) }
    val isBiometricEnabled by manager.isBiometricEnabled.collectAsStateWithLifecycle(initialValue = false)
    // 3B-05: локальний аватар із DataStore — джерело істини, поки хмарний профіль
    // очищений від `content://` URI.
    val localAvatarUri by manager.avatarUri.collectAsStateWithLifecycle(initialValue = null)

    var showUnlinkConfirm by rememberSaveable { mutableStateOf(false) }
    var showEditProfileDialog by rememberSaveable { mutableStateOf(false) }
    var showDeleteConfirmDialog by rememberSaveable { mutableStateOf(false) }
    // C3: введений пароль не повинен серіалізуватися в savedInstanceState Bundle.
    var deletePasswordInput by remember { mutableStateOf("") }

    // Фотопікер для зміни аватарки
    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null && userAccount != null) {
            // 3B-05: постійний read-grant, інакше аватар зникне після перезапуску.
            // Photo Picker може не підтримувати persistable grant — тихо ігноруємо.
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            // Локальний `content://` URI не можна надсилати у Firestore — на іншому
            // пристрої він гарантовано не відкриється.
            val cloudSafeAvatar = if (uri.scheme == "content") "" else uri.toString()
            val updated = userAccount.copy(
                avatarUri = cloudSafeAvatar,
                updatedAt = System.currentTimeMillis()
            )
            accountViewModel.saveUserAccount(updated)
            accountViewModel.updateAvatarUri(uri.toString())
            Toast.makeText(context, "Аватар оновлено 📸", Toast.LENGTH_SHORT).show()
        }
    }

    LaunchedEffect(pairingState) {
        when (val state = pairingState) {
            is PairingUiState.Unlinked -> {
                Toast.makeText(context, "Зв'язок з партнером розірвано", Toast.LENGTH_SHORT).show()
                pairingViewModel.resetState()
            }
            is PairingUiState.Connected -> {
                Toast.makeText(context, "Партнера прив'язано: ${state.partnerName} ❤️", Toast.LENGTH_SHORT).show()
                pairingViewModel.resetState()
            }
            else -> {}
        }
    }

    LaunchedEffect(deletionState) {
        when (val state = deletionState) {
            is AccountDeletionState.Error -> {
                Toast.makeText(context, state.message, Toast.LENGTH_LONG).show()
                accountViewModel.resetAccountDeletionState()
            }
            is AccountDeletionState.Success -> {
                Toast.makeText(context, "Акаунт і всі дані успішно видалено", Toast.LENGTH_LONG).show()
                accountViewModel.resetAccountDeletionState()
                onDismiss()
                onSignOut()
            }
            else -> {}
        }
    }

    androidx.compose.runtime.DisposableEffect(Unit) {
        accountViewModel.resetAccountDeletionState()
        onDispose {
            accountViewModel.resetAccountDeletionState()
        }
    }

    Dialog(onDismissRequest = onDismiss) {
        Card(
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = SurfaceCard),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 680.dp)
                .padding(horizontal = 4.dp)
                .border(1.dp, BorderSubtle, RoundedCornerShape(24.dp))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp)
                    .verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Заголовок діалогу з хрестиком
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.drawer_account),
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary
                    )
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.size(28.dp)
                    ) {
                        Icon(Icons.Default.Close, contentDescription = "Закрити", tint = TextSecondary, modifier = Modifier.size(20.dp))
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                // Клікабельний аватар (тапом можна змінити)
                val avatarUri = userAccount?.avatarUri?.takeIf { it.isNotBlank() }
                    ?: localAvatarUri.orEmpty()
                val initials = remember(userAccount?.firstName, userAccount?.lastName, userAccount?.fullName) {
                    val f = userAccount?.firstName?.trim().orEmpty()
                    val l = userAccount?.lastName?.trim().orEmpty()
                    if (f.isNotEmpty() || l.isNotEmpty()) {
                        "${f.take(1)}${l.take(1)}".uppercase()
                    } else {
                        val full = userAccount?.fullName?.trim().orEmpty()
                        if (full.isNotEmpty()) full.take(2).uppercase() else "CT"
                    }
                }

                Box(
                    modifier = Modifier
                        .size(82.dp)
                        .clip(CircleShape)
                        .background(SurfaceSubtle)
                        .border(2.dp, BorderSubtle, CircleShape)
                        .clickable {
                            photoPickerLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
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
                        Text(
                            text = initials,
                            fontSize = 24.sp,
                            fontWeight = FontWeight.Bold,
                            color = FollicularSage
                        )
                    }

                    // Бейдж камери для явної вказівки зміни фото
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .size(24.dp)
                            .clip(CircleShape)
                            .background(SurfaceCard)
                            .border(1.dp, BorderSubtle, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.CameraAlt,
                            contentDescription = "Змінити фото",
                            tint = TextSecondary,
                            modifier = Modifier.size(13.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Ім'я та прізвище + сірий олівець для редагування
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                ) {
                    Text(
                        text = userAccount?.fullName?.ifBlank { "Користувач" } ?: "Користувач",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    IconButton(
                        onClick = { showEditProfileDialog = true },
                        modifier = Modifier.size(24.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Edit,
                            contentDescription = "Редагувати профіль",
                            tint = TextSecondary,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }

                Text(
                    text = userAccount?.email.orEmpty(),
                    fontSize = 12.sp,
                    color = TextSecondary
                )

                val isGirl = userAccount?.userRole == UserRole.GIRL

                Spacer(modifier = Modifier.height(14.dp))
                HorizontalDivider(color = BorderSubtle)
                Spacer(modifier = Modifier.height(14.dp))

                // Статус пари (3B-13: єдиний предикат, рядок "null" не вважається парою)
                val isPaired = userAccount.hasActivePair()
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Зв'язок з партнером:",
                        fontSize = 12.sp,
                        color = TextSecondary
                    )
                    Text(
                        text = if (isPaired) "Підключено ✅" else "Очікування пари ⏳",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (isPaired) Color(0xFF2EA043) else Color(0xFFDDA15E)
                    )
                }

                if (isPaired) {
                    val partnerDisplayName = partnerAccount?.firstName?.takeIf { it.isNotBlank() }
                        ?: partnerAccount?.fullName?.takeIf { it.isNotBlank() }
                    val partnerText = if (!isGirl) {
                        "У парі з ${partnerDisplayName ?: "Партнер"} ❤️"
                    } else {
                        "Партнер: ${partnerDisplayName ?: "Партнер"} ❤️"
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Row(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = partnerText,
                            fontSize = 12.sp,
                            color = TextPrimary,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }

                // Інвайт-код для дівчини (якщо не в парі)
                val inviteCodeToDisplay = userAccount?.inviteCode?.ifBlank { fallbackInviteCode } ?: fallbackInviteCode
                if (isGirl && !isPaired && !inviteCodeToDisplay.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = SurfaceSubtle,
                        border = androidx.compose.foundation.BorderStroke(1.dp, BorderSubtle),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = "Код спарювання для партнера",
                                fontSize = 11.sp,
                                color = TextSecondary
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(SurfaceCard)
                                    .border(1.dp, FollicularSage.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
                                    .padding(horizontal = 16.dp, vertical = 8.dp)
                            ) {
                                Text(
                                    text = inviteCodeToDisplay.chunked(3).joinToString(" "),
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 18.sp,
                                    letterSpacing = 2.sp,
                                    color = FollicularSage
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                IconButton(
                                    onClick = {
                                        clipboardManager.setText(AnnotatedString(inviteCodeToDisplay))
                                        Toast.makeText(context, R.string.code_copied_toast, Toast.LENGTH_SHORT).show()
                                    },
                                    modifier = Modifier.size(28.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.ContentCopy,
                                        contentDescription = "Копіювати",
                                        tint = FollicularSage,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                // ПІДКЛЮЧЕННЯ ДО ДІВЧИНИ ЗА КОДОМ (Лише для ролі партнера, якщо не в парі)
                if (!isGirl && !isPaired) {
                    var guyCodeInput by rememberSaveable { mutableStateOf("") }

                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = SurfaceSubtle,
                        border = androidx.compose.foundation.BorderStroke(1.dp, BorderSubtle),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "Підключення до партнерки",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                color = TextPrimary
                            )
                            Text(
                                text = "Введіть 6-значний інвайт-код з профілю дівчини:",
                                fontSize = 11.sp,
                                color = TextSecondary
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedTextField(
                                    value = guyCodeInput,
                                    onValueChange = {
                                        val cleaned = it.trim().replace(" ", "")
                                        if (cleaned.length <= 6) guyCodeInput = cleaned
                                    },
                                    placeholder = { Text("Код (6 знаків)", fontSize = 12.sp, color = TextSecondary) },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f),
                                    textStyle = androidx.compose.ui.text.TextStyle(
                                        fontSize = 14.sp,
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = FontWeight.Bold,
                                        color = TextPrimary
                                    ),
                                    shape = RoundedCornerShape(10.dp),
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedContainerColor = SurfaceCard,
                                        unfocusedContainerColor = SurfaceCard,
                                        focusedBorderColor = FollicularSage,
                                        unfocusedBorderColor = BorderSubtle
                                    )
                                )
                                Button(
                                    onClick = {
                                        if (guyCodeInput.length == 6 && userAccount != null) {
                                            pairingViewModel.verifyAndConnectGuy(
                                                guyUid = userAccount.uid,
                                                guyEmail = userAccount.email,
                                                firstName = userAccount.firstName,
                                                lastName = userAccount.lastName,
                                                age = userAccount.age.takeIf { it > 0 } ?: 25,
                                                birthDate = userAccount.birthDate,
                                                avatarUri = userAccount.avatarUri,
                                                inviteCode = guyCodeInput
                                            )
                                        }
                                    },
                                    enabled = guyCodeInput.length == 6 && pairingState !is com.bileneret.cycletracker.viewmodel.PairingUiState.Loading,
                                    shape = RoundedCornerShape(10.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = FollicularSage,
                                        contentColor = Color.White
                                    )
                                ) {
                                    if (pairingState is com.bileneret.cycletracker.viewmodel.PairingUiState.Loading) {
                                        CircularProgressIndicator(modifier = Modifier.size(16.dp), color = Color.White, strokeWidth = 2.dp)
                                    } else {
                                        Text("Зв'язати", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                            if (pairingState is com.bileneret.cycletracker.viewmodel.PairingUiState.Error) {
                                Text(
                                    text = (pairingState as com.bileneret.cycletracker.viewmodel.PairingUiState.Error).message,
                                    fontSize = 11.sp,
                                    color = Color(0xFFEF5350)
                                )
                            }
                        }
                    }
                }

                // РЕЖИМ СПКЯ (PCOS) - Лише для дівчини
                if (isGirl) {
                    val isPcosEnabled by manager.isPcosMode.collectAsStateWithLifecycle(initialValue = userAccount?.isPcosMode ?: false)
                    var optimisticPcos by remember { mutableStateOf<Boolean?>(null) }
                    val currentPcos = optimisticPcos ?: isPcosEnabled
                    // 3B-14: не «залипаємо» в оптимістичному значенні після підтвердження DataStore.
                    LaunchedEffect(isPcosEnabled) { optimisticPcos = null }

                    Spacer(modifier = Modifier.height(10.dp))

                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = SurfaceSubtle,
                        border = androidx.compose.foundation.BorderStroke(1.dp, BorderSubtle),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                Text(
                                    text = "Режим нерегулярного циклу (СПКЯ)",
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 13.sp,
                                    color = TextPrimary
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = "Вимикає жорсткі прогнози затримок, згладжує статистику",
                                    fontSize = 10.sp,
                                    color = TextSecondary
                                )
                            }

                            Switch(
                                checked = currentPcos,
                                onCheckedChange = { enabled ->
                                    optimisticPcos = enabled
                                    accountViewModel.setPcosMode(enabled, userAccount)
                                },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = Color.White,
                                    checkedTrackColor = PcosMuted
                                ),
                                modifier = Modifier.scale(0.82f)
                            )
                        }
                    }
                }

                // БЕЗПЕКА ЗАСТОСУНКУ (Біометрія / PIN-код)
                var optimisticBiometric by remember { mutableStateOf<Boolean?>(null) }
                val currentBiometric = optimisticBiometric ?: isBiometricEnabled
                // 3B-14: оптимістичне значення скидається, щойно DataStore
                // підтвердив реальний стан.
                LaunchedEffect(isBiometricEnabled) { optimisticBiometric = null }

                Spacer(modifier = Modifier.height(12.dp))
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = SurfaceSubtle,
                    border = androidx.compose.foundation.BorderStroke(1.dp, BorderSubtle),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Fingerprint,
                                    contentDescription = null,
                                    tint = FollicularSage,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = "Безпека застосунку",
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 13.sp,
                                    color = TextPrimary
                                )
                            }
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = "Відбиток / Face ID / PIN-код при вході",
                                fontSize = 10.sp,
                                color = TextSecondary
                            )
                        }

                        Switch(
                            checked = currentBiometric,
                            onCheckedChange = { enable ->
                                if (enable) {
                                    // 3A-22: на API 28–29 не використовуємо комбінацію
                                    // BIOMETRIC_STRONG|DEVICE_CREDENTIAL в canAuthenticate/authenticate.
                                    if (context.canAuthenticateForSensitiveAction()) {
                                        optimisticBiometric = true
                                        accountViewModel.setBiometricEnabled(true)
                                        Toast.makeText(context, "Захист застосунку увімкнено 🔒", Toast.LENGTH_SHORT).show()
                                    } else {
                                        optimisticBiometric = false
                                        Toast.makeText(context, "На пристрої не налаштовано біометрію", Toast.LENGTH_LONG).show()
                                    }
                                } else {
                                    val fragmentActivity = context.findFragmentActivity()
                                    if (fragmentActivity != null) {
                                        val executor = androidx.core.content.ContextCompat.getMainExecutor(context)
                                        val promptInfo = buildSensitivePromptInfo(
                                            context,
                                            "Вимкнення захисту застосунку",
                                            "Підтвердіть особу для вимкнення біометрії"
                                        )
                                        val prompt = androidx.biometric.BiometricPrompt(
                                            fragmentActivity,
                                            executor,
                                            object : androidx.biometric.BiometricPrompt.AuthenticationCallback() {
                                                override fun onAuthenticationSucceeded(result: androidx.biometric.BiometricPrompt.AuthenticationResult) {
                                                    optimisticBiometric = false
                                                    accountViewModel.setBiometricEnabled(false)
                                                    Toast.makeText(context, "Захист застосунку вимкнено", Toast.LENGTH_SHORT).show()
                                                }

                                                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                                                    optimisticBiometric = true
                                                    Toast.makeText(context, "Скасування вимкнення захисту", Toast.LENGTH_SHORT).show()
                                                }
                                            }
                                        )
                                        runCatching { prompt.authenticate(promptInfo) }
                                            .onFailure {
                                                // 3A-29/3A-22: збій промпту не повинен вимикати захист.
                                                optimisticBiometric = true
                                                Toast.makeText(
                                                    context,
                                                    "Не вдалося підтвердити особу. Захист залишився увімкненим.",
                                                    Toast.LENGTH_LONG
                                                ).show()
                                            }
                                    } else {
                                        // 3A-29: fail-closed — без FragmentActivity захист не вимикаємо.
                                        optimisticBiometric = true
                                        Toast.makeText(
                                            context,
                                            "Не вдалося запросити біометрію. Захист не вимкнено.",
                                            Toast.LENGTH_LONG
                                        ).show()
                                    }
                                }
                            },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = Color.White,
                                checkedTrackColor = FollicularSage
                            ),
                            modifier = Modifier.scale(0.82f)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                // КНОПКА РОЗРИВУ ПАРИ (UNLINK)
                val isLoading = pairingState is PairingUiState.Loading
                // 3B-08: помилка розриву пари має бути видимою біля кнопки.
                // Помилки підключення за кодом показуються всередині картки підключення.
                if (isPaired) {
                    (pairingState as? PairingUiState.Error)?.let { error ->
                        Text(
                            text = error.message,
                            fontSize = 11.sp,
                            color = Color(0xFFEF5350),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 8.dp)
                        )
                    }
                }
                if (isPaired) {
                    OutlinedButton(
                        onClick = { showUnlinkConfirm = true },
                        enabled = !isLoading,
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFFEF5350)),
                        border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFEF5350).copy(alpha = 0.5f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = if (isLoading) "Розрив зв'язку..." else if (!isGirl) "Розірвати пару" else "Розірвати зв'язок з партнером",
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp
                        )
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                }



                // НЕБЕЗПЕЧНА КНОПКА ВИДАЛЕННЯ АКАУНТА (DELETE ACCOUNT)
                OutlinedButton(
                    onClick = {
                        deletePasswordInput = ""
                        showDeleteConfirmDialog = true
                    },
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFFEF5350)),
                    border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFEF5350).copy(alpha = 0.6f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(
                        imageVector = Icons.Default.DeleteForever,
                        contentDescription = null,
                        tint = Color(0xFFEF5350),
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Видалити акаунт",
                        color = Color(0xFFEF5350),
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp
                    )
                }
            }
        }
    }

    // ДІАЛОГ ПІДТВЕРДЖЕННЯ РОЗРИВУ ЗВ'ЯЗКУ
    if (showUnlinkConfirm && userAccount != null) {
        val confirmText = if (userAccount.userRole == UserRole.GUY) {
            "Партнерка перестане передавати вам фазу циклу та рекомендації турботи. Ваші локальні налаштування збережуться."
        } else {
            "Партнер перестане бачити ваш стан і фазу циклу. Дані ваших особистих записів збережуться."
        }
        AlertDialog(
            onDismissRequest = { showUnlinkConfirm = false },
            title = {
                Text(
                    text = "Розірвати зв'язок?",
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary
                )
            },
            text = {
                Text(
                    text = confirmText,
                    fontSize = 13.sp,
                    color = TextSecondary
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showUnlinkConfirm = false
                        pairingViewModel.unlinkPair(userAccount.uid)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFEF5350)),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text(text = "Розірвати", color = Color.White, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showUnlinkConfirm = false }) {
                    Text(text = "Скасувати", color = TextSecondary)
                }
            },
            containerColor = SurfaceCard,
            shape = RoundedCornerShape(18.dp)
        )
    }

    // ДІАЛОГ РЕДАГУВАННЯ ДАНИХ ПРОФІЛЮ (лише Ім'я та Прізвище)
    if (showEditProfileDialog && userAccount != null) {
        var editFirstName by rememberSaveable { mutableStateOf(userAccount.firstName) }
        var editLastName by rememberSaveable { mutableStateOf(userAccount.lastName) }
        val isNameValid = editFirstName.trim().isNotBlank()

        AlertDialog(
            onDismissRequest = { showEditProfileDialog = false },
            title = {
                Text(
                    text = "Редагування профілю",
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
                    color = TextPrimary
                )
            },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedTextField(
                        value = editFirstName,
                        onValueChange = { editFirstName = it },
                        label = { Text("Ім'я *") },
                        isError = !isNameValid,
                        supportingText = {
                            if (!isNameValid) {
                                Text("Ім'я не може бути порожнім", color = Color(0xFFEF5350), fontSize = 11.sp)
                            }
                        },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = FollicularSage,
                            focusedLabelColor = FollicularSage,
                            unfocusedBorderColor = BorderSubtle,
                            unfocusedTextColor = TextPrimary,
                            focusedTextColor = TextPrimary
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = editLastName,
                        onValueChange = { editLastName = it },
                        label = { Text("Прізвище") },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = FollicularSage,
                            focusedLabelColor = FollicularSage,
                            unfocusedBorderColor = BorderSubtle,
                            unfocusedTextColor = TextPrimary,
                            focusedTextColor = TextPrimary
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (!isNameValid) return@Button
                        val updated = userAccount.copy(
                            firstName = editFirstName.trim(),
                            lastName = editLastName.trim(),
                            updatedAt = System.currentTimeMillis()
                        )
                        accountViewModel.saveUserAccount(updated)
                        accountViewModel.updateProfileNames(editFirstName.trim(), editLastName.trim())
                        Toast.makeText(context, "Профіль оновлено ✅", Toast.LENGTH_SHORT).show()
                        showEditProfileDialog = false
                    },
                    enabled = isNameValid,
                    colors = ButtonDefaults.buttonColors(containerColor = FollicularSage),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text(text = "Зберегти", color = Color.White, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showEditProfileDialog = false }) {
                    Text(text = "Скасувати", color = TextSecondary)
                }
            },
            containerColor = SurfaceCard,
            shape = RoundedCornerShape(18.dp)
        )
    }

    // ДІАЛОГ ПІДТВЕРДЖЕННЯ ВИДАЛЕННЯ АКАУНТА (ZERO-KNOWLEDGE WIPE)
    if (showDeleteConfirmDialog && userAccount != null) {
        val isDeleting = deletionState is AccountDeletionState.Loading
        AlertDialog(
            onDismissRequest = { if (!isDeleting) showDeleteConfirmDialog = false },
            title = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.DeleteForever,
                        contentDescription = null,
                        tint = Color(0xFFEF5350),
                        modifier = Modifier.size(24.dp)
                    )
                    Text(
                        text = "Видалити акаунт назавжди?",
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp,
                        color = TextPrimary
                    )
                }
            },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "Увага: ця дія незворотна. Усі ваші медичні дані, журнал циклів, симптоми, нотатки та зв'язок з партнером будуть безповоротно видалені з хмари та з цього пристрою.",
                        fontSize = 12.sp,
                        color = TextSecondary,
                        lineHeight = 16.sp
                    )

                    OutlinedTextField(
                        value = deletePasswordInput,
                        onValueChange = { deletePasswordInput = it },
                        label = { Text("Пароль для підтвердження", fontSize = 12.sp) },
                        placeholder = { Text("Введіть пароль", fontSize = 12.sp) },
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        singleLine = true,
                        enabled = !isDeleting,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = Color(0xFFEF5350),
                            focusedLabelColor = Color(0xFFEF5350),
                            unfocusedBorderColor = BorderSubtle,
                            unfocusedTextColor = TextPrimary,
                            focusedTextColor = TextPrimary
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )

                    if (deletionState is AccountDeletionState.Error) {
                        Text(
                            text = (deletionState as AccountDeletionState.Error).message,
                            color = Color(0xFFEF5350),
                            fontSize = 11.sp
                        )
                    }
                }
            },
            confirmButton = {
                val canDelete = isBiometricEnabled || deletePasswordInput.trim().length >= 6
                Button(
                    onClick = {
                        val fragmentActivity = context.findFragmentActivity()
                        if (fragmentActivity != null && isBiometricEnabled) {
                            // 3A-22: сумісна перевірка та конфігурація промпту.
                            if (context.canAuthenticateForSensitiveAction()) {
                                val executor = androidx.core.content.ContextCompat.getMainExecutor(context)
                                val promptInfo = buildSensitivePromptInfo(
                                    context,
                                    "Підтвердження видалення акаунта",
                                    "Підтвердіть особу для безповоротного видалення даних"
                                )
                                val prompt = androidx.biometric.BiometricPrompt(
                                    fragmentActivity,
                                    executor,
                                    object : androidx.biometric.BiometricPrompt.AuthenticationCallback() {
                                        override fun onAuthenticationSucceeded(result: androidx.biometric.BiometricPrompt.AuthenticationResult) {
                                            accountViewModel.deleteAccount(userAccount, deletePasswordInput, isBiometricConfirmed = true) {
                                                // 3B-07: завершення обробляє лише LaunchedEffect(deletionState),
                                                // інакше onDismiss()/onSignOut() спрацьовували двічі.
                                            }
                                        }

                                        override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                                            Toast.makeText(context, "Видалення скасовано: біометрію не підтверджено", Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                )
                                prompt.authenticate(promptInfo)
                                return@Button
                            }
                        }

                        if (deletePasswordInput.trim().length < 6) {
                            Toast.makeText(context, "Введіть пароль для підтвердження (не менше 6 символів)", Toast.LENGTH_SHORT).show()
                            return@Button
                        }

                        accountViewModel.deleteAccount(userAccount, deletePasswordInput, isBiometricConfirmed = false) {
                            // 3B-07: єдиний канал завершення — LaunchedEffect(deletionState).
                        }
                    },
                    enabled = !isDeleting && canDelete,
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFEF5350)),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    if (isDeleting) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), color = Color.White, strokeWidth = 2.dp)
                    } else {
                        Text(text = "Видалити все", color = Color.White, fontWeight = FontWeight.Bold)
                    }
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showDeleteConfirmDialog = false },
                    enabled = !isDeleting
                ) {
                    Text(text = "Скасувати", color = TextSecondary)
                }
            },
            containerColor = SurfaceCard,
            shape = RoundedCornerShape(18.dp)
        )
    }
}

private fun android.content.Context.findFragmentActivity(): androidx.fragment.app.FragmentActivity? {
    var current = this
    while (current is android.content.ContextWrapper) {
        if (current is androidx.fragment.app.FragmentActivity) return current
        current = current.baseContext
    }
    return null
}

/**
 * 3B-13: єдиний предикат «є активна пара» для всіх екранів.
 * Рядки `"null"` (типовий артефакт Firestore/JSON) не вважаються парою.
 */
internal fun UserAccount?.hasActivePair(): Boolean {
    val account = this ?: return false
    val pairId = account.pairId?.trim().orEmpty()
    val partnerUid = account.partnerUid?.trim().orEmpty()
    return pairId.isNotEmpty() && !pairId.equals("null", ignoreCase = true) &&
        partnerUid.isNotEmpty() && !partnerUid.equals("null", ignoreCase = true)
}

/**
 * 3A-22: на API 28–29 комбінація BIOMETRIC_STRONG | DEVICE_CREDENTIAL у
 * `canAuthenticate`/`authenticate` може кинути виняток. На старих API
 * перевіряємо лише біометрію (PIN залишається резервом на API 29 через PromptInfo).
 */
private fun Context.canAuthenticateForSensitiveAction(): Boolean {
    val manager = BiometricManager.from(this)
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        manager.canAuthenticate(
            BiometricManager.Authenticators.BIOMETRIC_STRONG or
                BiometricManager.Authenticators.DEVICE_CREDENTIAL
        ) == BiometricManager.BIOMETRIC_SUCCESS
    } else {
        manager.canAuthenticate(
            BiometricManager.Authenticators.BIOMETRIC_STRONG
        ) == BiometricManager.BIOMETRIC_SUCCESS
    }
}

/**
 * 3A-22: конфігурація промпту, сумісна з усіма підтримуваними API.
 * API 30+: BIOMETRIC_STRONG | DEVICE_CREDENTIAL; API 29: device credential через
 * deprecated-метод; API 28: лише біометрія з кнопкою скасування.
 */
private fun buildSensitivePromptInfo(
    context: Context,
    title: String,
    subtitle: String
): BiometricPrompt.PromptInfo {
    val builder = BiometricPrompt.PromptInfo.Builder()
        .setTitle(title)
        .setSubtitle(subtitle)
    return when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.R ->
            builder.setAllowedAuthenticators(
                BiometricManager.Authenticators.BIOMETRIC_STRONG or
                    BiometricManager.Authenticators.DEVICE_CREDENTIAL
            ).build()

        Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q ->
            builder.setDeviceCredentialAllowed(true).build()

        else ->
            builder.setNegativeButtonText(context.getString(android.R.string.cancel)).build()
    }
}
