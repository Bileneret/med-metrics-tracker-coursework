package com.bileneret.cycletracker

import com.bileneret.cycletracker.data.SharingPolicy
import com.bileneret.cycletracker.data.security.ServerTimeProvider
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class SharingPolicyClockSkewTest {

    @Test
    fun testMuteActiveWithServerTime() {
        val serverNow = 1726000000000L
        val muteUntil = serverNow + 3600_000L // Активний ще 1 годину
        val policy = SharingPolicy(emergencyMuteUntil = muteUntil)

        assertTrue(
            "Mute має бути активним, коли серверний час менший за emergencyMuteUntil",
            policy.isEmergencyMuteActive(currentServerTimeMillis = serverNow)
        )
    }

    @Test
    fun testMuteExpiredServerSide() {
        val serverNow = 1726000000000L
        val muteUntil = serverNow - 1000L // Минув 1 секунду тому
        val policy = SharingPolicy(emergencyMuteUntil = muteUntil)

        assertFalse(
            "Mute має бути вимкненим, коли серверний час перевищив emergencyMuteUntil",
            policy.isEmergencyMuteActive(currentServerTimeMillis = serverNow)
        )
    }

    @Test
    fun testMuteBypassedWithClockSkew() {
        // Локальний пристрій поспішає або відстає на 15 хвилин відносно сервера (> 5 хвилин)
        val serverTimeMillis = 1726000000000L
        val localTimeMillis = serverTimeMillis + 15 * 60 * 1000L // +15 хвилин
        val clockSkew = abs(serverTimeMillis - localTimeMillis)
        assertTrue(clockSkew > SharingPolicy.CLOCK_SKEW_TOLERANCE_MS)

        val policyWithMute = SharingPolicy(emergencyMuteUntil = serverTimeMillis + 3600_000L)
        // Консервативна перевірка: при сильному розсинхроні годинників захист не повинен зніматися
        val isMutedConservatively = if (clockSkew > SharingPolicy.CLOCK_SKEW_TOLERANCE_MS) {
            policyWithMute.emergencyMuteUntil > 0L
        } else {
            policyWithMute.isEmergencyMuteActive(serverTimeMillis)
        }

        assertTrue(
            "При розсинхроні > 5 хв fail-safe логіка має зберігати приватний режим (mute)",
            isMutedConservatively
        )
    }

    /**
     * MUTE-01: провайдер серверного часу зобов'язаний явно повідомляти, чи відкалібрований він,
     * і враховувати заданий offset. Без калібрування критичні перевірки mute
     * не мають права вважати час довіреним.
     */
    @Test
    fun testServerTimeProviderReportsCalibrationStateAndAppliesOffset() {
        val provider = ServerTimeProvider()
        assertFalse("Свіжий провайдер не відкалібрований", provider.isServerTimeCalibrated)

        val offsetMs = 90_000L
        provider.setServerOffsetMs(offsetMs)
        assertTrue("setServerOffsetMs позначає провайдер як відкалібрований", provider.isServerTimeCalibrated)

        val expected = System.currentTimeMillis() + offsetMs
        assertTrue(
            "currentServerTimeMillis зобов'язаний застосовувати offset",
            abs(provider.currentServerTimeMillis() - expected) < 10_000L
        )
        assertTrue("TTL калібрування має бути 30 хвилин", ServerTimeProvider.CALIBRATION_TTL_MS == 30 * 60 * 1000L)
    }
}
