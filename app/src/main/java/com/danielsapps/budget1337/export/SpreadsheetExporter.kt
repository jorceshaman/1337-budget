package com.danielsapps.budget1337.export

import com.danielsapps.budget1337.data.local.BankAccountEntity
import com.danielsapps.budget1337.data.local.BudgetItemEntity
import com.danielsapps.budget1337.data.local.DebtEntity
import com.danielsapps.budget1337.data.local.DebtPromoEntity
import com.danielsapps.budget1337.data.model.PaycheckSplitOption
import com.danielsapps.budget1337.domain.DebtInterestEngine
import com.danielsapps.budget1337.domain.Formatters
import com.danielsapps.budget1337.domain.MonthlyPaycheckPlan
import com.danielsapps.budget1337.domain.ScheduledOccurrence
import java.io.ByteArrayOutputStream
import java.time.YearMonth
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Generates Google Sheets-compatible multi-sheet OOXML (.xlsx) workbooks and CSV exports
 * without external dependencies or OAuth configuration.
 */
object SpreadsheetExporter {

    private sealed class CellValue {
        data class Text(val value: String, val bold: Boolean = false) : CellValue()
        data class Currency(val cents: Long, val bold: Boolean = false) : CellValue()
        data class Percent(val basisPoints: Int) : CellValue()
        data class Formula(val expression: String, val isCurrency: Boolean = true, val bold: Boolean = false) : CellValue()
    }

    private data class SheetSpec(
        val name: String,
        val rows: List<List<CellValue>>
    )

    fun exportToXlsx(
        yearMonth: YearMonth,
        occurrences: List<ScheduledOccurrence>,
        items: List<BudgetItemEntity>,
        debts: List<DebtEntity>,
        accounts: List<BankAccountEntity> = emptyList(),
        paycheckPlan: MonthlyPaycheckPlan? = null,
        debtPromos: List<DebtPromoEntity> = emptyList()
    ): ByteArray {
        val debtMap = debts.associateBy { it.id }
        val accountMap = accounts.associateBy { it.id }
        val promosByDebtId = debtPromos.groupBy { it.debtId }
        val itemsByDebtId = items.filter { it.linkedDebtId != null }.groupBy { it.linkedDebtId!! }

        val incomeOccurrences = occurrences.filter { it.item.kind.isIncome }
        val expenseOccurrences = occurrences.filter { it.item.kind.isExpense }
        val totalIncomeCents = incomeOccurrences.sumOf { it.amountCents }
        val totalExpenseCents = expenseOccurrences.sumOf { it.amountCents }
        val paidExpenseCents = expenseOccurrences.filter { it.isCompleted }.sumOf { it.amountCents }
        val receivedIncomeCents = incomeOccurrences.filter { it.isCompleted }.sumOf { it.amountCents }
        val totalDebtBalance = debts.sumOf { it.currentBalanceCents }
        val totalEstMonthlyInterest = debts.sumOf {
            DebtInterestEngine.calculateDebtMonthlyInterestCents(it, promosByDebtId[it.id].orEmpty())
        }
        val totalCheckingCents = accounts.filter { it.type.isSpendableCash }.sumOf { it.balanceCents }
        val totalSavingsCents = accounts.filter { it.type.isSavingsLike }.sumOf { it.balanceCents }
        val totalInvestmentsCents = accounts.filter { it.type.isInvestmentOrBenefit }.sumOf { it.balanceCents }
        val goalSummaries = paycheckPlan?.goalSummaries.orEmpty()
        val totalGoalSaved = goalSummaries.sumOf { it.goal.savedAmountCents }
        val totalGoalTarget = goalSummaries.sumOf { it.goal.targetAmountCents }

        // Sheet 1: Summary
        val summaryRows = listOf(
            listOf(CellValue.Text("1337 Budgeting - Monthly Report", bold = true), CellValue.Text(Formatters.formatYearMonth(yearMonth), bold = true)),
            emptyList(),
            listOf(CellValue.Text("Metric", bold = true), CellValue.Text("Amount", bold = true)),
            listOf(CellValue.Text("Total Scheduled Income & Paychecks"), CellValue.Currency(totalIncomeCents)),
            listOf(CellValue.Text("Total Scheduled Bills & Debt Payments"), CellValue.Currency(totalExpenseCents)),
            listOf(CellValue.Text("Left Over (Income - Bills/Debt)", bold = true), CellValue.Formula("B4-B5", isCurrency = true, bold = true)),
            listOf(CellValue.Text("Income Received"), CellValue.Currency(receivedIncomeCents)),
            listOf(CellValue.Text("Bills & Debt Paid"), CellValue.Currency(paidExpenseCents)),
            emptyList(),
            listOf(CellValue.Text("Checking & Cash Balance", bold = true), CellValue.Currency(totalCheckingCents, bold = true)),
            listOf(CellValue.Text("Savings, Money Market & CD Balance", bold = true), CellValue.Currency(totalSavingsCents, bold = true)),
            listOf(CellValue.Text("Total Cash & Savings", bold = true), CellValue.Formula("B10+B11", isCurrency = true, bold = true)),
            listOf(CellValue.Text("Investments, Retirement & HSA", bold = true), CellValue.Currency(totalInvestmentsCents, bold = true)),
            listOf(CellValue.Text("Total Assets", bold = true), CellValue.Formula("B12+B13", isCurrency = true, bold = true)),
            listOf(CellValue.Text("Total Goals Saved"), CellValue.Currency(totalGoalSaved)),
            listOf(CellValue.Text("Total Goals Target"), CellValue.Currency(totalGoalTarget)),
            emptyList(),
            listOf(CellValue.Text("Total Active Debt Balance", bold = true), CellValue.Currency(totalDebtBalance, bold = true)),
            listOf(CellValue.Text("Estimated Net Worth (Assets - Debts)", bold = true), CellValue.Formula("B14-B18", isCurrency = true, bold = true)),
            listOf(CellValue.Text("Est. Monthly Interest Across All Debts"), CellValue.Currency(totalEstMonthlyInterest))
        )

        // Sheet 2: Monthly Schedule
        val scheduleRows = mutableListOf<List<CellValue>>()
        scheduleRows.add(
            listOf(
                CellValue.Text("Date", bold = true),
                CellValue.Text("Title", bold = true),
                CellValue.Text("Type", bold = true),
                CellValue.Text("Category", bold = true),
                CellValue.Text("Status", bold = true),
                CellValue.Text("Linked Account", bold = true),
                CellValue.Text("Linked Debt", bold = true),
                CellValue.Text("Income", bold = true),
                CellValue.Text("Bill / Debt", bold = true)
            )
        )
        for (occ in occurrences) {
            val debtName = occ.item.linkedDebtId?.let { debtMap[it]?.name } ?: ""
            val accountName = occ.item.linkedAccountId?.let { accountMap[it]?.name } ?: ""
            val status = when {
                occ.isCompleted && occ.item.kind.isIncome -> "Received"
                occ.isCompleted -> "Paid"
                else -> "Scheduled"
            }
            scheduleRows.add(
                listOf(
                    CellValue.Text(occ.date.toString()),
                    CellValue.Text(occ.item.title),
                    CellValue.Text(occ.item.kind.displayName),
                    CellValue.Text(occ.item.category),
                    CellValue.Text(status),
                    CellValue.Text(accountName),
                    CellValue.Text(debtName),
                    if (occ.item.kind.isIncome) CellValue.Currency(occ.amountCents) else CellValue.Text(""),
                    if (occ.item.kind.isExpense) CellValue.Currency(occ.amountCents) else CellValue.Text("")
                )
            )
        }
        val lastScheduleRow = scheduleRows.size
        if (occurrences.isNotEmpty()) {
            scheduleRows.add(
                listOf(
                    CellValue.Text("TOTALS", bold = true),
                    CellValue.Text(""),
                    CellValue.Text(""),
                    CellValue.Text(""),
                    CellValue.Text(""),
                    CellValue.Text(""),
                    CellValue.Text(""),
                    CellValue.Formula("SUM(H2:H$lastScheduleRow)", isCurrency = true, bold = true),
                    CellValue.Formula("SUM(I2:I$lastScheduleRow)", isCurrency = true, bold = true)
                )
            )
        }

        // Sheet 3: Paycheck Plan (Best Paycheck Organization + Split Bills + Goal Savings)
        val paycheckRows = mutableListOf<List<CellValue>>()
        paycheckRows.add(
            listOf(
                CellValue.Text("Paycheck Date", bold = true),
                CellValue.Text("Paycheck", bold = true),
                CellValue.Text("Entry / Bill / Goal", bold = true),
                CellValue.Text("Due / Goal Date", bold = true),
                CellValue.Text("Split", bold = true),
                CellValue.Text("Action / Save Note", bold = true),
                CellValue.Text("Amount", bold = true)
            )
        )
        if (paycheckPlan != null) {
            if (paycheckPlan.uncoveredBills.isNotEmpty()) {
                paycheckRows.add(
                    listOf(
                        CellValue.Text("Before 1st Check", bold = true),
                        CellValue.Text(
                            if (paycheckPlan.checkingCoversUncovered) "Covered by Checking" else "Needs Checking Cushion",
                            bold = true
                        ),
                        CellValue.Text("Current Checking: ${Formatters.formatCents(paycheckPlan.totalCheckingCents)}"),
                        CellValue.Text(""),
                        CellValue.Text(""),
                        CellValue.Text(""),
                        CellValue.Currency(paycheckPlan.totalCheckingCents, bold = true)
                    )
                )
                for (bill in paycheckPlan.uncoveredBills) {
                    paycheckRows.add(
                        listOf(
                            CellValue.Text(""),
                            CellValue.Text("Checking"),
                            CellValue.Text(bill.item.title),
                            CellValue.Text(bill.date.toString()),
                            CellValue.Text("Full"),
                            CellValue.Text("Pay from Checking before 1st paycheck"),
                            CellValue.Currency(bill.amountCents)
                        )
                    )
                }
                paycheckRows.add(emptyList())
            }

            for (bucket in paycheckPlan.buckets) {
                val headerRowIndex = paycheckRows.size + 1 // 1-based Excel row
                paycheckRows.add(
                    listOf(
                        CellValue.Text(bucket.paycheckOccurrence.date.toString(), bold = true),
                        CellValue.Text(bucket.paycheckOccurrence.item.title, bold = true),
                        CellValue.Text("GROSS PAYCHECK", bold = true),
                        CellValue.Text(""),
                        CellValue.Text(""),
                        CellValue.Text(""),
                        CellValue.Currency(bucket.paycheckAmountCents, bold = true)
                    )
                )
                val firstAllocRow = paycheckRows.size + 1
                for (alloc in bucket.billAllocations) {
                    paycheckRows.add(
                        listOf(
                            CellValue.Text(bucket.paycheckOccurrence.date.toString()),
                            CellValue.Text(bucket.paycheckOccurrence.item.title),
                            CellValue.Text(alloc.billOccurrence.item.title),
                            CellValue.Text(alloc.billOccurrence.date.toString()),
                            CellValue.Text(if (alloc.isSplit) alloc.fractionLabel else "Full"),
                            CellValue.Text(alloc.actionNote),
                            CellValue.Currency(alloc.allocatedAmountCents)
                        )
                    )
                }
                for (goalAlloc in bucket.goalAllocations) {
                    paycheckRows.add(
                        listOf(
                            CellValue.Text(bucket.paycheckOccurrence.date.toString()),
                            CellValue.Text(bucket.paycheckOccurrence.item.title),
                            CellValue.Text("Goal: ${goalAlloc.goal.name}"),
                            CellValue.Text(java.time.LocalDate.ofEpochDay(goalAlloc.goal.targetDateEpochDay).toString()),
                            CellValue.Text("Goal"),
                            CellValue.Text(goalAlloc.actionNote),
                            CellValue.Currency(goalAlloc.suggestedAmountCents)
                        )
                    )
                }
                for (debtAlloc in bucket.priorityDebtAllocations) {
                    val rankTag = if (debtAlloc.priorityRank > 0) "Priority #${debtAlloc.priorityRank}" else "Priority Debt"
                    paycheckRows.add(
                        listOf(
                            CellValue.Text(bucket.paycheckOccurrence.date.toString()),
                            CellValue.Text(bucket.paycheckOccurrence.item.title),
                            CellValue.Text("Priority Debt: ${debtAlloc.debt.name}"),
                            CellValue.Text(""),
                            CellValue.Text(rankTag),
                            CellValue.Text(debtAlloc.actionNote),
                            CellValue.Currency(debtAlloc.suggestedAmountCents)
                        )
                    )
                }
                val lastAllocRow = paycheckRows.size
                val leftoverFormula = if (lastAllocRow >= firstAllocRow) {
                    "G$headerRowIndex-SUM(G$firstAllocRow:G$lastAllocRow)"
                } else {
                    "G$headerRowIndex"
                }
                paycheckRows.add(
                    listOf(
                        CellValue.Text(""),
                        CellValue.Text(""),
                        CellValue.Text("LEFTOVER (BREATHING ROOM)", bold = true),
                        CellValue.Text(""),
                        CellValue.Text(""),
                        CellValue.Text("Save aside bills: ${Formatters.formatCents(bucket.saveAsideBillsCents)} • Cap ${bucket.maxAllocationPercent}%"),
                        CellValue.Formula(leftoverFormula, isCurrency = true, bold = true)
                    )
                )
                paycheckRows.add(emptyList())
            }
        }

        // Sheet 4: Accounts & Goals
        val accountsGoalsRows = mutableListOf<List<CellValue>>()
        accountsGoalsRows.add(
            listOf(
                CellValue.Text("Account", bold = true),
                CellValue.Text("Type", bold = true),
                CellValue.Text("Current Balance", bold = true),
                CellValue.Text("Available Balance", bold = true),
                CellValue.Text("Notes", bold = true)
            )
        )
        for (acc in accounts) {
            accountsGoalsRows.add(
                listOf(
                    CellValue.Text(acc.name),
                    CellValue.Text(acc.type.displayName),
                    CellValue.Currency(acc.balanceCents),
                    acc.availableBalanceCents?.let { CellValue.Currency(it) } ?: CellValue.Text(""),
                    CellValue.Text(acc.notes)
                )
            )
        }
        if (accounts.isNotEmpty()) {
            val lastAccRow = accountsGoalsRows.size
            accountsGoalsRows.add(
                listOf(
                    CellValue.Text("TOTAL ASSETS", bold = true),
                    CellValue.Text(""),
                    CellValue.Formula("SUM(C2:C$lastAccRow)", isCurrency = true, bold = true),
                    CellValue.Text(""),
                    CellValue.Text("")
                )
            )
        }
        accountsGoalsRows.add(emptyList())
        accountsGoalsRows.add(
            listOf(
                CellValue.Text("Savings Goal", bold = true),
                CellValue.Text("Target Date", bold = true),
                CellValue.Text("Target Amount", bold = true),
                CellValue.Text("Saved", bold = true),
                CellValue.Text("Remaining", bold = true),
                CellValue.Text("Checks Left", bold = true),
                CellValue.Text("Suggested / Check", bold = true),
                CellValue.Text("Linked Savings Account", bold = true)
            )
        )
        for (gs in goalSummaries) {
            accountsGoalsRows.add(
                listOf(
                    CellValue.Text(gs.goal.name),
                    CellValue.Text(gs.targetDate.toString()),
                    CellValue.Currency(gs.goal.targetAmountCents),
                    CellValue.Currency(gs.goal.savedAmountCents),
                    CellValue.Currency(gs.remainingCents),
                    CellValue.Text(gs.paychecksUntilGoal.toString()),
                    CellValue.Currency(gs.suggestedPerCheckCents),
                    CellValue.Text(gs.goal.linkedAccountId?.let { accountMap[it]?.name } ?: "")
                )
            )
        }

        // Sheet 5: Budget Rules
        val itemRows = mutableListOf<List<CellValue>>()
        itemRows.add(
            listOf(
                CellValue.Text("Title", bold = true),
                CellValue.Text("Type", bold = true),
                CellValue.Text("Amount", bold = true),
                CellValue.Text("Frequency", bold = true),
                CellValue.Text("Schedule", bold = true),
                CellValue.Text("Paycheck Split", bold = true),
                CellValue.Text("Linked Account", bold = true),
                CellValue.Text("Linked Debt", bold = true),
                CellValue.Text("Auto-Adjust Debt", bold = true),
                CellValue.Text("Active", bold = true)
            )
        )
        for (item in items) {
            itemRows.add(
                listOf(
                    CellValue.Text(item.title),
                    CellValue.Text(item.kind.displayName),
                    CellValue.Currency(item.amountCents),
                    CellValue.Text(item.frequency.displayName),
                    CellValue.Text(Formatters.describeSchedule(item)),
                    CellValue.Text(if (item.kind.isExpense) PaycheckSplitOption.fromSplitCount(item.paycheckSplitCount).label else "—"),
                    CellValue.Text(item.linkedAccountId?.let { accountMap[it]?.name } ?: ""),
                    CellValue.Text(item.linkedDebtId?.let { debtMap[it]?.name } ?: ""),
                    CellValue.Text(if (item.autoApplyToDebtOnDue) "Yes" else "No"),
                    CellValue.Text(if (item.isActive) "Yes" else "No")
                )
            )
        }

        // Sheet 6: Debts & APR
        val debtRows = mutableListOf<List<CellValue>>()
        debtRows.add(
            listOf(
                CellValue.Text("Debt Name", bold = true),
                CellValue.Text("Debt Type", bold = true),
                CellValue.Text("Current Balance", bold = true),
                CellValue.Text("Original Balance", bold = true),
                CellValue.Text("APR", bold = true),
                CellValue.Text("Est. Monthly Interest", bold = true),
                CellValue.Text("Minimum Payment", bold = true),
                CellValue.Text("Auto Monthly Interest", bold = true),
                CellValue.Text("Interest Day", bold = true),
                CellValue.Text("Linked Recurring Items", bold = true)
            )
        )
        for (debt in debts) {
            val linkedNames = itemsByDebtId[debt.id].orEmpty().joinToString(", ") { it.title }
            val monthlyInterest = DebtInterestEngine.calculateDebtMonthlyInterestCents(
                debt = debt,
                promos = promosByDebtId[debt.id].orEmpty()
            )
            debtRows.add(
                listOf(
                    CellValue.Text(debt.name),
                    CellValue.Text(debt.debtType.displayName),
                    CellValue.Currency(debt.currentBalanceCents),
                    CellValue.Currency(debt.originalBalanceCents),
                    CellValue.Percent(debt.aprBasisPoints),
                    CellValue.Currency(monthlyInterest),
                    CellValue.Currency(debt.minimumPaymentCents),
                    CellValue.Text(if (debt.autoIncrementMonthlyInterest && !debt.isSimpleFinSynced) "Enabled" else "Off"),
                    CellValue.Text(Formatters.ordinalSuffix(debt.interestDayOfMonth)),
                    CellValue.Text(linkedNames)
                )
            )
        }
        val lastDebtRow = debtRows.size
        if (debts.isNotEmpty()) {
            debtRows.add(
                listOf(
                    CellValue.Text("TOTALS", bold = true),
                    CellValue.Text(""),
                    CellValue.Formula("SUM(C2:C$lastDebtRow)", isCurrency = true, bold = true),
                    CellValue.Formula("SUM(D2:D$lastDebtRow)", isCurrency = true, bold = true),
                    CellValue.Text(""),
                    CellValue.Formula("SUM(F2:F$lastDebtRow)", isCurrency = true, bold = true),
                    CellValue.Formula("SUM(G2:G$lastDebtRow)", isCurrency = true, bold = true),
                    CellValue.Text(""),
                    CellValue.Text(""),
                    CellValue.Text("")
                )
            )
        }

        val activePromos = debtPromos.filter { it.currentBalanceCents > 0L }
        if (activePromos.isNotEmpty()) {
            debtRows.add(emptyList())
            debtRows.add(
                listOf(
                    CellValue.Text("Card / Parent Debt", bold = true),
                    CellValue.Text("Special Financing Promo", bold = true),
                    CellValue.Text("Promo Balance", bold = true),
                    CellValue.Text("Original Promo", bold = true),
                    CellValue.Text("Promo APR", bold = true),
                    CellValue.Text("Term (Months)", bold = true),
                    CellValue.Text("Start Date", bold = true),
                    CellValue.Text("Promo End Date", bold = true),
                    CellValue.Text("Required / Mo", bold = true)
                )
            )
            for (promo in activePromos) {
                val parent = debtMap[promo.debtId] ?: continue
                val summary = DebtInterestEngine.computePromoSummary(promo, parent, items)
                debtRows.add(
                    listOf(
                        CellValue.Text(parent.name),
                        CellValue.Text(promo.name),
                        CellValue.Currency(promo.currentBalanceCents),
                        CellValue.Currency(promo.originalBalanceCents),
                        CellValue.Percent(promo.promoAprBasisPoints),
                        CellValue.Text(promo.financingMonths.toString()),
                        CellValue.Text(summary.startDate.toString()),
                        CellValue.Text(summary.endDate.toString()),
                        CellValue.Currency(summary.requiredMonthlyPaymentCents)
                    )
                )
            }
        }

        val sheets = listOf(
            SheetSpec("Summary", summaryRows),
            SheetSpec("Monthly Schedule", scheduleRows),
            SheetSpec("Paycheck Plan", paycheckRows),
            SheetSpec("Accounts & Goals", accountsGoalsRows),
            SheetSpec("Budget Rules", itemRows),
            SheetSpec("Debts & APR", debtRows)
        )
        return buildXlsxBytes(sheets)
    }

    fun exportToCsv(
        yearMonth: YearMonth,
        occurrences: List<ScheduledOccurrence>,
        debts: List<DebtEntity>,
        accounts: List<BankAccountEntity> = emptyList(),
        paycheckPlan: MonthlyPaycheckPlan? = null,
        debtPromos: List<DebtPromoEntity> = emptyList(),
        items: List<BudgetItemEntity> = emptyList()
    ): ByteArray {
        val debtMap = debts.associateBy { it.id }
        val accountMap = accounts.associateBy { it.id }
        val sb = StringBuilder()
        sb.appendLine("1337 Budgeting - ${Formatters.formatYearMonth(yearMonth)}")
        sb.appendLine("Date,Title,Type,Category,Status,Linked Account,Linked Debt,Amount")
        for (occ in occurrences) {
            val signed = if (occ.item.kind.isIncome) occ.amountCents else -occ.amountCents
            val status = if (occ.isCompleted) (if (occ.item.kind.isIncome) "Received" else "Paid") else "Scheduled"
            val debtName = occ.item.linkedDebtId?.let { debtMap[it]?.name } ?: ""
            val accountName = occ.item.linkedAccountId?.let { accountMap[it]?.name } ?: ""
            sb.appendLine(
                listOf(
                    occ.date.toString(),
                    occ.item.title,
                    occ.item.kind.displayName,
                    occ.item.category,
                    status,
                    accountName,
                    debtName,
                    String.format(Locale.US, "%.2f", signed / 100.0)
                ).joinToString(",") { csvEscape(it) }
            )
        }
        if (accounts.isNotEmpty()) {
            sb.appendLine()
            sb.appendLine("Accounts")
            sb.appendLine("Account,Type,Current Balance,Available Balance,Notes")
            for (acc in accounts) {
                sb.appendLine(
                    listOf(
                        acc.name,
                        acc.type.displayName,
                        String.format(Locale.US, "%.2f", acc.balanceCents / 100.0),
                        acc.availableBalanceCents?.let { String.format(Locale.US, "%.2f", it / 100.0) } ?: "",
                        acc.notes
                    ).joinToString(",") { csvEscape(it) }
                )
            }
        }
        if (paycheckPlan != null && paycheckPlan.buckets.isNotEmpty()) {
            sb.appendLine()
            sb.appendLine("Paycheck Plan")
            sb.appendLine("Paycheck Date,Paycheck,Bill / Goal,Due Date,Split,Action Note,Amount")
            for (bucket in paycheckPlan.buckets) {
                for (alloc in bucket.billAllocations) {
                    sb.appendLine(
                        listOf(
                            bucket.paycheckOccurrence.date.toString(),
                            bucket.paycheckOccurrence.item.title,
                            alloc.billOccurrence.item.title,
                            alloc.billOccurrence.date.toString(),
                            if (alloc.isSplit) alloc.fractionLabel else "Full",
                            alloc.actionNote,
                            String.format(Locale.US, "%.2f", alloc.allocatedAmountCents / 100.0)
                        ).joinToString(",") { csvEscape(it) }
                    )
                }
                for (g in bucket.goalAllocations) {
                    sb.appendLine(
                        listOf(
                            bucket.paycheckOccurrence.date.toString(),
                            bucket.paycheckOccurrence.item.title,
                            "Goal: ${g.goal.name}",
                            java.time.LocalDate.ofEpochDay(g.goal.targetDateEpochDay).toString(),
                            "Goal",
                            g.actionNote,
                            String.format(Locale.US, "%.2f", g.suggestedAmountCents / 100.0)
                        ).joinToString(",") { csvEscape(it) }
                    )
                }
                for (d in bucket.priorityDebtAllocations) {
                    val rankTag = if (d.priorityRank > 0) "Priority #${d.priorityRank}" else "Priority Debt"
                    sb.appendLine(
                        listOf(
                            bucket.paycheckOccurrence.date.toString(),
                            bucket.paycheckOccurrence.item.title,
                            "Priority Debt: ${d.debt.name}",
                            "",
                            rankTag,
                            d.actionNote,
                            String.format(Locale.US, "%.2f", d.suggestedAmountCents / 100.0)
                        ).joinToString(",") { csvEscape(it) }
                    )
                }
            }
        }
        if (paycheckPlan != null && paycheckPlan.goalSummaries.isNotEmpty()) {
            sb.appendLine()
            sb.appendLine("Savings Goals")
            sb.appendLine("Goal,Target Date,Target,Saved,Remaining,Checks Left,Suggested Per Check")
            for (gs in paycheckPlan.goalSummaries) {
                sb.appendLine(
                    listOf(
                        gs.goal.name,
                        gs.targetDate.toString(),
                        String.format(Locale.US, "%.2f", gs.goal.targetAmountCents / 100.0),
                        String.format(Locale.US, "%.2f", gs.goal.savedAmountCents / 100.0),
                        String.format(Locale.US, "%.2f", gs.remainingCents / 100.0),
                        gs.paychecksUntilGoal.toString(),
                        String.format(Locale.US, "%.2f", gs.suggestedPerCheckCents / 100.0)
                    ).joinToString(",") { csvEscape(it) }
                )
            }
        }
        if (debts.isNotEmpty()) {
            val promosByDebtId = debtPromos.groupBy { it.debtId }
            sb.appendLine()
            sb.appendLine("Debts & APR")
            sb.appendLine("Name,Debt Type,Current Balance,Original Balance,APR %,Est Monthly Interest,Auto Interest")
            for (debt in debts) {
                val estInterest = DebtInterestEngine.calculateDebtMonthlyInterestCents(debt, promosByDebtId[debt.id].orEmpty())
                sb.appendLine(
                    listOf(
                        debt.name,
                        debt.debtType.displayName,
                        String.format(Locale.US, "%.2f", debt.currentBalanceCents / 100.0),
                        String.format(Locale.US, "%.2f", debt.originalBalanceCents / 100.0),
                        String.format(Locale.US, "%.2f", debt.aprBasisPoints / 100.0),
                        String.format(Locale.US, "%.2f", estInterest / 100.0),
                        if (debt.autoIncrementMonthlyInterest && !debt.isSimpleFinSynced) "Yes" else "No"
                    ).joinToString(",") { csvEscape(it) }
                )
            }
        }
        val activePromos = debtPromos.filter { it.currentBalanceCents > 0L }
        if (activePromos.isNotEmpty()) {
            sb.appendLine()
            sb.appendLine("Special Financing (0% Promos)")
            sb.appendLine("Card,Promo Name,Promo Balance,Term Months,Promo End Date,Required Monthly,Scheduled Monthly")
            for (promo in activePromos) {
                val parent = debtMap[promo.debtId] ?: continue
                val summary = DebtInterestEngine.computePromoSummary(promo, parent, items)
                sb.appendLine(
                    listOf(
                        parent.name,
                        promo.name,
                        String.format(Locale.US, "%.2f", promo.currentBalanceCents / 100.0),
                        promo.financingMonths.toString(),
                        summary.endDate.toString(),
                        String.format(Locale.US, "%.2f", summary.requiredMonthlyPaymentCents / 100.0),
                        String.format(Locale.US, "%.2f", summary.budgetedMonthlyPaymentCents / 100.0)
                    ).joinToString(",") { csvEscape(it) }
                )
            }
        }
        return sb.toString().toByteArray(Charsets.UTF_8)
    }

    private fun csvEscape(value: String): String {
        return if (value.contains(',') || value.contains('"') || value.contains('\n')) {
            "\"${value.replace("\"", "\"\"")}\""
        } else {
            value
        }
    }

    private fun buildXlsxBytes(sheets: List<SheetSpec>): ByteArray {
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            writeZipEntry(zos, "[Content_Types].xml", contentTypesXml(sheets.size))
            writeZipEntry(zos, "_rels/.rels", rootRelsXml())
            writeZipEntry(zos, "xl/workbook.xml", workbookXml(sheets))
            writeZipEntry(zos, "xl/_rels/workbook.xml.rels", workbookRelsXml(sheets.size))
            writeZipEntry(zos, "xl/styles.xml", stylesXml())
            sheets.forEachIndexed { index, spec ->
                writeZipEntry(zos, "xl/worksheets/sheet${index + 1}.xml", worksheetXml(spec))
            }
        }
        return baos.toByteArray()
    }

    private fun writeZipEntry(zos: ZipOutputStream, name: String, content: String) {
        zos.putNextEntry(ZipEntry(name))
        zos.write(content.toByteArray(Charsets.UTF_8))
        zos.closeEntry()
    }

    private fun contentTypesXml(sheetCount: Int): String = buildString {
        append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        append("""<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">""")
        append("""<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>""")
        append("""<Default Extension="xml" ContentType="application/xml"/>""")
        append("""<Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>""")
        append("""<Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/>""")
        for (i in 1..sheetCount) {
            append("""<Override PartName="/xl/worksheets/sheet$i.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>""")
        }
        append("</Types>")
    }

    private fun rootRelsXml(): String = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/>
</Relationships>"""

    private fun workbookXml(sheets: List<SheetSpec>): String = buildString {
        append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        append("""<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">""")
        append("<sheets>")
        sheets.forEachIndexed { index, spec ->
            append("""<sheet name="${xmlEscape(spec.name)}" sheetId="${index + 1}" r:id="rId${index + 1}"/>""")
        }
        append("</sheets></workbook>")
    }

    private fun workbookRelsXml(sheetCount: Int): String = buildString {
        append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        append("""<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">""")
        for (i in 1..sheetCount) {
            append("""<Relationship Id="rId$i" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet$i.xml"/>""")
        }
        append("""<Relationship Id="rId${sheetCount + 1}" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>""")
        append("</Relationships>")
    }

    /**
     * Style indices:
     * 0 = normal text
     * 1 = bold text
     * 2 = currency ($#,##0.00)
     * 3 = bold currency
     * 4 = percent (0.00%)
     */
    private fun stylesXml(): String = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
<numFmts count="2">
  <numFmt numFmtId="164" formatCode="&quot;$&quot;#,##0.00"/>
  <numFmt numFmtId="165" formatCode="0.00%"/>
</numFmts>
<fonts count="2">
  <font><sz val="11"/><name val="Calibri"/></font>
  <font><b/><sz val="11"/><name val="Calibri"/></font>
</fonts>
<fills count="2">
  <fill><patternFill patternType="none"/></fill>
  <fill><patternFill patternType="gray125"/></fill>
</fills>
<borders count="1"><border><left/><right/><top/><bottom/><diagonal/></border></borders>
<cellStyleXfs count="1"><xf numFmtId="0" fontId="0" fillId="0" borderId="0"/></cellStyleXfs>
<cellXfs count="5">
  <xf numFmtId="0" fontId="0" fillId="0" borderId="0" xfId="0"/>
  <xf numFmtId="0" fontId="1" fillId="0" borderId="0" xfId="0" applyFont="1"/>
  <xf numFmtId="164" fontId="0" fillId="0" borderId="0" xfId="0" applyNumberFormat="1"/>
  <xf numFmtId="164" fontId="1" fillId="0" borderId="0" xfId="0" applyNumberFormat="1" applyFont="1"/>
  <xf numFmtId="165" fontId="0" fillId="0" borderId="0" xfId="0" applyNumberFormat="1"/>
</cellXfs>
</styleSheet>"""

    private fun worksheetXml(spec: SheetSpec): String = buildString {
        append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        append("""<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"><sheetData>""")
        spec.rows.forEachIndexed { rIdx, row ->
            val rowNum = rIdx + 1
            append("""<row r="$rowNum">""")
            row.forEachIndexed { cIdx, cell ->
                val ref = "${columnLetter(cIdx)}$rowNum"
                when (cell) {
                    is CellValue.Text -> {
                        val s = if (cell.bold) 1 else 0
                        append("""<c r="$ref" t="inlineStr" s="$s"><is><t>${xmlEscape(cell.value)}</t></is></c>""")
                    }
                    is CellValue.Currency -> {
                        val s = if (cell.bold) 3 else 2
                        val num = String.format(Locale.US, "%.2f", cell.cents / 100.0)
                        append("""<c r="$ref" s="$s"><v>$num</v></c>""")
                    }
                    is CellValue.Percent -> {
                        val num = String.format(Locale.US, "%.4f", cell.basisPoints / 10_000.0)
                        append("""<c r="$ref" s="4"><v>$num</v></c>""")
                    }
                    is CellValue.Formula -> {
                        val s = when {
                            cell.isCurrency && cell.bold -> 3
                            cell.isCurrency -> 2
                            cell.bold -> 1
                            else -> 0
                        }
                        append("""<c r="$ref" s="$s"><f>${xmlEscape(cell.expression)}</f></c>""")
                    }
                }
            }
            append("</row>")
        }
        append("</sheetData></worksheet>")
    }

    private fun columnLetter(zeroBasedIndex: Int): String {
        var idx = zeroBasedIndex
        val sb = StringBuilder()
        while (idx >= 0) {
            sb.insert(0, ('A' + (idx % 26)))
            idx = (idx / 26) - 1
        }
        return sb.toString()
    }

    private fun xmlEscape(value: String): String =
        value.replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
            .replace("'", "&apos;")
}
