package com.danielsapps.budget1337

import com.danielsapps.budget1337.data.local.BudgetItemEntity
import com.danielsapps.budget1337.data.local.OccurrenceRecordEntity
import com.danielsapps.budget1337.data.model.ItemKind
import com.danielsapps.budget1337.data.model.MonthlyScheduleMode
import com.danielsapps.budget1337.data.model.OneTimePaybackFrequency
import com.danielsapps.budget1337.data.model.RecurrenceFrequency
import com.danielsapps.budget1337.data.model.WeekdayOrdinal
import com.danielsapps.budget1337.domain.Formatters
import com.danielsapps.budget1337.domain.RecurrenceCalculator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth

class RecurrenceCalculatorTest {

    @Test
    fun oneTimeItem_returnsExactDateWithinRange() {
        val target = LocalDate.of(2026, 11, 18)
        val item = BudgetItemEntity(
            id = 1,
            title = "Car Repair",
            amountCents = 450_00,
            kind = ItemKind.BILL,
            frequency = RecurrenceFrequency.ONE_TIME,
            startDateEpochDay = target.toEpochDay()
        )
        val dates = RecurrenceCalculator.generateDatesForItem(
            item,
            LocalDate.of(2026, 11, 1),
            LocalDate.of(2026, 11, 30)
        )
        assertEquals(listOf(target), dates)
    }

    @Test
    fun biWeeklyPayroll_generatesEveryTwoWeeksOnFriday() {
        val item = BudgetItemEntity(
            id = 2,
            title = "Bi-Weekly Payroll",
            amountCents = 2500_00,
            kind = ItemKind.PAYROLL,
            frequency = RecurrenceFrequency.WEEKLY,
            interval = 2,
            dayOfWeek = DayOfWeek.FRIDAY.value,
            startDateEpochDay = LocalDate.of(2026, 11, 6).toEpochDay()
        )
        val dates = RecurrenceCalculator.generateDatesForItem(
            item,
            LocalDate.of(2026, 11, 1),
            LocalDate.of(2026, 12, 31)
        )
        assertEquals(
            listOf(
                LocalDate.of(2026, 11, 6),
                LocalDate.of(2026, 11, 20),
                LocalDate.of(2026, 12, 4),
                LocalDate.of(2026, 12, 18)
            ),
            dates
        )
    }

    @Test
    fun monthlyNumberedDay_clamps31stToFebruaryEnd() {
        val item = BudgetItemEntity(
            id = 3,
            title = "Month End Rent",
            amountCents = 1500_00,
            kind = ItemKind.BILL,
            frequency = RecurrenceFrequency.MONTHLY,
            scheduleMode = MonthlyScheduleMode.DAY_OF_MONTH,
            dayOfMonth = 31,
            startDateEpochDay = LocalDate.of(2026, 1, 1).toEpochDay()
        )
        val dates = RecurrenceCalculator.generateDatesForItem(
            item,
            LocalDate.of(2026, 1, 1),
            LocalDate.of(2026, 4, 30)
        )
        assertEquals(
            listOf(
                LocalDate.of(2026, 1, 31),
                LocalDate.of(2026, 2, 28),
                LocalDate.of(2026, 3, 31),
                LocalDate.of(2026, 4, 30)
            ),
            dates
        )
    }

    @Test
    fun monthlyNthWeekday_supportsSecondAndThirdFriday() {
        val item = BudgetItemEntity(
            id = 4,
            title = "Paycheck 2nd & 3rd Friday",
            amountCents = 1800_00,
            kind = ItemKind.PAYROLL,
            frequency = RecurrenceFrequency.MONTHLY,
            scheduleMode = MonthlyScheduleMode.NTH_WEEKDAY,
            dayOfWeek = DayOfWeek.FRIDAY.value,
            weekOrdinalsCsv = "2,3",
            startDateEpochDay = LocalDate.of(2026, 11, 1).toEpochDay()
        )
        // Nov 2026: Fridays are 6, 13 (2nd), 20 (3rd), 27 (4th)
        val dates = RecurrenceCalculator.generateDatesForItem(
            item,
            LocalDate.of(2026, 11, 1),
            LocalDate.of(2026, 11, 30)
        )
        assertEquals(
            listOf(
                LocalDate.of(2026, 11, 13),
                LocalDate.of(2026, 11, 20)
            ),
            dates
        )
    }

    @Test
    fun yearlyNthWeekday_supportsFourthThursdayOfNovember() {
        val item = BudgetItemEntity(
            id = 5,
            title = "Holiday Budget",
            amountCents = 500_00,
            kind = ItemKind.BILL,
            frequency = RecurrenceFrequency.YEARLY,
            scheduleMode = MonthlyScheduleMode.NTH_WEEKDAY,
            monthOfYear = 11,
            dayOfWeek = DayOfWeek.THURSDAY.value,
            weekOrdinalsCsv = "4",
            startDateEpochDay = LocalDate.of(2026, 1, 1).toEpochDay()
        )
        val dates = RecurrenceCalculator.generateDatesForItem(
            item,
            LocalDate.of(2026, 1, 1),
            LocalDate.of(2027, 12, 31)
        )
        assertEquals(
            listOf(
                LocalDate.of(2026, 11, 26),
                LocalDate.of(2027, 11, 25)
            ),
            dates
        )
    }

    @Test
    fun occurrenceOverrides_supportsSingleDateRescheduleAcrossMonthsAndSkipRestore() {
        val rent = BudgetItemEntity(
            id = 10L,
            title = "Rent",
            amountCents = 180_000L,
            kind = ItemKind.BILL,
            frequency = RecurrenceFrequency.MONTHLY,
            scheduleMode = MonthlyScheduleMode.DAY_OF_MONTH,
            dayOfMonth = 1,
            startDateEpochDay = LocalDate.of(2026, 1, 1).toEpochDay()
        )
        val gym = BudgetItemEntity(
            id = 11L,
            title = "Gym",
            amountCents = 4_500L,
            kind = ItemKind.BILL,
            frequency = RecurrenceFrequency.MONTHLY,
            scheduleMode = MonthlyScheduleMode.DAY_OF_MONTH,
            dayOfMonth = 10,
            startDateEpochDay = LocalDate.of(2026, 1, 1).toEpochDay()
        )

        // Move Dec 1 Rent back to Nov 29 with a custom note, and skip Nov 10 Gym
        val records = listOf(
            OccurrenceRecordEntity(
                id = 1L,
                budgetItemId = 10L,
                scheduledDateEpochDay = LocalDate.of(2026, 12, 1).toEpochDay(),
                actualAmountCents = 180_000L,
                overrideDateEpochDay = LocalDate.of(2026, 11, 29).toEpochDay(),
                note = "Paid early before holiday"
            ),
            OccurrenceRecordEntity(
                id = 2L,
                budgetItemId = 11L,
                scheduledDateEpochDay = LocalDate.of(2026, 11, 10).toEpochDay(),
                actualAmountCents = 4_500L,
                isSkipped = true
            )
        )

        val novActive = RecurrenceCalculator.generateOccurrencesForMonth(
            items = listOf(rent, gym),
            records = records,
            yearMonth = YearMonth.of(2026, 11),
            includeSkipped = false
        )
        // Nov 1 Rent + rescheduled Dec 1->Nov 29 Rent; Nov 10 Gym is skipped
        assertEquals(2, novActive.size)
        val movedRent = novActive.first { it.date == LocalDate.of(2026, 11, 29) }
        assertEquals(LocalDate.of(2026, 12, 1), movedRent.scheduledDate)
        assertEquals(true, movedRent.isRescheduled)
        assertEquals("Paid early before holiday", movedRent.note)

        // Dec no longer shows Dec 1 Rent since it moved to Nov 29
        val decActive = RecurrenceCalculator.generateOccurrencesForMonth(
            items = listOf(rent, gym),
            records = records,
            yearMonth = YearMonth.of(2026, 12),
            includeSkipped = false
        )
        assertEquals(listOf("Gym"), decActive.map { it.item.title })

        // includeSkipped = true exposes the skipped Nov 10 Gym occurrence for restore
        val novWithSkipped = RecurrenceCalculator.generateOccurrencesForMonth(
            items = listOf(rent, gym),
            records = records,
            yearMonth = YearMonth.of(2026, 11),
            includeSkipped = true
        )
        assertEquals(3, novWithSkipped.size)
        assertEquals(true, novWithSkipped.first { it.item.title == "Gym" }.isSkipped)

        // Pre-built recordMap overload must produce identical results to list-based lookup
        val prebuiltMap = records.associateBy { it.budgetItemId to it.scheduledDateEpochDay }
        val novFromMap = RecurrenceCalculator.generateOccurrencesForMonth(
            items = listOf(rent, gym),
            records = records,
            yearMonth = YearMonth.of(2026, 11),
            includeSkipped = true,
            recordMap = prebuiltMap
        )
        assertEquals(novWithSkipped, novFromMap)
    }

    @Test
    fun weekdayOrdinalFromDate_mapsFirstThroughFourthAndFifthAsLast() {
        assertEquals(WeekdayOrdinal.FIRST, WeekdayOrdinal.fromDate(LocalDate.of(2026, 11, 6)))
        assertEquals(WeekdayOrdinal.SECOND, WeekdayOrdinal.fromDate(LocalDate.of(2026, 11, 13)))
        assertEquals(WeekdayOrdinal.THIRD, WeekdayOrdinal.fromDate(LocalDate.of(2026, 11, 20)))
        assertEquals(WeekdayOrdinal.FOURTH, WeekdayOrdinal.fromDate(LocalDate.of(2026, 11, 27)))
        // Oct 2026 has 5 Thursdays: 1, 8, 15, 22, 29
        assertEquals(WeekdayOrdinal.LAST, WeekdayOrdinal.fromDate(LocalDate.of(2026, 10, 29)))
    }

    @Test
    fun nextDueDateForDayOfMonth_rollsPastDaysForwardAndClampsShortMonths() {
        val anchor = LocalDate.of(2026, 11, 26)
        // Day 28 is still ahead in Nov 2026
        assertEquals(
            LocalDate.of(2026, 11, 28),
            RecurrenceCalculator.nextDueDateForDayOfMonth(dueDay = 28, anchorDate = anchor)
        )
        // Day 15 already passed in Nov 2026 -> rolls to Dec 15, 2026
        assertEquals(
            LocalDate.of(2026, 12, 15),
            RecurrenceCalculator.nextDueDateForDayOfMonth(dueDay = 15, anchorDate = anchor)
        )
        // keepAnchorMonth = true keeps the user's explicit month (no drift when editing day)
        assertEquals(
            LocalDate.of(2026, 11, 15),
            RecurrenceCalculator.nextDueDateForDayOfMonth(dueDay = 15, anchorDate = anchor, keepAnchorMonth = true)
        )
        // Feb 31 clamps to Feb 28 (non-leap year 2026) and Feb 29 (leap year 2028)
        assertEquals(
            LocalDate.of(2026, 2, 28),
            RecurrenceCalculator.nextDueDateForDayOfMonth(dueDay = 31, anchorDate = LocalDate.of(2026, 2, 10))
        )
        assertEquals(
            LocalDate.of(2028, 2, 29),
            RecurrenceCalculator.nextDueDateForDayOfMonth(dueDay = 31, anchorDate = LocalDate.of(2028, 2, 10))
        )
    }

    @Test
    fun weeklyAndNthWeekdaySyncHelpers_resolveNextMatchingDates() {
        // Nov 26, 2026 is a Thursday
        val anchor = LocalDate.of(2026, 11, 26)
        assertEquals(
            LocalDate.of(2026, 11, 26),
            RecurrenceCalculator.nextDueDateForWeekly(DayOfWeek.THURSDAY.value, anchor)
        )
        assertEquals(
            LocalDate.of(2026, 11, 27),
            RecurrenceCalculator.nextDueDateForWeekly(DayOfWeek.FRIDAY.value, anchor)
        )
        assertEquals(
            LocalDate.of(2026, 11, 30),
            RecurrenceCalculator.nextDueDateForWeekly(DayOfWeek.MONDAY.value, anchor)
        )

        // 2nd Friday of Nov 2026 (Nov 13) already passed -> rolls to 2nd Friday of Dec 2026 (Dec 11)
        assertEquals(
            LocalDate.of(2026, 12, 11),
            RecurrenceCalculator.nextDueDateForNthWeekday(
                ordinals = setOf(WeekdayOrdinal.SECOND),
                dayOfWeek = DayOfWeek.FRIDAY.value,
                anchorDate = anchor
            )
        )
        // With keepAnchorMonth = true, stays in Nov 2026 (Nov 13)
        assertEquals(
            LocalDate.of(2026, 11, 13),
            RecurrenceCalculator.nextDueDateForNthWeekday(
                ordinals = setOf(WeekdayOrdinal.SECOND),
                dayOfWeek = DayOfWeek.FRIDAY.value,
                anchorDate = anchor,
                keepAnchorMonth = true
            )
        )

        // Yearly 4th Thursday of Nov on anchor Nov 26, 2026 -> Nov 26, 2026
        assertEquals(
            LocalDate.of(2026, 11, 26),
            RecurrenceCalculator.nextDueDateForYearlyNthWeekday(
                monthOfYear = 11,
                ordinals = setOf(WeekdayOrdinal.FOURTH),
                dayOfWeek = DayOfWeek.THURSDAY.value,
                anchorDate = anchor
            )
        )
        // Yearly 1st Monday of Sept (Labor Day) already passed in 2026 -> rolls to Sept 6, 2027
        assertEquals(
            LocalDate.of(2027, 9, 6),
            RecurrenceCalculator.nextDueDateForYearlyNthWeekday(
                monthOfYear = 9,
                ordinals = setOf(WeekdayOrdinal.FIRST),
                dayOfWeek = DayOfWeek.MONDAY.value,
                anchorDate = anchor
            )
        )
    }

    @Test
    fun yearlyDayOfMonth_syncedFromPickedStartDate_startsOnExactPickedDate() {
        val picked = LocalDate.of(2027, 3, 24)
        val item = BudgetItemEntity(
            id = 20L,
            title = "Annual Card Fee",
            amountCents = 95_00,
            kind = ItemKind.DEBT_PAYMENT,
            frequency = RecurrenceFrequency.YEARLY,
            scheduleMode = MonthlyScheduleMode.DAY_OF_MONTH,
            monthOfYear = picked.monthValue,
            dayOfMonth = picked.dayOfMonth,
            startDateEpochDay = picked.toEpochDay()
        )
        assertEquals(picked, RecurrenceCalculator.firstScheduledDate(item))
        val dates = RecurrenceCalculator.generateDatesForItem(
            item = item,
            rangeStart = LocalDate.of(2027, 1, 1),
            rangeEnd = LocalDate.of(2028, 12, 31)
        )
        assertEquals(
            listOf(LocalDate.of(2027, 3, 24), LocalDate.of(2028, 3, 24)),
            dates
        )

        // Legacy unsynced yearly item (startDate Jan 1, month 3, day 24) still resolves firstScheduledDate to Mar 24
        val legacyItem = item.copy(startDateEpochDay = LocalDate.of(2027, 1, 1).toEpochDay())
        assertEquals(LocalDate.of(2027, 3, 24), RecurrenceCalculator.firstScheduledDate(legacyItem))
    }

    @Test
    fun oneTimePaybackSplit_supportsWeeklyBiWeeklyMonthlyAndCustomStartDate() {
        // Weekly with odd cents ($100.01 / 3 = $33.33, $33.33, $33.35) starting 2 weeks after purchase date
        val weeklyItem = BudgetItemEntity(
            id = 30L,
            title = "Tire Replacement",
            amountCents = 10_001L,
            kind = ItemKind.BILL,
            frequency = RecurrenceFrequency.ONE_TIME,
            startDateEpochDay = LocalDate.of(2026, 11, 1).toEpochDay(),
            paybackSplitFrequency = OneTimePaybackFrequency.WEEKLY,
            paybackSplitCount = 3,
            paybackStartDateEpochDay = LocalDate.of(2026, 11, 15).toEpochDay()
        )
        val weeklyOccs = RecurrenceCalculator.generateOccurrencesForRange(
            items = listOf(weeklyItem),
            records = emptyList(),
            rangeStart = LocalDate.of(2026, 11, 1),
            rangeEnd = LocalDate.of(2026, 12, 31)
        )
        assertEquals(3, weeklyOccs.size)
        assertEquals(
            listOf(LocalDate.of(2026, 11, 15), LocalDate.of(2026, 11, 22), LocalDate.of(2026, 11, 29)),
            weeklyOccs.map { it.date }
        )
        assertEquals(listOf(3_333L, 3_333L, 3_335L), weeklyOccs.map { it.amountCents })
        assertEquals(10_001L, weeklyOccs.sumOf { it.amountCents })
        assertEquals(listOf("1/3", "2/3", "3/3"), weeklyOccs.map { it.installmentLabel })
        assertTrue(Formatters.describeSchedule(weeklyItem).contains("3 Weekly payments"))

        // Bi-Weekly ($800 / 4 = $200 each)
        val biWeeklyItem = BudgetItemEntity(
            id = 31L,
            title = "Medical Bill",
            amountCents = 80_000L,
            kind = ItemKind.BILL,
            frequency = RecurrenceFrequency.ONE_TIME,
            startDateEpochDay = LocalDate.of(2026, 11, 1).toEpochDay(),
            paybackSplitFrequency = OneTimePaybackFrequency.BI_WEEKLY,
            paybackSplitCount = 4,
            paybackStartDateEpochDay = LocalDate.of(2026, 11, 6).toEpochDay()
        )
        val biWeeklyDates = RecurrenceCalculator.generateDatesForItem(
            item = biWeeklyItem,
            rangeStart = LocalDate.of(2026, 11, 1),
            rangeEnd = LocalDate.of(2027, 1, 31)
        )
        assertEquals(
            listOf(
                LocalDate.of(2026, 11, 6),
                LocalDate.of(2026, 11, 20),
                LocalDate.of(2026, 12, 4),
                LocalDate.of(2026, 12, 18)
            ),
            biWeeklyDates
        )

        // Monthly with month-end clamping (Jan 31 -> Feb 28 -> Mar 31)
        val monthlyItem = BudgetItemEntity(
            id = 32L,
            title = "Laptop Payback",
            amountCents = 30_000L,
            kind = ItemKind.BILL,
            frequency = RecurrenceFrequency.ONE_TIME,
            startDateEpochDay = LocalDate.of(2026, 1, 10).toEpochDay(),
            paybackSplitFrequency = OneTimePaybackFrequency.MONTHLY,
            paybackSplitCount = 3,
            paybackStartDateEpochDay = LocalDate.of(2026, 1, 31).toEpochDay()
        )
        val monthlyDates = RecurrenceCalculator.generateDatesForItem(
            item = monthlyItem,
            rangeStart = LocalDate.of(2026, 1, 1),
            rangeEnd = LocalDate.of(2026, 5, 1)
        )
        assertEquals(
            listOf(LocalDate.of(2026, 1, 31), LocalDate.of(2026, 2, 28), LocalDate.of(2026, 3, 31)),
            monthlyDates
        )
    }

    @Test
    fun findPastDueOccurrences_findsUnpaidOverdueExpensesAndExcludesPaidSkippedIncomeAndFuture() {
        val today = LocalDate.of(2026, 11, 20)
        val payroll = TestFixtures.biweeklyPayroll(id = 1L, start = LocalDate.of(2026, 11, 6))
        val electric = TestFixtures.monthlyBill(id = 2L, title = "Electric", amountCents = 15_000L, dayOfMonth = 10, start = LocalDate.of(2026, 10, 1))
        val internet = TestFixtures.monthlyBill(id = 3L, title = "Internet", amountCents = 8_000L, dayOfMonth = 15, start = LocalDate.of(2026, 10, 1))
        val rent = TestFixtures.monthlyBill(id = 4L, title = "Rent", amountCents = 150_000L, dayOfMonth = 25, start = LocalDate.of(2026, 11, 1))

        val records = listOf(
            // Oct 10 Electric paid -> excluded
            TestFixtures.occurrenceRecord(id = 1L, budgetItemId = 2L, scheduledDate = LocalDate.of(2026, 10, 10), isCompleted = true),
            // Oct 15 Internet skipped -> excluded
            TestFixtures.occurrenceRecord(id = 2L, budgetItemId = 3L, scheduledDate = LocalDate.of(2026, 10, 15), isSkipped = true),
            // Nov 15 Internet delayed forward to Nov 27 (>= today) -> NOT past due
            TestFixtures.occurrenceRecord(
                id = 3L,
                budgetItemId = 3L,
                scheduledDate = LocalDate.of(2026, 11, 15),
                overrideDate = LocalDate.of(2026, 11, 27),
                minPaycheckDate = LocalDate.of(2026, 11, 27)
            )
        )

        val pastDue = RecurrenceCalculator.findPastDueOccurrences(
            items = listOf(payroll, electric, internet, rent),
            records = records,
            today = today
        )

        // Only Nov 10 Electric should be past due (payroll is income, Oct bills paid/skipped, Nov 15 Internet moved to Nov 27, Nov 25 Rent is future)
        assertEquals(1, pastDue.size)
        val occ = pastDue.single()
        assertEquals("Electric", occ.item.title)
        assertEquals(LocalDate.of(2026, 11, 10), occ.date)
        assertTrue(occ.isPastDue(today))
    }

    @Test
    fun generateOccurrencesForRange_capturesOccurrencesDelayedMoreThan31Days() {
        val electric = TestFixtures.monthlyBill(
            id = 2L,
            title = "Electric",
            amountCents = 15_000L,
            dayOfMonth = 5,
            start = LocalDate.of(2026, 10, 1)
        )
        // Delay Oct 5 occurrence 50 days forward into Nov 24 (beyond the old 31-day padding window!)
        val delayedRecord = TestFixtures.occurrenceRecord(
            id = 10L,
            budgetItemId = 2L,
            scheduledDate = LocalDate.of(2026, 10, 5),
            actualAmountCents = 15_000L,
            overrideDate = LocalDate.of(2026, 11, 24),
            minPaycheckDate = LocalDate.of(2026, 11, 20)
        )

        val novOccs = RecurrenceCalculator.generateOccurrencesForMonth(
            items = listOf(electric),
            records = listOf(delayedRecord),
            yearMonth = YearMonth.of(2026, 11)
        )

        // Should contain BOTH regular Nov 5 Electric and delayed Oct 5 -> Nov 24 Electric
        assertEquals(2, novOccs.size)
        val delayed = novOccs.first { it.scheduledDate == LocalDate.of(2026, 10, 5) }
        assertEquals(LocalDate.of(2026, 11, 24), delayed.date)
        assertEquals(LocalDate.of(2026, 11, 20), delayed.minPaycheckDate)
        assertTrue(delayed.isDelayedToCheck)
    }

    @Test
    fun nextOccurrenceOnOrAfter_andScheduledAmountForDate_returnExpectedValues() {
        val bill = TestFixtures.monthlyBill(
            id = 5L,
            title = "Water",
            amountCents = 7_500L,
            dayOfMonth = 15,
            start = LocalDate.of(2026, 10, 1)
        )
        assertEquals(
            LocalDate.of(2026, 11, 15),
            RecurrenceCalculator.nextOccurrenceOnOrAfter(bill, LocalDate.of(2026, 11, 10))
        )
        assertEquals(
            LocalDate.of(2026, 12, 15),
            RecurrenceCalculator.nextOccurrenceOnOrAfter(bill, LocalDate.of(2026, 11, 16))
        )
        assertEquals(7_500L, RecurrenceCalculator.scheduledAmountForDate(bill, LocalDate.of(2026, 11, 15)))
    }

    @Test
    fun zeroBalanceDebt_suppressesUnpaidPaymentDatesAndPastDue_whilePreservingCompletedHistory() {
        val zeroDebtId = 42L
        val activeDebtId = 43L
        val zeroCardPayment = TestFixtures.monthlyBill(
            id = 10L,
            title = "Zero Card Min Payment",
            amountCents = 3_500L,
            dayOfMonth = 15,
            start = LocalDate.of(2026, 10, 1),
            kind = ItemKind.DEBT_PAYMENT,
            linkedDebtId = zeroDebtId
        )
        val activeCardPayment = TestFixtures.monthlyBill(
            id = 11L,
            title = "Active Card Payment",
            amountCents = 5_000L,
            dayOfMonth = 15,
            start = LocalDate.of(2026, 10, 1),
            kind = ItemKind.DEBT_PAYMENT,
            linkedDebtId = activeDebtId
        )
        val completedPayoff = TestFixtures.occurrenceRecord(
            id = 1L,
            budgetItemId = zeroCardPayment.id,
            scheduledDate = LocalDate.of(2026, 10, 15),
            actualAmountCents = 3_500L,
            isCompleted = true
        )

        val zeroDebtIds = setOf(zeroDebtId)

        // Future/current unpaid payment dates are completely removed for $0-balance debt
        val novOccs = RecurrenceCalculator.generateOccurrencesForMonth(
            items = listOf(zeroCardPayment, activeCardPayment),
            records = listOf(completedPayoff),
            yearMonth = YearMonth.of(2026, 11),
            zeroBalanceDebtIds = zeroDebtIds
        )
        assertEquals(1, novOccs.size)
        assertEquals(activeCardPayment.id, novOccs.single().item.id)

        // Next due date is null for $0-balance debt
        assertEquals(
            null,
            RecurrenceCalculator.nextOccurrenceOnOrAfter(
                item = zeroCardPayment,
                fromDate = LocalDate.of(2026, 11, 1),
                zeroBalanceDebtIds = zeroDebtIds
            )
        )

        // Past-due check ignores unpaid dates on $0-balance debt
        val pastDue = RecurrenceCalculator.findPastDueOccurrences(
            items = listOf(zeroCardPayment, activeCardPayment),
            records = emptyList(),
            today = LocalDate.of(2026, 11, 20),
            zeroBalanceDebtIds = zeroDebtIds
        )
        assertTrue(pastDue.none { it.item.id == zeroCardPayment.id })
        assertTrue(pastDue.any { it.item.id == activeCardPayment.id })

        // Completed historical payment that paid off the card is preserved in October history
        val octOccs = RecurrenceCalculator.generateOccurrencesForMonth(
            items = listOf(zeroCardPayment),
            records = listOf(completedPayoff),
            yearMonth = YearMonth.of(2026, 10),
            zeroBalanceDebtIds = zeroDebtIds
        )
        assertEquals(1, octOccs.size)
        assertTrue(octOccs.single().isCompleted)
    }
}
