package com.bileneret.cycletracker.data

import androidx.annotation.Keep
import com.bileneret.cycletracker.domain.sanitizer.DailyWellbeingVector
import com.bileneret.cycletracker.domain.sanitizer.DiscomfortLevel
import com.bileneret.cycletracker.domain.sanitizer.EmotionalTone
import com.bileneret.cycletracker.domain.sanitizer.EnergyLevel
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.PropertyName
import kotlinx.serialization.Serializable

/**
 * Полегшений зріз мета-стану менструального циклу дівчини для безпечної синхронізації з партнером.
 * Передається в корінь документа пари pairs/{pairId}.
 *
 * Дотримується Zero-Knowledge Privacy: не містить персональних нотаток, інтимних записів,
 * температурних графіків або списку симптомів.
 */
@Keep
@Serializable
@IgnoreExtraProperties
data class PartnerCycleSummary(
    @get:PropertyName("cycleDayNumber")
    @set:PropertyName("cycleDayNumber")
    var cycleDayNumber: Int = 1,

    @get:PropertyName("currentPhase")
    @set:PropertyName("currentPhase")
    var currentPhase: String = "FOLLICULAR",

    @get:PropertyName("phaseSubtitle")
    @set:PropertyName("phaseSubtitle")
    var phaseSubtitle: String = "",

    @get:PropertyName("daysUntilPeriod")
    @set:PropertyName("daysUntilPeriod")
    var daysUntilPeriod: Long? = null,

    @get:PropertyName("cycleLengthDays")
    @set:PropertyName("cycleLengthDays")
    var cycleLengthDays: Int = 28,

    @get:PropertyName("periodDurationDays")
    @set:PropertyName("periodDurationDays")
    var periodDurationDays: Int = 5,

    @get:PropertyName("cycleProgress")
    @set:PropertyName("cycleProgress")
    var cycleProgress: Float = 0f,

    @get:PropertyName("isDelayed")
    @set:PropertyName("isDelayed")
    var isDelayed: Boolean = false,

    @get:PropertyName("isOvulationConfirmed")
    @set:PropertyName("isOvulationConfirmed")
    var isOvulationConfirmed: Boolean = false,

    @get:PropertyName("wellbeingVector")
    @set:PropertyName("wellbeingVector")
    var wellbeingVector: DailyWellbeingVector = DailyWellbeingVector.empty(),

    @get:PropertyName("delayDays")
    @set:PropertyName("delayDays")
    var delayDays: Int = 0,

    @get:PropertyName("updatedAt")
    @set:PropertyName("updatedAt")
    var updatedAt: Long = 0L,

    @get:PropertyName("cycleStartDate")
    @set:PropertyName("cycleStartDate")
    var cycleStartDate: String? = null,

    @get:PropertyName("predictedPeriodDates")
    @set:PropertyName("predictedPeriodDates")
    var predictedPeriodDates: List<String> = emptyList(),

    @get:PropertyName("ovulationDates")
    @set:PropertyName("ovulationDates")
    var ovulationDates: List<String> = emptyList(),

    @get:PropertyName("fertileDates")
    @set:PropertyName("fertileDates")
    var fertileDates: List<String> = emptyList()
) {
    // Вторинний конструктор для зворотної сумісності з викликами, що передають raw Map
    constructor(
        cycleDayNumber: Int = 1,
        currentPhase: String = "FOLLICULAR",
        phaseSubtitle: String = "",
        daysUntilPeriod: Long? = null,
        cycleLengthDays: Int = 28,
        periodDurationDays: Int = 5,
        cycleProgress: Float = 0f,
        isDelayed: Boolean = false,
        isOvulationConfirmed: Boolean = false,
        wellbeingVector: Map<String, Any?>?,
        delayDays: Int = 0,
        updatedAt: Long = 0L,
        cycleStartDate: String? = null,
        predictedPeriodDates: List<String> = emptyList(),
        ovulationDates: List<String> = emptyList(),
        fertileDates: List<String> = emptyList()
    ) : this(
        cycleDayNumber = cycleDayNumber,
        currentPhase = currentPhase,
        phaseSubtitle = phaseSubtitle,
        daysUntilPeriod = daysUntilPeriod,
        cycleLengthDays = cycleLengthDays,
        periodDurationDays = periodDurationDays,
        cycleProgress = cycleProgress,
        isDelayed = isDelayed,
        isOvulationConfirmed = isOvulationConfirmed,
        wellbeingVector = DailyWellbeingVector.fromMap(wellbeingVector),
        delayDays = delayDays,
        updatedAt = updatedAt,
        cycleStartDate = cycleStartDate,
        predictedPeriodDates = predictedPeriodDates,
        ovulationDates = ovulationDates,
        fertileDates = fertileDates
    )

    fun toMap(): Map<String, Any?> = mapOf(
        "cycleDayNumber" to cycleDayNumber,
        "currentPhase" to currentPhase,
        "phaseSubtitle" to phaseSubtitle,
        "daysUntilPeriod" to daysUntilPeriod,
        "cycleLengthDays" to cycleLengthDays,
        "periodDurationDays" to periodDurationDays,
        "cycleProgress" to cycleProgress.toDouble(),
        "isDelayed" to isDelayed,
        "isOvulationConfirmed" to isOvulationConfirmed,
        "wellbeingVector" to wellbeingVector.toMap(),
        "delayDays" to delayDays,
        "updatedAt" to updatedAt,
        "cycleStartDate" to cycleStartDate,
        "predictedPeriodDates" to predictedPeriodDates,
        "ovulationDates" to ovulationDates,
        "fertileDates" to fertileDates
    )

    fun hasSameContent(other: PartnerCycleSummary?): Boolean {
        if (other == null) return false
        return cycleDayNumber == other.cycleDayNumber &&
                currentPhase == other.currentPhase &&
                // MODEL-01: текст фази — головний рядок для партнера, його зміна теж значуща.
                phaseSubtitle == other.phaseSubtitle &&
                daysUntilPeriod == other.daysUntilPeriod &&
                cycleLengthDays == other.cycleLengthDays &&
                periodDurationDays == other.periodDurationDays &&
                kotlin.math.abs(cycleProgress - other.cycleProgress) < 0.001f &&
                isDelayed == other.isDelayed &&
                isOvulationConfirmed == other.isOvulationConfirmed &&
                wellbeingVector == other.wellbeingVector &&
                delayDays == other.delayDays &&
                cycleStartDate == other.cycleStartDate &&
                predictedPeriodDates == other.predictedPeriodDates &&
                ovulationDates == other.ovulationDates &&
                fertileDates == other.fertileDates
    }

    /**
     * Повертає зріз зведення, безпечний для публікації партнеру (MODEL-01/POLICY-01).
     *
     * @param policy політика приватності дівчини.
     * @param isMuted чи активний Emergency Mute за серверним часом.
     * @return `null`, якщо публікація заборонена повністю (режим тиші); інакше копію,
     * з якої за `!sharePhase` видалено фазу, день циклу, затримку й календарні дати.
     */
    fun sanitizedForPolicy(policy: SharingPolicy, isMuted: Boolean): PartnerCycleSummary? {
        if (isMuted) return null

        // SAN-01: навіть зріз самопочуття не повинен розкривати приховані категорії.
        val canSharePain = policy.sharePain || policy.shareSymptoms
        // A7: без згоди на жодну категорію самопочуття не можна публікувати
        // похідну ознаку «важкий день підряд» — вона розкриває приховані дані.
        val canShareAnyWellbeing = canSharePain || policy.shareEnergy || policy.shareMood
        val safeVector = wellbeingVector.copy(
            discomfort = if (canSharePain) wellbeingVector.discomfort else DiscomfortLevel.NONE,
            energy = if (policy.shareEnergy) wellbeingVector.energy else EnergyLevel.NORMAL,
            emotionalTone = if (policy.shareMood) wellbeingVector.emotionalTone else EmotionalTone.CALM,
            hasPhysicalDistress = canSharePain && wellbeingVector.hasPhysicalDistress,
            isConsecutiveDifficultDay = canShareAnyWellbeing && wellbeingVector.isConsecutiveDifficultDay
        )

        if (policy.sharePhase) {
            return if (safeVector == wellbeingVector) this else copy(wellbeingVector = safeVector)
        }
        return copy(
            cycleDayNumber = 0,
            currentPhase = HIDDEN_PHASE,
            phaseSubtitle = "",
            daysUntilPeriod = null,
            cycleProgress = 0f,
            isDelayed = false,
            isOvulationConfirmed = false,
            delayDays = 0,
            cycleStartDate = null,
            predictedPeriodDates = emptyList(),
            ovulationDates = emptyList(),
            fertileDates = emptyList(),
            wellbeingVector = safeVector
        )
    }

    companion object {
        /** Маркер прихованої фази: партнер бачить, що дані закриті політикою, а не «немає даних». */
        const val HIDDEN_PHASE = "HIDDEN"

        fun fromMap(map: Map<String, Any?>?): PartnerCycleSummary? {
            if (map == null) return null
            return try {
                val cycleDayNumber = (map["cycleDayNumber"] as? Number)?.toInt() ?: 1
                val currentPhase = (map["currentPhase"] as? String) ?: "FOLLICULAR"
                val phaseSubtitle = (map["phaseSubtitle"] as? String).orEmpty()
                val daysUntilPeriod = (map["daysUntilPeriod"] as? Number)?.toLong()
                val cycleLengthDays = (map["cycleLengthDays"] as? Number)?.toInt() ?: 28
                val periodDurationDays = (map["periodDurationDays"] as? Number)?.toInt() ?: 5
                val cycleProgress = (map["cycleProgress"] as? Number)?.toFloat() ?: 0f
                val isDelayed = (map["isDelayed"] as? Boolean) ?: false
                val isOvulationConfirmed = (map["isOvulationConfirmed"] as? Boolean) ?: false
                @Suppress("UNCHECKED_CAST")
                val rawVector = map["wellbeingVector"] as? Map<String, Any?>
                val delayDays = (map["delayDays"] as? Number)?.toInt() ?: 0
                val updatedAt = (map["updatedAt"] as? Number)?.toLong() ?: 0L
                val cycleStartDate = map["cycleStartDate"] as? String
                @Suppress("UNCHECKED_CAST")
                val predictedPeriodDates = (map["predictedPeriodDates"] as? List<*>)?.filterIsInstance<String>() ?: emptyList()
                @Suppress("UNCHECKED_CAST")
                val ovulationDates = (map["ovulationDates"] as? List<*>)?.filterIsInstance<String>() ?: emptyList()
                @Suppress("UNCHECKED_CAST")
                val fertileDates = (map["fertileDates"] as? List<*>)?.filterIsInstance<String>() ?: emptyList()

                PartnerCycleSummary(
                    cycleDayNumber = cycleDayNumber,
                    currentPhase = currentPhase,
                    phaseSubtitle = phaseSubtitle,
                    daysUntilPeriod = daysUntilPeriod,
                    cycleLengthDays = cycleLengthDays,
                    periodDurationDays = periodDurationDays,
                    cycleProgress = cycleProgress,
                    isDelayed = isDelayed,
                    isOvulationConfirmed = isOvulationConfirmed,
                    wellbeingVector = DailyWellbeingVector.fromMap(rawVector),
                    delayDays = delayDays,
                    updatedAt = updatedAt,
                    cycleStartDate = cycleStartDate,
                    predictedPeriodDates = predictedPeriodDates,
                    ovulationDates = ovulationDates,
                    fertileDates = fertileDates
                )
            } catch (_: Exception) {
                null
            }
        }
    }
}
