package com.bileneret.cycletracker.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.bileneret.cycletracker.data.AccountSettingsPort
import com.bileneret.cycletracker.data.AppCoroutineScope
import com.bileneret.cycletracker.data.DailyDocument
import com.bileneret.cycletracker.data.FirebaseRepository
import com.bileneret.cycletracker.data.GHOST_USER_UID
import com.bileneret.cycletracker.data.SettingsManager
import com.bileneret.cycletracker.data.UserAccount
import com.google.firebase.auth.EmailAuthProvider
import com.google.firebase.auth.FirebaseUser
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

/**
 * Стани синхронізації акаунта.
 *
 * Інтеграцію Google Health Connect видалено (рішення власника, п. 3.6):
 * стан збережено для сумісності UI/тестів, але експорт більше не виконується.
 */
sealed interface HealthSyncUiState {
    object Idle : HealthSyncUiState
    object Syncing : HealthSyncUiState
    data class Success(val exportedCount: Int) : HealthSyncUiState
    data class Error(val message: String) : HealthSyncUiState
}

/**
 * Стани видалення акаунта користувача.
 */
sealed interface AccountDeletionState {
    object Idle : AccountDeletionState
    object Loading : AccountDeletionState
    object Success : AccountDeletionState
    data class Error(val message: String) : AccountDeletionState
}

/**
 * ViewModel керування акаунтом користувача, налаштуваннями профілю та біометрією.
 *
 * Архітектурні інваріанти:
 * - Наслідується від AndroidViewModel(application) для безпечної роботи без витоків Activity Context.
 * - Усі дискові та DataStore-операції виконуються строго у viewModelScope на Dispatchers.IO.
 * - Не забруднює PairingViewModel, дотримуючись Single Responsibility Principle.
 * - Приймає AccountSettingsPort — дозволяє підміняти SettingsManager/DataStore у JVM-тестах.
 */
class AccountViewModel(
    application: Application,
    private val settingsPort: AccountSettingsPort,
    private val repository: FirebaseRepository,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val firebaseAuth: com.google.firebase.auth.FirebaseAuth? = runCatching { com.google.firebase.auth.FirebaseAuth.getInstance() }.getOrNull()
) : AndroidViewModel(application) {

    private val _healthSyncUiState = MutableStateFlow<HealthSyncUiState>(HealthSyncUiState.Idle)
    val healthSyncUiState: StateFlow<HealthSyncUiState> = _healthSyncUiState.asStateFlow()

    private val _accountDeletionState = MutableStateFlow<AccountDeletionState>(AccountDeletionState.Idle)
    val accountDeletionState: StateFlow<AccountDeletionState> = _accountDeletionState.asStateFlow()

    fun resetAccountDeletionState() {
        _accountDeletionState.value = AccountDeletionState.Idle
    }

    /**
     * Безповоротне видалення акаунта користувача (Zero-Knowledge Wipe):
     * 1. Повторна автентифікація у Firebase з введеним паролем.
     * 2. Видалення хмарних документів Firestore (users, invites, pairs/couples).
     * 3. Повне очищення локальної бази даних Room (CycleDatabase).
     * 4. Видалення користувача з Firebase Auth.
     * 5. Скидання локального сховища DataStore і SharedPreferences.
     */
    fun deleteAccount(
        userAccount: UserAccount?,
        password: String = "",
        isBiometricConfirmed: Boolean = false,
        onSuccess: () -> Unit
    ) {
        if (_accountDeletionState.value is AccountDeletionState.Loading) return
        _accountDeletionState.value = AccountDeletionState.Loading

        viewModelScope.launch(ioDispatcher) {
            try {
                val currentUser = firebaseAuth?.currentUser
                val uid = currentUser?.uid ?: userAccount?.uid.orEmpty()
                if (uid.isBlank()) {
                    throw IllegalStateException("Не вдалося визначити акаунт для видалення")
                }
                val isLocalGhost = uid == GHOST_USER_UID

                if (!isLocalGhost) {
                    // 1. Повторна автентифікація обов'язкова ДО видалення даних: інакше можна втратити
                    //    хмарний профіль і не зуміти видалити Auth-запис (3A-04/3B-03).
                    if (currentUser == null) {
                        throw IllegalStateException(
                            "Сесія минула. Увійдіть в акаунт знову та повторіть видалення."
                        )
                    }
                    reauthenticateForDeletion(currentUser, password, isBiometricConfirmed)

                    // 2. Хмарне очищення. Будь-яка помилка перериває видалення: успіх без
                    //    підтвердження сервера не показуємо.
                    val localProfile = repository.getUserAccountLocal(uid)
                    val pairId = userAccount?.pairId?.takeIf { it.isNotBlank() }
                        ?: localProfile?.pairId
                    val inviteCode = userAccount?.inviteCode?.takeIf { it.isNotBlank() }
                        ?: localProfile?.inviteCode
                    repository.deleteAccountCloudData(uid, pairId, inviteCode).getOrThrow()

                    // 3. Видалення Auth-користувача. Помилки (включно з requires-recent-login)
                    //    більше не проковтуються.
                    currentUser.delete().await()
                }

                // 4. Синхронний локальний wipe: Room, кеш профілів, listeners, фонові задачі.
                AppCoroutineScope.cancelAccountScopedWork()
                runCatching {
                    androidx.work.WorkManager.getInstance(getApplication()).cancelAllWork()
                }
                // C4: видалений акаунт не повинен залишати нагадування та SOS-сповіщення.
                cancelAllPendingReminders(getApplication())
                repository.wipeAllLocalData()
                runCatching { firebaseAuth?.signOut() }

                // 5. Очищення DataStore і застарілих SharedPreferences.
                settingsPort.clearAll()
                runCatching {
                    val prefs = getApplication<Application>()
                        .getSharedPreferences("cycle_tracker_prefs", android.content.Context.MODE_PRIVATE)
                    prefs.edit().clear().commit()
                }.onFailure {
                    android.util.Log.w("AccountViewModel", "Error clearing legacy SharedPreferences: ${it.message}")
                }

                _accountDeletionState.value = AccountDeletionState.Success
                withContext(Dispatchers.Main) {
                    onSuccess()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.e("AccountViewModel", "Failed to delete account", e)
                _accountDeletionState.value = AccountDeletionState.Error(mapAccountDeletionError(e))
            }
        }
    }

    /**
     * Перевірка права на видалення: пароль/біометрія + «свіжий вхід» Firebase.
     * Виконується до будь-яких деструктивних операцій із хмарою та локальними даними.
     */
    private suspend fun reauthenticateForDeletion(
        user: FirebaseUser,
        password: String,
        isBiometricConfirmed: Boolean
    ) {
        if (password.isNotBlank()) {
            if (password.length < 6) {
                throw IllegalArgumentException("Пароль має містити щонайменше 6 символів")
            }
            val email = user.email
                ?: throw IllegalStateException("Не вдалося визначити email для підтвердження видалення")
            user.reauthenticate(EmailAuthProvider.getCredential(email, password)).await()
            return
        }

        if (!isBiometricConfirmed) {
            throw IllegalArgumentException(
                "Для видалення акаунта потрібно ввести пароль (щонайменше 6 символів)"
            )
        }

        // Біометрія підтверджує власника пристрою, але Firebase все одно вимагає свіжий вхід.
        val lastSignIn = user.metadata?.lastSignInTimestamp ?: 0L
        if (System.currentTimeMillis() - lastSignIn > RECENT_LOGIN_WINDOW_MS) {
            throw IllegalStateException(
                "Сесія застаріла. Увійдіть в акаунт знову та повторіть видалення."
            )
        }
    }

    /**
     * Health Connect видалено (рішення власника п. 3.6): експорт — свідомий no-op.
     * Метод збережено, щоб не ламати виклики й тести; до HealthConnectManager
     * більше не звертається (файл видаляється Блоком #8).
     */
    @Suppress("UNUSED_PARAMETER")
    fun exportHealthConnect(entries: List<DailyDocument>) {
        _healthSyncUiState.value = HealthSyncUiState.Idle
    }

    fun resetHealthSyncState() {
        _healthSyncUiState.value = HealthSyncUiState.Idle
    }

    /**
     * Перемикання режиму СПКЯ в локальному DataStore і профілі Firestore.
     */
    fun setPcosMode(enabled: Boolean, userAccount: UserAccount?) {
        viewModelScope.launch(ioDispatcher) {
            settingsPort.setPcosMode(enabled)
            if (userAccount != null) {
                repository.saveUserAccount(userAccount.copy(isPcosMode = enabled))
            }
        }
    }

    /**
     * Збереження оновленого профілю користувача у Firestore.
     */
    fun saveUserAccount(userAccount: UserAccount) {
        viewModelScope.launch(ioDispatcher) {
            repository.saveUserAccount(userAccount)
        }
    }

    /**
     * Оновлення імені та прізвища в DataStore.
     */
    fun updateProfileNames(firstName: String, lastName: String) {
        viewModelScope.launch(ioDispatcher) {
            settingsPort.updateFirstName(firstName)
            settingsPort.updateLastName(lastName)
        }
    }

    /**
     * Оновлення URI аватара користувача в локальному DataStore.
     */
    fun updateAvatarUri(uri: String) {
        viewModelScope.launch(ioDispatcher) {
            settingsPort.updateAvatarUri(uri)
        }
    }

    /**
     * Увімкнення/вимкнення інтеграції Health Connect у DataStore.
     */
    fun setHealthConnectEnabled(enabled: Boolean) {
        viewModelScope.launch(ioDispatcher) {
            settingsPort.setHealthConnectEnabled(enabled)
        }
    }

    /**
     * Увімкнення/вимкнення біометричного захисту в DataStore.
     */
    fun setBiometricEnabled(enabled: Boolean) {
        viewModelScope.launch(ioDispatcher) {
            settingsPort.setBiometricEnabled(enabled)
        }
    }

    companion object {
        fun provideFactory(
            application: Application,
            settingsManager: SettingsManager,
            repository: FirebaseRepository,
            firebaseAuth: com.google.firebase.auth.FirebaseAuth? = runCatching { com.google.firebase.auth.FirebaseAuth.getInstance() }.getOrNull()
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return AccountViewModel(application, settingsManager, repository, firebaseAuth = firebaseAuth) as T
            }
        }
    }
}
