package com.bileneret.cycletracker.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bileneret.cycletracker.data.CycleRepository
import com.bileneret.cycletracker.data.DailyDocument
import com.bileneret.cycletracker.data.local.CycleEntity
import com.bileneret.cycletracker.domain.BiometricCorrelationEngine
import com.bileneret.cycletracker.domain.CorrelationAnalysisResult
import com.bileneret.cycletracker.domain.trends.TrendsMode
import com.bileneret.cycletracker.domain.trends.TrendsUiState
import com.bileneret.cycletracker.services.PhasePredictor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import java.time.LocalDate

/**
 * ViewModel для екранів дворівневої аналітики, динаміки циклів і теплової матриці симптомів.
 * Усі обчислення й агрегації виконуються реактивно на диспетчері Dispatchers.Default.
 */
class TrendsViewModel(
    private val repository: CycleRepository,
    private val predictor: PhasePredictor = PhasePredictor(),
    private val correlationEngine: BiometricCorrelationEngine = BiometricCorrelationEngine()
) : ViewModel() {

    private val _selectedMode = MutableStateFlow(TrendsMode.HUMAN)
    val selectedMode: StateFlow<TrendsMode> = _selectedMode

    fun selectMode(mode: TrendsMode) {
        _selectedMode.value = mode
    }

    /**
     * Аналітичний конвеєр: залежить лише від даних Room.
     * Перемикання режиму (HUMAN/CLINICAL) не входить у combine, щоб не перераховувати
     * клінічні агрегати на кожен тап по вкладці (B8A-13).
     */
    private val analyticsState: Flow<TrendsUiState> = combine(
        repository.observeCycles(),
        repository.observeDailyDocuments()
    ) { cycles, docs ->
        buildAnalyticsState(cycles, docs)
    }
        .flowOn(Dispatchers.Default)
        // Помилка читання Room/розрахунків не повинна залишати вічний CircularProgressIndicator (B8A-12):
        // віддаємо порожній незавантажений стан, екран покаже порожню аналітику.
        .catch { _ ->
            emit(TrendsUiState(isLoading = false))
        }

    val uiState: StateFlow<TrendsUiState> = combine(
        analyticsState,
        _selectedMode
    ) { state, mode ->
        state.copy(selectedMode = mode)
    }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = TrendsUiState(isLoading = true)
        )

    private fun buildAnalyticsState(
        cycles: List<CycleEntity>,
        docs: List<DailyDocument>
    ): TrendsUiState {
        // «Сьогодні» та вікно перераховуються на кожну емісію даних, а не заморожуються
        // під час створення ViewModel (B8A-10).
        val today = LocalDate.now()
        val cutoff = today.minusDays(180)

        // Room віддає документи в порядку date DESC. Предиктор (Sensiplan 3/6, вікна циклів)
        // очікує зростаючий порядок, тому сортуємо строго ASC (B8A-01).
        val docsAsc = docs.sortedBy { predictor.parseDate(it.date) ?: LocalDate.MIN }
        val cyclesAsc = cycles.sortedBy { predictor.parseDate(it.startDate) ?: LocalDate.MIN }

        val recentDocs = docsAsc.filter { doc ->
            predictor.parseDate(doc.date)?.let { !it.isBefore(cutoff) } == true
        }

        val metrics = predictor.calculateCycleTrendMetrics(cyclesAsc, docsAsc)
        // B8A-16: до теплової карти не повинні потрапляти дні поза межами відомих циклів —
        // інакше дні до першого старту потрапляють у «фолікулярну», а багатомісячна затримка
        // цілком приписується лютеїновій фазі.
        val symptomFrequencies = predictor.calculateSymptomPhaseFrequency(
            cyclesAsc,
            docsWithinKnownCycles(cyclesAsc, docsAsc)
        )

        val activeCycle = cyclesAsc.lastOrNull()?.let { cycle ->
            if (cycle.endDate == null || cycle.cycleLength == null) cycle else null
        }

        val acogProfile = predictor.calculateAcogClinicalProfile(cyclesAsc, docsAsc, today)

        // Вікно аналізу строго 180 днів: історію дворічної давності не можна видавати
        // за поточну динаміку (B8A-10).
        val correlationAnalysis = correlationEngine.analyzeCorrelations(recentDocs)
        // Стабільний пошук пари «дефіцит сну (48 год) -> спазми й біль» за емодзі-ідентифікаторами,
        // незалежний від локалізованих заголовків інсайтів.
        val sleepInsight = if (correlationAnalysis is CorrelationAnalysisResult.Success) {
            correlationAnalysis.insights.firstOrNull {
                it.factorEmoji == "🌙" && it.targetEmoji == "🩸"
            }
        } else null

        return TrendsUiState(
            isLoading = false,
            cycleMetrics = metrics,
            symptomFrequencies = symptomFrequencies,
            prePmsAlert = null,
            activeCycle = activeCycle,
            recentDocs = recentDocs,
            acogProfile = acogProfile,
            sleepInsight = sleepInsight
        )
    }

    /**
     * Залишає лише документи всередині вікон відомих циклів.
     * Останнє вікно обмежене фактичною/очікуваною довжиною (максимум 45 днів):
     * дні багатомісячної затримки не є лютеїновою фазою (B8A-16).
     * Якщо стартів циклів немає, поведінка не змінюється — фільтрувати нема за чим.
     */
    private fun docsWithinKnownCycles(
        cycles: List<CycleEntity>,
        docs: List<DailyDocument>
    ): List<DailyDocument> {
        if (cycles.isEmpty() || docs.isEmpty()) return docs

        val lengthByStart = cycles.mapNotNull { cycle ->
            predictor.parseDate(cycle.startDate)?.let { it to cycle.cycleLength }
        }.toMap()
        val starts = lengthByStart.keys.sorted()
        if (starts.isEmpty()) return docs

        val windows = starts.mapIndexed { index, start ->
            val next = starts.getOrNull(index + 1)
            val expected = lengthByStart[start] ?: 45
            start to (next ?: start.plusDays(expected.coerceAtMost(45).toLong()))
        }

        return docs.filter { doc ->
            val date = predictor.parseDate(doc.date) ?: return@filter false
            windows.any { (from, toExclusive) -> date >= from && date < toExclusive }
        }
    }
}
