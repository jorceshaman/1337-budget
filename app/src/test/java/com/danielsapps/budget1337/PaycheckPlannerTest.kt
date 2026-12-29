package com.danielsapps.budget1337

import com.danielsapps.budget1337.data.local.BankAccountEntity
import com.danielsapps.budget1337.data.local.BudgetItemEntity
import com.danielsapps.budget1337.data.local.DebtEntity
import com.danielsapps.budget1337.data.local.GoalContributionEntity
import com.danielsapps.budget1337.data.local.PaycheckDebtPaymentEntity
import com.danielsapps.budget1337.data.local.SavingsGoalEntity
import com.danielsapps.budget1337.data.model.BankAccountType
import com.danielsapps.budget1337.data.model.ItemKind
import com.danielsapps.budget1337.data.model.MonthlyScheduleMode
import com.danielsapps.budget1337.data.model.RecurrenceFrequency
import com.danielsapps.budget1337.data.model.SurplusAllocationOrder
import com.danielsapps.budget1337.domain.PaycheckPlanner
import com.danielsapps.budget1337.domain.RecurrenceCalculator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth

class PaycheckPlannerTest {

    private fun biweeklyPayroll(
        amountCents: Long = 200_000L,
        start: LocalDate = LocalDate.of(2026, 9, 4)
    ): BudgetItemEntity = TestFixtures.biweeklyPayroll(
        amountCents = amountCents,
        start = start
    )

    @Test
    fun autoPrioritizesFullPayment_paysLargeBillInFullWhenItFitsOnProperCheck() {
        val ym = YearMonth.of(2026, 11)
        val payroll = biweeklyPayroll(amountCents = 200_000L) // Nov 13 & Nov 27
        val rent = BudgetItemEntity(
            id = 2L,
            title = "Rent",
            amountCents = 150_000L, // Fits inside $2,000 check -> pays 100% in full on Nov 27
            kind = ItemKind.BILL,
            frequency = RecurrenceFrequency.MONTHLY,
            scheduleMode = MonthlyScheduleMode.DAY_OF_MONTH,
            dayOfMonth = 1,
            startDateEpochDay = LocalDate.of(2026, 9, 1).toEpochDay(),
            paycheckSplitCount = 0
        )

        val plan = PaycheckPlanner.buildMonthlyPlan(
            selectedMonth = ym,
            items = listOf(payroll, rent),
            records = emptyList(),
            goals = emptyList(),
            goalContributions = emptyList(),
            accounts = emptyList(),
            today = LocalDate.of(2026, 11, 1)
        )

        assertEquals(2, plan.buckets.size)

        // Dec 1 Rent fits in full on Nov 27 (no split on Nov 13)
        assertTrue(
            plan.buckets[0].billAllocations.none {
                it.billOccurrence.item.title == "Rent" && it.billOccurrence.date == LocalDate.of(2026, 12, 1)
            }
        )
        val decRentInNov2 = plan.buckets[1].billAllocations.single {
            it.billOccurrence.item.title == "Rent" && it.billOccurrence.date == LocalDate.of(2026, 12, 1)
        }

        assertFalse(decRentInNov2.isSplit)
        assertEquals(150_000L, decRentInNov2.allocatedAmountCents)
        assertTrue(decRentInNov2.isSaveAside) // Paid 100% in full from Nov 27 for next month's Dec 1 due date
        assertTrue(decRentInNov2.actionNote.contains("Save for Rent"))

        // Nov 1 Rent was already covered by Oct paychecks
        assertTrue(plan.priorMonthCoveredBills.any { it.billOccurrence.date == LocalDate.of(2026, 11, 1) })
    }

    @Test
    fun autoSplit_onlySplitsOverflowingBillAfterPayingSmallerBillsInFull() {
        val ym = YearMonth.of(2026, 11)
        val payroll = biweeklyPayroll(amountCents = 200_000L) // Nov 13 & Nov 27
        val carPayment = BudgetItemEntity(
            id = 2L,
            title = "Car Payment",
            amountCents = 80_000L,
            kind = ItemKind.BILL,
            frequency = RecurrenceFrequency.ONE_TIME,
            startDateEpochDay = LocalDate.of(2026, 11, 28).toEpochDay(),
            paycheckSplitCount = 0
        )
        val rent = BudgetItemEntity(
            id = 3L,
            title = "Rent",
            amountCents = 150_000L,
            kind = ItemKind.BILL,
            frequency = RecurrenceFrequency.ONE_TIME,
            startDateEpochDay = LocalDate.of(2026, 12, 1).toEpochDay(),
            paycheckSplitCount = 0
        )

        val plan = PaycheckPlanner.buildMonthlyPlan(
            selectedMonth = ym,
            items = listOf(payroll, rent, carPayment),
            records = emptyList(),
            goals = emptyList(),
            goalContributions = emptyList(),
            accounts = emptyList(),
            today = LocalDate.of(2026, 11, 1)
        )

        assertEquals(2, plan.buckets.size)

        // Smaller bill ($800) fits in full on Nov 27
        val carAllocs = plan.buckets.flatMap { it.billAllocations }.filter { it.billOccurrence.item.title == "Car Payment" }
        assertEquals(1, carAllocs.size)
        assertEquals(80_000L, carAllocs.single().allocatedAmountCents)
        assertFalse(carAllocs.single().isSplit)

        // Remaining on Nov 27 is $1,200, so $1,500 Rent doesn't fit in full -> splits 1/2 ($750) + 2/2 ($750)
        val rentNov13 = plan.buckets[0].billAllocations.single { it.billOccurrence.item.title == "Rent" }
        val rentNov27 = plan.buckets[1].billAllocations.single { it.billOccurrence.item.title == "Rent" }
        assertEquals("1/2", rentNov13.fractionLabel)
        assertEquals(75_000L, rentNov13.allocatedAmountCents)
        assertTrue(rentNov13.isSaveAside)
        assertEquals("2/2", rentNov27.fractionLabel)
        assertEquals(75_000L, rentNov27.allocatedAmountCents)
        assertFalse(rentNov27.isSaveAside)
        assertEquals(45_000L, plan.buckets[1].leftoverAfterGoalsCents)
    }

    @Test
    fun autoSplit_usesCapacityAwareSplitWhenEqualSplitOverflowsProperCheck() {
        val ym = YearMonth.of(2026, 11)
        val payroll = biweeklyPayroll(amountCents = 200_000L, start = LocalDate.of(2026, 11, 13)) // Only Nov 13 & Nov 27
        val fixedBill = BudgetItemEntity(
            id = 2L,
            title = "Fixed Tuition",
            amountCents = 160_000L,
            kind = ItemKind.BILL,
            frequency = RecurrenceFrequency.ONE_TIME,
            startDateEpochDay = LocalDate.of(2026, 11, 28).toEpochDay(),
            paycheckSplitCount = 1 // Explicit full payment leaves $400 on Nov 27
        )
        val overflowBill = BudgetItemEntity(
            id = 3L,
            title = "Large Utility",
            amountCents = 100_000L,
            kind = ItemKind.BILL,
            frequency = RecurrenceFrequency.ONE_TIME,
            startDateEpochDay = LocalDate.of(2026, 12, 1).toEpochDay(),
            paycheckSplitCount = 0
        )

        val plan = PaycheckPlanner.buildMonthlyPlan(
            selectedMonth = ym,
            items = listOf(payroll, fixedBill, overflowBill),
            records = emptyList(),
            goals = emptyList(),
            goalContributions = emptyList(),
            accounts = emptyList(),
            today = LocalDate.of(2026, 11, 1)
        )

        val utilityNov13 = plan.buckets[0].billAllocations.single { it.billOccurrence.item.title == "Large Utility" }
        val utilityNov27 = plan.buckets[1].billAllocations.single { it.billOccurrence.item.title == "Large Utility" }
        assertEquals(60_000L, utilityNov13.allocatedAmountCents)
        assertEquals(40_000L, utilityNov27.allocatedAmountCents)
        assertEquals(100_000L, utilityNov13.allocatedAmountCents + utilityNov27.allocatedAmountCents)
        assertEquals(0L, plan.buckets[1].leftoverAfterGoalsCents)
    }

    @Test
    fun explicitThreeWaySplit_preservesExactPenniesAndLabels() {
        val ym = YearMonth.of(2026, 11)
        val payroll = biweeklyPayroll(amountCents = 250_000L)
        // Odd cent amount: $1,000.01 -> 33333 + 33333 + 33335 = 100001
        val carInsurance = BudgetItemEntity(
            id = 3L,
            title = "Car Insurance",
            amountCents = 100_001L,
            kind = ItemKind.BILL,
            frequency = RecurrenceFrequency.ONE_TIME,
            startDateEpochDay = LocalDate.of(2026, 11, 28).toEpochDay(),
            paycheckSplitCount = 3
        )

        val planOct = PaycheckPlanner.buildMonthlyPlan(
            selectedMonth = YearMonth.of(2026, 10),
            items = listOf(payroll, carInsurance),
            records = emptyList(),
            goals = emptyList(),
            goalContributions = emptyList(),
            accounts = emptyList(),
            today = LocalDate.of(2026, 10, 1)
        )
        val planNov = PaycheckPlanner.buildMonthlyPlan(
            selectedMonth = ym,
            items = listOf(payroll, carInsurance),
            records = emptyList(),
            goals = emptyList(),
            goalContributions = emptyList(),
            accounts = emptyList(),
            today = LocalDate.of(2026, 11, 1)
        )

        val octParts = planOct.buckets.flatMap { it.billAllocations }
            .filter { it.billOccurrence.item.title == "Car Insurance" }
        val novParts = planNov.buckets.flatMap { it.billAllocations }
            .filter { it.billOccurrence.item.title == "Car Insurance" }
        val allParts = (octParts + novParts).sortedBy { it.partIndex }

        assertEquals(3, allParts.size)
        assertEquals(listOf("1/3", "2/3", "3/3"), allParts.map { it.fractionLabel })
        assertEquals(100_001L, allParts.sumOf { it.allocatedAmountCents })
        assertTrue(allParts[0].isSaveAside)
        assertTrue(allParts[1].isSaveAside)
        assertFalse(allParts[2].isSaveAside)
        assertTrue(allParts[1].actionNote.contains("Save"))
    }

    @Test
    fun noSplitOverride_keepsLargeBillWhole() {
        val ym = YearMonth.of(2026, 11)
        val payroll = biweeklyPayroll(amountCents = 200_000L)
        val bigBill = BudgetItemEntity(
            id = 4L,
            title = "Annual Property Tax",
            amountCents = 140_000L, // 70% of paycheck, but forced No Split
            kind = ItemKind.BILL,
            frequency = RecurrenceFrequency.ONE_TIME,
            startDateEpochDay = LocalDate.of(2026, 11, 20).toEpochDay(),
            paycheckSplitCount = 1
        )

        val plan = PaycheckPlanner.buildMonthlyPlan(
            selectedMonth = ym,
            items = listOf(payroll, bigBill),
            records = emptyList(),
            goals = emptyList(),
            goalContributions = emptyList(),
            accounts = emptyList(),
            today = LocalDate.of(2026, 11, 1)
        )

        val allocs = plan.buckets.flatMap { it.billAllocations }
            .filter { it.billOccurrence.item.title == "Annual Property Tax" }
        assertEquals(1, allocs.size)
        assertEquals(140_000L, allocs.first().allocatedAmountCents)
        assertFalse(allocs.first().isSplit)
    }

    @Test
    fun spendableCashCushion_evaluatesUncoveredEarlyBillsAndExcludesNonSpendableAccounts() {
        val ym = YearMonth.of(2026, 11)
        // Payroll starts mid-November, so Nov 2 bills have no preceding paycheck
        val payroll = biweeklyPayroll(amountCents = 200_000L, start = LocalDate.of(2026, 11, 13))
        val earlyHoa = BudgetItemEntity(
            id = 5L,
            title = "Early HOA Fee",
            amountCents = 35_000L,
            kind = ItemKind.BILL,
            frequency = RecurrenceFrequency.ONE_TIME,
            startDateEpochDay = LocalDate.of(2026, 11, 2).toEpochDay()
        )
        val checking = BankAccountEntity(
            id = 1L,
            name = "Main Checking",
            type = BankAccountType.CHECKING,
            balanceCents = 50_000L
        )

        val coveredPlan = PaycheckPlanner.buildMonthlyPlan(
            selectedMonth = ym,
            items = listOf(payroll, earlyHoa),
            records = emptyList(),
            goals = emptyList(),
            goalContributions = emptyList(),
            accounts = listOf(checking),
            today = LocalDate.of(2026, 11, 1)
        )
        assertEquals(1, coveredPlan.uncoveredBills.size)
        assertEquals(35_000L, coveredPlan.uncoveredTotalCents)
        assertTrue(coveredPlan.checkingCoversUncovered)

        // Large non-spendable balances (Savings, Investment, Retirement, HSA) must NOT count as spendable cash cushion
        val earlyRent = earlyHoa.copy(title = "Early Rent", amountCents = 100_000L)
        val mixedAccounts = listOf(
            BankAccountEntity(id = 1L, name = "Checking", type = BankAccountType.CHECKING, balanceCents = 40_000L),
            BankAccountEntity(id = 2L, name = "Cash Wallet", type = BankAccountType.CASH, balanceCents = 20_000L),
            BankAccountEntity(id = 3L, name = "HYSA", type = BankAccountType.SAVINGS, balanceCents = 500_000L),
            BankAccountEntity(id = 4L, name = "Brokerage", type = BankAccountType.INVESTMENT, balanceCents = 5_000_000L),
            BankAccountEntity(id = 5L, name = "401k", type = BankAccountType.RETIREMENT, balanceCents = 10_000_000L),
            BankAccountEntity(id = 6L, name = "HSA", type = BankAccountType.HSA, balanceCents = 300_000L)
        )
        val uncoveredPlan = PaycheckPlanner.buildMonthlyPlan(
            selectedMonth = ym,
            items = listOf(payroll, earlyRent),
            records = emptyList(),
            goals = emptyList(),
            goalContributions = emptyList(),
            accounts = mixedAccounts,
            today = LocalDate.of(2026, 11, 1)
        )
        assertEquals(60_000L, uncoveredPlan.totalCheckingCents)
        assertFalse(uncoveredPlan.checkingCoversUncovered)
    }

    @Test
    fun multiMonthSavingsGoal_computesExactSuggestedPerCheckAndTracksSavedToggle() {
        val ym = YearMonth.of(2026, 11)
        val payroll = biweeklyPayroll(amountCents = 250_000L, start = LocalDate.of(2026, 11, 6))
        // From Nov 1, 2026 to Feb 28, 2027, bi-weekly Fridays starting Nov 6:
        // Nov 6, Nov 20, Dec 4, Dec 18, Jan 1, Jan 15, Jan 29, Feb 12, Feb 26 = 9 paychecks
        val goal = SavingsGoalEntity(
            id = 10L,
            name = "Spring Vacation",
            targetAmountCents = 180_000L, // $1,800
            savedAmountCents = 0L,
            targetDateEpochDay = LocalDate.of(2027, 2, 28).toEpochDay(),
            includeInPaycheckPlan = true
        )

        val summary = PaycheckPlanner.computeGoalSummary(
            goal = goal,
            items = listOf(payroll),
            records = emptyList(),
            contributions = emptyList(),
            fromDate = LocalDate.of(2026, 11, 1)
        )

        assertEquals(9, summary.paychecksUntilGoal)
        assertEquals(20_000L, summary.suggestedPerCheckCents) // $200.00 / check
        assertEquals(4, summary.monthsUntilGoal)

        // Now mark the first paycheck (Nov 6) as saved
        val firstKey = "1_${LocalDate.of(2026, 11, 6).toEpochDay()}"
        val savedContribution = GoalContributionEntity(
            id = 1L,
            goalId = 10L,
            amountCents = 20_000L,
            dateEpochDay = LocalDate.of(2026, 11, 6).toEpochDay(),
            paycheckKey = firstKey
        )
        val updatedGoal = goal.copy(savedAmountCents = 20_000L)

        val plan = PaycheckPlanner.buildMonthlyPlan(
            selectedMonth = ym,
            items = listOf(payroll),
            records = emptyList(),
            goals = listOf(updatedGoal),
            goalContributions = listOf(savedContribution),
            accounts = emptyList(),
            today = LocalDate.of(2026, 11, 1)
        )

        assertEquals(2, plan.buckets.size)
        val nov6Goal = plan.buckets[0].goalAllocations.single()
        val nov20Goal = plan.buckets[1].goalAllocations.single()

        assertTrue(nov6Goal.isSavedForPaycheck)
        assertEquals(20_000L, nov6Goal.suggestedAmountCents)

        assertFalse(nov20Goal.isSavedForPaycheck)
        assertEquals(20_000L, nov20Goal.suggestedAmountCents)
        assertEquals(8, nov20Goal.paychecksRemaining)
    }

    @Test
    fun manualGoal_withoutAutoBudgeting_hasZeroSuggestedSavingsAndExcludedFromPaycheckPlan() {
        val ym = YearMonth.of(2026, 11)
        val payroll = biweeklyPayroll(amountCents = 200_000L)
        val manualGoal = SavingsGoalEntity(
            id = 20L,
            name = "New Headphones",
            targetAmountCents = 25_000L,
            savedAmountCents = 5_000L,
            targetDateEpochDay = LocalDate.of(2026, 10, 1).toEpochDay(), // Even if past, manual goal is not past due
            includeInPaycheckPlan = false
        )

        val summary = PaycheckPlanner.computeGoalSummary(
            goal = manualGoal,
            items = listOf(payroll),
            records = emptyList(),
            contributions = emptyList(),
            fromDate = LocalDate.of(2026, 11, 1)
        )

        assertEquals(0L, summary.suggestedPerCheckCents)
        assertEquals(0L, summary.suggestedPerMonthCents)
        assertEquals(0, summary.paychecksUntilGoal)
        assertFalse(summary.isPastDue)
        assertEquals(20_000L, summary.remainingCents)

        val plan = PaycheckPlanner.buildMonthlyPlan(
            selectedMonth = ym,
            items = listOf(payroll),
            records = emptyList(),
            goals = listOf(manualGoal),
            goalContributions = emptyList(),
            accounts = emptyList(),
            today = LocalDate.of(2026, 11, 1)
        )

        assertTrue(plan.buckets.all { it.goalAllocations.isEmpty() })
        assertEquals(1, plan.goalSummaries.size)
        assertEquals(0L, plan.goalSummaries.single().suggestedPerCheckCents)
    }

    @Test
    fun paycheckCap_triggersAutoSplitToPreserveBreathingRoom() {
        val ym = YearMonth.of(2026, 11)
        val payroll = biweeklyPayroll(amountCents = 200_000L) // Nov 13 & Nov 27; 90% cap = $1,800
        val rent = BudgetItemEntity(
            id = 2L,
            title = "Rent",
            amountCents = 190_000L, // $1,900 fits in $2,000 at 100%, but exceeds $1,800 cap at 90%
            kind = ItemKind.BILL,
            frequency = RecurrenceFrequency.MONTHLY,
            scheduleMode = MonthlyScheduleMode.DAY_OF_MONTH,
            dayOfMonth = 1,
            startDateEpochDay = LocalDate.of(2026, 9, 1).toEpochDay(),
            paycheckSplitCount = 0
        )

        val plan = PaycheckPlanner.buildMonthlyPlan(
            selectedMonth = ym,
            items = listOf(payroll, rent),
            records = emptyList(),
            goals = emptyList(),
            goalContributions = emptyList(),
            accounts = emptyList(),
            maxAllocationPercent = 90,
            today = LocalDate.of(2026, 11, 1)
        )

        assertEquals(90, plan.maxAllocationPercent)
        assertEquals(2, plan.buckets.size)
        // Dec 1 Rent should auto-split across Nov 13 and Nov 27 ($950 each) to stay under the $1,800 cap
        val decRentShares = plan.buckets.flatMap { it.billAllocations }
            .filter { it.billOccurrence.item.title == "Rent" && it.billOccurrence.date == LocalDate.of(2026, 12, 1) }
        assertEquals(2, decRentShares.size)
        assertTrue(decRentShares.all { it.isSplit })
        assertTrue(decRentShares[0].isSaveAside)
        assertFalse(decRentShares[1].isSaveAside)
        assertEquals(190_000L, decRentShares.sumOf { it.allocatedAmountCents })
        assertEquals(180_000L, plan.buckets[0].maxBudgetableCents)
        assertEquals(20_000L, plan.buckets[0].breathingRoomTargetCents)
    }

    @Test
    fun paycheckCap_forcedNoSplitBillClampsSurplusToZeroWithoutNegativeAllocations() {
        val ym = YearMonth.of(2026, 11)
        val payroll = biweeklyPayroll(amountCents = 200_000L) // Nov 13 & Nov 27; 90% cap = $1,800
        val rent = BudgetItemEntity(
            id = 2L,
            title = "Rent",
            amountCents = 190_000L,
            kind = ItemKind.BILL,
            frequency = RecurrenceFrequency.MONTHLY,
            scheduleMode = MonthlyScheduleMode.DAY_OF_MONTH,
            dayOfMonth = 1,
            startDateEpochDay = LocalDate.of(2026, 9, 1).toEpochDay(),
            paycheckSplitCount = 1 // Forced No-Split
        )
        val priorityDebt = DebtEntity(
            id = 10L,
            name = "Visa",
            originalBalanceCents = 300_000L,
            currentBalanceCents = 300_000L,
            aprBasisPoints = 2299,
            priorityRank = 1
        )
        val goal = SavingsGoalEntity(
            id = 5L,
            name = "Trip",
            targetAmountCents = 200_000L,
            savedAmountCents = 0L,
            targetDateEpochDay = LocalDate.of(2027, 2, 1).toEpochDay(),
            includeInPaycheckPlan = true
        )

        val plan = PaycheckPlanner.buildMonthlyPlan(
            selectedMonth = ym,
            items = listOf(payroll, rent),
            records = emptyList(),
            goals = listOf(goal),
            goalContributions = emptyList(),
            accounts = emptyList(),
            debts = listOf(priorityDebt),
            maxAllocationPercent = 90,
            today = LocalDate.of(2026, 11, 1)
        )

        // Nov 27 carries forced $1,900 rent (> $1,800 cap), so no goals or priority debt extra can be added on Nov 27
        val nov27 = plan.buckets[1]
        assertEquals(190_000L, nov27.totalBillsCents)
        assertTrue(nov27.goalAllocations.isEmpty())
        assertTrue(nov27.priorityDebtAllocations.isEmpty())
        assertEquals(10_000L, nov27.leftoverAfterGoalsCents)
    }

    @Test
    fun paycheckCap_capsGoalSuggestedAmountAtRemainingBreathingRoom() {
        val ym = YearMonth.of(2026, 11)
        val payroll = biweeklyPayroll(amountCents = 200_000L, start = LocalDate.of(2026, 11, 6)) // Nov 6 & Nov 20; 90% cap = $1,800
        val bill = BudgetItemEntity(
            id = 2L,
            title = "Car Payment",
            amountCents = 150_000L,
            kind = ItemKind.BILL,
            frequency = RecurrenceFrequency.ONE_TIME,
            startDateEpochDay = LocalDate.of(2026, 11, 10).toEpochDay(),
            paycheckSplitCount = 1
        )
        // Goal needs $1,200 across 2 checks = $600/check, but Nov 6 only has $300 remaining under the $1,800 cap
        val goal = SavingsGoalEntity(
            id = 5L,
            name = "Holiday Fund",
            targetAmountCents = 120_000L,
            savedAmountCents = 0L,
            targetDateEpochDay = LocalDate.of(2026, 11, 30).toEpochDay(),
            includeInPaycheckPlan = true
        )

        val plan = PaycheckPlanner.buildMonthlyPlan(
            selectedMonth = ym,
            items = listOf(payroll, bill),
            records = emptyList(),
            goals = listOf(goal),
            goalContributions = emptyList(),
            accounts = emptyList(),
            maxAllocationPercent = 90,
            today = LocalDate.of(2026, 11, 1)
        )

        val nov6 = plan.buckets[0]
        assertEquals(150_000L, nov6.totalBillsCents)
        assertEquals(30_000L, nov6.goalAllocations.single().suggestedAmountCents)
        assertEquals(180_000L, nov6.totalAllocatedCents)
        assertEquals(20_000L, nov6.leftoverAfterGoalsCents) // Preserves 10% breathing room
    }

    @Test
    fun priorityDebtAllocations_rollOverFromRank1ToRank2WithinSingleCheckAndAcrossChecks() {
        val ym = YearMonth.of(2026, 11)
        val payroll = biweeklyPayroll(amountCents = 100_000L, start = LocalDate.of(2026, 11, 6)) // Nov 6 & Nov 20; 90% cap = $900
        val bill = BudgetItemEntity(
            id = 2L,
            title = "Utilities",
            amountCents = 50_000L,
            kind = ItemKind.BILL,
            frequency = RecurrenceFrequency.WEEKLY,
            interval = 2,
            dayOfWeek = DayOfWeek.MONDAY.value,
            startDateEpochDay = LocalDate.of(2026, 11, 9).toEpochDay(),
            paycheckSplitCount = 1
        ) // $500 bill on each check -> $400 surplus under $900 cap per check
        val rank1 = DebtEntity(
            id = 10L,
            name = "Small Store Card",
            originalBalanceCents = 15_000L,
            currentBalanceCents = 15_000L, // $150 remaining
            aprBasisPoints = 2899,
            priorityRank = 1
        )
        val rank2 = DebtEntity(
            id = 11L,
            name = "Main Visa",
            originalBalanceCents = 50_000L,
            currentBalanceCents = 50_000L, // $500 remaining
            aprBasisPoints = 2299,
            priorityRank = 2
        )

        val plan = PaycheckPlanner.buildMonthlyPlan(
            selectedMonth = ym,
            items = listOf(payroll, bill),
            records = emptyList(),
            goals = emptyList(),
            goalContributions = emptyList(),
            accounts = emptyList(),
            debts = listOf(rank2, rank1), // Intentionally passed out of rank order
            maxAllocationPercent = 90,
            today = LocalDate.of(2026, 11, 1)
        )

        // Check 1 ($400 surplus): #1 gets $150 (paid off), #2 gets $250
        val check1Allocs = plan.buckets[0].priorityDebtAllocations
        assertEquals(2, check1Allocs.size)
        assertEquals(10L, check1Allocs[0].debt.id)
        assertEquals(15_000L, check1Allocs[0].suggestedAmountCents)
        assertEquals(11L, check1Allocs[1].debt.id)
        assertEquals(25_000L, check1Allocs[1].suggestedAmountCents)

        // Check 2 ($400 surplus): #1 is already projected paid off, #2 gets remaining $250
        val check2Allocs = plan.buckets[1].priorityDebtAllocations
        assertEquals(1, check2Allocs.size)
        assertEquals(11L, check2Allocs[0].debt.id)
        assertEquals(25_000L, check2Allocs[0].suggestedAmountCents)
    }

    @Test
    fun surplusAllocationOrder_switchesBetweenGoalsFirstAndPriorityDebtsFirst() {
        val ym = YearMonth.of(2026, 11)
        val payroll = biweeklyPayroll(amountCents = 100_000L, start = LocalDate.of(2026, 11, 6)) // 90% cap = $900
        val bill = BudgetItemEntity(
            id = 2L,
            title = "Rent",
            amountCents = 70_000L,
            kind = ItemKind.BILL,
            frequency = RecurrenceFrequency.ONE_TIME,
            startDateEpochDay = LocalDate.of(2026, 11, 10).toEpochDay(),
            paycheckSplitCount = 1
        ) // $200 remaining room on Nov 6
        val goal = SavingsGoalEntity(
            id = 5L,
            name = "Emergency",
            targetAmountCents = 30_000L,
            savedAmountCents = 0L,
            targetDateEpochDay = LocalDate.of(2026, 11, 30).toEpochDay(), // $150/check
            includeInPaycheckPlan = true
        )
        val debt = DebtEntity(
            id = 10L,
            name = "Visa",
            originalBalanceCents = 200_000L,
            currentBalanceCents = 200_000L,
            aprBasisPoints = 2499,
            priorityRank = 1
        )

        val goalsFirst = PaycheckPlanner.buildMonthlyPlan(
            selectedMonth = ym,
            items = listOf(payroll, bill),
            records = emptyList(),
            goals = listOf(goal),
            goalContributions = emptyList(),
            accounts = emptyList(),
            debts = listOf(debt),
            maxAllocationPercent = 90,
            surplusAllocationOrder = SurplusAllocationOrder.GOALS_FIRST,
            today = LocalDate.of(2026, 11, 1)
        )
        assertEquals(15_000L, goalsFirst.buckets[0].goalAllocations.single().suggestedAmountCents)
        assertEquals(5_000L, goalsFirst.buckets[0].priorityDebtAllocations.single().suggestedAmountCents)

        val debtsFirst = PaycheckPlanner.buildMonthlyPlan(
            selectedMonth = ym,
            items = listOf(payroll, bill),
            records = emptyList(),
            goals = listOf(goal),
            goalContributions = emptyList(),
            accounts = emptyList(),
            debts = listOf(debt),
            maxAllocationPercent = 90,
            surplusAllocationOrder = SurplusAllocationOrder.PRIORITY_DEBTS_FIRST,
            today = LocalDate.of(2026, 11, 1)
        )
        assertEquals(20_000L, debtsFirst.buckets[0].priorityDebtAllocations.single().suggestedAmountCents)
        assertTrue(debtsFirst.buckets[0].goalAllocations.isEmpty())
    }

    @Test
    fun priorityDebtAllocations_tracksPaidPaymentEntityAndCountsAgainstCap() {
        val ym = YearMonth.of(2026, 11)
        val payroll = biweeklyPayroll(amountCents = 100_000L, start = LocalDate.of(2026, 11, 6)) // 90% cap = $900
        val nov6Key = "1_${LocalDate.of(2026, 11, 6).toEpochDay()}"
        val rank1 = DebtEntity(
            id = 10L,
            name = "Card 1",
            originalBalanceCents = 100_000L,
            currentBalanceCents = 70_000L,
            aprBasisPoints = 2499,
            priorityRank = 1
        )
        val paidRecord = PaycheckDebtPaymentEntity(
            id = 1L,
            debtId = 10L,
            paycheckKey = nov6Key,
            amountCents = 30_000L,
            dateEpochDay = LocalDate.of(2026, 11, 6).toEpochDay()
        )
        val goal = SavingsGoalEntity(
            id = 5L,
            name = "Vacation",
            targetAmountCents = 160_000L,
            savedAmountCents = 0L,
            targetDateEpochDay = LocalDate.of(2026, 11, 30).toEpochDay(), // $800/check requested, but only $600 room left after $300 paid debt!
            includeInPaycheckPlan = true
        )

        val plan = PaycheckPlanner.buildMonthlyPlan(
            selectedMonth = ym,
            items = listOf(payroll),
            records = emptyList(),
            goals = listOf(goal),
            goalContributions = emptyList(),
            accounts = emptyList(),
            debts = listOf(rank1),
            paycheckDebtPayments = listOf(paidRecord),
            maxAllocationPercent = 90,
            surplusAllocationOrder = SurplusAllocationOrder.GOALS_FIRST,
            today = LocalDate.of(2026, 11, 1)
        )

        val nov6 = plan.buckets[0]
        val debtAlloc = nov6.priorityDebtAllocations.single()
        assertTrue(debtAlloc.isPaidForPaycheck)
        assertEquals(30_000L, debtAlloc.suggestedAmountCents)
        assertEquals(60_000L, nov6.goalAllocations.single().suggestedAmountCents)
        assertEquals(90_000L, nov6.totalAllocatedCents)
    }

    @Test
    fun delayToNextPaycheck_advancesCurrentSaveAsidePastDueAndNoPaycheckFallback() {
        val payroll = biweeklyPayroll(amountCents = 200_000L, start = LocalDate.of(2026, 10, 9)) // Oct 9, Oct 23, Nov 6, Nov 20, Dec 4
        val electric = TestFixtures.monthlyBill(id = 2L, title = "Electric", amountCents = 15_000L, dayOfMonth = 12, start = LocalDate.of(2026, 10, 1))
        val items = listOf(payroll, electric)
        val today = LocalDate.of(2026, 11, 8)

        // 1. Current unpaid bill due Nov 12 (assigned to Nov 6 check) -> next check is Nov 20, date advances to Nov 20
        val novElectric = RecurrenceCalculator.generateOccurrencesForMonth(items, emptyList(), YearMonth.of(2026, 11))
            .first { it.item.id == 2L }
        val resCurrent = PaycheckPlanner.resolveDelayToNextPaycheck(
            occurrence = novElectric,
            items = items,
            records = emptyList(),
            today = today
        )
        assertEquals(LocalDate.of(2026, 11, 20), resCurrent.targetPaycheck?.date)
        assertEquals(LocalDate.of(2026, 11, 20), resCurrent.targetEffectiveDate)
        assertEquals(LocalDate.of(2026, 11, 20), resCurrent.targetMinPaycheckDate)

        // 2. Past-due bill from Oct 12 (today is Nov 8) -> skips already-passed Oct 23 and Nov 6 checks, lands on Nov 20 (>= today)
        val octElectric = RecurrenceCalculator.generateOccurrencesForMonth(items, emptyList(), YearMonth.of(2026, 10))
            .first { it.item.id == 2L }
        val resPastDue = PaycheckPlanner.resolveDelayToNextPaycheck(
            occurrence = octElectric,
            items = items,
            records = emptyList(),
            today = today
        )
        assertEquals(LocalDate.of(2026, 11, 20), resPastDue.targetPaycheck?.date)
        assertEquals(LocalDate.of(2026, 11, 20), resPastDue.targetEffectiveDate)
        assertEquals(LocalDate.of(2026, 11, 20), resPastDue.targetMinPaycheckDate)

        // 3. Save-aside bill due Dec 12 explicitly delayed from Nov 20 check -> moves to Dec 4 check while keeping Dec 12 due date
        val decElectric = RecurrenceCalculator.generateOccurrencesForMonth(items, emptyList(), YearMonth.of(2026, 12))
            .first { it.item.id == 2L }
        val resSaveAside = PaycheckPlanner.resolveDelayToNextPaycheck(
            occurrence = decElectric,
            fromPaycheckDate = LocalDate.of(2026, 11, 20),
            items = items,
            records = emptyList(),
            today = today
        )
        assertEquals(LocalDate.of(2026, 12, 4), resSaveAside.targetPaycheck?.date)
        assertEquals(LocalDate.of(2026, 12, 12), resSaveAside.targetEffectiveDate) // Due date preserved since Dec 4 <= Dec 12
        assertEquals(LocalDate.of(2026, 12, 4), resSaveAside.targetMinPaycheckDate)

        // 4. No-paycheck fallback -> shifts due date +7 days with null targetMinPaycheckDate
        val resFallback = PaycheckPlanner.resolveDelayToNextPaycheck(
            occurrence = novElectric,
            items = listOf(electric),
            records = emptyList(),
            today = today
        )
        assertEquals(LocalDate.of(2026, 11, 19), resFallback.targetEffectiveDate)
        assertNull(resFallback.targetPaycheck)
        assertNull(resFallback.targetMinPaycheckDate)
    }

    @Test
    fun delayToSpecificPaycheck_respectsMinPaycheckDateAndPreventsAutoSplitBounceBack() {
        val ym = YearMonth.of(2026, 11)
        val today = LocalDate.of(2026, 11, 1)
        val payroll = biweeklyPayroll(amountCents = 200_000L, start = LocalDate.of(2026, 11, 6)) // Nov 6, Nov 20, Dec 4
        // Large $1,900 bill due Nov 25 exceeds Nov 20 check's 90% cap ($1,800), so normally Auto-Split spills $100 back onto Nov 6.
        // Delaying it to Nov 20 sets minPaycheckDate = Nov 20, which MUST prevent Auto-Split from bouncing shares back onto Nov 6!
        val bigBill = TestFixtures.monthlyBill(
            id = 2L,
            title = "Big Rent",
            amountCents = 190_000L,
            dayOfMonth = 25,
            start = LocalDate.of(2026, 11, 1),
            paycheckSplitCount = 0
        )

        val upcoming = PaycheckPlanner.listUpcomingPaycheckTargets(
            items = listOf(payroll, bigBill),
            records = emptyList(),
            fromDate = today,
            maxCount = 3
        )
        assertEquals(
            listOf(LocalDate.of(2026, 11, 6), LocalDate.of(2026, 11, 20), LocalDate.of(2026, 12, 4)),
            upcoming.map { it.date }
        )

        val occ = RecurrenceCalculator.generateOccurrencesForMonth(listOf(payroll, bigBill), emptyList(), ym)
            .first { it.item.id == 2L }
        val nov20Check = upcoming.first { it.date == LocalDate.of(2026, 11, 20) }
        val resolution = PaycheckPlanner.resolveDelayToPaycheck(occ, nov20Check)
        assertEquals(LocalDate.of(2026, 11, 25), resolution.targetEffectiveDate) // Preserved since Nov 20 <= Nov 25
        assertEquals(LocalDate.of(2026, 11, 20), resolution.targetMinPaycheckDate)

        val delayedRecord = TestFixtures.occurrenceRecord(
            id = 1L,
            budgetItemId = 2L,
            scheduledDate = LocalDate.of(2026, 11, 25),
            actualAmountCents = 190_000L,
            overrideDate = resolution.targetEffectiveDate.takeIf { it != occ.scheduledDate },
            minPaycheckDate = resolution.targetMinPaycheckDate
        )

        val plan = PaycheckPlanner.buildMonthlyPlan(
            selectedMonth = ym,
            items = listOf(payroll, bigBill),
            records = listOf(delayedRecord),
            goals = emptyList(),
            goalContributions = emptyList(),
            accounts = emptyList(),
            maxAllocationPercent = 90,
            today = today
        )

        val nov6 = plan.buckets.first { it.paycheckOccurrence.date == LocalDate.of(2026, 11, 6) }
        val nov20 = plan.buckets.first { it.paycheckOccurrence.date == LocalDate.of(2026, 11, 20) }
        assertTrue(
            "Nov 6 must NOT receive any bounced Auto-Split share of Big Rent",
            nov6.billAllocations.none { it.billOccurrence.item.id == 2L }
        )
        assertEquals(
            190_000L,
            nov20.billAllocations.filter { it.billOccurrence.item.id == 2L }.sumOf { it.allocatedAmountCents }
        )
    }

    @Test
    fun twoOccurrencesOfSameItemRescheduledToSameDate_stayDistinctInPaycheckPlan() {
        val ym = YearMonth.of(2026, 11)
        val payroll = biweeklyPayroll(amountCents = 250_000L, start = LocalDate.of(2026, 11, 6))
        val electric = TestFixtures.monthlyBill(id = 2L, title = "Electric", amountCents = 15_000L, dayOfMonth = 15, start = LocalDate.of(2026, 10, 1))
        // Oct 15 Electric delayed onto Nov 15 (same effective date as Nov 15 Electric!)
        val delayedOct = TestFixtures.occurrenceRecord(
            id = 1L,
            budgetItemId = 2L,
            scheduledDate = LocalDate.of(2026, 10, 15),
            actualAmountCents = 15_000L,
            overrideDate = LocalDate.of(2026, 11, 15),
            minPaycheckDate = LocalDate.of(2026, 11, 6)
        )

        val plan = PaycheckPlanner.buildMonthlyPlan(
            selectedMonth = ym,
            items = listOf(payroll, electric),
            records = listOf(delayedOct),
            goals = emptyList(),
            goalContributions = emptyList(),
            accounts = emptyList(),
            maxAllocationPercent = 90,
            today = LocalDate.of(2026, 11, 1)
        )

        val nov6ElectricBills = plan.buckets.first { it.paycheckOccurrence.date == LocalDate.of(2026, 11, 6) }
            .billAllocations.filter { it.billOccurrence.item.id == 2L }
        assertEquals(2, nov6ElectricBills.size)
        assertEquals(30_000L, nov6ElectricBills.sumOf { it.allocatedAmountCents })
    }

    @Test
    fun zeroBalanceDebt_evenWithMinimumPayment_hasNoScheduledPaymentInPaycheckPlan() {
        val ym = YearMonth.of(2026, 11)
        val payroll = biweeklyPayroll(amountCents = 200_000L)
        val zeroCard = DebtEntity(
            id = 50L,
            name = "Paid Off Visa",
            originalBalanceCents = 0L,
            currentBalanceCents = 0L,
            minimumPaymentCents = 5_000L,
            dueDayOfMonth = 15
        )
        val activeCard = DebtEntity(
            id = 51L,
            name = "Active Visa",
            originalBalanceCents = 0L,
            currentBalanceCents = 100_000L,
            minimumPaymentCents = 4_000L,
            dueDayOfMonth = 15
        )
        val zeroCardBill = TestFixtures.monthlyBill(
            id = 10L,
            title = "Paid Off Visa Payment",
            amountCents = 5_000L,
            dayOfMonth = 15,
            start = LocalDate.of(2026, 10, 1),
            kind = ItemKind.DEBT_PAYMENT,
            linkedDebtId = zeroCard.id
        )
        val activeCardBill = TestFixtures.monthlyBill(
            id = 11L,
            title = "Active Visa Payment",
            amountCents = 4_000L,
            dayOfMonth = 15,
            start = LocalDate.of(2026, 10, 1),
            kind = ItemKind.DEBT_PAYMENT,
            linkedDebtId = activeCard.id
        )

        val plan = PaycheckPlanner.buildMonthlyPlan(
            selectedMonth = ym,
            items = listOf(payroll, zeroCardBill, activeCardBill),
            records = emptyList(),
            goals = emptyList(),
            goalContributions = emptyList(),
            accounts = emptyList(),
            debts = listOf(zeroCard, activeCard),
            today = LocalDate.of(2026, 11, 1)
        )

        val allPlannedItemIds = plan.buckets.flatMap { it.billAllocations }.map { it.billOccurrence.item.id }
        assertFalse(zeroCardBill.id in allPlannedItemIds)
        assertTrue(activeCardBill.id in allPlannedItemIds)
        assertTrue(plan.uncoveredBills.none { it.item.id == zeroCardBill.id })
    }

    @Test
    fun autoSplit_movesSmallerBillFullyToPreviousCheck_whenMoreThanOneItemWouldSplit() {
        val ym = YearMonth.of(2026, 11)
        // Nov 13 ($2,000) & Nov 27 ($2,000)
        val payroll = biweeklyPayroll(amountCents = 200_000L, start = LocalDate.of(2026, 11, 13))
        val bill900 = BudgetItemEntity(
            id = 2L,
            title = "Auto Loan",
            amountCents = 90_000L,
            kind = ItemKind.BILL,
            frequency = RecurrenceFrequency.ONE_TIME,
            startDateEpochDay = LocalDate.of(2026, 11, 28).toEpochDay(),
            paycheckSplitCount = 0
        )
        val bill1200 = BudgetItemEntity(
            id = 3L,
            title = "Daycare",
            amountCents = 120_000L,
            kind = ItemKind.BILL,
            frequency = RecurrenceFrequency.ONE_TIME,
            startDateEpochDay = LocalDate.of(2026, 11, 29).toEpochDay(),
            paycheckSplitCount = 0
        )
        val bill1300 = BudgetItemEntity(
            id = 4L,
            title = "Rent",
            amountCents = 130_000L,
            kind = ItemKind.BILL,
            frequency = RecurrenceFrequency.ONE_TIME,
            startDateEpochDay = LocalDate.of(2026, 11, 30).toEpochDay(),
            paycheckSplitCount = 0
        )

        val plan = PaycheckPlanner.buildMonthlyPlan(
            selectedMonth = ym,
            items = listOf(payroll, bill900, bill1200, bill1300),
            records = emptyList(),
            goals = emptyList(),
            goalContributions = emptyList(),
            accounts = emptyList(),
            today = LocalDate.of(2026, 11, 1)
        )

        val allAllocs = plan.buckets.flatMap { it.billAllocations }
        val splitBillIds = allAllocs.filter { it.isSplit }.map { it.billOccurrence.item.id }.distinct()
        assertEquals("At most 1 bill should be split between Nov 13 and Nov 27", 1, splitBillIds.size)

        // Smaller payment ($900 Auto Loan) moves 100% in full onto Nov 13 as a save-aside
        val nov13 = plan.buckets[0]
        val autoLoanAllocs = allAllocs.filter { it.billOccurrence.item.id == bill900.id }
        assertEquals(1, autoLoanAllocs.size)
        assertFalse(autoLoanAllocs.single().isSplit)
        assertTrue(autoLoanAllocs.single().isSaveAside)
        assertTrue(nov13.billAllocations.any { it.billOccurrence.item.id == bill900.id && it.allocatedAmountCents == 90_000L })

        // Neither check is overdrawn
        assertTrue(plan.buckets.all { it.leftoverAfterGoalsCents >= 0L })
        assertEquals(340_000L, allAllocs.sumOf { it.allocatedAmountCents })
    }

    @Test
    fun autoSplit_eliminatesAllSplitsByMovingSmallerBillsFullyToPreviousCheck() {
        val ym = YearMonth.of(2026, 11)
        // Nov 13 ($1,800) & Nov 27 ($1,800)
        val payroll = biweeklyPayroll(amountCents = 180_000L, start = LocalDate.of(2026, 11, 13))
        val bills = listOf(60_000L, 70_000L, 80_000L, 90_000L).mapIndexed { idx, amt ->
            BudgetItemEntity(
                id = (idx + 2).toLong(),
                title = "Bill ${idx + 1}",
                amountCents = amt,
                kind = ItemKind.BILL,
                frequency = RecurrenceFrequency.ONE_TIME,
                startDateEpochDay = LocalDate.of(2026, 11, 28 + (idx % 3)).toEpochDay(),
                paycheckSplitCount = 0
            )
        }

        val plan = PaycheckPlanner.buildMonthlyPlan(
            selectedMonth = ym,
            items = listOf(payroll) + bills,
            records = emptyList(),
            goals = emptyList(),
            goalContributions = emptyList(),
            accounts = emptyList(),
            today = LocalDate.of(2026, 11, 1)
        )

        val allAllocs = plan.buckets.flatMap { it.billAllocations }
        // Without consolidation, $800 and $900 would both split (2 splits).
        // Moving $600 & $700 in full to Nov 13 leaves $800 + $900 = $1,700 on Nov 27 -> 0 splits!
        assertEquals(0, allAllocs.count { it.isSplit })
        assertEquals(300_000L, allAllocs.sumOf { it.allocatedAmountCents })
        assertTrue(plan.buckets.all { it.leftoverAfterGoalsCents >= 0L })
    }

    @Test
    fun autoSplit_withExistingExplicitSplit_movesSmallerAutoBillFullyToAvoidSecondSplit() {
        val ym = YearMonth.of(2026, 11)
        val payroll = biweeklyPayroll(amountCents = 200_000L, start = LocalDate.of(2026, 11, 13))
        val explicitRent = BudgetItemEntity(
            id = 2L,
            title = "Rent",
            amountCents = 150_000L,
            kind = ItemKind.BILL,
            frequency = RecurrenceFrequency.ONE_TIME,
            startDateEpochDay = LocalDate.of(2026, 11, 30).toEpochDay(),
            paycheckSplitCount = 2 // Explicit 50/50 split: $750 Nov 13 + $750 Nov 27 ($1,250 left on each)
        )
        val smallBill = BudgetItemEntity(
            id = 3L,
            title = "Insurance",
            amountCents = 50_000L,
            kind = ItemKind.BILL,
            frequency = RecurrenceFrequency.ONE_TIME,
            startDateEpochDay = LocalDate.of(2026, 11, 28).toEpochDay(),
            paycheckSplitCount = 0
        )
        val largerBill = BudgetItemEntity(
            id = 4L,
            title = "Car Note",
            amountCents = 90_000L,
            kind = ItemKind.BILL,
            frequency = RecurrenceFrequency.ONE_TIME,
            startDateEpochDay = LocalDate.of(2026, 11, 29).toEpochDay(),
            paycheckSplitCount = 0
        )

        val plan = PaycheckPlanner.buildMonthlyPlan(
            selectedMonth = ym,
            items = listOf(payroll, explicitRent, smallBill, largerBill),
            records = emptyList(),
            goals = emptyList(),
            goalContributions = emptyList(),
            accounts = emptyList(),
            today = LocalDate.of(2026, 11, 1)
        )

        val allAllocs = plan.buckets.flatMap { it.billAllocations }
        val splitBillIds = allAllocs.filter { it.isSplit }.map { it.billOccurrence.item.id }.distinct()
        assertEquals("Only explicit Rent should be split", listOf(explicitRent.id), splitBillIds)

        // Smaller $500 Insurance moves fully to Nov 13; $900 Car Note stays whole on Nov 27
        val nov13 = plan.buckets[0]
        val nov27 = plan.buckets[1]
        assertTrue(nov13.billAllocations.any { it.billOccurrence.item.id == smallBill.id && !it.isSplit && it.isSaveAside })
        assertTrue(nov27.billAllocations.any { it.billOccurrence.item.id == largerBill.id && !it.isSplit })
        assertTrue(plan.buckets.all { it.leftoverAfterGoalsCents >= 0L })
    }
}
