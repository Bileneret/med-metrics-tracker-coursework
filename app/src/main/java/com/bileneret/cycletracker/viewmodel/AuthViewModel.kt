package com.bileneret.cycletracker.viewmodel

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.util.Log
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bileneret.cycletracker.R
import com.bileneret.cycletracker.data.AppCoroutineScope
import com.bileneret.cycletracker.data.FirebaseRepository
import com.bileneret.cycletracker.data.GHOST_USER_EMAIL
import com.bileneret.cycletracker.data.GHOST_USER_UID
import com.bileneret.cycletracker.data.SessionManager
import com.bileneret.cycletracker.data.SettingsManager
import com.bileneret.cycletracker.data.UserAccount
import com.bileneret.cycletracker.data.UserRole
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.auth.EmailAuthProvider
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthRecentLoginRequiredException
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.OAuthProvider
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Стани процесу автентифікації.
 */
sealed interface AuthUiState {
    object Idle : AuthUiState
    object Loading : AuthUiState
    data class Success(val userId: String, val email: String) : AuthUiState
    data class Error(val message: String) : AuthUiState
}

/**
 * ViewModel керування авторизацією (Email/Password і Google через сучасний Credential Manager API).
 * Уся сесійна інформація персистентно зберігається через SettingsManager.
 */
class AuthViewModel(
    private val settingsManager: SettingsManager,
    private val repository: FirebaseRepository? = null,
    private val firebaseAuth: FirebaseAuth? = runCatching { FirebaseAuth.getInstance() }.getOrNull(),
    private val sessionManager: SessionManager? = null
) : ViewModel() {

    private fun resolveSessionManager(): SessionManager? =
        sessionManager ?: runCatching { AppCoroutineScope.getSessionManager(settingsManager.context) }.getOrNull()

    private val _uiState = MutableStateFlow<AuthUiState>(AuthUiState.Idle)
    val uiState: StateFlow<AuthUiState> = _uiState.asStateFlow()

    init {
        checkSessionValidity()
    }

    /**
     * Перевіряє чинність поточної сесії на сервері Firebase Auth.
     * Якщо акаунт було видалено в консолі Firebase або він не авторизований,
     * локальна сесія автоматично скидається, повертаючи користувача на екран входу.
     */
    fun checkSessionValidity() {
        viewModelScope.launch {
            val user = firebaseAuth?.currentUser
            if (user == null) {
                clearAbandonedCloudSession()
            } else {
                try {
                    withTimeoutOrNull(5_000L) {
                        user.reload().await()
                    }
                    handleSuccessfulAuth(user)
                } catch (e: Exception) {
                    Log.w("AuthViewModel", "Сесія користувача недійсна або помилка мережі: ${e.message}")
                    if (e is com.google.firebase.FirebaseNetworkException) {
                        Log.w("AuthViewModel", "Офлайн-режим: вхід без оновлення токена Firebase")
                        handleSuccessfulAuth(user)
                    } else {
                        firebaseAuth?.signOut()
                        settingsManager.clearSession()
                        _uiState.value = AuthUiState.Idle
                    }
                }
            }
        }
    }

    /**
     * 3A-20: сесія Firebase зникла (акаунт видалено в консолі, токен відкликано).
     * Якщо на пристрої залишався хмарний користувач, його медичні дані потрібно стерти,
     * інакше вони дістануться наступному акаунту. Ghost-профіль не чіпаємо.
     */
    private suspend fun clearAbandonedCloudSession() {
        val storedUid = settingsManager.userId.firstOrNull()
        val hasAbandonedCloudSession =
            firebaseAuth != null && !storedUid.isNullOrBlank() && storedUid != GHOST_USER_UID

        if (hasAbandonedCloudSession) {
            Log.w("AuthViewModel", "Хмарна сесія відсутня — очищаємо локальні дані попереднього uid")
            AppCoroutineScope.cancelAccountScopedWork()
            runCatching { repository?.wipeAllLocalData() }
                .onFailure { Log.e("AuthViewModel", "Не вдалося очистити дані покинутої сесії", it) }
            settingsManager.clearSession()
            return
        }

        // 3A-03: активний явний Ghost-режим не потребує Firebase Auth — зберігаємо сесію під час перезапуску.
        val isGhostActive = withContext(Dispatchers.IO) {
            val sm = resolveSessionManager()
            sm?.isExplicitGhostMode() == true && sm.getGhostProfile() != null
        }
        if (isGhostActive) {
            settingsManager.saveSession(userId = GHOST_USER_UID, email = GHOST_USER_EMAIL, pairId = "")
            settingsManager.setOnboardingCompleted(true)
            return
        }

        settingsManager.clearSession()
    }

    /**
     * Єдина обробка успішної автентифікації:
     * 1. Безпечно опитує хмару з таймаутом 5000 мс.
     * 2. За відсутності профілю (чиста інсталяція) атомарно ініціалізує локальний UserAccount у репозиторії та DataStore.
     * 3. Гарантовано переводить _uiState в AuthUiState.Success.
     */
    private suspend fun handleSuccessfulAuth(user: FirebaseUser) {
        val uid = user.uid
        val email = user.email.orEmpty()
        val displayName = user.displayName?.takeIf { it.isNotBlank() } ?: "Користувач"
        val lastKnownUid = settingsManager.lastKnownUserId.firstOrNull()

        // SESS-01/DATA-02: на пристрої авторизується інший uid — скидаємо весь account-scoped
        // стан ДО читання профілю, щоб pairId/меддані попереднього акаунта не просочилися.
        if (!lastKnownUid.isNullOrBlank() && lastKnownUid != uid) {
            resetAccountScopedStateForUserSwitch()
        }

        // 3A-02: відрізняємо «профілю немає» (success(null)) від «прочитати не вдалося» (failure).
        val cloudResult = readCloudAccount(uid)
        val cloudVerified = cloudResult.isSuccess
        var account: UserAccount? = cloudResult.getOrNull()

        if (!cloudVerified) {
            // Офлайн: довіряємо лише локальному кешу, у хмару нічого не пишемо.
            account = repository?.getUserAccountLocal(uid)
            if (account == null) {
                Log.w("AuthViewModel", "Профіль $uid недоступний: хмару не прочитано, локального кешу немає")
                _uiState.value = AuthUiState.Error(
                    "Не вдалося завантажити профіль. Перевірте з'єднання та повторіть вхід."
                )
                return
            }
            Log.d("AuthViewModel", "Офлайн-вхід за локальним профілем $uid")
        } else if (account == null) {
            // Профіль підтверджено відсутній: створюємо документ транзакційно,
            // щоб не перезаписати профіль, який з'явився з іншого пристрою.
            val defaultAccount = buildDefaultAccount(user, displayName)
            val createResult = repository?.createUserAccountIfAbsent(defaultAccount)
            if (createResult?.isFailure == true) {
                Log.e(
                    "AuthViewModel",
                    "Не вдалося створити профіль $uid",
                    createResult.exceptionOrNull()
                )
                _uiState.value = AuthUiState.Error("Не вдалося створити профіль. Повторіть вхід.")
                return
            }
            if (createResult?.getOrNull() == false) {
                account = readCloudAccount(uid).getOrNull()
                    ?: repository?.getUserAccountLocal(uid)
            }
            if (account == null) account = defaultAccount
        }

        val resolvedAccount = account ?: buildDefaultAccount(user, displayName)

        settingsManager.setLastKnownUserId(uid)
        settingsManager.saveSession(
            userId = uid,
            email = email,
            pairId = resolvedAccount.pairId.orEmpty()
        )

        if (resolvedAccount.isOnboardingCompleted) {
            settingsManager.saveUserProfile(
                role = resolvedAccount.userRole,
                firstName = resolvedAccount.firstName.ifBlank { displayName },
                lastName = resolvedAccount.lastName,
                avatarUri = resolvedAccount.avatarUri.ifBlank { user.photoUrl?.toString().orEmpty() },
                inviteCode = resolvedAccount.inviteCode,
                pairId = resolvedAccount.pairId.orEmpty(),
                isOnboardingCompleted = true
            )
            settingsManager.setOnboardingCompleted(true)
            if (!resolvedAccount.pairId.isNullOrBlank()) {
                settingsManager.updatePairId(resolvedAccount.pairId!!)
            } else if (cloudVerified) {
                // SESS-01: хмара підтвердила, що пари немає (наприклад, розрив з іншого пристрою) —
                // не залишаємо в DataStore pairId попередньої пари.
                settingsManager.updatePairId("")
            }
            // 3A-02: профіль лише кешуємо локально — вхід не повинен перезаписувати хмару.
            repository?.cacheUserAccountLocal(resolvedAccount)
            Log.d("AuthViewModel", "Профіль $uid відновлено, онбординг завершено")
        } else {
            settingsManager.saveUserProfile(
                role = resolvedAccount.userRole,
                firstName = resolvedAccount.firstName,
                lastName = resolvedAccount.lastName,
                avatarUri = resolvedAccount.avatarUri,
                inviteCode = resolvedAccount.inviteCode,
                pairId = "",
                isOnboardingCompleted = false
            )
            settingsManager.setOnboardingCompleted(false)
            repository?.cacheUserAccountLocal(resolvedAccount)
            Log.d("AuthViewModel", "Локальний профіль $uid ініціалізовано, перехід на онбординг")
        }

        repository?.syncCurrentFcmToken()
        _uiState.value = AuthUiState.Success(userId = uid, email = email)
    }

    /**
     * Читає профіль із хмари з таймаутом. `Result.failure` означає, що достовірно
     * визначити наявність документа не вдалося (офлайн/таймаут/правила).
     */
    private suspend fun readCloudAccount(uid: String): Result<UserAccount?> {
        val repo = repository
            ?: return Result.failure(IllegalStateException("Repository недоступний"))
        return try {
            withTimeoutOrNull(5_000L) {
                repo.getUserAccountFromCloud(uid)
            } ?: Result.failure(java.util.concurrent.TimeoutException("Таймаут читання профілю"))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("AuthViewModel", "Помилка отримання профілю з хмари: ${e.message}")
            Result.failure(e)
        }
    }

    private fun buildDefaultAccount(user: FirebaseUser, displayName: String): UserAccount {
        return UserAccount(
            uid = user.uid,
            email = user.email.orEmpty(),
            role = UserRole.GIRL.name,
            firstName = displayName,
            lastName = "",
            avatarUri = user.photoUrl?.toString().orEmpty(),
            pairId = null,
            isOnboardingCompleted = false
        )
    }

    /**
     * SESS-01: скидання сесії, медичних прапорців і локальних даних під час зміни uid на пристрої.
     */
    private suspend fun resetAccountScopedStateForUserSwitch() {
        AppCoroutineScope.cancelAccountScopedWork()
        runCatching { repository?.wipeAllLocalData() }
            .onFailure { Log.e("AuthViewModel", "Не вдалося очистити дані попереднього акаунта", it) }
        runCatching { AppCoroutineScope.getSessionManager(settingsManager.context).setGhostMode(false) }
            .onFailure { Log.w("AuthViewModel", "Не вдалося скинути Ghost-режим: ${it.message}") }
        settingsManager.clearSession()
    }

    /**
     * Вхід за Email і паролем через Firebase Auth.
     */
    fun signInWithEmail(email: String, password: String) {
        // 3B-11: другий паралельний вхід (таб, ImeAction.Done, подвійний тап) ігноруємо,
        // поки перший запит ще виконується.
        if (_uiState.value is AuthUiState.Loading) return
        val trimmedEmail = email.trim()
        if (trimmedEmail.isBlank() || password.isBlank()) {
            _uiState.value = AuthUiState.Error("Заповніть Email і пароль")
            return
        }

        val auth = firebaseAuth
        if (auth == null) {
            _uiState.value = AuthUiState.Error("Firebase не ініціалізовано. Перевірте конфігурацію проєкту.")
            return
        }

        viewModelScope.launch {
            _uiState.value = AuthUiState.Loading
            try {
                val result = withTimeout(10_000L) {
                    auth.signInWithEmailAndPassword(trimmedEmail, password).await()
                }
                val user = result.user
                if (user != null) {
                    handleSuccessfulAuth(user)
                } else {
                    _uiState.value = AuthUiState.Error("Не вдалося отримати дані користувача")
                }
            } catch (e: Exception) {
                _uiState.value = AuthUiState.Error(e.localizedMessage ?: "Помилка входу в систему")
            } finally {
                if (_uiState.value is AuthUiState.Loading) {
                    val u = auth.currentUser
                    if (u != null) {
                        _uiState.value = AuthUiState.Success(u.uid, u.email.orEmpty())
                    } else {
                        _uiState.value = AuthUiState.Idle
                    }
                }
            }
        }
    }

    /**
     * Реєстрація нового акаунта за Email і паролем через Firebase Auth.
     */
    fun signUpWithEmail(email: String, password: String) {
        // 3B-11: повторна реєстрація під час активного запиту заборонена.
        if (_uiState.value is AuthUiState.Loading) return
        val trimmedEmail = email.trim()
        if (trimmedEmail.isBlank() || password.isBlank()) {
            _uiState.value = AuthUiState.Error("Заповніть Email і пароль")
            return
        }

        if (password.length < 6) {
            _uiState.value = AuthUiState.Error("Пароль має містити щонайменше 6 символів")
            return
        }

        val auth = firebaseAuth
        if (auth == null) {
            _uiState.value = AuthUiState.Error("Firebase не ініціалізовано. Перевірте конфігурацію проєкту.")
            return
        }

        viewModelScope.launch {
            _uiState.value = AuthUiState.Loading
            try {
                val result = withTimeout(10_000L) {
                    auth.createUserWithEmailAndPassword(trimmedEmail, password).await()
                }
                val user = result.user
                if (user != null) {
                    handleSuccessfulAuth(user)
                } else {
                    _uiState.value = AuthUiState.Error("Не вдалося створити обліковий запис")
                }
            } catch (e: Exception) {
                _uiState.value = AuthUiState.Error(e.localizedMessage ?: "Помилка під час реєстрації")
            } finally {
                if (_uiState.value is AuthUiState.Loading) {
                    val u = auth.currentUser
                    if (u != null) {
                        _uiState.value = AuthUiState.Success(u.uid, u.email.orEmpty())
                    } else {
                        _uiState.value = AuthUiState.Idle
                    }
                }
            }
        }
    }

    /**
     * Вхід через Google з використанням сучасного Credential Manager API і GetSignInWithGoogleOption.
     * Містить захист від зависання на HyperOS/MIUI та резервний OAuth-провайдер.
     */
    fun signInWithGoogle(context: Context) {
        val auth = firebaseAuth
        if (auth == null) {
            _uiState.value = AuthUiState.Error("Firebase не ініціалізовано. Додайте google-services.json.")
            return
        }

        val activity = context.findActivity()
        if (activity == null) {
            _uiState.value = AuthUiState.Error("Не вдалося отримати Activity для виклику діалогу Google")
            return
        }

        viewModelScope.launch {
            _uiState.value = AuthUiState.Loading
            var fallbackLaunched = false
            try {
                val serverClientId = context.getString(R.string.default_web_client_id)
                Log.d("AuthViewModel", "Запуск Google Sign-In. ServerClientId: $serverClientId")

                val credentialManager = CredentialManager.create(activity)

                // GetSignInWithGoogleOption спеціально створений для кліку по кнопці "Sign in with Google"
                val signInWithGoogleOption = GetSignInWithGoogleOption.Builder(serverClientId)
                    .build()

                val request = GetCredentialRequest.Builder()
                    .addCredentialOption(signInWithGoogleOption)
                    .build()

                // Обмежуємо очікування таймаутом, щоб запобігти нескінченному спінеру на прошивках з OEM-блокуваннями
                val result = withTimeout(15_000L) {
                    credentialManager.getCredential(
                        context = activity,
                        request = request
                    )
                }

                val credential = result.credential
                if (credential is CustomCredential && credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                    val googleIdTokenCredential = GoogleIdTokenCredential.createFrom(credential.data)
                    val idToken = googleIdTokenCredential.idToken

                    val firebaseCredential = GoogleAuthProvider.getCredential(idToken, null)
                    val authResult = withTimeout(10_000L) {
                        auth.signInWithCredential(firebaseCredential).await()
                    }
                    val user = authResult.user

                    if (user != null) {
                        handleSuccessfulAuth(user)
                    } else {
                        _uiState.value = AuthUiState.Error("Помилка отримання профілю Google")
                    }
                } else {
                    _uiState.value = AuthUiState.Error("Непідтримуваний тип облікових даних Google")
                }
            } catch (e: GetCredentialCancellationException) {
                // Користувач закрив вікно вибору акаунта Google
                Log.d("AuthViewModel", "Google Sign-In скасовано користувачем")
                _uiState.value = AuthUiState.Idle
            } catch (e: TimeoutCancellationException) {
                Log.w("AuthViewModel", "Таймаут CredentialManager. Перемикання на надійний резервний вхід")
                fallbackLaunched = true
                signInWithGoogleProviderFallback(activity, auth)
            } catch (e: GetCredentialException) {
                Log.w("AuthViewModel", "Помилка CredentialManager: ${e.message}. Запуск резервного входу")
                fallbackLaunched = true
                signInWithGoogleProviderFallback(activity, auth)
            } catch (e: Exception) {
                Log.e("AuthViewModel", "Виняток під час входу Google", e)
                fallbackLaunched = true
                signInWithGoogleProviderFallback(activity, auth)
            } finally {
                if (!fallbackLaunched && _uiState.value is AuthUiState.Loading) {
                    val currentUser = auth.currentUser
                    if (currentUser != null) {
                        _uiState.value = AuthUiState.Success(currentUser.uid, currentUser.email.orEmpty())
                    } else {
                        _uiState.value = AuthUiState.Idle
                    }
                }
            }
        }
    }

    /**
     * Резервний метод входу Google через FirebaseAuth Activity Provider (на випадок збоїв Play Services на прошивках Xiaomi).
     */
    private fun signInWithGoogleProviderFallback(activity: Activity, auth: FirebaseAuth) {
        val provider = OAuthProvider.newBuilder("google.com").build()
        auth.startActivityForSignInWithProvider(activity, provider)
            .addOnSuccessListener { authResult ->
                val user = authResult.user
                if (user != null) {
                    viewModelScope.launch {
                        try {
                            handleSuccessfulAuth(user)
                        } catch (e: Exception) {
                            Log.e("AuthViewModel", "Помилка handleSuccessfulAuth у fallback", e)
                            _uiState.value = AuthUiState.Success(user.uid, user.email.orEmpty())
                        } finally {
                            if (_uiState.value is AuthUiState.Loading) {
                                _uiState.value = AuthUiState.Success(user.uid, user.email.orEmpty())
                            }
                        }
                    }
                } else {
                    _uiState.value = AuthUiState.Error("Не вдалося отримати користувача Google")
                }
            }
            .addOnFailureListener { e ->
                val msg = e.localizedMessage.orEmpty()
                if (msg.contains("canceled", ignoreCase = true) || msg.contains("cancelled", ignoreCase = true)) {
                    _uiState.value = AuthUiState.Idle
                } else {
                    _uiState.value = AuthUiState.Error(e.localizedMessage ?: "Помилка резервного входу Google")
                }
            }
    }

    /**
     * Вихід з акаунта (Sign Out): скидання Firebase Auth, скасування фонових задач попереднього
     * користувача й повний локальний wipe (3A-20 / DATA-02 / 3A-31).
     */
    fun signOut() {
        viewModelScope.launch {
            val ctx = settingsManager.context
            runCatching { firebaseAuth?.signOut() }
            AppCoroutineScope.cancelAccountScopedWork()
            runCatching { androidx.work.WorkManager.getInstance(ctx).cancelAllWork() }
            // C4: сповіщення й усі будильники попереднього користувача не повинні
            // переживати вихід (інакше наступний акаунт отримує чужі нагадування).
            cancelAllPendingReminders(ctx)
            runCatching { repository?.wipeAllLocalData() }
                .onFailure { Log.e("AuthViewModel", "signOut: не вдалося очистити локальні дані", it) }
            runCatching { AppCoroutineScope.getSessionManager(ctx).setGhostMode(false) }
                .onFailure { Log.w("AuthViewModel", "signOut: не вдалося скинути Ghost-режим: ${it.message}") }
            settingsManager.clearSession()
            _uiState.value = AuthUiState.Idle
        }
    }

    /**
     * Повне видалення акаунта користувача: хмара → Firebase Auth → локальні дані.
     *
     * 3B-03: другий шлях видалення (онбординг) більше не видаляє лише Auth-запис.
     * Дані Firestore видаляються до Auth-користувача, інакше правила Firestore уже не пустять клієнта.
     * Успіх повертається лише після підтвердженого хмарного очищення.
     */
    fun deleteCurrentAccount(
        password: String = "",
        onComplete: (Result<Unit>) -> Unit = {}
    ) {
        val user = firebaseAuth?.currentUser

        viewModelScope.launch {
            _uiState.value = AuthUiState.Loading
            try {
                if (user != null) {
                    reauthenticateBeforeDeletion(user, password)

                    val localProfile = repository?.getUserAccountLocal(user.uid)
                    val cloudResult = repository?.deleteAccountCloudData(
                        uid = user.uid,
                        pairId = localProfile?.pairId,
                        inviteCode = localProfile?.inviteCode
                    ) ?: Result.failure(IllegalStateException("Repository недоступний"))
                    cloudResult.getOrThrow()

                    user.delete().await()
                    Log.d("AuthViewModel", "Акаунт ${user.uid} видалено з Firebase Auth")
                } else {
                    val storedUid = settingsManager.userId.firstOrNull()
                    if (!storedUid.isNullOrBlank() && storedUid != GHOST_USER_UID) {
                        throw IllegalStateException(
                            "Сесія минула. Увійдіть в акаунт знову та повторіть видалення."
                        )
                    }
                }

                performFullLocalWipe()
                _uiState.value = AuthUiState.Idle
                onComplete(Result.success(Unit))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("AuthViewModel", "Помилка під час видалення акаунта", e)
                val message = mapAccountDeletionError(e)
                _uiState.value = AuthUiState.Error(message)
                onComplete(Result.failure(IllegalStateException(message, e)))
            }
        }
    }

    /**
     * Firebase вимагає «свіжий» вхід для видалення акаунта. Перевіряємо це до видалення даних,
     * щоб не залишити акаунт без профілю, але з живим Auth-записом.
     */
    private suspend fun reauthenticateBeforeDeletion(user: FirebaseUser, password: String) {
        if (password.isNotBlank()) {
            val email = user.email
                ?: throw IllegalStateException("Не вдалося визначити email для підтвердження видалення")
            user.reauthenticate(EmailAuthProvider.getCredential(email, password)).await()
            return
        }

        val lastSignIn = user.metadata?.lastSignInTimestamp ?: 0L
        if (System.currentTimeMillis() - lastSignIn > RECENT_LOGIN_WINDOW_MS) {
            throw IllegalStateException(
                "Сесія застаріла. Увійдіть в акаунт знову та повторіть видалення."
            )
        }
    }

    private suspend fun performFullLocalWipe() {
        val ctx = settingsManager.context
        AppCoroutineScope.cancelAccountScopedWork()
        runCatching { androidx.work.WorkManager.getInstance(ctx).cancelAllWork() }
        // C4: після видалення акаунта не повинно залишитися ні сповіщень, ні будильників.
        cancelAllPendingReminders(ctx)
        runCatching { firebaseAuth?.signOut() }
        runCatching { repository?.wipeAllLocalData() }
            .onFailure { Log.e("AuthViewModel", "Видалення акаунта: локальний wipe не вдався", it) }
        runCatching { AppCoroutineScope.getSessionManager(ctx).setGhostMode(false) }
            .onFailure { Log.w("AuthViewModel", "Видалення акаунта: скидання Ghost-режиму: ${it.message}") }
        runCatching { settingsManager.clearAll() }
            .onFailure { Log.e("AuthViewModel", "Видалення акаунта: очищення DataStore не вдалося", it) }
    }

    /**
     * Скидання поточного стану в Idle.
     */
    fun resetState() {
        _uiState.value = AuthUiState.Idle
    }
}

/** Вікно «свіжого входу» Firebase, достатнє для delete()/reauthenticate(). */
internal const val RECENT_LOGIN_WINDOW_MS = 5 * 60 * 1000L

/**
 * C4: знімає всі заплановані сповіщення й будильники поточного користувача.
 * Використовується під час виходу, видалення акаунта та повного локального wipe.
 * Кожен канал ізольований `runCatching`: відмова одного (наприклад, відкликаний
 * дозвіл або відсутній AlarmManager) не повинна скасовувати інші.
 */
internal fun cancelAllPendingReminders(context: Context) {
    runCatching {
        com.bileneret.cycletracker.services.NotificationService.cancelAllNotifications(context)
    }.onFailure { Log.w("AuthViewModel", "cancelAllNotifications failed: ${it.message}") }
    runCatching {
        com.bileneret.cycletracker.services.CycleReminderScheduler.cancelDailyReminder(context)
    }.onFailure { Log.w("AuthViewModel", "cancelDailyReminder failed: ${it.message}") }
    runCatching {
        com.bileneret.cycletracker.services.CocPillReminderScheduler.cancelAllCocReminders(context)
    }.onFailure { Log.w("AuthViewModel", "cancelAllCocReminders failed: ${it.message}") }
    runCatching {
        com.bileneret.cycletracker.services.BbtReminderScheduler.cancelReminder(context)
    }.onFailure { Log.w("AuthViewModel", "cancelReminder failed: ${it.message}") }
}

/**
 * Єдині користувацькі повідомлення про помилки видалення акаунта.
 * Використовується [AuthViewModel] і [AccountViewModel], щоб UI не показував сирі
 * англомовні коди Firebase і не видавав провал за успіх.
 */
internal fun mapAccountDeletionError(e: Exception): String {
    val message = e.localizedMessage.orEmpty()
    return when {
        e is FirebaseAuthInvalidCredentialsException ||
            message.contains("invalid-credential", ignoreCase = true) ||
            message.contains("wrong-password", ignoreCase = true) ->
            "Невірний пароль для підтвердження видалення"

        e is FirebaseAuthRecentLoginRequiredException ||
            message.contains("recent login", ignoreCase = true) ||
            message.contains("requires-recent-login", ignoreCase = true) ->
            "Сесія застаріла. Увійдіть в акаунт знову та повторіть видалення."

        e is FirebaseFirestoreException &&
            e.code == FirebaseFirestoreException.Code.PERMISSION_DENIED ->
            "Сервер відхилив видалення даних. Увійдіть знову або зверніться до підтримки."

        e is FirebaseFirestoreException &&
            e.code == FirebaseFirestoreException.Code.UNAVAILABLE ->
            "Немає з'єднання із сервером. Видалення не виконано, локальні дані збережено."

        e is FirebaseFirestoreException ->
            "Не вдалося видалити хмарні дані (${e.code.name}). Локальні дані збережено."

        e is IllegalArgumentException || e is IllegalStateException ->
            e.message?.takeIf { it.isNotBlank() } ?: "Не вдалося видалити акаунт"

        else -> message.takeIf { it.isNotBlank() } ?: "Не вдалося видалити акаунт"
    }
}

/**
 * Допоміжне розширення для безпечного вилучення Activity з будь-якого Compose Context.
 */
fun Context.findActivity(): Activity? {
    var currentContext = this
    while (currentContext is ContextWrapper) {
        if (currentContext is Activity) {
            return currentContext
        }
        currentContext = currentContext.baseContext
    }
    return null
}
