package com.danielsapps.budget1337

import com.danielsapps.budget1337.data.local.BudgetItemEntity
import com.danielsapps.budget1337.data.local.DebtEntity
import com.danielsapps.budget1337.data.local.SavingsGoalEntity
import com.danielsapps.budget1337.data.model.ItemKind
import com.danielsapps.budget1337.data.model.MonthlyScheduleMode
import com.danielsapps.budget1337.data.model.RecurrenceFrequency
import com.danielsapps.budget1337.domain.CalendarScheduleBuilder
import com.danielsapps.budget1337.domain.CalendarScheduleEntry
import com.danielsapps.budget1337.domain.PaycheckPlanner
import com.danielsapps.budget1337.domain.RecurrenceCalculator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

class CalendarScheduleBuilderTest {

    private val ym = YearMonth.of(2026, 11)
    private val today = LocalDate.of(2026, 11, 1)

    private fun biweeklyPayroll(amountCents: Long = 240_000L) = TestFixtures.biweeklyPayroll(
        amountCents = amountCents,
        start = LocalDate.of(2026, 9, 4)
    )

    @Test
    fun buildCalendarSchedule_projectsSaveAsideBillsOnPaydayWithoutDuplicatingRegularBills() {
        val payroll = biweeklyPayroll(amountCents = 200_000L) // Nov 13 & Nov 27
        // Dec 1 Rent ($1900) exceeds 90% cap ($1800) so it auto-splits across Nov 13 (save-aside) and Nov 27 (due-next-month save-aside)
        val rent = BudgetItemEntity(
            id = 2L,
            title = "Rent",
            amountCents = 190_000L,
            kind = ItemKind.BILL,
            frequency = RecurrenceFrequency.MONTHLY,
            scheduleMode = MonthlyScheduleMode.DAY_OF_MONTH,
            dayOfMonth = 1,
            startDateEpochDay = LocalDate.of(2026, 9, 1).toEpochDay(),
            paycheckSplitCount = 0
        )
        // Nov 20 Electric ($150) fits on Nov 13 in full (isSaveAside == false) -> must NOT duplicate as SaveAsideBill
        val electric = BudgetItemEntity(
            id = 3L,
            title = "Electric",
            amountCents = 15_000L,
            kind = ItemKind.BILL,
            frequency = RecurrenceFrequency.MONTHLY,
            scheduleMode = MonthlyScheduleMode.DAY_OF_MONTH,
            dayOfMonth = 20,
            startDateEpochDay = LocalDate.of(2026, 9, 1).toEpochDay(),
            paycheckSplitCount = 0
        )

        val items = listOf(payroll, rent, electric)
        val occs = RecurrenceCalculator.generateOccurrencesForMonth(items, emptyList(), ym)
        val plan = PaycheckPlanner.buildMonthlyPlan(
            selectedMonth = ym,
            items = items,
            records = emptyList(),
            goals = emptyList(),
            goalContributions = emptyList(),
            accounts = emptyList(),
            maxAllocationPercent = 90,
            today = today
        )

        val result = CalendarScheduleBuilder.buildCalendarSchedule(occs, plan, selectedDate = null)

        val saveAsideEntries = result.allEntries.filterIsInstance<CalendarScheduleEntry.SaveAsideBill>()
        assertTrue("Expected save-aside Rent entries on paydays", saveAsideEntries.isNotEmpty())
        assertTrue(saveAsideEntries.all { it.allocation.billOccurrence.item.title == "Rent" })
        assertTrue(saveAsideEntries.none { it.allocation.billOccurrence.item.title == "Electric" })

        // Regular occurrences count stays intact (Nov 1 Rent, Nov 13 Payroll, Nov 20 Electric, Nov 27 Payroll)
        val regularOccs = result.allEntries.filterIsInstance<CalendarScheduleEntry.Occurrence>()
        assertEquals(occs.size, regularOccs.size)
    }

    @Test
    fun buildCalendarSchedule_projectsGoalAndPriorityDebtSavesOnPaydayWithDeterministicOrder() {
        val payroll = biweeklyPayroll(amountCents = 250_000L) // Nov 13 & Nov 27
        val goal = SavingsGoalEntity(
            id = 10L,
            name = "Vacation",
            targetAmountCents = 100_000L,
            savedAmountCents = 0L,
            targetDateEpochDay = LocalDate.of(2027, 2, 1).toEpochDay(),
            includeInPaycheckPlan = true
        )
        val priorityDebt = DebtEntity(
            id = 20L,
            name = "High APR Visa",
            originalBalanceCents = 500_000L,
            currentBalanceCents = 300_000L,
            aprBasisPoints = 2499,
            priorityRank = 1
        )

        val items = listOf(payroll)
        val occs = RecurrenceCalculator.generateOccurrencesForMonth(items, emptyList(), ym)
        val plan = PaycheckPlanner.buildMonthlyPlan(
            selectedMonth = ym,
            items = items,
            records = emptyList(),
            goals = listOf(goal),
            goalContributions = emptyList(),
            accounts = emptyList(),
            debts = listOf(priorityDebt),
            maxAllocationPercent = 90,
            today = today
        )

        val result = CalendarScheduleBuilder.buildCalendarSchedule(occs, plan, selectedDate = null)
        val nov13Entries = result.entriesByDate[LocalDate.of(2026, 11, 13)].orEmpty()

        // Order on payday: Income Occurrence -> GoalSave -> PriorityDebtSave
        assertEquals(3, nov13Entries.size)
        assertTrue(nov13Entries[0] is CalendarScheduleEntry.Occurrence)
        assertTrue(nov13Entries[1] is CalendarScheduleEntry.GoalSave)
        assertTrue(nov13Entries[2] is CalendarScheduleEntry.PriorityDebtSave)
        assertEquals(
            225_000L, // 90% of $2,500
            (nov13Entries[1] as CalendarScheduleEntry.GoalSave).allocation.suggestedAmountCents +
                (nov13Entries[2] as CalendarScheduleEntry.PriorityDebtSave).allocation.suggestedAmountCents
        )
    }

    @Test
    fun buildCalendarSchedule_computesDayIndicatorsAndHasAnySaveInMonth() {
        val payroll = biweeklyPayroll(amountCents = 250_000L) // Nov 13 & Nov 27
        val electric = BudgetItemEntity(
            id = 3L,
            title = "Electric",
            amountCents = 15_000L,
            kind = ItemKind.BILL,
            frequency = RecurrenceFrequency.MONTHLY,
            scheduleMode = MonthlyScheduleMode.DAY_OF_MONTH,
            dayOfMonth = 20,
            startDateEpochDay = LocalDate.of(2026, 9, 1).toEpochDay()
        )
        val goal = SavingsGoalEntity(
            id = 10L,
            name = "Emergency",
            targetAmountCents = 200_000L,
            savedAmountCents = 0L,
            targetDateEpochDay = LocalDate.of(2027, 4, 1).toEpochDay(),
            includeInPaycheckPlan = true
        )

        val items = listOf(payroll, electric)
        val occs = RecurrenceCalculator.generateOccurrencesForMonth(items, emptyList(), ym)
        val plan = PaycheckPlanner.buildMonthlyPlan(
            selectedMonth = ym,
            items = items,
            records = emptyList(),
            goals = listOf(goal),
            goalContributions = emptyList(),
            accounts = emptyList(),
            maxAllocationPercent = 90,
            today = today
        )

        val result = CalendarScheduleBuilder.buildCalendarSchedule(occs, plan, selectedDate = null)
        assertTrue(result.hasAnySaveInMonth)

        val nov13 = result.indicatorsByDate[LocalDate.of(2026, 11, 13)]!!
        assertTrue(nov13.hasIncome)
        assertFalse(nov13.hasExpense)
        assertTrue(nov13.hasSave)

        val nov20 = result.indicatorsByDate[LocalDate.of(2026, 11, 20)]!!
        assertFalse(nov20.hasIncome)
        assertTrue(nov20.hasExpense)
        assertFalse(nov20.hasSave)
    }

    @Test
    fun buildCalendarSchedule_filtersVisibleEntriesAndTotalToSaveBySelectedDate() {
        val payroll = biweeklyPayroll(amountCents = 200_000L) // Nov 13 & Nov 27
        val goal = SavingsGoalEntity(
            id = 10L,
            name = "Trip",
            targetAmountCents = 120_000L,
            savedAmountCents = 0L,
            targetDateEpochDay = LocalDate.of(2027, 2, 1).toEpochDay(),
            includeInPaycheckPlan = true
        )
        val items = listOf(payroll)
        val occs = RecurrenceCalculator.generateOccurrencesForMonth(items, emptyList(), ym)
        val plan = PaycheckPlanner.buildMonthlyPlan(
            selectedMonth = ym,
            items = items,
            records = emptyList(),
            goals = listOf(goal),
            goalContributions = emptyList(),
            accounts = emptyList(),
            maxAllocationPercent = 90,
            today = today
        )

        val full = CalendarScheduleBuilder.buildCalendarSchedule(occs, plan, selectedDate = null)
        val filteredNov13 = CalendarScheduleBuilder.buildCalendarSchedule(occs, plan, selectedDate = LocalDate.of(2026, 11, 13))
        val filteredEmptyDay = CalendarScheduleBuilder.buildCalendarSchedule(occs, plan, selectedDate = LocalDate.of(2026, 11, 15))

        assertTrue(full.monthTotalToSaveCents > 0L)
        assertEquals(full.monthTotalToSaveCents, full.visibleTotalToSaveCents)
        assertEquals(full.monthTotalToSaveCents, filteredNov13.monthTotalToSaveCents)
        assertTrue(filteredNov13.visibleTotalToSaveCents > 0L)
        assertTrue(filteredNov13.visibleTotalToSaveCents < full.monthTotalToSaveCents)
        assertEquals(0L, filteredEmptyDay.visibleTotalToSaveCents)
        assertTrue(filteredEmptyDay.visibleEntries.isEmpty())
    }

    @Test
    fun buildCalendarSchedule_handlesNullOrEmptyPaycheckPlanGracefully() {
        val electric = BudgetItemEntity(
            id = 3L,
            title = "Electric",
            amountCents = 15_000L,
            kind = ItemKind.BILL,
            frequency = RecurrenceFrequency.MONTHLY,
            scheduleMode = MonthlyScheduleMode.DAY_OF_MONTH,
            dayOfMonth = 20,
            startDateEpochDay = LocalDate.of(2026, 9, 1).toEpochDay()
        )
        val occs = RecurrenceCalculator.generateOccurrencesForMonth(listOf(electric), emptyList(), ym)

        val result = CalendarScheduleBuilder.buildCalendarSchedule(occs, paycheckPlan = null, selectedDate = null)
        assertEquals(1, result.allEntries.size)
        assertEquals(0L, result.monthTotalToSaveCents)
        assertFalse(result.hasAnySaveInMonth)
    }

    @Test
    fun buildCalendarSchedule_twoOccurrencesOfSameItemOnSameEffectiveDateHaveUniqueStableKeys() {
        val electric = TestFixtures.monthlyBill(
            id = 3L,
            title = "Electric",
            amountCents = 15_000L,
            dayOfMonth = 20,
            start = LocalDate.of(2026, 10, 1)
        )
        // Delay Oct 20 Electric onto Nov 20 (same effective date as Nov 20 Electric)
        val delayedOct = TestFixtures.occurrenceRecord(
            id = 1L,
            budgetItemId = 3L,
            scheduledDate = LocalDate.of(2026, 10, 20),
            actualAmountCents = 15_000L,
            overrideDate = LocalDate.of(2026, 11, 20),
            minPaycheckDate = LocalDate.of(2026, 11, 13)
        )
        val occs = RecurrenceCalculator.generateOccurrencesForMonth(listOf(electric), listOf(delayedOct), ym)
        val result = CalendarScheduleBuilder.buildCalendarSchedule(occs, paycheckPlan = null, selectedDate = null)

        val nov20Entries = result.entriesByDate[LocalDate.of(2026, 11, 20)].orEmpty()
        assertEquals(2, nov20Entries.size)
        assertEquals(2, nov20Entries.map { it.stableKey }.distinct().size)
    }
}
