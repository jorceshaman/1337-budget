package com.danielsapps.budget1337.export

import android.content.Context
import com.danielsapps.budget1337.R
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
import java.time.LocalDate
import java.time.YearMonth
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Generates Google Sheets-compatible multi-sheet OOXML (.xlsx) workbooks and CSV exports
 * without external dependencies or OAuth configuration.
 */
object SpreadsheetExporter {

    private val INVALID_SHEET_NAME_CHARS = Regex("[\\\\/?*\\[\\]:]")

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

    private fun s(context: Context?, resId: Int, fallback: String, vararg args: Any): String {
        if (context == null) {
            return if (args.isEmpty()) fallback else String.format(Locale.US, fallback, *args)
        }
        return if (args.isEmpty()) context.getString(resId) else context.getString(resId, *args)
    }

    private fun sanitizeSheetName(raw: String, usedNames: MutableSet<String>): String {
        val cleaned = raw.replace(INVALID_SHEET_NAME_CHARS, " ").trim().ifEmpty { "Sheet" }
        var candidate = cleaned.take(31).trimEnd()
        if (usedNames.add(candidate.lowercase(Locale.ROOT))) {
            return candidate
        }
        var suffix = 2
        while (true) {
            val tag = " $suffix"
            val baseLen = (31 - tag.length).coerceAtLeast(1)
            candidate = cleaned.take(baseLen).trimEnd() + tag
            if (usedNames.add(candidate.lowercase(Locale.ROOT))) {
                return candidate
            }
            suffix++
        }
    }

    fun exportToXlsx(
        yearMonth: YearMonth,
        occurrences: List<ScheduledOccurrence>,
        items: List<BudgetItemEntity>,
        debts: List<DebtEntity>,
        accounts: List<BankAccountEntity> = emptyList(),
        paycheckPlan: MonthlyPaycheckPlan? = null,
        debtPromos: List<DebtPromoEntity> = emptyList(),
        context: Context? = null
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

        val labelFull = s(context, R.string.label_full, "Full")
        val labelGoal = s(context, R.string.label_goal, "Goal")
        val labelYes = s(context, R.string.label_yes, "Yes")
        val labelNo = s(context, R.string.label_no, "No")
        val labelEnabled = s(context, R.string.label_enabled, "Enabled")
        val labelOff = s(context, R.string.label_off, "Off")
        val labelReceived = s(context, R.string.label_received, "Received")
        val labelPaid = s(context, R.string.label_paid, "Paid")
        val labelScheduled = s(context, R.string.label_scheduled, "Scheduled")
        val labelTotals = s(context, R.string.export_row_totals, "TOTALS")

        // Sheet 1: Summary
        val summaryRows = listOf(
            listOf(
                CellValue.Text(s(context, R.string.export_report_title, "1337 Budgeting - Monthly Report"), bold = true),
                CellValue.Text(Formatters.formatYearMonth(yearMonth), bold = true)
            ),
            emptyList(),
            listOf(
                CellValue.Text(s(context, R.string.export_col_metric, "Metric"), bold = true),
                CellValue.Text(s(context, R.string.export_col_amount, "Amount"), bold = true)
            ),
            listOf(CellValue.Text(s(context, R.string.export_metric_total_income, "Total Scheduled Income & Paychecks")), CellValue.Currency(totalIncomeCents)),
            listOf(CellValue.Text(s(context, R.string.export_metric_total_expense, "Total Scheduled Bills & Debt Payments")), CellValue.Currency(totalExpenseCents)),
            listOf(CellValue.Text(s(context, R.string.export_metric_left_over, "Left Over (Income - Bills/Debt)"), bold = true), CellValue.Formula("B4-B5", isCurrency = true, bold = true)),
            listOf(CellValue.Text(s(context, R.string.export_metric_income_received, "Income Received")), CellValue.Currency(receivedIncomeCents)),
            listOf(CellValue.Text(s(context, R.string.export_metric_bills_paid, "Bills & Debt Paid")), CellValue.Currency(paidExpenseCents)),
            emptyList(),
            listOf(CellValue.Text(s(context, R.string.export_metric_checking_cash, "Checking & Cash Balance"), bold = true), CellValue.Currency(totalCheckingCents, bold = true)),
            listOf(CellValue.Text(s(context, R.string.export_metric_savings_cd, "Savings, Money Market & CD Balance"), bold = true), CellValue.Currency(totalSavingsCents, bold = true)),
            listOf(CellValue.Text(s(context, R.string.export_metric_total_cash_savings, "Total Cash & Savings"), bold = true), CellValue.Formula("B10+B11", isCurrency = true, bold = true)),
            listOf(CellValue.Text(s(context, R.string.export_metric_investments_hsa, "Investments, Retirement & HSA"), bold = true), CellValue.Currency(totalInvestmentsCents, bold = true)),
            listOf(CellValue.Text(s(context, R.string.export_metric_total_assets, "Total Assets"), bold = true), CellValue.Formula("B12+B13", isCurrency = true, bold = true)),
            listOf(CellValue.Text(s(context, R.string.export_metric_goals_saved, "Total Goals Saved")), CellValue.Currency(totalGoalSaved)),
            listOf(CellValue.Text(s(context, R.string.export_metric_goals_target, "Total Goals Target")), CellValue.Currency(totalGoalTarget)),
            emptyList(),
            listOf(CellValue.Text(s(context, R.string.export_metric_total_debt, "Total Active Debt Balance"), bold = true), CellValue.Currency(totalDebtBalance, bold = true)),
            listOf(CellValue.Text(s(context, R.string.export_metric_net_worth, "Estimated Net Worth (Assets - Debts)"), bold = true), CellValue.Formula("B14-B18", isCurrency = true, bold = true)),
            listOf(CellValue.Text(s(context, R.string.export_metric_est_monthly_interest, "Est. Monthly Interest Across All Debts")), CellValue.Currency(totalEstMonthlyInterest))
        )

        // Sheet 2: Monthly Schedule
        val scheduleRows = mutableListOf<List<CellValue>>()
        scheduleRows.add(
            listOf(
                CellValue.Text(s(context, R.string.export_col_date, "Date"), bold = true),
                CellValue.Text(s(context, R.string.export_col_title, "Title"), bold = true),
                CellValue.Text(s(context, R.string.export_col_type, "Type"), bold = true),
                CellValue.Text(s(context, R.string.export_col_category, "Category"), bold = true),
                CellValue.Text(s(context, R.string.export_col_status, "Status"), bold = true),
                CellValue.Text(s(context, R.string.export_col_linked_account, "Linked Account"), bold = true),
                CellValue.Text(s(context, R.string.export_col_linked_debt, "Linked Debt"), bold = true),
                CellValue.Text(s(context, R.string.export_col_income, "Income"), bold = true),
                CellValue.Text(s(context, R.string.export_col_bill_debt, "Bill / Debt"), bold = true)
            )
        )
        for (occ in occurrences) {
            val debtName = occ.item.linkedDebtId?.let { debtMap[it]?.name } ?: ""
            val accountName = occ.item.linkedAccountId?.let { accountMap[it]?.name } ?: ""
            val status = when {
                occ.isCompleted && occ.item.kind.isIncome -> labelReceived
                occ.isCompleted -> labelPaid
                else -> labelScheduled
            }
            val kindName = context?.let { occ.item.kind.localizedName(it) } ?: occ.item.kind.displayName
            scheduleRows.add(
                listOf(
                    CellValue.Text(occ.date.toString()),
                    CellValue.Text(occ.item.title),
                    CellValue.Text(kindName),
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
                    CellValue.Text(labelTotals, bold = true),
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
                CellValue.Text(s(context, R.string.export_col_paycheck_date, "Paycheck Date"), bold = true),
                CellValue.Text(s(context, R.string.export_col_paycheck, "Paycheck"), bold = true),
                CellValue.Text(s(context, R.string.export_col_entry_bill_goal, "Entry / Bill / Goal"), bold = true),
                CellValue.Text(s(context, R.string.export_col_due_goal_date, "Due / Goal Date"), bold = true),
                CellValue.Text(s(context, R.string.export_col_split, "Split"), bold = true),
                CellValue.Text(s(context, R.string.export_col_action_note, "Action / Save Note"), bold = true),
                CellValue.Text(s(context, R.string.export_col_amount, "Amount"), bold = true)
            )
        )
        if (paycheckPlan != null) {
            if (paycheckPlan.uncoveredBills.isNotEmpty()) {
                val checkingName = s(context, R.string.bank_type_checking, "Checking")
                paycheckRows.add(
                    listOf(
                        CellValue.Text(s(context, R.string.export_before_first_check, "Before 1st Check"), bold = true),
                        CellValue.Text(
                            if (paycheckPlan.checkingCoversUncovered) {
                                s(context, R.string.export_covered_by_checking, "Covered by Checking")
                            } else {
                                s(context, R.string.export_needs_checking_cushion, "Needs Checking Cushion")
                            },
                            bold = true
                        ),
                        CellValue.Text(
                            s(
                                context,
                                R.string.export_current_checking,
                                "Current Checking: %1\$s",
                                Formatters.formatCents(paycheckPlan.totalCheckingCents)
                            )
                        ),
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
                            CellValue.Text(checkingName),
                            CellValue.Text(bill.item.title),
                            CellValue.Text(bill.date.toString()),
                            CellValue.Text(labelFull),
                            CellValue.Text(s(context, R.string.export_pay_from_checking, "Pay from Checking before 1st paycheck")),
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
                        CellValue.Text(s(context, R.string.export_gross_paycheck, "GROSS PAYCHECK"), bold = true),
                        CellValue.Text(""),
                        CellValue.Text(""),
                        CellValue.Text(""),
                        CellValue.Currency(bucket.paycheckAmountCents, bold = true)
                    )
                )
                val firstAllocRow = paycheckRows.size + 1
                for (alloc in bucket.billAllocations) {
                    val note = context?.let { alloc.actionNoteUiText.asString(it) } ?: alloc.actionNote
                    paycheckRows.add(
                        listOf(
                            CellValue.Text(bucket.paycheckOccurrence.date.toString()),
                            CellValue.Text(bucket.paycheckOccurrence.item.title),
                            CellValue.Text(alloc.billOccurrence.item.title),
                            CellValue.Text(alloc.billOccurrence.date.toString()),
                            CellValue.Text(if (alloc.isSplit) alloc.fractionLabel else labelFull),
                            CellValue.Text(note),
                            CellValue.Currency(alloc.allocatedAmountCents)
                        )
                    )
                }
                for (goalAlloc in bucket.goalAllocations) {
                    val note = context?.let { goalAlloc.actionNoteUiText.asString(it) } ?: goalAlloc.actionNote
                    paycheckRows.add(
                        listOf(
                            CellValue.Text(bucket.paycheckOccurrence.date.toString()),
                            CellValue.Text(bucket.paycheckOccurrence.item.title),
                            CellValue.Text(s(context, R.string.export_goal_prefix, "Goal: %1\$s", goalAlloc.goal.name)),
                            CellValue.Text(LocalDate.ofEpochDay(goalAlloc.goal.targetDateEpochDay).toString()),
                            CellValue.Text(labelGoal),
                            CellValue.Text(note),
                            CellValue.Currency(goalAlloc.suggestedAmountCents)
                        )
                    )
                }
                for (debtAlloc in bucket.priorityDebtAllocations) {
                    val rankTag = if (debtAlloc.priorityRank > 0) {
                        s(context, R.string.label_priority_rank, "Priority #%1\$d", debtAlloc.priorityRank)
                    } else {
                        s(context, R.string.label_priority_debt, "Priority Debt")
                    }
                    val note = context?.let { debtAlloc.actionNoteUiText.asString(it) } ?: debtAlloc.actionNote
                    paycheckRows.add(
                        listOf(
                            CellValue.Text(bucket.paycheckOccurrence.date.toString()),
                            CellValue.Text(bucket.paycheckOccurrence.item.title),
                            CellValue.Text(s(context, R.string.export_priority_debt_prefix, "Priority Debt: %1\$s", debtAlloc.debt.name)),
                            CellValue.Text(""),
                            CellValue.Text(rankTag),
                            CellValue.Text(note),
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
                        CellValue.Text(s(context, R.string.export_leftover_breathing, "LEFTOVER (BREATHING ROOM)"), bold = true),
                        CellValue.Text(""),
                        CellValue.Text(""),
                        CellValue.Text(
                            s(
                                context,
                                R.string.export_save_aside_summary,
                                "Save aside bills: %1\$s • Cap %2\$d%%",
                                Formatters.formatCents(bucket.saveAsideBillsCents),
                                bucket.maxAllocationPercent
                            )
                        ),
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
                CellValue.Text(s(context, R.string.export_col_account, "Account"), bold = true),
                CellValue.Text(s(context, R.string.export_col_type, "Type"), bold = true),
                CellValue.Text(s(context, R.string.export_col_current_balance, "Current Balance"), bold = true),
                CellValue.Text(s(context, R.string.export_col_available_balance, "Available Balance"), bold = true),
                CellValue.Text(s(context, R.string.export_col_notes, "Notes"), bold = true)
            )
        )
        for (acc in accounts) {
            val typeName = context?.let { acc.type.localizedName(it) } ?: acc.type.displayName
            accountsGoalsRows.add(
                listOf(
                    CellValue.Text(acc.name),
                    CellValue.Text(typeName),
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
                    CellValue.Text(s(context, R.string.export_row_total_assets, "TOTAL ASSETS"), bold = true),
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
                CellValue.Text(s(context, R.string.export_col_savings_goal, "Savings Goal"), bold = true),
                CellValue.Text(s(context, R.string.export_col_target_date, "Target Date"), bold = true),
                CellValue.Text(s(context, R.string.export_col_target_amount, "Target Amount"), bold = true),
                CellValue.Text(s(context, R.string.export_col_saved, "Saved"), bold = true),
                CellValue.Text(s(context, R.string.export_col_remaining, "Remaining"), bold = true),
                CellValue.Text(s(context, R.string.export_col_checks_left, "Checks Left"), bold = true),
                CellValue.Text(s(context, R.string.export_col_suggested_per_check, "Suggested / Check"), bold = true),
                CellValue.Text(s(context, R.string.export_col_linked_savings_account, "Linked Savings Account"), bold = true)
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
                CellValue.Text(s(context, R.string.export_col_title, "Title"), bold = true),
                CellValue.Text(s(context, R.string.export_col_type, "Type"), bold = true),
                CellValue.Text(s(context, R.string.export_col_amount, "Amount"), bold = true),
                CellValue.Text(s(context, R.string.export_col_frequency, "Frequency"), bold = true),
                CellValue.Text(s(context, R.string.export_col_schedule, "Schedule"), bold = true),
                CellValue.Text(s(context, R.string.export_col_paycheck_split, "Paycheck Split"), bold = true),
                CellValue.Text(s(context, R.string.export_col_linked_account, "Linked Account"), bold = true),
                CellValue.Text(s(context, R.string.export_col_linked_debt, "Linked Debt"), bold = true),
                CellValue.Text(s(context, R.string.export_col_auto_adjust_debt, "Auto-Adjust Debt"), bold = true),
                CellValue.Text(s(context, R.string.export_col_active, "Active"), bold = true)
            )
        )
        for (item in items) {
            val kindName = context?.let { item.kind.localizedName(it) } ?: item.kind.displayName
            val freqName = context?.let { item.frequency.localizedName(it) } ?: item.frequency.displayName
            val scheduleDesc = context?.let { Formatters.describeSchedule(item, it) } ?: Formatters.describeSchedule(item)
            val splitOpt = PaycheckSplitOption.fromSplitCount(item.paycheckSplitCount)
            val splitLabel = if (item.kind.isExpense) {
                context?.let { splitOpt.localizedName(it) } ?: splitOpt.label
            } else {
                "—"
            }
            itemRows.add(
                listOf(
                    CellValue.Text(item.title),
                    CellValue.Text(kindName),
                    CellValue.Currency(item.amountCents),
                    CellValue.Text(freqName),
                    CellValue.Text(scheduleDesc),
                    CellValue.Text(splitLabel),
                    CellValue.Text(item.linkedAccountId?.let { accountMap[it]?.name } ?: ""),
                    CellValue.Text(item.linkedDebtId?.let { debtMap[it]?.name } ?: ""),
                    CellValue.Text(if (item.autoApplyToDebtOnDue) labelYes else labelNo),
                    CellValue.Text(if (item.isActive) labelYes else labelNo)
                )
            )
        }

        // Sheet 6: Debts & APR
        val debtRows = mutableListOf<List<CellValue>>()
        debtRows.add(
            listOf(
                CellValue.Text(s(context, R.string.export_col_debt_name, "Debt Name"), bold = true),
                CellValue.Text(s(context, R.string.export_col_debt_type, "Debt Type"), bold = true),
                CellValue.Text(s(context, R.string.export_col_current_balance, "Current Balance"), bold = true),
                CellValue.Text(s(context, R.string.export_col_original_balance, "Original Balance"), bold = true),
                CellValue.Text(s(context, R.string.export_col_apr, "APR"), bold = true),
                CellValue.Text(s(context, R.string.export_col_est_monthly_interest, "Est. Monthly Interest"), bold = true),
                CellValue.Text(s(context, R.string.export_col_min_payment, "Minimum Payment"), bold = true),
                CellValue.Text(s(context, R.string.export_col_auto_monthly_interest, "Auto Monthly Interest"), bold = true),
                CellValue.Text(s(context, R.string.export_col_interest_day, "Interest Day"), bold = true),
                CellValue.Text(s(context, R.string.export_col_linked_recurring_items, "Linked Recurring Items"), bold = true)
            )
        )
        for (debt in debts) {
            val linkedNames = itemsByDebtId[debt.id].orEmpty().joinToString(", ") { it.title }
            val monthlyInterest = DebtInterestEngine.calculateDebtMonthlyInterestCents(
                debt = debt,
                promos = promosByDebtId[debt.id].orEmpty()
            )
            val debtTypeName = context?.let { debt.debtType.localizedName(it) } ?: debt.debtType.displayName
            val interestDay = context?.let { Formatters.ordinalDay(debt.interestDayOfMonth, it) }
                ?: Formatters.ordinalSuffix(debt.interestDayOfMonth)
            debtRows.add(
                listOf(
                    CellValue.Text(debt.name),
                    CellValue.Text(debtTypeName),
                    CellValue.Currency(debt.currentBalanceCents),
                    CellValue.Currency(debt.originalBalanceCents),
                    CellValue.Percent(debt.aprBasisPoints),
                    CellValue.Currency(monthlyInterest),
                    CellValue.Currency(debt.minimumPaymentCents),
                    CellValue.Text(if (debt.autoIncrementMonthlyInterest && !debt.isSimpleFinSynced) labelEnabled else labelOff),
                    CellValue.Text(interestDay),
                    CellValue.Text(linkedNames)
                )
            )
        }
        val lastDebtRow = debtRows.size
        if (debts.isNotEmpty()) {
            debtRows.add(
                listOf(
                    CellValue.Text(labelTotals, bold = true),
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
                    CellValue.Text(s(context, R.string.export_col_card_parent_debt, "Card / Parent Debt"), bold = true),
                    CellValue.Text(s(context, R.string.export_col_special_financing_promo, "Special Financing Promo"), bold = true),
                    CellValue.Text(s(context, R.string.export_col_promo_balance, "Promo Balance"), bold = true),
                    CellValue.Text(s(context, R.string.export_col_original_promo, "Original Promo"), bold = true),
                    CellValue.Text(s(context, R.string.export_col_promo_apr, "Promo APR"), bold = true),
                    CellValue.Text(s(context, R.string.export_col_term_months, "Term (Months)"), bold = true),
                    CellValue.Text(s(context, R.string.export_col_start_date, "Start Date"), bold = true),
                    CellValue.Text(s(context, R.string.export_col_promo_end_date, "Promo End Date"), bold = true),
                    CellValue.Text(s(context, R.string.export_col_required_mo, "Required / Mo"), bold = true)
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

        val usedSheetNames = mutableSetOf<String>()
        val sheets = listOf(
            SheetSpec(sanitizeSheetName(s(context, R.string.export_sheet_summary, "Summary"), usedSheetNames), summaryRows),
            SheetSpec(sanitizeSheetName(s(context, R.string.export_sheet_schedule, "Monthly Schedule"), usedSheetNames), scheduleRows),
            SheetSpec(sanitizeSheetName(s(context, R.string.export_sheet_paycheck_plan, "Paycheck Plan"), usedSheetNames), paycheckRows),
            SheetSpec(sanitizeSheetName(s(context, R.string.export_sheet_accounts_goals, "Accounts & Goals"), usedSheetNames), accountsGoalsRows),
            SheetSpec(sanitizeSheetName(s(context, R.string.export_sheet_budget_rules, "Budget Rules"), usedSheetNames), itemRows),
            SheetSpec(sanitizeSheetName(s(context, R.string.export_sheet_debts_apr, "Debts & APR"), usedSheetNames), debtRows)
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
        items: List<BudgetItemEntity> = emptyList(),
        context: Context? = null
    ): ByteArray {
        val debtMap = debts.associateBy { it.id }
        val accountMap = accounts.associateBy { it.id }
        val sb = StringBuilder()

        val labelFull = s(context, R.string.label_full, "Full")
        val labelGoal = s(context, R.string.label_goal, "Goal")
        val labelYes = s(context, R.string.label_yes, "Yes")
        val labelNo = s(context, R.string.label_no, "No")
        val labelReceived = s(context, R.string.label_received, "Received")
        val labelPaid = s(context, R.string.label_paid, "Paid")
        val labelScheduled = s(context, R.string.label_scheduled, "Scheduled")

        sb.appendLine(s(context, R.string.export_csv_title, "1337 Budgeting - %1\$s", Formatters.formatYearMonth(yearMonth)))
        sb.appendLine(
            listOf(
                s(context, R.string.export_col_date, "Date"),
                s(context, R.string.export_col_title, "Title"),
                s(context, R.string.export_col_type, "Type"),
                s(context, R.string.export_col_category, "Category"),
                s(context, R.string.export_col_status, "Status"),
                s(context, R.string.export_col_linked_account, "Linked Account"),
                s(context, R.string.export_col_linked_debt, "Linked Debt"),
                s(context, R.string.export_col_amount, "Amount")
            ).joinToString(",") { csvEscape(it) }
        )
        for (occ in occurrences) {
            val signed = if (occ.item.kind.isIncome) occ.amountCents else -occ.amountCents
            val status = if (occ.isCompleted) {
                if (occ.item.kind.isIncome) labelReceived else labelPaid
            } else {
                labelScheduled
            }
            val debtName = occ.item.linkedDebtId?.let { debtMap[it]?.name } ?: ""
            val accountName = occ.item.linkedAccountId?.let { accountMap[it]?.name } ?: ""
            val kindName = context?.let { occ.item.kind.localizedName(it) } ?: occ.item.kind.displayName
            sb.appendLine(
                listOf(
                    occ.date.toString(),
                    occ.item.title,
                    kindName,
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
            sb.appendLine(s(context, R.string.export_section_accounts, "Accounts"))
            sb.appendLine(
                listOf(
                    s(context, R.string.export_col_account, "Account"),
                    s(context, R.string.export_col_type, "Type"),
                    s(context, R.string.export_col_current_balance, "Current Balance"),
                    s(context, R.string.export_col_available_balance, "Available Balance"),
                    s(context, R.string.export_col_notes, "Notes")
                ).joinToString(",") { csvEscape(it) }
            )
            for (acc in accounts) {
                val typeName = context?.let { acc.type.localizedName(it) } ?: acc.type.displayName
                sb.appendLine(
                    listOf(
                        acc.name,
                        typeName,
                        String.format(Locale.US, "%.2f", acc.balanceCents / 100.0),
                        acc.availableBalanceCents?.let { String.format(Locale.US, "%.2f", it / 100.0) } ?: "",
                        acc.notes
                    ).joinToString(",") { csvEscape(it) }
                )
            }
        }
        if (paycheckPlan != null && paycheckPlan.buckets.isNotEmpty()) {
            sb.appendLine()
            sb.appendLine(s(context, R.string.export_section_paycheck_plan, "Paycheck Plan"))
            sb.appendLine(
                listOf(
                    s(context, R.string.export_col_paycheck_date, "Paycheck Date"),
                    s(context, R.string.export_col_paycheck, "Paycheck"),
                    s(context, R.string.export_col_entry_bill_goal_csv, "Bill / Goal"),
                    s(context, R.string.export_col_due_date, "Due Date"),
                    s(context, R.string.export_col_split, "Split"),
                    s(context, R.string.export_col_action_note_short, "Action Note"),
                    s(context, R.string.export_col_amount, "Amount")
                ).joinToString(",") { csvEscape(it) }
            )
            for (bucket in paycheckPlan.buckets) {
                for (alloc in bucket.billAllocations) {
                    val note = context?.let { alloc.actionNoteUiText.asString(it) } ?: alloc.actionNote
                    sb.appendLine(
                        listOf(
                            bucket.paycheckOccurrence.date.toString(),
                            bucket.paycheckOccurrence.item.title,
                            alloc.billOccurrence.item.title,
                            alloc.billOccurrence.date.toString(),
                            if (alloc.isSplit) alloc.fractionLabel else labelFull,
                            note,
                            String.format(Locale.US, "%.2f", alloc.allocatedAmountCents / 100.0)
                        ).joinToString(",") { csvEscape(it) }
                    )
                }
                for (g in bucket.goalAllocations) {
                    val note = context?.let { g.actionNoteUiText.asString(it) } ?: g.actionNote
                    sb.appendLine(
                        listOf(
                            bucket.paycheckOccurrence.date.toString(),
                            bucket.paycheckOccurrence.item.title,
                            s(context, R.string.export_goal_prefix, "Goal: %1\$s", g.goal.name),
                            LocalDate.ofEpochDay(g.goal.targetDateEpochDay).toString(),
                            labelGoal,
                            note,
                            String.format(Locale.US, "%.2f", g.suggestedAmountCents / 100.0)
                        ).joinToString(",") { csvEscape(it) }
                    )
                }
                for (d in bucket.priorityDebtAllocations) {
                    val rankTag = if (d.priorityRank > 0) {
                        s(context, R.string.label_priority_rank, "Priority #%1\$d", d.priorityRank)
                    } else {
                        s(context, R.string.label_priority_debt, "Priority Debt")
                    }
                    val note = context?.let { d.actionNoteUiText.asString(it) } ?: d.actionNote
                    sb.appendLine(
                        listOf(
                            bucket.paycheckOccurrence.date.toString(),
                            bucket.paycheckOccurrence.item.title,
                            s(context, R.string.export_priority_debt_prefix, "Priority Debt: %1\$s", d.debt.name),
                            "",
                            rankTag,
                            note,
                            String.format(Locale.US, "%.2f", d.suggestedAmountCents / 100.0)
                        ).joinToString(",") { csvEscape(it) }
                    )
                }
            }
        }
        if (paycheckPlan != null && paycheckPlan.goalSummaries.isNotEmpty()) {
            sb.appendLine()
            sb.appendLine(s(context, R.string.export_section_savings_goals, "Savings Goals"))
            sb.appendLine(
                listOf(
                    labelGoal,
                    s(context, R.string.export_col_target_date, "Target Date"),
                    s(context, R.string.export_col_target, "Target"),
                    s(context, R.string.export_col_saved, "Saved"),
                    s(context, R.string.export_col_remaining, "Remaining"),
                    s(context, R.string.export_col_checks_left, "Checks Left"),
                    s(context, R.string.export_col_suggested_per_check, "Suggested Per Check")
                ).joinToString(",") { csvEscape(it) }
            )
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
            sb.appendLine(s(context, R.string.export_section_debts_apr, "Debts & APR"))
            sb.appendLine(
                listOf(
                    s(context, R.string.export_col_debt_name, "Name"),
                    s(context, R.string.export_col_debt_type, "Debt Type"),
                    s(context, R.string.export_col_current_balance, "Current Balance"),
                    s(context, R.string.export_col_original_balance, "Original Balance"),
                    s(context, R.string.export_col_apr_percent, "APR %"),
                    s(context, R.string.export_col_est_monthly_interest_csv, "Est Monthly Interest"),
                    s(context, R.string.export_col_auto_interest_csv, "Auto Interest")
                ).joinToString(",") { csvEscape(it) }
            )
            for (debt in debts) {
                val estInterest = DebtInterestEngine.calculateDebtMonthlyInterestCents(debt, promosByDebtId[debt.id].orEmpty())
                val debtTypeName = context?.let { debt.debtType.localizedName(it) } ?: debt.debtType.displayName
                sb.appendLine(
                    listOf(
                        debt.name,
                        debtTypeName,
                        String.format(Locale.US, "%.2f", debt.currentBalanceCents / 100.0),
                        String.format(Locale.US, "%.2f", debt.originalBalanceCents / 100.0),
                        String.format(Locale.US, "%.2f", debt.aprBasisPoints / 100.0),
                        String.format(Locale.US, "%.2f", estInterest / 100.0),
                        if (debt.autoIncrementMonthlyInterest && !debt.isSimpleFinSynced) labelYes else labelNo
                    ).joinToString(",") { csvEscape(it) }
                )
            }
        }
        val activePromos = debtPromos.filter { it.currentBalanceCents > 0L }
        if (activePromos.isNotEmpty()) {
            sb.appendLine()
            sb.appendLine(s(context, R.string.export_section_special_financing_csv, "Special Financing (0% Promos)"))
            sb.appendLine(
                listOf(
                    s(context, R.string.export_col_card, "Card"),
                    s(context, R.string.export_col_promo_name, "Promo Name"),
                    s(context, R.string.export_col_promo_balance, "Promo Balance"),
                    s(context, R.string.export_col_term_months_csv, "Term Months"),
                    s(context, R.string.export_col_promo_end_date, "Promo End Date"),
                    s(context, R.string.export_col_required_monthly_csv, "Required Monthly"),
                    s(context, R.string.export_col_scheduled_mo, "Scheduled Monthly")
                ).joinToString(",") { csvEscape(it) }
            )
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
