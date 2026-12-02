package com.bileneret.cycletracker

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.res.stringResource
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import com.bileneret.cycletracker.data.FirebaseRepositoryImpl
import com.bileneret.cycletracker.data.SessionManager
import com.bileneret.cycletracker.data.SettingsManager
import com.bileneret.cycletracker.services.NotificationService
import com.bileneret.cycletracker.services.PhasePredictor
import kotlinx.coroutines.Dispatchers
import com.bileneret.cycletracker.ui.AppNavigation
import com.bileneret.cycletracker.viewmodel.AccountViewModel
import com.bileneret.cycletracker.viewmodel.AuthViewModel
import com.bileneret.cycletracker.viewmodel.DashboardViewModel
import com.bileneret.cycletracker.viewmodel.DetailedLogViewModel
import com.bileneret.cycletracker.viewmodel.PairingViewModel
import com.bileneret.cycletracker.viewmodel.PartnerViewModel
import com.bileneret.cycletracker.viewmodel.TrendsViewModel
import com.bileneret.cycletracker.ui.theme.CycleTrackerTheme
import com.bileneret.cycletracker.data.CycleRepository
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

class MainActivity : FragmentActivity() {

    // Стан біометричного блокування (із захистом від гонки холодного старту)
    private var isUnlocked by mutableStateOf(false)
    private var isBiometricConfigured by mutableStateOf(false)
    private var isBiometricStateLoaded by mutableStateOf(false)
    private var isPromptShowing = false

    // 3A-09/3A-22: причина, через яку захист не може бути перевірено.
    // Поки вона є, застосунок залишається ЗАБЛОКОВАНИМ (fail-closed, без мовчазного входу).
    private var appLockError by mutableStateOf<String?>(null)

    // Цільовий екран навігації із системного push-сповіщення або будильника БТТ
    private var targetDestination by mutableStateOf<String?>(null)

    // Лаунчер запиту дозволу на надсилання сповіщень для Android 13+ (API 33+)
    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { _ ->
        // Результат запиту дозволу
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        // 3A-10: медичні дані не повинні світитися в прев'ю «Нещодавніх застосунків».
        // Прапорець знімається лише коли AppLock вимкнено І екран розблоковано.
        updateSecureFlag()

        // Обробка переходу з push-сповіщення / будильника під час холодного старту
        handleNotificationIntent(intent)

        // 3A-01: після смерті процесу біометрія має запитуватися заново.
        // Під час зміни конфігурації `isChangingConfigurations` у новому екземплярі Activity
        // завжди `false`, тому факт розблокування переносимо process-scoped прапорцем.
        // У Bundle стан розблокування не пишемо: після смерті процесу прапорець у новому
        // процесі гарантовано `false`, і застосунок знову вимагає біометрію.
        val preserveUnlock = unlockedAcrossConfigChange
        unlockedAcrossConfigChange = false
        isUnlocked = preserveUnlock

        // Створюємо канали сповіщень
        NotificationService.createNotificationChannels(this)
        com.bileneret.cycletracker.services.BbtReminderScheduler.createNotificationChannel(this)
        com.bileneret.cycletracker.services.BbtReminderScheduler.scheduleNextReminder(this)

        // Запитуємо дозволи на сповіщення для Android 13+
        requestNotificationPermission()

        // Ініціалізуємо FirebaseApp за наявності google-services.json
        if (com.google.firebase.FirebaseApp.getApps(this).isEmpty()) {
            runCatching { com.google.firebase.FirebaseApp.initializeApp(this) }
        }

        // Ініціалізуємо потокобезпечні синглтони рівня процесу (захист від Split-Brain і витоку CoroutineScope при повороті екрана)
        val settingsManager = getSettingsManager(applicationContext)
        val sessionManager = getSessionManager(applicationContext)
        val database = com.bileneret.cycletracker.data.local.CycleDatabase.getDatabase(applicationContext)
        val cycleDao = database.cycleDao()
        val repository = getRepository(applicationContext)
        val predictor = getPredictor()

        // Синхронізуємо актуальний FCM-токен для поточного користувача
        repository.syncCurrentFcmToken()


        // Підписуємося на security-прапорець App Lock. SEC-01: помилка читання DataStore
        // не повинна знімати блокування — трактуємо її як «захист увімкнено» (fail-closed).
        lifecycleScope.launch {
            settingsManager.appLockState.collectLatest { state ->
                when (state) {
                    is com.bileneret.cycletracker.data.AppLockState.Available -> {
                        isBiometricConfigured = state.isEnabled
                        if (!state.isEnabled) {
                            isUnlocked = true
                        }
                    }
                    com.bileneret.cycletracker.data.AppLockState.Unavailable -> {
                        android.util.Log.w(
                            "MainActivity",
                            "App Lock state unavailable; keeping the app locked (fail-closed)"
                        )
                        isBiometricConfigured = true
                        isUnlocked = false
                    }
                }
                isBiometricStateLoaded = true
                updateSecureFlag()
            }
        }

        // Плануємо щоденну перевірку прогнозу циклу для нагадувань (AlarmManager)
        com.bileneret.cycletracker.services.CycleReminderScheduler.scheduleDailyReminder(applicationContext)
        com.bileneret.cycletracker.services.CocPillReminderScheduler.scheduleDailyCocReminder(applicationContext)

        // Створюємо фабрику для передавання залежностей у ViewModel
        val viewModelFactory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return when {
                    modelClass.isAssignableFrom(AuthViewModel::class.java) -> {
                        AuthViewModel(settingsManager, repository) as T
                    }
                    modelClass.isAssignableFrom(PairingViewModel::class.java) -> {
                        PairingViewModel(repository, settingsManager) as T
                    }
                    modelClass.isAssignableFrom(DashboardViewModel::class.java) -> {
                        DashboardViewModel(repository, predictor, settingsManager, cycleDao) as T
                    }
                    modelClass.isAssignableFrom(PartnerViewModel::class.java) -> {
                        PartnerViewModel(repository, predictor, settingsManager = settingsManager) as T
                    }
                    modelClass.isAssignableFrom(DetailedLogViewModel::class.java) -> {
                        DetailedLogViewModel(cycleDao, repository, null, settingsManager, applicationContext) as T
                    }
                    modelClass.isAssignableFrom(TrendsViewModel::class.java) -> {
                        val cycleRepo = CycleRepository(cycleDao)
                        TrendsViewModel(cycleRepo, predictor) as T
                    }
                    modelClass.isAssignableFrom(AccountViewModel::class.java) -> {
                        AccountViewModel(application, settingsManager, repository) as T
                    }
                    else -> throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
                }
            }
        }

        val authViewModel = ViewModelProvider(this, viewModelFactory)[AuthViewModel::class.java]
        val pairingViewModel = ViewModelProvider(this, viewModelFactory)[PairingViewModel::class.java]
        val dashboardViewModel = ViewModelProvider(this, viewModelFactory)[DashboardViewModel::class.java]
        val partnerViewModel = ViewModelProvider(this, viewModelFactory)[PartnerViewModel::class.java]
        val detailedLogViewModel = ViewModelProvider(this, viewModelFactory)[DetailedLogViewModel::class.java]
        val trendsViewModel = ViewModelProvider(this, viewModelFactory)[TrendsViewModel::class.java]

        setContent {
            CycleTrackerTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    if (!isBiometricStateLoaded) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color(0xFF0D0D12))
                        )
                    } else if (isBiometricConfigured && !isUnlocked) {
                        AppLockScreen(
                            onUnlockClick = { showBiometricPrompt() },
                            errorMessage = appLockError,
                            onExit = { finish() }
                        )
                    } else {
                        AppNavigation(
                            authViewModel = authViewModel,
                            pairingViewModel = pairingViewModel,
                            dashboardViewModel = dashboardViewModel,
                            partnerViewModel = partnerViewModel,
                            settingsManager = settingsManager,
                            repository = repository,
                            detailedLogViewModel = detailedLogViewModel,
                            trendsViewModel = trendsViewModel,
                            targetDestination = targetDestination,
                            onTargetDestinationConsumed = { targetDestination = null }
                        )
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleNotificationIntent(intent)
    }

    private fun handleNotificationIntent(intent: Intent?) {
        // 3A-26: MainActivity експортована, тому приймаємо лише відомі destinations.
        // 3A-11: приводимо до канонічного вигляду (PARTNER_DASHBOARD -> partner_dashboard).
        val destination = normalizeNavigationDestination(intent?.getStringExtra(EXTRA_NAVIGATE_TO))
        val navDestination = normalizeNavigationDestination(intent?.getStringExtra("nav_destination"))
        val resolvedDestination = destination ?: navDestination
        if (resolvedDestination != null) {
            targetDestination = resolvedDestination
            intent?.removeExtra(EXTRA_NAVIGATE_TO)
            intent?.removeExtra("nav_destination")
        }
    }

    private fun normalizeNavigationDestination(raw: String?): String? {
        return when (raw?.trim()?.uppercase()) {
            NAV_TARGET_DETAILED_LOG -> NAV_TARGET_DETAILED_LOG
            "PARTNER_DASHBOARD", "PARTNER_DASHBOARD_SCREEN" -> "partner_dashboard"
            "PARTNER_SETTINGS" -> "partner_settings"
            else -> null
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        // C3: Bundle переживає смерть процесу, тому стан розблокування в нього
        // не пишемо. Лише під час повороту (isChangingConfigurations) піднімаємо
        // process-scoped прапорець, який живе рівно один цикл перестворення Activity.
        if (isChangingConfigurations && isUnlocked) {
            unlockedAcrossConfigChange = true
        }
    }

    companion object {
        const val EXTRA_NAVIGATE_TO = "NAVIGATE_TO"
        const val NAV_TARGET_DETAILED_LOG = "DETAILED_LOG"

        /**
         * C3: process-scoped перенесення розблокування через поворот екрана.
         * `isChangingConfigurations` у новому екземплярі Activity завжди `false`,
         * тому без цього прапорця кожен поворот знову замикав застосунок.
         * Прапорець не серіалізується, тому після смерті процесу він дорівнює `false`.
         */
        @Volatile
        private var unlockedAcrossConfigChange = false

        // Пільговий період перед повторним блокуванням (1 хвилина) під час згортання застосунку
        private const val LOCK_GRACE_PERIOD_MS = 60_000L

        // 3A-17: монотонний годинник процесу. Настінний час користувач може відкотити,
        // продовжуючи розблокування; elapsedRealtime від цього не залежить.
        private var lastBackgroundElapsedRealtime = 0L

        @Volatile
        private var sharedSessionManager: SessionManager? = null

        @Volatile
        private var sharedSettingsManager: SettingsManager? = null

        @Volatile
        private var sharedRepository: FirebaseRepositoryImpl? = null

        @Volatile
        private var sharedPredictor: PhasePredictor? = null

        fun getSessionManager(context: android.content.Context): SessionManager = com.bileneret.cycletracker.data.AppCoroutineScope.getSessionManager(context)

        fun getSettingsManager(context: android.content.Context): SettingsManager = com.bileneret.cycletracker.data.AppCoroutineScope.getSettingsManager(context)

        fun getRepository(context: android.content.Context): FirebaseRepositoryImpl = com.bileneret.cycletracker.data.AppCoroutineScope.getRepository(context)

        fun getPredictor(): PhasePredictor {
            return sharedPredictor ?: synchronized(this) {
                sharedPredictor ?: PhasePredictor().also {
                    sharedPredictor = it
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (isBiometricConfigured) {
            if (isUnlocked) {
                // Якщо екран було розблоковано, перевіряємо, чи не минув пільговий період (1 хвилина)
                val nowElapsed = SystemClock.elapsedRealtime()
                if (lastBackgroundElapsedRealtime > 0L &&
                    nowElapsed - lastBackgroundElapsedRealtime > LOCK_GRACE_PERIOD_MS
                ) {
                    isUnlocked = false
                    updateSecureFlag()
                    showBiometricPrompt()
                }
            } else {
                showBiometricPrompt()
            }
        }
    }

    override fun onStop() {
        super.onStop()
        // Якщо Activity перестворюється через зміну конфігурації (поворот екрана),
        // це НЕ вихід у фон, тому блокування й часову позначку не зводимо
        if (!isChangingConfigurations && isBiometricConfigured && isUnlocked) {
            lastBackgroundElapsedRealtime = SystemClock.elapsedRealtime()
        }
    }

    /**
     * 3A-10: FLAG_SECURE при увімкненому AppLock або поки екран заблоковано.
     * Дані не потрапляють у прев'ю «Нещодавніх» і в скриншоти/запис екрана.
     */
    private fun updateSecureFlag() {
        val shouldSecure = isBiometricConfigured || !isUnlocked
        if (shouldSecure) {
            window.setFlags(
                WindowManager.LayoutParams.FLAG_SECURE,
                WindowManager.LayoutParams.FLAG_SECURE
            )
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }

    /**
     * 3A-22: на API 28–29 комбінація BIOMETRIC_STRONG | DEVICE_CREDENTIAL у
     * `setAllowedAuthenticators` може кинути IllegalArgumentException і «замкнути»
     * екран. На старих API використовуємо лише біометрію, а PIN/графічний ключ —
     * через `setDeviceCredentialAllowed` (API 29) або системний keyguard.
     */
    private fun canAuthenticateCompat(): Int {
        val manager = BiometricManager.from(this)
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            manager.canAuthenticate(
                BiometricManager.Authenticators.BIOMETRIC_STRONG or
                    BiometricManager.Authenticators.DEVICE_CREDENTIAL
            )
        } else {
            val biometricOnly = manager.canAuthenticate(
                BiometricManager.Authenticators.BIOMETRIC_STRONG
            )
            if (biometricOnly == BiometricManager.BIOMETRIC_SUCCESS) {
                biometricOnly
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && isDeviceSecure()) {
                // API 29: біометрію не налаштовано, але PIN/графічний ключ є.
                BiometricManager.BIOMETRIC_SUCCESS
            } else {
                biometricOnly
            }
        }
    }

    private fun isDeviceSecure(): Boolean {
        val keyguardManager =
            getSystemService(android.content.Context.KEYGUARD_SERVICE) as? android.app.KeyguardManager
        return keyguardManager?.isDeviceSecure == true
    }

    private fun buildAppLockPromptInfo(title: String, subtitle: String): BiometricPrompt.PromptInfo {
        val builder = BiometricPrompt.PromptInfo.Builder()
            .setTitle(title)
            .setSubtitle(subtitle)
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            builder.setAllowedAuthenticators(
                BiometricManager.Authenticators.BIOMETRIC_STRONG or
                    BiometricManager.Authenticators.DEVICE_CREDENTIAL
            ).build()
        } else {
            builder.setDeviceCredentialAllowed(true).build()
        }
    }

    private fun showBiometricPrompt() {
        if (!isBiometricConfigured || isUnlocked || isPromptShowing) return

        val canAuth = canAuthenticateCompat()
        if (canAuth != BiometricManager.BIOMETRIC_SUCCESS) {
            // 3A-09: fail-closed. Якщо біометрію/PIN видалено в системі, мовчки відкривати
            // застосунок не можна — показуємо причину й залишаємося на екрані блокування.
            isPromptShowing = false
            appLockError = when (canAuth) {
                BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED ->
                    "Біометрію та PIN-код видалено на пристрої. Налаштуйте блокування екрана в налаштуваннях Android і відкрийте застосунок знову."
                BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE ->
                    "На пристрої немає датчика біометрії. Захист застосунку не може бути перевірено."
                BiometricManager.BIOMETRIC_ERROR_UNSUPPORTED ->
                    "Біометрична автентифікація не підтримується на цьому пристрої."
                BiometricManager.BIOMETRIC_ERROR_HW_UNAVAILABLE ->
                    "Датчик біометрії тимчасово недоступний. Спробуйте пізніше."
                else ->
                    "Не вдалося запустити перевірку особи. Налаштуйте біометрію або PIN-код у системі."
            }
            return
        }

        appLockError = null
        isPromptShowing = true
        val executor = ContextCompat.getMainExecutor(this)
        val promptInfo = buildAppLockPromptInfo(
            getString(R.string.app_lock_title),
            getString(R.string.app_lock_desc)
        )

        val biometricPrompt = BiometricPrompt(this, executor, object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                super.onAuthenticationSucceeded(result)
                isPromptShowing = false
                appLockError = null
                isUnlocked = true
                lastBackgroundElapsedRealtime = 0L
                updateSecureFlag()
            }

            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                super.onAuthenticationError(errorCode, errString)
                isPromptShowing = false
                // Користувач скасував або сталася помилка — екран залишається заблокованим
            }

            override fun onAuthenticationFailed() {
                super.onAuthenticationFailed()
                // Палець не збігся
            }
        })

        try {
            biometricPrompt.authenticate(promptInfo)
        } catch (e: Exception) {
            android.util.Log.w("MainActivity", "Failed to launch BiometricPrompt: ${e.message}")
            isPromptShowing = false
            appLockError = "Не вдалося відкрити вікно перевірки особи. Спробуйте ще раз."
        }
    }

    private fun requestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val permissionStatus = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            )
            if (permissionStatus != PackageManager.PERMISSION_GRANTED) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }
}

/**
 * Екран блокування застосунку при увімкненій біометрії.
 */
@Composable
fun AppLockScreen(
    onUnlockClick: () -> Unit,
    errorMessage: String? = null,
    onExit: () -> Unit = {}
) {
    // Негайний запуск біометричного сканера (UX банківських застосунків).
    // Якщо захист неможливо перевірити (помилка), сканер повторно не нав'язуємо.
    LaunchedEffect(Unit) {
        if (errorMessage == null) {
            onUnlockClick()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0D0D12)),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.padding(32.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(92.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF22222E)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Lock,
                    contentDescription = "Замок",
                    tint = Color(0xFFEF5350),
                    modifier = Modifier.size(48.dp)
                )
            }

            Spacer(modifier = Modifier.height(24.dp))

            Text(
                text = stringResource(R.string.app_lock_title),
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                color = Color(0xFFF5F5F7)
            )

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = stringResource(R.string.app_lock_desc),
                fontSize = 14.sp,
                color = Color(0xFF9E9EB0),
                textAlign = TextAlign.Center
            )

            if (errorMessage != null) {
                Spacer(modifier = Modifier.height(16.dp))
                Text(
                    text = errorMessage,
                    fontSize = 12.sp,
                    color = Color(0xFFEF5350),
                    textAlign = TextAlign.Center
                )
            }

            Spacer(modifier = Modifier.height(32.dp))

            Button(
                onClick = onUnlockClick,
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color(0xFFEF5350),
                    contentColor = Color.White
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Fingerprint,
                    contentDescription = null,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = stringResource(R.string.app_lock_btn),
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            // 3A-09/3A-22: якщо захист не можна перевірити, користувач не замкнений у застосунку.
            if (errorMessage != null) {
                Spacer(modifier = Modifier.height(12.dp))
                TextButton(onClick = onExit) {
                    Text(
                        text = "Вийти із застосунку",
                        fontSize = 14.sp,
                        color = Color(0xFF9E9EB0)
                    )
                }
            }
        }
    }
}