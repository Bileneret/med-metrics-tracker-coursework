package com.bileneret.cycletracker.domain.contraception

import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.temporal.ChronoUnit

/**
 * Клінічний двигун протоколу забутої таблетки за стандартами ВООЗ і CDC
 * (Selected Practice Recommendations for Contraceptive Use).
 */
class MissedPillEngine {

    companion object {

        /**
         * Оцінює запізнення приймання та повертає персоналізовану клінічну рекомендацію.
         *
         * @param regimen Схема приймання КОК (21+7, 28, 21, 24+4)
         * @param packStartDate Дата початку поточної упаковки
         * @param scheduledTime Запланований час щоденного приймання
         * @param checkDateTime Момент перевірки статусу / поточний час
         * @param lastTakenDateTime Дата й час останнього зафіксованого приймання
         */
        fun evaluateMissedPill(
            regimen: CocRegimen,
            packStartDate: LocalDate,
            scheduledTime: LocalTime,
            checkDateTime: LocalDateTime,
            lastTakenDateTime: LocalDateTime? = null,
            targetPillDate: LocalDate? = null,
            consecutiveMissedPills: Int = 1
        ): MissedPillRecommendation {
            // Якщо момент перевірки раніше за старт упаковки
            val packStartDateTime = packStartDate.atTime(scheduledTime)
            if (checkDateTime.isBefore(packStartDateTime)) {
                return MissedPillRecommendation(
                    severity = MissedPillSeverity.NONE,
                    delayHours = 0,
                    packWeek = 1,
                    takeActionDescription = "Час приймання першої таблетки ще не настав.",
                    barrierProtectionRequiredDays = 0
                )
            }

            // Визначаємо дату таблетки, яку треба оцінити
            val scheduledPillDate: LocalDate
            if (targetPillDate != null) {
                scheduledPillDate = targetPillDate
                if (scheduledPillDate.isBefore(packStartDate)) {
                    return MissedPillRecommendation(
                        severity = MissedPillSeverity.NONE,
                        delayHours = 0,
                        packWeek = 1,
                        takeActionDescription = "Час приймання першої таблетки ще не настав.",
                        barrierProtectionRequiredDays = 0
                    )
                }
                val pillScheduledDateTime = scheduledPillDate.atTime(scheduledTime)
                if (checkDateTime.isBefore(pillScheduledDateTime)) {
                    return MissedPillRecommendation(
                        severity = MissedPillSeverity.NONE,
                        delayHours = 0,
                        packWeek = 1,
                        takeActionDescription = "Час приймання таблетки ще не настав.",
                        barrierProtectionRequiredDays = 0
                    )
                }
            } else {
                val isBeforeTodayScheduled = checkDateTime.toLocalTime().isBefore(scheduledTime)
                if (isBeforeTodayScheduled) {
                    if (!checkDateTime.toLocalDate().isAfter(packStartDate)) {
                        return MissedPillRecommendation(
                            severity = MissedPillSeverity.NONE,
                            delayHours = 0,
                            packWeek = 1,
                            takeActionDescription = "Час приймання першої таблетки ще не настав.",
                            barrierProtectionRequiredDays = 0
                        )
                    }
                    val yesterday = checkDateTime.toLocalDate().minusDays(1)
                    if (lastTakenDateTime != null && lastTakenDateTime.toLocalDate() == yesterday) {
                        return MissedPillRecommendation(
                            severity = MissedPillSeverity.NONE,
                            delayHours = 0,
                            packWeek = 1,
                            takeActionDescription = "Час приймання таблетки ще не настав.",
                            barrierProtectionRequiredDays = 0
                        )
                    }
                    scheduledPillDate = yesterday
                } else {
                    scheduledPillDate = checkDateTime.toLocalDate()
                }
            }

            // Запланований час приймання цієї таблетки
            val scheduledDateTime = scheduledPillDate.atTime(scheduledTime)

            // B2-09: доза вважається прийнятою, якщо фактичне приймання потрапило у вікно цієї дози.
            // Враховується не лише календарна дата (завчасне приймання того самого дня),
            // а й нічне приймання після опівночі із запізненням менше 12 годин — інакше таблетка,
            // прийнята о 01:00, «губилася» і попередній день назавжди лишався MISSED.
            if (isDoseCovered(scheduledDateTime, lastTakenDateTime)) {
                return MissedPillRecommendation(
                    severity = MissedPillSeverity.NONE,
                    delayHours = 0,
                    packWeek = 1,
                    takeActionDescription = "Таблетку вже прийнято вчасно.",
                    barrierProtectionRequiredDays = 0
                )
            }

            // Розрахунок точного часу запізнення в годинах від запланованого приймання
            val delayHours = Duration.between(scheduledDateTime, checkDateTime).toHours().coerceAtLeast(0)

            // Обчислюємо день у поточній упаковці (1..totalPills)
            val daysBetween = ChronoUnit.DAYS.between(packStartDate, scheduledPillDate)
            val cycleLength = if (regimen.hasBreakDays) regimen.totalPills + 7 else regimen.totalPills
            val rawDayInCycle = (daysBetween % cycleLength).toInt() + 1
            val dayInPack = if (rawDayInCycle <= regimen.totalPills) rawDayInCycle else regimen.totalPills

            // Перевіряємо, чи пропущена таблетка є пустушкою (плацебо / перерва)
            val isBreakDay = regimen.hasBreakDays && rawDayInCycle > regimen.activePills
            val isPlacebo = dayInPack > regimen.activePills || isBreakDay

            if (isPlacebo) {
                val desc = if (isBreakDay) {
                    "Триває 7-денна перерва в прийманні таблеток. Контрацептивний захист збережено, таблетки приймати не потрібно. Почни нову упаковку на 8-й день після закінчення попередньої."
                } else {
                    "Пропущено таблетку-пустушку (плацебо). Контрацептивний захист не порушено, викинь забуту пустушку й продовжуй приймання за графіком."
                }
                return MissedPillRecommendation(
                    severity = MissedPillSeverity.NONE,
                    delayHours = delayHours,
                    packWeek = 4,
                    takeActionDescription = desc,
                    barrierProtectionRequiredDays = 0,
                    skipPlaceboAndStartNewPack = false,
                    emergencyContraceptionAdvised = false
                )
            }

            // Визначення тижня упаковки за фактичною схемою приймання (B2-27):
            // 24/4 — дні 15..24 належать до фінального активного тижня,
            // 28/0 — дні 22..28 належать до 4-го (фінального) тижня безперервної упаковки.
            val packWeek = packWeekFor(regimen, dayInPack)

            // B2-29: пропущено початок нової упаковки. Якщо з дати старту упаковки минув один або більше
            // повний цикл упаковки, а в новій упаковці не було жодного приймання — це критичний пропуск
            // першого тижня з втратою захисту та показанням до екстреної контрацепції.
            // Для безперервних схем (28/0) поняття «перерва між упаковками» немає — перевірка не потрібна.
            val hasPackGap = regimen.placeboPills > 0 || regimen.hasBreakDays
            val packIndex = daysBetween / cycleLength
            if (hasPackGap && packIndex >= 1) {
                val newPackStart = packStartDate.plusDays(packIndex * cycleLength)
                val hasTakenInNewPack = lastTakenDateTime != null &&
                    !lastTakenDateTime.toLocalDate().isBefore(newPackStart)
                if (!hasTakenInNewPack && delayHours >= 12) {
                    return MissedPillRecommendation(
                        severity = MissedPillSeverity.CRITICAL_MISSED,
                        delayHours = delayHours,
                        packWeek = 1,
                        takeActionDescription = "Пропущено початок нової упаковки (тиждень 1). Прийми першу таблетку нової упаковки зараз. Обов'язково використовуй бар'єрну контрацепцію 7 днів. Якщо протягом попередніх 5 днів був статевий акт, рекомендовано екстрену контрацепцію.",
                        barrierProtectionRequiredDays = 7,
                        skipPlaceboAndStartNewPack = false,
                        emergencyContraceptionAdvised = true
                    )
                }
            }

            // Запізнення менше 12 годин: м'яка затримка, захист збережено
            if (delayHours < 12) {
                return MissedPillRecommendation(
                    severity = MissedPillSeverity.MILD_DELAY,
                    delayHours = delayHours,
                    packWeek = packWeek,
                    takeActionDescription = "Прийми таблетку зараз, додатковий захист не потрібен.",
                    barrierProtectionRequiredDays = 0,
                    skipPlaceboAndStartNewPack = false,
                    emergencyContraceptionAdvised = false
                )
            }

            // Фінальний тиждень упаковки: для схем із плацебо/перервою треба одразу починати нову упаковку,
            // для безперервної 28/0 жодного «пропуску плацебо» немає
            val skipPlacebo = regimen.placeboPills > 0 || regimen.hasBreakDays
            val finalWeekInstruction = if (skipPlacebo) {
                "Допий активні таблетки до кінця упаковки й одразу почни нову упаковку без перерви/плацебо."
            } else {
                "Допий активні таблетки до кінця упаковки й одразу продовжуй наступну упаковку без перерви."
            }

            // Запізнення 12 годин і більше: критичний пропуск за клінічним протоколом ВООЗ/CDC
            // COC-02: Якщо пропущено 2 і більше активних таблеток підряд — на будь-якому тижні потрібно 7 днів бар'єру!
            if (consecutiveMissedPills >= 2) {
                return when (packWeek) {
                    1 -> MissedPillRecommendation(
                        severity = MissedPillSeverity.CRITICAL_MISSED,
                        delayHours = delayHours,
                        packWeek = 1,
                        takeActionDescription = "Пропущено 2 і більше таблеток підряд (тиждень 1). Прийми останню забуту таблетку зараз, попередні залиш в упаковці. Обов'язково використовуй бар'єрну контрацепцію протягом 7 днів. Якщо протягом попередніх 5 днів був статевий акт, рекомендовано екстрену контрацепцію.",
                        barrierProtectionRequiredDays = 7,
                        skipPlaceboAndStartNewPack = false,
                        emergencyContraceptionAdvised = true
                    )
                    2 -> MissedPillRecommendation(
                        severity = MissedPillSeverity.CRITICAL_MISSED,
                        delayHours = delayHours,
                        packWeek = 2,
                        takeActionDescription = "Пропущено 2 і більше таблеток підряд (тиждень 2). Прийми останню забуту таблетку зараз, попередні залиш в упаковці. Обов'язково використовуй бар'єрну контрацепцію протягом 7 днів.",
                        barrierProtectionRequiredDays = 7,
                        skipPlaceboAndStartNewPack = false,
                        emergencyContraceptionAdvised = false
                    )
                    else -> MissedPillRecommendation(
                        severity = MissedPillSeverity.CRITICAL_MISSED,
                        delayHours = delayHours,
                        packWeek = packWeek,
                        takeActionDescription = "Пропущено 2 і більше таблеток підряд (тиждень $packWeek). $finalWeekInstruction Обов'язково використовуй бар'єрну контрацепцію 7 днів.",
                        barrierProtectionRequiredDays = 7,
                        skipPlaceboAndStartNewPack = skipPlacebo,
                        emergencyContraceptionAdvised = false
                    )
                }
            }

            return when (packWeek) {
                1 -> MissedPillRecommendation(
                    severity = MissedPillSeverity.CRITICAL_MISSED,
                    delayHours = delayHours,
                    packWeek = 1,
                    takeActionDescription = "Критичний пропуск (тиждень 1). Прийми забуту дозу негайно (навіть якщо доведеться випити 2 таблетки одночасно) і використовуй бар'єрну контрацепцію 7 днів. Якщо протягом попередніх 5 днів був статевий акт, рекомендовано екстрену контрацепцію.",
                    barrierProtectionRequiredDays = 7,
                    skipPlaceboAndStartNewPack = false,
                    emergencyContraceptionAdvised = true
                )
                2 -> MissedPillRecommendation(
                    severity = MissedPillSeverity.CRITICAL_MISSED,
                    delayHours = delayHours,
                    packWeek = 2,
                    takeActionDescription = "Пропуск понад 12 годин (тиждень 2). Прийми дозу зараз. Захист не потрібен, якщо попередні 7 днів таблетки приймалися вчасно.",
                    barrierProtectionRequiredDays = 0,
                    skipPlaceboAndStartNewPack = false,
                    emergencyContraceptionAdvised = false
                )
                else -> MissedPillRecommendation(
                    severity = MissedPillSeverity.CRITICAL_MISSED,
                    delayHours = delayHours,
                    packWeek = packWeek,
                    takeActionDescription = "Критичний пропуск (тиждень $packWeek). $finalWeekInstruction",
                    barrierProtectionRequiredDays = 0,
                    skipPlaceboAndStartNewPack = skipPlacebo,
                    emergencyContraceptionAdvised = false
                )
            }
        }

        /**
         * Вікно приймання дози: приймання того самого календарного дня (включно із завчасним)
         * або нічне приймання після опівночі із запізненням менше 12 годин.
         */
        private fun isDoseCovered(
            scheduledDateTime: LocalDateTime,
            lastTakenDateTime: LocalDateTime?
        ): Boolean {
            if (lastTakenDateTime == null) return false
            // B2: рахуємо в хвилинах, а не в годинах — усікання Duration.toHours() до нуля
            // помилково закривало дозу прийманням за 15 хвилин ДО її запланованого часу.
            val minutesLate = Duration.between(scheduledDateTime, lastTakenDateTime).toMinutes()
            val sameCalendarDay = lastTakenDateTime.toLocalDate() == scheduledDateTime.toLocalDate()
            return if (sameCalendarDay) {
                // Завчасне приймання та запізнення строго менше 12 годин (14 год — уже пропуск).
                minutesLate < 12 * 60L
            } else {
                // Учорашнє приймання до опівночі НЕ покриває завтрашню таблетку о 00:30:
                // від'ємні значення (приймання раніше запланованого) заборонені.
                minutesLate in 0L until (12 * 60L)
            }
        }

        /**
         * Тиждень упаковки за фактичною схемою приймання (B2-27).
         * Для 24/4 дні 15..24 — фінальний активний тиждень, для 28/0 дні 22..28 — 4-й тиждень.
         */
        private fun packWeekFor(regimen: CocRegimen, dayInPack: Int): Int = when (regimen) {
            CocRegimen.SCHEME_24_4 -> when {
                dayInPack <= 7 -> 1
                dayInPack <= 14 -> 2
                else -> 3
            }
            CocRegimen.SCHEME_28_0 -> when {
                dayInPack <= 7 -> 1
                dayInPack <= 14 -> 2
                dayInPack <= 21 -> 3
                else -> 4
            }
            else -> when {
                dayInPack <= 7 -> 1
                dayInPack <= 14 -> 2
                else -> 3
            }
        }

        fun evaluateMissedPillForPill(
            pill: BlisterPill,
            regimen: CocRegimen,
            packStartDate: LocalDate,
            scheduledTime: LocalTime,
            checkDateTime: LocalDateTime = LocalDateTime.now(),
            lastTakenDateTime: LocalDateTime? = null,
            consecutiveMissedPills: Int = 1
        ): MissedPillRecommendation = evaluateMissedPill(
            regimen = regimen,
            packStartDate = packStartDate,
            scheduledTime = scheduledTime,
            checkDateTime = checkDateTime,
            lastTakenDateTime = lastTakenDateTime,
            targetPillDate = pill.cycleDayDate,
            consecutiveMissedPills = consecutiveMissedPills
        )
    }

    fun evaluateMissedPill(
        regimen: CocRegimen,
        packStartDate: LocalDate,
        scheduledTime: LocalTime,
        checkDateTime: LocalDateTime,
        lastTakenDateTime: LocalDateTime? = null,
        targetPillDate: LocalDate? = null,
        consecutiveMissedPills: Int = 1
    ): MissedPillRecommendation = Companion.evaluateMissedPill(
        regimen, packStartDate, scheduledTime, checkDateTime, lastTakenDateTime, targetPillDate, consecutiveMissedPills
    )

    fun evaluateMissedPillForPill(
        pill: BlisterPill,
        regimen: CocRegimen,
        packStartDate: LocalDate,
        scheduledTime: LocalTime,
        checkDateTime: LocalDateTime = LocalDateTime.now(),
        lastTakenDateTime: LocalDateTime? = null,
        consecutiveMissedPills: Int = 1
    ): MissedPillRecommendation = Companion.evaluateMissedPillForPill(
        pill, regimen, packStartDate, scheduledTime, checkDateTime, lastTakenDateTime, consecutiveMissedPills
    )
}
