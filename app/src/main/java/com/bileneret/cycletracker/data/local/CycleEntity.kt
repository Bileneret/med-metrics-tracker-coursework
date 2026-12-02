package com.bileneret.cycletracker.data.local

import androidx.annotation.Keep
import androidx.room.Entity
import androidx.room.PrimaryKey
import java.util.UUID

/**
 * Локальна Room-сутність циклу (CycleEntity).
 * Зберігає інтервали менструального циклу: дату старту, дату завершення й тривалість.
 */
@Keep
@Entity(tableName = "cycles")
data class CycleEntity(
    @PrimaryKey
    val id: String = UUID.randomUUID().toString(),
    val startDate: String, // ISO формат "yyyy-MM-dd"
    /**
     * ВАЖЛИВО (семантика endDate — BUG-02):
     * Поле має подвійну семантику залежно від джерела даних:
     * 1. Під час імпорту з Flo ([com.bileneret.cycletracker.data.migration.FloDataParser]) тут зберігається дата завершення МЕНСТРУАЦІЇ (кровотечі).
     *    Саме це значення використовується в [com.bileneret.cycletracker.services.PhasePredictor.calculateMetrics] для розрахунку тривалості менструації.
     * 2. У нативних циклах застосунку поле може залишатися null для відкритого активного циклу або зберігати дату закриття циклу.
     * Під час модифікації розрахунку циклів і менструацій необхідно враховувати цю специфіку, щоб не зламати розрахунок тривалості періоду.
     */
    val endDate: String? = null, // ISO формат "yyyy-MM-dd"
    val cycleLength: Int? = null // Тривалість циклу в днях
)
