package com.bileneret.cycletracker.ui

import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.Medication
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.testTag
import com.bileneret.cycletracker.ui.theme.CanvasBase
import com.bileneret.cycletracker.ui.theme.TextSecondary
import android.widget.Toast
import com.bileneret.cycletracker.BuildConfig
import androidx.compose.ui.platform.LocalContext
import com.bileneret.cycletracker.data.CycleRepository
import com.bileneret.cycletracker.ui.trends.CycleTrendsScreen
import com.bileneret.cycletracker.viewmodel.TrendsViewModel
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.flowOf
import java.time.LocalDate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.NavigationDrawerItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import coil.compose.AsyncImage
import com.bileneret.cycletracker.R
import com.bileneret.cycletracker.data.FirebaseRepository
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import com.bileneret.cycletracker.data.SettingsManager
import com.bileneret.cycletracker.data.UserAccount
import com.bileneret.cycletracker.data.UserRole
import com.bileneret.cycletracker.ui.theme.FloBackground
import com.bileneret.cycletracker.ui.theme.FloPeriodRedSoft
import com.bileneret.cycletracker.ui.theme.FollicularSage
import com.bileneret.cycletracker.ui.theme.FollicularSageAccent
import com.bileneret.cycletracker.ui.theme.FloSurface
import com.bileneret.cycletracker.ui.theme.FloSurfaceHigh
import com.bileneret.cycletracker.ui.theme.FloTextPrimary
import com.bileneret.cycletracker.ui.theme.FloTextSecondary
import com.bileneret.cycletracker.viewmodel.AuthViewModel
import com.bileneret.cycletracker.viewmodel.DashboardViewModel
import com.bileneret.cycletracker.viewmodel.PairingViewModel
import com.bileneret.cycletracker.viewmodel.PartnerViewModel
import kotlinx.coroutines.launch

/**
 * Маршрути навігації застосунку у стилі Flo.
 */
sealed class Screen(val route: String, val title: String, val icon: ImageVector) {
    object Dashboard : Screen("dashboard", "Трекер циклу", Icons.Default.DateRange)
    object PartnerDashboard : Screen("partner_dashboard", "Кабінет партнера", Icons.Default.Person)
    object DetailedLog : Screen("detailed_log", "Детальний лог", Icons.Default.EditNote)
    object Trends : Screen("trends", "Аналітика та тренди", Icons.Default.Insights)
}

/**
 * Коренева навігація застосунку.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppNavigation(
    authViewModel: AuthViewModel,
    pairingViewModel: PairingViewModel,
    dashboardViewModel: DashboardViewModel,
    partnerViewModel: PartnerViewModel,
    settingsManager: SettingsManager,
    repository: FirebaseRepository,
    detailedLogViewModel: com.bileneret.cycletracker.viewmodel.DetailedLogViewModel? = null,
    trendsViewModel: TrendsViewModel? = null,
    navController: NavHostController = rememberNavController(),
    targetDestination: String? = null,
    onTargetDestinationConsumed: () -> Unit = {}
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val isLoggedIn by settingsManager.isLoggedIn.collectAsStateWithLifecycle(initialValue = null)
    val userId by settingsManager.userId.collectAsStateWithLifecycle(initialValue = null)
    val userEmail by settingsManager.userEmail.collectAsStateWithLifecycle(initialValue = null)
    val pairId by settingsManager.pairId.collectAsStateWithLifecycle(initialValue = "")
    val isOnboardingCompleted by settingsManager.isOnboardingCompleted.collectAsStateWithLifecycle(initialValue = false)

    val firebaseAuth = runCatching { com.google.firebase.auth.FirebaseAuth.getInstance() }.getOrNull()
    val currentFirebaseUser = firebaseAuth?.currentUser
    val currentUid = currentFirebaseUser?.uid ?: userId.orEmpty()
    val effectiveEmail = currentFirebaseUser?.email ?: userEmail.orEmpty()

    val currentUserAccount by repository.observeUserAccount(currentUid).collectAsStateWithLifecycle(initialValue = null)
    val currentUserRole by settingsManager.userRole.collectAsStateWithLifecycle(initialValue = null)
    val currentFirstName by settingsManager.firstName.collectAsStateWithLifecycle(initialValue = null)
    val currentLastName by settingsManager.lastName.collectAsStateWithLifecycle(initialValue = null)
    val currentAvatarUri by settingsManager.avatarUri.collectAsStateWithLifecycle(initialValue = null)

    val sessionManager = remember(context) {
        com.bileneret.cycletracker.data.AppCoroutineScope.getSessionManager(context.applicationContext)
    }

    // STORAGE-01/3A-19: Keystore і EncryptedSharedPreferences читаються не в композиції,
    // а на IO. Перерахунок потрібен після входу в ghost-режим і після signOut.
    var isGhostActive by remember { mutableStateOf(false) }
    var isGhostStateLoaded by remember { mutableStateOf(false) }
    LaunchedEffect(sessionManager, isLoggedIn, isOnboardingCompleted) {
        val ghostActive = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            sessionManager.isExplicitGhostMode() && sessionManager.getGhostProfile() != null
        }
        isGhostActive = ghostActive
        isGhostStateLoaded = true
    }

    // Ghost-профіль дає доступ лише за активної локальної сесії: після clearSession()
    // (signOut) isLoggedIn/isOnboardingCompleted скидаються, і застосунок повертається на AuthScreen.
    val isActuallyLoggedIn = when {
        isGhostActive -> isLoggedIn == true && isOnboardingCompleted
        else -> isLoggedIn == true && currentFirebaseUser != null
    }

    // pairId вже нормалізовано та перевірено на власника в SettingsManager (SESS-01).
    val hasValidPair = pairId.isNotBlank()

    val isGuy = (currentUserAccount?.userRole == UserRole.GUY) || (currentUserRole == UserRole.GUY.name)
    // SEC-08: Надійна перевірка прив'язки пари з урахуванням порожніх рядків і default значень
    val isGuyUnpaired = isGuy && (
        (currentUserAccount != null && (currentUserAccount?.isPaired == false || currentUserAccount?.partnerUid.isNullOrBlank() || !hasValidPair)) ||
        (currentUserAccount == null && !hasValidPair)
    )

    // Автоматична фонова синхронізація DataStore при зміні зв'язки пари в хмарі / репозиторії
    LaunchedEffect(currentUserAccount?.pairId, currentUserAccount?.partnerUid, currentUserAccount?.role) {
        val acc = currentUserAccount
        if (acc != null) {
            if (acc.isGirl) {
                val girlPairId = acc.pairId.takeIf { !it.isNullOrBlank() } ?: "pair_${acc.uid}"
                if (pairId != girlPairId) {
                    settingsManager.updatePairId(girlPairId)
                }
                if (!acc.inviteCode.isNullOrBlank()) {
                    settingsManager.updateInviteCode(acc.inviteCode)
                }
            } else {
                // Роль: Партнер
                if (acc.pairId.isNullOrBlank() || acc.partnerUid.isNullOrBlank()) {
                    if (pairId.isNotBlank()) {
                        settingsManager.updatePairId("")
                    }
                } else if (acc.pairId != pairId) {
                    acc.pairId?.let { settingsManager.updatePairId(it) }
                }
            }
        }
    }

    when {
        // SEC-05: Якщо користувач залогінений і пройшов онбординг, чекаємо завантаження ролі з DataStore / профілю, щоб виключити показ дашборда дівчини партнеру
        isLoggedIn == null || (!isGhostStateLoaded && currentFirebaseUser == null) || (isActuallyLoggedIn && isOnboardingCompleted && currentUserRole == null && currentUserAccount == null) -> {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(FloBackground),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
            }
        }

        !isActuallyLoggedIn -> {
            AuthScreen(
                authViewModel = authViewModel,
                onAuthSuccess = {}
            )
        }

        !isOnboardingCompleted -> {
            OnboardingScreen(
                currentUid = currentUid,
                currentEmail = effectiveEmail,
                authViewModel = authViewModel,
                pairingViewModel = pairingViewModel,
                initialStep = 1,
                onOnboardingFinished = {
                    coroutineScope.launch {
                        settingsManager.setOnboardingCompleted(true)
                    }
                }
            )
        }

        // Якщо партнер не в парі -> перенаправляємо на Крок 3 Зв'язок
        isGuyUnpaired -> {
            OnboardingScreen(
                currentUid = currentUid,
                currentEmail = effectiveEmail,
                authViewModel = authViewModel,
                pairingViewModel = pairingViewModel,
                initialStep = 3,
                initialRole = UserRole.GUY,
                initialFirstName = currentUserAccount?.firstName ?: currentFirstName.orEmpty(),
                initialLastName = currentUserAccount?.lastName ?: currentLastName.orEmpty(),
                initialAgeText = if ((currentUserAccount?.age ?: 0) > 0) currentUserAccount?.age.toString() else "",
                initialBirthDateText = currentUserAccount?.birthDate.orEmpty(),
                initialAvatarUriString = currentUserAccount?.avatarUri ?: currentAvatarUri.orEmpty(),
                onOnboardingFinished = {
                    coroutineScope.launch {
                        settingsManager.setOnboardingCompleted(true)
                    }
                }
            )
        }

        else -> {
            MainDrawerScaffold(
                authViewModel = authViewModel,
                pairingViewModel = pairingViewModel,
                dashboardViewModel = dashboardViewModel,
                partnerViewModel = partnerViewModel,
                settingsManager = settingsManager,
                repository = repository,
                userId = currentUid,
                userEmail = effectiveEmail,
                pairId = pairId,
                isGuy = isGuy,
                detailedLogViewModel = detailedLogViewModel,
                trendsViewModel = trendsViewModel,
                navController = navController,
                targetDestination = targetDestination,
                onTargetDestinationConsumed = onTargetDestinationConsumed
            )
        }
    }
}

/**
 * Головний каркас застосунку з бічним меню та екранами Flo.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MainDrawerScaffold(
    authViewModel: AuthViewModel,
    pairingViewModel: PairingViewModel,
    dashboardViewModel: DashboardViewModel,
    partnerViewModel: PartnerViewModel,
    settingsManager: SettingsManager,
    repository: FirebaseRepository,
    userId: String,
    userEmail: String,
    pairId: String,
    isGuy: Boolean,
    detailedLogViewModel: com.bileneret.cycletracker.viewmodel.DetailedLogViewModel? = null,
    trendsViewModel: TrendsViewModel? = null,
    navController: NavHostController,
    targetDestination: String? = null,
    onTargetDestinationConsumed: () -> Unit = {}
) {
    val context = LocalContext.current
    val effectiveTrendsViewModel = trendsViewModel ?: remember(context) {
        val db = com.bileneret.cycletracker.data.local.CycleDatabase.getDatabase(context)
        val cycleRepo = CycleRepository(db.cycleDao())
        TrendsViewModel(cycleRepo)
    }
    val effectiveDetailedLogViewModel = detailedLogViewModel ?: remember(context) {
        val db = com.bileneret.cycletracker.data.local.CycleDatabase.getDatabase(context)
        val cycleDao = db.cycleDao()
        com.bileneret.cycletracker.viewmodel.DetailedLogViewModel(
            cycleDao = cycleDao,
            repository = repository,
            savedStateHandle = null,
            settingsManager = settingsManager,
            context = context.applicationContext
        )
    }

    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route ?: Screen.Dashboard.route

    val girlPagerState = rememberPagerState(initialPage = 0, pageCount = { 2 })

    var showAccountDialog by remember { mutableStateOf(false) }
    var showPrivacyDialog by remember { mutableStateOf(false) }
    var showPartnerCalendarSheet by rememberSaveable { mutableStateOf(false) }
    var showPartnerSettingsSheet by rememberSaveable { mutableStateOf(false) }

    // Перехід до цільового екрана при кліку на Glance-віджет, push-сповіщення або будильник БТТ
    LaunchedEffect(targetDestination, isGuy) {
        when (targetDestination) {
            "DETAILED_LOG" -> {
                if (!isGuy) {
                    val dashState = dashboardViewModel.uiState.value
                    effectiveDetailedLogViewModel.loadDate(dashState.selectedDate, pairId)
                    if (navController.currentDestination?.route != Screen.DetailedLog.route) {
                        navController.navigate(Screen.DetailedLog.route)
                    }
                }
                onTargetDestinationConsumed()
            }
            "partner_dashboard" -> {
                if (navController.currentDestination?.route != Screen.PartnerDashboard.route) {
                    navController.navigate(Screen.PartnerDashboard.route) {
                        popUpTo(navController.graph.startDestinationId) {
                            saveState = true
                        }
                        launchSingleTop = true
                        restoreState = true
                    }
                }
                onTargetDestinationConsumed()
            }
            "partner_settings" -> {
                showAccountDialog = true
                onTargetDestinationConsumed()
            }
        }
    }

    BackHandler(enabled = !isGuy && girlPagerState.currentPage == 1) {
        scope.launch { girlPagerState.animateScrollToPage(0) }
    }

    // 3A-27: окремий BackHandler для Trends прибрано — NavHost сам обробляє
    // системну кнопку «Назад» (popBackStack), дубль призводив до подвійного pop.

    val dashboardUiState by dashboardViewModel.uiState.collectAsStateWithLifecycle()
    val currentUserAccount by repository.observeUserAccount(userId).collectAsStateWithLifecycle(initialValue = null)
    val hasValidPair = pairId.isNotBlank()
    // C1: `users/{partnerUid}` — owner-only колекція, читання чужого профілю дає PERMISSION_DENIED.
    // Партнерський профіль читається строго через `couples/{pairId}/members/{partnerUid}`.
    val partnerAccountFlow = remember(pairId, userId) {
        if (hasValidPair) repository.observePartnerAccount(pairId, userId) else flowOf<UserAccount?>(null)
    }
    val partnerAccount by partnerAccountFlow.collectAsStateWithLifecycle(initialValue = null)
    val currentFirstName by settingsManager.firstName.collectAsStateWithLifecycle(initialValue = null)
    val currentAvatarUri by settingsManager.avatarUri.collectAsStateWithLifecycle(initialValue = null)
    val currentInviteCode by settingsManager.inviteCode.collectAsStateWithLifecycle(initialValue = null)

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            ModalDrawerSheet(
                drawerContainerColor = FloSurface,
                modifier = Modifier.width(300.dp)
            ) {
                // Шапка бічного меню
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 24.dp)
                ) {
                    val avatarToDisplay = currentUserAccount?.avatarUri?.ifBlank { currentAvatarUri.orEmpty() } ?: currentAvatarUri.orEmpty()
                    val displayName = currentUserAccount?.fullName?.ifBlank {
                        currentFirstName.takeIf { !it.isNullOrBlank() } ?: "Користувач"
                    } ?: "Користувач"

                    val initials = remember(displayName) {
                        val parts = displayName.trim().split("\\s+".toRegex()).filter { it.isNotBlank() }
                        when {
                            parts.size >= 2 -> "${parts[0].first().uppercase()}${parts[1].first().uppercase()}"
                            parts.isNotEmpty() && parts[0].isNotEmpty() -> parts[0].take(2).uppercase()
                            else -> "CT"
                        }
                    }

                    Box(
                        modifier = Modifier
                            .size(56.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF21262D))
                            .border(1.5.dp, Color(0xFF30363D), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        if (avatarToDisplay.isNotBlank()) {
                            AsyncImage(
                                model = avatarToDisplay,
                                contentDescription = "Avatar",
                                modifier = Modifier.fillMaxSize(),
                                contentScale = ContentScale.Crop
                            )
                        } else {
                            Text(
                                text = initials,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFFC9D1D9)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    Text(
                        text = displayName,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = FloTextPrimary
                    )

                    Text(
                        text = userEmail,
                        style = MaterialTheme.typography.bodySmall,
                        color = FloTextSecondary
                    )

                    if (isGuy) {
                        Spacer(modifier = Modifier.height(8.dp))
                        val partnerName = partnerAccount?.firstName?.takeIf { it.isNotBlank() }
                            ?: partnerAccount?.fullName?.takeIf { it.isNotBlank() }
                        val isPairedWithPartner = hasValidPair && partnerName != null
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (isPairedWithPartner) Color(0xFF13231B) else Color(0xFF261D11),
                            border = androidx.compose.foundation.BorderStroke(1.dp, if (isPairedWithPartner) Color(0xFF2EA043) else Color(0xFFD29922))
                        ) {
                            Text(
                                text = if (isPairedWithPartner) "У парі з $partnerName ❤️" else "Очікування пари ⏳",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (isPairedWithPartner) Color(0xFF7EE787) else Color(0xFFE3B341),
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.2f))
                Spacer(modifier = Modifier.height(8.dp))

                // Група 1: Навігація
                val isHomeSelected = if (!isGuy) (girlPagerState.currentPage == 0 && currentRoute == Screen.Dashboard.route) else currentRoute == Screen.Dashboard.route
                DrawerNavRow(
                    label = "Головна",
                    icon = Icons.Default.DateRange,
                    selected = isHomeSelected,
                    onClick = {
                        scope.launch {
                            drawerState.close()
                            if (currentRoute != Screen.Dashboard.route) {
                                navController.popBackStack(Screen.Dashboard.route, inclusive = false)
                            }
                            if (!isGuy) {
                                girlPagerState.animateScrollToPage(0)
                            }
                        }
                    }
                )

                if (!isGuy) {
                    DrawerNavRow(
                        label = "Аналітика та тренди",
                        icon = Icons.Default.Insights,
                        selected = currentRoute == Screen.Trends.route,
                        onClick = {
                            scope.launch {
                                drawerState.close()
                                if (currentRoute != Screen.Trends.route) {
                                    navController.navigate(Screen.Trends.route)
                                }
                            }
                        }
                    )

                    Spacer(modifier = Modifier.height(8.dp))
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.15f), modifier = Modifier.padding(horizontal = 16.dp))
                    Spacer(modifier = Modifier.height(8.dp))

                    // Група 2: Дані та медицина (лише для дівчини)
                    Spacer(modifier = Modifier.height(8.dp))
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.15f), modifier = Modifier.padding(horizontal = 16.dp))
                    Spacer(modifier = Modifier.height(8.dp))

                    // Група 3: Безпека (Шлюз приватності шерингу дівчини)
                    DrawerNavRow(
                        label = "Приватність",
                        icon = Icons.Default.Security,
                        selected = false,
                        onClick = {
                            scope.launch { drawerState.close() }
                            showPrivacyDialog = true
                        }
                    )
                } else {
                    // Для партнера: профіль і акаунт
                    DrawerNavRow(
                        label = "Профіль і акаунт",
                        icon = Icons.Default.AccountCircle,
                        selected = false,
                        onClick = {
                            scope.launch { drawerState.close() }
                            showAccountDialog = true
                        }
                    )
                }

                Spacer(modifier = Modifier.weight(1f))
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.2f))
                Spacer(modifier = Modifier.height(4.dp))

                Spacer(modifier = Modifier.height(4.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.2f))

                // Пункт "Вийти"
                DrawerNavRow(
                    label = stringResource(R.string.btn_sign_out_short),
                    icon = Icons.AutoMirrored.Filled.ExitToApp,
                    selected = false,
                    isDestructive = true,
                    onClick = {
                        scope.launch {
                            drawerState.close()
                            authViewModel.signOut()
                        }
                    }
                )
                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    ) {
        Scaffold(
            containerColor = FloBackground,
            topBar = {
                val isDetailedLogVisible = currentRoute.startsWith(Screen.DetailedLog.route) || (!isGuy && girlPagerState.currentPage == 1)
                val isTrendsVisible = currentRoute == Screen.Trends.route
                if (!isDetailedLogVisible && !isTrendsVisible) {
                    TopAppBar(
                        title = {
                            Text(
                                text = "Med Metrics Tracker",
                                fontWeight = FontWeight.Bold,
                                color = FloTextPrimary,
                                fontSize = 19.sp
                            )
                        },
                        navigationIcon = {
                            IconButton(onClick = { scope.launch { drawerState.open() } }) {
                                Icon(
                                    imageVector = Icons.Default.Menu,
                                    contentDescription = "Меню",
                                    tint = FloTextPrimary
                                )
                            }
                        },
                        actions = {
                            val isPartnerScreen = currentRoute == Screen.PartnerDashboard.route || (isGuy && currentRoute == Screen.Dashboard.route)
                            if (isPartnerScreen) {
                                IconButton(
                                    onClick = { showPartnerCalendarSheet = true },
                                    modifier = Modifier.testTag("toolbar_calendar_icon")
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.CalendarMonth,
                                        contentDescription = "Календар",
                                        tint = TextSecondary
                                    )
                                }
                                IconButton(
                                    onClick = { showPartnerSettingsSheet = true },
                                    modifier = Modifier.testTag("toolbar_settings_icon")
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Settings,
                                        contentDescription = "Налаштування",
                                        tint = TextSecondary
                                    )
                                }
                            }
                            IconButton(onClick = { showAccountDialog = true }) {
                                Icon(
                                    imageVector = Icons.Default.AccountCircle,
                                    contentDescription = "Профіль",
                                    tint = FloTextSecondary
                                )
                            }
                        },
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = FloBackground,
                            titleContentColor = FloTextPrimary,
                            navigationIconContentColor = FloTextPrimary
                        )
                    )
                }
            }
        ) { innerPadding ->
            NavHost(
                navController = navController,
                startDestination = if (isGuy) Screen.PartnerDashboard.route else Screen.Dashboard.route,
                modifier = Modifier.padding(innerPadding)
            ) {
                composable(Screen.PartnerDashboard.route) {
                    PartnerDashboardScreen(
                        viewModel = partnerViewModel,
                        pairId = pairId,
                        currentUid = userId,
                        currentUserName = currentUserAccount?.firstName ?: currentFirstName.orEmpty(),
                        showCalendarSheet = showPartnerCalendarSheet,
                        onDismissCalendarSheet = { showPartnerCalendarSheet = false },
                        showSettingsSheet = showPartnerSettingsSheet,
                        onDismissSettingsSheet = { showPartnerSettingsSheet = false }
                    )
                }

                composable(Screen.Dashboard.route) {
                    if (isGuy) {
                        // Екран для партнера
                        PartnerDashboardScreen(
                            viewModel = partnerViewModel,
                            pairId = pairId,
                            currentUid = userId,
                            currentUserName = currentUserAccount?.firstName ?: currentFirstName.orEmpty(),
                            showCalendarSheet = showPartnerCalendarSheet,
                            onDismissCalendarSheet = { showPartnerCalendarSheet = false },
                            showSettingsSheet = showPartnerSettingsSheet,
                            onDismissSettingsSheet = { showPartnerSettingsSheet = false }
                        )
                    } else {
                        // Сторінки для дівчини з навігацією (HorizontalPager)
                        Column(modifier = Modifier.fillMaxSize()) {
                            val dashState by dashboardViewModel.uiState.collectAsStateWithLifecycle()
                            LaunchedEffect(dashState.selectedDate, pairId) {
                                effectiveDetailedLogViewModel.loadDate(dashState.selectedDate, pairId)
                            }

                            HorizontalPager(
                                state = girlPagerState,
                                userScrollEnabled = false,
                                modifier = Modifier.fillMaxSize()
                            ) { page ->
                                when (page) {
                                    0 -> {
                                        DashboardScreen(
                                            viewModel = dashboardViewModel,
                                            pairId = pairId,
                                            currentUid = userId,
                                            onNavigateToDetailedLog = {
                                                effectiveDetailedLogViewModel.loadDate(dashState.selectedDate, pairId)
                                                navController.navigate(Screen.DetailedLog.route)
                                            },
                                            onNavigateToTrends = {
                                                navController.navigate(Screen.Trends.route)
                                            },
                                            onOpenSettings = {
                                                showAccountDialog = true
                                            }
                                        )
                                    }
                                    1 -> {
                                        DetailedLogScreen(
                                            viewModel = effectiveDetailedLogViewModel,
                                            onNavigateBack = {
                                                scope.launch { girlPagerState.animateScrollToPage(0) }
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                composable(
                    route = Screen.Trends.route,
                    enterTransition = {
                        slideInVertically(
                            initialOffsetY = { fullHeight -> fullHeight / 4 },
                            animationSpec = tween(durationMillis = 280, easing = FastOutSlowInEasing)
                        ) + fadeIn(animationSpec = tween(durationMillis = 220))
                    },
                    exitTransition = {
                        slideOutVertically(
                            targetOffsetY = { fullHeight -> fullHeight / 4 },
                            animationSpec = tween(durationMillis = 220, easing = FastOutLinearInEasing)
                        ) + fadeOut(animationSpec = tween(durationMillis = 180))
                    }
                ) {
                    if (!isGuy) {
                        CycleTrendsScreen(
                            viewModel = effectiveTrendsViewModel,
                            onNavigateBack = { navController.popBackStack() },
                            showTopBar = true,
                            onCycleClick = { cycle ->
                                val startDate = runCatching { java.time.LocalDate.parse(cycle.startDate) }.getOrNull()
                                if (startDate != null) {
                                    dashboardViewModel.selectDate(pairId, startDate)
                                    scope.launch {
                                        navController.popBackStack(Screen.Dashboard.route, inclusive = false)
                                        girlPagerState.animateScrollToPage(0)
                                    }
                                }
                            },
                            onNavigateToDailyLog = {
                                val dashState = dashboardViewModel.uiState.value
                                effectiveDetailedLogViewModel.loadDate(dashState.selectedDate, pairId)
                                scope.launch {
                                    navController.popBackStack(Screen.Dashboard.route, inclusive = false)
                                    navController.navigate(Screen.DetailedLog.route)
                                }
                            }
                        )
                    }
                }

                val renderDetailedLog: @Composable (NavBackStackEntry) -> Unit = { backStackEntry ->
                    val dateArg = backStackEntry.arguments?.getString("date")
                    val targetDate = dateArg?.let {
                        runCatching { java.time.LocalDate.parse(it) }.getOrNull()
                    } ?: dashboardViewModel.uiState.value.selectedDate ?: java.time.LocalDate.now()

                    LaunchedEffect(targetDate, pairId) {
                        effectiveDetailedLogViewModel.loadDate(targetDate, pairId)
                    }

                    DetailedLogScreen(
                        viewModel = effectiveDetailedLogViewModel,
                        onNavigateBack = { navController.popBackStack() }
                    )
                }

                // 3A-27: єдиний маршрут «detailed_log». Дублі
                // «detailed_log?date={date}» і «detailed_log/{date}» конкурували за
                // зіставлення і давали неоднозначний back-стек.
                composable(
                    route = Screen.DetailedLog.route,
                    enterTransition = {
                        slideInVertically(
                            initialOffsetY = { fullHeight -> fullHeight / 4 },
                            animationSpec = tween(durationMillis = 280, easing = FastOutSlowInEasing)
                        ) + fadeIn(animationSpec = tween(durationMillis = 220))
                    },
                    exitTransition = {
                        slideOutVertically(
                            targetOffsetY = { fullHeight -> fullHeight / 4 },
                            animationSpec = tween(durationMillis = 220, easing = FastOutLinearInEasing)
                        ) + fadeOut(animationSpec = tween(durationMillis = 180))
                    }
                ) { backStackEntry ->
                    renderDetailedLog(backStackEntry)
                }
            }
        }
    }

    // Діалог "Керування акаунтом"
    if (showAccountDialog) {
        AccountManagementDialog(
            userAccount = currentUserAccount,
            partnerAccount = partnerAccount,
            pairingViewModel = pairingViewModel,
            fallbackInviteCode = currentInviteCode,
            settingsManager = settingsManager,
            allEntries = dashboardUiState.allDocs,
            repository = repository,
            onDismiss = { showAccountDialog = false },
            onSignOut = {
                scope.launch {
                    authViewModel.signOut()
                }
            }
        )
    }

    // Діалог "Приватність" (шлюз шерингу та режим тиші)
    if (showPrivacyDialog) {
        // 3B-04: Emergency Mute живе в серверній шкалі часу. Якщо реалізація
        // підтримує ServerTimeProvider — використовуємо її, інакше локальний годинник.
        val serverTimeProvider = (repository as? com.bileneret.cycletracker.data.FirebaseRepositoryImpl)
            ?.serverTimeProvider
        PrivacyManagementDialog(
            userAccount = currentUserAccount,
            pairingViewModel = pairingViewModel,
            currentServerTimeMillis = {
                serverTimeProvider?.currentServerTimeMillis() ?: System.currentTimeMillis()
            },
            onDismiss = { showPrivacyDialog = false }
        )
    }

}

@Composable
private fun DrawerNavRow(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    subtitle: String? = null,
    isDestructive: Boolean = false,
    trailing: @Composable (() -> Unit)? = null
) {
    val containerBg = if (selected) FollicularSage.copy(alpha = 0.15f) else Color.Transparent
    val iconTint = when {
        isDestructive -> MaterialTheme.colorScheme.error
        selected -> FollicularSageAccent
        else -> Color(0xFF8B949E)
    }
    val textColor = when {
        isDestructive -> MaterialTheme.colorScheme.error
        selected -> FloTextPrimary
        else -> Color(0xFFC9D1D9)
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 2.dp)
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick),
        color = containerBg,
        shape = RoundedCornerShape(8.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = if (subtitle != null) 8.dp else 11.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .width(3.dp)
                    .height(if (subtitle != null) 30.dp else 20.dp)
                    .background(
                        color = if (selected) FollicularSageAccent else Color.Transparent,
                        shape = RoundedCornerShape(1.5.dp)
                    )
            )
            Spacer(modifier = Modifier.width(13.dp))
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(20.dp)
            )
            Spacer(modifier = Modifier.width(16.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = label,
                    color = textColor,
                    fontSize = 14.sp,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        color = Color(0xFF8B949E),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Normal
                    )
                }
            }
            if (trailing != null) {
                trailing()
                Spacer(modifier = Modifier.width(12.dp))
            }
        }
    }
}
