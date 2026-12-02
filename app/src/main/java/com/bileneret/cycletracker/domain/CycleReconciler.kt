package com.bileneret.cycletracker.domain

import com.bileneret.cycletracker.data.DailyDocument
import com.bileneret.cycletracker.data.local.CycleDao
import com.bileneret.cycletracker.data.local.CycleEntity
import com.bileneret.cycletracker.services.PhasePredictor
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import kotlin.math.abs

/**
 * Доменний сервіс узгодження (Reconciliation) менструальних циклів.
 * Гарантує безперервну двосторонню реактивність:
 * - Під час додавання менструації автоматично створюється/коригується CycleEntity у Room.
 * - Під час скасування менструації фантомний CycleEntity негайно видаляється,
 *   а попередній цикл коректно відновлюється як активний.
 * - Усуває фантомні затримки й залипання статусів під час редагування логів.
 */
object CycleReconciler {

    const val MAX_MENSTRUAL_GAP_DAYS = PhasePredictor.MAX_MENSTRUAL_GAP_DAYS
    const val MIN_CYCLE_LENGTH_DAYS = PhasePredictor.MIN_CYCLE_LENGTH_DAYS

    private val dateFormatter = DateTimeFormatter.ISO_LOCAL_DATE
    private val predictor = PhasePredictor()

    /**
     * Серіалізує реконсиляцію (B2-10): патерн read -> delete -> upsert над Room
     * не повинен виконуватися паралельно з кількох колекторів/шляхів збереження.
     * Без м'ютекса два паралельні виклики могли видалити щойно створений цикл
     * або вставити дублікати.
     */
    private val reconcileMutex = Mutex()

    /**
     * Узгоджує сутності CycleEntity у Room з актуальним списком DailyDocument.
     * Повертає актуальний очищений список CycleEntity.
     */
    suspend fun reconcile(
        cycleDao: CycleDao?,
        allDocs: List<DailyDocument>,
        targetDate: LocalDate? = null
    ): List<CycleEntity> = reconcileMutex.withLock {
        val existingCycles = cycleDao?.getAllCyclesSync().orEmpty().sortedBy { it.startDate }
        val updatedCycles = reconcileInternal(existingCycles, allDocs, targetDate)

        if (cycleDao != null) {
            val updatedIds = updatedCycles.map { it.id }.toSet()
            val toDelete = existingCycles.filter { it.id !in updatedIds }
            for (del in toDelete) {
                cycleDao.deleteCycleById(del.id)
            }
            cycleDao.upsertCycles(updatedCycles)
        }

        updatedCycles
    }

    /**
     * Чиста синхронна функція узгодження (підходить для in-memory тестів і фонового перерахунку).
     */
    fun reconcileInternal(
        existingCycles: List<CycleEntity>,
        allDocs: List<DailyDocument>,
        targetDate: LocalDate? = null
    ): List<CycleEntity> {
        val periodStarts = predictor.extractPeriodStartDates(allDocs).sorted()
        val docsByDate = allDocs.associateBy { it.date }

        // 1. Фільтруємо наявні цикли: відкидаємо ті, у яких дата старту залогована як «немає менструації»
        val validExistingCycles = existingCycles.filter { cycle ->
            val start = runCatching { LocalDate.parse(cycle.startDate) }.getOrNull()
            if (start == null) return@filter false

            val docAtStart = docsByDate[cycle.startDate]
            if (docAtStart != null) {
                // B4: єдиний клінічний предикат — isPeriodDay=true з flowIntensity="SPOTTING"
                // не повинен утримувати цикл (мазня не є менструацією).
                if (!predictor.isPeriodDayEntry(docAtStart)) {
                    val prevDoc = docsByDate[start.minusDays(1).format(dateFormatter)]
                    val nextDoc = docsByDate[start.plusDays(1).format(dateFormatter)]
                    val hasAdjacentBleeding = (prevDoc != null && predictor.isPeriodDayEntry(prevDoc)) ||
                            (nextDoc != null && predictor.isPeriodDayEntry(nextDoc))
                    return@filter hasAdjacentBleeding
                }
            }
            true
        }.toMutableList()

        // 1.1 Дедуплікуємо наявні цикли: якщо різниця між стартами < MIN_CYCLE_LENGTH_DAYS,
        // вони належать одному переривчастому менструальному епізоду (Split Bleeding)
        val deduplicatedCycles = mutableListOf<CycleEntity>()
        for (cycle in validExistingCycles.sortedBy { it.startDate }) {
            val start = runCatching { LocalDate.parse(cycle.startDate) }.getOrNull() ?: continue
            val lastAccepted = deduplicatedCycles.lastOrNull()
            val lastStart = lastAccepted?.let { runCatching { LocalDate.parse(it.startDate) }.getOrNull() }
            if (lastStart == null || ChronoUnit.DAYS.between(lastStart, start) >= MIN_CYCLE_LENGTH_DAYS) {
                deduplicatedCycles.add(cycle)
            }
        }

        // 2. Додаємо цикли для виявлених стартів менструацій із DailyDocument
        for (pStart in periodStarts) {
            val pStartStr = pStart.format(dateFormatter)
            val alreadyCovered = deduplicatedCycles.any { cycle ->
                val cStart = runCatching { LocalDate.parse(cycle.startDate) }.getOrNull()
                cStart != null && abs(ChronoUnit.DAYS.between(cStart, pStart)) < MIN_CYCLE_LENGTH_DAYS
            }
            if (!alreadyCovered) {
                deduplicatedCycles.add(
                    CycleEntity(
                        // Детермінований id: повторне узгодження тієї самої дати не створює
                        // новий цикл з новою ідентичністю (B2-10/B2-13), id стабільний для UI і sync
                        id = "cycle_$pStartStr",
                        startDate = pStartStr,
                        endDate = null,
                        cycleLength = null
                    )
                )
            }
        }

        // 3. Сортуємо хронологічно й коригуємо межі (endDate, cycleLength)
        val sortedCycles = deduplicatedCycles.sortedBy { it.startDate }
        val result = mutableListOf<CycleEntity>()

        for (i in sortedCycles.indices) {
            val current = sortedCycles[i]
            val currentStart = runCatching { LocalDate.parse(current.startDate) }.getOrNull()

            if (i < sortedCycles.size - 1) {
                val next = sortedCycles[i + 1]
                val nextStart = runCatching { LocalDate.parse(next.startDate) }.getOrNull()
                if (currentStart != null && nextStart != null && nextStart.isAfter(currentStart)) {
                    val expectedEndDate = nextStart.minusDays(1).format(dateFormatter)
                    val expectedLength = ChronoUnit.DAYS.between(currentStart, nextStart).toInt()
                    result.add(current.copy(endDate = expectedEndDate, cycleLength = expectedLength))
                } else {
                    result.add(current)
                }
            } else {
                // Найновіший (активний) цикл завжди відкритий
                result.add(current.copy(endDate = null, cycleLength = null))
            }
        }

        return result
    }
}
