package com.bileneret.cycletracker.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

/**
 * Sprint 2: Модульне тестування діапазону календаря для екрана хлопця:
 * [now, now + 1 місяць], блокування дат у минулому та за межами наступного місяця.
 */
class MonthlyCalendarViewTest {

    private val today = LocalDate.of(2026, 9, 22)

    @Test
    fun testCalendarRange_todayIsAllowedForPartner() {
        val allowed = MonthlyCalendarHelper.isDateAllowedForPartner(date = today, today = today)
        assertTrue("Сьогоднішня дата має бути доступною для вибору хлопцем", allowed)
    }

    @Test
    fun testCalendarRange_futureWithinOneMonthIsAllowed() {
        val datePlus10Days = today.plusDays(10)
        val datePlus1Month = today.plusMonths(1)

        assertTrue(
            "Дата через 10 днів має бути доступною",
            MonthlyCalendarHelper.isDateAllowedForPartner(date = datePlus10Days, today = today)
        )
        assertTrue(
            "Гранична дата через 1 місяць має бути доступною",
            MonthlyCalendarHelper.isDateAllowedForPartner(date = datePlus1Month, today = today)
        )
    }

    @Test
    fun testCalendarRange_pastDatesBlockedForPartner() {
        val yesterday = today.minusDays(1)
        val pastMonth = today.minusMonths(1)

        assertFalse(
            "Вчорашня дата має бути заблокована для хлопця",
            MonthlyCalendarHelper.isDateAllowedForPartner(date = yesterday, today = today)
        )
        assertFalse(
            "Минулий місяць має бути заблокований для хлопця",
            MonthlyCalendarHelper.isDateAllowedForPartner(date = pastMonth, today = today)
        )
    }

    @Test
    fun testCalendarRange_futureBeyondOneMonthBlockedForPartner() {
        val datePlus1Month1Day = today.plusMonths(1).plusDays(1)
        val datePlus2Months = today.plusMonths(2)

        assertFalse(
            "Дата за межами 1 місяця має бути заблокована",
            MonthlyCalendarHelper.isDateAllowedForPartner(date = datePlus1Month1Day, today = today)
        )
        assertFalse(
            "Дата через 2 місяці має бути заблокована",
            MonthlyCalendarHelper.isDateAllowedForPartner(date = datePlus2Months, today = today)
        )
    }

    @Test
    fun testCalendarRange_selectableHelperRespectsPartnerMode() {
        val yesterday = today.minusDays(1)
        val inRange = today.plusDays(5)

        // У звичайному режимі дівчини минулі дати доступні для детального журналу
        assertTrue(
            "Для дівчини минулі дати доступні для ведення щоденника",
            MonthlyCalendarHelper.isDateSelectable(date = yesterday, today = today, isPartnerMode = false)
        )

        // У режимі хлопця минулі дати заблоковані
        assertFalse(
            "Для хлопця минулі дати заблоковані",
            MonthlyCalendarHelper.isDateSelectable(date = yesterday, today = today, isPartnerMode = true)
        )

        // Дати в діапазоні доступні обом
        assertTrue(
            MonthlyCalendarHelper.isDateSelectable(date = inRange, today = today, isPartnerMode = true)
        )
        assertTrue(
            MonthlyCalendarHelper.isDateSelectable(date = inRange, today = today, isPartnerMode = false)
        )
    }

    @Test
    fun testCalendarRange_monthBoundsCalculation() {
        val currentYearMonth = YearMonth.from(today)
        val maxYearMonth = currentYearMonth.plusMonths(1)

        val dateInNextMonth = maxYearMonth.atDay(15)
        assertTrue(
            "Дата в наступному місяці валідна за межами місяців",
            MonthlyCalendarHelper.isDateSelectable(
                date = dateInNextMonth,
                today = today,
                minDisplayMonth = currentYearMonth,
                maxDisplayMonth = maxYearMonth
            )
        )

        val dateInTwoMonths = currentYearMonth.plusMonths(2).atDay(1)
        assertFalse(
            "Дата через 2 місяці виходить за maxDisplayMonth",
            MonthlyCalendarHelper.isDateSelectable(
                date = dateInTwoMonths,
                today = today,
                minDisplayMonth = currentYearMonth,
                maxDisplayMonth = maxYearMonth
            )
        )
    }
}
