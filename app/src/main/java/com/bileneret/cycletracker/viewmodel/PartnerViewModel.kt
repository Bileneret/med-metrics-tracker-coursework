package com.bileneret.cycletracker.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bileneret.cycletracker.data.DailyDocument
import com.bileneret.cycletracker.data.FirebaseRepository
import com.bileneret.cycletracker.data.FirebaseRepositoryImpl
import com.bileneret.cycletracker.data.PartnerCycleSummary
import com.bileneret.cycletracker.data.PartnerDashboardStyle
import com.bileneret.cycletracker.data.SettingsManager
import com.bileneret.cycletracker.data.SharingPolicy
import com.bileneret.cycletracker.data.UserAccount
import com.bileneret.cycletracker.data.isCocPillTaken
import com.bileneret.cycletracker.data.security.ServerTimeProvider
import com.bileneret.cycletracker.domain.empathy.ActionableEmpathyEngine as TacticalEmpathyEngine
import com.bileneret.cycletracker.domain.empathy.ActiveNeedBeacon
import com.bileneret.cycletracker.domain.empathy.EmpathyContext
import com.bileneret.cycletracker.domain.empathy.EmpathyRadarData
import com.bileneret.cycletracker.domain.empathy.EmpathySupportAction
import com.bileneret.cycletracker.domain.empathy.SeverityLevel
import com.bileneret.cycletracker.domain.empathy.SupportActionType
import com.bileneret.cycletracker.domain.partner.EnergyBarLevel
import com.bileneret.cycletracker.domain.partner.toEnergyBarLevel
import com.bileneret.cycletracker.domain.contraception.BlisterState
import com.bileneret.cycletracker.domain.contraception.CocRegimen
import com.bileneret.cycletracker.domain.contraception.PillStatus
import com.bileneret.cycletracker.domain.empathy.PartnerActionablePlan
import com.bileneret.cycletracker.domain.partner.AdviceOutput
import com.bileneret.cycletracker.domain.partner.AdviceRuleEngine
import com.bileneret.cycletracker.domain.sanitizer.DailyWellbeingVector
import com.bileneret.cycletracker.services.CalendarMarkup
import com.bileneret.cycletracker.services.CyclePhase
import com.bileneret.cycletracker.services.CyclePrediction
import com.bileneret.cycletracker.services.PhasePredictor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.bileneret.cycletracker.data.PairData
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import androidx.compose.runtime.Immutable

/** Текст-заглушка для прихованої політикою фази циклу. */
const val HIDDEN_PHASE_TEXT = "Приховано налаштуваннями приватності"

/** Текст-заглушка, коли даних про упаковку КОК немає. */
const val COC_PACK_UNAVAILABLE_TEXT = "Дані про упаковку недоступні"

/** Стабільний маркер «усе гаразд» для санітизованого самопочуття. */
internal const val WELLBEING_ALL_OK_TEXT = "Все гаразд"

/** Стабільний маркер «приховано політикою» для санітизованого самопочуття. */
internal const val WELLBEING_HIDDEN_TEXT = "Приховано"

private val COC_TAKEN_STATUSES = setOf(
    PillStatus.TAKEN,
    PillStatus.TAKEN_LATE,
    PillStatus.PLACEBO_TAKEN
)

/**
 * Зведення самопочуття дівчини за сьогодні для екрана хлопця.
 */
@Immutable
data class PartnerWellbeingSummary(
    val moodLevel: Int = -1,
    val moodEmoji: String = "😊",
    val moodTitle: String = "Відмінний",
    val energyLevel: String = "",
    val energyIcon: String = "FULL",
    val energyTitle: String = "У нормі",
    val sosSymptom: String = WELLBEING_ALL_OK_TEXT,
    val waterCount: Int = 0,
    val coffeeCount: Int = 0,
    val pillsCount: Int = 0,
    val lastWaterTime: String = "",
    val lastCoffeeTime: String = "",
    val lastPillTime: String = "",
    val lastPillName: String = "",
    val pillsSummary: List<String> = emptyList(),
    val quickSymptoms: List<String> = emptyList(),
    val quickTags: List<String> = emptyList(),
    val isPeriodDay: Boolean = false,
    val notes: String = "",
    val hasDataToday: Boolean = false,
    val hasEnergyData: Boolean = energyLevel.isNotBlank()
)

/**
 * Чи є в політиці хоча б одна категорія, яку партнер має право бачити.
 * Якщо всі вимкнено — UI зобов'язаний показати «приховано налаштуваннями приватності», а не «немає даних».
 */
internal fun SharingPolicy.hasAnyPartnerDataEnabled(): Boolean =
    sharePhase || shareEnergy || sharePain || sharePills || shareSymptoms ||
        shareNotes || shareMood || shareSleep || shareBbt || shareHabits

/**
 * Чи є хоча б одна категорія саме самопочуття (для заглушки WellbeingChipsGrid).
 * sharePhase/shareNotes сюди не входять: вони не наповнюють сітку чипів.
 */
internal fun SharingPolicy.hasAnyWellbeingCategoryEnabled(): Boolean =
    shareEnergy || sharePain || sharePills || shareSymptoms ||
        shareMood || shareSleep || shareBbt || shareHabits

/**
 * B5-P0-04: єдиний безпечний резолвер політики.
 * Відсутність профілю партнерки трактується як повна заборона (fail-closed), а не як згода.
 */
internal fun resolvePartnerPolicy(account: UserAccount?, isMuted: Boolean = false): SharingPolicy {
    if (isMuted) return SharingPolicy.failClosed()
    return account?.sharingPolicy ?: SharingPolicy.failClosed()
}

/** Чи можна показувати партнеру день/фазу/календар (B5-P0-02, B5-P1-10). */
internal fun isPartnerPhaseVisible(policy: SharingPolicy, isMuted: Boolean): Boolean =
    policy.sharePhase && !isMuted

/**
 * C6: підпис стану прийому КОК. Порядок гілок критичний:
 * прихований статус → пропуск (barrierDays) → перерва → прийнято → не позначено.
 * Пропущена активна таблетка важливіша за перерву, що настала.
 */
internal fun resolveCocSubText(
    sharePills: Boolean,
    isBreak: Boolean,
    barrierDays: Int,
    isPillTakenToday: Boolean
): String = when {
    !sharePills -> "Статус прийому приховано налаштуваннями приватності"
    barrierDays > 0 -> "Увага: потрібен бар'єрний захист $barrierDays дн. ⚠️"
    isBreak -> "Планова перерва • бар'єрний захист не потрібен"
    isPillTakenToday -> "Прийом за графіком ✅"
    else -> "Сьогоднішню таблетку ще не позначено ⏳"
}

/**
 * C6: радар КОК-режиму. У дні планової перерви (21/0, день 23) не можна
 * показувати «Таблетку ще не позначено ⏳» — таблетку приймати не потрібно.
 */
internal fun resolveCocRadar(
    sharePills: Boolean,
    isBreak: Boolean,
    barrierDays: Int,
    isPillTakenToday: Boolean,
    recommendedActions: List<EmpathySupportAction>
): EmpathyRadarData = when {
    !sharePills -> EmpathyRadarData(
        statusTitle = "Режим КОК • статус прийому приховано",
        adviceText = "Партнерка обмежила передавання даних про ліки. Не питайте, чи прийнято " +
            "таблетку, і не робіть висновків про контрацепцію — поважайте обрану межу приватності.",
        recommendedActions = recommendedActions,
        severityLevel = SeverityLevel.NORMAL
    )
    barrierDays > 0 -> EmpathyRadarData(
        statusTitle = "Увага: бар'єрний захист ⚠️",
        adviceText = "Був пропуск активної таблетки. За протоколом потрібен бар'єрний захист " +
            "(презерватив) протягом $barrierDays дн. Уточніть у лікаря або в інструкції препарату, " +
            "чи потрібна екстрена контрацепція.",
        recommendedActions = recommendedActions,
        severityLevel = SeverityLevel.MODERATE
    )
    isBreak -> EmpathyRadarData(
        statusTitle = "Дні перерви 🌸",
        adviceText = "Триває планова перерва (кровотеча відміни) — приймати активну таблетку сьогодні не потрібно.",
        recommendedActions = recommendedActions,
        severityLevel = SeverityLevel.NORMAL
    )
    isPillTakenToday -> EmpathyRadarData(
        statusTitle = "Прийом таблетки підтверджено ✅",
        adviceText = "Сьогоднішню таблетку позначено як прийняту. Овуляція пригнічена за умови " +
            "регулярного прийому за схемою. Продовжуйте підтримувати звичний ритм і не пропускайте прийом.",
        recommendedActions = recommendedActions,
        severityLevel = SeverityLevel.NORMAL
    )
    else -> EmpathyRadarData(
        statusTitle = "Таблетку ще не позначено ⏳",
        adviceText = "Сьогоднішній прийом поки не позначено. М'яко нагадайте про таблетку, не тиснучи й не лякаючи. " +
            "Схему та допустиме запізнення уточнюйте за інструкцією препарату або в лікаря.",
        recommendedActions = recommendedActions,
        severityLevel = SeverityLevel.NORMAL
    )
}

/**
 * BUG-UI-001: Перетворює DailyDocument на безпечний партнерський зріз із дотриманням Zero-Knowledge Privacy.
 * Сирі клінічні симптоми й точні торгові назви препаратів ніколи не передаються в зріз партнера,
 * а маскуються/агрегуються згідно з правилами шлюзу SharingPolicy.
 *
 * B5-P1-01 / B5-P2-03..06: кожна категорія гейтиться своїм прапорцем:
 * - настрій — лише shareMood (без «|| sharePain»);
 * - сон/БТТ — своїми прапорцями в [PartnerUiState];
 * - вода/кава — shareHabits;
 * - день менструації — sharePhase.
 */
fun DailyDocument?.toPartnerSummary(
    policy: SharingPolicy = SharingPolicy.failClosed(),
    isPeriod: Boolean = false,
    isMuted: Boolean = false
): PartnerWellbeingSummary {
    if (this == null) return PartnerWellbeingSummary()

    val effectivePolicy = if (isMuted) SharingPolicy.failClosed() else policy
    val sharePhase = effectivePolicy.sharePhase
    val shareSymptoms = effectivePolicy.shareSymptoms
    val shareMood = effectivePolicy.shareMood
    val shareEnergy = effectivePolicy.shareEnergy
    val shareHabits = effectivePolicy.shareHabits
    val canSharePills = effectivePolicy.sharePills

    // B5-P1-13: враховуємо і швидкі, і детальні симптоми; B5-P1-06: не маскуємо повторно —
    // серверний документ уже містить категорії, локальні рядки просто агрегуються нижче.
    val rawSymptoms = buildList {
        addAll(this@toPartnerSummary.quickSymptoms)
        addAll(this@toPartnerSummary.symptoms)
        if (isEmpty() && sosSymptom.isNotBlank() && sosSymptom != WELLBEING_ALL_OK_TEXT) add(sosSymptom)
    }.filter { it.isNotBlank() }.distinct()

    val abstractDiscomfortSummary = if (!shareSymptoms) {
        WELLBEING_HIDDEN_TEXT
    } else if (rawSymptoms.isNotEmpty()) {
        abstractDiscomfortMarker(rawSymptoms)
    } else {
        WELLBEING_ALL_OK_TEXT
    }

    // B5-P2-04: настрій керується ЛИШЕ shareMood.
    val moodLevel = if (shareMood) this.moodLevel else -1
    val (emoji, title) = if (!shareMood) {
        "—" to WELLBEING_HIDDEN_TEXT
    } else {
        when (moodLevel) {
            0 -> "😊" to "Відмінний"
            1 -> "🙂" to "Добрий"
            2 -> "😐" to "Нейтральний"
            3 -> "😔" to "Сумна"
            4 -> "😣" to "Важко"
            5 -> "😫" to "Біль"
            else -> "—" to "Не вказано"
        }
    }

    val energyLevel = if (shareEnergy) this.energyLevel else ""
    val energyTitle = if (!shareEnergy) {
        WELLBEING_HIDDEN_TEXT
    } else {
        when (energyLevel) {
            "LIGHTNING" -> "Максимум"
            "FULL" -> "Висока"
            "HALF" -> "Половина"
            "EMPTY" -> "Втомлена"
            "CROSSED" -> "Занепад"
            else -> "Не вказано"
        }
    }

    // BUG-UI-001: партнер бачить факт прийому знеболювального строго за дозволених sharePain і sharePills,
    // і строго в замаскованому вигляді «Прийнято призначений засіб» без торгових назв.
    val showPainkiller = effectivePolicy.sharePain && canSharePills
    val pillsCount = if (showPainkiller) this.totalPills else 0
    val maskedPillName = if (showPainkiller && (this.lastPillName.isNotBlank() || this.totalPills > 0)) {
        "Прийнято призначений засіб"
    } else ""
    val pillsSummary = if (showPainkiller) this.pillsSummary.map { "Прийнято призначений засіб" } else emptyList()
    val lastPillTime = if (showPainkiller) this.lastPillTime else ""

    // B5-P2-06: вода й кава — окрема згода «звички».
    val waterCount = if (shareHabits) this.totalWater else 0
    val coffeeCount = if (shareHabits) this.totalCoffee else 0

    // B5-P1-10: день менструації — лише за дозволеної фази.
    val showPeriod = sharePhase && isPeriod

    val hasDataToday = (shareMood && moodLevel >= 0) ||
        (shareEnergy && energyLevel.isNotBlank()) ||
        (shareHabits && (waterCount > 0 || coffeeCount > 0)) ||
        (showPainkiller && pillsCount > 0) ||
        (shareSymptoms && rawSymptoms.isNotEmpty()) ||
        showPeriod ||
        (effectivePolicy.shareSleep && (this.sleepMinutes ?: 0L) > 0L) ||
        (effectivePolicy.shareBbt && (this.bbt ?: 0.0) > 0.0)

    return PartnerWellbeingSummary(
        moodLevel = moodLevel,
        moodEmoji = emoji,
        moodTitle = title,
        energyLevel = energyLevel,
        energyIcon = energyLevel,
        energyTitle = energyTitle,
        sosSymptom = abstractDiscomfortSummary,
        waterCount = waterCount,
        coffeeCount = coffeeCount,
        pillsCount = pillsCount,
        lastWaterTime = if (shareHabits) this.lastWaterTime else "",
        lastCoffeeTime = if (shareHabits) this.lastCoffeeTime else "",
        lastPillTime = lastPillTime,
        lastPillName = maskedPillName,
        pillsSummary = pillsSummary,
        quickSymptoms = emptyList(), // BUG-UI-001: сирі симптоми ніколи не пробраються в модель партнера
        quickTags = emptyList(),      // сирі теги ізольовано
        isPeriodDay = showPeriod,
        notes = "",                   // сирі нотатки ізольовано
        hasDataToday = hasDataToday,
        hasEnergyData = energyLevel.isNotBlank()
    )
}

/**
 * B5-P2-08: абстрактний маркер дискомфорту, що розпізнає вже замасковані ZK-категорії
 * (канонічні англійські ключі `PAIN`, `EMOTIONAL_SENSITIVITY`, `SLEEP_DISTURBANCE`, `GENERAL_MALAISE` тощо).
 */
internal fun abstractDiscomfortMarker(symptoms: List<String>): String {
    val normalized = symptoms.map { it.trim().uppercase(java.util.Locale.ROOT) }
    fun hasAnyCategory(vararg keys: String) = normalized.any { it in keys }

    val hasPain = hasAnyCategory("PAIN", "PHYSICAL_DISCOMFORT")
    val hasFatigue = hasAnyCategory("FATIGUE")
    val hasEmotional = hasAnyCategory("EMOTIONAL_SENSITIVITY")
    val hasSleep = hasAnyCategory("SLEEP_DISTURBANCE")
    val hasHeadache = hasAnyCategory("HEAD_SENSITIVITY")

    return when {
        hasPain && hasFatigue -> "Фізичний дискомфорт і втома"
        hasPain -> "Відчувається дискомфорт"
        hasEmotional -> "Емоційна чутливість"
        hasSleep -> "Порушення сну"
        hasHeadache -> "Чутливість до шуму / мігрень"
        hasFatigue -> "Підвищена втомлюваність"
        else -> "Легке нездужання"
    }
}

/**
 * UI-стан екрана хлопця (PartnerDashboard).
 */
@Immutable
data class PartnerUiState(
    val partnerFirstName: String = "Партнерки",
    val partnerAccount: UserAccount? = null,
    val todayDoc: DailyDocument? = null,
    val prediction: CyclePrediction? = null,
    val circleMainText: String = "День 1",
    val circleSubText: String = "Фолікулярна фаза",
    val currentPhase: CyclePhase = CyclePhase.FOLLICULAR,
    val isContraceptiveMode: Boolean = false,
    val blisterState: BlisterState? = null,
    val isBlisterDataAvailable: Boolean = true,
    val isPillStatusShared: Boolean = true,
    val isProtected: Boolean = true,
    val wellbeing: PartnerWellbeingSummary = PartnerWellbeingSummary(),
    val empathyRadar: EmpathyRadarData = EmpathyRadarData(
        statusTitle = "Спокійний ритм дня",
        adviceText = "Гарний момент для теплого спілкування, спільного відпочинку та планів на вечір.",
        recommendedActions = emptyList(),
        severityLevel = SeverityLevel.NORMAL
    ),
    val activeBeacon: ActiveNeedBeacon? = null,
    val actionablePlan: PartnerActionablePlan? = null,
    val dashboardStyle: PartnerDashboardStyle = PartnerDashboardStyle.LIFESTYLE,
    val energyLevel: EnergyBarLevel = EnergyBarLevel.NORMAL,
    val dailyAdviceText: String = "",
    val advicePhaseEmoji: String = "💡",
    val delicateSymptoms: List<String> = emptyList(),
    val isEmergencyMute: Boolean = false,
    val isLoading: Boolean = false,
    val isPhaseShared: Boolean = true,
    val isWellbeingHidden: Boolean = false,
    val isResolvingBeacon: Boolean = false,
    val errorMessage: String? = null,
    val cycleDayNumber: Int = 1,
    val phaseText: String = "",
    val daysUntilPeriod: Long? = null,
    val isDelayed: Boolean = false,
    val cycleProgress: Float = 0f,
    val periodDurationDays: Int = 5,
    val cycleLengthDays: Int = 28,
    val completedActionIds: Set<String> = emptySet(),
    val daysUntilOvulation: Long? = null,
    val bbtReading: String? = null,
    val sleepHours: String? = null,
    val calendarMarkup: CalendarMarkup = CalendarMarkup()
) {
    val currentPhaseName: String
        get() = phaseText.ifEmpty { circleSubText }

    companion object {
        /**
         * C6: fail-closed стан партнерського екрана. Поки дані/політика не підтверджені
         * або завантаження впало, не можна показувати «День 1 • Фолікулярна фаза» і не можна
         * стверджувати рівень захисту.
         */
        fun failClosed(isLoading: Boolean = true): PartnerUiState = PartnerUiState(
            partnerFirstName = "Партнерки",
            isLoading = isLoading,
            isPhaseShared = false,
            isWellbeingHidden = true,
            isPillStatusShared = false,
            isProtected = false,
            circleMainText = "Очікування даних",
            circleSubText = HIDDEN_PHASE_TEXT,
            phaseText = HIDDEN_PHASE_TEXT,
            cycleDayNumber = 0,
            wellbeing = PartnerWellbeingSummary(hasDataToday = false)
        )
    }
}

/**
 * ViewModel для екрана хлопця (режим спостерігача й надсилання підтримки).
 */
class PartnerViewModel(
    private val repository: FirebaseRepository,
    private val predictor: PhasePredictor = PhasePredictor(),
    private val empathyEngine: TacticalEmpathyEngine = TacticalEmpathyEngine(),
    private val tacticalEmpathyEngine: TacticalEmpathyEngine = TacticalEmpathyEngine(),
    private val settingsManager: SettingsManager? = null,
    serverTimeProvider: ServerTimeProvider? = null
) : ViewModel() {

    private val _uiState = MutableStateFlow(PartnerUiState.failClosed(isLoading = true))
    val uiState: StateFlow<PartnerUiState> = _uiState.asStateFlow()

    private val _completedActionIds = MutableStateFlow<Set<String>>(emptySet())
    private var activePairId: String? = null
    private var observeJob: Job? = null
    private var beaconTickerJob: Job? = null
    private var snapshotJob: Job? = null
    private val dateFormatter = DateTimeFormatter.ISO_LOCAL_DATE
    private var cachedAdviceOutput: AdviceOutput? = null
    private var cachedAdvicePairId: String? = null
    private var cachedCocRegimen: CocRegimen = CocRegimen.SCHEME_21_7
    private var cachedPackStartDateIso: String? = null
    private var cachedCocPillTime: String = "21:00"
    private var cachedTakenDates: Set<LocalDate> = emptySet()

    /**
     * B5-P0-03: час для перевірки Emergency Mute беремо в ServerTimeProvider,
     * а не з `updatedAt` профілю. Провайдер репозиторію перевикористовується, щоб не втрачати калібрування.
     */
    private val serverTime: ServerTimeProvider =
        serverTimeProvider ?: (repository as? FirebaseRepositoryImpl)?.serverTimeProvider ?: ServerTimeProvider()

    private fun currentServerTimeMillis(): Long = serverTime.currentServerTimeMillis()

    init {
        settingsManager?.let { sm ->
            viewModelScope.launch {
                sm.partnerDashboardStyle.collect { style ->
                    _uiState.update { current ->
                        // B5-P2-01: кеш поради чинний лише для поточної пари.
                        val updatedAdvice = if (cachedAdvicePairId == activePairId) {
                            cachedAdviceOutput?.getText(style)
                        } else null
                        current.copy(dashboardStyle = style, dailyAdviceText = updatedAdvice ?: current.dailyAdviceText)
                    }
                }
            }
            viewModelScope.launch {
                sm.cocRegimen.collect { reg ->
                    cachedCocRegimen = reg
                }
            }
            viewModelScope.launch {
                sm.packStartDate.collect { dateIso ->
                    cachedPackStartDateIso = dateIso
                }
            }
            viewModelScope.launch {
                sm.cocPillTime.collect { raw ->
                    cachedCocPillTime = raw
                }
            }
            viewModelScope.launch {
                combine(sm.partnerCompletedActionsDate, sm.partnerCompletedActions) { date, idsStr ->
                    val todayStr = LocalDate.now().format(dateFormatter)
                    if (date == todayStr && !idsStr.isNullOrBlank()) {
                        idsStr.split(",").map { it.trim() }.filter { it.isNotEmpty() }.toSet()
                    } else {
                        emptySet()
                    }
                }.collect { ids ->
                    _completedActionIds.value = ids
                    _uiState.update { state ->
                        val updatedPlan = state.actionablePlan?.let { plan ->
                            plan.copy(
                                items = plan.items.map { item ->
                                    item.copy(isCompleted = ids.contains(item.id))
                                }
                            )
                        }
                        state.copy(
                            completedActionIds = ids,
                            actionablePlan = updatedPlan
                        )
                    }
                }
            }
        }
    }

    private val _isRefreshing = MutableStateFlow(false)
    val isRefreshing: StateFlow<Boolean> = _isRefreshing.asStateFlow()

    private var activeUid: String = ""
    @Volatile private var lastAccount: UserAccount? = null
    @Volatile private var lastDoc: DailyDocument? = null
    private var lastPairData: PairData? = null

    /**
     * Разовий скид усіх кешів під час зміни пари/розриву зв'язки (B5-P1-07, B5-P2-01).
     * Чужі дані не повинні переживати зміну партнерки ні на секунду.
     */
    fun clearPartnerState() {
        activePairId = null
        activeUid = ""
        lastAccount = null
        lastDoc = null
        lastPairData = null
        cachedAdviceOutput = null
        cachedAdvicePairId = null
        cachedTakenDates = emptySet()
        _completedActionIds.value = emptySet()
        cancelJobs()
        _uiState.value = PartnerUiState.failClosed(isLoading = true)
    }

    /**
     * Разове завантаження стану партнерки під час відкриття екрана (One-Shot).
     */
    fun loadInitialState(pairId: String, currentUid: String) {
        val trimmedPairId = pairId.trim()
        if (trimmedPairId.isBlank()) {
            clearPartnerState()
            return
        }

        val isSamePair = trimmedPairId == activePairId
        if (!isSamePair) {
            // B5-P1-07: зміна пари — повністю новий екран, без залишків старої партнерки.
            lastAccount = null
            lastDoc = null
            lastPairData = null
            cachedAdviceOutput = null
            cachedAdvicePairId = null
            cachedTakenDates = emptySet()
            _completedActionIds.value = emptySet()
            _uiState.value = PartnerUiState.failClosed(isLoading = true)
        }

        activePairId = trimmedPairId
        activeUid = currentUid
        _uiState.update { it.copy(isLoading = true) }

        observeJob?.cancel()
        beaconTickerJob?.cancel()
        snapshotJob?.cancel()

        val requestedPairId = trimmedPairId

        // EMPATHY-03 + B5-P0-03: хвилинний тікер перераховує і TTL маяка, і строк Emergency Mute,
        // тому режим тиші спливає сам без перезапуску застосунку.
        // Тікер живе на Dispatchers.Default: віртуальний годинник runTest його не рухає,
        // інакше періодичний цикл робить advanceUntilIdle нескінченним.
        beaconTickerJob = viewModelScope.launch(Dispatchers.Default) {
            while (isActive) {
                delay(60_000L)
                // C6: читання/запис mutable-полів і складання стану виконуються
                // на Main, інакше тікер ганяється з observeJob/snapshotJob.
                withContext(Dispatchers.Main.immediate) {
                    if (activePairId != requestedPairId) return@withContext
                    applySnapshotToState(lastAccount, lastDoc, requestedPairId, activeUid, lastPairData)
                }
            }
        }

        // Live-слухач SOS-маяка й зв'язки пари (єдиний live-listener)
        observeJob = viewModelScope.launch {
            repository.observePair(requestedPairId)
                .collect { pairData ->
                    if (activePairId != requestedPairId) return@collect
                    lastPairData = pairData
                    // Історія КОК оновлюється до перескладання стану, щоб статус таблетки був актуальним.
                    refreshCocHistory(requestedPairId)
                    applySnapshotToState(lastAccount, lastDoc, requestedPairId, activeUid, pairData)
                }
        }

        snapshotJob = viewModelScope.launch {
            val todayStr = LocalDate.now().format(dateFormatter)
            val result = repository.getPartnerSnapshot(requestedPairId, todayStr)
            if (activePairId != requestedPairId) return@launch
            result
                .onSuccess { (account, doc) ->
                    lastAccount = account
                    lastDoc = doc
                    refreshCocHistory(requestedPairId)
                    applySnapshotToState(account, doc, requestedPairId, currentUid, lastPairData)
                }
                .onFailure {
                    // C6: збій завантаження — залишаємося fail-closed. Жодного «День 1 •
                    // Фолікулярна фаза»: фаза й захист не підтверджені.
                    _uiState.update { s ->
                        PartnerUiState.failClosed(isLoading = false).copy(
                            dashboardStyle = s.dashboardStyle,
                            // SOS-маяк — явна дія дівчини, він не повинен зникати під час збою снапшота.
                            activeBeacon = s.activeBeacon,
                            errorMessage = "Не вдалося завантажити дані партнерки. Потягніть екран, щоб повторити."
                        )
                    }
                }
        }
    }

    /**
     * Завантажує дані дівчини за спільним pairId та ідентифікатором поточного користувача (зворотна сумісність).
     */
    fun loadPartnerData(pairId: String, currentUid: String) {
        loadInitialState(pairId, currentUid)
    }

    /**
     * Pull-to-Refresh: примусове оновлення з мережі.
     */
    fun refreshNow() {
        val pairId = activePairId?.trim().orEmpty()
        if (pairId.isBlank() || _isRefreshing.value) return
        _isRefreshing.value = true
        viewModelScope.launch {
            val todayStr = LocalDate.now().format(dateFormatter)
            repository.getPartnerSnapshot(pairId, todayStr)
                .onSuccess { (account, doc) ->
                    if (activePairId != pairId) return@onSuccess
                    lastAccount = account
                    lastDoc = doc
                    refreshCocHistory(pairId)
                    applySnapshotToState(account, doc, pairId, activeUid, lastPairData)
                }
                .onFailure {
                    if (activePairId == pairId) {
                        _uiState.update { state ->
                            state.copy(errorMessage = "Оновлення не вдалося: перевірте з'єднання.")
                        }
                    }
                }
            _isRefreshing.value = false
        }
    }

    /**
     * B5-P1-02/B5-P1-03: історія прийому КОК будується лише за реальними маркерами
     * `DailyDocument.isCocPillTaken`, а не за загальним лічильником ліків.
     */
    private suspend fun refreshCocHistory(pairId: String) {
        if (lastAccount?.isContraceptiveMode != true) return
        repository.getDailyDocuments(pairId, limit = 60)
            .onSuccess { docs ->
                if (activePairId != pairId) return@onSuccess
                cachedTakenDates = docs
                    .filter { it.isCocPillTaken }
                    .mapNotNull { predictor.parseDate(it.date) }
                    .toSet()
            }
    }

    private fun applySnapshotToState(
        partnerAccount: UserAccount?,
        todayDoc: DailyDocument?,
        pairId: String,
        currentUid: String,
        pairData: PairData? = lastPairData
    ) {
        // Ізоляція поколінь: знімок старої пари не застосовується до нової.
        if (pairId != activePairId) return

        val completedIds = _completedActionIds.value
        val name = partnerAccount?.firstName?.trim()?.takeIf { !it.isNullOrBlank() } ?: "Партнерки"
        val serverNow = currentServerTimeMillis()

        // Маяк — явна дія дівчини, він не залежить від політики й залишається видимим.
        // B5-P2-21: getEffectiveBeacon сам відсікає resolved/прострочені/«майбутні» сигнали за серверним часом.
        val effectiveBeacon = pairData?.getEffectiveBeacon(serverNow)

        // B5-P0-04 + B5-P2-17: без валідного профілю партнерки нічого не показуємо.
        // Акаунт самого хлопця або не-дівчини не може бути джерелом партнерських даних.
        if (partnerAccount == null ||
            !partnerAccount.isGirl ||
            (currentUid.isNotBlank() && partnerAccount.uid == currentUid)
        ) {
            _uiState.value = PartnerUiState.failClosed(isLoading = true).copy(
                partnerFirstName = name,
                wellbeing = PartnerWellbeingSummary(hasDataToday = false),
                activeBeacon = effectiveBeacon,
                dashboardStyle = _uiState.value.dashboardStyle,
                completedActionIds = completedIds
            )
            return
        }

        val policy = resolvePartnerPolicy(partnerAccount)
        val isMuted = policy.isEmergencyMuteActive(serverNow)
        val phaseVisible = isPartnerPhaseVisible(policy, isMuted)
        val anySharing = policy.hasAnyWellbeingCategoryEnabled()

        val style = _uiState.value.dashboardStyle

        if (isMuted) {
            // B5-P2-02: у mute-режимі лише нейтральний план тиші, без романтики.
            cachedAdviceOutput = null
            cachedAdvicePairId = null
            val radar = empathyEngine.evaluate(
                EmpathyContext(
                    phase = CyclePhase.FOLLICULAR,
                    cycleDay = 1,
                    todayDoc = null,
                    sharingPolicy = policy,
                    isEmergencyMute = true
                )
            )
            val tacticalPlan = tacticalEmpathyEngine.generateActionPlan(
                phase = CyclePhase.FOLLICULAR,
                symptoms = emptyList(),
                activeBeacon = effectiveBeacon,
                completedActionIds = completedIds,
                isEmergencyMute = true,
                hasDataToday = false
            )
            _uiState.update { current ->
                current.copy(
                    partnerFirstName = name,
                    partnerAccount = partnerAccount,
                    todayDoc = null,
                    prediction = null,
                    circleMainText = "Режим тиші 🕊️",
                    circleSubText = "Партнерка увімкнула режим тиші",
                    currentPhase = CyclePhase.FOLLICULAR,
                    dashboardStyle = style,
                    wellbeing = PartnerWellbeingSummary(
                        notes = "Партнерка тимчасово увімкнула режим тиші",
                        hasDataToday = false
                    ),
                    empathyRadar = radar,
                    activeBeacon = effectiveBeacon,
                    actionablePlan = tacticalPlan,
                    isEmergencyMute = true,
                    isLoading = false,
                    isPhaseShared = false,
                    isWellbeingHidden = true,
                    cycleDayNumber = 0,
                    phaseText = HIDDEN_PHASE_TEXT,
                    daysUntilPeriod = null,
                    isDelayed = false,
                    cycleProgress = 0f,
                    periodDurationDays = partnerAccount.averagePeriodLength.coerceIn(2, 9),
                    cycleLengthDays = partnerAccount.averageCycleLength.coerceIn(18, 55),
                    completedActionIds = completedIds,
                    energyLevel = EnergyBarLevel.NORMAL,
                    dailyAdviceText = radar.adviceText,
                    advicePhaseEmoji = "💡",
                    delicateSymptoms = emptyList(),
                    daysUntilOvulation = null,
                    bbtReading = null,
                    sleepHours = null,
                    calendarMarkup = CalendarMarkup(),
                    isContraceptiveMode = false,
                    blisterState = null,
                    isBlisterDataAvailable = true,
                    isPillStatusShared = policy.sharePills,
                    isProtected = false,
                    errorMessage = null
                )
            }
            return
        }

        val rawSummary = pairData?.effectiveCycleSummary
        val humanSummary = rawSummary?.sanitizedForPolicy(policy, isMuted = false)
        val hiddenSummary = humanSummary == null ||
            humanSummary.currentPhase == PartnerCycleSummary.HIDDEN_PHASE ||
            humanSummary.cycleDayNumber <= 0

        val isPartnerInCoc = partnerAccount.isContraceptiveMode
        val isPeriod = todayDoc != null && predictor.isPeriodDayEntry(todayDoc)
        val wellbeing = todayDoc.toPartnerSummary(policy, isPeriod = isPeriod, isMuted = false)
        val energyRaw = if (policy.shareEnergy) todayDoc?.energyLevel else null

        // Симптоми вже надійшли в замаскованому вигляді (B5-P1-06): повторно не маскуємо.
        val symptomsList = if (policy.shareSymptoms) {
            (todayDoc?.quickSymptoms.orEmpty() + todayDoc?.symptoms.orEmpty())
                .filter { it.isNotBlank() }
                .distinct()
        } else emptyList()

        val bbtReading: String? = if (policy.shareBbt && todayDoc?.bbt != null && todayDoc.bbt!! > 35.0) {
            String.format(java.util.Locale.US, "%.1f °C", todayDoc.bbt!!)
        } else null

        val sleepHours: String? = if (policy.shareSleep && todayDoc?.sleepMinutes != null && todayDoc.sleepMinutes!! > 0) {
            val h = todayDoc.sleepMinutes!! / 60.0
            String.format(java.util.Locale.US, "%.1f ч", h)
        } else null

        // B5-P0-02 / B5-P1-10: фаза прихована політикою — жодних реальних днів, фаз, календаря.
        if (!phaseVisible) {
            cachedAdviceOutput = null
            cachedAdvicePairId = null
            val neutralAdvice = AdviceRuleEngine.hiddenPhaseAdvice()
            val radar = EmpathyRadarData(
                statusTitle = "Фазу приховано налаштуваннями приватності",
                adviceText = neutralAdvice.getText(style),
                recommendedActions = emptyList(),
                severityLevel = SeverityLevel.NORMAL
            )
            val tacticalPlan = tacticalEmpathyEngine.generatePhaseNeutralPlan(
                symptoms = symptomsList,
                activeBeacon = effectiveBeacon,
                energyLevel = energyRaw.orEmpty(),
                pillsCount = if (policy.sharePain && policy.sharePills) todayDoc?.totalPills ?: 0 else 0,
                waterCount = if (policy.shareHabits) todayDoc?.totalWater ?: 0 else 0,
                completedActionIds = completedIds,
                hasDataToday = wellbeing.hasDataToday
            )
            _uiState.update { current ->
                current.copy(
                    partnerFirstName = name,
                    partnerAccount = partnerAccount,
                    todayDoc = null,
                    prediction = null,
                    circleMainText = "Дані циклу приховано",
                    circleSubText = HIDDEN_PHASE_TEXT,
                    currentPhase = CyclePhase.FOLLICULAR,
                    dashboardStyle = style,
                    isContraceptiveMode = false,
                    blisterState = null,
                    isBlisterDataAvailable = true,
                    isPillStatusShared = policy.sharePills,
                    isProtected = false,
                    wellbeing = wellbeing,
                    empathyRadar = radar,
                    activeBeacon = effectiveBeacon,
                    actionablePlan = tacticalPlan,
                    isEmergencyMute = false,
                    isLoading = false,
                    isPhaseShared = false,
                    isWellbeingHidden = !anySharing,
                    cycleDayNumber = 0,
                    phaseText = HIDDEN_PHASE_TEXT,
                    daysUntilPeriod = null,
                    isDelayed = false,
                    cycleProgress = 0f,
                    periodDurationDays = 5,
                    cycleLengthDays = 28,
                    completedActionIds = completedIds,
                    energyLevel = toEnergyBarLevel(energyRaw),
                    dailyAdviceText = neutralAdvice.getText(style),
                    advicePhaseEmoji = neutralAdvice.phaseEmoji,
                    delicateSymptoms = emptyList(),
                    daysUntilOvulation = null,
                    bbtReading = bbtReading,
                    sleepHours = sleepHours,
                    calendarMarkup = CalendarMarkup(),
                    errorMessage = null
                )
            }
            return
        }

        val today = LocalDate.now()
        val calendarMarkup = CalendarMarkup(
            loggedPeriodDates = emptySet(),
            predictedPeriodDates = humanSummary?.predictedPeriodDates
                ?.mapNotNull { predictor.parseDate(it) }?.toSet().orEmpty(),
            ovulationDates = humanSummary?.ovulationDates
                ?.mapNotNull { predictor.parseDate(it) }?.toSet().orEmpty(),
            fertileDates = humanSummary?.fertileDates
                ?.mapNotNull { predictor.parseDate(it) }?.toSet().orEmpty()
        )

        if (isPartnerInCoc) {
            applyCocState(
                partnerAccount = partnerAccount,
                name = name,
                policy = policy,
                todayDoc = todayDoc,
                today = today,
                style = style,
                completedIds = completedIds,
                effectiveBeacon = effectiveBeacon,
                wellbeing = wellbeing,
                symptomsList = symptomsList,
                energyRaw = energyRaw,
                bbtReading = bbtReading,
                sleepHours = sleepHours,
                calendarMarkup = calendarMarkup
            )
            return
        }

        val prediction = predictor.analyze(if (todayDoc != null) listOf(todayDoc) else emptyList(), partnerAccount, today)

        val candidateStartDate = humanSummary?.cycleStartDate?.takeIf { it.isNotBlank() }?.let { predictor.parseDate(it) }
            ?: partnerAccount.lastPeriodDate?.takeIf { it.isNotBlank() }?.let { predictor.parseDate(it) }

        val avgCycleLength = (humanSummary?.cycleLengthDays ?: prediction?.averageCycleLength?.toInt() ?: partnerAccount.averageCycleLength ?: 28).coerceIn(18, 55)
        val avgPeriodLength = (humanSummary?.periodDurationDays ?: prediction?.averagePeriodDuration?.toInt() ?: partnerAccount.averagePeriodLength ?: 5).coerceIn(2, 9)
        val projectionMetrics = com.bileneret.cycletracker.services.CycleMetrics(averageCycleLength = avgCycleLength, averagePeriodLength = avgPeriodLength)

        val projectedDay = if (candidateStartDate != null) {
            (java.time.temporal.ChronoUnit.DAYS.between(candidateStartDate, today) + 1).toInt().coerceAtLeast(1)
        } else {
            (humanSummary?.cycleDayNumber ?: prediction?.currentCycleDay ?: 1).coerceAtLeast(1)
        }

        val projectedPhase = if (candidateStartDate != null) {
            predictor.detectCurrentPhase(today, candidateStartDate, projectionMetrics, if (todayDoc != null) listOf(todayDoc) else emptyList())
        } else if (hiddenSummary) {
            prediction?.currentPhase ?: CyclePhase.FOLLICULAR
        } else {
            runCatching { CyclePhase.valueOf(humanSummary!!.currentPhase) }.getOrDefault(CyclePhase.FOLLICULAR)
        }

        val (circleMain, circleSub, phase) = if (humanSummary != null && !hiddenSummary &&
            (candidateStartDate == null || projectedDay == humanSummary.cycleDayNumber)
        ) {
            val p = runCatching { CyclePhase.valueOf(humanSummary.currentPhase) }.getOrDefault(projectedPhase)
            val main = when (p) {
                CyclePhase.DELAYED -> {
                    val delayed = (humanSummary.cycleDayNumber - humanSummary.cycleLengthDays).coerceAtLeast(1)
                    "У $name затримка $delayed дн."
                }
                else -> "У $name ${humanSummary.cycleDayNumber}-й день"
            }
            val sub = humanSummary.phaseSubtitle.ifBlank { phaseSubtitle(p, humanSummary.isOvulationConfirmed) }
            Triple(main, sub, p)
        } else if (candidateStartDate != null) {
            val p = projectedPhase
            val main = when (p) {
                CyclePhase.DELAYED -> {
                    val delayed = (projectedDay - avgCycleLength).coerceAtLeast(1)
                    "У $name затримка $delayed дн."
                }
                else -> "У $name $projectedDay-й день"
            }
            Triple(main, phaseSubtitle(p, humanSummary?.isOvulationConfirmed == true), p)
        } else if (prediction != null) {
            val p = prediction.currentPhase
            val main = when (p) {
                CyclePhase.DELAYED -> {
                    if (prediction.isPcosMode) {
                        "У $name ${prediction.currentCycleDay}-й день"
                    } else {
                        val delayed = prediction.currentCycleDay - prediction.averageCycleLength.toInt()
                        "У $name затримка $delayed дн."
                    }
                }
                else -> "У $name ${prediction.currentCycleDay}-й день"
            }
            val sub = when (p) {
                CyclePhase.DELAYED -> if (prediction.isPcosMode) "Індивідуальний ритм 🌸" else "Затримка циклу ⏳"
                else -> phaseSubtitle(p, prediction.isOvulationConfirmedByBiomarkers)
            }
            Triple(main, sub, p)
        } else {
            Triple(
                if (isPeriod) "У $name 1-й день" else "У $name новий цикл",
                if (isPeriod) "Період менструації 🌸" else "Очікування даних",
                CyclePhase.FOLLICULAR
            )
        }

        val isDelayed = phase == CyclePhase.DELAYED || humanSummary?.isDelayed == true ||
            (candidateStartDate != null && projectedDay > avgCycleLength)
        val cycleLen = avgCycleLength
        val periodDuration = avgPeriodLength
        val daysUntilPeriod: Long? = if (isDelayed) {
            0L
        } else if (candidateStartDate != null) {
            java.time.temporal.ChronoUnit.DAYS.between(today, candidateStartDate.plusDays(cycleLen.toLong())).coerceAtLeast(0)
        } else {
            humanSummary?.daysUntilPeriod ?: prediction?.daysUntilNextCycle
        }
        val cycleProgress = if (candidateStartDate != null) {
            (projectedDay.toFloat() / cycleLen.toFloat()).coerceIn(0f, 1f)
        } else {
            humanSummary?.cycleProgress ?: (projectedDay.toFloat() / cycleLen.toFloat()).coerceIn(0f, 1f)
        }

        // B5-P1-01: вектор самопочуття вже санітизовано політикою (sanitizedForPolicy).
        val wellbeingVector = DailyWellbeingVector.fromMap(humanSummary?.wellbeingVector)
        val delayDays = humanSummary?.delayDays ?: if (isDelayed) {
            (projectedDay - cycleLen).coerceAtLeast(1)
        } else 0
        val isFertile = humanSummary?.currentPhase.equals("OVULATORY", ignoreCase = true) ||
            phase == CyclePhase.OVULATORY ||
            (prediction != null && !today.isBefore(prediction.fertilityWindowStart) && !today.isAfter(prediction.fertilityWindowEnd))

        val adviceOutput = AdviceRuleEngine.resolve(
            currentPhase = humanSummary?.currentPhase ?: phase.name,
            wellbeing = wellbeingVector,
            daysUntilPeriod = daysUntilPeriod,
            isBeaconActive = effectiveBeacon != null,
            isDelayed = isDelayed,
            delayDays = delayDays,
            isFertileWindow = isFertile,
            beaconType = effectiveBeacon?.type,
            cycleDay = projectedDay,
            periodDurationDays = periodDuration,
            hasData = todayDoc != null || humanSummary != null
        )
        // B5-P2-01: кеш поради прив'язаний до пари; у mute/КОК він не використовується.
        cachedAdviceOutput = adviceOutput
        cachedAdvicePairId = pairId
        val adviceText = adviceOutput.getText(style)

        val radar = empathyEngine.evaluate(
            EmpathyContext(
                phase = phase,
                cycleDay = projectedDay,
                todayDoc = todayDoc,
                sharingPolicy = policy,
                isEmergencyMute = false
            )
        )

        val tacticalPlan = tacticalEmpathyEngine.generateActionPlan(
            phase = phase,
            symptoms = symptomsList,
            activeBeacon = effectiveBeacon,
            energyLevel = energyRaw.orEmpty(),
            pillsCount = if (policy.sharePain && policy.sharePills) todayDoc?.totalPills ?: 0 else 0,
            waterCount = if (policy.shareHabits) todayDoc?.totalWater ?: 0 else 0,
            completedActionIds = completedIds,
            hasDataToday = wellbeing.hasDataToday
        )

        val daysUntilOvulation: Long? = prediction?.predictedOvulationDate?.let { ovDate ->
            val diff = java.time.temporal.ChronoUnit.DAYS.between(today, ovDate)
            if (diff >= 0) diff else null
        }

        _uiState.update { current ->
            current.copy(
                partnerFirstName = name,
                partnerAccount = partnerAccount,
                todayDoc = null,
                prediction = prediction,
                circleMainText = circleMain,
                circleSubText = circleSub,
                currentPhase = phase,
                dashboardStyle = style,
                isContraceptiveMode = false,
                blisterState = null,
                isBlisterDataAvailable = true,
                isPillStatusShared = policy.sharePills,
                isProtected = true,
                wellbeing = wellbeing,
                empathyRadar = radar,
                activeBeacon = effectiveBeacon,
                actionablePlan = tacticalPlan,
                isEmergencyMute = false,
                isLoading = false,
                isPhaseShared = true,
                isWellbeingHidden = !anySharing,
                cycleDayNumber = projectedDay,
                phaseText = circleSub,
                daysUntilPeriod = daysUntilPeriod,
                isDelayed = isDelayed,
                cycleProgress = cycleProgress,
                periodDurationDays = periodDuration,
                cycleLengthDays = cycleLen,
                completedActionIds = completedIds,
                energyLevel = toEnergyBarLevel(energyRaw),
                dailyAdviceText = adviceText,
                advicePhaseEmoji = adviceOutput.phaseEmoji,
                delicateSymptoms = if (policy.shareSymptoms &&
                    wellbeing.sosSymptom.isNotBlank() &&
                    wellbeing.sosSymptom != WELLBEING_ALL_OK_TEXT &&
                    wellbeing.sosSymptom != WELLBEING_HIDDEN_TEXT
                ) listOf(wellbeing.sosSymptom) else emptyList(),
                daysUntilOvulation = daysUntilOvulation,
                bbtReading = bbtReading,
                sleepHours = sleepHours,
                calendarMarkup = calendarMarkup,
                errorMessage = null
            )
        }
    }

    /**
     * Гілка КОК. B5-P1-02/03/04/14, B5-P2-09..11, B4B-20:
     * - номер таблетки рахується від реальної дати упаковки, а не від «сьогодні»;
     * - у дні перерви показується «Перерва: день N з M»;
     * - статус прийому — лише за blisterState/isCocPillTaken, ніколи за загальним totalPills;
     * - строк бар'єрного захисту береться з рекомендації, а не хардкодиться.
     */
    private fun applyCocState(
        partnerAccount: UserAccount,
        name: String,
        policy: SharingPolicy,
        todayDoc: DailyDocument?,
        today: LocalDate,
        style: PartnerDashboardStyle,
        completedIds: Set<String>,
        effectiveBeacon: ActiveNeedBeacon?,
        wellbeing: PartnerWellbeingSummary,
        symptomsList: List<String>,
        energyRaw: String?,
        bbtReading: String?,
        sleepHours: String?,
        calendarMarkup: CalendarMarkup
    ) {
        cachedAdviceOutput = null
        cachedAdvicePairId = null

        val effectiveRegimen = runCatching { CocRegimen.fromString(partnerAccount.cocRegimen) }
            .getOrDefault(cachedCocRegimen)
        val packStartDate = cachedPackStartDateIso?.let { predictor.parseDate(it) }
        val takenDates = cachedTakenDates.toMutableSet().apply {
            if (todayDoc?.isCocPillTaken == true) {
                predictor.parseDate(todayDoc.date)?.let { add(it) }
            }
        }
        val scheduledTime = runCatching { LocalTime.parse(cachedCocPillTime) }
            .getOrDefault(LocalTime.of(21, 0))

        val blisterState: BlisterState? = packStartDate?.let { start ->
            predictor.calculateBlisterState(
                regimen = effectiveRegimen,
                packStartDate = start,
                today = today,
                takenDates = takenDates,
                scheduledTime = scheduledTime,
                realToday = today
            )
        }

        val cocRecommendedActions = listOf(
            EmpathySupportAction(SupportActionType.MEDICINE, "Нагадати про таблетку", "💊"),
            EmpathySupportAction(SupportActionType.TEA, "Купити воду", "💧"),
            EmpathySupportAction(SupportActionType.HUG, "Дізнатися самопочуття", "🌸")
        )

        // Немає даних про упаковку: не можна стверджувати ні «захист активний», ні номер таблетки.
        if (blisterState == null) {
            val radar = EmpathyRadarData(
                statusTitle = "Режим КОК • дані про упаковку недоступні",
                adviceText = "Дату початку упаковки не передано застосунку, тому статус таблетки й рівень захисту " +
                    "підтвердити не можна. Не робіть висновків про контрацепцію: орієнтуйтеся на те, що партнерка " +
                    "повідомляє сама, і уточнюйте деталі в лікаря.",
                recommendedActions = cocRecommendedActions,
                severityLevel = SeverityLevel.MODERATE
            )
            val plan = tacticalEmpathyEngine.generatePhaseNeutralPlan(
                symptoms = symptomsList,
                activeBeacon = effectiveBeacon,
                energyLevel = energyRaw.orEmpty(),
                pillsCount = if (policy.sharePain && policy.sharePills) todayDoc?.totalPills ?: 0 else 0,
                waterCount = if (policy.shareHabits) todayDoc?.totalWater ?: 0 else 0,
                completedActionIds = completedIds,
                hasDataToday = wellbeing.hasDataToday
            )
            _uiState.update { current ->
                current.copy(
                    partnerFirstName = name,
                    partnerAccount = partnerAccount,
                    todayDoc = null,
                    prediction = null,
                    circleMainText = "Режим КОК",
                    circleSubText = COC_PACK_UNAVAILABLE_TEXT,
                    currentPhase = CyclePhase.HORMONAL_PROTECTION,
                    dashboardStyle = style,
                    isContraceptiveMode = true,
                    blisterState = null,
                    isBlisterDataAvailable = false,
                    isPillStatusShared = policy.sharePills,
                    isProtected = false,
                    wellbeing = wellbeing,
                    empathyRadar = radar,
                    activeBeacon = effectiveBeacon,
                    actionablePlan = plan,
                    isEmergencyMute = false,
                    isLoading = false,
                    isPhaseShared = true,
                    isWellbeingHidden = !policy.hasAnyWellbeingCategoryEnabled(),
                    cycleDayNumber = 0,
                    phaseText = "Гормональний захист 💊",
                    daysUntilPeriod = null,
                    isDelayed = false,
                    cycleProgress = 0f,
                    periodDurationDays = effectiveRegimen.placeboPills,
                    cycleLengthDays = effectiveRegimen.totalPills,
                    completedActionIds = completedIds,
                    energyLevel = toEnergyBarLevel(energyRaw),
                    dailyAdviceText = radar.adviceText,
                    advicePhaseEmoji = "💊",
                    delicateSymptoms = emptyList(),
                    daysUntilOvulation = null,
                    bbtReading = bbtReading,
                    sleepHours = sleepHours,
                    calendarMarkup = calendarMarkup,
                    errorMessage = null
                )
            }
            return
        }

        val regimen = blisterState.regimen
        val breakLength = if (regimen.hasBreakDays) 7 else regimen.placeboPills
        val breakDay = if (breakLength > 0) (blisterState.currentDayInPack - regimen.activePills).coerceAtLeast(0) else 0
        val isBreak = breakDay > 0
        val todayStatus = blisterState.todayPill?.status
        val isPillTakenToday = todayStatus in COC_TAKEN_STATUSES
        val barrierDays = blisterState.recommendation?.barrierProtectionRequiredDays ?: 0
        val isProtected = blisterState.recommendation == null

        val cocPhase = if (isBreak) CyclePhase.WITHDRAWAL_BLEEDING else CyclePhase.HORMONAL_PROTECTION
        val cocMain = if (isBreak) {
            "Перерва: день $breakDay з $breakLength"
        } else {
            "Таблетка ${blisterState.currentDayInPack} з ${regimen.totalPills}"
        }
        // C6: порядок гілок фіксований — пропуск важливіший за перерву.
        val cocSub = resolveCocSubText(
            sharePills = policy.sharePills,
            isBreak = isBreak,
            barrierDays = barrierDays,
            isPillTakenToday = isPillTakenToday
        )
        val cocPhaseText = if (isBreak) "Кровотеча відміни 🌸" else "Гормональний захист 💊"
        val cocCycleProgress = if (isBreak) {
            (breakDay.toFloat() / breakLength.toFloat()).coerceIn(0f, 1f)
        } else {
            (blisterState.currentDayInPack.toFloat() / regimen.totalPills.toFloat().coerceAtLeast(1f)).coerceIn(0f, 1f)
        }

        // B5-P1-04 + C6: єдина fail-closed логіка радара КОК (включно з днями перерви).
        val radar = resolveCocRadar(
            sharePills = policy.sharePills,
            isBreak = isBreak,
            barrierDays = barrierDays,
            isPillTakenToday = isPillTakenToday,
            recommendedActions = cocRecommendedActions
        )

        val tacticalPlan = tacticalEmpathyEngine.generateActionPlan(
            phase = cocPhase,
            symptoms = symptomsList,
            activeBeacon = effectiveBeacon,
            energyLevel = energyRaw.orEmpty(),
            pillsCount = if (policy.sharePain && policy.sharePills) todayDoc?.totalPills ?: 0 else 0,
            waterCount = if (policy.shareHabits) todayDoc?.totalWater ?: 0 else 0,
            completedActionIds = completedIds,
            hasDataToday = wellbeing.hasDataToday
        )

        _uiState.update { current ->
            current.copy(
                partnerFirstName = name,
                partnerAccount = partnerAccount,
                todayDoc = null,
                prediction = null,
                circleMainText = cocMain,
                circleSubText = cocSub,
                currentPhase = cocPhase,
                dashboardStyle = style,
                isContraceptiveMode = true,
                blisterState = blisterState,
                isBlisterDataAvailable = true,
                isPillStatusShared = policy.sharePills,
                isProtected = isProtected,
                wellbeing = wellbeing,
                empathyRadar = radar,
                activeBeacon = effectiveBeacon,
                actionablePlan = tacticalPlan,
                isEmergencyMute = false,
                isLoading = false,
                isPhaseShared = true,
                isWellbeingHidden = !policy.hasAnyWellbeingCategoryEnabled(),
                cycleDayNumber = blisterState.currentDayInPack,
                phaseText = cocPhaseText,
                daysUntilPeriod = null,
                isDelayed = false,
                cycleProgress = cocCycleProgress,
                periodDurationDays = if (breakLength > 0) breakLength else regimen.placeboPills,
                cycleLengthDays = regimen.totalPills,
                completedActionIds = completedIds,
                energyLevel = toEnergyBarLevel(energyRaw),
                dailyAdviceText = radar.adviceText,
                advicePhaseEmoji = if (isBreak) "🌸" else "💊",
                delicateSymptoms = emptyList(),
                daysUntilOvulation = null,
                bbtReading = bbtReading,
                sleepHours = sleepHours,
                calendarMarkup = calendarMarkup,
                errorMessage = null
            )
        }
    }

    private fun phaseSubtitle(phase: CyclePhase, isOvulationConfirmed: Boolean): String = when (phase) {
        CyclePhase.MENSTRUAL -> "Період менструації 🌸"
        CyclePhase.FOLLICULAR -> "Фолікулярна фаза 🌿"
        CyclePhase.OVULATORY -> if (isOvulationConfirmed) "Овуляцію підтверджено ✨" else "Овуляція (фертильне вікно) ✨"
        CyclePhase.LUTEAL -> "Скоро ПМС (будь уважнішим) 🍫"
        CyclePhase.DELAYED -> "Затримка циклу ⏳"
        CyclePhase.HORMONAL_PROTECTION -> "Гормональний захист (активна фаза) 💊"
        CyclePhase.WITHDRAWAL_BLEEDING -> "Кровотеча відміни (перерва/плацебо) 🌸"
    }

    /**
     * Знімає / підтверджує активний SOS-маяк дівчини («Подбав ✓»).
     *
     * B5-P1-05: закриваємо строго той маяк, який бачив партнер (createdAtEpochMs),
     * щоб старий тап не погасив новий SOS.
     * B5-P2-13: під час помилки запису оптимістичне приховування відкочується, показується помилка.
     */
    fun resolveActiveBeacon() {
        val pairId = activePairId?.trim().orEmpty()
        if (pairId.isBlank()) return
        val beacon = _uiState.value.activeBeacon ?: return
        if (_uiState.value.isResolvingBeacon) return

        val previousPlan = _uiState.value.actionablePlan
        val previousPhase = _uiState.value.currentPhase

        // Оптимістичне оновлення UI-стану
        _uiState.update { current ->
            val updatedPlan = tacticalEmpathyEngine.generateActionPlan(
                phase = previousPhase,
                symptoms = emptyList(),
                activeBeacon = null,
                completedActionIds = current.completedActionIds,
                isEmergencyMute = current.isEmergencyMute,
                hasDataToday = current.wellbeing.hasDataToday
            )
            current.copy(
                activeBeacon = null,
                actionablePlan = updatedPlan,
                isResolvingBeacon = true,
                errorMessage = null
            )
        }

        viewModelScope.launch {
            val result = repository.resolveNeedBeacon(
                pairId = pairId,
                beaconId = null,
                expectedCreatedAtEpochMs = beacon.createdAtEpochMs
            )
            if (activePairId != pairId) return@launch
            if (result.isFailure) {
                _uiState.update { current ->
                    current.copy(
                        activeBeacon = beacon,
                        actionablePlan = previousPlan,
                        isResolvingBeacon = false,
                        errorMessage = "Не вдалося підтвердити допомогу. Маяк залишається активним — спробуйте ще раз."
                    )
                }
            } else {
                _uiState.update { it.copy(isResolvingBeacon = false) }
            }
        }
    }

    /**
     * Перемикає стан виконання пункту тактичного чек-листа партнера.
     */
    fun toggleActionCompleted(actionId: String) {
        val current = _completedActionIds.value
        val updated = if (current.contains(actionId)) {
            current - actionId
        } else {
            current + actionId
        }
        _completedActionIds.value = updated

        _uiState.update { state ->
            val updatedPlan = state.actionablePlan?.let { plan ->
                plan.copy(
                    items = plan.items.map { item ->
                        // B5-P3-09: статус беремо з оновленої множини, а не інвертуємо поле.
                        item.copy(isCompleted = updated.contains(item.id))
                    }
                )
            }
            state.copy(
                completedActionIds = updated,
                actionablePlan = updatedPlan
            )
        }

        settingsManager?.let { sm ->
            viewModelScope.launch {
                val todayStr = LocalDate.now().format(dateFormatter)
                sm.savePartnerCompletedActions(todayStr, updated)
            }
        }
    }

    public override fun onCleared() {
        super.onCleared()
        cancelJobs()
    }

    /**
     * Перемикає стиль дашборда партнера (LIFESTYLE / CLINICAL).
     */
    fun setDashboardStyle(style: PartnerDashboardStyle) {
        viewModelScope.launch {
            settingsManager?.setPartnerDashboardStyle(style)
            _uiState.update { current ->
                val updatedAdvice = if (cachedAdvicePairId == activePairId) {
                    cachedAdviceOutput?.getText(style)
                } else null
                current.copy(dashboardStyle = style, dailyAdviceText = updatedAdvice ?: current.dailyAdviceText)
            }
        }
    }

    fun cancelJobs() {
        observeJob?.cancel()
        beaconTickerJob?.cancel()
        snapshotJob?.cancel()
    }
}
