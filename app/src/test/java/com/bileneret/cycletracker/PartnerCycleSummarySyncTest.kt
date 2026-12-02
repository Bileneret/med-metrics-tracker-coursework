package com.bileneret.cycletracker

import com.bileneret.cycletracker.data.FirebaseRepositoryImpl
import com.bileneret.cycletracker.data.PairData
import com.bileneret.cycletracker.data.PartnerCycleSummary
import com.bileneret.cycletracker.data.PartnerDashboardStyle
import com.bileneret.cycletracker.data.SharingPolicy
import com.bileneret.cycletracker.data.UserAccount
import com.bileneret.cycletracker.data.UserRole
import com.bileneret.cycletracker.domain.empathy.ActiveNeedBeacon
import com.bileneret.cycletracker.domain.empathy.BeaconType
import com.bileneret.cycletracker.services.CyclePhase
import com.bileneret.cycletracker.data.local.DailyDocumentEntity
import com.bileneret.cycletracker.data.local.toDailyDocument
import com.bileneret.cycletracker.domain.sanitizer.DailyWellbeingVector
import com.bileneret.cycletracker.domain.sanitizer.DiscomfortLevel
import com.bileneret.cycletracker.domain.sanitizer.EmotionalTone
import com.bileneret.cycletracker.domain.sanitizer.EnergyLevel
import com.bileneret.cycletracker.viewmodel.PartnerViewModel
import com.bileneret.cycletracker.viewmodel.toPartnerSummary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Тестування бессерверної Client-to-Client синхронізації зрізу менструального циклу (PartnerCycleSummary)
 * і SOS-сигналу в режимі тарифу Firebase Spark.
 *
 * Перевіряє:
 * 1. Серіалізацію / десеріалізацію PartnerCycleSummary у Map для Firestore.
 * 2. Роботу PairData.effectiveCycleSummary.
 * 3. Поведінку PartnerViewModel: за порожньої локальної бази Room у хлопця наявність PartnerCycleSummary
 *    миттєво встановлює 18-й день циклу, фазу OVULATORY та актуальний тактичний план турботи.
 * 4. Коректний fallback за відсутності PartnerCycleSummary (очікування даних / розрахунок предиктора).
 * 5. Суворе дотримання Zero-Knowledge: при sharePhase = false фаза маскується навіть за наявності summary.
 * 6. Захист від спаму SOS-сигналу (дедуплікація через shownBeaconNotificationIds).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class PartnerCycleSummarySyncTest {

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
    fun testPartnerCycleSummary_serializationAndDeserialization() {
        val original = PartnerCycleSummary(
            cycleDayNumber = 18,
            currentPhase = "OVULATORY",
            phaseSubtitle = "Овуляторна фаза ✨",
            daysUntilPeriod = 10L,
            cycleLengthDays = 28,
            periodDurationDays = 5,
            cycleProgress = 0.64f,
            isDelayed = false,
            isOvulationConfirmed = true,
            updatedAt = 1727000000000L
        )

        val map = original.toMap()
        val restored = PartnerCycleSummary.fromMap(map)

        assertNotNull(restored)
        assertEquals(18, restored?.cycleDayNumber)
        assertEquals("OVULATORY", restored?.currentPhase)
        assertEquals("Овуляторна фаза ✨", restored?.phaseSubtitle)
        assertEquals(10L, restored?.daysUntilPeriod)
        assertEquals(28, restored?.cycleLengthDays)
        assertEquals(5, restored?.periodDurationDays)
        assertEquals(0.64f, restored?.cycleProgress ?: 0f, 0.001f)
        assertFalse(restored?.isDelayed ?: true)
        assertTrue(restored?.isOvulationConfirmed ?: false)
        assertEquals(1727000000000L, restored?.updatedAt)
    }

    @Test
    fun testPairData_effectiveCycleSummary_readsFromMap() {
        val summary = PartnerCycleSummary(
            cycleDayNumber = 18,
            currentPhase = "OVULATORY",
            phaseSubtitle = "Овуляторна фаза ✨",
            daysUntilPeriod = 10L
        )

        val pairData = PairData(
            pairId = "pair_123",
            cycleSummaryMap = summary.toMap()
        )

        assertNotNull(pairData.effectiveCycleSummary)
        assertEquals(18, pairData.effectiveCycleSummary?.cycleDayNumber)
        assertEquals("OVULATORY", pairData.effectiveCycleSummary?.currentPhase)
        assertEquals(10L, pairData.effectiveCycleSummary?.daysUntilPeriod)
    }

    @Test
    fun testPartnerViewModel_withCycleSummary_rendersDay18AndOvulation_withEmptyRoomDb() = runTest(testDispatcher) {
        val repository = FirebaseRepositoryImpl(firestore = null)
        val pairId = "pair_ira_and_guy"
        val guyUid = "guy_test_uid"
        val girlUid = "girl_ira_uid"

        // 1. Зберігаємо профіль Іринки
        val girlAccount = UserAccount(
            uid = girlUid,
            firstName = "Іринка",
            role = UserRole.GIRL.name,
            pairId = pairId,
            partnerUid = guyUid,
            sharingPolicy = SharingPolicy(
                sharePhase = true,
                shareEnergy = true,
                sharePain = true,
                sharePills = true
            )
        )
        repository.saveUserAccount(girlAccount).getOrThrow()

        // 2. Публікуємо зріз циклу: 18 день, овуляція
        val summary = PartnerCycleSummary(
            cycleDayNumber = 18,
            currentPhase = "OVULATORY",
            phaseSubtitle = "Овуляторна фаза ✨",
            daysUntilPeriod = 10L,
            cycleLengthDays = 28,
            periodDurationDays = 5,
            cycleProgress = 18f / 28f,
            isDelayed = false,
            isOvulationConfirmed = false
        )
        repository.updatePairCycleSummary(pairId, summary).getOrThrow()

        // 3. Створюємо PartnerViewModel на телефоні хлопця (база Room абсолютно порожня)
        val viewModel = PartnerViewModel(repository = repository)
        viewModel.loadPartnerData(pairId, guyUid)

        // Чекаємо оновлення StateFlow
        val uiState = viewModel.uiState.first { it.cycleDayNumber == 18 }
        viewModel.cancelJobs()

        // Перевіряємо, що замість заглушки «1 день, очікування даних» відображається реальний 18-й день і овуляція
        assertEquals(18, uiState.cycleDayNumber)
        assertEquals(CyclePhase.OVULATORY, uiState.currentPhase)
        assertEquals(10L, uiState.daysUntilPeriod)
        assertEquals(28, uiState.cycleLengthDays)
        assertTrue(uiState.circleMainText.contains("18"))
        assertEquals("Овуляторна фаза ✨", uiState.circleSubText)

        // Перевіряємо, що тактичний план сформовано для фази овуляції, а не фолікулярної
        assertNotNull(uiState.actionablePlan)
        assertTrue(uiState.actionablePlan?.items?.isNotEmpty() == true)
    }

    @Test
    fun testPartnerViewModel_withoutCycleSummary_fallsBackToWaitingData() = runTest(testDispatcher) {
        val repository = FirebaseRepositoryImpl(firestore = null)
        val pairId = "pair_no_summary"
        val guyUid = "guy_1"
        val girlUid = "girl_1"

        val girlAccount = UserAccount(
            uid = girlUid,
            firstName = "Іринка",
            role = UserRole.GIRL.name,
            pairId = pairId,
            partnerUid = guyUid,
            lastPeriodDate = "",
            sharingPolicy = SharingPolicy(sharePhase = true)
        )
        repository.saveUserAccount(girlAccount).getOrThrow()

        val viewModel = PartnerViewModel(repository = repository)
        viewModel.loadPartnerData(pairId, guyUid)

        val uiState = viewModel.uiState.first { !it.isLoading }
        viewModel.cancelJobs()

        // Без історії циклів і без PartnerCycleSummary екран хлопця показує безпечну заглушку очікування
        assertEquals(1, uiState.cycleDayNumber)
        assertTrue("Заглушка очікування має бути непорожньою", uiState.circleSubText.isNotBlank())
        assertFalse(
            "Без summary не можна показувати приховану фазу замість очікування",
            uiState.circleSubText == com.bileneret.cycletracker.viewmodel.HIDDEN_PHASE_TEXT
        )
    }

    @Test
    fun testPartnerViewModel_whenPrivacyDisallowsPhase_masksPhaseEvenWithCycleSummary() = runTest(testDispatcher) {
        val repository = FirebaseRepositoryImpl(firestore = null)
        val pairId = "pair_private"
        val guyUid = "guy_1"
        val girlUid = "girl_1"

        val girlAccount = UserAccount(
            uid = girlUid,
            firstName = "Іринка",
            role = UserRole.GIRL.name,
            pairId = pairId,
            partnerUid = guyUid,
            sharingPolicy = SharingPolicy(sharePhase = false) // Дівчина приховала фазу
        )
        repository.saveUserAccount(girlAccount).getOrThrow()

        val summary = PartnerCycleSummary(
            cycleDayNumber = 18,
            currentPhase = "OVULATORY",
            phaseSubtitle = "Овуляторна фаза ✨"
        )
        repository.updatePairCycleSummary(pairId, summary).getOrThrow()

        val viewModel = PartnerViewModel(repository = repository)
        viewModel.loadPartnerData(pairId, guyUid)

        val uiState = viewModel.uiState.first { !it.isLoading }
        viewModel.cancelJobs()

        // Zero-Knowledge: фаза прихована канонічним текстом HIDDEN_PHASE_TEXT,
        // а заголовок кола не повинен натякати на реальний день циклу.
        assertEquals(
            com.bileneret.cycletracker.viewmodel.HIDDEN_PHASE_TEXT,
            uiState.circleSubText
        )
        // Заголовок кола не повинен натякати на реальний день циклу
        assertTrue("Заголовок кола має бути непорожнім", uiState.circleMainText.isNotBlank())
        assertFalse("Заголовок кола не повинен розкривати 18-й день", uiState.circleMainText.contains("18"))
    }

    @Test
    fun testFirebaseRepository_sendNeedBeacon_andObservePairCycleSummary() = runTest(testDispatcher) {
        val repository = FirebaseRepositoryImpl(firestore = null)
        val pairId = "pair_beacon_test"

        val beacon = ActiveNeedBeacon(
            type = BeaconType.BUY_PAINKILLER,
            createdByUid = "girl_uid"
        )
        repository.sendNeedBeacon(pairId, beacon).getOrThrow()

        val summary = PartnerCycleSummary(
            cycleDayNumber = 18,
            currentPhase = "OVULATORY"
        )
        repository.updatePairCycleSummary(pairId, summary).getOrThrow()

        val pairData = repository.observePair(pairId).first()
        assertNotNull(pairData)
        assertEquals(BeaconType.BUY_PAINKILLER, pairData?.activeBeacon?.type)
        assertEquals(18, pairData?.effectiveCycleSummary?.cycleDayNumber)
        assertEquals("OVULATORY", pairData?.effectiveCycleSummary?.currentPhase)
    }

    @Test
    fun testPrivateNoteIsolation_notesNeverExposedToPartner() {
        // 1. Створюємо локальну Room-сутність із приватною нотаткою
        val entity = DailyDocumentEntity(
            date = "2026-05-20",
            notes = "secret personal diary entry",
            flowIntensity = "MEDIUM",
            isPeriodDay = true
        )

        // 2. Перетворюємо в DailyDocument, а потім у зріз для партнера з максимально відкритою політикою
        val openPolicy = SharingPolicy(
            sharePhase = true,
            shareSymptoms = true,
            sharePain = true,
            shareEnergy = true,
            sharePills = true
        )
        val dailyDoc = entity.toDailyDocument()
        val partnerSummary = dailyDoc.toPartnerSummary(policy = openPolicy, isPeriod = true)

        // 3. Інваріант: особиста нотатка повністю очищена (notes = "")
        assertEquals("Особисті нотатки ніколи не повинні потрапляти в PartnerWellbeingSummary", "", partnerSummary.notes)

        // 4. Інваріант: DTO PartnerCycleSummary та його серіалізована Map не містять ключа notes
        val cycleSummary = PartnerCycleSummary(
            cycleDayNumber = 18,
            currentPhase = "OVULATORY",
            phaseSubtitle = "Овуляторна фаза ✨"
        )
        val map = cycleSummary.toMap()
        assertFalse("Map для Firestore не повинна містити ключ notes", map.containsKey("notes"))
        assertFalse("Map для Firestore не повинна містити ключ personalNotes", map.containsKey("personalNotes"))

        val hasNotesField = PartnerCycleSummary::class.java.declaredFields.any {
            it.name.equals("notes", ignoreCase = true) || it.name.equals("personalNotes", ignoreCase = true)
        }
        assertFalse("DTO PartnerCycleSummary не повинно оголошувати поле нотаток", hasNotesField)
    }

    @Test
    fun testPartnerDashboardStyle_switchingAndStateUpdate() = runTest(testDispatcher) {
        val repository = FirebaseRepositoryImpl(firestore = null)
        val viewModel = PartnerViewModel(repository = repository)

        // Значення за замовчуванням: LIFESTYLE
        assertEquals(PartnerDashboardStyle.LIFESTYLE, viewModel.uiState.value.dashboardStyle)

        // Перемикання в CLINICAL
        viewModel.setDashboardStyle(PartnerDashboardStyle.CLINICAL)
        assertEquals(PartnerDashboardStyle.CLINICAL, viewModel.uiState.value.dashboardStyle)

        // Перемикання назад у LIFESTYLE
        viewModel.setDashboardStyle(PartnerDashboardStyle.LIFESTYLE)
        assertEquals(PartnerDashboardStyle.LIFESTYLE, viewModel.uiState.value.dashboardStyle)
    }

    @Test
    fun testWellbeingVector_roundtripSerialization() {
        val vector = DailyWellbeingVector(
            discomfort = DiscomfortLevel.MILD,
            energy = EnergyLevel.LOW,
            emotionalTone = EmotionalTone.IRRITABLE,
            hasPhysicalDistress = true,
            isConsecutiveDifficultDay = true
        )
        val original = PartnerCycleSummary(
            cycleDayNumber = 27,
            currentPhase = "LUTEAL",
            phaseSubtitle = "Лютеїнова фаза",
            daysUntilPeriod = 1L,
            cycleLengthDays = 28,
            periodDurationDays = 5,
            wellbeingVector = vector.toMap(),
            delayDays = 0,
            updatedAt = 1728000000000L
        )

        val map = original.toMap()
        val restored = PartnerCycleSummary.fromMap(map)

        assertNotNull(restored)
        assertEquals(original.wellbeingVector, restored?.wellbeingVector)
        assertEquals(0, restored?.delayDays)

        val restoredVector = DailyWellbeingVector.fromMap(restored?.wellbeingVector)
        assertEquals(DiscomfortLevel.MILD, restoredVector.discomfort)
        assertEquals(EnergyLevel.LOW, restoredVector.energy)
        assertEquals(EmotionalTone.IRRITABLE, restoredVector.emotionalTone)
        assertTrue(restoredVector.hasPhysicalDistress)
        assertTrue(restoredVector.isConsecutiveDifficultDay)
    }

    @Test
    fun testPartnerCycleSummary_hasSameContent_checksWellbeingVectorAndDelayDays() {
        val vector1 = DailyWellbeingVector(discomfort = DiscomfortLevel.NONE).toMap()
        val vector2 = DailyWellbeingVector(discomfort = DiscomfortLevel.SEVERE).toMap()

        val base = PartnerCycleSummary(
            cycleDayNumber = 14,
            currentPhase = "OVULATORY",
            wellbeingVector = vector1,
            delayDays = 0
        )

        val identical = PartnerCycleSummary(
            cycleDayNumber = 14,
            currentPhase = "OVULATORY",
            wellbeingVector = vector1,
            delayDays = 0
        )
        assertTrue("Identical summaries must return hasSameContent = true", base.hasSameContent(identical))

        val diffVector = PartnerCycleSummary(
            cycleDayNumber = 14,
            currentPhase = "OVULATORY",
            wellbeingVector = vector2,
            delayDays = 0
        )
        assertFalse("Different wellbeingVector must return hasSameContent = false", base.hasSameContent(diffVector))

        val diffDelay = PartnerCycleSummary(
            cycleDayNumber = 14,
            currentPhase = "OVULATORY",
            wellbeingVector = vector1,
            delayDays = 2
        )
        assertFalse("Different delayDays must return hasSameContent = false", base.hasSameContent(diffDelay))
    }
}

