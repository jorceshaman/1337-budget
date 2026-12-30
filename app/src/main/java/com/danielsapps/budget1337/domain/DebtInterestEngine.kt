package com.danielsapps.budget1337.domain

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.danielsapps.budget1337.R
import com.danielsapps.budget1337.data.local.BudgetItemEntity
import com.danielsapps.budget1337.data.local.DebtEntity
import com.danielsapps.budget1337.data.local.DebtPromoEntity
import com.danielsapps.budget1337.data.local.OccurrenceRecordEntity
import com.danielsapps.budget1337.data.model.DebtAccountType
import com.danielsapps.budget1337.data.model.InterestAccrualMethod
import com.danielsapps.budget1337.data.model.RecurrenceFrequency
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlin.math.expm1
import kotlin.math.ln1p
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToLong

data class DebtPayoffEstimate(
    val balanceCents: Long,
    val aprBasisPoints: Int,
    val interestAccrualMethod: InterestAccrualMethod = InterestAccrualMethod.DAILY_COMPOUNDING,
    val proposedMonthlyPaymentCents: Long,
    val currentMonthlyInterestCents: Long,
    val principalReductionFirstMonthCents: Long,
    val balanceAfterFirstPaymentCents: Long,
    val nextMonthEstimatedInterestCents: Long,
    val coversMonthlyInterest: Boolean,
    val monthsToPayoff: Int?,
    val totalInterestPaidCents: Long?,
    val totalPaidCents: Long?,
    val interestSavedVsBaselineCents: Long? = null,
    val monthsSavedVsBaseline: Int? = null
)

data class PromoFinancingSummary(
    val promo: DebtPromoEntity,
    val startDate: LocalDate,
    val endDate: LocalDate,
    val monthsRemaining: Int,
    val daysRemaining: Long,
    val isPaidOff: Boolean,
    val isExpired: Boolean,
    val requiredMonthlyPaymentCents: Long,
    val paychecksRemaining: Int,
    val requiredPerPaycheckCents: Long,
    val estimatedDeferredInterestSavedCents: Long,
    val budgetedMonthlyPaymentCents: Long,
    val isUnderBudgeted: Boolean
)

data class DebtBalanceBreakdown(
    val debt: DebtEntity,
    val promoSummaries: List<PromoFinancingSummary>,
    val activePromoBalanceCents: Long,
    val standardAprBalanceCents: Long,
    val estimatedMonthlyInterestCents: Long,
    val totalRequiredPromoMonthlyCents: Long,
    val hasUnderBudgetedPromo: Boolean
)

object DebtInterestEngine {

    private const val MAX_SIMULATION_MONTHS = 600 // 50 years cap
    const val DAYS_PER_YEAR = 365.0
    const val AVG_DAYS_PER_MONTH = DAYS_PER_YEAR / 12.0

    /**
     * Effective periodic interest rate for a billing cycle of [daysInCycle] days using the
     * standard accrual convention for [accrualMethod]:
     * - [InterestAccrualMethod.DAILY_COMPOUNDING]: `(1 + APR / 365)^days - 1` (credit cards)
     * - [InterestAccrualMethod.DAILY_SIMPLE]: `(APR / 365) * days` (loans & lines of credit)
     * - [InterestAccrualMethod.MONTHLY_PERIODIC]: `APR / 12` (fixed-rate mortgages)
     */
    fun effectiveCycleRate(
        aprBasisPoints: Int,
        accrualMethod: InterestAccrualMethod = InterestAccrualMethod.DAILY_COMPOUNDING,
        daysInCycle: Double = AVG_DAYS_PER_MONTH
    ): Double {
        if (aprBasisPoints <= 0) return 0.0
        val annualRate = aprBasisPoints / 10_000.0
        return when (accrualMethod) {
            InterestAccrualMethod.DAILY_COMPOUNDING -> {
                if (daysInCycle <= 0.0) return 0.0
                val dailyRate = annualRate / DAYS_PER_YEAR
                expm1(daysInCycle * ln1p(dailyRate))
            }
            InterestAccrualMethod.DAILY_SIMPLE -> {
                if (daysInCycle <= 0.0) return 0.0
                (annualRate / DAYS_PER_YEAR) * daysInCycle
            }
            InterestAccrualMethod.MONTHLY_PERIODIC -> annualRate / 12.0
        }
    }

    /**
     * Monthly interest charge in cents using the industry-standard accrual method for [debtType].
     * Defaults to [DebtAccountType.CREDIT_CARD] (daily compounding) and an average month of `365 / 12` days.
     */
    fun calculateMonthlyInterestCents(
        balanceCents: Long,
        aprBasisPoints: Int,
        debtType: DebtAccountType = DebtAccountType.CREDIT_CARD,
        daysInCycle: Double = AVG_DAYS_PER_MONTH
    ): Long {
        if (balanceCents <= 0L || aprBasisPoints <= 0) return 0L
        val rate = effectiveCycleRate(aprBasisPoints, debtType.interestAccrualMethod, daysInCycle)
        return (balanceCents * rate).roundToLong()
    }

    /**
     * Computes monthly interest for a debt taking active promotional sub-debts, [DebtEntity.debtType],
     * and the exact calendar billing cycle length for [today]'s month into account.
     * Active 0% (or reduced-rate) sub-debts are carved out of the parent debt's standard APR balance
     * until their expiration date. Expired promos automatically roll back into standard APR.
     */
    fun calculateDebtMonthlyInterestCents(
        debt: DebtEntity,
        promos: List<DebtPromoEntity>,
        today: LocalDate = LocalDate.now(),
        daysInCycle: Double = YearMonth.from(today).lengthOfMonth().toDouble()
    ): Long {
        if (debt.currentBalanceCents <= 0L) return 0L
        val activePromos = promos.filter {
            it.debtId == debt.id &&
                it.currentBalanceCents > 0L &&
                !today.isAfter(LocalDate.ofEpochDay(it.promoEndDateEpochDay))
        }
        val activePromoTotal = activePromos.sumOf { it.currentBalanceCents }.coerceAtMost(debt.currentBalanceCents)
        val standardBalance = (debt.currentBalanceCents - activePromoTotal).coerceAtLeast(0L)
        val standardInterest = calculateMonthlyInterestCents(
            balanceCents = standardBalance,
            aprBasisPoints = debt.aprBasisPoints,
            debtType = debt.debtType,
            daysInCycle = daysInCycle
        )
        val promoInterest = activePromos.sumOf { promo ->
            calculateMonthlyInterestCents(
                balanceCents = promo.currentBalanceCents,
                aprBasisPoints = promo.promoAprBasisPoints,
                debtType = debt.debtType,
                daysInCycle = daysInCycle
            )
        }
        return standardInterest + promoInterest
    }

    /**
     * Calculates how many billing months remain on or before [promoEndDate],
     * using the card's [dueDayOfMonth] (1..31).
     */
    fun calculateRemainingPromoMonths(
        promoEndDate: LocalDate,
        dueDayOfMonth: Int,
        today: LocalDate = LocalDate.now()
    ): Int {
        if (today.isAfter(promoEndDate)) return 0
        var ym = YearMonth.from(today)
        val endYm = YearMonth.from(promoEndDate)
        var count = 0
        while (!ym.isAfter(endYm)) {
            val clampedDueDay = dueDayOfMonth.coerceIn(1, ym.lengthOfMonth())
            val dueDate = ym.atDay(clampedDueDay)
            if (!dueDate.isBefore(today) && !dueDate.isAfter(promoEndDate)) {
                count++
            }
            ym = ym.plusMonths(1)
        }
        return count.coerceAtLeast(1)
    }

    /**
     * Computes required monthly & per-paycheck payments for a special-financing promotional sub-debt
     * so it reaches $0.00 on or before its promo expiration date.
     */
    fun computePromoSummary(
        promo: DebtPromoEntity,
        parentDebt: DebtEntity,
        allItems: List<BudgetItemEntity> = emptyList(),
        records: List<OccurrenceRecordEntity> = emptyList(),
        today: LocalDate = LocalDate.now(),
        recordMap: Map<Pair<Long, Long>, OccurrenceRecordEntity>? = null,
        precomputedPaycheckDates: List<LocalDate>? = null
    ): PromoFinancingSummary {
        val startDate = LocalDate.ofEpochDay(promo.startDateEpochDay)
        val endDate = LocalDate.ofEpochDay(promo.promoEndDateEpochDay)
        val remaining = promo.currentBalanceCents.coerceAtLeast(0L)
        val isPaidOff = remaining == 0L
        val isExpired = !isPaidOff && today.isAfter(endDate)
        val daysRemaining = ChronoUnit.DAYS.between(today, endDate).coerceAtLeast(0L)
        val monthsRemaining = if (isPaidOff || isExpired) {
            0
        } else {
            calculateRemainingPromoMonths(endDate, parentDebt.dueDayOfMonth, today)
        }

        val requiredMonthly = when {
            isPaidOff -> 0L
            isExpired -> remaining
            promo.promoAprBasisPoints <= 0 -> (remaining + monthsRemaining - 1L) / monthsRemaining
            else -> {
                // Amortized monthly payment when promo APR > 0 using the parent debt's accrual convention
                val r = effectiveCycleRate(
                    aprBasisPoints = promo.promoAprBasisPoints,
                    accrualMethod = parentDebt.debtType.interestAccrualMethod,
                    daysInCycle = AVG_DAYS_PER_MONTH
                )
                val n = monthsRemaining.toDouble()
                val factor = (1.0 + r).pow(n)
                val pmt = remaining * (r * factor) / (factor - 1.0)
                kotlin.math.ceil(pmt).toLong().coerceAtLeast(1L)
            }
        }

        val upcomingChecks = if (!isPaidOff && !isExpired) {
            val cappedEnd = if (endDate.isAfter(today.plusYears(10))) today.plusYears(10) else endDate
            if (precomputedPaycheckDates != null) {
                precomputedPaycheckDates.count { !it.isBefore(today) && !it.isAfter(cappedEnd) }
            } else {
                val paycheckItems = PaycheckPlanner.selectPaycheckItems(allItems)
                if (paycheckItems.isNotEmpty()) {
                    RecurrenceCalculator.generateOccurrencesForRange(
                        items = paycheckItems,
                        records = records,
                        rangeStart = today,
                        rangeEnd = cappedEnd,
                        recordMap = recordMap
                    ).size
                } else {
                    0
                }
            }
        } else {
            0
        }

        val requiredPerCheck = when {
            isPaidOff -> 0L
            upcomingChecks > 0 -> (remaining + upcomingChecks - 1L) / upcomingChecks
            else -> requiredMonthly
        }

        // Approximate standard APR interest saved by paying off evenly within the 0% promo term
        // Average balance across linear payoff is ~remaining / 2.
        val deferredSaved = if (!isPaidOff && !isExpired && parentDebt.aprBasisPoints > promo.promoAprBasisPoints) {
            val stdMonthly = calculateMonthlyInterestCents(remaining / 2L, parentDebt.aprBasisPoints, parentDebt.debtType)
            val promoMonthly = calculateMonthlyInterestCents(remaining / 2L, promo.promoAprBasisPoints, parentDebt.debtType)
            (stdMonthly - promoMonthly).coerceAtLeast(0L) * monthsRemaining
        } else {
            0L
        }

        val budgetedMonthly = allItems
            .filter { it.isActive && it.kind.isExpense && it.linkedPromoId == promo.id }
            .sumOf { item ->
                when (item.frequency) {
                    RecurrenceFrequency.WEEKLY ->
                        (item.amountCents * 52L) / (12L * item.interval.coerceAtLeast(1))
                    RecurrenceFrequency.MONTHLY ->
                        item.amountCents / item.interval.coerceAtLeast(1)
                    RecurrenceFrequency.YEARLY ->
                        item.amountCents / (12L * item.interval.coerceAtLeast(1))
                    RecurrenceFrequency.ONE_TIME ->
                        if (LocalDate.ofEpochDay(item.startDateEpochDay).let { !it.isBefore(today) && !it.isAfter(endDate) }) {
                            item.amountCents / monthsRemaining.coerceAtLeast(1)
                        } else 0L
                }
            }

        // Allow 1-cent rounding tolerance
        val isUnderBudgeted = !isPaidOff && !isExpired && budgetedMonthly + 1L < requiredMonthly

        return PromoFinancingSummary(
            promo = promo,
            startDate = startDate,
            endDate = endDate,
            monthsRemaining = monthsRemaining,
            daysRemaining = daysRemaining,
            isPaidOff = isPaidOff,
            isExpired = isExpired,
            requiredMonthlyPaymentCents = requiredMonthly,
            paychecksRemaining = upcomingChecks,
            requiredPerPaycheckCents = requiredPerCheck,
            estimatedDeferredInterestSavedCents = deferredSaved,
            budgetedMonthlyPaymentCents = budgetedMonthly,
            isUnderBudgeted = isUnderBudgeted
        )
    }

    fun computeDebtBreakdown(
        debt: DebtEntity,
        allPromos: List<DebtPromoEntity>,
        allItems: List<BudgetItemEntity> = emptyList(),
        records: List<OccurrenceRecordEntity> = emptyList(),
        today: LocalDate = LocalDate.now(),
        recordMap: Map<Pair<Long, Long>, OccurrenceRecordEntity>? = null,
        precomputedPaycheckDates: List<LocalDate>? = null
    ): DebtBalanceBreakdown {
        val debtPromos = if (debt.currentBalanceCents <= 0L) {
            emptyList()
        } else {
            allPromos.filter { it.debtId == debt.id && it.currentBalanceCents > 0L }
        }
        val summaries = debtPromos.map {
            computePromoSummary(
                promo = it,
                parentDebt = debt,
                allItems = allItems,
                records = records,
                today = today,
                recordMap = recordMap,
                precomputedPaycheckDates = precomputedPaycheckDates
            )
        }
        val activePromoBalance = summaries
            .filter { !it.isPaidOff && !it.isExpired }
            .sumOf { it.promo.currentBalanceCents }
            .coerceAtMost(debt.currentBalanceCents)
        val standardBalance = (debt.currentBalanceCents - activePromoBalance).coerceAtLeast(0L)
        val monthlyInterest = calculateDebtMonthlyInterestCents(debt, debtPromos, today)
        val totalReqPromo = summaries
            .filter { !it.isPaidOff && !it.isExpired }
            .sumOf { it.requiredMonthlyPaymentCents }

        return DebtBalanceBreakdown(
            debt = debt,
            promoSummaries = summaries,
            activePromoBalanceCents = activePromoBalance,
            standardAprBalanceCents = standardBalance,
            estimatedMonthlyInterestCents = monthlyInterest,
            totalRequiredPromoMonthlyCents = totalReqPromo,
            hasUnderBudgetedPromo = summaries.any { it.isUnderBudgeted }
        )
    }

    /**
     * Batch-computes [DebtBalanceBreakdown] for every debt in [debts], sharing a single
     * [recordMap] and pre-computed paycheck schedule across all active promos.
     */
    fun computeDebtBreakdowns(
        debts: List<DebtEntity>,
        allPromos: List<DebtPromoEntity>,
        allItems: List<BudgetItemEntity> = emptyList(),
        records: List<OccurrenceRecordEntity> = emptyList(),
        today: LocalDate = LocalDate.now(),
        recordMap: Map<Pair<Long, Long>, OccurrenceRecordEntity>? = null
    ): Map<Long, DebtBalanceBreakdown> {
        if (debts.isEmpty()) return emptyMap()
        val resolvedRecordMap = recordMap ?: records.associateBy { it.budgetItemId to it.scheduledDateEpochDay }
        val promosByDebt = allPromos.groupBy { it.debtId }
        val promoItemsByPromoId = allItems
            .asSequence()
            .filter { it.isActive && it.kind.isExpense && it.linkedPromoId != null }
            .groupBy { it.linkedPromoId!! }
        val maxHorizon = today.plusYears(10)
        val maxPromoEnd = allPromos
            .asSequence()
            .filter { it.currentBalanceCents > 0L }
            .map { LocalDate.ofEpochDay(it.promoEndDateEpochDay) }
            .filter { !today.isAfter(it) }
            .maxOrNull()
            ?.let { if (it.isAfter(maxHorizon)) maxHorizon else it }

        val paycheckDates = if (maxPromoEnd != null) {
            val paycheckItems = PaycheckPlanner.selectPaycheckItems(allItems)
            if (paycheckItems.isNotEmpty()) {
                RecurrenceCalculator.generateOccurrencesForRange(
                    items = paycheckItems,
                    records = records,
                    rangeStart = today,
                    rangeEnd = maxPromoEnd,
                    recordMap = resolvedRecordMap
                ).map { it.date }
            } else {
                emptyList()
            }
        } else {
            emptyList()
        }

        return debts.associate { debt ->
            val debtPromos = promosByDebt[debt.id].orEmpty()
            val debtPromoItems = if (debtPromos.isEmpty()) {
                emptyList()
            } else {
                debtPromos.flatMap { promoItemsByPromoId[it.id].orEmpty() }
            }
            debt.id to computeDebtBreakdown(
                debt = debt,
                allPromos = debtPromos,
                allItems = debtPromoItems,
                records = records,
                today = today,
                recordMap = resolvedRecordMap,
                precomputedPaycheckDates = paycheckDates
            )
        }
    }

    /**
     * Estimates interest and payoff timeline for a given proposed monthly payment,
     * optionally comparing against a baseline payment amount (e.g. minimum or previous payment).
     */
    fun estimatePaymentImpact(
        balanceCents: Long,
        aprBasisPoints: Int,
        proposedMonthlyPaymentCents: Long,
        baselinePaymentCents: Long? = null,
        debtType: DebtAccountType = DebtAccountType.CREDIT_CARD
    ): DebtPayoffEstimate {
        val currentInterest = calculateMonthlyInterestCents(balanceCents, aprBasisPoints, debtType)
        val safePayment = proposedMonthlyPaymentCents.coerceAtLeast(0L)

        if (balanceCents <= 0L) {
            return DebtPayoffEstimate(
                balanceCents = 0L,
                aprBasisPoints = aprBasisPoints,
                interestAccrualMethod = debtType.interestAccrualMethod,
                proposedMonthlyPaymentCents = safePayment,
                currentMonthlyInterestCents = 0L,
                principalReductionFirstMonthCents = 0L,
                balanceAfterFirstPaymentCents = 0L,
                nextMonthEstimatedInterestCents = 0L,
                coversMonthlyInterest = true,
                monthsToPayoff = 0,
                totalInterestPaidCents = 0L,
                totalPaidCents = 0L
            )
        }

        val principalFirstMonth = safePayment - currentInterest
        val balanceAfterFirst = max(0L, balanceCents + currentInterest - safePayment)
        val nextMonthInterest = calculateMonthlyInterestCents(balanceAfterFirst, aprBasisPoints, debtType)
        val coversInterest = safePayment > currentInterest || (aprBasisPoints == 0 && safePayment > 0L)

        val sim = if (coversInterest) {
            simulatePayoff(balanceCents, aprBasisPoints, safePayment, debtType)
        } else {
            null
        }

        var interestSaved: Long? = null
        var monthsSaved: Int? = null
        if (sim != null && baselinePaymentCents != null && baselinePaymentCents > 0L) {
            val baseSim = simulatePayoff(balanceCents, aprBasisPoints, baselinePaymentCents, debtType)
            if (baseSim != null) {
                interestSaved = baseSim.totalInterestCents - sim.totalInterestCents
                monthsSaved = baseSim.months - sim.months
            }
        }

        return DebtPayoffEstimate(
            balanceCents = balanceCents,
            aprBasisPoints = aprBasisPoints,
            interestAccrualMethod = debtType.interestAccrualMethod,
            proposedMonthlyPaymentCents = safePayment,
            currentMonthlyInterestCents = currentInterest,
            principalReductionFirstMonthCents = principalFirstMonth,
            balanceAfterFirstPaymentCents = balanceAfterFirst,
            nextMonthEstimatedInterestCents = nextMonthInterest,
            coversMonthlyInterest = coversInterest,
            monthsToPayoff = sim?.months,
            totalInterestPaidCents = sim?.totalInterestCents,
            totalPaidCents = sim?.totalPaidCents,
            interestSavedVsBaselineCents = interestSaved,
            monthsSavedVsBaseline = monthsSaved
        )
    }

    private data class PayoffSimulation(
        val months: Int,
        val totalInterestCents: Long,
        val totalPaidCents: Long
    )

    private fun simulatePayoff(
        startBalanceCents: Long,
        aprBasisPoints: Int,
        monthlyPaymentCents: Long,
        debtType: DebtAccountType = DebtAccountType.CREDIT_CARD
    ): PayoffSimulation? {
        if (monthlyPaymentCents <= 0L) return null
        var remaining = startBalanceCents
        var totalInterest = 0L
        var totalPaid = 0L
        var months = 0

        while (remaining > 0L && months < MAX_SIMULATION_MONTHS) {
            val interest = calculateMonthlyInterestCents(remaining, aprBasisPoints, debtType)
            if (aprBasisPoints > 0 && monthlyPaymentCents <= interest && remaining + interest >= remaining) {
                return null
            }
            val amountOwed = remaining + interest
            val payment = minOf(monthlyPaymentCents, amountOwed)
            remaining = amountOwed - payment
            totalInterest += interest
            totalPaid += payment
            months++
        }

        return if (remaining == 0L) {
            PayoffSimulation(months = months, totalInterestCents = totalInterest, totalPaidCents = totalPaid)
        } else {
            null
        }
    }

    /**
     * Returns the ordered list of YearMonths for which automatic monthly APR interest is due
     * up to and including [today], without duplicating any month already applied.
     */
    fun pendingAutoInterestMonths(
        debt: DebtEntity,
        today: LocalDate,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): List<YearMonth> {
        if (debt.isSimpleFinSynced ||
            !debt.autoIncrementMonthlyInterest ||
            debt.currentBalanceCents <= 0L ||
            debt.aprBasisPoints <= 0
        ) {
            return emptyList()
        }

        val interestDay = debt.interestDayOfMonth.coerceIn(1, 28)
        val currentYm = YearMonth.from(today)

        val startYm: YearMonth = if (!debt.lastInterestAppliedYearMonth.isNullOrBlank()) {
            try {
                YearMonth.parse(debt.lastInterestAppliedYearMonth).plusMonths(1)
            } catch (_: Exception) {
                currentYm
            }
        } else {
            val createdDate = Instant.ofEpochMilli(debt.createdAtEpochMillis)
                .atZone(zoneId)
                .toLocalDate()
            val createdYm = YearMonth.from(createdDate)
            val createdMonthDueDate = createdYm.atDay(interestDay.coerceAtMost(createdYm.lengthOfMonth()))
            if (createdDate.isBefore(createdMonthDueDate)) {
                createdYm
            } else {
                createdYm.plusMonths(1)
            }
        }

        val pending = mutableListOf<YearMonth>()
        var ym = startYm
        while (!ym.isAfter(currentYm)) {
            val dueDate = ym.atDay(interestDay.coerceAtMost(ym.lengthOfMonth()))
            if (!dueDate.isAfter(today)) {
                pending.add(ym)
            }
            ym = ym.plusMonths(1)
        }
        return pending
    }

    /**
     * Multi-debt payoff strategy simulation comparing Avalanche (highest APR first),
     * Snowball (smallest balance first), and Current Plan (minimums/required payments only).
     */
    fun comparePayoffStrategies(
        debts: List<DebtEntity>,
        allPromos: List<DebtPromoEntity> = emptyList(),
        extraMonthlyBudgetCents: Long = 0L,
        today: LocalDate = LocalDate.now()
    ): PayoffStrategyComparison {
        val activeDebts = debts.filter { it.currentBalanceCents > 0L }
        val promosByDebt = allPromos.groupBy { it.debtId }
        val minPaymentsByDebtId = activeDebts.associate { debt ->
            debt.id to effectiveMonthlyMinimumCents(debt, promosByDebt[debt.id].orEmpty(), today)
        }
        val baseMinimums = minPaymentsByDebtId.values.sum()
        val currentPlan = simulateMultiDebtStrategy(
            debts = activeDebts,
            promosByDebt = promosByDebt,
            minPaymentsByDebtId = minPaymentsByDebtId,
            strategy = PayoffStrategyMode.CURRENT_MINIMUMS,
            extraMonthlyCents = 0L,
            today = today
        )
        val avalanche = simulateMultiDebtStrategy(
            debts = activeDebts,
            promosByDebt = promosByDebt,
            minPaymentsByDebtId = minPaymentsByDebtId,
            strategy = PayoffStrategyMode.AVALANCHE,
            extraMonthlyCents = extraMonthlyBudgetCents.coerceAtLeast(0L),
            today = today
        )
        val snowball = simulateMultiDebtStrategy(
            debts = activeDebts,
            promosByDebt = promosByDebt,
            minPaymentsByDebtId = minPaymentsByDebtId,
            strategy = PayoffStrategyMode.SNOWBALL,
            extraMonthlyCents = extraMonthlyBudgetCents.coerceAtLeast(0L),
            today = today
        )
        return PayoffStrategyComparison(
            totalStartingBalanceCents = activeDebts.sumOf { it.currentBalanceCents },
            baseMonthlyMinimumCents = baseMinimums,
            extraMonthlyBudgetCents = extraMonthlyBudgetCents.coerceAtLeast(0L),
            currentPlan = currentPlan,
            avalanche = avalanche,
            snowball = snowball
        )
    }

    private fun effectiveMonthlyMinimumCents(
        debt: DebtEntity,
        debtPromos: List<DebtPromoEntity>,
        today: LocalDate
    ): Long {
        val breakdown = computeDebtBreakdown(debt, debtPromos, today = today)
        val promoReq = breakdown.totalRequiredPromoMonthlyCents
        val monthlyInt = breakdown.estimatedMonthlyInterestCents
        val fallbackMin = max(25_00L, monthlyInt + max(1_00L, debt.currentBalanceCents / 100L))
        val configuredMin = if (debt.minimumPaymentCents > 0L) debt.minimumPaymentCents else fallbackMin
        return max(configuredMin, promoReq).coerceAtMost(debt.currentBalanceCents + monthlyInt)
    }

    private fun simulateMultiDebtStrategy(
        debts: List<DebtEntity>,
        promosByDebt: Map<Long, List<DebtPromoEntity>>,
        minPaymentsByDebtId: Map<Long, Long>,
        strategy: PayoffStrategyMode,
        extraMonthlyCents: Long,
        today: LocalDate
    ): MultiDebtStrategyResult {
        if (debts.isEmpty()) {
            return MultiDebtStrategyResult(
                mode = strategy,
                monthsToDebtFree = 0,
                debtFreeDate = today,
                totalInterestPaidCents = 0L,
                totalPaidCents = 0L,
                payoffOrder = emptyList()
            )
        }

        data class SimPromo(
            var balance: Long,
            val aprBps: Int,
            val endEpochDay: Long
        )

        data class SimDebt(
            val debt: DebtEntity,
            var standardBalance: Long,
            val promos: MutableList<SimPromo>,
            val aprBps: Int,
            val minPayment: Long,
            var paidOffMonth: Int? = null
        ) {
            val totalBalance: Long
                get() = standardBalance + promos.sumOf { it.balance }

            val marginalAprBps: Int
                get() = if (standardBalance > 0L) {
                    aprBps
                } else {
                    promos.asSequence().filter { it.balance > 0L }.maxOfOrNull { it.aprBps } ?: aprBps
                }

            fun applyPayment(amountCents: Long): Long {
                var remainingPayment = amountCents.coerceAtLeast(0L)
                var applied = 0L
                // Pay highest-APR standard balance first, then active promos by highest APR / soonest expiry
                if (remainingPayment > 0L && standardBalance > 0L) {
                    val toStd = minOf(remainingPayment, standardBalance)
                    standardBalance -= toStd
                    remainingPayment -= toStd
                    applied += toStd
                }
                if (remainingPayment > 0L) {
                    for (promo in promos) {
                        if (remainingPayment <= 0L) break
                        if (promo.balance <= 0L) continue
                        val toPromo = minOf(remainingPayment, promo.balance)
                        promo.balance -= toPromo
                        remainingPayment -= toPromo
                        applied += toPromo
                    }
                }
                return applied
            }
        }

        val items = debts.map { d ->
            val activePromos = promosByDebt[d.id]
                .orEmpty()
                .asSequence()
                .filter {
                    it.currentBalanceCents > 0L &&
                        !today.isAfter(LocalDate.ofEpochDay(it.promoEndDateEpochDay))
                }
                .sortedWith(compareByDescending<DebtPromoEntity> { it.promoAprBasisPoints }.thenBy { it.promoEndDateEpochDay })
                .toList()

            var budgetLeftForPromos = d.currentBalanceCents
            val simPromos = mutableListOf<SimPromo>()
            for (p in activePromos) {
                val capped = minOf(p.currentBalanceCents, budgetLeftForPromos)
                if (capped > 0L) {
                    simPromos.add(SimPromo(balance = capped, aprBps = p.promoAprBasisPoints, endEpochDay = p.promoEndDateEpochDay))
                    budgetLeftForPromos -= capped
                }
            }
            val standardBal = budgetLeftForPromos.coerceAtLeast(0L)
            SimDebt(
                debt = d,
                standardBalance = standardBal,
                promos = simPromos,
                aprBps = d.aprBasisPoints,
                minPayment = minPaymentsByDebtId[d.id] ?: 0L
            )
        }

        val totalMonthlyPool = items.sumOf { it.minPayment } + extraMonthlyCents
        var month = 0
        var totalInterest = 0L
        var totalPaid = 0L

        while (items.any { it.totalBalance > 0L } && month < MAX_SIMULATION_MONTHS) {
            month++
            val simDate = today.plusMonths(month.toLong())
            val cycleDays = YearMonth.from(simDate).lengthOfMonth().toDouble()

            // 1. Roll expired promos into standard APR balance, then accrue exact monthly interest
            for (item in items) {
                if (item.totalBalance <= 0L) continue
                for (promo in item.promos) {
                    if (promo.balance > 0L && simDate.isAfter(LocalDate.ofEpochDay(promo.endEpochDay))) {
                        item.standardBalance += promo.balance
                        promo.balance = 0L
                    }
                }
                if (item.standardBalance > 0L) {
                    val stdInterest = calculateMonthlyInterestCents(
                        balanceCents = item.standardBalance,
                        aprBasisPoints = item.aprBps,
                        debtType = item.debt.debtType,
                        daysInCycle = cycleDays
                    )
                    item.standardBalance += stdInterest
                    totalInterest += stdInterest
                }
                for (promo in item.promos) {
                    if (promo.balance > 0L && promo.aprBps > 0) {
                        val promoInterest = calculateMonthlyInterestCents(
                            balanceCents = promo.balance,
                            aprBasisPoints = promo.aprBps,
                            debtType = item.debt.debtType,
                            daysInCycle = cycleDays
                        )
                        promo.balance += promoInterest
                        totalInterest += promoInterest
                    }
                }
            }

            // 2. Pay required minimums on all open debts
            var spentThisMonth = 0L
            for (item in items) {
                if (item.totalBalance <= 0L) continue
                val pmt = item.applyPayment(item.minPayment)
                spentThisMonth += pmt
                totalPaid += pmt
                if (item.totalBalance == 0L && item.paidOffMonth == null) {
                    item.paidOffMonth = month
                }
            }

            // 3. Apply rollover + extra budget to target debt according to strategy (allocation-free minWithOrNull).
            //    Prioritized debts (priorityRank > 0) are always targeted first in strict #1, #2, ... order,
            //    followed by remaining unprioritized debts using the chosen strategy (Avalanche or Snowball).
            if (strategy != PayoffStrategyMode.CURRENT_MINIMUMS) {
                var extraLeft = (totalMonthlyPool - spentThisMonth).coerceAtLeast(0L)
                while (extraLeft > 0L) {
                    val target = when (strategy) {
                        PayoffStrategyMode.AVALANCHE -> items
                            .asSequence()
                            .filter { it.totalBalance > 0L }
                            .minWithOrNull(
                                compareBy<SimDebt> { if (it.debt.priorityRank > 0) 0 else 1 }
                                    .thenBy { if (it.debt.priorityRank > 0) it.debt.priorityRank else Int.MAX_VALUE }
                                    .thenByDescending { it.marginalAprBps }
                                    .thenBy { it.totalBalance }
                            )
                        PayoffStrategyMode.SNOWBALL -> items
                            .asSequence()
                            .filter { it.totalBalance > 0L }
                            .minWithOrNull(
                                compareBy<SimDebt> { if (it.debt.priorityRank > 0) 0 else 1 }
                                    .thenBy { if (it.debt.priorityRank > 0) it.debt.priorityRank else Int.MAX_VALUE }
                                    .thenBy { it.totalBalance }
                                    .thenByDescending { it.marginalAprBps }
                            )
                        PayoffStrategyMode.CURRENT_MINIMUMS -> null
                    } ?: break
                    val applied = target.applyPayment(extraLeft)
                    if (applied <= 0L) break
                    extraLeft -= applied
                    totalPaid += applied
                    if (target.totalBalance == 0L && target.paidOffMonth == null) {
                        target.paidOffMonth = month
                    }
                }
            }
        }

        val allCleared = items.all { it.totalBalance == 0L }
        val order = items
            .sortedWith(compareBy<SimDebt> { it.paidOffMonth ?: Int.MAX_VALUE }.thenByDescending { it.aprBps })
            .map {
                DebtPayoffStep(
                    debtId = it.debt.id,
                    debtName = it.debt.name,
                    startingBalanceCents = it.debt.currentBalanceCents,
                    aprBasisPoints = it.aprBps,
                    paidOffInMonth = it.paidOffMonth,
                    priorityRank = it.debt.priorityRank
                )
            }

        return MultiDebtStrategyResult(
            mode = strategy,
            monthsToDebtFree = if (allCleared) month else null,
            debtFreeDate = if (allCleared) today.plusMonths(month.toLong()) else null,
            totalInterestPaidCents = totalInterest,
            totalPaidCents = totalPaid,
            payoffOrder = order
        )
    }
}

enum class PayoffStrategyMode(
    val displayName: String,
    val subtitle: String,
    @param:StringRes val labelRes: Int,
    @param:StringRes val subtitleRes: Int
) {
    AVALANCHE("Avalanche", "Highest APR first — saves the most interest", R.string.strategy_avalanche, R.string.strategy_avalanche_subtitle),
    SNOWBALL("Snowball", "Smallest balance first — fastest early wins", R.string.strategy_snowball, R.string.strategy_snowball_subtitle),
    CURRENT_MINIMUMS("Minimums Only", "Minimums without rolling over freed payments", R.string.strategy_minimums, R.string.strategy_minimums_subtitle);

    @Composable
    fun localizedName(): String = stringResource(labelRes)

    @Composable
    fun localizedSubtitle(): String = stringResource(subtitleRes)
}

data class DebtPayoffStep(
    val debtId: Long,
    val debtName: String,
    val startingBalanceCents: Long,
    val aprBasisPoints: Int,
    val paidOffInMonth: Int?,
    val priorityRank: Int = 0
)

data class MultiDebtStrategyResult(
    val mode: PayoffStrategyMode,
    val monthsToDebtFree: Int?,
    val debtFreeDate: LocalDate?,
    val totalInterestPaidCents: Long,
    val totalPaidCents: Long,
    val payoffOrder: List<DebtPayoffStep>
)

data class PayoffStrategyComparison(
    val totalStartingBalanceCents: Long,
    val baseMonthlyMinimumCents: Long,
    val extraMonthlyBudgetCents: Long,
    val currentPlan: MultiDebtStrategyResult,
    val avalanche: MultiDebtStrategyResult,
    val snowball: MultiDebtStrategyResult
)
