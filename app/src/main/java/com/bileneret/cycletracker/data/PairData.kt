package com.bileneret.cycletracker.data

import androidx.annotation.Keep
import com.bileneret.cycletracker.domain.empathy.ActiveNeedBeacon
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.PropertyName

/**
 * Модель документа спільної пари в Cloud Firestore (шлях: `pairs/{pairId}`).
 * Служить каналом оперативної міжкористувацької синхронізації SOS-маяків турботи
 * і стану зв'язки партнерів.
 */
@Keep
@IgnoreExtraProperties
data class PairData(
    @get:PropertyName("pairId")
    @set:PropertyName("pairId")
    var pairId: String = "",

    @get:PropertyName("girlUid")
    @set:PropertyName("girlUid")
    var girlUid: String? = null,

    @get:PropertyName("guyUid")
    @set:PropertyName("guyUid")
    var guyUid: String? = null,

    @get:PropertyName("activeBeacon")
    @set:PropertyName("activeBeacon")
    var activeBeaconMap: Map<String, Any?>? = null,

    @get:PropertyName("cycleSummary")
    @set:PropertyName("cycleSummary")
    var cycleSummaryMap: Map<String, Any?>? = null,

    @get:PropertyName("updatedAt")
    @set:PropertyName("updatedAt")
    var updatedAt: Long = 0L,

    var activeBeacon: ActiveNeedBeacon? = null,
    var cycleSummary: PartnerCycleSummary? = null
) {
    val effectiveCycleSummary: PartnerCycleSummary?
        get() = cycleSummary ?: cycleSummaryMap?.let { PartnerCycleSummary.fromMap(it) }

    /**
     * Інкапсульований геттер активного SOS-маяка.
     * Зобов'язаний повертати null, якщо маяк відсутній, якщо isResolved == true
     * або якщо з моменту createdAtEpochMs минуло понад 12 годин (EXPIRATION_DURATION_MS).
     * Застарілий геттер використовує локальний годинник — див. [getEffectiveBeacon] для серверного часу.
     */
    val effectiveBeacon: ActiveNeedBeacon?
        get() = getEffectiveBeacon(System.currentTimeMillis())

    /**
     * Версія [effectiveBeacon] з явним серверним часом (MODEL-02 / B5-P2-20).
     * Додатково відхиляє маяк:
     * - «з майбутнього» (createdAtEpochMs > now + допустимий clock skew) — ознака підміни/зсуву годинника;
     * - без творця (createdByUid порожній) — такий маяк не може належати учаснику пари.
     *
     * @param currentServerTimeMs актуальний серверний час із ServerTimeProvider.
     */
    fun getEffectiveBeacon(currentServerTimeMs: Long): ActiveNeedBeacon? {
        if (activeBeacon?.isResolved == true) return null
        if (activeBeaconMap?.get("isResolved") == true) return null
        val beacon = activeBeacon ?: activeBeaconMap?.let { ActiveNeedBeacon.fromMap(it) } ?: return null
        if (beacon.isResolved) return null
        if (beacon.createdByUid.isBlank()) return null
        if (beacon.createdAtEpochMs > currentServerTimeMs + SharingPolicy.CLOCK_SKEW_TOLERANCE_MS) return null
        if (beacon.isExpired(currentTimeMs = currentServerTimeMs)) return null
        return beacon
    }

    val hasActiveUnresolvedBeacon: Boolean
        get() = effectiveBeacon != null

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (javaClass != other?.javaClass) return false
        other as PairData
        return pairId == other.pairId &&
                girlUid == other.girlUid &&
                guyUid == other.guyUid &&
                activeBeaconMap == other.activeBeaconMap &&
                cycleSummaryMap == other.cycleSummaryMap &&
                activeBeacon == other.activeBeacon &&
                cycleSummary == other.cycleSummary
    }

    override fun hashCode(): Int {
        var result = pairId.hashCode()
        result = 31 * result + (girlUid?.hashCode() ?: 0)
        result = 31 * result + (guyUid?.hashCode() ?: 0)
        result = 31 * result + (activeBeaconMap?.hashCode() ?: 0)
        result = 31 * result + (cycleSummaryMap?.hashCode() ?: 0)
        result = 31 * result + (activeBeacon?.hashCode() ?: 0)
        result = 31 * result + (cycleSummary?.hashCode() ?: 0)
        return result
    }
}
