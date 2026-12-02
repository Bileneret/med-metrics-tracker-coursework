package com.bileneret.cycletracker.data.local

import androidx.annotation.Keep
import androidx.room.Entity
import androidx.room.PrimaryKey
import com.bileneret.cycletracker.data.DailyDocument
import com.bileneret.cycletracker.data.DayHistoryEntry
import com.bileneret.cycletracker.domain.sanitizer.SanitizableDailyRecord

/**
 * Локальна Room-сутність для документа дня.
 * Primary Key: date (ISO формат "yyyy-MM-dd").
 */
@Keep
@Entity(tableName = "daily_documents")
data class DailyDocumentEntity(
    @PrimaryKey
    val date: String = "",
    val isPeriodDay: Boolean = false,
    val flowIntensity: String = "",
    val cervicalMucus: String = "",
    val bbt: Double? = null,
    val isDisturbedTemp: Boolean = false,
    val ovulationTestResult: String? = null,
    val stepsCount: Long? = null,
    val sleepMinutes: Long? = null,
    override val symptoms: List<String> = emptyList(),
    val shiftFactors: List<String> = emptyList(),
    override val moodLevel: Int = -1,
    override val moods: List<String> = emptyList(),
    val weightKg: Double? = null,
    override val energyLevel: String = "",
    val sosSymptom: String = "",
    override val quickSymptoms: List<String> = emptyList(),
    val sexType: String = "",
    val intimacyTags: List<String> = emptyList(),
    val quickEventsTags: List<String> = emptyList(),
    val totalWater: Int = 0,
    val totalCoffee: Int = 0,
    val totalPills: Int = 0,
    val pillsSummary: List<String> = emptyList(),
    val notes: String = "",
    val lastWaterTime: String = "",
    val lastCoffeeTime: String = "",
    val lastPillTime: String = "",
    val lastPillName: String = "",
    val historyEntries: List<DayHistoryEntry> = emptyList(),
    val updatedAt: Long = System.currentTimeMillis()
) : SanitizableDailyRecord

fun DailyDocumentEntity.toDailyDocument(): DailyDocument = DailyDocument(
    date = date,
    isPeriodDay = isPeriodDay,
    flowIntensity = flowIntensity,
    cervicalMucus = cervicalMucus,
    bbt = bbt,
    isDisturbedTemp = isDisturbedTemp,
    ovulationTestResult = ovulationTestResult,
    stepsCount = stepsCount,
    sleepMinutes = sleepMinutes,
    symptoms = symptoms,
    shiftFactors = shiftFactors,
    moodLevel = moodLevel,
    moods = moods,
    weightKg = weightKg,
    energyLevel = energyLevel,
    sosSymptom = sosSymptom,
    quickSymptoms = quickSymptoms,
    sexType = sexType,
    intimacyTags = intimacyTags,
    quickEventsTags = quickEventsTags,
    totalWater = totalWater,
    totalCoffee = totalCoffee,
    totalPills = totalPills,
    pillsSummary = pillsSummary,
    notes = notes,
    lastWaterTime = lastWaterTime,
    lastCoffeeTime = lastCoffeeTime,
    lastPillTime = lastPillTime,
    lastPillName = lastPillName,
    historyEntries = historyEntries,
    updatedAt = updatedAt
)

fun DailyDocument.toEntity(): DailyDocumentEntity = DailyDocumentEntity(
    date = date,
    isPeriodDay = isPeriodDay,
    flowIntensity = flowIntensity,
    cervicalMucus = cervicalMucus,
    bbt = bbt,
    isDisturbedTemp = isDisturbedTemp,
    ovulationTestResult = ovulationTestResult,
    stepsCount = stepsCount,
    sleepMinutes = sleepMinutes,
    symptoms = symptoms,
    shiftFactors = shiftFactors,
    moodLevel = moodLevel,
    moods = moods,
    weightKg = weightKg,
    energyLevel = energyLevel,
    sosSymptom = sosSymptom,
    quickSymptoms = quickSymptoms,
    sexType = sexType,
    intimacyTags = intimacyTags,
    quickEventsTags = quickEventsTags,
    totalWater = totalWater,
    totalCoffee = totalCoffee,
    totalPills = totalPills,
    pillsSummary = pillsSummary,
    notes = notes,
    lastWaterTime = lastWaterTime,
    lastCoffeeTime = lastCoffeeTime,
    lastPillTime = lastPillTime,
    lastPillName = lastPillName,
    historyEntries = historyEntries,
    updatedAt = updatedAt
)
