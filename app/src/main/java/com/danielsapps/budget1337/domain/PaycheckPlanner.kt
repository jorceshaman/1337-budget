package com.danielsapps.budget1337.domain

import com.danielsapps.budget1337.R
import com.danielsapps.budget1337.data.local.BankAccountEntity
import com.danielsapps.budget1337.data.local.BudgetItemEntity
import com.danielsapps.budget1337.data.local.DebtEntity
import com.danielsapps.budget1337.data.local.DebtPromoEntity
import com.danielsapps.budget1337.data.local.GoalContributionEntity
import com.danielsapps.budget1337.data.local.OccurrenceRecordEntity
import com.danielsapps.budget1337.data.local.PaycheckDebtPaymentEntity
import com.danielsapps.budget1337.data.local.SavingsGoalEntity
import com.danielsapps.budget1337.data.model.ItemKind
import com.danielsapps.budget1337.data.model.SurplusAllocationOrder
import com.danielsapps.budget1337.ui.i18n.UiText
import com.danielsapps.budget1337.ui.i18n.pluralUiText
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit

data class BillPaycheckAllocation(
    val billOccurrence: ScheduledOccurrence,
    val allocatedAmountCents: Long,
    val partIndex: Int,
    val totalParts: Int,
    val isSaveAside: Boolean,
    val actionNote: String,
    val actionNoteUiText: UiText = UiText.DynamicString(actionNote)
) {
    val isSplit: Boolean get() = totalParts > 1
    val fractionLabel: String get() = "$partIndex/$totalParts"
}

data class GoalPaycheckAllocation(
    val goal: SavingsGoalEntity,
    val paycheckKey: String,
    val paycheckDate: LocalDate,
    val suggestedAmountCents: Long,
    val paychecksRemaining: Int,
    val isSavedForPaycheck: Boolean,
    val actionNote: String,
    val actionNoteUiText: UiText = UiText.DynamicString(actionNote)
)

data class PriorityDebtPaycheckAllocation(
    val debt: DebtEntity,
    val priorityRank: Int,
    val paycheckKey: String,
    val paycheckDate: LocalDate,
    val suggestedAmountCents: Long,
    val isPaidForPaycheck: Boolean,
    val actionNote: String,
    val actionNoteUiText: UiText = UiText.DynamicString(actionNote)
)

data class PaycheckBucket(
    val paycheckOccurrence: ScheduledOccurrence,
    val paycheckKey: String,
    val billAllocations: List<BillPaycheckAllocation>,
    val goalAllocations: List<GoalPaycheckAllocation>,
    val priorityDebtAllocations: List<PriorityDebtPaycheckAllocation> = emptyList(),
    val maxAllocationPercent: Int = 100
) {
    val paycheckAmountCents: Long get() = paycheckOccurrence.amountCents
    val maxBudgetableCents: Long
        get() = (paycheckAmountCents * maxAllocationPercent.coerceIn(50, 100)) / 100L
    val breathingRoomTargetCents: Long
        get() = (paycheckAmountCents - maxBudgetableCents).coerceAtLeast(0L)
    val totalBillsCents: Long get() = billAllocations.sumOf { it.allocatedAmountCents }
    val saveAsideBillsCents: Long get() = billAllocations.filter { it.isSaveAside }.sumOf { it.allocatedAmountCents }
    val totalGoalSavingsCents: Long get() = goalAllocations.sumOf { it.suggestedAmountCents }
    val totalPriorityDebtExtraCents: Long get() = priorityDebtAllocations.sumOf { it.suggestedAmountCents }
    val totalAllocatedCents: Long get() = totalBillsCents + totalGoalSavingsCents + totalPriorityDebtExtraCents
    val leftoverAfterGoalsCents: Long get() = paycheckAmountCents - totalAllocatedCents
}

data class GoalPaycheckSummary(
    val goal: SavingsGoalEntity,
    val targetDate: LocalDate,
    val remainingCents: Long,
    val paychecksUntilGoal: Int,
    val monthsUntilGoal: Int,
    val suggestedPerCheckCents: Long,
    val suggestedPerMonthCents: Long,
    val isPastDue: Boolean
)

data class MonthlyPaycheckPlan(
    val selectedMonth: YearMonth,
    val buckets: List<PaycheckBucket>,
    val priorMonthCoveredBills: List<BillPaycheckAllocation>,
    val uncoveredBills: List<ScheduledOccurrence>,
    val goalSummaries: List<GoalPaycheckSummary>,
    val totalCheckingCents: Long,
    val totalSavingsCents: Long,
    val totalInvestmentsCents: Long = 0L,
    val maxAllocationPercent: Int = 100,
    val surplusAllocationOrder: SurplusAllocationOrder = SurplusAllocationOrder.GOALS_FIRST
) {
    val uncoveredTotalCents: Long get() = uncoveredBills.sumOf { it.amountCents }
    val checkingCoversUncovered: Boolean get() = totalCheckingCents >= uncoveredTotalCents
}

data class PaycheckDelayResolution(
    /** The target paycheck chosen, or `null` if no paycheck schedule exists and a +7 day fallback was used. */
    val targetPaycheck: ScheduledOccurrence?,
    /** New effective due/display date for the occurrence. */
    val targetEffectiveDate: LocalDate,
    /** Earliest paycheck date permitted to fund this occurrence (prevents Auto-Split from bouncing back). */
    val targetMinPaycheckDate: LocalDate?
)

object PaycheckPlanner {

    private const val MAX_LOOKBACK_DAYS = 62L
    private const val MAX_AUTO_SPLITS = 4
    private const val DELAY_SEARCH_HORIZON_DAYS = 180L
    private const val NO_PAYCHECK_FALLBACK_DAYS = 7L

    fun paycheckKey(occurrence: ScheduledOccurrence): String =
        "${occurrence.item.id}_${occurrence.date.toEpochDay()}"

    fun selectPaycheckItems(items: List<BudgetItemEntity>): List<BudgetItemEntity> {
        val active = items.filter { it.isActive }
        val payroll = active.filter { it.kind == ItemKind.PAYROLL }
        return payroll.ifEmpty { active.filter { it.kind.isIncome } }
    }

    /**
     * Lists upcoming paychecks on or after [fromDate] (within 180 days) so users can pick a
     * specific check to delay a payment to.
     */
    fun listUpcomingPaycheckTargets(
        items: List<BudgetItemEntity>,
        records: List<OccurrenceRecordEntity>,
        fromDate: LocalDate = LocalDate.now(),
        maxCount: Int = 8,
        recordMap: Map<Pair<Long, Long>, OccurrenceRecordEntity>? = null
    ): List<ScheduledOccurrence> {
        val paycheckItems = selectPaycheckItems(items)
        if (paycheckItems.isEmpty() || maxCount <= 0) return emptyList()
        return RecurrenceCalculator.generateOccurrencesForRange(
            items = paycheckItems,
            records = records,
            rangeStart = fromDate,
            rangeEnd = fromDate.plusDays(DELAY_SEARCH_HORIZON_DAYS),
            includeSkipped = false,
            recordMap = recordMap
        ).take(maxCount)
    }

    /**
     * Computes the exact reschedule parameters to move [occurrence] to a specific [targetPaycheck].
     * Preserves the bill's existing due date when [targetPaycheck] is still on or before it (e.g.,
     * deferring an early save-aside share to the final check), and advances the effective date
     * to [targetPaycheck]'s date whenever delaying past the current due date (including past-due items).
     */
    fun resolveDelayToPaycheck(
        occurrence: ScheduledOccurrence,
        targetPaycheck: ScheduledOccurrence
    ): PaycheckDelayResolution {
        val targetCheckDate = targetPaycheck.date
        val newEffectiveDate = if (occurrence.date.isBefore(targetCheckDate)) {
            targetCheckDate
        } else {
            occurrence.date
        }
        return PaycheckDelayResolution(
            targetPaycheck = targetPaycheck,
            targetEffectiveDate = newEffectiveDate,
            targetMinPaycheckDate = targetCheckDate
        )
    }

    /**
     * Resolves the next appropriate paycheck to delay [occurrence] to:
     * - When [fromPaycheckDate] is provided (e.g., tapped Skip on a specific paycheck bucket or
     *   save-aside row), picks the first paycheck strictly after [fromPaycheckDate] that is also
     *   on or after [today] (skipping already-passed paychecks).
     * - When [fromPaycheckDate] is null and [occurrence] is past due (`date < today`), skips all
     *   past paychecks and targets the first upcoming paycheck on or after [today].
     * - When [fromPaycheckDate] is null and [occurrence] is current/upcoming, locates its current
     *   funding paycheck (if any) and advances to the next paycheck after it (or Check #1 after the
     *   due date if the bill was uncovered before the first paycheck).
     * - Falls back to shifting forward by 7 days if no paycheck schedule exists.
     */
    fun resolveDelayToNextPaycheck(
        occurrence: ScheduledOccurrence,
        fromPaycheckDate: LocalDate? = null,
        items: List<BudgetItemEntity>,
        records: List<OccurrenceRecordEntity>,
        today: LocalDate = LocalDate.now(),
        recordMap: Map<Pair<Long, Long>, OccurrenceRecordEntity>? = null
    ): PaycheckDelayResolution {
        val paycheckItems = selectPaycheckItems(items)
        if (paycheckItems.isEmpty()) {
            val anchor = if (occurrence.date.isBefore(today)) today else occurrence.date
            return PaycheckDelayResolution(
                targetPaycheck = null,
                targetEffectiveDate = anchor.plusDays(NO_PAYCHECK_FALLBACK_DAYS),
                targetMinPaycheckDate = null
            )
        }

        val resolvedRecordMap = recordMap ?: records.associateBy { it.budgetItemId to it.scheduledDateEpochDay }
        val searchStart = minOf(today, occurrence.date).minusDays(MAX_LOOKBACK_DAYS)
        val searchEnd = maxOf(today, occurrence.date).plusDays(DELAY_SEARCH_HORIZON_DAYS)
        val paychecks = RecurrenceCalculator.generateOccurrencesForRange(
            items = paycheckItems,
            records = records,
            rangeStart = searchStart,
            rangeEnd = searchEnd,
            includeSkipped = false,
            recordMap = resolvedRecordMap
        )

        val minTargetDate: LocalDate = when {
            fromPaycheckDate != null -> {
                if (fromPaycheckDate.isBefore(today)) today else fromPaycheckDate.plusDays(1)
            }
            occurrence.isPastDue(today) -> today
            else -> {
                val minFloor = occurrence.minPaycheckDate
                val currentCheck = paychecks
                    .filter { p ->
                        !p.date.isAfter(occurrence.date) &&
                            ChronoUnit.DAYS.between(p.date, occurrence.date) <= MAX_LOOKBACK_DAYS &&
                            (minFloor == null || !p.date.isBefore(minFloor))
                    }
                    .maxByOrNull { it.date }

                if (currentCheck == null) {
                    // Uncovered bill ("Due Before First Paycheck") -> move to first check after due date (and >= today)
                    maxOf(today, occurrence.date.plusDays(1))
                } else if (currentCheck.date.isBefore(today)) {
                    // Current check already passed -> move to first check on or after today
                    today
                } else {
                    // Current check is today or future -> move to next check strictly after it
                    currentCheck.date.plusDays(1)
                }
            }
        }

        val nextCheck = paychecks.firstOrNull { !it.date.isBefore(minTargetDate) }
        if (nextCheck != null) {
            return resolveDelayToPaycheck(occurrence, nextCheck)
        }

        val anchor = maxOf(today, occurrence.date)
        return PaycheckDelayResolution(
            targetPaycheck = null,
            targetEffectiveDate = anchor.plusDays(NO_PAYCHECK_FALLBACK_DAYS),
            targetMinPaycheckDate = null
        )
    }

    /**
     * Computes a per-goal multi-month savings breakdown using the user's actual recurring
     * payroll/income schedule across all months between [fromDate] and each goal's target date.
     * Goals with [SavingsGoalEntity.includeInPaycheckPlan] == false are treated as manual goals
     * with no suggested per-check / per-month savings requirement or past-due warning.
     */
    fun computeGoalSummary(
        goal: SavingsGoalEntity,
        items: List<BudgetItemEntity>,
        records: List<OccurrenceRecordEntity>,
        contributions: List<GoalContributionEntity>,
        fromDate: LocalDate = LocalDate.now(),
        recordMap: Map<Pair<Long, Long>, OccurrenceRecordEntity>? = null,
        precomputedPaychecks: List<ScheduledOccurrence>? = null
    ): GoalPaycheckSummary {
        val targetDate = LocalDate.ofEpochDay(goal.targetDateEpochDay)
        val remaining = goal.remainingCents

        if (goal.isCompleted || remaining <= 0L) {
            return GoalPaycheckSummary(
                goal = goal,
                targetDate = targetDate,
                remainingCents = 0L,
                paychecksUntilGoal = 0,
                monthsUntilGoal = 0,
                suggestedPerCheckCents = 0L,
                suggestedPerMonthCents = 0L,
                isPastDue = false
            )
        }

        if (!goal.includeInPaycheckPlan) {
            return GoalPaycheckSummary(
                goal = goal,
                targetDate = targetDate,
                remainingCents = remaining,
                paychecksUntilGoal = 0,
                monthsUntilGoal = 0,
                suggestedPerCheckCents = 0L,
                suggestedPerMonthCents = 0L,
                isPastDue = false
            )
        }

        val isPastDue = targetDate.isBefore(fromDate)

        val cappedTarget = if (targetDate.isAfter(fromDate.plusYears(10))) {
            fromDate.plusYears(10)
        } else {
            targetDate
        }
        val savedKeys = contributions
            .asSequence()
            .filter { it.goalId == goal.id && it.paycheckKey != null }
            .mapNotNull { it.paycheckKey }
            .toSet()

        val checksCount = if (!cappedTarget.isBefore(fromDate)) {
            if (precomputedPaychecks != null) {
                precomputedPaychecks.count { p ->
                    !p.date.isBefore(fromDate) && !p.date.isAfter(cappedTarget) && paycheckKey(p) !in savedKeys
                }
            } else {
                val paycheckItems = selectPaycheckItems(items)
                if (paycheckItems.isNotEmpty()) {
                    RecurrenceCalculator.generateOccurrencesForRange(
                        items = paycheckItems,
                        records = records,
                        rangeStart = fromDate,
                        rangeEnd = cappedTarget,
                        recordMap = recordMap
                    ).count { paycheckKey(it) !in savedKeys }
                } else {
                    0
                }
            }
        } else {
            0
        }
        val monthsCount = if (targetDate.isBefore(fromDate)) {
            0
        } else {
            (ChronoUnit.MONTHS.between(YearMonth.from(fromDate), YearMonth.from(targetDate)).toInt() + 1)
                .coerceAtLeast(1)
        }

        val perCheck = if (checksCount > 0) {
            (remaining + checksCount - 1L) / checksCount
        } else {
            remaining
        }
        val perMonth = if (monthsCount > 0) {
            (remaining + monthsCount - 1L) / monthsCount
        } else {
            remaining
        }

        return GoalPaycheckSummary(
            goal = goal,
            targetDate = targetDate,
            remainingCents = remaining,
            paychecksUntilGoal = checksCount,
            monthsUntilGoal = monthsCount,
            suggestedPerCheckCents = perCheck,
            suggestedPerMonthCents = perMonth,
            isPastDue = isPastDue
        )
    }

    /**
     * Organizes bills into the best preceding paychecks for [selectedMonth], splitting large
     * bills into fractional parts ("1/2", "2/3", etc.) with "Save for..." notes whenever needed
     * or configured, and attaches multi-month savings goal transfers to each paycheck bucket.
     */
    fun buildMonthlyPlan(
        selectedMonth: YearMonth,
        items: List<BudgetItemEntity>,
        records: List<OccurrenceRecordEntity>,
        goals: List<SavingsGoalEntity>,
        goalContributions: List<GoalContributionEntity>,
        accounts: List<BankAccountEntity>,
        today: LocalDate = LocalDate.now(),
        recordMap: Map<Pair<Long, Long>, OccurrenceRecordEntity>? = null,
        debts: List<DebtEntity> = emptyList(),
        paycheckDebtPayments: List<PaycheckDebtPaymentEntity> = emptyList(),
        maxAllocationPercent: Int = 100,
        surplusAllocationOrder: SurplusAllocationOrder = SurplusAllocationOrder.GOALS_FIRST,
        debtPromos: List<DebtPromoEntity> = emptyList()
    ): MonthlyPaycheckPlan {
        val effectiveCapPercent = maxAllocationPercent.coerceIn(50, 100)
        val resolvedRecordMap = recordMap ?: records.associateBy { it.budgetItemId to it.scheduledDateEpochDay }
        var totalChecking = 0L
        var totalSavings = 0L
        var totalInvestments = 0L
        for (acc in accounts) {
            when {
                acc.type.isSpendableCash -> totalChecking += acc.balanceCents
                acc.type.isSavingsLike -> totalSavings += acc.balanceCents
                acc.type.isInvestmentOrBenefit -> totalInvestments += acc.balanceCents
            }
        }

        val paycheckItems = selectPaycheckItems(items)
        val expenseItems = items.filter { it.isActive && it.kind.isExpense }
        val zeroBalanceDebtIds = debts.asSequence()
            .filter { it.currentBalanceCents <= 0L }
            .map { it.id }
            .toSet()
        val zeroBalancePromoIds = debtPromos.asSequence()
            .filter { it.currentBalanceCents <= 0L }
            .map { it.id }
            .toSet()

        // Look back 2 months so 3-4 part splits for early-month bills have preceding paychecks,
        // and look ahead 1 month so late-month paychecks reserve "Save for..." portions for next month's early bills.
        val paycheckRangeStart = selectedMonth.minusMonths(2).atDay(1)
        val horizonEnd = selectedMonth.plusMonths(1).atEndOfMonth()
        val billRangeStart = selectedMonth.minusMonths(1).atDay(1)

        val allPaychecks = RecurrenceCalculator.generateOccurrencesForRange(
            items = paycheckItems,
            records = records,
            rangeStart = paycheckRangeStart,
            rangeEnd = horizonEnd,
            recordMap = resolvedRecordMap
        )
        val allBills = RecurrenceCalculator.generateOccurrencesForRange(
            items = expenseItems,
            records = records,
            rangeStart = billRangeStart,
            rangeEnd = horizonEnd,
            recordMap = resolvedRecordMap,
            zeroBalanceDebtIds = zeroBalanceDebtIds,
            zeroBalancePromoIds = zeroBalancePromoIds
        )

        val remainingByPaycheck = mutableMapOf<String, Long>()
        val allocationsByPaycheck = mutableMapOf<String, MutableList<BillPaycheckAllocation>>()
        for (p in allPaychecks) {
            val key = paycheckKey(p)
            // Seed capacity with the user's max paycheck allocation % so Auto Split protects breathing room.
            remainingByPaycheck[key] = (p.amountCents * effectiveCapPercent) / 100L
            allocationsByPaycheck[key] = mutableListOf()
        }

        val uncoveredSelectedMonthBills = mutableListOf<ScheduledOccurrence>()
        val priorMonthCoveredForSelected = mutableListOf<BillPaycheckAllocation>()

        val coveredBills = mutableListOf<BillWithEligible>()
        for (bill in allBills) {
            val isSelectedMonthBill = YearMonth.from(bill.date) == selectedMonth
            val minPaycheckDate = bill.minPaycheckDate
            val eligible = allPaychecks
                .filter { p ->
                    !p.date.isAfter(bill.date) &&
                        ChronoUnit.DAYS.between(p.date, bill.date) <= MAX_LOOKBACK_DAYS &&
                        (minPaycheckDate == null || !p.date.isBefore(minPaycheckDate))
                }
                .sortedByDescending { it.date } // newest (proper check closest to due date) first

            if (eligible.isEmpty()) {
                if (isSelectedMonthBill) {
                    uncoveredSelectedMonthBills.add(bill)
                }
            } else {
                coveredBills.add(BillWithEligible(bill, eligible))
            }
        }

        fun commitBillPlan(
            entry: BillWithEligible,
            plan: List<Pair<ScheduledOccurrence, Long>>
        ) {
            val bill = entry.bill
            val eligible = entry.eligibleNewestFirst
            val isSelectedMonthBill = YearMonth.from(bill.date) == selectedMonth
            val totalParts = plan.size
            plan.forEachIndexed { idx, (check, partCents) ->
                val partNum = idx + 1
                val checkKey = paycheckKey(check)
                val isProperCheck = checkKey == paycheckKey(eligible.first())
                val isSaveAside = if (totalParts == 1) {
                    !isProperCheck || YearMonth.from(check.date) != YearMonth.from(bill.date)
                } else {
                    partNum < totalParts
                }
                val dueDateText = Formatters.formatMonthDay(bill.date)
                val note = when {
                    totalParts == 1 && isSaveAside ->
                        "Save for ${bill.item.title} (due $dueDateText)"
                    totalParts == 1 ->
                        "Pay by $dueDateText"
                    isSaveAside ->
                        "Save ${Formatters.formatCents(partCents)} for ${bill.item.title} (due $dueDateText)"
                    else ->
                        "Final part — pay ${Formatters.formatCents(bill.amountCents)} by $dueDateText"
                }
                val noteUiText = when {
                    totalParts == 1 && isSaveAside -> UiText.StringResource(
                        R.string.plan_note_save_for_bill,
                        listOf(bill.item.title, dueDateText)
                    )
                    totalParts == 1 -> UiText.StringResource(
                        R.string.plan_note_pay_by,
                        listOf(dueDateText)
                    )
                    isSaveAside -> UiText.StringResource(
                        R.string.plan_note_save_part_for_bill,
                        listOf(Formatters.formatCents(partCents), bill.item.title, dueDateText)
                    )
                    else -> UiText.StringResource(
                        R.string.plan_note_final_part,
                        listOf(Formatters.formatCents(bill.amountCents), dueDateText)
                    )
                }
                val allocation = BillPaycheckAllocation(
                    billOccurrence = bill,
                    allocatedAmountCents = partCents,
                    partIndex = partNum,
                    totalParts = totalParts,
                    isSaveAside = isSaveAside,
                    actionNote = note,
                    actionNoteUiText = noteUiText
                )
                allocationsByPaycheck[checkKey]?.add(allocation)
                remainingByPaycheck[checkKey] = (remainingByPaycheck[checkKey] ?: 0L) - partCents

                if (isSelectedMonthBill && YearMonth.from(check.date) < selectedMonth) {
                    priorMonthCoveredForSelected.add(allocation)
                }
            }
        }

        // Phase 1: Fixed user preferences allocate first:
        //   1. Explicit splits (paycheckSplitCount >= 2) reserve their chosen shares.
        //   2. Explicit "Pay in Full" (paycheckSplitCount == 1) allocate whole to their proper check.
        val fixedBills = coveredBills
            .filter { it.bill.item.paycheckSplitCount != 0 }
            .sortedWith(
                compareBy<BillWithEligible> { if (it.bill.item.paycheckSplitCount >= 2) 0 else 1 }
                    .thenBy { it.properCheckDate }
                    .thenBy { it.bill.amountCents }
                    .thenBy { it.bill.date }
                    .thenBy { it.bill.item.title.lowercase() }
            )

        // Track explicit splits ending on each proper check window so auto allocation avoids
        // creating a second split between the same checks when a smaller bill can move in full.
        val fixedSplitsByProperCheckKey = mutableMapOf<String, Int>()
        for (entry in fixedBills) {
            val plan = allocateBillAcrossPaychecks(entry.bill, entry.eligibleNewestFirst, remainingByPaycheck)
            commitBillPlan(entry, plan)
            if (plan.size > 1) {
                val properKey = paycheckKey(entry.eligibleNewestFirst.first())
                fixedSplitsByProperCheckKey[properKey] = (fixedSplitsByProperCheckKey[properKey] ?: 0) + 1
            }
        }

        // Phase 2: Auto (paycheckSplitCount == 0) bills grouped chronologically by proper check.
        // Minimizes the number of split items across checks; whenever > 1 item would split,
        // moves smaller payment(s) 100% in full into an earlier eligible check if capacity allows.
        val autoGroupsByCheck = coveredBills
            .filter { it.bill.item.paycheckSplitCount == 0 }
            .groupBy { paycheckKey(it.eligibleNewestFirst.first()) }
            .values
            .sortedBy { it.first().properCheckDate }

        for (rawGroup in autoGroupsByCheck) {
            val group = rawGroup.sortedWith(
                compareBy<BillWithEligible> { it.bill.amountCents }
                    .thenBy { it.bill.date }
                    .thenBy { it.bill.item.title.lowercase() }
            )
            val properKey = paycheckKey(group.first().eligibleNewestFirst.first())
            val fixedSplitsOnWindow = fixedSplitsByProperCheckKey[properKey] ?: 0
            val plans = allocateAutoGroupMinimizingSplits(
                group = group,
                properCheckKey = properKey,
                remainingByPaycheck = remainingByPaycheck,
                fixedSplitsOnWindow = fixedSplitsOnWindow
            )
            group.forEachIndexed { idx, entry ->
                commitBillPlan(entry, plans[idx])
            }
        }

        // Compute multi-month goal summaries starting from today (or selectedMonth if viewing future),
        // sharing a single paycheck occurrence scan across all active auto-budgeted goals.
        val goalRefDate = if (selectedMonth.atDay(1).isAfter(today)) selectedMonth.atDay(1) else today
        val maxGoalHorizon = goalRefDate.plusYears(10)
        val maxGoalTarget = goals
            .asSequence()
            .filter { it.includeInPaycheckPlan && !it.isCompleted && it.remainingCents > 0L }
            .map { LocalDate.ofEpochDay(it.targetDateEpochDay) }
            .filter { !it.isBefore(goalRefDate) }
            .maxOrNull()
            ?.let { if (it.isAfter(maxGoalHorizon)) maxGoalHorizon else it }

        val precomputedGoalPaychecks = if (maxGoalTarget != null && paycheckItems.isNotEmpty()) {
            RecurrenceCalculator.generateOccurrencesForRange(
                items = paycheckItems,
                records = records,
                rangeStart = goalRefDate,
                rangeEnd = maxGoalTarget,
                recordMap = resolvedRecordMap
            )
        } else {
            emptyList()
        }

        val goalSummaries = goals.map { goal ->
            computeGoalSummary(
                goal = goal,
                items = items,
                records = records,
                contributions = goalContributions,
                fromDate = goalRefDate,
                recordMap = resolvedRecordMap,
                precomputedPaychecks = precomputedGoalPaychecks
            )
        }
        val summaryByGoalId = goalSummaries.associateBy { it.goal.id }
        val contributionByGoalAndKey = goalContributions
            .filter { it.paycheckKey != null }
            .associateBy { it.goalId to it.paycheckKey!! }

        val remainingGoalNeed = goals
            .filter { it.includeInPaycheckPlan && !it.isCompleted && it.remainingCents > 0L }
            .associate { it.id to it.remainingCents }
            .toMutableMap()

        // Priority debt tracking: subtract unpaid scheduled bills linked to each debt in selectedMonth
        // so extra payoff suggestions never exceed remaining principal.
        val debtMap = debts.associateBy { it.id }
        val prioritizedDebts = debts
            .filter { it.priorityRank > 0 && it.currentBalanceCents > 0L }
            .sortedBy { it.priorityRank }
        val scheduledUnpaidDebtBillsByDebtId = allBills
            .asSequence()
            .filter { !it.isCompleted && YearMonth.from(it.date) == selectedMonth && it.item.linkedDebtId != null }
            .groupingBy { it.item.linkedDebtId!! }
            .fold(0L) { acc, occ -> acc + occ.amountCents }
        val remainingPriorityBalance = prioritizedDebts.associate { debt ->
            val scheduled = scheduledUnpaidDebtBillsByDebtId[debt.id] ?: 0L
            debt.id to (debt.currentBalanceCents - scheduled).coerceAtLeast(0L)
        }.toMutableMap()
        val paymentsByPaycheckKey = paycheckDebtPayments.groupBy { it.paycheckKey }

        // Build final buckets for paychecks landing in selectedMonth
        val selectedPaychecks = allPaychecks
            .filter { YearMonth.from(it.date) == selectedMonth }
            .sortedBy { it.date }

        val buckets = selectedPaychecks.map { paycheck ->
            val key = paycheckKey(paycheck)
            val billAllocs = allocationsByPaycheck[key]
                .orEmpty()
                .sortedWith(
                    compareBy<BillPaycheckAllocation> { it.isSaveAside }
                        .thenBy { it.billOccurrence.date }
                        .thenByDescending { it.allocatedAmountCents }
                )

            val maxBudgetableCents = (paycheck.amountCents * effectiveCapPercent) / 100L
            val totalBillsCents = billAllocs.sumOf { it.allocatedAmountCents }

            // 1. Always preserve already-saved goal transfers and already-paid priority debt payments.
            val goalAllocById = mutableMapOf<Long, GoalPaycheckAllocation>()
            for (goal in goals) {
                if (!goal.includeInPaycheckPlan) continue
                val existingContribution = contributionByGoalAndKey[goal.id to key] ?: continue
                val summary = summaryByGoalId[goal.id] ?: continue
                goalAllocById[goal.id] = GoalPaycheckAllocation(
                    goal = goal,
                    paycheckKey = key,
                    paycheckDate = paycheck.date,
                    suggestedAmountCents = existingContribution.amountCents,
                    paychecksRemaining = summary.paychecksUntilGoal,
                    isSavedForPaycheck = true,
                    actionNote = "Saved ${Formatters.formatCents(existingContribution.amountCents)} for ${goal.name}",
                    actionNoteUiText = UiText.StringResource(
                        R.string.plan_note_saved_for_goal,
                        listOf(Formatters.formatCents(existingContribution.amountCents), goal.name)
                    )
                )
            }

            val paidPriorityDebtAllocs = mutableListOf<PriorityDebtPaycheckAllocation>()
            val paidDebtIdsOnCheck = mutableSetOf<Long>()
            for (payment in paymentsByPaycheckKey[key].orEmpty()) {
                val debt = debtMap[payment.debtId] ?: continue
                paidDebtIdsOnCheck.add(debt.id)
                val rankLabel = if (debt.priorityRank > 0) "#${debt.priorityRank} priority" else "priority"
                val rankUiText = if (debt.priorityRank > 0) {
                    UiText.StringResource(R.string.plan_note_priority_rank_lower, listOf(debt.priorityRank))
                } else {
                    UiText.StringResource(R.string.plan_note_priority_lower)
                }
                paidPriorityDebtAllocs.add(
                    PriorityDebtPaycheckAllocation(
                        debt = debt,
                        priorityRank = debt.priorityRank,
                        paycheckKey = key,
                        paycheckDate = paycheck.date,
                        suggestedAmountCents = payment.amountCents,
                        isPaidForPaycheck = true,
                        actionNote = "Paid ${Formatters.formatCents(payment.amountCents)} extra toward $rankLabel debt (${debt.name})",
                        actionNoteUiText = UiText.StringResource(
                            R.string.plan_note_paid_extra_priority,
                            listOf(Formatters.formatCents(payment.amountCents), rankUiText, debt.name)
                        )
                    )
                )
            }

            val alreadyCommittedCents = totalBillsCents +
                goalAllocById.values.sumOf { it.suggestedAmountCents } +
                paidPriorityDebtAllocs.sumOf { it.suggestedAmountCents }
            var remainingCapRoom = (maxBudgetableCents - alreadyCommittedCents).coerceAtLeast(0L)

            val suggestedPriorityDebtAllocs = mutableListOf<PriorityDebtPaycheckAllocation>()

            fun allocateGoalsPass() {
                for (goal in goals) {
                    if (!goal.includeInPaycheckPlan || goal.id in goalAllocById) continue
                    val summary = summaryByGoalId[goal.id] ?: continue
                    val needLeft = remainingGoalNeed[goal.id] ?: 0L
                    if (goal.isCompleted || needLeft <= 0L || paycheck.date.isAfter(summary.targetDate)) continue
                    if (remainingCapRoom <= 0L) break
                    val desired = minOf(summary.suggestedPerCheckCents, needLeft)
                    val allocated = minOf(desired, remainingCapRoom)
                    if (allocated <= 0L) continue
                    remainingCapRoom -= allocated
                    remainingGoalNeed[goal.id] = (needLeft - allocated).coerceAtLeast(0L)
                    val checksText = if (summary.paychecksUntilGoal > 0) {
                        "${Formatters.pluralize(summary.paychecksUntilGoal, "paycheck")} left"
                    } else {
                        "Due soon"
                    }
                    val checksUiText = if (summary.paychecksUntilGoal > 0) {
                        UiText.StringResource(
                            R.string.plan_note_checks_left,
                            listOf(pluralUiText(summary.paychecksUntilGoal, R.string.count_paycheck_one, R.string.count_paycheck_other))
                        )
                    } else {
                        UiText.StringResource(R.string.plan_note_due_soon)
                    }
                    val capNote = if (allocated < desired) " • capped at $effectiveCapPercent%" else ""
                    val capUiText = if (allocated < desired) {
                        UiText.StringResource(R.string.plan_note_capped_suffix, listOf(effectiveCapPercent))
                    } else {
                        UiText.DynamicString("")
                    }
                    val targetDateStr = Formatters.formatDate(summary.targetDate)
                    goalAllocById[goal.id] = GoalPaycheckAllocation(
                        goal = goal,
                        paycheckKey = key,
                        paycheckDate = paycheck.date,
                        suggestedAmountCents = allocated,
                        paychecksRemaining = summary.paychecksUntilGoal,
                        isSavedForPaycheck = false,
                        actionNote = "Save for ${goal.name} (target $targetDateStr • $checksText$capNote)",
                        actionNoteUiText = UiText.StringResource(
                            R.string.plan_note_save_for_goal,
                            listOf(goal.name, targetDateStr, checksUiText, capUiText)
                        )
                    )
                }
            }

            fun allocatePriorityDebtsPass() {
                for (debt in prioritizedDebts) {
                    if (debt.id in paidDebtIdsOnCheck) continue
                    val balanceLeft = remainingPriorityBalance[debt.id] ?: 0L
                    if (balanceLeft <= 0L) continue
                    if (remainingCapRoom <= 0L) break
                    val allocated = minOf(balanceLeft, remainingCapRoom)
                    if (allocated <= 0L) continue
                    remainingCapRoom -= allocated
                    remainingPriorityBalance[debt.id] = (balanceLeft - allocated).coerceAtLeast(0L)
                    suggestedPriorityDebtAllocs.add(
                        PriorityDebtPaycheckAllocation(
                            debt = debt,
                            priorityRank = debt.priorityRank,
                            paycheckKey = key,
                            paycheckDate = paycheck.date,
                            suggestedAmountCents = allocated,
                            isPaidForPaycheck = false,
                            actionNote = "Extra payoff toward #${debt.priorityRank} priority debt (${debt.name})",
                            actionNoteUiText = UiText.StringResource(
                                R.string.plan_note_extra_priority_payoff,
                                listOf(debt.priorityRank, debt.name)
                            )
                        )
                    )
                }
            }

            when (surplusAllocationOrder) {
                SurplusAllocationOrder.GOALS_FIRST -> {
                    allocateGoalsPass()
                    allocatePriorityDebtsPass()
                }
                SurplusAllocationOrder.PRIORITY_DEBTS_FIRST -> {
                    allocatePriorityDebtsPass()
                    allocateGoalsPass()
                }
            }

            val goalAllocs = goals.mapNotNull { goalAllocById[it.id] }
            val priorityDebtAllocs = (paidPriorityDebtAllocs + suggestedPriorityDebtAllocs).sortedWith(
                compareBy<PriorityDebtPaycheckAllocation> {
                    if (it.priorityRank > 0) it.priorityRank else Int.MAX_VALUE
                }.thenBy { it.debt.name.lowercase() }
            )

            PaycheckBucket(
                paycheckOccurrence = paycheck,
                paycheckKey = key,
                billAllocations = billAllocs,
                goalAllocations = goalAllocs,
                priorityDebtAllocations = priorityDebtAllocs,
                maxAllocationPercent = effectiveCapPercent
            )
        }

        return MonthlyPaycheckPlan(
            selectedMonth = selectedMonth,
            buckets = buckets,
            priorMonthCoveredBills = priorMonthCoveredForSelected.sortedBy { it.billOccurrence.date },
            uncoveredBills = uncoveredSelectedMonthBills,
            goalSummaries = goalSummaries,
            totalCheckingCents = totalChecking,
            totalSavingsCents = totalSavings,
            totalInvestmentsCents = totalInvestments,
            maxAllocationPercent = effectiveCapPercent,
            surplusAllocationOrder = surplusAllocationOrder
        )
    }

    private data class BillWithEligible(
        val bill: ScheduledOccurrence,
        val eligibleNewestFirst: List<ScheduledOccurrence>
    ) {
        val properCheckDate: LocalDate get() = eligibleNewestFirst.first().date
    }

    private data class AutoGroupEvaluation(
        val plans: List<List<Pair<ScheduledOccurrence, Long>>>,
        val totalSplits: Int,
        val totalSplitParts: Int,
        val movedEarlyCents: Long,
        val movedEarlyCount: Int,
        val earlierCheckDistance: Int,
        val totalDeficitCents: Long
    ) : Comparable<AutoGroupEvaluation> {
        override fun compareTo(other: AutoGroupEvaluation): Int {
            return compareValuesBy(
                this,
                other,
                { it.totalSplits },
                { it.totalSplitParts },
                { it.movedEarlyCents },
                { it.movedEarlyCount },
                { it.earlierCheckDistance }
            )
        }
    }

    private class AutoGroupContext(
        val group: List<BillWithEligible>,
        val properSlot: Int,
        val baseRem: LongArray,
        val slotsByEntry: Array<IntArray>
    )

    /**
     * Allocates all auto-mode bills sharing [properCheckKey], minimizing the number of split items.
     * When the baseline smallest-first allocation splits <= 1 item on the window (including any
     * explicit splits), bills remain on their proper check. Whenever > 1 item would split between
     * checks, moves smaller payment(s) 100% in full into an earlier eligible check (respecting
     * `minPaycheckDate` and paycheck capacities) to reduce the split count as far as possible.
     */
    private fun allocateAutoGroupMinimizingSplits(
        group: List<BillWithEligible>,
        properCheckKey: String,
        remainingByPaycheck: Map<String, Long>,
        fixedSplitsOnWindow: Int
    ): List<List<Pair<ScheduledOccurrence, Long>>> {
        // Build compact primitive slot arrays for only the checks referenced by this group
        // so subset simulation avoids HashMap clones and paycheckKey string formatting.
        val slotIndexByKey = LinkedHashMap<String, Int>(8)
        slotIndexByKey[properCheckKey] = 0
        val slotsByEntry = Array(group.size) { idx ->
            val eligible = group[idx].eligibleNewestFirst
            IntArray(eligible.size) { pos ->
                val key = paycheckKey(eligible[pos])
                slotIndexByKey.getOrPut(key) { slotIndexByKey.size }
            }
        }
        val baseRem = LongArray(slotIndexByKey.size)
        for ((key, slot) in slotIndexByKey) {
            baseRem[slot] = remainingByPaycheck[key] ?: 0L
        }
        val ctx = AutoGroupContext(
            group = group,
            properSlot = 0,
            baseRem = baseRem,
            slotsByEntry = slotsByEntry
        )

        val baseline = simulateAutoGroup(
            ctx = ctx,
            fixedSplitsOnWindow = fixedSplitsOnWindow,
            earlyMovedIndices = emptySet(),
            preferLargestFittingOnProperCheck = false,
            preferFullEarlierWhenAlreadySplit = false
        )!!

        if (baseline.totalSplits <= 1) {
            return baseline.plans
        }

        var best = baseline

        fun consider(earlyMovedIndices: Set<Int>) {
            for (largestFirst in listOf(false, true)) {
                val candidate = simulateAutoGroup(
                    ctx = ctx,
                    fixedSplitsOnWindow = fixedSplitsOnWindow,
                    earlyMovedIndices = earlyMovedIndices,
                    preferLargestFittingOnProperCheck = largestFirst,
                    preferFullEarlierWhenAlreadySplit = true
                ) ?: continue
                if (candidate.totalDeficitCents <= baseline.totalDeficitCents && candidate < best) {
                    best = candidate
                }
            }
        }

        // First test avoiding extra splits without pre-moving whole bills (handles explicit-split + overflow).
        consider(emptySet())

        // Movable candidates (already sorted smallest-first; bills delayed to this check via minPaycheckDate
        // have eligibleNewestFirst.size == 1 and are naturally excluded).
        val movableIndices = group.indices.filter { group[it].eligibleNewestFirst.size >= 2 }
        if (movableIndices.isEmpty()) {
            return best.plans
        }

        val searchPool = movableIndices.take(12)
        val firstSlots = slotsByEntry[0]
        var totalEarlierRoom = 0L
        val maxEarlier = minOf(MAX_AUTO_SPLITS, firstSlots.size)
        for (pos in 1 until maxEarlier) {
            val room = baseRem[firstSlots[pos]]
            if (room > 0L) totalEarlierRoom += room
        }

        // Size 1 subsets (single smaller payment moved fully to an earlier check)
        for (i in searchPool) {
            if (group[i].bill.amountCents > totalEarlierRoom) continue
            consider(setOf(i))
        }

        // Size 2 subsets (two smaller payments moved fully to earlier check(s))
        for (a in searchPool.indices) {
            val idxA = searchPool[a]
            val amtA = group[idxA].bill.amountCents
            if (amtA > totalEarlierRoom) continue
            for (b in (a + 1) until searchPool.size) {
                val idxB = searchPool[b]
                if (amtA + group[idxB].bill.amountCents > totalEarlierRoom) continue
                consider(setOf(idxA, idxB))
            }
        }

        // Size 3 subsets only if we still have > 1 split
        if (best.totalSplits > 1 && searchPool.size >= 3) {
            val triplePool = searchPool.take(10)
            for (a in triplePool.indices) {
                val idxA = triplePool[a]
                val amtA = group[idxA].bill.amountCents
                if (amtA > totalEarlierRoom) continue
                for (b in (a + 1) until triplePool.size) {
                    val idxB = triplePool[b]
                    val amtAB = amtA + group[idxB].bill.amountCents
                    if (amtAB > totalEarlierRoom) continue
                    for (c in (b + 1) until triplePool.size) {
                        val idxC = triplePool[c]
                        if (amtAB + group[idxC].bill.amountCents > totalEarlierRoom) continue
                        consider(setOf(idxA, idxB, idxC))
                    }
                }
            }
        }

        // Greedy extension if > 1 split still remains (e.g. many small bills overflowing a tight check)
        if (best.totalSplits > 1 && movableIndices.size > 3) {
            val greedyMoved = mutableSetOf<Int>()
            var greedyBest = best
            while (greedyBest.totalSplits > 1) {
                var bestAddition: Pair<Int, AutoGroupEvaluation>? = null
                for (idx in movableIndices) {
                    if (idx in greedyMoved) continue
                    val nextSet = greedyMoved + idx
                    for (largestFirst in listOf(false, true)) {
                        val candidate = simulateAutoGroup(
                            ctx = ctx,
                            fixedSplitsOnWindow = fixedSplitsOnWindow,
                            earlyMovedIndices = nextSet,
                            preferLargestFittingOnProperCheck = largestFirst,
                            preferFullEarlierWhenAlreadySplit = true
                        ) ?: continue
                        if (candidate.totalDeficitCents <= baseline.totalDeficitCents &&
                            candidate < (bestAddition?.second ?: greedyBest)
                        ) {
                            bestAddition = idx to candidate
                        }
                    }
                }
                if (bestAddition == null) break
                greedyMoved.add(bestAddition.first)
                greedyBest = bestAddition.second
                if (greedyBest < best) best = greedyBest
            }
        }

        return best.plans
    }

    private fun simulateAutoGroup(
        ctx: AutoGroupContext,
        fixedSplitsOnWindow: Int,
        earlyMovedIndices: Set<Int>,
        preferLargestFittingOnProperCheck: Boolean,
        preferFullEarlierWhenAlreadySplit: Boolean
    ): AutoGroupEvaluation? {
        val group = ctx.group
        val simRem = ctx.baseRem.copyOf()
        val plans = arrayOfNulls<List<Pair<ScheduledOccurrence, Long>>>(group.size)
        val assignedSinglePos = IntArray(group.size) { -1 }
        var autoSplitsSoFar = 0

        // 1. Place pre-selected smaller bills 100% in full onto the most recent earlier check that fits.
        for (idx in earlyMovedIndices.sorted()) {
            val entry = group[idx]
            val slots = ctx.slotsByEntry[idx]
            val maxSplits = minOf(MAX_AUTO_SPLITS, slots.size)
            var chosenPos = -1
            for (pos in 1 until maxSplits) {
                if (simRem[slots[pos]] >= entry.bill.amountCents) {
                    chosenPos = pos
                    break
                }
            }
            if (chosenPos == -1) return null
            simRem[slots[chosenPos]] -= entry.bill.amountCents
            plans[idx] = listOf(entry.eligibleNewestFirst[chosenPos] to entry.bill.amountCents)
            assignedSinglePos[idx] = chosenPos
        }

        // 2. Allocate remaining bills on the proper check (either smallest-first or packing larger whole bills first).
        val remainingIndices = group.indices.filter { it !in earlyMovedIndices }
        val allocationOrder = if (preferLargestFittingOnProperCheck) {
            val fitIndices = ArrayList<Int>(remainingIndices.size)
            val overflowIndices = ArrayList<Int>()
            var probeProperRem = simRem[ctx.properSlot]
            for (idx in remainingIndices.sortedByDescending { group[it].bill.amountCents }) {
                val amt = group[idx].bill.amountCents
                if (probeProperRem >= amt) {
                    fitIndices.add(idx)
                    probeProperRem -= amt
                } else {
                    overflowIndices.add(idx)
                }
            }
            overflowIndices.sortBy { group[it].bill.amountCents }
            fitIndices.addAll(overflowIndices)
            fitIndices
        } else {
            remainingIndices
        }

        for (idx in allocationOrder) {
            val entry = group[idx]
            val slots = ctx.slotsByEntry[idx]
            val alreadyHasSplit = (fixedSplitsOnWindow + autoSplitsSoFar) >= 1
            val preferFullEarlier = preferFullEarlierWhenAlreadySplit && alreadyHasSplit
            val bill = entry.bill
            val eligible = entry.eligibleNewestFirst
            val maxSplits = minOf(MAX_AUTO_SPLITS, slots.size)

            val plan: List<Pair<ScheduledOccurrence, Long>> = when {
                slots.size == 1 || simRem[slots[0]] >= bill.amountCents -> {
                    simRem[slots[0]] -= bill.amountCents
                    assignedSinglePos[idx] = 0
                    listOf(eligible[0] to bill.amountCents)
                }
                else -> {
                    var fullPos = -1
                    if (simRem[slots[0]] <= 0L || preferFullEarlier) {
                        for (pos in 1 until maxSplits) {
                            if (simRem[slots[pos]] >= bill.amountCents) {
                                fullPos = pos
                                break
                            }
                        }
                    }
                    if (fullPos != -1) {
                        simRem[slots[fullPos]] -= bill.amountCents
                        assignedSinglePos[idx] = fullPos
                        listOf(eligible[fullPos] to bill.amountCents)
                    } else {
                        var equalK = -1
                        for (k in 2..maxSplits) {
                            val basePart = bill.amountCents / k
                            val maxPart = basePart + (bill.amountCents % k)
                            var allFit = true
                            for (pos in 0 until k) {
                                if (simRem[slots[pos]] < maxPart) {
                                    allFit = false
                                    break
                                }
                            }
                            if (allFit) {
                                equalK = k
                                break
                            }
                        }
                        if (equalK != -1) {
                            val built = equalSplitChronologicalIndexed(bill.amountCents, eligible, slots, equalK, simRem)
                            if (built.size > 1) autoSplitsSoFar++
                            built
                        } else {
                            var capacityPlan: List<Pair<ScheduledOccurrence, Long>>? = null
                            for (k in 2..maxSplits) {
                                var combinedRoom = 0L
                                for (pos in 0 until k) {
                                    val room = simRem[slots[pos]]
                                    if (room > 0L) combinedRoom += room
                                }
                                if (combinedRoom >= bill.amountCents) {
                                    var remainingToPlace = bill.amountCents
                                    val assigned = ArrayList<Pair<ScheduledOccurrence, Long>>(k)
                                    var singlePos = -1
                                    for (pos in 0 until k) {
                                        if (remainingToPlace <= 0L) break
                                        val room = simRem[slots[pos]]
                                        if (room <= 0L) continue
                                        val share = minOf(room, remainingToPlace)
                                        simRem[slots[pos]] -= share
                                        assigned.add(eligible[pos] to share)
                                        singlePos = pos
                                        remainingToPlace -= share
                                    }
                                    if (remainingToPlace == 0L && assigned.isNotEmpty()) {
                                        if (assigned.size == 1) {
                                            assignedSinglePos[idx] = singlePos
                                        } else {
                                            autoSplitsSoFar++
                                            assigned.sortBy { it.first.date }
                                        }
                                        capacityPlan = assigned
                                        break
                                    }
                                }
                            }
                            capacityPlan ?: run {
                                val fallbackK = minOf(2, maxSplits)
                                val built = equalSplitChronologicalIndexed(bill.amountCents, eligible, slots, fallbackK, simRem)
                                if (built.size > 1) autoSplitsSoFar++
                                built
                            }
                        }
                    }
                }
            }
            plans[idx] = plan
        }

        val resolvedPlans = ArrayList<List<Pair<ScheduledOccurrence, Long>>>(group.size)
        var totalSplitParts = 0
        var movedEarlyCents = 0L
        var movedEarlyCount = 0
        var earlierCheckDistance = 0

        for (idx in group.indices) {
            val plan = plans[idx]!!
            resolvedPlans.add(plan)
            if (plan.size > 1) {
                totalSplitParts += plan.size
            } else if (plan.size == 1) {
                val pos = assignedSinglePos[idx]
                if (pos > 0) {
                    movedEarlyCount++
                    movedEarlyCents += group[idx].bill.amountCents
                    earlierCheckDistance += pos
                }
            }
        }

        var totalDeficit = 0L
        for (rem in simRem) {
            if (rem < 0L) totalDeficit -= rem
        }
        return AutoGroupEvaluation(
            plans = resolvedPlans,
            totalSplits = fixedSplitsOnWindow + autoSplitsSoFar,
            totalSplitParts = totalSplitParts,
            movedEarlyCents = movedEarlyCents,
            movedEarlyCount = movedEarlyCount,
            earlierCheckDistance = earlierCheckDistance,
            totalDeficitCents = totalDeficit
        )
    }

    private fun equalSplitChronologicalIndexed(
        totalCents: Long,
        eligibleNewestFirst: List<ScheduledOccurrence>,
        slots: IntArray,
        k: Int,
        simRem: LongArray
    ): List<Pair<ScheduledOccurrence, Long>> {
        val basePart = totalCents / k
        val remainder = totalCents % k
        // eligibleNewestFirst[0..k-1] is newest-first; iterating k-1 downTo 0 is already chronological!
        val result = ArrayList<Pair<ScheduledOccurrence, Long>>(k)
        for (i in 0 until k) {
            val pos = (k - 1) - i
            val partCents = if (i == k - 1) basePart + remainder else basePart
            simRem[slots[pos]] -= partCents
            result.add(eligibleNewestFirst[pos] to partCents)
        }
        return result
    }

    /**
     * Computes chronological `(paycheck, allocatedAmountCents)` shares for explicit-mode [bill]s
     * (`paycheckSplitCount == 1` or `>= 2`).
     */
    private fun allocateBillAcrossPaychecks(
        bill: ScheduledOccurrence,
        eligibleNewestFirst: List<ScheduledOccurrence>,
        remainingByPaycheck: Map<String, Long>
    ): List<Pair<ScheduledOccurrence, Long>> {
        val immediate = eligibleNewestFirst.first()
        val pref = bill.item.paycheckSplitCount

        if (pref == 1 || eligibleNewestFirst.size == 1) {
            return listOf(immediate to bill.amountCents)
        }

        if (pref >= 2) {
            val k = minOf(pref, eligibleNewestFirst.size)
            return equalSplitChronological(bill.amountCents, eligibleNewestFirst.take(k))
        }

        val immediateRemaining = remainingByPaycheck[paycheckKey(immediate)] ?: 0L
        if (immediateRemaining >= bill.amountCents) {
            return listOf(immediate to bill.amountCents)
        }
        val maxSplits = minOf(MAX_AUTO_SPLITS, eligibleNewestFirst.size)
        return equalSplitChronological(bill.amountCents, eligibleNewestFirst.take(minOf(2, maxSplits)))
    }

    private fun equalSplitChronological(
        totalCents: Long,
        checksNewestFirst: List<ScheduledOccurrence>
    ): List<Pair<ScheduledOccurrence, Long>> {
        val sorted = checksNewestFirst.sortedBy { it.date }
        val count = sorted.size
        val basePart = totalCents / count
        val remainder = totalCents % count
        return sorted.mapIndexed { idx, check ->
            val partCents = if (idx == count - 1) basePart + remainder else basePart
            check to partCents
        }
    }
}
