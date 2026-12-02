package com.bileneret.cycletracker.viewmodel

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bileneret.cycletracker.data.DailyDocument
import com.bileneret.cycletracker.data.FirebaseRepository
import com.bileneret.cycletracker.data.local.CycleDao
import com.bileneret.cycletracker.data.local.UserCustomTagEntity
import com.bileneret.cycletracker.data.local.toDailyDocument
import com.bileneret.cycletracker.data.local.toEntity
import com.bileneret.cycletracker.data.model.log.BleedingIntensity
import com.bileneret.cycletracker.data.model.log.CervicalMucusType
import com.bileneret.cycletracker.data.model.log.IntimacyType
import com.bileneret.cycletracker.data.model.log.OvulationTestResult
import com.bileneret.cycletracker.data.model.log.TagCategory
import com.bileneret.cycletracker.data.AppCoroutineScope
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * UI-стан екрана «Детальний лог дня».
 */
data class DetailedLogUiState(
    val selectedDate: LocalDate = LocalDate.now(),
    val formattedDateTitle: String = "",
    val pairId: String = "",
    val bleedingIntensity: BleedingIntensity = BleedingIntensity.NONE,
    val cervicalMucus: CervicalMucusType? = null,
    val bbt: Double? = null,
    val isDisturbedTemp: Boolean = false,
    val bbtInputText: String = "",
    val ovulationTest: OvulationTestResult = OvulationTestResult.NONE,
    val selectedSymptoms: Set<String> = emptySet(),
    val selectedShiftFactors: Set<String> = emptySet(),
    val customSymptoms: List<UserCustomTagEntity> = emptyList(),
    val customShiftFactors: List<UserCustomTagEntity> = emptyList(),
    val intimacyType: IntimacyType = IntimacyType.NONE,
    val selectedIntimacyTags: Set<String> = emptySet(),
    val isPeriodDay: Boolean = false,
    val bbtReminderEnabled: Boolean = false,
    val bbtReminderMode: String = "SYSTEM_ALARM",
    val bbtReminderTime: String = "07:00",
    val isSavedIndicatorVisible: Boolean = false,
    val isSaving: Boolean = false,
    val allDocs: List<DailyDocument> = emptyList(),
    val isFutureDate: Boolean = false
)

/**
 * ViewModel модуля «Детальний лог дня».
 * Відповідає за реактивне збереження в Room DB (@Upsert), керування кастомними тегами,
 * клінічну точність біомаркерів і нульовий витік приватних інтимних даних.
 */
class DetailedLogViewModel(
    private val cycleDao: CycleDao,
    private val repository: FirebaseRepository,
    private val savedStateHandle: SavedStateHandle? = null,
    private val settingsManager: com.bileneret.cycletracker.data.SettingsManager? = null,
    private val context: android.content.Context? = null,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val appScope: CoroutineScope = AppCoroutineScope
) : ViewModel() {

    companion object {
        val DEFAULT_SYMPTOMS = listOf(
            "Тягнучий біль унизу",
            "Спазми",
            "Біль у попереку",
            "Набухання/чутливість грудей",
            "Мігрень / головний біль",
            "Здуття живота",
            "Набряки",
            "Нудота",
            "Слабкість / сонливість",
            "Дратівливість"
        )

        val DEFAULT_SHIFT_FACTORS = listOf(
            "Безсоння / недосип",
            "Нічна зміна",
            "Сильний стрес / тривога",
            "Хвороба / застуда",
            "Прийом антибіотиків",
            "Екстрена контрацепція (Постинор/Ескапел)",
            "Алкоголь",
            "Зміна часового поясу / переліт",
            "Інтенсивний спорт / дієта"
        )

        val INTIMACY_DETAILS = listOf(
            "Оргазм досягнуто",
            "Високе лібідо",
            "Знижене лібідо / не хотілося",
            "Біль / сухість / дискомфорт",
            "Використання секс-іграшок",
            "Оральний контакт"
        )

        private val DATE_TITLE_FORMATTER = DateTimeFormatter.ofPattern("d MMMM, EEEE", Locale.forLanguageTag("uk"))
    }

    private val _uiState = MutableStateFlow(DetailedLogUiState())
    val uiState: StateFlow<DetailedLogUiState> = _uiState.asStateFlow()

    private var dateJob: Job? = null
    private var customTagsJob: Job? = null
    private var saveIndicatorJob: Job? = null
    private var persistenceJob: Job? = null
    private var currentDailyDoc: DailyDocument? = null

    // B4A-01 / B4C-27: єдиний серіалізований записувач.
    // Кожен запис несе незмінний знімок екрана, тому зміна дати
    // не може призвести до запису полів старого дня в новий.
    private val saveMutex = Mutex()
    // C5: послідовності per-date. Скалярні лічильники призводили до того, що
    // збереження на Дні B («seq більше») відкидало відкладений flush Дня A.
    private val saveSequenceByDate = mutableMapOf<String, Long>()
    private val lastSavedSequenceByDate = java.util.concurrent.ConcurrentHashMap<String, Long>()

    /** Атомарно видає наступну послідовність запису для конкретної дати. */
    private fun nextSaveSequence(dateStr: String): Long = synchronized(saveSequenceByDate) {
        val next = (saveSequenceByDate[dateStr] ?: 0L) + 1L
        saveSequenceByDate[dateStr] = next
        next
    }

    /**
     * Незмінний знімок редагованих полів екрана на момент зміни.
     * Саме він (а не поточний `_uiState.value`) потрапляє в Room/Firestore.
     */
    private data class SaveSnapshot(
        val dateStr: String,
        val pairId: String,
        val isPeriodDay: Boolean,
        val bleedingIntensity: BleedingIntensity,
        val cervicalMucus: CervicalMucusType?,
        val bbt: Double?,
        val isDisturbedTemp: Boolean,
        val ovulationTest: OvulationTestResult,
        val selectedSymptoms: Set<String>,
        val selectedShiftFactors: Set<String>,
        val intimacyType: IntimacyType,
        val selectedIntimacyTags: Set<String>
    )

    private fun DetailedLogUiState.toSaveSnapshot(): SaveSnapshot = SaveSnapshot(
        dateStr = selectedDate.format(DateTimeFormatter.ISO_LOCAL_DATE),
        pairId = pairId,
        isPeriodDay = isPeriodDay,
        bleedingIntensity = bleedingIntensity,
        cervicalMucus = cervicalMucus,
        bbt = bbt,
        isDisturbedTemp = isDisturbedTemp,
        ovulationTest = ovulationTest,
        selectedSymptoms = selectedSymptoms.toSet(),
        selectedShiftFactors = selectedShiftFactors.toSet(),
        intimacyType = intimacyType,
        selectedIntimacyTags = selectedIntimacyTags.toSet()
    )

    init {
        // Підтримка передавання дати через SavedStateHandle за наявності
        val initialDateStr = savedStateHandle?.get<String>("targetDate")
        if (!initialDateStr.isNullOrBlank()) {
            runCatching { LocalDate.parse(initialDateStr) }.getOrNull()?.let { date ->
                loadDate(date, savedStateHandle.get<String>("pairId").orEmpty())
            }
        }

        if (settingsManager != null) {
            viewModelScope.launch {
                settingsManager.bbtReminderEnabled.collect { enabled ->
                    _uiState.update { it.copy(bbtReminderEnabled = enabled) }
                }
            }
            viewModelScope.launch {
                settingsManager.bbtReminderMode.collect { mode ->
                    _uiState.update { it.copy(bbtReminderMode = mode) }
                }
            }
            viewModelScope.launch {
                settingsManager.bbtReminderTime.collect { time ->
                    _uiState.update { it.copy(bbtReminderTime = time) }
                }
            }
        }

        viewModelScope.launch {
            cycleDao.getAllDailies().collect { entities ->
                val docs = entities.map { it.toDailyDocument() }
                _uiState.update { it.copy(allDocs = docs) }
            }
        }
    }

    /**
     * Завантажує дані вибраного дня з Room DB і запускає спостереження за кастомними тегами.
     */
    fun loadDate(date: LocalDate, pairId: String) {
        val today = LocalDate.now()
        val isFuture = date.isAfter(today)

        if (_uiState.value.selectedDate == date && _uiState.value.pairId == pairId && currentDailyDoc != null) {
            return
        }

        // B4A-01: flush виконується ДО зміни selectedDate і отримує синхронний знімок
        // старого дня. Далі поля екрана негайно очищаються, щоб у вікні завантаження
        // користувач не редагував значення попередньої дати.
        flushPendingSave()

        val dateStr = date.format(DateTimeFormatter.ISO_LOCAL_DATE)
        val locale = Locale.forLanguageTag("uk")
        val dayMonth = date.format(DateTimeFormatter.ofPattern("d MMMM", locale))
        val dayOfWeek = date.format(DateTimeFormatter.ofPattern("EE", locale))
            .replaceFirstChar { char -> char.titlecase(locale) }
        val title = "$dayMonth, $dayOfWeek"

        _uiState.update {
            it.copy(
                selectedDate = date,
                formattedDateTitle = title,
                pairId = pairId,
                isFutureDate = isFuture,
                bleedingIntensity = BleedingIntensity.NONE,
                cervicalMucus = null,
                bbt = null,
                bbtInputText = "",
                isDisturbedTemp = false,
                ovulationTest = OvulationTestResult.NONE,
                selectedSymptoms = emptySet(),
                selectedShiftFactors = emptySet(),
                intimacyType = IntimacyType.NONE,
                selectedIntimacyTags = emptySet(),
                isPeriodDay = false
            )
        }

        // ЖОРСТКА ІЗОЛЯЦІЯ:
        // 1) Документ дня завантажується строго ОДНОРАЗОВО під час входу на екран (getDailyByDateSync).
        // 2) Повністю вимкнено активний Flow.collect для поточного дня! База даних не шле емісій в UI під час редагування.
        dateJob?.cancel()
        dateJob = viewModelScope.launch(ioDispatcher) {
            // C5: дочікуємося завершення незавершеного запису, інакше швидке
            // перемикання A → B → A прочитає застарілий знімок Room до flush.
            val entity = saveMutex.withLock { cycleDao.getDailyByDateSync(dateStr) }
            val doc = entity?.toDailyDocument() ?: DailyDocument(date = dateStr)

            val intensity = BleedingIntensity.fromValue(doc.flowIntensity)
            val mucus = CervicalMucusType.fromValue(doc.cervicalMucus)
            val ovTest = OvulationTestResult.fromSymbol(doc.ovulationTestResult)
            val intimacy = IntimacyType.fromValue(doc.sexType)

            // B4C-05: інваріант «мажучі виділення/порожня інтенсивність ніколи не відкривають менструацію».
            // B4C-09: для «Не було» приховані інтимні деталі не повинні залишатися в стані.
            val normalizedPeriodDay = intensity.isPeriod
            val normalizedIntimacyTags: Set<String> = if (intimacy == IntimacyType.NONE) {
                emptySet()
            } else {
                doc.intimacyTags.toSet()
            }

            withContext(Dispatchers.Main) {
                // Запис знімка прив'язуємо до дати: скасована корутина не повинна
                // перезаписати currentDailyDoc іншого дня.
                if (_uiState.value.selectedDate == date) {
                    currentDailyDoc = doc
                }
                _uiState.update { current ->
                    current.copy(
                        bleedingIntensity = intensity,
                        cervicalMucus = mucus,
                        bbt = doc.bbt,
                        isDisturbedTemp = doc.isDisturbedTemp,
                        bbtInputText = doc.bbt?.let { String.format(Locale.US, "%.2f", it) }.orEmpty(),
                        ovulationTest = ovTest,
                        selectedSymptoms = doc.symptoms.toSet(),
                        selectedShiftFactors = doc.shiftFactors.toSet(),
                        intimacyType = intimacy,
                        selectedIntimacyTags = normalizedIntimacyTags,
                        isPeriodDay = normalizedPeriodDay
                    )
                }
            }
        }

        observeCustomTags()
    }

    private fun observeCustomTags() {
        if (customTagsJob?.isActive == true) return
        customTagsJob = viewModelScope.launch {
            launch {
                cycleDao.getCustomTagsByCategory(TagCategory.SYMPTOM).collect { tags ->
                    _uiState.update { it.copy(customSymptoms = tags) }
                }
            }
            launch {
                cycleDao.getCustomTagsByCategory(TagCategory.SHIFT_FACTOR).collect { tags ->
                    _uiState.update { it.copy(customShiftFactors = tags) }
                }
            }
        }
    }

    // ========================================================
    // 1. Секція: інтенсивність кровотечі
    // ========================================================

    fun setBleedingIntensity(intensity: BleedingIntensity) {
        if (_uiState.value.selectedDate.isAfter(LocalDate.now())) return
        val current = _uiState.value.bleedingIntensity
        val next = if (current == intensity) BleedingIntensity.NONE else intensity

        // Клінічне правило: лише LIGHT, MEDIUM, HEAVY встановлюють isPeriodDay = true
        // SPOTTING і NONE скидають статус менструації
        val nextPeriodDay = next.isPeriod

        _uiState.update {
            it.copy(
                bleedingIntensity = next,
                isPeriodDay = nextPeriodDay
            )
        }
        triggerReactivePersistence(updateWidgets = true)
    }

    // ========================================================
    // 2. Секція: цервікальний слиз
    // ========================================================

    fun setCervicalMucus(type: CervicalMucusType?) {
        if (_uiState.value.selectedDate.isAfter(LocalDate.now())) return
        val current = _uiState.value.cervicalMucus
        val next = if (current == type) null else type
        _uiState.update { it.copy(cervicalMucus = next) }
        triggerReactivePersistence(updateWidgets = true)
    }

    // ========================================================
    // 3. Секція: фізіологічні біомаркери (БТТ і овуляція)
    // ========================================================

    private var bbtDebounceJob: Job? = null

    // B4C-04: єдиний клінічний діапазон введення, кнопок ± і збереження.
    private val bbtMin = 35.0
    private val bbtMax = 42.0

    fun adjustBbt(delta: Double) {
        if (_uiState.value.selectedDate.isAfter(LocalDate.now())) return
        bbtDebounceJob?.cancel()
        val current = _uiState.value.bbt ?: 36.6
        val clamped = (current + delta).coerceIn(bbtMin, bbtMax)
        // Точність строго до 2 десяткових знаків (база Sensiplan: крок 0.05°C / 0.1°C)
        val rounded = String.format(Locale.US, "%.2f", clamped).toDouble()

        _uiState.update {
            it.copy(
                bbt = rounded,
                bbtInputText = String.format(Locale.US, "%.2f", rounded)
            )
        }
        triggerReactivePersistence(updateWidgets = true)
    }

    fun onBbtInputChanged(rawText: String) {
        if (_uiState.value.selectedDate.isAfter(LocalDate.now())) return
        if (rawText.length > 5) return
        val clean = rawText.replace(',', '.')
        if (clean.isNotEmpty() && !clean.matches(Regex("""^\d{0,2}(\.\d{0,2})?$"""))) {
            return
        }

        val parsed = clean.toDoubleOrNull()
        _uiState.update { current ->
            current.copy(
                bbtInputText = clean,
                bbt = if (clean.isEmpty()) null else if (parsed != null && parsed in bbtMin..bbtMax) parsed else current.bbt
            )
        }

        bbtDebounceJob?.cancel()
        bbtDebounceJob = viewModelScope.launch {
            delay(600L)
            if (clean.isEmpty() || (parsed != null && parsed in bbtMin..bbtMax)) {
                triggerReactivePersistence(updateWidgets = true)
            }
        }
    }

    fun toggleDisturbedTemp(isDisturbed: Boolean) {
        if (_uiState.value.selectedDate.isAfter(LocalDate.now())) return
        _uiState.update { it.copy(isDisturbedTemp = isDisturbed) }
        triggerReactivePersistence(updateWidgets = false)
    }

    fun setOvulationTest(result: OvulationTestResult) {
        if (_uiState.value.selectedDate.isAfter(LocalDate.now())) return
        val current = _uiState.value.ovulationTest
        val next = if (current == result) OvulationTestResult.NONE else result
        _uiState.update { it.copy(ovulationTest = next) }
        triggerReactivePersistence(updateWidgets = false)
    }

    // ========================================================
    // 4. Секція: симптоми ПМС і кастомні теги
    // ========================================================

    fun toggleSymptom(symptom: String) {
        if (_uiState.value.selectedDate.isAfter(LocalDate.now())) return
        val current = _uiState.value.selectedSymptoms
        val next = if (current.contains(symptom)) current - symptom else current + symptom
        _uiState.update { it.copy(selectedSymptoms = next) }
        triggerReactivePersistence(updateWidgets = false)
    }

    fun addCustomSymptom(title: String) {
        addCustomTag(TagCategory.SYMPTOM, title)
    }

    private fun allTitlesFor(category: TagCategory): List<String> = when (category) {
        TagCategory.SYMPTOM -> DEFAULT_SYMPTOMS + _uiState.value.customSymptoms.map { it.title }
        TagCategory.SHIFT_FACTOR -> DEFAULT_SHIFT_FACTORS + _uiState.value.customShiftFactors.map { it.title }
    }

    private fun selectTag(category: TagCategory, title: String) {
        when (category) {
            TagCategory.SYMPTOM -> _uiState.update { it.copy(selectedSymptoms = it.selectedSymptoms + title) }
            TagCategory.SHIFT_FACTOR -> _uiState.update { it.copy(selectedShiftFactors = it.selectedShiftFactors + title) }
        }
    }

    /**
     * B4C-10: переносить/видаляє значення тега в уже збережених днях,
     * щоб перейменований або видалений тег не залишався «сиротою» в історії.
     */
    private suspend fun migrateTagInSavedDays(category: TagCategory, oldTitle: String, newTitle: String?) {
        val docs = cycleDao.getAllDailiesSync().map { it.toDailyDocument() }
        docs.forEach { doc ->
            val source = when (category) {
                TagCategory.SYMPTOM -> doc.symptoms
                TagCategory.SHIFT_FACTOR -> doc.shiftFactors
            }
            if (source.none { it == oldTitle }) return@forEach
            val migrated = source.mapNotNull { value -> if (value == oldTitle) newTitle else value }.distinct()
            val updated = when (category) {
                TagCategory.SYMPTOM -> doc.copy(symptoms = migrated, updatedAt = System.currentTimeMillis())
                TagCategory.SHIFT_FACTOR -> doc.copy(shiftFactors = migrated, updatedAt = System.currentTimeMillis())
            }
            cycleDao.upsertDaily(updated.toEntity())
        }
    }

    fun addCustomTag(category: TagCategory, title: String) {
        if (_uiState.value.selectedDate.isAfter(LocalDate.now())) return
        val trimmed = title.trim()
        if (trimmed.isBlank()) return

        // B4C-13: кастомний тег не повинен дублювати типовий або вже наявний
        // (зокрема той, що відрізняється лише регістром).
        val existingCanonical = allTitlesFor(category).firstOrNull { it.equals(trimmed, ignoreCase = true) }
        if (existingCanonical != null) {
            selectTag(category, existingCanonical)
            triggerReactivePersistence(updateWidgets = false)
            return
        }

        viewModelScope.launch {
            val tag = UserCustomTagEntity(category = category, title = trimmed)
            cycleDao.insertCustomTag(tag)
            selectTag(category, trimmed)
            triggerReactivePersistence(updateWidgets = false)
        }
    }

    fun updateCustomTag(tag: UserCustomTagEntity, newTitle: String) {
        val trimmed = newTitle.trim()
        if (trimmed.isBlank() || trimmed == tag.title) return

        viewModelScope.launch {
            // B4C-06 / B4C-13: перейменування в наявну назву не повинно
            // призводити до SQLiteConstraintException і падіння застосунку.
            val candidateExists = allTitlesFor(tag.category).any {
                !it.equals(tag.title, ignoreCase = true) && it.equals(trimmed, ignoreCase = true)
            }
            if (candidateExists) {
                Log.w("DetailedLogViewModel", "updateCustomTag: tag '$trimmed' already exists in ${tag.category}")
                return@launch
            }

            try {
                cycleDao.updateCustomTag(tag.copy(title = trimmed))
                withContext(ioDispatcher) { migrateTagInSavedDays(tag.category, tag.title, trimmed) }
                when (tag.category) {
                    TagCategory.SYMPTOM -> {
                        if (_uiState.value.selectedSymptoms.contains(tag.title)) {
                            val next = (_uiState.value.selectedSymptoms - tag.title) + trimmed
                            _uiState.update { it.copy(selectedSymptoms = next) }
                        }
                    }
                    TagCategory.SHIFT_FACTOR -> {
                        if (_uiState.value.selectedShiftFactors.contains(tag.title)) {
                            val next = (_uiState.value.selectedShiftFactors - tag.title) + trimmed
                            _uiState.update { it.copy(selectedShiftFactors = next) }
                        }
                    }
                }
                triggerReactivePersistence(updateWidgets = false)
            } catch (e: Exception) {
                Log.e("DetailedLogViewModel", "updateCustomTag failed for '${tag.title}' -> '$trimmed'", e)
            }
        }
    }

    fun removeCustomTag(tag: UserCustomTagEntity) {
        viewModelScope.launch {
            try {
                cycleDao.deleteCustomTag(tag)
                // B4C-10: прибираємо значення тега зі збережених днів, а не лише з поточного.
                withContext(ioDispatcher) { migrateTagInSavedDays(tag.category, tag.title, null) }
                when (tag.category) {
                    TagCategory.SYMPTOM -> {
                        val next = _uiState.value.selectedSymptoms - tag.title
                        _uiState.update { it.copy(selectedSymptoms = next) }
                    }
                    TagCategory.SHIFT_FACTOR -> {
                        val next = _uiState.value.selectedShiftFactors - tag.title
                        _uiState.update { it.copy(selectedShiftFactors = next) }
                    }
                }
                triggerReactivePersistence(updateWidgets = false)
            } catch (e: Exception) {
                Log.e("DetailedLogViewModel", "removeCustomTag failed for '${tag.title}'", e)
            }
        }
    }

    // ========================================================
    // 5. Секція: фактори зсуву циклу
    // ========================================================

    fun toggleShiftFactor(factor: String) {
        if (_uiState.value.selectedDate.isAfter(LocalDate.now())) return
        val current = _uiState.value.selectedShiftFactors
        val next = if (current.contains(factor)) current - factor else current + factor
        _uiState.update { it.copy(selectedShiftFactors = next) }
        triggerReactivePersistence(updateWidgets = false)
    }

    fun addCustomShiftFactor(title: String) {
        addCustomTag(TagCategory.SHIFT_FACTOR, title)
    }

    // ========================================================
    // 6. Секція: інтимна близькість (строго приватні поля)
    // ========================================================

    fun setIntimacyType(type: IntimacyType) {
        if (_uiState.value.selectedDate.isAfter(LocalDate.now())) return
        val current = _uiState.value.intimacyType
        val next = if (current == type) IntimacyType.NONE else type
        // B4C-09: за «Не було» приховані інтимні деталі очищаються, а не залишаються в документі.
        _uiState.update {
            it.copy(
                intimacyType = next,
                selectedIntimacyTags = if (next == IntimacyType.NONE) emptySet() else it.selectedIntimacyTags
            )
        }
        triggerReactivePersistence(updateWidgets = false)
    }

    fun toggleIntimacyTag(tag: String) {
        if (_uiState.value.selectedDate.isAfter(LocalDate.now())) return
        val current = _uiState.value.selectedIntimacyTags
        val next = if (current.contains(tag)) current - tag else current + tag
        _uiState.update { it.copy(selectedIntimacyTags = next) }
        triggerReactivePersistence(updateWidgets = false)
    }

    // ========================================================
    // Реактивне збереження: Room (@Upsert) + Cloud (Sanitized)
    // ========================================================

    fun triggerReactivePersistence(updateWidgets: Boolean = false, debounceMs: Long = 500L) {
        val state = _uiState.value
        if (state.selectedDate.isAfter(LocalDate.now())) return

        // B4A-01: знімок робиться синхронно, до запуску корутини й до можливої зміни дати.
        val snapshot = state.toSaveSnapshot()
        val sequence = nextSaveSequence(snapshot.dateStr)

        persistenceJob?.cancel()
        persistenceJob = viewModelScope.launch {
            if (debounceMs > 0L) {
                delay(debounceMs)
            }
            persistInternal(snapshot, sequence, updateWidgets)
        }
    }

    /**
     * Застосовує до актуального документа лише ті поля, якими володіє DetailedLogScreen.
     * Усі інші поля (notes, sosSymptom, quickSymptoms, quickEventsTags, historyEntries,
     * stepsCount, sleepMinutes, weightKg тощо) зберігаються зі свіжого запису Room (B4A-02).
     */
    private fun applyScreenFields(base: DailyDocument, snapshot: SaveSnapshot): DailyDocument {
        // Інваріант: менструацію відкриває лише LIGHT/MEDIUM/HEAVY.
        val isPeriod = snapshot.bleedingIntensity.isPeriod
        val normalizedIntimacyTags: List<String> = if (snapshot.intimacyType == IntimacyType.NONE) {
            emptyList()
        } else {
            snapshot.selectedIntimacyTags.toList()
        }

        return base.copy(
            date = snapshot.dateStr,
            isPeriodDay = isPeriod,
            flowIntensity = if (snapshot.bleedingIntensity == BleedingIntensity.NONE) "" else snapshot.bleedingIntensity.name,
            cervicalMucus = snapshot.cervicalMucus?.name.orEmpty(),
            bbt = snapshot.bbt,
            isDisturbedTemp = snapshot.isDisturbedTemp,
            ovulationTestResult = snapshot.ovulationTest.symbol.ifBlank { null },
            symptoms = snapshot.selectedSymptoms.toList(),
            shiftFactors = snapshot.selectedShiftFactors.toList(),
            sexType = if (snapshot.intimacyType == IntimacyType.NONE) "" else snapshot.intimacyType.name,
            intimacyTags = normalizedIntimacyTags,
            updatedAt = System.currentTimeMillis()
        )
    }

    private suspend fun persistInternal(
        snapshot: SaveSnapshot,
        sequence: Long,
        updateWidgets: Boolean
    ) {
        saveMutex.withLock {
            // B4C-27: старіший запис не повинен перетерти свіжіший.
            // C5: порівняння строго в межах однієї дати — flush Дня A не відкидається
            // збереженням на Дні B.
            val lastSaved = lastSavedSequenceByDate[snapshot.dateStr] ?: 0L
            if (sequence < lastSaved) return@withLock

            _uiState.update { it.copy(isSaving = true) }
            try {
                withContext(ioDispatcher) {
                    // B4A-02: читаємо актуальний документ і оновлюємо лише поля екрана.
                    val freshFromDb = cycleDao.getDailyByDateSync(snapshot.dateStr)?.toDailyDocument()
                    val base = freshFromDb
                        ?: currentDailyDoc?.takeIf { it.date == snapshot.dateStr }
                        ?: DailyDocument(date = snapshot.dateStr)
                    val updatedDoc = applyScreenFields(base, snapshot)

                    // currentDailyDoc відображає лише ту дату, що зараз відкрита на екрані.
                    val openDate = _uiState.value.selectedDate.format(DateTimeFormatter.ISO_LOCAL_DATE)
                    if (openDate == snapshot.dateStr) {
                        currentDailyDoc = updatedDoc
                    }

                    // 1. Миттєвий запис у Room DB (SSOT)
                    cycleDao.upsertDaily(updatedDoc.toEntity())

                    // 1.1 Узгодження CycleEntity в Room (реактивний відкат під час скасування або створення під час позначки менструації)
                    val allDailies = cycleDao.getAllDailiesSync().map { it.toDailyDocument() }
                    com.bileneret.cycletracker.domain.CycleReconciler.reconcile(
                        cycleDao,
                        allDailies,
                        LocalDate.parse(snapshot.dateStr)
                    )

                    // 2. Надсилання в репозиторій (Zero-Knowledge: repository.saveDailyDocument відсікає приватні поля)
                    if (snapshot.pairId.isNotBlank()) {
                        repository.saveDailyDocument(snapshot.pairId, updatedDoc)
                    }

                    // 3. Локальне збереження завершено.
                }

                lastSavedSequenceByDate[snapshot.dateStr] = sequence
                _uiState.update { it.copy(isSavedIndicatorVisible = true) }

                // Плавне приховування індикатора збереження через 2 секунди
                saveIndicatorJob?.cancel()
                saveIndicatorJob = viewModelScope.launch {
                    delay(2000L)
                    _uiState.update { it.copy(isSavedIndicatorVisible = false) }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("DetailedLogViewModel", "persistInternal failed for ${snapshot.dateStr}", e)
            } finally {
                // B4A-09: індикатор «Запис...» не повинен залипати ні під час помилки, ні під час скасування.
                _uiState.update { it.copy(isSaving = false) }
            }
        }
    }

    /**
     * Негайно форсує збереження незавершеного буфера введення (дебаунсу),
     * скасовуючи очікування (під час закриття екрана, натискання «Назад» або зміни дати/фокусу).
     * Знімок дня робиться синхронно, тому виклик безпечний перед loadDate(newDate).
     */
    fun flushPendingSave() {
        val wasBbtActive = bbtDebounceJob?.isActive == true
        bbtDebounceJob?.cancel()
        val wasPersistActive = persistenceJob?.isActive == true
        persistenceJob?.cancel()
        if (!wasBbtActive && !wasPersistActive) return

        val state = _uiState.value
        if (state.selectedDate.isAfter(LocalDate.now())) return

        val snapshot = state.toSaveSnapshot()
        val sequence = nextSaveSequence(snapshot.dateStr)
        viewModelScope.launch(ioDispatcher) {
            persistInternal(snapshot, sequence, updateWidgets = true)
        }
    }

    fun flushPendingBbtSave() {
        flushPendingSave()
    }

    fun setBbtReminderEnabled(enabled: Boolean, context: android.content.Context? = null) {
        _uiState.update { it.copy(bbtReminderEnabled = enabled) }
        viewModelScope.launch {
            settingsManager?.setBbtReminderEnabled(enabled)
            context?.let { ctx ->
                if (enabled) {
                    com.bileneret.cycletracker.services.BbtReminderScheduler.scheduleNextReminder(ctx)
                } else {
                    com.bileneret.cycletracker.services.BbtReminderScheduler.cancelReminder(ctx)
                }
            }
        }
    }

    fun setBbtReminderMode(mode: String, context: android.content.Context? = null) {
        _uiState.update { it.copy(bbtReminderMode = mode) }
        viewModelScope.launch {
            settingsManager?.setBbtReminderMode(mode)
            context?.let { ctx ->
                if (_uiState.value.bbtReminderEnabled) {
                    com.bileneret.cycletracker.services.BbtReminderScheduler.scheduleNextReminder(ctx)
                }
            }
        }
    }

    fun setBbtReminderTime(time: String, context: android.content.Context? = null) {
        _uiState.update { it.copy(bbtReminderTime = time) }
        viewModelScope.launch {
            settingsManager?.setBbtReminderTime(time)
            context?.let { ctx ->
                if (_uiState.value.bbtReminderEnabled) {
                    com.bileneret.cycletracker.services.BbtReminderScheduler.scheduleNextReminder(ctx)
                }
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        val wasBbtActive = bbtDebounceJob?.isActive == true
        val wasPersistActive = persistenceJob?.isActive == true
        if (wasBbtActive || wasPersistActive) {
            bbtDebounceJob?.cancel()
            persistenceJob?.cancel()
            val state = _uiState.value
            if (!state.selectedDate.isAfter(LocalDate.now())) {
                val snapshot = state.toSaveSnapshot()
                val sequence = nextSaveSequence(snapshot.dateStr)
                appScope.launch(ioDispatcher) {
                    persistInternal(snapshot, sequence, updateWidgets = true)
                }
            }
        }
    }
}
