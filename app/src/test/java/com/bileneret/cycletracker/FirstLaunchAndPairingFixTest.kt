package com.bileneret.cycletracker

import android.app.Application
import com.bileneret.cycletracker.data.AccountSettingsPort
import com.bileneret.cycletracker.data.DailyDocument
import com.bileneret.cycletracker.data.FirebaseRepository
import com.bileneret.cycletracker.data.PairData
import com.bileneret.cycletracker.data.PartnerCycleSummary
import com.bileneret.cycletracker.data.QuickEvent
import com.bileneret.cycletracker.data.SessionManager
import com.bileneret.cycletracker.data.SharingPolicy
import com.bileneret.cycletracker.data.SettingsManager
import com.bileneret.cycletracker.data.SupportAction
import com.bileneret.cycletracker.data.UserAccount
import com.bileneret.cycletracker.data.UserRole
import com.bileneret.cycletracker.domain.empathy.ActiveNeedBeacon
import com.bileneret.cycletracker.ui.enabledPartnerCategories
import com.bileneret.cycletracker.ui.hasActivePair
import com.bileneret.cycletracker.ui.withEnergyAndSleepSharing
import com.bileneret.cycletracker.ui.withHabitsSharing
import com.bileneret.cycletracker.ui.withMoodSharing
import com.bileneret.cycletracker.ui.withPhaseSharing
import com.bileneret.cycletracker.ui.withPillsSharing
import com.bileneret.cycletracker.ui.withSymptomsSharing
import com.bileneret.cycletracker.viewmodel.AccountDeletionState
import com.bileneret.cycletracker.viewmodel.PairingViewModel
import com.bileneret.cycletracker.viewmodel.AccountViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class FirstLaunchAndPairingFixTest {

    private val testDispatcher = UnconfinedTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun testDefaultPairIdIsEmptyString() {
        // Перевірка: DEFAULT_PAIR_ID не повинен містити тестові артефакти (наприклад, couple_surgical_room_101)
        assertEquals("", SettingsManager.DEFAULT_PAIR_ID)
    }

    @Test
    fun testSessionManager_cleanInstallIsNotExplicitGhostMode() {
        val sessionManager = SessionManager(
            sharedPrefs = null,
            settingsManager = null,
            firebaseAuthSupplier = { null }
        )
        // За чистої установки без явної активації користувачем:
        assertFalse(sessionManager.isExplicitGhostMode())
    }

    @Test
    fun testInviteCodeNormalizationTrimsAndUppercases() {
        // 3A-24: раніше регістр зберігався, через що код «uw7f59» не знаходився
        // при збереженні «UW7F59». Тепер введення нормалізується.
        assertEquals("UW7F59", PairingViewModel.normalizeInviteCode(" uw7f59 "))
        assertEquals("UW7F59", PairingViewModel.normalizeInviteCode("uw7f59"))
        assertEquals("ABC123", PairingViewModel.normalizeInviteCode("ABC 123"))
    }

    @Test
    fun testPartnerCycleSummary_contentEqualsPreventsLoop() {
        val summary1 = PartnerCycleSummary(
            cycleDayNumber = 14,
            currentPhase = "OVULATORY",
            phaseSubtitle = "Овуляторна фаза",
            daysUntilPeriod = 14L,
            cycleLengthDays = 28,
            periodDurationDays = 5,
            cycleProgress = 0.5f,
            isDelayed = false,
            isOvulationConfirmed = true,
            updatedAt = 1000L
        )

        val summary2 = summary1.copy(updatedAt = 2000L) // змінився лише updatedAt

        // Звичайний equals поверне false через updatedAt
        assertNotEquals(summary1, summary2)
        // hasSameContent повертає true, перериваючи нескінченний цикл зворотного зв'язку у ViewModel
        assertTrue(summary1.hasSameContent(summary2))

        val summary3 = summary1.copy(cycleDayNumber = 15)
        assertFalse(summary1.hasSameContent(summary3))
    }

    @Test
    fun testGhostAccountDeletion_fullWipeFlow() = runTest {
        var clearAllCalled = false
        var cloudDeleteCalled = false
        var localWipeCalled = false

        val fakePort = object : AccountSettingsPort {
            override suspend fun setPcosMode(enabled: Boolean) {}
            override suspend fun setBiometricEnabled(enabled: Boolean) {}
            override suspend fun setHealthConnectEnabled(enabled: Boolean) {}
            override suspend fun updateFirstName(name: String) {}
            override suspend fun updateLastName(name: String) {}
            override suspend fun updateAvatarUri(uri: String) {}
            override suspend fun clearAll() {
                clearAllCalled = true
            }
        }

        val fakeRepo = object : TestFakeFirebaseRepository() {
            override suspend fun deleteAccountCloudData(uid: String, pairId: String?, inviteCode: String?): Result<Unit> {
                cloudDeleteCalled = true
                return Result.success(Unit)
            }
            override suspend fun wipeAllLocalData() {
                localWipeCalled = true
            }
        }

        val viewModel = AccountViewModel(
            application = Application(),
            settingsPort = fakePort,
            repository = fakeRepo,
            ioDispatcher = testDispatcher,
            firebaseAuth = null
        )

        // Ghost-акаунт існує лише на пристрої: Firebase-сесія не потрібна.
        val testAccount = UserAccount(
            uid = "local_ghost_user",
            email = "offline@local"
        )

        var successCallbackInvoked = false
        viewModel.deleteAccount(testAccount) {
            successCallbackInvoked = true
        }

        assertFalse("Ghost-видалення не повинно звертатися до хмари", cloudDeleteCalled)
        assertTrue("Локальний wipe має бути виконаний синхронно", localWipeCalled)
        assertTrue("DataStore clearAll must be called", clearAllCalled)
        assertTrue("onSuccess callback must be executed", successCallbackInvoked)
        assertEquals(AccountDeletionState.Success, viewModel.accountDeletionState.value)
    }

    @Test
    fun testCloudAccountDeletionWithoutSessionIsRejected() = runTest {
        var localWipeCalled = false
        var clearAllCalled = false

        val fakePort = object : AccountSettingsPort {
            override suspend fun setPcosMode(enabled: Boolean) {}
            override suspend fun setBiometricEnabled(enabled: Boolean) {}
            override suspend fun setHealthConnectEnabled(enabled: Boolean) {}
            override suspend fun updateFirstName(name: String) {}
            override suspend fun updateLastName(name: String) {}
            override suspend fun updateAvatarUri(uri: String) {}
            override suspend fun clearAll() { clearAllCalled = true }
        }

        val fakeRepo = object : TestFakeFirebaseRepository() {
            override suspend fun wipeAllLocalData() { localWipeCalled = true }
        }

        val viewModel = AccountViewModel(
            application = Application(),
            settingsPort = fakePort,
            repository = fakeRepo,
            ioDispatcher = testDispatcher,
            firebaseAuth = null
        )

        val testAccount = UserAccount(uid = "test_user_del", email = "del@test.com")

        var successCallbackInvoked = false
        viewModel.deleteAccount(testAccount, password = "secret1") {
            successCallbackInvoked = true
        }

        assertFalse("Без Firebase-сесії видалення зобов'язане провалитися", successCallbackInvoked)
        assertFalse("Локальні дані не можна стирати до хмарного очищення", localWipeCalled)
        assertFalse("DataStore не можна очищати при помилці", clearAllCalled)
        assertTrue(
            "Користувач повинен побачити помилку",
            viewModel.accountDeletionState.value is AccountDeletionState.Error
        )
    }

    @Test
    fun testWipeAllLocalDataDefaultDelegatesToClearAllLocalData() = runTest {
        // Контракт для тестових/future-реалізацій: базовий wipe не повинен мовчки нічого не робити.
        var clearAllCalled = false
        val fakeRepo = object : TestFakeFirebaseRepository() {
            override fun clearAllLocalData() { clearAllCalled = true }
        }

        fakeRepo.wipeAllLocalData()

        assertTrue("wipeAllLocalData() має делегувати в clearAllLocalData()", clearAllCalled)
    }

    // ==================== C7: раніше «мертві» @Test (були в TestFakeFirebaseRepository) ====================

    @Test
    fun testPrivacyMatrixSymptomsToggleControlsPainAndSymptoms() {
        // 3B-01: «Симптоми й дискомфорт» — це sharePain І shareSymptoms.
        val enabled = SharingPolicy(sharePain = false, shareSymptoms = false).withSymptomsSharing(true)
        assertTrue(enabled.sharePain)
        assertTrue(enabled.shareSymptoms)

        val disabled = SharingPolicy(sharePain = true, shareSymptoms = true).withSymptomsSharing(false)
        assertFalse("Вимкнення зобов'язане скинути дискомфорт", disabled.sharePain)
        assertFalse("Вимкнення зобов'язане скинути симптоми", disabled.shareSymptoms)
    }

    @Test
    fun testPrivacyMatrixHabitsToggleNeverTouchesSymptoms() {
        // 3B-01: «Вода й звички» більше не вмикає витік симптомів.
        val updated = SharingPolicy(shareSymptoms = false, shareHabits = false).withHabitsSharing(true)
        assertTrue(updated.shareHabits)
        assertFalse(updated.shareSymptoms)

        val disabled = SharingPolicy(shareSymptoms = true, shareHabits = true).withHabitsSharing(false)
        assertFalse(disabled.shareHabits)
        assertTrue("Вимкнення води не повинно змінювати симптоми", disabled.shareSymptoms)
    }

    @Test
    fun testPrivacyMatrixEnergyAndSleepAreControlledTogether() {
        val enabled = SharingPolicy(shareEnergy = false, shareSleep = false).withEnergyAndSleepSharing(true)
        assertTrue(enabled.shareEnergy)
        assertTrue(enabled.shareSleep)

        val disabled = SharingPolicy(shareEnergy = true, shareSleep = true).withEnergyAndSleepSharing(false)
        assertFalse(disabled.shareEnergy)
        assertFalse(disabled.shareSleep)
    }

    @Test
    fun testPrivacyMatrixPhaseMoodAndPillsAreIsolated() {
        val base = SharingPolicy(
            sharePhase = false,
            shareEnergy = true,
            sharePain = true,
            sharePills = false,
            shareSymptoms = true,
            shareMood = false,
            shareSleep = true,
            shareHabits = true
        )

        val phase = base.withPhaseSharing(true)
        assertTrue(phase.sharePhase)
        assertEquals(base.shareMood, phase.shareMood)
        assertEquals(base.sharePills, phase.sharePills)

        val mood = base.withMoodSharing(true)
        assertTrue(mood.shareMood)
        assertFalse("Настрій не повинен вмикати таблетки", mood.sharePills)
        assertFalse("Настрій не повинен вмикати фазу", mood.sharePhase)

        val pills = base.withPillsSharing(true)
        assertTrue(pills.sharePills)
        assertFalse(pills.shareMood)
    }

    @Test
    fun testPartnerVisibleCategoriesListOnlyEnabledFlags() {
        val policy = SharingPolicy(
            sharePhase = true,
            shareEnergy = false,
            shareSleep = false,
            sharePain = false,
            shareSymptoms = true,
            shareMood = false,
            sharePills = false,
            shareHabits = false
        )
        val labels = policy.enabledPartnerCategories()
        // Лише увімкнені прапорці (sharePhase і shareSymptoms) дають рівно дві категорії.
        assertEquals(2, labels.size)
        assertEquals(2, labels.distinct().size)
        assertTrue(labels.all { it.isNotBlank() })
    }

    @Test
    fun testSharingPolicyMoodDefaultIsPrivate() {
        // Контракт Блоку #1: настрій за замовчуванням НЕ передається партнеру.
        assertFalse(SharingPolicy().shareMood)
    }

    @Test
    fun testHasActivePairRejectsNullArtifacts() {
        // 3B-13: рядок "null" з Firestore/JSON не повинен вважатися парою.
        assertFalse(UserAccount(uid = "g1", pairId = "null", partnerUid = "null").hasActivePair())
        assertFalse(UserAccount(uid = "g1", pairId = "pair_1", partnerUid = null).hasActivePair())
        assertFalse(UserAccount(uid = "g1", pairId = "pair_1", partnerUid = "null").hasActivePair())
        assertTrue(UserAccount(uid = "g1", pairId = "pair_1", partnerUid = "u2").hasActivePair())
    }
}

/**
 * Мінімальний фейк репозиторію для тестування видалення акаунта.
 */
open class TestFakeFirebaseRepository : FirebaseRepository {
    override suspend fun saveUserAccount(user: UserAccount): Result<Unit> = Result.success(Unit)
    override suspend fun getUserAccount(uid: String): Result<UserAccount?> = Result.success(null)
    override fun observeUserAccount(uid: String): Flow<UserAccount?> = flowOf(null)
    override suspend fun updateFcmToken(uid: String, token: String): Result<Unit> = Result.success(Unit)
    override suspend fun linkCouple(uid: String, coupleId: String, role: UserRole): Result<Unit> = Result.success(Unit)
    override suspend fun findGirlByInviteCode(inviteCode: String): Result<UserAccount?> = Result.success(null)
    override suspend fun linkCoupleByInvite(girlUid: String, guyUid: String, pairId: String): Result<Unit> = Result.success(Unit)
    override suspend fun unlinkCouple(currentUid: String, newInviteCodeForGirl: String): Result<Unit> = Result.success(Unit)
    override fun observePartnerAccount(coupleId: String, currentUid: String): Flow<UserAccount?> = flowOf(null)
    override suspend fun addCustomSymptom(uid: String, symptom: String): Result<Unit> = Result.success(Unit)
    override suspend fun addCustomQuickEvent(uid: String, eventName: String): Result<Unit> = Result.success(Unit)
    override suspend fun sendNeedBeacon(pairId: String, beacon: ActiveNeedBeacon): Result<Unit> = Result.success(Unit)
    override suspend fun resolveNeedBeacon(pairId: String): Result<Unit> = Result.success(Unit)
    override fun observePair(pairId: String): Flow<PairData?> = flowOf(null)
    override suspend fun saveDailyDocument(pairId: String, doc: DailyDocument): Result<Unit> = Result.success(Unit)
    override fun observeDailyDocument(pairId: String, date: String): Flow<DailyDocument?> = flowOf(null)
    override fun observeDailyDocuments(pairId: String): Flow<List<DailyDocument>> = flowOf(emptyList())
    override suspend fun getDailyDocuments(pairId: String, limit: Long): Result<List<DailyDocument>> = Result.success(emptyList())
    override suspend fun deleteDailyDocument(pairId: String, date: String): Result<Unit> = Result.success(Unit)
    override suspend fun addQuickEvent(pairId: String, date: String, event: QuickEvent): Result<Unit> = Result.success(Unit)
    override fun observeQuickEvents(pairId: String, date: String): Flow<List<QuickEvent>> = flowOf(emptyList())
    override fun observeSupportActions(pairId: String): Flow<List<SupportAction>> = flowOf(emptyList())
    override suspend fun markSupportActionRead(pairId: String, actionId: String): Result<Unit> = Result.success(Unit)
    override fun observeFailedSyncCount(): Flow<Int> = flowOf(0)
    override suspend fun retryFailedSync(): Int = 0
    override suspend fun quarantineDeadLetterTasks(): Int = 0
    override suspend fun clearDeadLetterTasks(): Int = 0
    override fun observeDeadLetterCount(): Flow<Int> = flowOf(0)
    override fun clearAllLocalData() {}
    override fun deleteUserLocalData(uid: String) {}
    override suspend fun deleteAccountCloudData(uid: String, pairId: String?, inviteCode: String?): Result<Unit> = Result.success(Unit)

}
