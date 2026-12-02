package com.bileneret.cycletracker.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bileneret.cycletracker.data.DailyDocument
import com.bileneret.cycletracker.data.FirebaseRepository
import com.bileneret.cycletracker.data.PartnerCycleSummary
import com.bileneret.cycletracker.data.QuickEvent
import com.bileneret.cycletracker.data.SupportAction
import com.bileneret.cycletracker.data.isCocPillTaken
import com.bileneret.cycletracker.data.withCocPillTaken
import com.bileneret.cycletracker.data.local.CycleDao
import com.bileneret.cycletracker.data.local.CycleEntity
import com.bileneret.cycletracker.data.local.toDailyDocument
import com.bileneret.cycletracker.data.local.toEntity
import com.bileneret.cycletracker.data.model.log.BleedingIntensity
import com.bileneret.cycletracker.domain.CycleReconciler
import com.bileneret.cycletracker.domain.sanitizer.EdgeSanitizer
import com.bileneret.cycletracker.services.BbtChartModel
import com.bileneret.cycletracker.services.CalendarMarkup
import com.bileneret.cycletracker.services.CycleMetrics
import com.bileneret.cycletracker.services.CyclePhase
import com.bileneret.cycletracker.services.CyclePrediction
import com.bileneret.cycletracker.services.FertilityProbability
import com.bileneret.cycletracker.services.PhasePredictor
import com.bileneret.cycletracker.services.PredictedCycle
import com.bileneret.cycletracker.services.PregnancyChance
import com.bileneret.cycletracker.domain.BiometricCorrelationEngine
import com.bileneret.cycletracker.domain.CorrelationAnalysisResult
import com.bileneret.cycletracker.domain.contraception.BlisterPill
import com.bileneret.cycletracker.domain.contraception.BlisterState
import com.bileneret.cycletracker.domain.contraception.CocRegimen
import com.bileneret.cycletracker.domain.trends.PrePmsAlert
import com.bileneret.cycletracker.domain.empathy.ActiveNeedBeacon
import com.bileneret.cycletracker.domain.empathy.BeaconType
import com.bileneret.cycletracker.data.PairData
import com.bileneret.cycletracker.ui.dashboard.state.BbtSnippetState
import com.bileneret.cycletracker.ui.dashboard.state.DashboardHeroState
import com.bileneret.cycletracker.ui.dashboard.state.DashboardRootState
import com.bileneret.cycletracker.ui.dashboard.state.QuickActionsState
import com.bileneret.cycletracker.ui.dashboard.state.QuickNotesState
import com.bileneret.cycletracker.ui.dashboard.state.TopBarState
import com.bileneret.cycletracker.ui.CalendarDayType
import com.bileneret.cycletracker.ui.calendar.DayStateResolver
import com.bileneret.cycletracker.ui.calendar.ClinicalDayState
import com.bileneret.cycletracker.ui.dashboard.state.TrackPosition
import com.bileneret.cycletracker.data.AppCoroutineScope
import com.bileneret.cycletracker.ui.dashboard.state.WeekDayItem
import com.bileneret.cycletracker.ui.dashboard.state.WeekStripState
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.UUID
import androidx.compose.runtime.Immutable

/**
 * UI-стан головного екрана дівчини (DashboardScreen).
 */
@Immutable
data class DashboardUiState(
    val selectedDate: LocalDate = LocalDate.now(),
    val dailyDoc: DailyDocument? = null,
    val quickEvents: List<QuickEvent> = emptyList(),
    val prediction: CyclePrediction? = null,
    val predictedCycles: List<PredictedCycle> = emptyList(),
    val currentMetrics: CycleMetrics = CycleMetrics(),
    val calendarMarkup: CalendarMarkup = CalendarMarkup(),
    val cycles: List<CycleEntity> = emptyList(),
    val pregnancyChance: PregnancyChance = PregnancyChance.VERY_LOW,
    val isOvulationPeak: Boolean = false,
    val bbtChartModel: BbtChartModel? = null,
    val cycleDayText: String = "День 1",
    val phaseText: String = "Фолікулярна фаза",
    val currentPhase: CyclePhase = CyclePhase.FOLLICULAR,
    val isPeriodToday: Boolean = false,
    val unreadSupportActions: List<SupportAction> = emptyList(),
    val supportAction: SupportAction? = null,
    val isQuickNotesVisible: Boolean = true,
    val isHistoryOpen: Boolean = false,
    val customSymptoms: List<String> = emptyList(),
    val customQuickEvents: List<String> = emptyList(),
    val allDocs: List<DailyDocument> = emptyList(),
    val userAccount: com.bileneret.cycletracker.data.UserAccount? = null,
    val totalFood: Int = 0,
    val lastFoodTime: String = "",
    val lastFoodType: String = "",
    val savedMedications: List<String> = listOf("Ібупрофен", "Но-шпа", "Парацетамол", "Кетонал", "Вітаміни", "Спазмалгон"),
    val failedSyncCount: Int = 0,
    val correlationResult: CorrelationAnalysisResult? = null,
    val prePmsAlert: PrePmsAlert? = null,
    val isContraceptiveMode: Boolean = false,
    val blisterState: BlisterState? = null,
    val cocPackStartDate: LocalDate? = null,
    val isArchivedPreCoc: Boolean = false,
    val activeNeedBeacon: ActiveNeedBeacon? = null,
    val isPillOperationInProgress: Boolean = false,
    val isLoading: Boolean = false
) {
    val incomingSupportAction: SupportAction?
        get() = supportAction
}

/**
 * ViewModel екрана Dashboard для ролі GIRL.
 * Керує добовими даними, швидкими лічильниками, кругом Flo та розрахунком циклу.
 */
@OptIn(FlowPreview::class)
open class DashboardViewModel(
    private val repository: FirebaseRepository,
    private val predictor: PhasePredictor = PhasePredictor(),
    private val settingsManager: com.bileneret.cycletracker.data.SettingsManager? = null,
    private val cycleDao: CycleDao? = null,
    private val ioDispatcher: kotlinx.coroutines.CoroutineDispatcher = Dispatchers.IO,
    private val appScope: CoroutineScope = AppCoroutineScope
) : ViewModel() {

    private val _uiState = MutableStateFlow(DashboardUiState())
    val uiState: StateFlow<DashboardUiState> = _uiState.asStateFlow()

    private val _rootState = MutableStateFlow(DashboardRootState())
    val rootState: StateFlow<DashboardRootState> = _rootState.asStateFlow()

    fun setQuickNotesSheetVisible(visible: Boolean) {
        _rootState.update { it.copy(isQuickNotesSheetVisible = visible) }
    }

    fun setCalendarSheetVisible(visible: Boolean) {
        _rootState.update { it.copy(isCalendarSheetVisible = visible) }
    }

    private var activePairId: String? = null
    private var currentUid: String = ""
    private var observerJob: Job? = null
    private var commonJob: Job?
        get() = observerJob
        set(value) { observerJob = value }
    private var dateJob: Job?
        get() = observerJob
        set(value) { observerJob = value }
    private var correlationJob: Job? = null
    private val correlationEngine = BiometricCorrelationEngine()
    private val dateFormatter = DateTimeFormatter.ISO_LOCAL_DATE
    private val dismissedPrePmsAlertDates = mutableSetOf<LocalDate>()

    private var cachedDismissedPmsDate: String? = null
    private var cachedIsContraceptiveMode: Boolean = false
    private var cachedCocRegimen: CocRegimen = CocRegimen.SCHEME_21_7
    private var cachedPackStartDate: LocalDate? = null
    private var cachedCocPillTime: java.time.LocalTime = java.time.LocalTime.of(21, 0)
    private val _cachedAllDocs = MutableStateFlow<List<DailyDocument>>(emptyList())
    val cachedAllDocsFlow: StateFlow<List<DailyDocument>> = _cachedAllDocs.asStateFlow()
    private val cachedAllDocs: List<DailyDocument> get() = _cachedAllDocs.value
    private var cachedCycles: List<CycleEntity> = emptyList()
    private var cachedCalendarMarkup: CalendarMarkup = CalendarMarkup()
    private var cachedUserAccount: com.bileneret.cycletracker.data.UserAccount? = null
    private var cachedPairData: PairData? = null
    private var lastSentCycleSummary: PartnerCycleSummary? = null
    private var pairSummaryDebounceJob: Job? = null
    private var cachedSupportList: List<SupportAction> = emptyList()
    private var lastObservedDoc: DailyDocument? = null
    private var lastObservedEvents: List<QuickEvent> = emptyList()

    private val pillActionMutex = Mutex()
    private val counterMutex = Mutex()
    private val localOptimisticDocs = java.util.concurrent.ConcurrentHashMap<String, DailyDocument>()
    private val localDirtyTimestamps = java.util.concurrent.ConcurrentHashMap<String, Long>()

    /**
     * C5: відкладені нотатки строго per-date (`dateStr -> (pairId, notes)`).
     * Раніше в дебаунс клався заморожений `DailyDocument` цілком, через що
     * збереження нотатки за 1.5 с перезаписувало паралельні кліки
     * Води/Кави/Настрою/Таблетки, зроблені в цьому вікні.
     */
    private val pendingNotesByDate = java.util.concurrent.ConcurrentHashMap<String, Pair<String, String>>()
    private val notesAutoSaveJobs = java.util.concurrent.ConcurrentHashMap<String, Job>()
    private var midnightReceiver: android.content.BroadcastReceiver? = null

    init {
        settingsManager?.context?.let { ctx ->
            val filter = android.content.IntentFilter().apply {
                addAction(android.content.Intent.ACTION_DATE_CHANGED)
                addAction(android.content.Intent.ACTION_TIME_CHANGED)
                addAction(android.content.Intent.ACTION_TIMEZONE_CHANGED)
            }
            val receiver = object : android.content.BroadcastReceiver() {
                override fun onReceive(context: android.content.Context?, intent: android.content.Intent?) {
                    val now = LocalDate.now()
                    val metrics = predictor.calculateMetrics(cachedCycles, cachedAllDocs)
                    val markup = predictor.calculateCalendarMarkup(cachedCycles, cachedAllDocs, metrics, now, cyclesAhead = 12)
                    cachedCalendarMarkup = markup
                    _uiState.update { it.copy(currentMetrics = metrics, calendarMarkup = markup) }
                    if (_uiState.value.selectedDate != now) {
                        selectDate(activePairId.orEmpty(), now)
                    } else {
                        recalculateState(now)
                    }
                    schedulePairCycleSummarySync()
                }
            }
            midnightReceiver = receiver
            try {
                ctx.registerReceiver(receiver, filter)
            } catch (e: Exception) {
                Log.w("DashboardViewModel", "Failed to register midnight receiver: ${e.message}")
            }
        }

        viewModelScope.launch {
            repository.observeFailedSyncCount().collect { count ->
                _uiState.update { it.copy(failedSyncCount = count) }
            }
        }
        if (settingsManager != null) {
            viewModelScope.launch {
                settingsManager.savedMedications.collect { meds ->
                    _uiState.update { it.copy(savedMedications = meds) }
                }
            }
            viewModelScope.launch {
                settingsManager.dismissedPmsDate.collect { dateStr ->
                    cachedDismissedPmsDate = dateStr
                }
            }
            viewModelScope.launch {
                settingsManager.isContraceptiveMode.collect { isCoc ->
                    cachedIsContraceptiveMode = isCoc
                    recalculateState(_uiState.value.selectedDate)
                }
            }
            viewModelScope.launch {
                settingsManager.cocRegimen.collect { reg ->
                    cachedCocRegimen = reg
                    recalculateState(_uiState.value.selectedDate)
                }
            }
            viewModelScope.launch {
                settingsManager.packStartDate.collect { dateStr ->
                    cachedPackStartDate = dateStr?.let { predictor.parseDate(it) }
                    recalculateState(_uiState.value.selectedDate)
                }
            }
            viewModelScope.launch {
                settingsManager.cocPillTime.collect { timeStr ->
                    val parts = timeStr.split(":")
                    val hour = parts.getOrNull(0)?.toIntOrNull() ?: 21
                    val minute = parts.getOrNull(1)?.toIntOrNull() ?: 0
                    cachedCocPillTime = java.time.LocalTime.of(hour, minute)
                    recalculateState(_uiState.value.selectedDate)
                }
            }
        }
        // Безпечне читання Room на Dispatchers.IO (захист від крашу Main Thread)
        viewModelScope.launch(Dispatchers.IO) {
            val cycles = cycleDao?.getAllCyclesSync().orEmpty()
            cachedCycles = cycles
            val targetPairId = activePairId.orEmpty()
            val docs = if (targetPairId.isNotBlank()) {
                repository.getDailyDocuments(targetPairId, limit = 10_000).getOrDefault(emptyList())
            } else {
                cycleDao?.getAllDailiesSync()?.map { it.toDailyDocument() }.orEmpty()
            }
            if (docs.isNotEmpty()) {
                _cachedAllDocs.update { docs }
            }
            val metrics = predictor.calculateMetrics(cycles, cachedAllDocs)
            val markup = predictor.calculateCalendarMarkup(cycles, cachedAllDocs, metrics, LocalDate.now(), cyclesAhead = 12)
            cachedCalendarMarkup = markup
            withContext(Dispatchers.Main) {
                _uiState.update { it.copy(currentMetrics = metrics, calendarMarkup = markup) }
                recalculateState(_uiState.value.selectedDate)
                schedulePairCycleSummarySync()
            }
        }

        cycleDao?.let { dao ->
            viewModelScope.launch {
                dao.getAllCycles().collect { cycles ->
                    cachedCycles = cycles
                    val metrics = predictor.calculateMetrics(cycles, cachedAllDocs)
                    val markup = predictor.calculateCalendarMarkup(cycles, cachedAllDocs, metrics, LocalDate.now(), cyclesAhead = 12)
                    cachedCalendarMarkup = markup
                    _uiState.update { it.copy(cycles = cycles, currentMetrics = metrics, calendarMarkup = markup) }
                    recalculateState()
                    schedulePairCycleSummarySync()
                }
            }
        }
    }


    fun retrySync() {
        viewModelScope.launch {
            repository.retryFailedSync()
        }
    }

    /**
     * Перемикає видимість блоку «Швидкі нотатки» (під час натискання на інтерактивний круг Flo).
     * Для майбутніх дат панель не відкривається.
     */
    fun toggleQuickNotes(pairId: String = "") {
        val today = LocalDate.now()
        if (_uiState.value.selectedDate.isAfter(today)) return
        val willBeVisible = !_uiState.value.isQuickNotesVisible
        _uiState.update { it.copy(isQuickNotesVisible = willBeVisible) }
        _rootState.update { it.copy(isQuickNotesSheetVisible = willBeVisible) }
    }

    fun openHistory() {
        _uiState.update { it.copy(isHistoryOpen = true) }
    }

    fun closeHistory() {
        _uiState.update { it.copy(isHistoryOpen = false) }
    }

    fun dismissPrePmsAlert() {
        val currentTarget = _uiState.value.selectedDate
        dismissedPrePmsAlertDates.add(currentTarget)
        val alertTargetDate = _uiState.value.prePmsAlert?.targetDate?.toString() ?: currentTarget.toString()
        cachedDismissedPmsDate = alertTargetDate
        if (settingsManager != null) {
            viewModelScope.launch {
                settingsManager.setDismissedPmsDate(alertTargetDate)
            }
        }
        _uiState.update { it.copy(prePmsAlert = null) }
    }

    /**
     * Підключається до даних пари для вибраної дати (за замовчуванням сьогодні).
     */
    fun loadData(pairId: String, uid: String = "", date: LocalDate = _uiState.value.selectedDate) {
        val trimmedPairId = pairId.trim()
        if (trimmedPairId.isBlank()) return

        val pairChanged = activePairId != trimmedPairId
        val uidChanged = uid.isNotBlank() && currentUid != uid.trim()

        if (pairChanged || uidChanged) {
            _cachedAllDocs.update { emptyList() }
            lastObservedDoc = null
            lastObservedEvents = emptyList()
            cachedSupportList = emptyList()
            cachedUserAccount = null
            localOptimisticDocs.clear()
            localDirtyTimestamps.clear()
        }

        if (!pairChanged && !uidChanged && observerJob?.isActive == true && _uiState.value.selectedDate == date) {
            return
        }

        activePairId = trimmedPairId
        if (uid.isNotBlank()) currentUid = uid.trim()

        if (pairChanged || uidChanged || observerJob == null || !observerJob!!.isActive || _uiState.value.selectedDate != date) {
            startObservation(trimmedPairId, date)
        }
    }

    private data class CommonData(
        val allDocs: List<DailyDocument>,
        val supportList: List<SupportAction>,
        val pairData: PairData?,
        val userAccount: com.bileneret.cycletracker.data.UserAccount?
    )

    private data class DateData(
        val doc: DailyDocument?,
        val events: List<QuickEvent>
    )

    private data class ObservationData(
        val allDocs: List<DailyDocument>,
        val doc: DailyDocument?,
        val events: List<QuickEvent>,
        val supportList: List<SupportAction>,
        val pairData: PairData?,
        val userAccount: com.bileneret.cycletracker.data.UserAccount?
    )

    private fun startObservation(pairId: String, date: LocalDate) {
        observerJob?.cancel()
        val dateStr = date.format(dateFormatter)
        val userFlow = if (currentUid.isNotBlank()) repository.observeUserAccount(currentUid) else kotlinx.coroutines.flow.flowOf(null)

        val commonFlow = combine(
            repository.observeDailyDocuments(pairId).distinctUntilChanged(),
            repository.observeSupportActions(pairId).distinctUntilChanged(),
            repository.observePair(pairId).distinctUntilChanged(),
            userFlow.distinctUntilChanged()
        ) { allDocs, supportList, pairData, userAccount ->
            CommonData(allDocs, supportList, pairData, userAccount)
        }

        val dateFlow = combine(
            repository.observeDailyDocument(pairId, dateStr).distinctUntilChanged(),
            repository.observeQuickEvents(pairId, dateStr).distinctUntilChanged()
        ) { doc, events ->
            DateData(doc, events)
        }

        observerJob = viewModelScope.launch {
            combine(commonFlow, dateFlow) { common, dateSpecific ->
                ObservationData(
                    allDocs = common.allDocs,
                    doc = dateSpecific.doc,
                    events = dateSpecific.events,
                    supportList = common.supportList,
                    pairData = common.pairData,
                    userAccount = common.userAccount
                )
            }
            .debounce(16L) // 1 кадр: поглинає паралельні емісії від одного upsert
            .collect { data ->
                val allDocs = data.allDocs
                val doc = data.doc
                val events = data.events
                val supportList = data.supportList
                val pairData = data.pairData
                val userAccount = data.userAccount

                val docsCountChanged = cachedAllDocs.size != allDocs.size
                val now = System.currentTimeMillis()
                _cachedAllDocs.update {
                    allDocs.map { incoming ->
                        val dirtyUntil = localDirtyTimestamps[incoming.date] ?: 0L
                        val optDoc = localOptimisticDocs[incoming.date]
                        if (now < dirtyUntil && optDoc != null) {
                            optDoc
                        } else {
                            if (optDoc != null && (now - optDoc.updatedAt >= OPTIMISTIC_DOC_TTL_MS)) {
                                localOptimisticDocs.remove(incoming.date)
                                localDirtyTimestamps.remove(incoming.date)
                            }
                            incoming
                        }
                    }
                }
                cachedSupportList = supportList
                cachedPairData = pairData
                cachedUserAccount = userAccount
                val reconciled = CycleReconciler.reconcileInternal(cachedCycles, cachedAllDocs)
                cachedCycles = reconciled
                val metrics = predictor.calculateMetrics(reconciled, cachedAllDocs)
                val markup = predictor.calculateCalendarMarkup(reconciled, cachedAllDocs, metrics, LocalDate.now(), cyclesAhead = 12)
                cachedCalendarMarkup = markup

                val dirtyUntil = localDirtyTimestamps[dateStr] ?: 0L
                val isLocallyDirty = now < dirtyUntil
                val currentLocal = localOptimisticDocs[dateStr] ?: lastObservedDoc?.takeIf { it.date == dateStr }
                val isLocalExpired = currentLocal != null && (now - currentLocal.updatedAt >= OPTIMISTIC_DOC_TTL_MS)
                if (isLocalExpired) {
                    localOptimisticDocs.remove(dateStr)
                    localDirtyTimestamps.remove(dateStr)
                }
                val isStale = !isLocalExpired && doc != null && currentLocal != null && currentLocal.updatedAt > doc.updatedAt
                val hasPendingSave = pendingNotesByDate.containsKey(dateStr) &&
                    (localOptimisticDocs[dateStr]?.updatedAt ?: 0L) > (doc?.updatedAt ?: 0L)

                val effectiveDoc = if ((isLocallyDirty || isStale || hasPendingSave) && currentLocal != null && !isLocalExpired) {
                    currentLocal
                } else {
                    doc ?: currentLocal
                }

                lastObservedDoc = effectiveDoc
                lastObservedEvents = events

                _uiState.update {
                    it.copy(
                        allDocs = cachedAllDocs,
                        cycles = reconciled,
                        currentMetrics = metrics,
                        calendarMarkup = markup
                    )
                }

                // Єдиний виклик recalculateState() — немає race condition
                recalculateState(
                    targetDate = date,
                    explicitDoc = effectiveDoc,
                    explicitEvents = events,
                    allDocs = cachedAllDocs,
                    todayDoc = effectiveDoc
                )

                schedulePairCycleSummarySync()
            }
        }
    }

    private fun startCommonObservation(pairId: String) {
        startObservation(pairId, _uiState.value.selectedDate)
    }

    private fun observeDateData(pairId: String, date: LocalDate) {
        startObservation(pairId, date)
    }

    /**
     * Викликається після завершення імпорту даних з Flo або резервної копії.
     * Перезавантажує вибірку з Room, синхронізує Flow-спостереження та перераховує
     * фазу й графік БТТ по всій оновленій 5-річній історії.
     */
    fun onDataImported(pairId: String = "") {
        viewModelScope.launch(Dispatchers.IO) {
            val targetPairId = pairId.ifBlank { activePairId.orEmpty() }
            val allDocs = repository.getDailyDocuments(targetPairId, limit = 10_000).getOrDefault(emptyList())
            _cachedAllDocs.update { allDocs }
            val cycles = cycleDao?.getAllCyclesSync().orEmpty()
            cachedCycles = cycles
            val metrics = predictor.calculateMetrics(cycles, allDocs)
            val markup = predictor.calculateCalendarMarkup(cycles, allDocs, metrics, LocalDate.now(), cyclesAhead = 12)
            cachedCalendarMarkup = markup

            withContext(Dispatchers.Main) {
                _uiState.update { it.copy(currentMetrics = metrics, calendarMarkup = markup) }
                startCommonObservation(targetPairId)
                observeDateData(targetPairId, _uiState.value.selectedDate)
                recalculateState(_uiState.value.selectedDate)
            }
        }
    }

    open fun recalculateState(
        targetDate: LocalDate = _uiState.value.selectedDate,
        explicitDoc: DailyDocument? = null,
        explicitEvents: List<QuickEvent>? = null,
        allDocs: List<DailyDocument> = _cachedAllDocs.value,
        todayDoc: DailyDocument? = null
    ) {
        val dateStr = targetDate.format(dateFormatter)
        val now = System.currentTimeMillis()
        val dirtyUntil = localDirtyTimestamps[dateStr] ?: 0L
        val isLocallyDirty = now < dirtyUntil
        val localOpt = if (isLocallyDirty) localOptimisticDocs[dateStr] else null

        val effectiveTodayDoc = explicitDoc ?: todayDoc
        val doc = (effectiveTodayDoc?.takeIf { it.date == dateStr })
            ?: localOpt
            ?: (lastObservedDoc?.takeIf { it.date == dateStr })
            ?: allDocs.firstOrNull { it.date == dateStr }
            ?: DailyDocument(date = dateStr)
        val events = explicitEvents ?: lastObservedEvents

        // Об'єднуємо кеш Room з активним документом дня
        val effectiveAllDocs = (allDocs.filter { it.date != doc.date } + listOf(doc)).sortedBy { it.date }

        val metrics = predictor.calculateMetrics(cachedCycles, effectiveAllDocs)
        val packStartDate = cachedPackStartDate
        val isSelectedDateInCoc = cachedIsContraceptiveMode && (packStartDate == null || !targetDate.isBefore(packStartDate))
        val isArchivedPreCoc = cachedIsContraceptiveMode && packStartDate != null && targetDate.isBefore(packStartDate)
        val realToday = LocalDate.now()

        val calendarMarkup = predictor.calculateCalendarMarkup(
            cycles = cachedCycles,
            docs = effectiveAllDocs,
            metrics = metrics,
            today = realToday,
            cyclesAhead = 12
        )
        cachedCalendarMarkup = calendarMarkup

        val prediction = predictor.analyze(
            entries = effectiveAllDocs,
            userAccount = cachedUserAccount,
            today = targetDate,
            cycles = cachedCycles,
            isContraceptiveMode = isSelectedDateInCoc
        )
        val blisterState = if (isSelectedDateInCoc) {
            // B4B-04 / контракт 0.2.2: день прийому КОК визначається лише маркером КОК,
            // а не лічильником будь-яких ліків (Ібупрофен/вітаміни).
            val takenDates = effectiveAllDocs.filter { it.isCocPillTaken }
                .mapNotNull { predictor.parseDate(it.date) }.toSet()
            predictor.calculateBlisterState(
                regimen = cachedCocRegimen,
                packStartDate = cachedPackStartDate,
                takenDates = takenDates,
                today = targetDate,
                scheduledTime = cachedCocPillTime,
                realToday = realToday
            )
        } else null
        val isExplicitBleeding = com.bileneret.cycletracker.data.model.log.BleedingIntensity.fromValue(doc.flowIntensity).isPeriod
        val isPeriod = isExplicitBleeding || (doc.isPeriodDay && (doc.flowIntensity.isNotBlank() || calendarMarkup.loggedPeriodDates.contains(targetDate)))

        val lastPeriodStart = predictor.findLastPeriodStart(targetDate, cachedCycles, effectiveAllDocs)
            ?: predictor.parseDate(cachedUserAccount?.lastPeriodDate.orEmpty())
        val cycleStart = lastPeriodStart ?: prediction?.lastPeriodStartDate

        val currentPhase: CyclePhase
        val phaseText: String
        val cycleDayText: String
        val effectivePrediction: CyclePrediction?

        if (isSelectedDateInCoc && blisterState != null) {
            val dayInPack = blisterState.currentDayInPack
            val totalDays = if (blisterState.regimen.hasBreakDays) blisterState.regimen.totalPills + 7 else blisterState.regimen.totalPills
            if (dayInPack <= blisterState.regimen.activePills) {
                currentPhase = CyclePhase.HORMONAL_PROTECTION
                phaseText = "Гормональний захист • День $dayInPack з $totalDays"
            } else {
                currentPhase = CyclePhase.WITHDRAWAL_BLEEDING
                phaseText = "Кровотеча відміни • День $dayInPack з $totalDays"
            }
            cycleDayText = "День $dayInPack з $totalDays"
            effectivePrediction = prediction?.copy(
                currentPhase = currentPhase,
                currentCycleDay = dayInPack
            ) ?: CyclePrediction(
                lastPeriodStartDate = cachedPackStartDate ?: targetDate,
                predictedNextCycleStartDate = (cachedPackStartDate ?: targetDate).plusDays(totalDays.toLong()),
                predictedOvulationDate = targetDate,
                fertilityWindowStart = targetDate,
                fertilityWindowEnd = targetDate,
                currentPhase = currentPhase,
                averageCycleLength = totalDays.toDouble(),
                averagePeriodDuration = blisterState.regimen.placeboPills.toDouble(),
                daysUntilNextCycle = blisterState.daysUntilWithdrawalBleeding.toLong(),
                currentCycleDay = dayInPack,
                isIrregular = false,
                fertilityProbability = FertilityProbability.LOW,
                pregnancyChance = PregnancyChance.VERY_LOW
            )
        } else {
            val isSpotting =
                com.bileneret.cycletracker.data.model.log.BleedingIntensity.fromValue(doc.flowIntensity) == com.bileneret.cycletracker.data.model.log.BleedingIntensity.SPOTTING

            currentPhase = when {
                isPeriod -> CyclePhase.MENSTRUAL
                isSpotting -> prediction?.currentPhase?.takeIf { it != CyclePhase.MENSTRUAL } ?: CyclePhase.FOLLICULAR
                prediction?.currentPhase == CyclePhase.DELAYED -> CyclePhase.DELAYED
                calendarMarkup.predictedPeriodDates.contains(targetDate) -> CyclePhase.MENSTRUAL
                prediction != null && !targetDate.isBefore(prediction.fertilityWindowStart) && !targetDate.isAfter(prediction.fertilityWindowEnd) -> CyclePhase.OVULATORY
                prediction != null -> prediction.currentPhase
                lastPeriodStart != null -> predictor.detectCurrentPhase(targetDate, lastPeriodStart, metrics, effectiveAllDocs)
                else -> CyclePhase.FOLLICULAR
            }

            phaseText = when (currentPhase) {
                CyclePhase.MENSTRUAL -> "Менструальна фаза"
                CyclePhase.FOLLICULAR -> "Фолікулярна фаза"
                CyclePhase.OVULATORY -> when {
                    prediction?.isOvulationPeak == true || calendarMarkup.ovulationDates.contains(targetDate) || calendarMarkup.confirmedOvulationDates.contains(targetDate) -> "День овуляції (пік) ✨"
                    prediction?.isOvulationConfirmedByBiomarkers == true -> "Овуляцію підтверджено ✨"
                    else -> "Фертильні дні"
                }
                CyclePhase.LUTEAL -> "Лютеїнова фаза"
                CyclePhase.HORMONAL_PROTECTION -> "Гормональний захист (активна фаза)"
                CyclePhase.WITHDRAWAL_BLEEDING -> "Кровотеча відміни (перерва/плацебо)"
                CyclePhase.DELAYED -> if (prediction?.isPcosMode == true) {
                    "Очікування овуляції • Ваш індивідуальний ритм 🌸"
                } else {
                    val nextStart = prediction?.predictedNextCycleStartDate
                        ?: lastPeriodStart?.plusDays(metrics.averageCycleLength.toLong())
                    val delayedDays = if (nextStart != null && !targetDate.isBefore(nextStart)) {
                        java.time.temporal.ChronoUnit.DAYS.between(nextStart, targetDate).toInt() + 1
                    } else 1
                    "Затримка $delayedDays ${getDaysSuffix(delayedDays)}"
                }
            }

            cycleDayText = when {
                cycleStart != null -> {
                    val currentCycleDay = (java.time.temporal.ChronoUnit.DAYS.between(cycleStart, targetDate) + 1).toInt().coerceAtLeast(1)
                    "День $currentCycleDay"
                }
                isPeriod -> "День 1"
                else -> ""
            }
            effectivePrediction = prediction
        }

        val isOvulationPeak = prediction?.isOvulationPeak == true ||
            calendarMarkup.ovulationDates.contains(targetDate) ||
            calendarMarkup.confirmedOvulationDates.contains(targetDate)
        val pregnancyChance = if (currentPhase == CyclePhase.OVULATORY) {
            when {
                isOvulationPeak -> PregnancyChance.HIGH
                calendarMarkup.fertileDates.contains(targetDate) -> PregnancyChance.HIGH
                prediction != null -> prediction.pregnancyChance
                else -> PregnancyChance.MEDIUM
            }
        } else (prediction?.pregnancyChance ?: PregnancyChance.VERY_LOW)

        // Проєкції майбутніх циклів будуються від найостаннішого циклу в історії (або активного сьогодні)
        val latestRecordedStart = cachedCycles.mapNotNull { predictor.parseDate(it.startDate) }.maxOrNull()
            ?: predictor.findLastPeriodStart(LocalDate.now(), cachedCycles, effectiveAllDocs)
            ?: lastPeriodStart

        val predictedCycles = if (latestRecordedStart != null) {
            predictor.generateFuturePredictions(latestRecordedStart, metrics, cyclesAhead = 6)
        } else emptyList()

        // Підрахунок їжі
        val foodEvents = events.filter { it.type == "FOOD" }
        val totalFood = foodEvents.sumOf { it.amount }.coerceAtLeast(0)
        val lastFoodEvent = foodEvents.filter { it.amount > 0 }.maxByOrNull { it.timestamp }
        val lastFoodTime = lastFoodEvent?.let {
            java.time.Instant.ofEpochMilli(it.timestamp)
                .atZone(java.time.ZoneId.systemDefault())
                .format(FORMATTER_TIME)
        }.orEmpty()
        val lastFoodType = lastFoodEvent?.name.orEmpty()

        val customSymptoms = (cachedUserAccount?.customSymptoms.orEmpty() + _uiState.value.customSymptoms).distinct()
        val customQuickEvents = (cachedUserAccount?.customQuickEvents.orEmpty() + _uiState.value.customQuickEvents).distinct()

        val unreadActions = cachedSupportList.filter { !it.isRead }
        val activeSupport = unreadActions.firstOrNull { it.actionType != "FEEDBACK" }

        // Графік БТТ доступний завжди для безперервного двофазного аналізу овуляції та лютеїнової фази
        val effectiveCycleStart = cycleStart
            ?: effectiveAllDocs.filter { it.bbt != null }.mapNotNull { predictor.parseDate(it.date) }.minOrNull()
            ?: targetDate.minusDays(28)

        val bbtChartModel = predictor.prepareBbtChartModel(effectiveAllDocs, effectiveCycleStart)

        val prePmsAlert = if (dismissedPrePmsAlertDates.contains(targetDate)) {
            null
        } else {
            val sortedCycles = cachedCycles.mapNotNull { cycle ->
                predictor.parseDate(cycle.startDate)?.let { it to cycle }
            }.sortedBy { it.first }
            val activeCycle = sortedCycles.lastOrNull()?.let { (_, cycle) ->
                if (cycle.endDate == null || cycle.cycleLength == null) cycle else null
            }
            val detected = predictor.detectPrePmsAlert(
                currentCycle = activeCycle ?: sortedCycles.lastOrNull()?.second,
                metrics = metrics,
                docs = effectiveAllDocs,
                today = targetDate,
                allCycles = cachedCycles
            )
            val persistentDismissed = cachedDismissedPmsDate
            if (detected != null && persistentDismissed != null &&
                (persistentDismissed == detected.targetDate.toString() || persistentDismissed == targetDate.toString())
            ) {
                null
            } else {
                detected
            }
        }

        _uiState.update { current ->
            current.copy(
                selectedDate = targetDate,
                dailyDoc = doc,
                quickEvents = events,
                prediction = effectivePrediction,
                predictedCycles = predictedCycles,
                currentMetrics = metrics,
                calendarMarkup = cachedCalendarMarkup,
                cycles = cachedCycles,
                pregnancyChance = pregnancyChance,
                isOvulationPeak = isOvulationPeak,
                bbtChartModel = bbtChartModel,
                cycleDayText = cycleDayText,
                phaseText = phaseText,
                currentPhase = currentPhase,
                isPeriodToday = isPeriod,
                unreadSupportActions = unreadActions,
                supportAction = activeSupport,
                customSymptoms = customSymptoms,
                customQuickEvents = customQuickEvents,
                allDocs = effectiveAllDocs,
                userAccount = cachedUserAccount,
                totalFood = totalFood,
                lastFoodTime = lastFoodTime,
                lastFoodType = lastFoodType,
                prePmsAlert = prePmsAlert,
                isContraceptiveMode = cachedIsContraceptiveMode,
                blisterState = blisterState,
                cocPackStartDate = cachedPackStartDate,
                isArchivedPreCoc = isArchivedPreCoc,
                activeNeedBeacon = cachedPairData?.effectiveBeacon,
                isLoading = false
            )
        }

        val currentCycleDayNumber = if (isSelectedDateInCoc && blisterState != null) {
            blisterState.currentDayInPack
        } else when {
            cycleStart != null -> (java.time.temporal.ChronoUnit.DAYS.between(cycleStart, targetDate) + 1).toInt().coerceAtLeast(1)
            isPeriod -> 1
            else -> 1
        }

        val newRoot = computeRootState(
            targetDate = targetDate,
            doc = doc,
            metrics = metrics,
            cycleDay = currentCycleDayNumber,
            cycleDayText = cycleDayText,
            phaseText = phaseText,
            currentPhase = currentPhase,
            pregnancyChance = pregnancyChance,
            isOvulationPeak = isOvulationPeak,
            isPeriod = isPeriod,
            bbtChartModel = bbtChartModel,
            blisterState = blisterState,
            isSelectedDateInCoc = isSelectedDateInCoc,
            isArchivedPreCoc = isArchivedPreCoc,
            effectiveAllDocs = effectiveAllDocs,
            prePmsAlert = prePmsAlert,
            totalFood = totalFood,
            lastFoodTime = lastFoodTime,
            lastFoodType = lastFoodType,
            customSymptoms = customSymptoms
        )
        _rootState.value = newRoot

        triggerCorrelationAnalysis(effectiveAllDocs)

    }

    private fun schedulePairCycleSummarySync() {
        val effectivePairId = activePairId?.trim().orEmpty().ifBlank { cachedUserAccount?.pairId?.trim().orEmpty() }
        if (effectivePairId.isBlank() || effectivePairId == "null") return

        val realToday = LocalDate.now()
        val effectiveAllDocs = cachedAllDocs
        val metrics = cachedCycles.let { predictor.calculateMetrics(it, effectiveAllDocs) }
        val calendarMarkup = cachedCalendarMarkup

        val todayPrediction = predictor.analyze(
            entries = effectiveAllDocs,
            userAccount = cachedUserAccount,
            today = realToday,
            cycles = cachedCycles,
            isContraceptiveMode = cachedIsContraceptiveMode
        )
        val todayStart = predictor.findLastPeriodStart(realToday, cachedCycles, effectiveAllDocs)
            ?: todayPrediction?.lastPeriodStartDate
        val todayDoc = effectiveAllDocs.firstOrNull { it.date == realToday.format(dateFormatter) }
        val isPeriodOnRealToday = todayDoc != null && (todayDoc.isPeriodDay || com.bileneret.cycletracker.data.model.log.BleedingIntensity.fromValue(todayDoc.flowIntensity).isPeriod)

        val todayPhase = when {
            isPeriodOnRealToday -> CyclePhase.MENSTRUAL
            calendarMarkup.predictedPeriodDates.contains(realToday) -> CyclePhase.MENSTRUAL
            calendarMarkup.fertileDates.contains(realToday) || calendarMarkup.ovulationDates.contains(realToday) -> CyclePhase.OVULATORY
            todayPrediction != null -> todayPrediction.currentPhase
            todayStart != null -> predictor.detectCurrentPhase(realToday, todayStart, metrics, effectiveAllDocs)
            else -> CyclePhase.FOLLICULAR
        }

        val todayCycleDayNumber = when {
            todayStart != null -> (java.time.temporal.ChronoUnit.DAYS.between(todayStart, realToday) + 1).toInt().coerceAtLeast(1)
            isPeriodOnRealToday -> 1
            else -> 1
        }

        val cycleLen = (metrics.averageCycleLength.takeIf { it in 18..55 } ?: 28).coerceAtLeast(1)
        val periodLen = (metrics.averagePeriodLength.takeIf { it in 2..9 } ?: 5).coerceAtLeast(1)
        val progress = (todayCycleDayNumber.toFloat() / cycleLen.toFloat()).coerceIn(0f, 1f)
        val daysUntil = todayPrediction?.daysUntilNextCycle
        val isDelayed = todayPhase == CyclePhase.DELAYED
        val isOvConfirmed = todayPrediction?.isOvulationConfirmedByBiomarkers ?: false

        val delayDays = if (isDelayed) {
            val nextStart = todayPrediction?.predictedNextCycleStartDate
                ?: todayStart?.plusDays(metrics.averageCycleLength.toLong())
            if (nextStart != null && !realToday.isBefore(nextStart)) {
                java.time.temporal.ChronoUnit.DAYS.between(nextStart, realToday).toInt() + 1
            } else 1
        } else 0

        val todayPhaseText = when (todayPhase) {
            CyclePhase.MENSTRUAL -> "Менструальна фаза"
            CyclePhase.FOLLICULAR -> "Фолікулярна фаза"
            CyclePhase.OVULATORY -> if (todayPrediction?.isOvulationPeak == true) "День овуляції (пік) ✨" else "Фертильні дні"
            CyclePhase.LUTEAL -> "Лютеїнова фаза"
            CyclePhase.HORMONAL_PROTECTION -> "Гормональний захист (активна фаза)"
            CyclePhase.WITHDRAWAL_BLEEDING -> "Кровотеча відміни (перерва/плацебо)"
            CyclePhase.DELAYED -> {
                "Затримка $delayDays ${getDaysSuffix(delayDays)}"
            }
        }

        val yesterday = realToday.minusDays(1)
        val yesterdayDoc = effectiveAllDocs.firstOrNull { it.date == yesterday.format(dateFormatter) }
        val wellbeing = EdgeSanitizer.synthesize(
            todayDoc = todayDoc?.toEntity(),
            yesterdayDoc = yesterdayDoc?.toEntity()
        )

        val effectiveCalendarMarkup = if (!calendarMarkup.isEmpty) {
            calendarMarkup
        } else {
            predictor.calculateCalendarMarkup(cachedCycles, effectiveAllDocs, metrics, realToday, cyclesAhead = 6)
        }

        val currentMonth = java.time.YearMonth.from(realToday)
        val maxMonth = currentMonth.plusMonths(1)
        val startOfWindow = currentMonth.atDay(1)
        val endOfWindow = maxMonth.atEndOfMonth()

        val spottingDateStrings = effectiveAllDocs
            .filter { doc ->
                com.bileneret.cycletracker.data.model.log.BleedingIntensity.fromValue(doc.flowIntensity) ==
                    com.bileneret.cycletracker.data.model.log.BleedingIntensity.SPOTTING
            }
            .map { it.date }
            .toSet()

        val allPeriodDates = (effectiveCalendarMarkup.loggedPeriodDates + effectiveCalendarMarkup.predictedPeriodDates)
            .filter { date -> !date.isBefore(startOfWindow) && !date.isAfter(endOfWindow) }
            .filter { date -> !spottingDateStrings.contains(date.format(dateFormatter)) }
            .sorted()
            .map { it.format(dateFormatter) }

        val exportedOvulationDates = effectiveCalendarMarkup.ovulationDates
            .filter { date -> !date.isBefore(startOfWindow) && !date.isAfter(endOfWindow) }
            .filter { date -> !spottingDateStrings.contains(date.format(dateFormatter)) }
            .sorted()
            .map { it.format(dateFormatter) }

        val exportedFertileDates = effectiveCalendarMarkup.fertileDates
            .filter { date -> !date.isBefore(startOfWindow) && !date.isAfter(endOfWindow) }
            .filter { date -> !spottingDateStrings.contains(date.format(dateFormatter)) }
            .sorted()
            .map { it.format(dateFormatter) }

        val summary = PartnerCycleSummary(
            cycleDayNumber = todayCycleDayNumber,
            currentPhase = todayPhase.name,
            phaseSubtitle = todayPhaseText,
            daysUntilPeriod = daysUntil,
            cycleLengthDays = cycleLen,
            periodDurationDays = periodLen,
            cycleProgress = progress,
            isDelayed = isDelayed,
            isOvulationConfirmed = isOvConfirmed,
            wellbeingVector = wellbeing.toMap(),
            delayDays = delayDays,
            updatedAt = System.currentTimeMillis(),
            cycleStartDate = todayStart?.format(dateFormatter),
            predictedPeriodDates = allPeriodDates,
            ovulationDates = exportedOvulationDates,
            fertileDates = exportedFertileDates
        )
        val isGirl = cachedUserAccount?.isGirl != false
        // B4A-07 / B5-P0-01: без завантаженого профілю діє fail-closed —
        // ми не публікуємо реальну фазу, поки політика приватності невідома.
        val account = cachedUserAccount ?: return
        val policy = account.sharingPolicy
        val isMuted = policy.isEmergencyMuteActive(currentServerTimeMillis())
        val canSharePhase = policy.sharePhase && !isMuted

        // B4A-07: за заборони фази або Emergency Mute надсилаємо очищене зведення,
        // щоб у партнера не залишилися застарілі інтимні дані.
        val summaryToPublish = if (canSharePhase) {
            summary
        } else {
            summary.copy(
                cycleDayNumber = 0,
                currentPhase = "",
                phaseSubtitle = "Приховано налаштуваннями приватності",
                daysUntilPeriod = null,
                cycleProgress = 0f,
                isDelayed = false,
                isOvulationConfirmed = false,
                wellbeingVector = com.bileneret.cycletracker.domain.sanitizer.DailyWellbeingVector.empty(),
                delayDays = 0,
                cycleStartDate = null,
                predictedPeriodDates = emptyList(),
                ovulationDates = emptyList(),
                fertileDates = emptyList()
            )
        }

        val existingSummary = cachedPairData?.cycleSummary
        if (isGirl &&
            !summaryToPublish.hasSameContent(existingSummary) &&
            !summaryToPublish.hasSameContent(lastSentCycleSummary)
        ) {
            pairSummaryDebounceJob?.cancel()
            pairSummaryDebounceJob = viewModelScope.launch(ioDispatcher) {
                delay(3000L)
                val currentPairSummary = cachedPairData?.cycleSummary
                if (!summaryToPublish.hasSameContent(currentPairSummary)) {
                    android.util.Log.d("FirestoreSync", "PUSH updatePairCycleSummary to cloud")
                    val result = repository.updatePairCycleSummary(effectivePairId, summaryToPublish)
                    // B4A-07: позначаємо надіслане лише після успіху,
                    // щоб офлайн-помилка не блокувала повторну спробу.
                    if (result.isSuccess) {
                        lastSentCycleSummary = summaryToPublish
                    }
                }
            }
        }
    }

    private fun computeRootState(
        targetDate: LocalDate,
        doc: DailyDocument,
        metrics: CycleMetrics,
        cycleDay: Int,
        cycleDayText: String,
        phaseText: String,
        currentPhase: CyclePhase,
        pregnancyChance: PregnancyChance,
        isOvulationPeak: Boolean,
        isPeriod: Boolean,
        bbtChartModel: BbtChartModel?,
        blisterState: BlisterState?,
        isSelectedDateInCoc: Boolean,
        isArchivedPreCoc: Boolean,
        effectiveAllDocs: List<DailyDocument>,
        prePmsAlert: PrePmsAlert?,
        totalFood: Int,
        lastFoodTime: String,
        lastFoodType: String,
        customSymptoms: List<String>
    ): DashboardRootState {
        val realToday = LocalDate.now()

        // 1. TopBarState
        val monthName = targetDate.month.getDisplayName(java.time.format.TextStyle.FULL_STANDALONE, UA_LOCALE).uppercase()
        val monthYearTitle = "$monthName ${targetDate.year}"
        val hasPartnerPair = (!activePairId.isNullOrBlank() && activePairId != "null") ||
                (!cachedUserAccount?.pairId.isNullOrBlank() && cachedUserAccount?.pairId != "null")
        // B4A-10: ім'я самої користувачки не повинно підставлятися як ім'я партнера.
        // Нейтральний текст «У парі ❤️» рендерить DashboardTopAppBar при порожньому полі.
        val partnerName = ""
        val topBarState = TopBarState(
            monthYearTitle = monthYearTitle,
            isPaired = hasPartnerPair,
            partnerName = partnerName,
            isOnline = _uiState.value.failedSyncCount == 0
        )

        // 2. WeekStripState
        val monday = targetDate.with(java.time.temporal.TemporalAdjusters.previousOrSame(java.time.DayOfWeek.MONDAY))
        val currentPrediction = _uiState.value.prediction

        val days = (0..6).map { offset ->
            val d = monday.plusDays(offset.toLong())
            val dStr = d.format(dateFormatter)
            val docForD = effectiveAllDocs.firstOrNull { it.date == dStr }

            val currentState = DayStateResolver.resolveClinicalState(
                date = d,
                today = realToday,
                doc = docForD,
                calendarMarkup = cachedCalendarMarkup,
                prediction = currentPrediction
            )

            val prevDate = d.minusDays(1)
            val prevDoc = effectiveAllDocs.firstOrNull { it.date == prevDate.format(dateFormatter) }
            val prevState = DayStateResolver.resolveClinicalState(
                date = prevDate,
                today = realToday,
                doc = prevDoc,
                calendarMarkup = cachedCalendarMarkup,
                prediction = currentPrediction
            )

            val nextDate = d.plusDays(1)
            val nextDoc = effectiveAllDocs.firstOrNull { it.date == nextDate.format(dateFormatter) }
            val nextState = DayStateResolver.resolveClinicalState(
                date = nextDate,
                today = realToday,
                doc = nextDoc,
                calendarMarkup = cachedCalendarMarkup,
                prediction = currentPrediction
            )

            val hasPrev = (offset > 0) && DayStateResolver.areSameTrack(prevState, currentState)
            val hasNext = (offset < 6) && DayStateResolver.areSameTrack(nextState, currentState)
            val trackPosition = DayStateResolver.resolveTrackPosition(hasPrev, hasNext, currentState)

            WeekDayItem(
                date = d,
                dayOfWeekShort = d.dayOfWeek.getDisplayName(java.time.format.TextStyle.SHORT, UA_LOCALE).uppercase().take(2),
                dayNumber = d.dayOfMonth.toString(),
                isSelected = (d == targetDate),
                isToday = (d == realToday),
                isLoggedPeriod = (currentState == ClinicalDayState.LOGGED_PERIOD),
                isPredictedPeriod = (currentState == ClinicalDayState.PREDICTED_PERIOD),
                isOvulation = (currentState == ClinicalDayState.CONFIRMED_OVULATION || currentState == ClinicalDayState.FERTILE_PEAK),
                isFertile = (currentState == ClinicalDayState.FERTILE_WINDOW),
                hasEntries = DayStateResolver.hasEntries(docForD),
                trackPosition = trackPosition,
                isDelayed = (currentState == ClinicalDayState.DELAYED)
            )
        }
        val weekStripState = WeekStripState(selectedDate = targetDate, days = days)

        // 3. HeroState
        val heroState: DashboardHeroState = if (isSelectedDateInCoc && blisterState != null) {
            val totalDays = if (blisterState.regimen.hasBreakDays) blisterState.regimen.totalPills + 7 else blisterState.regimen.totalPills
            val pillForTarget = blisterState.pills.firstOrNull { it.cycleDayDate == targetDate }
            val isTaken = (pillForTarget != null && (pillForTarget.status == com.bileneret.cycletracker.domain.contraception.PillStatus.TAKEN || pillForTarget.status == com.bileneret.cycletracker.domain.contraception.PillStatus.TAKEN_LATE || pillForTarget.status == com.bileneret.cycletracker.domain.contraception.PillStatus.PLACEBO_TAKEN)) ||
                    doc.isCocPillTaken
            val isProtected = (blisterState.recommendation?.barrierProtectionRequiredDays ?: 0) == 0
            DashboardHeroState.CocBlister(
                blisterState = blisterState,
                currentDayInPack = blisterState.currentDayInPack,
                totalDaysInPack = totalDays,
                isProtectedToday = isProtected,
                isTakenToday = isTaken,
                formattedPillTime = cachedCocPillTime.format(FORMATTER_TIME),
                isMissedPill = blisterState.pills.any { it.status == com.bileneret.cycletracker.domain.contraception.PillStatus.MISSED }
            )
        } else {
            val formattedDateText = if (targetDate == realToday) {
                "Сьогодні • " + targetDate.format(FORMATTER_DAY_MONTH)
            } else {
                val dayOfWeek = targetDate.format(FORMATTER_DAY_OF_WEEK)
                    .replaceFirstChar { it.titlecase(UA_LOCALE) }
                "$dayOfWeek, " + targetDate.format(FORMATTER_DAY_MONTH)
            }

            val cycleDayInt = cycleDay
            val cycleLength = metrics.averageCycleLength.takeIf { it > 0 } ?: 28.0
            val progress = (cycleDayInt.toFloat() / cycleLength.toFloat()).coerceIn(0.03f, 1f)

            val isPeriodButtonAllowed = !targetDate.isAfter(realToday) && !isArchivedPreCoc
            val isSpotting = com.bileneret.cycletracker.data.model.log.BleedingIntensity.fromValue(doc.flowIntensity) == com.bileneret.cycletracker.data.model.log.BleedingIntensity.SPOTTING

            val pregnancyChanceText = if (currentPhase == CyclePhase.OVULATORY) {
                when (pregnancyChance) {
                    PregnancyChance.HIGH -> if (isOvulationPeak) "Висока ймовірність • пік овуляції" else "Висока ймовірність зачаття"
                    PregnancyChance.MEDIUM -> "Середня ймовірність зачаття"
                    PregnancyChance.LOW -> "Низька ймовірність зачаття"
                    PregnancyChance.VERY_LOW -> "Низька ймовірність зачаття"
                }
            } else null

            val isInPredictedPeriodWindow = cachedCalendarMarkup.predictedPeriodDates.contains(targetDate) ||
                (cycleDayInt in 1..5 && (currentPhase == CyclePhase.MENSTRUAL || currentPhase == CyclePhase.DELAYED))

            val yesterdayDate = targetDate.minusDays(1)
            val yesterdayDoc = effectiveAllDocs.firstOrNull { it.date == yesterdayDate.format(dateFormatter) }
            val isPeriodYesterday = yesterdayDoc?.isPeriodDay == true || com.bileneret.cycletracker.data.model.log.BleedingIntensity.fromValue(yesterdayDoc?.flowIntensity).isPeriod
            val canExtendPeriod = isPeriodYesterday && !isPeriod && isPeriodButtonAllowed

            val nextStart = currentPrediction?.predictedNextCycleStartDate
                ?: currentPrediction?.lastPeriodStartDate?.plusDays(cycleLength.toLong())
            val isDelayed = (currentPhase == CyclePhase.DELAYED) || (nextStart != null && !targetDate.isBefore(nextStart))
            val delayDays = if (isDelayed && nextStart != null && !targetDate.isBefore(nextStart)) {
                java.time.temporal.ChronoUnit.DAYS.between(nextStart, targetDate).toInt() + 1
            } else if (isDelayed) 1 else 0

            val daysUntilPeriod = currentPrediction?.daysUntilNextCycle?.toInt()?.coerceAtLeast(0)

            val periodDurationDays = metrics.averagePeriodLength.takeIf { it > 0 } ?: 5
            val cycleLengthDays = metrics.averageCycleLength.takeIf { it > 0 } ?: 28
            val lutealDurationDays = metrics.lutealPhaseLength.takeIf { it > 0 } ?: 14
            val ovulationDurationDays = 2
            val follicularDurationDays = (cycleLengthDays - periodDurationDays - lutealDurationDays).coerceAtLeast(2)

            val phaseProgress = when (currentPhase) {
                CyclePhase.MENSTRUAL -> (cycleDayInt.toFloat() / periodDurationDays.toFloat()).coerceIn(0f, 1f)
                CyclePhase.FOLLICULAR -> {
                    val dayInPhase = (cycleDayInt - periodDurationDays).coerceAtLeast(1)
                    (dayInPhase.toFloat() / follicularDurationDays.toFloat()).coerceIn(0f, 1f)
                }
                CyclePhase.OVULATORY -> {
                    val ovStart = periodDurationDays + follicularDurationDays
                    val dayInPhase = (cycleDayInt - ovStart).coerceAtLeast(1)
                    (dayInPhase.toFloat() / ovulationDurationDays.toFloat()).coerceIn(0f, 1f)
                }
                CyclePhase.LUTEAL -> {
                    val lutStart = periodDurationDays + follicularDurationDays + ovulationDurationDays
                    val dayInPhase = (cycleDayInt - lutStart).coerceAtLeast(1)
                    (dayInPhase.toFloat() / lutealDurationDays.toFloat()).coerceIn(0f, 1f)
                }
                CyclePhase.DELAYED -> 1f
                else -> 0.5f
            }

            val resolvedCycleDayText = cycleDayText.ifBlank { "День $cycleDayInt" }

            DashboardHeroState.NaturalCycle(
                cycleDayText = resolvedCycleDayText,
                formattedDateText = formattedDateText,
                phaseText = phaseText,
                currentPhase = currentPhase,
                pregnancyChanceText = pregnancyChanceText,
                progress = progress,
                isPeriodToday = isPeriod,
                isSpotting = isSpotting,
                isPeriodButtonAllowed = isPeriodButtonAllowed,
                isDay1 = (cycleDayInt == 1),
                isInPredictedPeriodWindow = isInPredictedPeriodWindow,
                cycleDayNumber = cycleDayInt.coerceAtLeast(1),
                phaseProgress = phaseProgress,
                isPeriodYesterday = isPeriodYesterday,
                canExtendPeriod = canExtendPeriod,
                isDelayed = isDelayed,
                delayDays = delayDays,
                daysUntilPeriod = daysUntilPeriod,
                periodDurationDays = periodDurationDays,
                follicularDurationDays = follicularDurationDays,
                ovulationDurationDays = ovulationDurationDays,
                lutealDurationDays = lutealDurationDays,
                cycleLengthDays = cycleLengthDays
            )
        }

        // 4. QuickActionsState
        val moodEmoji = when (doc.moodLevel) {
            0 -> "😊"
            1 -> "🙂"
            2 -> "😐"
            3 -> "😔"
            4 -> "😣"
            5 -> "😫"
            else -> "😊"
        }
        val energyIcon = doc.energyLevel.ifBlank { "FULL" }
        val isCheckinDoneToday = doc.moodLevel >= 0 || doc.energyLevel.isNotBlank()
        val quickActionsState = QuickActionsState(
            activeBeacon = cachedPairData?.effectiveBeacon,
            hasPartner = hasPartnerPair,
            currentMoodEmoji = moodEmoji,
            currentEnergyIcon = energyIcon,
            isCheckinDoneToday = isCheckinDoneToday
        )

        // 5. QuickNotesState
        val quickNotesState = QuickNotesState(
            moodIndex = doc.moodLevel,
            energyKey = doc.energyLevel,
            waterCount = doc.totalWater,
            coffeeCount = doc.totalCoffee,
            pillsCount = doc.totalPills,
            foodCount = totalFood,
            lastWaterTime = doc.lastWaterTime,
            lastCoffeeTime = doc.lastCoffeeTime,
            lastPillTime = doc.lastPillTime,
            lastPillName = doc.lastPillName.ifBlank { doc.pillsSummary.lastOrNull().orEmpty() },
            lastFoodTime = lastFoodTime,
            lastFoodType = lastFoodType,
            selectedSymptoms = doc.quickSymptoms,
            customSymptoms = customSymptoms,
            isPeriodActive = isPeriod,
            // B4B-01: особиста нотатка надходить з документа дня і не втрачається під час закриття шторки.
            note = doc.notes
        )

        // 6. BbtSnippetState
        val isCocActiveOnSelectedDate = isSelectedDateInCoc && !isArchivedPreCoc
        val bbtSnippetState = if (!isCocActiveOnSelectedDate && bbtChartModel != null) {
            val latestBbtPoint = bbtChartModel.points.lastOrNull { !it.temp.isNaN() }
            val lastTempFormatted = if (latestBbtPoint != null) {
                String.format(java.util.Locale.US, "%.2f°C", latestBbtPoint.temp)
            } else if (doc.bbt != null) {
                String.format(java.util.Locale.US, "%.2f°C", doc.bbt)
            } else ""
            val coverlineFormatted = bbtChartModel.coverline?.let {
                String.format(java.util.Locale.US, "%.2f°C", it)
            }
            val bbtDay = latestBbtPoint?.cycleDay ?: 1
            BbtSnippetState(
                lastTempFormatted = lastTempFormatted,
                cycleDay = bbtDay,
                coverlineFormatted = coverlineFormatted,
                isOvulationConfirmed = bbtChartModel.ovulationDay != null
            )
        } else null

        return DashboardRootState(
            selectedDate = targetDate,
            isContraceptiveMode = cachedIsContraceptiveMode,
            topBarState = topBarState,
            weekStripState = weekStripState,
            heroState = heroState,
            quickActionsState = quickActionsState,
            quickNotesState = quickNotesState,
            prePmsAlert = prePmsAlert,
            isQuickNotesSheetVisible = _rootState.value.isQuickNotesSheetVisible,
            isCalendarSheetVisible = _rootState.value.isCalendarSheetVisible,
            bbtSnippetState = bbtSnippetState,
            isLoading = false
        )
    }

    private fun triggerCorrelationAnalysis(docs: List<DailyDocument>) {
        correlationJob?.cancel()
        correlationJob = viewModelScope.launch(Dispatchers.Default) {
            delay(1000)
            val result = correlationEngine.analyzeCorrelations(docs)
            _uiState.update { it.copy(correlationResult = result) }
        }
    }

    fun selectDate(pairId: String, date: LocalDate, openHistory: Boolean = false) {
        // C5: незавершена нотатка дня, що минає, зберігається негайно,
        // а не відкидається зміною дати.
        flushPendingAutoSave()

        val dateStr = date.format(dateFormatter)
        val existingDoc = cachedAllDocs.firstOrNull { it.date == dateStr }
            ?: (if (date == _uiState.value.selectedDate) _uiState.value.dailyDoc?.takeIf { it.date == dateStr } else null)

        lastObservedDoc = existingDoc
        _uiState.update {
            it.copy(
                selectedDate = date,
                dailyDoc = existingDoc,
                isHistoryOpen = openHistory
            )
        }
        // B4A-05: синхронно перераховуємо rootState, щоб вибраний день
        // відображався миттєво, не чекаючи емісії Flow.
        recalculateState(
            targetDate = date,
            explicitDoc = existingDoc,
            explicitEvents = emptyList(),
            allDocs = cachedAllDocs,
            todayDoc = existingDoc
        )
        observeDateData(pairId.trim().ifBlank { activePairId.orEmpty() }, date)
    }

    /**
     * Перемикає позначку початку/закінчення менструації на вибрану дату (для круга Flo).
     * Миттєво оновлює локальний стан і кеш для прогнозування 5 днів.
     */
    fun togglePeriod(pairId: String) {
        val targetDate = _uiState.value.selectedDate
        val today = LocalDate.now()
        if (targetDate.isAfter(today)) return

        val packStart = cachedPackStartDate
        if (cachedIsContraceptiveMode && packStart != null && targetDate.isBefore(packStart)) {
            // Архівний період до початку прийому КОК: позначка менструацій заблокована
            return
        }

        val dateStr = targetDate.format(dateFormatter)
        val currentDoc = _uiState.value.dailyDoc?.takeIf { it.date == dateStr }
            ?: cachedAllDocs.firstOrNull { it.date == dateStr }
            ?: DailyDocument(date = dateStr)

        val newStatus = !currentDoc.isPeriodDay
        val currentIntensity = BleedingIntensity.fromValue(currentDoc.flowIntensity)
        // B4A-03: завжди оновлюємо updatedAt, інакше спостерігач відкине оптимістичний запис.
        // B4A-04: SPOTTING не повинен залишатися «менструацією» — підвищуємо до MEDIUM,
        // а під час зняття періоду очищаємо інтенсивність повністю.
        val updated = currentDoc.copy(
            isPeriodDay = newStatus,
            flowIntensity = when {
                !newStatus -> ""
                currentIntensity == BleedingIntensity.SPOTTING || currentDoc.flowIntensity.isBlank() ->
                    BleedingIntensity.MEDIUM.name
                else -> currentDoc.flowIntensity
            },
            updatedAt = System.currentTimeMillis()
        )

        localOptimisticDocs[dateStr] = updated
        localDirtyTimestamps[dateStr] = System.currentTimeMillis() + 3000L
        lastObservedDoc = updated
        _cachedAllDocs.update { current -> (current.filter { it.date != dateStr } + listOf(updated)).sortedBy { it.date } }

        // Миттєве синхронне узгодження циклів у пам'яті (Zero-latency UI)
        cachedCycles = CycleReconciler.reconcileInternal(cachedCycles, cachedAllDocs, targetDate)

        // Миттєвий синхронний перерахунок CalendarMarkup і метрик
        val immediateMetrics = predictor.calculateMetrics(cachedCycles, cachedAllDocs)
        val immediateMarkup = predictor.calculateCalendarMarkup(cachedCycles, cachedAllDocs, immediateMetrics, today, cyclesAhead = 12)
        cachedCalendarMarkup = immediateMarkup
        _uiState.update {
            it.copy(
                cycles = cachedCycles,
                calendarMarkup = immediateMarkup,
                currentMetrics = immediateMetrics,
                dailyDoc = if (it.selectedDate == targetDate) updated else it.dailyDoc
            )
        }
        recalculateState(targetDate)

        val resolvedPairId = pairId.trim().ifBlank { activePairId.orEmpty() }

        // Асинхронне персистентне збереження в Room і репозиторій із повним циклом reconciliation
        viewModelScope.launch(ioDispatcher) {
            cycleDao?.upsertDaily(updated.toEntity())
            repository.saveDailyDocument(resolvedPairId, updated)
            val reconciled = CycleReconciler.reconcile(cycleDao, cachedAllDocs, targetDate)
            cachedCycles = reconciled
            val metrics = predictor.calculateMetrics(reconciled, cachedAllDocs)
            val markup = predictor.calculateCalendarMarkup(reconciled, cachedAllDocs, metrics, LocalDate.now(), cyclesAhead = 12)
            cachedCalendarMarkup = markup
            _uiState.update { it.copy(cycles = reconciled, currentMetrics = metrics, calendarMarkup = markup) }
            recalculateState(targetDate)
            schedulePairCycleSummarySync()
        }
    }

    /**
     * Пакетне збереження днів менструації з Flo-style шторки швидкого редагування календаря.
     * Миттєво оновлює локальні документи, узгоджує CycleEntity через CycleReconciler
     * і запускає перерахунок календаря та метрик.
     */
    fun savePeriodDaysBatch(
        pairId: String,
        selectedDates: Set<LocalDate>,
        affectedDateRange: ClosedRange<LocalDate>
    ) {
        val today = LocalDate.now()
        val packStart = cachedPackStartDate
        val resolvedPairId = pairId.trim().ifBlank { activePairId.orEmpty() }

        var cur = affectedDateRange.start
        val end = if (affectedDateRange.endInclusive.isAfter(today)) today else affectedDateRange.endInclusive
        val nowMs = System.currentTimeMillis()

        val updatedDocs = mutableListOf<DailyDocument>()
        while (!cur.isAfter(end)) {
            if (!cachedIsContraceptiveMode || packStart == null || !cur.isBefore(packStart)) {
                val dateStr = cur.format(dateFormatter)
                val currentDoc = localOptimisticDocs[dateStr]
                    ?: cachedAllDocs.firstOrNull { it.date == dateStr }
                    ?: DailyDocument(date = dateStr)
                val shouldBePeriod = cur in selectedDates
                val hasBleedingNow = currentDoc.isPeriodDay || BleedingIntensity.fromValue(currentDoc.flowIntensity).isPeriod
                if (hasBleedingNow != shouldBePeriod) {
                    val currentIntensity = BleedingIntensity.fromValue(currentDoc.flowIntensity)
                    val updated = currentDoc.copy(
                        isPeriodDay = shouldBePeriod,
                        // B4B-07: піднятий до менструації SPOTTING-день зобов'язаний
                        // отримати валідну інтенсивність, інакше календар залишить його мазнею.
                        flowIntensity = when {
                            !shouldBePeriod -> ""
                            currentDoc.flowIntensity.isBlank() || currentIntensity == BleedingIntensity.SPOTTING ->
                                BleedingIntensity.MEDIUM.name
                            else -> currentDoc.flowIntensity
                        },
                        updatedAt = nowMs
                    )
                    updatedDocs.add(updated)
                }
            }
            cur = cur.plusDays(1)
        }

        if (updatedDocs.isEmpty()) return

        for (doc in updatedDocs) {
            localOptimisticDocs[doc.date] = doc
            localDirtyTimestamps[doc.date] = nowMs + 3000L
        }

        val updatedMap = updatedDocs.associateBy { it.date }
        _cachedAllDocs.update { current -> (current.filter { it.date !in updatedMap } + updatedDocs).sortedBy { it.date } }
        val targetDate = _uiState.value.selectedDate
        val targetDateStr = targetDate.format(dateFormatter)
        val updatedTargetDoc = updatedMap[targetDateStr] ?: localOptimisticDocs[targetDateStr]
        if (updatedTargetDoc != null) {
            lastObservedDoc = updatedTargetDoc
            _uiState.update { it.copy(dailyDoc = updatedTargetDoc) }
        }

        // Миттєве синхронне узгодження циклів у пам'яті (Zero-latency UI)
        cachedCycles = CycleReconciler.reconcileInternal(cachedCycles, cachedAllDocs, targetDate)
        val immediateMetrics = predictor.calculateMetrics(cachedCycles, cachedAllDocs)
        val immediateMarkup = predictor.calculateCalendarMarkup(cachedCycles, cachedAllDocs, immediateMetrics, today, cyclesAhead = 12)
        cachedCalendarMarkup = immediateMarkup
        _uiState.update {
            it.copy(
                cycles = cachedCycles,
                calendarMarkup = immediateMarkup,
                currentMetrics = immediateMetrics
            )
        }
        recalculateState(targetDate)

        // Асинхронне персистентне збереження в Room і репозиторій із повним циклом reconciliation
        viewModelScope.launch(ioDispatcher) {
            for (doc in updatedDocs) {
                cycleDao?.upsertDaily(doc.toEntity())
                repository.saveDailyDocument(resolvedPairId, doc)
            }
            val reconciled = CycleReconciler.reconcile(cycleDao, cachedAllDocs, targetDate)
            cachedCycles = reconciled
            val metrics = predictor.calculateMetrics(reconciled, cachedAllDocs)
            val markup = predictor.calculateCalendarMarkup(reconciled, cachedAllDocs, metrics, LocalDate.now(), cyclesAhead = 12)
            cachedCalendarMarkup = markup
            _uiState.update { it.copy(cycles = reconciled, currentMetrics = metrics, calendarMarkup = markup) }
            recalculateState(targetDate)
            schedulePairCycleSummarySync()
        }
    }

    /**
     * C5: відкладене збереження нотатки — per date і лише поля `notes/updatedAt`.
     * Заморожений `DailyDocument` цілком перезаписував паралельні лічильники.
     */
    private fun scheduleNotesAutoSave(pairId: String, dateStr: String, notes: String) {
        val resolvedPairId = pairId.trim().ifBlank { activePairId.orEmpty() }
        pendingNotesByDate[dateStr] = Pair(resolvedPairId, notes)
        notesAutoSaveJobs[dateStr]?.cancel()
        notesAutoSaveJobs[dateStr] = viewModelScope.launch {
            delay(1500L)
            persistPendingNotes(dateStr)
        }
    }

    /** C5: серверний час (fallback — локальний годинник) для перевірки Emergency Mute. */
    private fun currentServerTimeMillis(): Long =
        (repository as? com.bileneret.cycletracker.data.FirebaseRepositoryImpl)
            ?.serverTimeProvider?.currentServerTimeMillis() ?: System.currentTimeMillis()

    /** Найсвіжіший документ дня (без клінічної нормалізації) для merge нотатки. */
    private fun latestDocForDate(dateStr: String): DailyDocument =
        localOptimisticDocs[dateStr]
            ?: _uiState.value.dailyDoc?.takeIf { it.date == dateStr }
            ?: cachedAllDocs.firstOrNull { it.date == dateStr }
            ?: DailyDocument(date = dateStr)

    /**
     * C5: беремо НАЙСВІЖІШИЙ документ дня і підставляємо в нього лише нотатку.
     * Так клік Води/Настрою, зроблений усередині 1.5-секундного дебаунсу, не втрачається.
     */
    private suspend fun persistPendingNotes(dateStr: String) {
        val pending = pendingNotesByDate[dateStr] ?: return
        val (pairId, notes) = pending
        val isSelectedDate = _uiState.value.selectedDate.format(dateFormatter) == dateStr
        val merged = latestDocForDate(dateStr).copy(
            notes = notes,
            updatedAt = System.currentTimeMillis()
        )
        localOptimisticDocs[dateStr] = merged
        localDirtyTimestamps[dateStr] = System.currentTimeMillis() + 3000L
        if (lastObservedDoc?.date == dateStr) {
            lastObservedDoc = merged
        }
        _cachedAllDocs.update { current ->
            (current.filter { it.date != dateStr } + listOf(merged)).sortedBy { it.date }
        }
        if (isSelectedDate) {
            _uiState.update { it.copy(dailyDoc = merged) }
            _rootState.update { it.copy(quickNotesState = it.quickNotesState.copy(note = merged.notes)) }
        }
        try {
            repository.saveDailyDocument(pairId, merged)
            if (pendingNotesByDate[dateStr] == pending) {
                pendingNotesByDate.remove(dateStr)
            }
            schedulePairCycleSummarySync()
        } catch (e: kotlinx.coroutines.CancellationException) {
            // Скасування job'а — не помилка збереження: нотатка залишається в pendingNotesByDate
            // і буде дозбережена flushPendingAutoSave()/onCleared().
            throw e
        } catch (e: Exception) {
            Log.e("DashboardViewModel", "persistPendingNotes failed for $dateStr", e)
        }
    }

    /**
     * C5: негайне скидання відкладених нотаток (зміна дня / закриття екрана).
     * Per-date jobs не скасовують незавершену нотатку іншого дня.
     */
    fun flushPendingAutoSave() {
        if (pendingNotesByDate.isEmpty()) return
        val dates = pendingNotesByDate.keys.toList()
        dates.forEach { dateStr -> notesAutoSaveJobs.remove(dateStr)?.cancel() }
        dates.forEach { dateStr ->
            viewModelScope.launch(ioDispatcher) { persistPendingNotes(dateStr) }
        }
    }

    private fun getDailyDocForDate(targetDate: LocalDate): DailyDocument {
        val dateStr = targetDate.format(dateFormatter)
        val rawDoc = localOptimisticDocs[dateStr]
            ?: _uiState.value.dailyDoc?.takeIf { it.date == dateStr }
            ?: cachedAllDocs.firstOrNull { it.date == dateStr }
            ?: DailyDocument(date = dateStr)
        val isExplicitPeriod = cachedCalendarMarkup.loggedPeriodDates.contains(targetDate) ||
            BleedingIntensity.fromValue(rawDoc.flowIntensity).isPeriod
        return if (rawDoc.isPeriodDay && !isExplicitPeriod) {
            rawDoc.copy(isPeriodDay = false)
        } else {
            rawDoc
        }
    }

    // --- Швидкі нотатки: настрій ---
    fun setMood(pairId: String, moodIndex: Int) {
        val targetDate = _uiState.value.selectedDate
        val today = LocalDate.now()
        if (targetDate.isAfter(today)) return

        val dateStr = targetDate.format(dateFormatter)
        val currentDoc = getDailyDocForDate(targetDate)
        val currentMood = currentDoc.moodLevel
        val newMood = if (currentMood == moodIndex) -1 else moodIndex
        val updated = currentDoc.copy(moodLevel = newMood, updatedAt = System.currentTimeMillis())
        localOptimisticDocs[dateStr] = updated
        localDirtyTimestamps[dateStr] = System.currentTimeMillis() + 3000L
        _uiState.update { it.copy(dailyDoc = updated) }
        lastObservedDoc = updated
        _cachedAllDocs.update { current -> (current.filter { it.date != dateStr } + listOf(updated)).sortedBy { it.date } }
        recalculateState(targetDate, updated)

        val resolvedPairId = pairId.trim().ifBlank { activePairId.orEmpty() }
        viewModelScope.launch {
            val event = QuickEvent(type = "MOOD", name = "Настрій $newMood", amount = newMood)
            repository.addQuickEvent(resolvedPairId, dateStr, event)
            repository.saveDailyDocument(resolvedPairId, updated)
        }
    }

    // --- Швидкі нотатки: енергія ---
    fun setEnergy(pairId: String, energyKey: String) {
        val targetDate = _uiState.value.selectedDate
        val today = LocalDate.now()
        if (targetDate.isAfter(today)) return

        val dateStr = targetDate.format(dateFormatter)
        val currentDoc = getDailyDocForDate(targetDate)
        val currentEnergy = currentDoc.energyLevel
        val newEnergy = if (currentEnergy == energyKey) "" else energyKey
        val updated = currentDoc.copy(energyLevel = newEnergy, updatedAt = System.currentTimeMillis())
        localOptimisticDocs[dateStr] = updated
        localDirtyTimestamps[dateStr] = System.currentTimeMillis() + 3000L
        _uiState.update { it.copy(dailyDoc = updated) }
        lastObservedDoc = updated
        _cachedAllDocs.update { current -> (current.filter { it.date != dateStr } + listOf(updated)).sortedBy { it.date } }
        recalculateState(targetDate, updated)

        val resolvedPairId = pairId.trim().ifBlank { activePairId.orEmpty() }
        viewModelScope.launch {
            val event = QuickEvent(type = "ENERGY", name = newEnergy, amount = 1)
            repository.addQuickEvent(resolvedPairId, dateStr, event)
            repository.saveDailyDocument(resolvedPairId, updated)
        }
    }

    // --- Швидкі нотатки: особисті нотатки дівчини з автозбереженням (1.5 с) ---
    fun updateNotes(pairId: String, newNotes: String) {
        val targetDate = _uiState.value.selectedDate
        val today = LocalDate.now()
        if (targetDate.isAfter(today)) return

        val dateStr = targetDate.format(dateFormatter)
        val currentDoc = getDailyDocForDate(targetDate)

        val updated = currentDoc.copy(notes = newNotes, updatedAt = System.currentTimeMillis())
        localOptimisticDocs[dateStr] = updated
        localDirtyTimestamps[dateStr] = System.currentTimeMillis() + 3000L
        _uiState.update { it.copy(dailyDoc = updated) }
        lastObservedDoc = updated

        val resolvedPairId = pairId.trim().ifBlank { activePairId.orEmpty() }
        scheduleNotesAutoSave(resolvedPairId, dateStr, newNotes)
    }

    // --- Швидкі нотатки: особиста нотатка зі шторки QuickNotesBottomSheet ---
    /**
     * B4B-01: «Особиста нотатка» пов'язана з [DailyDocument.notes] вибраного дня,
     * а не втрачається під час закриття шторки. Збереження — з per-date дебаунсом через scheduleNotesAutoSave.
     */
    fun updateQuickNote(text: String) {
        val targetDate = _uiState.value.selectedDate
        val today = LocalDate.now()
        if (targetDate.isAfter(today)) return

        val dateStr = targetDate.format(dateFormatter)
        val currentDoc = getDailyDocForDate(targetDate)
        val sanitized = if (text.length > MAX_QUICK_NOTE_LENGTH) text.take(MAX_QUICK_NOTE_LENGTH) else text
        val updated = currentDoc.copy(notes = sanitized, updatedAt = System.currentTimeMillis())
        localOptimisticDocs[dateStr] = updated
        localDirtyTimestamps[dateStr] = System.currentTimeMillis() + 3000L
        _uiState.update { it.copy(dailyDoc = updated) }
        lastObservedDoc = updated
        _rootState.update { it.copy(quickNotesState = it.quickNotesState.copy(note = updated.notes)) }

        val resolvedPairId = activePairId.orEmpty()
        scheduleNotesAutoSave(resolvedPairId, dateStr, sanitized)
    }

    // --- Швидкі нотатки: симптоми (множинний вибір) ---
    fun toggleSymptom(pairId: String, symptom: String) {
        val targetDate = _uiState.value.selectedDate
        val today = LocalDate.now()
        if (targetDate.isAfter(today)) return

        val dateStr = targetDate.format(dateFormatter)
        val currentDoc = getDailyDocForDate(targetDate)
        val currentSymptoms = currentDoc.quickSymptoms.toMutableList()
        if (currentSymptoms.contains(symptom)) {
            currentSymptoms.remove(symptom)
        } else {
            currentSymptoms.add(symptom)
        }
        val updated = currentDoc.copy(quickSymptoms = currentSymptoms, sosSymptom = currentSymptoms.firstOrNull().orEmpty(), updatedAt = System.currentTimeMillis())
        localOptimisticDocs[dateStr] = updated
        localDirtyTimestamps[dateStr] = System.currentTimeMillis() + 3000L
        _uiState.update { it.copy(dailyDoc = updated) }
        lastObservedDoc = updated
        _cachedAllDocs.update { current -> (current.filter { it.date != dateStr } + listOf(updated)).sortedBy { it.date } }
        recalculateState(targetDate, updated)

        val resolvedPairId = pairId.trim().ifBlank { activePairId.orEmpty() }
        viewModelScope.launch {
            val event = QuickEvent(type = "SYMPTOM", name = symptom, amount = 1)
            repository.addQuickEvent(resolvedPairId, dateStr, event)
            repository.saveDailyDocument(resolvedPairId, updated)
        }
    }

    fun addCustomSymptom(pairId: String, uid: String, symptom: String) {
        val trimmed = symptom.trim()
        if (trimmed.isBlank()) return
        val targetUid = uid.ifBlank { currentUid }
        val updatedList = (_uiState.value.customSymptoms + trimmed).distinct()
        _uiState.update { current ->
            current.copy(customSymptoms = updatedList)
        }
        _rootState.update { current ->
            current.copy(quickNotesState = current.quickNotesState.copy(customSymptoms = updatedList))
        }
        viewModelScope.launch {
            if (targetUid.isNotBlank()) {
                repository.addCustomSymptom(targetUid, trimmed)
            }
        }
    }

    fun editCustomSymptom(pairId: String, uid: String, oldSymptom: String, newSymptom: String) {
        val oldTrimmed = oldSymptom.trim()
        val newTrimmed = newSymptom.trim()
        if (newTrimmed.isBlank() || oldTrimmed == newTrimmed) return
        val targetUid = uid.ifBlank { currentUid }
        val updatedList = _uiState.value.customSymptoms.map { if (it == oldTrimmed) newTrimmed else it }.distinct()
        _uiState.update { current ->
            current.copy(customSymptoms = updatedList)
        }
        _rootState.update { current ->
            current.copy(quickNotesState = current.quickNotesState.copy(customSymptoms = updatedList))
        }
        viewModelScope.launch {
            if (targetUid.isNotBlank()) {
                repository.editCustomSymptom(targetUid, oldTrimmed, newTrimmed)
            }
        }
    }

    fun removeCustomSymptom(pairId: String, uid: String, symptom: String) {
        val trimmed = symptom.trim()
        if (trimmed.isBlank()) return
        val targetUid = uid.ifBlank { currentUid }
        val updatedList = _uiState.value.customSymptoms.filter { it != trimmed }
        _uiState.update { current ->
            current.copy(customSymptoms = updatedList)
        }
        _rootState.update { current ->
            current.copy(quickNotesState = current.quickNotesState.copy(customSymptoms = updatedList))
        }
        viewModelScope.launch {
            if (targetUid.isNotBlank()) {
                repository.removeCustomSymptom(targetUid, trimmed)
            }
        }
    }

    fun addCustomQuickEvent(pairId: String, uid: String, eventName: String) {
        val trimmed = eventName.trim()
        if (trimmed.isBlank()) return
        val targetUid = uid.ifBlank { currentUid }
        _uiState.update { current ->
            current.copy(customQuickEvents = (current.customQuickEvents + trimmed).distinct())
        }
        viewModelScope.launch {
            if (targetUid.isNotBlank()) {
                repository.addCustomQuickEvent(targetUid, trimmed)
            }
        }
    }

    /**
     * Надсилає SOS-маяк потреб дівчини партнеру через документ пари pairs/{pairId}.
     * Якщо в дівчини немає прив'язаного партнера, надсилання блокується.
     */
    fun sendNeedBeacon(type: BeaconType, note: String? = null) {
        val pairId = activePairId?.trim().orEmpty().ifBlank { cachedUserAccount?.pairId?.trim().orEmpty() }
        if (pairId.isBlank() || pairId == "null") return
        val uid = currentUid.ifBlank { cachedUserAccount?.uid.orEmpty() }
        val beacon = ActiveNeedBeacon(
            type = type,
            createdByUid = uid,
            note = note?.takeIf { it.isNotBlank() }
        )
        viewModelScope.launch {
            repository.sendNeedBeacon(pairId, beacon)
            settingsManager?.context?.let { ctx ->
                try {
                    ctx.getSharedPreferences("cycle_tracker_beacon_cache", android.content.Context.MODE_PRIVATE)
                        .edit()
                        .putString("active_beacon_type", type.name)
                        .putLong("active_beacon_time", beacon.createdAtEpochMs)
                        .putBoolean("active_beacon_resolved", false)
                        .apply()
                } catch (e: Exception) {
                    Log.w("DashboardViewModel", "Failed to update beacon cache on send: ${e.message}")
                }
            }
        }
    }

    /**
     * Знімає (закриває) активний SOS-маяк дівчини.
     */
    fun revokeNeedBeacon() {
        val pairId = activePairId?.trim().orEmpty().ifBlank { cachedUserAccount?.pairId?.trim().orEmpty() }
        if (pairId.isBlank() || pairId == "null") return
        _uiState.update { it.copy(activeNeedBeacon = null) }
        _rootState.update { current ->
            current.copy(quickActionsState = current.quickActionsState.copy(activeBeacon = null))
        }
        viewModelScope.launch {
            repository.resolveNeedBeacon(pairId)
            settingsManager?.context?.let { ctx ->
                try {
                    ctx.getSharedPreferences("cycle_tracker_beacon_cache", android.content.Context.MODE_PRIVATE)
                        .edit()
                        .putBoolean("active_beacon_resolved", true)
                        .apply()
                } catch (e: Exception) {
                    Log.w("DashboardViewModel", "Failed to update beacon cache on revoke: ${e.message}")
                }
            }
        }
    }

    /**
     * Зберігає стан швидких нотаток для вибраного дня (selectedDate).
     * Для майбутніх днів створення нотаток заблоковано.
     * Запис зберігає точний час аудиту збереження.
     */
    fun saveQuickNotes(pairId: String) {
        val today = LocalDate.now()
        val targetDate = _uiState.value.selectedDate
        if (targetDate.isAfter(today)) return
        val targetDateStr = targetDate.format(dateFormatter)

        viewModelScope.launch {
            val baseDoc = if (_uiState.value.dailyDoc != null && _uiState.value.dailyDoc!!.date == targetDateStr) {
                _uiState.value.dailyDoc!!
            } else {
                cachedAllDocs.firstOrNull { it.date == targetDateStr } ?: DailyDocument(date = targetDateStr)
            }

            val now = java.time.LocalDateTime.now()
            val nowTimeStr = now.format(FORMATTER_TIME)
            val locale = java.util.Locale.getDefault()
            val formatter = java.time.format.DateTimeFormatter.ofPattern("d MMMM, HH:mm", locale)
            val formattedTime = now.format(formatter)

            val newEntry = com.bileneret.cycletracker.data.DayHistoryEntry(
                timestamp = System.currentTimeMillis(),
                formattedTime = formattedTime,
                isPeriodDay = baseDoc.isPeriodDay,
                moodLevel = baseDoc.moodLevel,
                energyLevel = baseDoc.energyLevel,
                quickSymptoms = baseDoc.quickSymptoms,
                quickEventsTags = baseDoc.quickEventsTags,
                totalWater = baseDoc.totalWater,
                lastWaterTime = if (baseDoc.totalWater > 0 && baseDoc.lastWaterTime.isBlank()) nowTimeStr else baseDoc.lastWaterTime,
                totalCoffee = baseDoc.totalCoffee,
                lastCoffeeTime = if (baseDoc.totalCoffee > 0 && baseDoc.lastCoffeeTime.isBlank()) nowTimeStr else baseDoc.lastCoffeeTime,
                totalPills = baseDoc.totalPills,
                lastPillTime = if (baseDoc.totalPills > 0 && baseDoc.lastPillTime.isBlank()) nowTimeStr else baseDoc.lastPillTime,
                lastPillName = baseDoc.lastPillName,
                notes = baseDoc.notes
            )

            val updated = baseDoc.copy(
                lastWaterTime = if (baseDoc.totalWater > 0 && baseDoc.lastWaterTime.isBlank()) nowTimeStr else baseDoc.lastWaterTime,
                lastCoffeeTime = if (baseDoc.totalCoffee > 0 && baseDoc.lastCoffeeTime.isBlank()) nowTimeStr else baseDoc.lastCoffeeTime,
                lastPillTime = if (baseDoc.totalPills > 0 && baseDoc.lastPillTime.isBlank()) nowTimeStr else baseDoc.lastPillTime,
                historyEntries = listOf(newEntry) + baseDoc.historyEntries,
                updatedAt = System.currentTimeMillis()
            )
            repository.saveDailyDocument(pairId, updated)
            lastObservedDoc = updated
            _cachedAllDocs.update { current -> (current.filter { it.date != targetDateStr } + updated).sortedBy { it.date } }

            _uiState.update { it.copy(dailyDoc = updated) }
        }
    }

    /**
     * Позначає або скасовує прийом таблетки КОК (або плацебо) для вказаного дня упаковки.
     */
    fun markPillTaken(pairId: String = "", pill: BlisterPill? = null) {
        val targetPill = pill
            ?: _uiState.value.blisterState?.pills?.firstOrNull { it.cycleDayDate == _uiState.value.selectedDate }
            ?: BlisterPill(
                dayInPack = 1,
                cycleDayDate = _uiState.value.selectedDate,
                isPlacebo = false,
                status = com.bileneret.cycletracker.domain.contraception.PillStatus.TODAY_PENDING
            )
        val targetDate = targetPill.cycleDayDate
        val realToday = LocalDate.now()
        if (targetDate.isAfter(realToday)) {
            // Заборонити клік і позначку таблеток на майбутні дати (pill.cycleDayDate > realToday)
            return
        }
        val dateStr = targetDate.format(dateFormatter)
        viewModelScope.launch {
            if (!pillActionMutex.tryLock()) return@launch
            _uiState.update { it.copy(isPillOperationInProgress = true) }
            try {
                val baseDoc = if (_uiState.value.dailyDoc != null && _uiState.value.dailyDoc!!.date == dateStr) {
                    _uiState.value.dailyDoc!!
                } else {
                    cachedAllDocs.firstOrNull { it.date == dateStr } ?: DailyDocument(date = dateStr)
                }
                val wasTaken = baseDoc.isCocPillTaken
                val newTaken = !wasTaken
                val now = java.time.LocalTime.now()
                val nowTimeStr = now.format(FORMATTER_TIME)

                // Контракт 0.2.2: позначка КОК зберігається маркером і не плутається зі звичайними ліками.
                val updated = baseDoc.withCocPillTaken(
                    taken = newTaken,
                    isPlacebo = targetPill.isPlacebo,
                    timeStr = nowTimeStr
                ).copy(updatedAt = System.currentTimeMillis())
                val targetPair = pairId.ifBlank { activePairId.orEmpty() }
                repository.saveDailyDocument(targetPair, updated)
                if (_uiState.value.selectedDate == targetDate) {
                    lastObservedDoc = updated
                    _uiState.update { it.copy(dailyDoc = updated) }
                }
                _cachedAllDocs.update { current -> (current.filter { it.date != dateStr } + updated).sortedBy { it.date } }
                recalculateState(_uiState.value.selectedDate, explicitDoc = if (_uiState.value.selectedDate == targetDate) updated else null)
            } catch (e: Exception) {
                Log.e("DashboardViewModel", "markPillTaken: error during pill operation", e)
            } finally {
                pillActionMutex.unlock()
                _uiState.update { it.copy(isPillOperationInProgress = false) }
            }
        }
    }

    // --- Лічильники: вода ---
    fun incrementWater(pairId: String) {
        val targetDate = _uiState.value.selectedDate
        val today = LocalDate.now()
        if (targetDate.isAfter(today)) return

        val dateStr = targetDate.format(dateFormatter)
        val currentDoc = getDailyDocForDate(targetDate)
        val nowTimeStr = java.time.LocalTime.now().format(FORMATTER_TIME)
        val updated = currentDoc.copy(
            totalWater = currentDoc.totalWater + 1,
            lastWaterTime = nowTimeStr,
            updatedAt = System.currentTimeMillis()
        )
        localOptimisticDocs[dateStr] = updated
        localDirtyTimestamps[dateStr] = System.currentTimeMillis() + 3000L
        _uiState.update { it.copy(dailyDoc = updated) }
        lastObservedDoc = updated
        _cachedAllDocs.update { current -> (current.filter { it.date != dateStr } + listOf(updated)).sortedBy { it.date } }
        recalculateState(targetDate, updated)

        val resolvedPairId = pairId.trim().ifBlank { activePairId.orEmpty() }
        viewModelScope.launch {
            counterMutex.withLock {
                val event = QuickEvent(type = "WATER", name = "Склянка води", amount = 1)
                repository.addQuickEvent(resolvedPairId, dateStr, event)
                repository.saveDailyDocument(resolvedPairId, updated)
            }
        }
    }

    fun decrementWater(pairId: String) {
        val targetDate = _uiState.value.selectedDate
        val today = LocalDate.now()
        if (targetDate.isAfter(today)) return

        val dateStr = targetDate.format(dateFormatter)
        val currentDoc = getDailyDocForDate(targetDate)
        if (currentDoc.totalWater <= 0) return

        val updated = currentDoc.copy(
            totalWater = (currentDoc.totalWater - 1).coerceAtLeast(0),
            updatedAt = System.currentTimeMillis()
        )
        localOptimisticDocs[dateStr] = updated
        localDirtyTimestamps[dateStr] = System.currentTimeMillis() + 3000L
        _uiState.update { it.copy(dailyDoc = updated) }
        lastObservedDoc = updated
        _cachedAllDocs.update { current -> (current.filter { it.date != dateStr } + listOf(updated)).sortedBy { it.date } }
        recalculateState(targetDate, updated)

        val resolvedPairId = pairId.trim().ifBlank { activePairId.orEmpty() }
        viewModelScope.launch {
            counterMutex.withLock {
                val event = QuickEvent(type = "WATER", name = "Зменшення води", amount = -1)
                repository.addQuickEvent(resolvedPairId, dateStr, event)
                repository.saveDailyDocument(resolvedPairId, updated)
            }
        }
    }

    // --- Лічильники: кава ---
    fun incrementCoffee(pairId: String) {
        val targetDate = _uiState.value.selectedDate
        val today = LocalDate.now()
        if (targetDate.isAfter(today)) return

        val dateStr = targetDate.format(dateFormatter)
        val currentDoc = getDailyDocForDate(targetDate)
        val nowTimeStr = java.time.LocalTime.now().format(FORMATTER_TIME)
        val updated = currentDoc.copy(
            totalCoffee = currentDoc.totalCoffee + 1,
            lastCoffeeTime = nowTimeStr,
            updatedAt = System.currentTimeMillis()
        )
        localOptimisticDocs[dateStr] = updated
        localDirtyTimestamps[dateStr] = System.currentTimeMillis() + 3000L
        _uiState.update { it.copy(dailyDoc = updated) }
        lastObservedDoc = updated
        _cachedAllDocs.update { current -> (current.filter { it.date != dateStr } + listOf(updated)).sortedBy { it.date } }
        recalculateState(targetDate, updated)

        val resolvedPairId = pairId.trim().ifBlank { activePairId.orEmpty() }
        viewModelScope.launch {
            counterMutex.withLock {
                val event = QuickEvent(type = "COFFEE", name = "Чашка кави", amount = 1)
                repository.addQuickEvent(resolvedPairId, dateStr, event)
                repository.saveDailyDocument(resolvedPairId, updated)
            }
        }
    }

    fun decrementCoffee(pairId: String) {
        val targetDate = _uiState.value.selectedDate
        val today = LocalDate.now()
        if (targetDate.isAfter(today)) return

        val dateStr = targetDate.format(dateFormatter)
        val currentDoc = getDailyDocForDate(targetDate)
        if (currentDoc.totalCoffee <= 0) return

        val updated = currentDoc.copy(
            totalCoffee = (currentDoc.totalCoffee - 1).coerceAtLeast(0),
            updatedAt = System.currentTimeMillis()
        )
        localOptimisticDocs[dateStr] = updated
        localDirtyTimestamps[dateStr] = System.currentTimeMillis() + 3000L
        _uiState.update { it.copy(dailyDoc = updated) }
        lastObservedDoc = updated
        _cachedAllDocs.update { current -> (current.filter { it.date != dateStr } + listOf(updated)).sortedBy { it.date } }
        recalculateState(targetDate, updated)

        val resolvedPairId = pairId.trim().ifBlank { activePairId.orEmpty() }
        viewModelScope.launch {
            counterMutex.withLock {
                val event = QuickEvent(type = "COFFEE", name = "Зменшення кави", amount = -1)
                repository.addQuickEvent(resolvedPairId, dateStr, event)
                repository.saveDailyDocument(resolvedPairId, updated)
            }
        }
    }

    // --- Лічильники: їжа ---
    fun addFood(pairId: String, foodType: String) {
        val targetDate = _uiState.value.selectedDate
        val today = LocalDate.now()
        if (targetDate.isAfter(today)) return

        val dateStr = targetDate.format(dateFormatter)
        val resolvedPairId = pairId.trim().ifBlank { activePairId.orEmpty() }
        val event = QuickEvent(type = "FOOD", name = foodType, amount = 1, timestamp = System.currentTimeMillis())
        val updatedEvents = lastObservedEvents + event
        lastObservedEvents = updatedEvents
        localDirtyTimestamps[dateStr] = System.currentTimeMillis() + 3000L
        recalculateState(targetDate, explicitEvents = updatedEvents)

        viewModelScope.launch {
            counterMutex.withLock {
                repository.addQuickEvent(resolvedPairId, dateStr, event)
            }
        }
    }

    fun decrementFood(pairId: String) {
        val targetDate = _uiState.value.selectedDate
        val today = LocalDate.now()
        if (targetDate.isAfter(today)) return

        val dateStr = targetDate.format(dateFormatter)
        val resolvedPairId = pairId.trim().ifBlank { activePairId.orEmpty() }
        val foodEvents = lastObservedEvents.filter { it.type == "FOOD" }
        // B4A-18: не додаємо від'ємну подію, якщо накопичена сума вже 0.
        if (foodEvents.sumOf { it.amount } <= 0) return

        val event = QuickEvent(type = "FOOD", name = "Зменшення їжі", amount = -1, timestamp = System.currentTimeMillis())
        val updatedEvents = lastObservedEvents + event
        lastObservedEvents = updatedEvents
        localDirtyTimestamps[dateStr] = System.currentTimeMillis() + 3000L
        recalculateState(targetDate, explicitEvents = updatedEvents)

        viewModelScope.launch {
            counterMutex.withLock {
                repository.addQuickEvent(resolvedPairId, dateStr, event)
            }
        }
    }

    fun updateSavedMedications(medications: List<String>) {
        _uiState.update { it.copy(savedMedications = medications) }
        viewModelScope.launch {
            settingsManager?.updateSavedMedications(medications)
        }
    }

    // --- Лічильники: таблетки ---
    fun addPill(pairId: String, pillName: String) {
        val targetDate = _uiState.value.selectedDate
        val today = LocalDate.now()
        if (targetDate.isAfter(today)) return

        val dateStr = targetDate.format(dateFormatter)
        val currentDoc = localOptimisticDocs[dateStr]
            ?: _uiState.value.dailyDoc?.takeIf { it.date == dateStr }
            ?: cachedAllDocs.firstOrNull { it.date == dateStr }
            ?: DailyDocument(date = dateStr)
        val nowTimeStr = java.time.LocalTime.now().format(FORMATTER_TIME)
        val summary = if (pillName.isNotBlank() && !currentDoc.pillsSummary.contains(pillName)) {
            currentDoc.pillsSummary + pillName
        } else currentDoc.pillsSummary

        val updated = currentDoc.copy(
            totalPills = currentDoc.totalPills + 1,
            lastPillTime = nowTimeStr,
            lastPillName = pillName,
            pillsSummary = summary,
            updatedAt = System.currentTimeMillis()
        )
        localOptimisticDocs[dateStr] = updated
        localDirtyTimestamps[dateStr] = System.currentTimeMillis() + 3000L
        _uiState.update { it.copy(dailyDoc = updated) }
        lastObservedDoc = updated
        _cachedAllDocs.update { current -> (current.filter { it.date != dateStr } + listOf(updated)).sortedBy { it.date } }
        recalculateState(targetDate, updated)

        if (pillName.isNotBlank() && !_uiState.value.savedMedications.contains(pillName)) {
            val newMedList = (_uiState.value.savedMedications + pillName).distinct()
            updateSavedMedications(newMedList)
        }

        val resolvedPairId = pairId.trim().ifBlank { activePairId.orEmpty() }
        viewModelScope.launch {
            counterMutex.withLock {
                val event = QuickEvent(type = "PILL", name = pillName, amount = 1)
                repository.addQuickEvent(resolvedPairId, dateStr, event)
                repository.saveDailyDocument(resolvedPairId, updated)
            }
        }
    }

    fun decrementPill(pairId: String) {
        val targetDate = _uiState.value.selectedDate
        val today = LocalDate.now()
        if (targetDate.isAfter(today)) return

        val dateStr = targetDate.format(dateFormatter)
        val currentDoc = localOptimisticDocs[dateStr]
            ?: _uiState.value.dailyDoc?.takeIf { it.date == dateStr }
            ?: cachedAllDocs.firstOrNull { it.date == dateStr }
            ?: DailyDocument(date = dateStr)
        if (currentDoc.totalPills <= 0) return

        val updated = currentDoc.copy(
            totalPills = (currentDoc.totalPills - 1).coerceAtLeast(0),
            updatedAt = System.currentTimeMillis()
        )
        localOptimisticDocs[dateStr] = updated
        localDirtyTimestamps[dateStr] = System.currentTimeMillis() + 3000L
        _uiState.update { it.copy(dailyDoc = updated) }
        lastObservedDoc = updated
        _cachedAllDocs.update { current -> (current.filter { it.date != dateStr } + listOf(updated)).sortedBy { it.date } }
        recalculateState(targetDate, updated)

        val resolvedPairId = pairId.trim().ifBlank { activePairId.orEmpty() }
        viewModelScope.launch {
            counterMutex.withLock {
                val event = QuickEvent(type = "PILL", name = "Зменшення таблеток", amount = -1)
                repository.addQuickEvent(resolvedPairId, dateStr, event)
                repository.saveDailyDocument(resolvedPairId, updated)
            }
        }
    }

    // --- Швидкі події (теги) ---
    fun toggleQuickTag(pairId: String, tagName: String) {
        val targetDate = _uiState.value.selectedDate
        val today = LocalDate.now()
        if (targetDate.isAfter(today)) return

        val dateStr = targetDate.format(dateFormatter)
        val currentDoc = _uiState.value.dailyDoc?.takeIf { it.date == dateStr }
            ?: cachedAllDocs.firstOrNull { it.date == dateStr }
            ?: DailyDocument(date = dateStr)
        val currentTags = currentDoc.quickEventsTags.toMutableList()
        if (currentTags.contains(tagName)) {
            currentTags.remove(tagName)
        } else {
            currentTags.add(tagName)
        }
        val updated = currentDoc.copy(quickEventsTags = currentTags, updatedAt = System.currentTimeMillis())
        _uiState.update { it.copy(dailyDoc = updated) }
        lastObservedDoc = updated
        _cachedAllDocs.update { current -> (current.filter { it.date != dateStr } + listOf(updated)).sortedBy { it.date } }

        val resolvedPairId = pairId.trim().ifBlank { activePairId.orEmpty() }
        viewModelScope.launch {
            val event = QuickEvent(type = "TAG", name = tagName, amount = 1)
            repository.addQuickEvent(resolvedPairId, dateStr, event)
            // C5: пишемо актуальний документ одразу, без відкладеного «замороженого» знімка.
            repository.saveDailyDocument(resolvedPairId, updated)
        }
    }

    // --- Детальний лог: збереження анкети ---
    fun saveDetailedLog(
        pairId: String,
        flowIntensity: String,
        cervicalMucus: String,
        bbt: Double?,
        ovulationTestResult: String?,
        symptoms: List<String>,
        shiftFactors: List<String>,
        sexType: String = ""
    ) {
        val current = _uiState.value.dailyDoc ?: return
        val packStart = cachedPackStartDate
        val isArchived = cachedIsContraceptiveMode && packStart != null && current.date.let { predictor.parseDate(it) }?.isBefore(packStart) == true
        if (isArchived) {
            // В архівному періоді до початку прийому КОК позначка менструацій і овуляцій заблокована
            viewModelScope.launch {
                val updated = current.copy(
                    cervicalMucus = cervicalMucus,
                    bbt = bbt,
                    symptoms = symptoms,
                    shiftFactors = shiftFactors,
                    sexType = sexType
                )
                repository.saveDailyDocument(pairId, updated)
            }
            return
        }
        val updated = current.copy(
            flowIntensity = flowIntensity,
            cervicalMucus = cervicalMucus,
            bbt = bbt,
            ovulationTestResult = ovulationTestResult,
            symptoms = symptoms,
            shiftFactors = shiftFactors,
            sexType = sexType,
            isPeriodDay = BleedingIntensity.fromValue(flowIntensity).isPeriod,
            updatedAt = System.currentTimeMillis()
        )
        val dateStr = updated.date
        lastObservedDoc = updated
        _cachedAllDocs.update { current -> (current.filter { it.date != dateStr } + listOf(updated)).sortedBy { it.date } }
        val targetDate = _uiState.value.selectedDate
        cachedCycles = CycleReconciler.reconcileInternal(cachedCycles, cachedAllDocs, targetDate)
        val today = LocalDate.now()
        val immediateMetrics = predictor.calculateMetrics(cachedCycles, cachedAllDocs)
        val immediateMarkup = predictor.calculateCalendarMarkup(cachedCycles, cachedAllDocs, immediateMetrics, today, cyclesAhead = 12)
        cachedCalendarMarkup = immediateMarkup
        _uiState.update {
            it.copy(
                cycles = cachedCycles,
                calendarMarkup = immediateMarkup,
                currentMetrics = immediateMetrics,
                dailyDoc = if (it.selectedDate == targetDate) updated else it.dailyDoc
            )
        }
        recalculateState(targetDate)

        val resolvedPairId = pairId.trim().ifBlank { activePairId.orEmpty() }
        viewModelScope.launch(ioDispatcher) {
            cycleDao?.upsertDaily(updated.toEntity())
            repository.saveDailyDocument(resolvedPairId, updated)
            val reconciled = CycleReconciler.reconcile(cycleDao, cachedAllDocs, targetDate)
            cachedCycles = reconciled
            val metrics = predictor.calculateMetrics(reconciled, cachedAllDocs)
            val markup = predictor.calculateCalendarMarkup(reconciled, cachedAllDocs, metrics, LocalDate.now(), cyclesAhead = 12)
            cachedCalendarMarkup = markup
            _uiState.update { it.copy(cycles = reconciled, currentMetrics = metrics, calendarMarkup = markup) }
            recalculateState(targetDate)
        }
    }

    // --- Serverless сповіщення: позначити як прочитане ---
    fun markSupportActionRead(pairId: String, actionId: String) {
        viewModelScope.launch {
            repository.markSupportActionRead(pairId, actionId)
        }
    }


    /**
     * Швидкий вибір інтенсивності виділень (1 тап) для Zero-Friction Deck.
     */
    fun setFlowIntensity(pairId: String, flow: String) {
        val targetDate = _uiState.value.selectedDate
        val today = LocalDate.now()
        if (targetDate > today) return

        val dateStr = targetDate.format(dateFormatter)
        val currentDoc = localOptimisticDocs[dateStr]
            ?: _uiState.value.dailyDoc?.takeIf { it.date == dateStr }
            ?: cachedAllDocs.firstOrNull { it.date == dateStr }
            ?: DailyDocument(date = dateStr)

        val intensityEnum = com.bileneret.cycletracker.data.model.log.BleedingIntensity.fromValue(flow)
        val isPeriod = intensityEnum.isPeriod
        val intensity = if (intensityEnum == BleedingIntensity.NONE) "" else flow

        val updated = currentDoc.copy(
            isPeriodDay = isPeriod,
            flowIntensity = intensity,
            updatedAt = System.currentTimeMillis()
        )

        localOptimisticDocs[dateStr] = updated
        localDirtyTimestamps[dateStr] = System.currentTimeMillis() + 3000L
        lastObservedDoc = updated
        _cachedAllDocs.update { current -> (current.filter { it.date != dateStr } + listOf(updated)).sortedBy { it.date } }

        cachedCycles = CycleReconciler.reconcileInternal(cachedCycles, cachedAllDocs, targetDate)
        val immediateMetrics = predictor.calculateMetrics(cachedCycles, cachedAllDocs)
        val immediateMarkup = predictor.calculateCalendarMarkup(cachedCycles, cachedAllDocs, immediateMetrics, today, cyclesAhead = 12)
        cachedCalendarMarkup = immediateMarkup

        _uiState.update {
            it.copy(
                cycles = cachedCycles,
                calendarMarkup = immediateMarkup,
                currentMetrics = immediateMetrics,
                dailyDoc = if (it.selectedDate == targetDate) updated else it.dailyDoc
            )
        }
        recalculateState(targetDate, updated)

        val resolvedPairId = pairId.trim().ifBlank { activePairId.orEmpty() }
        viewModelScope.launch(ioDispatcher) {
            cycleDao?.upsertDaily(updated.toEntity())
            repository.saveDailyDocument(resolvedPairId, updated)
            val reconciled = CycleReconciler.reconcile(cycleDao, cachedAllDocs, targetDate)
            cachedCycles = reconciled
            val metrics = predictor.calculateMetrics(reconciled, cachedAllDocs)
            val markup = predictor.calculateCalendarMarkup(reconciled, cachedAllDocs, metrics, LocalDate.now(), cyclesAhead = 12)
            cachedCalendarMarkup = markup
            _uiState.update { it.copy(cycles = reconciled, currentMetrics = metrics, calendarMarkup = markup) }
            recalculateState(targetDate)
            schedulePairCycleSummarySync()
        }
    }

    /**
     * Перемикає «Режим тиші на 24 години» (Emergency Mute).
     */
    fun toggleEmergencyMute24h(pairId: String) {
        val currentAccount = cachedUserAccount ?: return
        val currentPolicy = currentAccount.sharingPolicy ?: com.bileneret.cycletracker.data.SharingPolicy()
        // C5: перевірка активності режиму тиші — строго за серверним часом.
        val newUntil = if (currentPolicy.isEmergencyMuteActive(currentServerTimeMillis())) 0L
        else currentServerTimeMillis() + 24 * 3600 * 1000L
        val updatedPolicy = currentPolicy.copy(emergencyMuteUntil = newUntil)
        val updatedAccount = currentAccount.copy(sharingPolicy = updatedPolicy)
        cachedUserAccount = updatedAccount
        _uiState.update { it.copy(userAccount = updatedAccount) }
        viewModelScope.launch {
            repository.saveUserAccount(updatedAccount)
        }
    }

    /**
     * Зберігає особисті нотатки клінічного журналу.
     */
    fun updateClinicalNotes(pairId: String, notes: String) {
        val targetDate = _uiState.value.selectedDate
        val dateStr = targetDate.format(dateFormatter)
        val currentDoc = localOptimisticDocs[dateStr]
            ?: _uiState.value.dailyDoc?.takeIf { it.date == dateStr }
            ?: cachedAllDocs.firstOrNull { it.date == dateStr }
            ?: DailyDocument(date = dateStr)

        val updated = currentDoc.copy(notes = notes, updatedAt = System.currentTimeMillis())
        localOptimisticDocs[dateStr] = updated
        localDirtyTimestamps[dateStr] = System.currentTimeMillis() + 3000L
        lastObservedDoc = updated
        _cachedAllDocs.update { current -> (current.filter { it.date != dateStr } + listOf(updated)).sortedBy { it.date } }
        _uiState.update { it.copy(dailyDoc = if (it.selectedDate == targetDate) updated else it.dailyDoc) }

        val resolvedPairId = pairId.trim().ifBlank { activePairId.orEmpty() }
        viewModelScope.launch(ioDispatcher) {
            cycleDao?.upsertDaily(updated.toEntity())
            repository.saveDailyDocument(resolvedPairId, updated)
        }
    }

    /**
     * Оновлює клінічні маркери (БТТ, цервікальний слиз, нічна зміна).
     */
    fun updateBbtAndMucus(pairId: String, bbt: Double?, mucus: String, isNightShift: Boolean) {
        val targetDate = _uiState.value.selectedDate
        val today = LocalDate.now()
        val dateStr = targetDate.format(dateFormatter)
        val currentDoc = localOptimisticDocs[dateStr]
            ?: _uiState.value.dailyDoc?.takeIf { it.date == dateStr }
            ?: cachedAllDocs.firstOrNull { it.date == dateStr }
            ?: DailyDocument(date = dateStr)

        val shiftFactors = currentDoc.shiftFactors.toMutableList()
        if (isNightShift && !shiftFactors.contains("Нічна зміна")) {
            shiftFactors.add("Нічна зміна")
        } else if (!isNightShift) {
            shiftFactors.remove("Нічна зміна")
        }

        val updated = currentDoc.copy(
            bbt = bbt,
            cervicalMucus = mucus,
            shiftFactors = shiftFactors,
            updatedAt = System.currentTimeMillis()
        )

        localOptimisticDocs[dateStr] = updated
        localDirtyTimestamps[dateStr] = System.currentTimeMillis() + 3000L
        lastObservedDoc = updated
        _cachedAllDocs.update { current -> (current.filter { it.date != dateStr } + listOf(updated)).sortedBy { it.date } }

        val immediateMetrics = predictor.calculateMetrics(cachedCycles, cachedAllDocs)
        val immediateMarkup = predictor.calculateCalendarMarkup(cachedCycles, cachedAllDocs, immediateMetrics, today, cyclesAhead = 12)
        cachedCalendarMarkup = immediateMarkup

        _uiState.update {
            it.copy(
                calendarMarkup = immediateMarkup,
                currentMetrics = immediateMetrics,
                dailyDoc = if (it.selectedDate == targetDate) updated else it.dailyDoc
            )
        }
        recalculateState(targetDate, updated)

        val resolvedPairId = pairId.trim().ifBlank { activePairId.orEmpty() }
        viewModelScope.launch(ioDispatcher) {
            cycleDao?.upsertDaily(updated.toEntity())
            repository.saveDailyDocument(resolvedPairId, updated)
        }
    }


    private fun getDaysSuffix(days: Int): String {
        val absDays = Math.abs(days)
        return when {
            absDays % 10 == 1 && absDays % 100 != 11 -> "день"
            absDays % 10 in 2..4 && absDays % 100 !in 12..14 -> "дні"
            else -> "днів"
        }
    }

    fun cycleMood(pairId: String) {
        val currentMood = _uiState.value.dailyDoc?.moodLevel ?: -1
        val nextMood = if (currentMood >= 5) 0 else currentMood + 1
        setMood(pairId, nextMood)
    }

    fun cycleEnergy(pairId: String) {
        val currentEnergy = _uiState.value.dailyDoc?.energyLevel.orEmpty()
        val nextEnergy = when (currentEnergy) {
            "FULL", "LIGHTNING" -> "HALF"
            "HALF" -> "LOW"
            "LOW" -> "EMPTY"
            "EMPTY", "CROSSED" -> "FULL"
            else -> "FULL"
        }
        setEnergy(pairId, nextEnergy)
    }

    fun restoreDailyDocumentSnapshot(pairId: String, snapshot: DailyDocument) {
        viewModelScope.launch {
            repository.saveDailyDocument(pairId, snapshot)
        }
    }

    fun updateSymptoms(pairId: String, symptoms: List<String>) {
        val targetDate = _uiState.value.selectedDate
        val dateStr = targetDate.format(dateFormatter)
        val currentDoc = localOptimisticDocs[dateStr]
            ?: _uiState.value.dailyDoc?.takeIf { it.date == dateStr }
            ?: cachedAllDocs.firstOrNull { it.date == dateStr }
            ?: DailyDocument(date = dateStr)

        val updated = currentDoc.copy(symptoms = symptoms, updatedAt = System.currentTimeMillis())
        localOptimisticDocs[dateStr] = updated
        localDirtyTimestamps[dateStr] = System.currentTimeMillis() + 3000L
        lastObservedDoc = updated
        _cachedAllDocs.update { current -> (current.filter { it.date != dateStr } + listOf(updated)).sortedBy { it.date } }

        _uiState.update { it.copy(dailyDoc = if (it.selectedDate == targetDate) updated else it.dailyDoc) }
        recalculateState(targetDate, updated)

        val resolvedPairId = pairId.trim().ifBlank { activePairId.orEmpty() }
        viewModelScope.launch(ioDispatcher) {
            cycleDao?.upsertDaily(updated.toEntity())
            repository.saveDailyDocument(resolvedPairId, updated)
        }
    }

    override fun onCleared() {
        // C5: перед знищенням ViewModel зберігаємо лише нотатки, накладаючи їх
        // на найсвіжіший документ дня, а не на заморожений знімок.
        if (pendingNotesByDate.isNotEmpty()) {
            val pendingSnapshot = pendingNotesByDate.toMap()
            // appScope у проді вже працює на Dispatchers.IO; у тестах сюди передається
            // TestScope, тому явний диспетчер не нав'язуємо.
            appScope.launch {
                pendingSnapshot.forEach { (dateStr, pending) ->
                    try {
                        val base = localOptimisticDocs[dateStr]
                            ?: cachedAllDocs.firstOrNull { it.date == dateStr }
                            ?: DailyDocument(date = dateStr)
                        repository.saveDailyDocument(
                            pending.first,
                            base.copy(notes = pending.second, updatedAt = System.currentTimeMillis())
                        )
                    } catch (e: Exception) {
                        Log.e("DashboardViewModel", "onCleared: Failed to auto-save pending notes", e)
                    }
                }
            }
        }
        midnightReceiver?.let { runCatching { settingsManager?.context?.unregisterReceiver(it) } }
        midnightReceiver = null
        super.onCleared()
    }

    companion object {
        private val UA_LOCALE = java.util.Locale.forLanguageTag("uk-UA")
        private val FORMATTER_DAY_MONTH = DateTimeFormatter.ofPattern("d MMMM", UA_LOCALE)
        private val FORMATTER_DAY_OF_WEEK = DateTimeFormatter.ofPattern("EEEE", UA_LOCALE)
        private val FORMATTER_TIME = DateTimeFormatter.ofPattern("HH:mm")
        private const val OPTIMISTIC_DOC_TTL_MS = 10 * 60 * 1000L // 10 хвилин
        // B4B-01: той самий ліміт, що і в QuickNotesBottomSheet (500 символів).
        private const val MAX_QUICK_NOTE_LENGTH = 500
    }
}
