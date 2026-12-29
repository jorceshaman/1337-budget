package com.danielsapps.budget1337

import com.danielsapps.budget1337.data.local.BudgetItemEntity
import com.danielsapps.budget1337.data.local.DebtEntity
import com.danielsapps.budget1337.data.local.DebtPromoEntity
import com.danielsapps.budget1337.data.model.DebtAccountType
import com.danielsapps.budget1337.data.model.ItemKind
import com.danielsapps.budget1337.data.model.RecurrenceFrequency
import com.danielsapps.budget1337.domain.DebtInterestEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth

class DebtInterestEngineTest {

    @Test
    fun calculateDebtMonthlyInterest_usesTypeStandardAccrualAndCarvesOutActiveZeroPercentPromos() {
        // Boundary checks
        assertEquals(0L, DebtInterestEngine.calculateMonthlyInterestCents(0L, 2400))
        assertEquals(0L, DebtInterestEngine.calculateMonthlyInterestCents(100_000L, 0))

        // Credit Card: daily compounding APR -> (1 + 0.24/365)^days - 1
        assertEquals(2_019L, DebtInterestEngine.calculateMonthlyInterestCents(100_000L, 2400, DebtAccountType.CREDIT_CARD))
        assertEquals(1_858L, DebtInterestEngine.calculateMonthlyInterestCents(100_000L, 2400, DebtAccountType.CREDIT_CARD, 28.0))
        assertEquals(1_992L, DebtInterestEngine.calculateMonthlyInterestCents(100_000L, 2400, DebtAccountType.CREDIT_CARD, 30.0))
        assertEquals(2_059L, DebtInterestEngine.calculateMonthlyInterestCents(100_000L, 2400, DebtAccountType.CREDIT_CARD, 31.0))
        // Full 365-day credit card compounding matches 27.11% Effective Annual Rate ($271.15 on $1,000)
        assertEquals(27_115L, DebtInterestEngine.calculateMonthlyInterestCents(100_000L, 2400, DebtAccountType.CREDIT_CARD, 365.0))

        // Loan & Line of Credit: daily simple interest -> (0.24/365) * days
        assertEquals(2_000L, DebtInterestEngine.calculateMonthlyInterestCents(100_000L, 2400, DebtAccountType.LOAN))
        assertEquals(1_973L, DebtInterestEngine.calculateMonthlyInterestCents(100_000L, 2400, DebtAccountType.LOAN, 30.0))
        assertEquals(2_038L, DebtInterestEngine.calculateMonthlyInterestCents(100_000L, 2400, DebtAccountType.LINE_OF_CREDIT, 31.0))

        // Mortgage: fixed 30/360 monthly periodic interest -> APR / 12 regardless of month length
        assertEquals(2_000L, DebtInterestEngine.calculateMonthlyInterestCents(100_000L, 2400, DebtAccountType.MORTGAGE, 28.0))
        assertEquals(2_000L, DebtInterestEngine.calculateMonthlyInterestCents(100_000L, 2400, DebtAccountType.MORTGAGE, 31.0))

        val card = DebtEntity(
            id = 1L,
            name = "Best Buy Visa",
            debtType = DebtAccountType.CREDIT_CARD,
            originalBalanceCents = 300_000L,
            currentBalanceCents = 300_000L, // $3,000 total
            aprBasisPoints = 2400, // 24% APR
            interestDayOfMonth = 15
        )
        val activePromo = DebtPromoEntity(
            id = 10L,
            debtId = 1L,
            name = "TV 12mo 0%",
            originalBalanceCents = 200_000L,
            currentBalanceCents = 200_000L, // $2,000 at 0%
            promoAprBasisPoints = 0,
            financingMonths = 12,
            startDateEpochDay = LocalDate.of(2026, 6, 1).toEpochDay(),
            promoEndDateEpochDay = LocalDate.of(2027, 6, 1).toEpochDay()
        )

        // While promo is active in Nov (30 days): only $1,000 revolves at 24% daily compounding => $19.92
        val activeMonthly = DebtInterestEngine.calculateDebtMonthlyInterestCents(
            debt = card,
            promos = listOf(activePromo),
            today = LocalDate.of(2026, 11, 1)
        )
        assertEquals(1_992L, activeMonthly)

        // After promo expires in June (30 days): full $3,000 revolves at 24% daily compounding => $59.75
        val expiredMonthly = DebtInterestEngine.calculateDebtMonthlyInterestCents(
            debt = card,
            promos = listOf(activePromo),
            today = LocalDate.of(2027, 6, 2)
        )
        assertEquals(5_975L, expiredMonthly)
    }

    @Test
    fun computeDebtBreakdown_calculatesPromoRequiredMonthlyPerPaycheckAndUnderBudgetedFlag() {
        val today = LocalDate.of(2026, 11, 1)
        val card = DebtEntity(
            id = 2L,
            name = "Apple Card",
            originalBalanceCents = 240_000L,
            currentBalanceCents = 240_000L,
            aprBasisPoints = 2400,
            interestDayOfMonth = 15
        )
        val promo = DebtPromoEntity(
            id = 20L,
            debtId = 2L,
            name = "MacBook 12mo 0%",
            originalBalanceCents = 120_000L,
            currentBalanceCents = 120_000L, // $1,200 remaining
            promoAprBasisPoints = 0,
            financingMonths = 12,
            startDateEpochDay = LocalDate.of(2026, 5, 1).toEpochDay(),
            promoEndDateEpochDay = LocalDate.of(2027, 4, 20).toEpochDay() // 6 billing months (Nov..Apr on 15th)
        )
        val payroll = BudgetItemEntity(
            id = 1L,
            title = "Biweekly Paycheck",
            amountCents = 200_000L,
            kind = ItemKind.PAYROLL,
            frequency = RecurrenceFrequency.WEEKLY,
            interval = 2,
            dayOfWeek = DayOfWeek.FRIDAY.value,
            startDateEpochDay = LocalDate.of(2026, 10, 30).toEpochDay()
        )
        val underBudgetedPayment = BudgetItemEntity(
            id = 2L,
            title = "MacBook Promo Payment",
            amountCents = 15_000L, // $150/mo < $200/mo required
            kind = ItemKind.DEBT_PAYMENT,
            frequency = RecurrenceFrequency.MONTHLY,
            dayOfMonth = 15,
            startDateEpochDay = LocalDate.of(2026, 11, 1).toEpochDay(),
            linkedDebtId = 2L,
            linkedPromoId = 20L
        )

        val breakdown = DebtInterestEngine.computeDebtBreakdown(
            debt = card,
            allPromos = listOf(promo),
            allItems = listOf(payroll, underBudgetedPayment),
            today = today
        )

        assertEquals(120_000L, breakdown.activePromoBalanceCents)
        assertEquals(120_000L, breakdown.standardAprBalanceCents)
        assertEquals(2_390L, breakdown.estimatedMonthlyInterestCents) // $1,200 @ 24% daily compounding (30d Nov) = $23.90
        assertEquals(1, breakdown.promoSummaries.size)
        val summary = breakdown.promoSummaries.first()
        assertEquals(6, summary.monthsRemaining)
        assertEquals(20_000L, summary.requiredMonthlyPaymentCents) // $1,200 / 6 = $200/mo
        assertTrue(summary.paychecksRemaining > 0)
        assertTrue(summary.requiredPerPaycheckCents > 0L)
        assertTrue(summary.estimatedDeferredInterestSavedCents > 0L)
        assertTrue(summary.isUnderBudgeted)
        assertTrue(breakdown.hasUnderBudgetedPromo)

        // Increase budgeted payment to $200/mo => no longer under-budgeted
        val adequatePayment = underBudgetedPayment.copy(amountCents = 20_000L)
        val updatedBreakdown = DebtInterestEngine.computeDebtBreakdown(
            debt = card,
            allPromos = listOf(promo),
            allItems = listOf(payroll, adequatePayment),
            today = today
        )
        assertFalse(updatedBreakdown.hasUnderBudgetedPromo)
    }

    @Test
    fun estimatePaymentImpact_higherPaymentReducesInterestAndPayoffTime() {
        val balance = 500_000L // $5,000
        val apr = 2400 // 24% credit card APR (daily compounding avg month = $100.97)

        val higherEst = DebtInterestEngine.estimatePaymentImpact(
            balanceCents = balance,
            aprBasisPoints = apr,
            proposedMonthlyPaymentCents = 30_000L, // $300/mo
            baselinePaymentCents = 15_000L, // $150/mo
            debtType = DebtAccountType.CREDIT_CARD
        )

        assertTrue(higherEst.coversMonthlyInterest)
        assertEquals(10_097L, higherEst.currentMonthlyInterestCents)
        assertEquals(19_903L, higherEst.principalReductionFirstMonthCents)
        assertTrue(higherEst.nextMonthEstimatedInterestCents < higherEst.currentMonthlyInterestCents)
        assertNotNull(higherEst.monthsToPayoff)
        assertNotNull(higherEst.interestSavedVsBaselineCents)
        assertTrue((higherEst.interestSavedVsBaselineCents ?: 0L) > 0L)
        assertTrue((higherEst.monthsSavedVsBaseline ?: 0) > 0)
    }

    @Test
    fun estimatePaymentImpact_flagsInsufficientPaymentBelowInterest() {
        val est = DebtInterestEngine.estimatePaymentImpact(
            balanceCents = 500_000L, // $5,000
            aprBasisPoints = 2400,   // $100/mo interest
            proposedMonthlyPaymentCents = 8_000L // $80/mo
        )
        assertFalse(est.coversMonthlyInterest)
        assertEquals(null, est.monthsToPayoff)
    }

    @Test
    fun pendingAutoInterestMonths_catchesUpMissedMonthsWithoutDuplicates() {
        val debt = DebtEntity(
            id = 1L,
            name = "Credit Card",
            originalBalanceCents = 200_000L,
            currentBalanceCents = 200_000L,
            aprBasisPoints = 2199,
            autoIncrementMonthlyInterest = true,
            interestDayOfMonth = 15,
            lastInterestAppliedYearMonth = "2026-08"
        )

        val pending = DebtInterestEngine.pendingAutoInterestMonths(
            debt = debt,
            today = LocalDate.of(2026, 11, 20)
        )
        assertEquals(
            listOf(
                YearMonth.of(2026, 9),
                YearMonth.of(2026, 10),
                YearMonth.of(2026, 11)
            ),
            pending
        )

        val afterApplied = debt.copy(lastInterestAppliedYearMonth = "2026-11")
        assertTrue(
            DebtInterestEngine.pendingAutoInterestMonths(
                debt = afterApplied,
                today = LocalDate.of(2026, 11, 20)
            ).isEmpty()
        )
    }

    @Test
    fun pendingAutoInterestMonths_skipsSimpleFinConnectedDebts() {
        val simpleFinDebt = DebtEntity(
            id = 2L,
            name = "Synced Visa",
            originalBalanceCents = 250_000L,
            currentBalanceCents = 250_000L,
            aprBasisPoints = 2499,
            autoIncrementMonthlyInterest = true,
            interestDayOfMonth = 15,
            lastInterestAppliedYearMonth = "2026-08",
            simpleFinAccountId = "SF-CC-123"
        )

        val pending = DebtInterestEngine.pendingAutoInterestMonths(
            debt = simpleFinDebt,
            today = LocalDate.of(2026, 11, 20)
        )
        assertTrue(
            "SimpleFIN-connected debts must never auto-apply monthly interest",
            pending.isEmpty()
        )
    }

    @Test
    fun comparePayoffStrategies_avalancheSavesInterestAndBothBeatMinimumsOnly() {
        val smallLowApr = DebtEntity(
            id = 1L,
            name = "Small Medical Loan",
            originalBalanceCents = 120_000L,
            currentBalanceCents = 120_000L, // $1,200
            aprBasisPoints = 600,           // 6% APR
            minimumPaymentCents = 5_000L    // $50/mo
        )
        val largeHighApr = DebtEntity(
            id = 2L,
            name = "High APR Visa",
            originalBalanceCents = 500_000L,
            currentBalanceCents = 500_000L, // $5,000
            aprBasisPoints = 2699,          // 26.99% APR
            minimumPaymentCents = 15_000L   // $150/mo
        )

        val comparison = DebtInterestEngine.comparePayoffStrategies(
            debts = listOf(smallLowApr, largeHighApr),
            allPromos = emptyList(),
            extraMonthlyBudgetCents = 25_000L, // +$250/mo extra
            today = LocalDate.of(2026, 11, 1)
        )

        assertEquals(620_000L, comparison.totalStartingBalanceCents)
        assertEquals(20_000L, comparison.baseMonthlyMinimumCents)
        assertNotNull(comparison.avalanche.monthsToDebtFree)
        assertNotNull(comparison.snowball.monthsToDebtFree)

        // Avalanche targets highest APR first, so it pays <= interest than Snowball
        assertTrue(
            "Expected Avalanche interest (${comparison.avalanche.totalInterestPaidCents}) <= Snowball (${comparison.snowball.totalInterestPaidCents})",
            comparison.avalanche.totalInterestPaidCents <= comparison.snowball.totalInterestPaidCents
        )
        // Snowball pays off the smaller debt first
        assertEquals("Small Medical Loan", comparison.snowball.payoffOrder.first().debtName)
        // Avalanche pays off the high-APR card first
        assertEquals("High APR Visa", comparison.avalanche.payoffOrder.first().debtName)

        // Both strategies with extra budget finish faster and with less interest than minimums-only
        val minMonths = comparison.currentPlan.monthsToDebtFree ?: Int.MAX_VALUE
        assertTrue((comparison.avalanche.monthsToDebtFree ?: Int.MAX_VALUE) < minMonths)
        assertTrue(comparison.avalanche.totalInterestPaidCents < comparison.currentPlan.totalInterestPaidCents)
    }

    @Test
    fun comparePayoffStrategies_tracksPromoBalanceSeparatelyFromStandardBalance() {
        val today = LocalDate.of(2026, 11, 1)

        // 100% 0% promo card paid off within promo window should accrue $0 interest (not 50% of 24% APR)
        val fullPromoCard = DebtEntity(
            id = 10L,
            name = "Full Promo Card",
            originalBalanceCents = 120_000L,
            currentBalanceCents = 120_000L, // $1,200
            aprBasisPoints = 2400,          // 24% standard APR
            minimumPaymentCents = 20_000L   // $200/mo => paid in 6 months
        )
        val fullPromo = DebtPromoEntity(
            id = 100L,
            debtId = 10L,
            name = "12mo 0% Promo",
            originalBalanceCents = 120_000L,
            currentBalanceCents = 120_000L,
            promoAprBasisPoints = 0,
            financingMonths = 12,
            startDateEpochDay = LocalDate.of(2026, 11, 1).toEpochDay(),
            promoEndDateEpochDay = LocalDate.of(2027, 11, 1).toEpochDay()
        )

        val fullPromoComparison = DebtInterestEngine.comparePayoffStrategies(
            debts = listOf(fullPromoCard),
            allPromos = listOf(fullPromo),
            extraMonthlyBudgetCents = 0L,
            today = today
        )
        assertEquals(6, fullPromoComparison.currentPlan.monthsToDebtFree)
        assertEquals(0L, fullPromoComparison.currentPlan.totalInterestPaidCents)

        // Mixed card ($1,000 at 0% promo + $2,000 standard at 24% APR) should accrue significantly more
        // interest than a 100% promo card, and once promo expires any remaining promo balance rolls to 24% APR.
        val mixedCard = DebtEntity(
            id = 11L,
            name = "Mixed Card",
            originalBalanceCents = 300_000L,
            currentBalanceCents = 300_000L, // $3,000 total
            aprBasisPoints = 2400,          // 24% standard APR
            minimumPaymentCents = 30_000L   // $300/mo
        )
        val partialPromo = DebtPromoEntity(
            id = 101L,
            debtId = 11L,
            name = "Short 3mo 0% Promo",
            originalBalanceCents = 100_000L,
            currentBalanceCents = 100_000L, // $1,000 at 0%
            promoAprBasisPoints = 0,
            financingMonths = 3,
            startDateEpochDay = LocalDate.of(2026, 11, 1).toEpochDay(),
            promoEndDateEpochDay = LocalDate.of(2027, 2, 1).toEpochDay()
        )
        val mixedWithPromo = DebtInterestEngine.comparePayoffStrategies(
            debts = listOf(mixedCard),
            allPromos = listOf(partialPromo),
            extraMonthlyBudgetCents = 0L,
            today = today
        )
        val mixedWithoutPromo = DebtInterestEngine.comparePayoffStrategies(
            debts = listOf(mixedCard),
            allPromos = emptyList(),
            extraMonthlyBudgetCents = 0L,
            today = today
        )
        assertTrue(mixedWithPromo.currentPlan.totalInterestPaidCents > 0L)
        assertTrue(
            "Expected active promo to save interest vs no promo",
            mixedWithPromo.currentPlan.totalInterestPaidCents < mixedWithoutPromo.currentPlan.totalInterestPaidCents
        )
    }

    @Test
    fun comparePayoffStrategies_priorityDebtsOverrideAvalancheAprOrder() {
        val lowAprPriority1 = DebtEntity(
            id = 1L,
            name = "Priority Auto Loan",
            originalBalanceCents = 200_000L,
            currentBalanceCents = 200_000L,
            aprBasisPoints = 500, // Low APR
            minimumPaymentCents = 10_000L,
            priorityRank = 1
        )
        val highAprUnranked = DebtEntity(
            id = 2L,
            name = "High APR Card",
            originalBalanceCents = 200_000L,
            currentBalanceCents = 200_000L,
            aprBasisPoints = 2699, // Much higher APR
            minimumPaymentCents = 10_000L,
            priorityRank = 0
        )

        val comparison = DebtInterestEngine.comparePayoffStrategies(
            debts = listOf(lowAprPriority1, highAprUnranked),
            allPromos = emptyList(),
            extraMonthlyBudgetCents = 40_000L,
            today = LocalDate.of(2026, 11, 1)
        )

        val firstAvalanche = comparison.avalanche.payoffOrder.first()
        assertEquals("Priority Auto Loan", firstAvalanche.debtName)
        assertEquals(1, firstAvalanche.priorityRank)
        assertEquals("High APR Card", comparison.avalanche.payoffOrder[1].debtName)
        assertEquals(0, comparison.avalanche.payoffOrder[1].priorityRank)
    }

    @Test
    fun comparePayoffStrategies_priorityDebtsOverrideSnowballBalanceOrderWhileUnprioritizedFollowStrategy() {
        val largePriority1 = DebtEntity(
            id = 1L,
            name = "Large Priority 1",
            originalBalanceCents = 300_000L,
            currentBalanceCents = 300_000L,
            aprBasisPoints = 1200,
            minimumPaymentCents = 10_000L,
            priorityRank = 1
        )
        val mediumPriority2 = DebtEntity(
            id = 2L,
            name = "Medium Priority 2",
            originalBalanceCents = 250_000L,
            currentBalanceCents = 250_000L,
            aprBasisPoints = 1000,
            minimumPaymentCents = 10_000L,
            priorityRank = 2
        )
        val smallUnranked = DebtEntity(
            id = 3L,
            name = "Small Unranked",
            originalBalanceCents = 180_000L,
            currentBalanceCents = 180_000L,
            aprBasisPoints = 800,
            minimumPaymentCents = 5_000L,
            priorityRank = 0
        )
        val largerUnranked = DebtEntity(
            id = 4L,
            name = "Larger Unranked",
            originalBalanceCents = 400_000L,
            currentBalanceCents = 400_000L,
            aprBasisPoints = 2200,
            minimumPaymentCents = 10_000L,
            priorityRank = 0
        )

        val comparison = DebtInterestEngine.comparePayoffStrategies(
            debts = listOf(largerUnranked, smallUnranked, mediumPriority2, largePriority1),
            allPromos = emptyList(),
            extraMonthlyBudgetCents = 120_000L,
            today = LocalDate.of(2026, 11, 1)
        )

        // Snowball pays Priority #1, then Priority #2, then Small Unranked before Larger Unranked
        val snowballNames = comparison.snowball.payoffOrder.map { it.debtName }
        assertEquals(
            listOf("Large Priority 1", "Medium Priority 2", "Small Unranked", "Larger Unranked"),
            snowballNames
        )
        // Avalanche pays Priority #1, then Priority #2, then Larger Unranked (22% APR) before Small Unranked (8% APR)
        val avalancheNames = comparison.avalanche.payoffOrder.map { it.debtName }
        assertEquals(
            listOf("Large Priority 1", "Medium Priority 2", "Larger Unranked", "Small Unranked"),
            avalancheNames
        )
    }
}
