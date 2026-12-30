package com.danielsapps.budget1337.ui

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.danielsapps.budget1337.R
import com.danielsapps.budget1337.data.local.AccountTransactionEntity
import com.danielsapps.budget1337.data.local.BankAccountEntity
import com.danielsapps.budget1337.data.local.BudgetItemEntity
import com.danielsapps.budget1337.data.local.DebtEntity
import com.danielsapps.budget1337.data.local.DebtPromoEntity
import com.danielsapps.budget1337.data.local.DebtTransactionEntity
import com.danielsapps.budget1337.data.local.GoalContributionEntity
import com.danielsapps.budget1337.data.local.OccurrenceRecordEntity
import com.danielsapps.budget1337.data.local.SavingsGoalEntity
import com.danielsapps.budget1337.data.model.AccountTransactionType
import com.danielsapps.budget1337.data.model.BankAccountType
import com.danielsapps.budget1337.data.model.DebtAccountType
import com.danielsapps.budget1337.data.model.DebtTransactionType
import com.danielsapps.budget1337.data.model.SurplusAllocationOrder
import com.danielsapps.budget1337.data.repository.AccountItemFilterMode
import com.danielsapps.budget1337.data.repository.BackupSnapshot
import com.danielsapps.budget1337.data.repository.BudgetRepository
import com.danielsapps.budget1337.domain.DebtBalanceBreakdown
import com.danielsapps.budget1337.domain.DebtInterestEngine
import com.danielsapps.budget1337.domain.Formatters
import com.danielsapps.budget1337.domain.GoalPaycheckAllocation
import com.danielsapps.budget1337.domain.MonthlyPaycheckPlan
import com.danielsapps.budget1337.domain.PaycheckPlanner
import com.danielsapps.budget1337.domain.PriorityDebtPaycheckAllocation
import com.danielsapps.budget1337.domain.RecurrenceCalculator
import com.danielsapps.budget1337.domain.ScheduledOccurrence
import com.danielsapps.budget1337.export.BackupManager
import com.danielsapps.budget1337.export.BudgetBackupFile
import com.danielsapps.budget1337.export.ImportBudgetItemDraft
import com.danielsapps.budget1337.export.ImportReviewDraft
import com.danielsapps.budget1337.export.ImportSourceType
import com.danielsapps.budget1337.export.MergeTargetKind
import com.danielsapps.budget1337.export.SpreadsheetImporter
import com.danielsapps.budget1337.sync.SelectedSimpleFinItem
import com.danielsapps.budget1337.sync.SimpleFinAccount
import com.danielsapps.budget1337.sync.SimpleFinAccountKind
import com.danielsapps.budget1337.sync.SimpleFinClient
import com.danielsapps.budget1337.sync.SimpleFinConnectionState
import com.danielsapps.budget1337.sync.SimpleFinCredentialStore
import com.danielsapps.budget1337.sync.SimpleFinMapper
import com.danielsapps.budget1337.ui.i18n.LocalizedException
import com.danielsapps.budget1337.ui.i18n.UiText
import com.danielsapps.budget1337.ui.i18n.pluralUiText
import com.danielsapps.budget1337.ui.theme.AppPreferences
import com.danielsapps.budget1337.ui.theme.AppPreferencesStore
import com.danielsapps.budget1337.ui.theme.AppSettingsState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit

data class MonthlyExportData(
    val snapshot: BackupSnapshot,
    val occurrences: List<ScheduledOccurrence>,
    val paycheckPlan: MonthlyPaycheckPlan
)

data class RemoteSimpleFinCandidate(
    val account: SimpleFinAccount,
    val orgName: String,
    val displayName: String,
    val balanceCents: Long,
    val isDebt: Boolean,
    val typeLabel: String,
    @param:StringRes val typeLabelRes: Int = R.string.bank_type_checking,
    val alreadyLinkedLocalName: String? = null
)

data class BudgetUiState(
    val selectedMonth: YearMonth = YearMonth.now(),
    val selectedDate: LocalDate? = null,
    val bankAccounts: List<BankAccountEntity> = emptyList(),
    val accountTransactionCounts: Map<Long, Int> = emptyMap(),
    val savingsGoals: List<SavingsGoalEntity> = emptyList(),
    val goalContributions: List<GoalContributionEntity> = emptyList(),
    val allItems: List<BudgetItemEntity> = emptyList(),
    val allOccurrences: List<OccurrenceRecordEntity> = emptyList(),
    val debts: List<DebtEntity> = emptyList(),
    val debtPromos: List<DebtPromoEntity> = emptyList(),
    val debtBreakdowns: Map<Long, DebtBalanceBreakdown> = emptyMap(),
    val debtTransactionCounts: Map<Long, Int> = emptyMap(),
    val totalTransactionCount: Int = 0,
    val monthOccurrences: List<ScheduledOccurrence> = emptyList(),
    val monthSkippedOccurrences: List<ScheduledOccurrence> = emptyList(),
    val pastDueOccurrences: List<ScheduledOccurrence> = emptyList(),
    val totalPastDueCents: Long = 0L,
    val paycheckPlan: MonthlyPaycheckPlan = MonthlyPaycheckPlan(
        selectedMonth = YearMonth.now(),
        buckets = emptyList(),
        priorMonthCoveredBills = emptyList(),
        uncoveredBills = emptyList(),
        goalSummaries = emptyList(),
        totalCheckingCents = 0L,
        totalSavingsCents = 0L
    ),
    val totalCheckingCents: Long = 0L,
    val totalSavingsCents: Long = 0L,
    val totalInvestmentsCents: Long = 0L,
    val totalAssetsCents: Long = 0L,
    val netWorthCents: Long = 0L,
    val totalGoalTargetCents: Long = 0L,
    val totalGoalSavedCents: Long = 0L,
    val totalIncomeCents: Long = 0L,
    val totalExpenseCents: Long = 0L,
    val netCashflowCents: Long = 0L,
    val receivedIncomeCents: Long = 0L,
    val paidExpenseCents: Long = 0L,
    val totalDebtBalanceCents: Long = 0L,
    val totalMonthlyInterestCents: Long = 0L,
    val simpleFinState: SimpleFinConnectionState = SimpleFinConnectionState(),
    val isSimpleFinSyncing: Boolean = false,
    val pendingImportDraft: ImportReviewDraft? = null,
    val prefillBudgetItemDraft: ImportBudgetItemDraft? = null,
    val appSettings: AppSettingsState = AppSettingsState(),
    val snackbarMessage: UiText? = null
)

class BudgetViewModel(
    private val repository: BudgetRepository,
    private val simpleFinStore: SimpleFinCredentialStore? = null,
    private val preferencesStore: AppPreferencesStore? = null
) : ViewModel() {

    private val selectedMonth = MutableStateFlow(YearMonth.now())
    private val selectedDate = MutableStateFlow<LocalDate?>(null)
    private val snackbarMessage = MutableStateFlow<UiText?>(null)
    private val simpleFinState = MutableStateFlow(simpleFinStore?.getState() ?: SimpleFinConnectionState())
    private val isSimpleFinSyncing = MutableStateFlow(false)
    private val pendingImportDraft = MutableStateFlow<ImportReviewDraft?>(null)
    private val prefillBudgetItemDraft = MutableStateFlow<ImportBudgetItemDraft?>(null)
    private val appSettings = MutableStateFlow(preferencesStore?.load() ?: AppSettingsState())

    private val budgetAndDebtFlow = combine(
        repository.observeAllBudgetItems(),
        repository.observeAllOccurrences(),
        repository.observeAllDebts(),
        repository.observeAllDebtPromos(),
        repository.observeDebtTransactionCounts()
    ) { items, occurrences, debts, promos, debtTxCounts ->
        BudgetDebtData(items, occurrences, debts, promos, debtTxCounts)
    }

    @Volatile
    private var latestRecordMap: Map<Pair<Long, Long>, OccurrenceRecordEntity> = emptyMap()

    private val accountsAndGoalsFlow = combine(
        repository.observeAllBankAccounts(),
        repository.observeAccountTransactionCounts(),
        repository.observeAllSavingsGoals(),
        repository.observeAllGoalContributions()
    ) { accounts, accTxCounts, goals, goalContribs ->
        AccountGoalData(accounts, accTxCounts, goals, goalContribs)
    }

    private val financialSnapshotFlow = combine(
        budgetAndDebtFlow,
        accountsAndGoalsFlow,
        repository.observeAllPaycheckDebtPayments(),
        selectedMonth,
        appSettings
    ) { bd, ag, paycheckDebtPayments, month, settings ->
        val today = LocalDate.now()
        val recordMap = bd.occurrences.associateBy { it.budgetItemId to it.scheduledDateEpochDay }
        latestRecordMap = recordMap
        val zeroBalanceDebtIds = bd.debts.asSequence()
            .filter { it.currentBalanceCents <= 0L }
            .map { it.id }
            .toSet()
        val zeroBalancePromoIds = bd.promos.asSequence()
            .filter { it.currentBalanceCents <= 0L }
            .map { it.id }
            .toSet()

        val allMonthOccurrences = RecurrenceCalculator.generateOccurrencesForMonth(
            items = bd.items,
            records = bd.occurrences,
            yearMonth = month,
            includeSkipped = true,
            recordMap = recordMap,
            zeroBalanceDebtIds = zeroBalanceDebtIds,
            zeroBalancePromoIds = zeroBalancePromoIds
        )
        val monthOccurrences = ArrayList<ScheduledOccurrence>(allMonthOccurrences.size)
        val monthSkippedOccurrences = ArrayList<ScheduledOccurrence>()
        var totalIncome = 0L
        var totalExpense = 0L
        var receivedIncome = 0L
        var paidExpense = 0L
        for (occ in allMonthOccurrences) {
            if (occ.isSkipped) {
                monthSkippedOccurrences.add(occ)
            } else {
                monthOccurrences.add(occ)
                if (occ.item.kind.isIncome) {
                    totalIncome += occ.amountCents
                    if (occ.isCompleted) receivedIncome += occ.amountCents
                } else if (occ.item.kind.isExpense) {
                    totalExpense += occ.amountCents
                    if (occ.isCompleted) paidExpense += occ.amountCents
                }
            }
        }

        val breakdowns = DebtInterestEngine.computeDebtBreakdowns(
            debts = bd.debts,
            allPromos = bd.promos,
            allItems = bd.items,
            records = bd.occurrences,
            today = today,
            recordMap = recordMap
        )
        // Strict SimpleFIN total-only calculation invariant:
        // Totals always use ONLY BankAccountEntity.balanceCents and DebtEntity.currentBalanceCents.
        var totalDebt = 0L
        for (debt in bd.debts) totalDebt += debt.currentBalanceCents
        var totalMonthlyInt = 0L
        for (b in breakdowns.values) totalMonthlyInt += b.estimatedMonthlyInterestCents

        var totalChecking = 0L
        var totalSavings = 0L
        var totalInvestments = 0L
        for (acct in ag.accounts) {
            when {
                acct.type.isSpendableCash -> totalChecking += acct.balanceCents
                acct.type.isSavingsLike -> totalSavings += acct.balanceCents
                acct.type.isInvestmentOrBenefit -> totalInvestments += acct.balanceCents
            }
        }
        val totalAssets = totalChecking + totalSavings + totalInvestments
        val netWorth = totalAssets - totalDebt

        var totalGoalTarget = 0L
        var totalGoalSaved = 0L
        for (goal in ag.goals) {
            totalGoalTarget += goal.targetAmountCents
            totalGoalSaved += goal.savedAmountCents
        }

        val pastDueOccurrences = RecurrenceCalculator.findPastDueOccurrences(
            items = bd.items,
            records = bd.occurrences,
            today = today,
            recordMap = recordMap,
            zeroBalanceDebtIds = zeroBalanceDebtIds,
            zeroBalancePromoIds = zeroBalancePromoIds
        )
        var totalPastDueCents = 0L
        for (occ in pastDueOccurrences) totalPastDueCents += occ.amountCents

        val paycheckPlan = PaycheckPlanner.buildMonthlyPlan(
            selectedMonth = month,
            items = bd.items,
            records = bd.occurrences,
            goals = ag.goals,
            goalContributions = ag.goalContributions,
            accounts = ag.accounts,
            today = today,
            recordMap = recordMap,
            debts = bd.debts,
            paycheckDebtPayments = paycheckDebtPayments,
            maxAllocationPercent = settings.maxPaycheckAllocationPercent,
            surplusAllocationOrder = settings.surplusAllocationOrder,
            debtPromos = bd.promos
        )

        FinancialSnapshot(
            selectedMonth = month,
            bankAccounts = ag.accounts,
            accountTransactionCounts = ag.accountTransactionCounts,
            savingsGoals = ag.goals,
            goalContributions = ag.goalContributions,
            allItems = bd.items,
            allOccurrences = bd.occurrences,
            debts = bd.debts,
            debtPromos = bd.promos,
            debtBreakdowns = breakdowns,
            debtTransactionCounts = bd.debtTransactionCounts,
            totalTransactionCount = ag.accountTransactionCounts.values.sum() + bd.debtTransactionCounts.values.sum(),
            monthOccurrences = monthOccurrences,
            monthSkippedOccurrences = monthSkippedOccurrences,
            pastDueOccurrences = pastDueOccurrences,
            totalPastDueCents = totalPastDueCents,
            paycheckPlan = paycheckPlan,
            totalCheckingCents = totalChecking,
            totalSavingsCents = totalSavings,
            totalInvestmentsCents = totalInvestments,
            totalAssetsCents = totalAssets,
            netWorthCents = netWorth,
            totalGoalTargetCents = totalGoalTarget,
            totalGoalSavedCents = totalGoalSaved,
            totalIncomeCents = totalIncome,
            totalExpenseCents = totalExpense,
            netCashflowCents = totalIncome - totalExpense,
            receivedIncomeCents = receivedIncome,
            paidExpenseCents = paidExpense,
            totalDebtBalanceCents = totalDebt,
            totalMonthlyInterestCents = totalMonthlyInt
        )
    }.flowOn(Dispatchers.Default)

    private val ephemeralUiFlow = combine(
        combine(selectedDate, simpleFinState, isSimpleFinSyncing, pendingImportDraft) { date, sfState, syncing, draft ->
            UiControlData(date, sfState, syncing, draft)
        },
        combine(prefillBudgetItemDraft, appSettings, snackbarMessage) { prefill, settings, message ->
            ExtraUiData(prefill, settings, message)
        }
    ) { ctrl, extra ->
        EphemeralUiData(
            selectedDate = ctrl.selectedDate,
            simpleFinState = ctrl.simpleFinState,
            isSimpleFinSyncing = ctrl.isSimpleFinSyncing,
            pendingImportDraft = ctrl.pendingImportDraft,
            prefillBudgetItemDraft = extra.prefillBudgetItemDraft,
            appSettings = extra.appSettings,
            snackbarMessage = extra.snackbarMessage
        )
    }

    val uiState: StateFlow<BudgetUiState> = combine(
        financialSnapshotFlow,
        ephemeralUiFlow
    ) { fin, ui ->
        BudgetUiState(
            selectedMonth = fin.selectedMonth,
            selectedDate = ui.selectedDate?.takeIf { YearMonth.from(it) == fin.selectedMonth },
            bankAccounts = fin.bankAccounts,
            accountTransactionCounts = fin.accountTransactionCounts,
            savingsGoals = fin.savingsGoals,
            goalContributions = fin.goalContributions,
            allItems = fin.allItems,
            allOccurrences = fin.allOccurrences,
            debts = fin.debts,
            debtPromos = fin.debtPromos,
            debtBreakdowns = fin.debtBreakdowns,
            debtTransactionCounts = fin.debtTransactionCounts,
            totalTransactionCount = fin.totalTransactionCount,
            monthOccurrences = fin.monthOccurrences,
            monthSkippedOccurrences = fin.monthSkippedOccurrences,
            pastDueOccurrences = fin.pastDueOccurrences,
            totalPastDueCents = fin.totalPastDueCents,
            paycheckPlan = fin.paycheckPlan,
            totalCheckingCents = fin.totalCheckingCents,
            totalSavingsCents = fin.totalSavingsCents,
            totalInvestmentsCents = fin.totalInvestmentsCents,
            totalAssetsCents = fin.totalAssetsCents,
            netWorthCents = fin.netWorthCents,
            totalGoalTargetCents = fin.totalGoalTargetCents,
            totalGoalSavedCents = fin.totalGoalSavedCents,
            totalIncomeCents = fin.totalIncomeCents,
            totalExpenseCents = fin.totalExpenseCents,
            netCashflowCents = fin.netCashflowCents,
            receivedIncomeCents = fin.receivedIncomeCents,
            paidExpenseCents = fin.paidExpenseCents,
            totalDebtBalanceCents = fin.totalDebtBalanceCents,
            totalMonthlyInterestCents = fin.totalMonthlyInterestCents,
            simpleFinState = ui.simpleFinState,
            isSimpleFinSyncing = ui.isSimpleFinSyncing,
            pendingImportDraft = ui.pendingImportDraft,
            prefillBudgetItemDraft = ui.prefillBudgetItemDraft,
            appSettings = ui.appSettings,
            snackbarMessage = ui.snackbarMessage
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = BudgetUiState()
    )

    init {
        runAutomationCheck()
    }

    private fun runAutomationCheck() {
        viewModelScope.launch(Dispatchers.IO) {
            val summary = repository.runAutomatedUpdates()
            val notes = buildList<UiText> {
                if (summary.interestChargesApplied > 0) {
                    add(
                        UiText.StringResource(
                            R.string.msg_automation_interest_added,
                            listOf(
                                pluralUiText(
                                    summary.interestChargesApplied,
                                    R.string.count_monthly_interest_charge_one,
                                    R.string.count_monthly_interest_charge_other
                                )
                            )
                        )
                    )
                }
                if (summary.linkedPaymentsApplied > 0) {
                    add(
                        UiText.StringResource(
                            R.string.msg_automation_payments_applied,
                            listOf(
                                pluralUiText(
                                    summary.linkedPaymentsApplied,
                                    R.string.count_scheduled_debt_payment_one,
                                    R.string.count_scheduled_debt_payment_other
                                )
                            )
                        )
                    )
                }
            }
            if (notes.isNotEmpty()) {
                snackbarMessage.value = UiText.Joined(notes, " • ")
            }
        }
    }

    fun showMessage(message: UiText) {
        snackbarMessage.value = message
    }

    fun clearMessage() {
        snackbarMessage.value = null
    }

    // --- Calendar Navigation ---

    fun previousMonth() {
        selectedMonth.value = selectedMonth.value.minusMonths(1)
        selectedDate.value = null
    }

    fun nextMonth() {
        selectedMonth.value = selectedMonth.value.plusMonths(1)
        selectedDate.value = null
    }

    fun jumpToCurrentMonth() {
        selectedMonth.value = YearMonth.now()
        selectedDate.value = LocalDate.now()
    }

    fun selectDate(date: LocalDate?) {
        selectedDate.value = if (selectedDate.value == date) null else date
    }

    // --- On-Demand Paginated Transaction Loading ---

    suspend fun loadAccountTransactionsPage(
        accountId: Long,
        searchQuery: String = "",
        filterMode: AccountItemFilterMode = AccountItemFilterMode.ALL,
        limit: Int = 100,
        offset: Int = 0
    ): List<AccountTransactionEntity> = withContext(Dispatchers.IO) {
        repository.getAccountTransactionsPage(accountId, searchQuery, filterMode, limit, offset)
    }

    suspend fun loadDebtTransactionsPage(
        debtId: Long,
        searchQuery: String = "",
        filterMode: AccountItemFilterMode = AccountItemFilterMode.ALL,
        limit: Int = 100,
        offset: Int = 0
    ): List<DebtTransactionEntity> = withContext(Dispatchers.IO) {
        repository.getDebtTransactionsPage(debtId, searchQuery, filterMode, limit, offset)
    }

    suspend fun loadRecentDebtTransactions(debtId: Long, limit: Int = 50): List<DebtTransactionEntity> =
        withContext(Dispatchers.IO) {
            repository.getRecentDebtTransactions(debtId, limit)
        }

    // --- Bank, Savings & Investment Accounts ---

    fun saveBankAccount(account: BankAccountEntity, onSaved: ((Long) -> Unit)? = null) {
        viewModelScope.launch(Dispatchers.IO) {
            val savedId = repository.saveBankAccount(account)
            snackbarMessage.value = if (account.id == 0L) {
                UiText.StringResource(
                    R.string.msg_account_added,
                    listOf(UiText.StringResource(account.type.labelRes), account.name)
                )
            } else {
                UiText.StringResource(R.string.msg_account_updated, listOf(account.name))
            }
            if (onSaved != null) {
                withContext(Dispatchers.Main) { onSaved(savedId) }
            }
        }
    }

    fun deleteBankAccount(account: BankAccountEntity) {
        viewModelScope.launch(Dispatchers.IO) {
            repository.deleteBankAccount(account)
            snackbarMessage.value = UiText.StringResource(R.string.msg_account_deleted, listOf(account.name))
        }
    }

    fun setBankAccountBalance(account: BankAccountEntity, newBalanceCents: Long, note: String) {
        viewModelScope.launch(Dispatchers.IO) {
            repository.setBankAccountBalance(account.id, newBalanceCents, note)
            snackbarMessage.value = UiText.StringResource(
                R.string.msg_account_balance_set,
                listOf(account.name, Formatters.formatCents(newBalanceCents))
            )
        }
    }

    fun adjustBankAccountBalance(account: BankAccountEntity, signedDeltaCents: Long, note: String) {
        if (signedDeltaCents == 0L) return
        viewModelScope.launch(Dispatchers.IO) {
            val txType = if (signedDeltaCents > 0L) {
                AccountTransactionType.INCOME_DEPOSIT
            } else {
                AccountTransactionType.BILL_PAYMENT
            }
            repository.adjustBankAccountBalance(account.id, signedDeltaCents, txType, note)
            snackbarMessage.value = UiText.StringResource(
                R.string.msg_account_adjusted,
                listOf(account.name, Formatters.formatSignedCents(signedDeltaCents))
            )
        }
    }

    fun transferBetweenAccounts(
        fromAccount: BankAccountEntity,
        toAccount: BankAccountEntity,
        amountCents: Long,
        note: String
    ) {
        if (fromAccount.id == toAccount.id || amountCents <= 0L) return
        viewModelScope.launch(Dispatchers.IO) {
            repository.transferBetweenAccounts(fromAccount.id, toAccount.id, amountCents, note)
            snackbarMessage.value = UiText.StringResource(
                R.string.msg_account_transferred,
                listOf(Formatters.formatCents(amountCents), toAccount.name)
            )
        }
    }

    // --- Seamless 12-Category Account <-> Debt Reclassification ---

    fun convertBankAccountToDebt(
        account: BankAccountEntity,
        debtType: DebtAccountType,
        aprBasisPoints: Int = 0,
        minimumPaymentCents: Long = 0L,
        dueDayOfMonth: Int = 1,
        autoIncrementMonthlyInterest: Boolean = false,
        interestDayOfMonth: Int = 1,
        nameOverride: String? = null,
        balanceCentsOverride: Long? = null,
        notesOverride: String? = null,
        onConverted: ((Long) -> Unit)? = null
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            val newDebtId = repository.convertBankAccountToDebt(
                accountId = account.id,
                debtType = debtType,
                aprBasisPoints = aprBasisPoints,
                minimumPaymentCents = minimumPaymentCents,
                dueDayOfMonth = dueDayOfMonth,
                autoIncrementMonthlyInterest = autoIncrementMonthlyInterest,
                interestDayOfMonth = interestDayOfMonth,
                nameOverride = nameOverride,
                balanceCentsOverride = balanceCentsOverride,
                notesOverride = notesOverride
            )
            snackbarMessage.value = UiText.StringResource(
                R.string.msg_moved_to_category,
                listOf(nameOverride ?: account.name, UiText.StringResource(debtType.labelRes))
            )
            if (onConverted != null) {
                withContext(Dispatchers.Main) { onConverted(newDebtId) }
            }
        }
    }

    fun convertDebtToBankAccount(
        debt: DebtEntity,
        accountType: BankAccountType,
        isDefaultForBills: Boolean = false,
        nameOverride: String? = null,
        balanceCentsOverride: Long? = null,
        notesOverride: String? = null,
        onConverted: ((Long) -> Unit)? = null
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            val newAccId = repository.convertDebtToBankAccount(
                debtId = debt.id,
                accountType = accountType,
                isDefaultForBills = isDefaultForBills,
                nameOverride = nameOverride,
                balanceCentsOverride = balanceCentsOverride,
                notesOverride = notesOverride
            )
            snackbarMessage.value = UiText.StringResource(
                R.string.msg_moved_to_category,
                listOf(nameOverride ?: debt.name, UiText.StringResource(accountType.labelRes))
            )
            if (onConverted != null) {
                withContext(Dispatchers.Main) { onConverted(newAccId) }
            }
        }
    }

    // --- Undo / Reverse Manual History ---

    fun undoAccountTransaction(txId: Long, onDone: (() -> Unit)? = null) {
        viewModelScope.launch(Dispatchers.IO) {
            val ok = repository.undoAccountTransaction(txId)
            snackbarMessage.value = UiText.StringResource(
                if (ok) R.string.msg_undid_manual_tx else R.string.msg_cannot_delete_sfin
            )
            if (onDone != null) withContext(Dispatchers.Main) { onDone() }
        }
    }

    fun undoDebtTransaction(txId: Long, onDone: (() -> Unit)? = null) {
        viewModelScope.launch(Dispatchers.IO) {
            val ok = repository.undoDebtTransaction(txId)
            snackbarMessage.value = UiText.StringResource(
                if (ok) R.string.msg_undid_manual_entry else R.string.msg_cannot_delete_sfin
            )
            if (onDone != null) withContext(Dispatchers.Main) { onDone() }
        }
    }

    fun undoGoalContribution(contribId: Long) {
        viewModelScope.launch(Dispatchers.IO) {
            val ok = repository.undoGoalContribution(contribId)
            if (ok) snackbarMessage.value = UiText.StringResource(R.string.msg_undid_goal_contrib)
        }
    }

    // --- Savings Goals ---

    fun saveSavingsGoal(goal: SavingsGoalEntity) {
        viewModelScope.launch(Dispatchers.IO) {
            repository.saveSavingsGoal(goal)
            snackbarMessage.value = UiText.StringResource(
                if (goal.id == 0L) R.string.msg_goal_added else R.string.msg_goal_updated,
                listOf(goal.name)
            )
        }
    }

    fun deleteSavingsGoal(goal: SavingsGoalEntity) {
        viewModelScope.launch(Dispatchers.IO) {
            repository.deleteSavingsGoal(goal)
            snackbarMessage.value = UiText.StringResource(R.string.msg_goal_deleted, listOf(goal.name))
        }
    }

    fun recordGoalContribution(
        goal: SavingsGoalEntity,
        signedAmountCents: Long,
        sourceAccountId: Long?,
        syncLinkedAccount: Boolean,
        note: String
    ) {
        if (signedAmountCents == 0L) return
        viewModelScope.launch(Dispatchers.IO) {
            repository.recordGoalContribution(
                goalId = goal.id,
                signedAmountCents = signedAmountCents,
                sourceAccountId = sourceAccountId,
                syncLinkedAccount = syncLinkedAccount,
                note = note
            )
            snackbarMessage.value = UiText.StringResource(
                if (signedAmountCents > 0L) R.string.msg_goal_saved_amt else R.string.msg_goal_withdrew_amt,
                listOf(Formatters.formatCents(kotlin.math.abs(signedAmountCents)), goal.name)
            )
        }
    }

    fun togglePaycheckGoalSaved(
        allocation: GoalPaycheckAllocation,
        paycheckSourceAccountId: Long?
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            val savedNow = repository.togglePaycheckGoalContribution(
                goalId = allocation.goal.id,
                paycheckKey = allocation.paycheckKey,
                amountCents = allocation.suggestedAmountCents,
                paycheckDate = allocation.paycheckDate,
                sourceAccountId = paycheckSourceAccountId
            )
            snackbarMessage.value = if (savedNow) {
                UiText.StringResource(
                    R.string.msg_goal_paycheck_saved,
                    listOf(Formatters.formatCents(allocation.suggestedAmountCents), allocation.goal.name)
                )
            } else {
                UiText.StringResource(R.string.msg_goal_paycheck_undone, listOf(allocation.goal.name))
            }
        }
    }

    // --- Budget Items ---

    fun saveBudgetItem(
        item: BudgetItemEntity,
        matchedExternalTransactionId: String? = null,
        matchedOccurrenceEpochDay: Long? = null
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            val savedId = repository.saveBudgetItem(item)
            if (!matchedExternalTransactionId.isNullOrBlank() && matchedOccurrenceEpochDay != null) {
                val savedItem = item.copy(id = savedId)
                val txDate = LocalDate.ofEpochDay(matchedOccurrenceEpochDay)
                val scheduledDate = RecurrenceCalculator
                    .generateDatesForItem(savedItem, txDate.minusDays(7), txDate.plusDays(7))
                    .minByOrNull { kotlin.math.abs(ChronoUnit.DAYS.between(it, txDate)) }
                    ?: txDate
                repository.matchTransactionToOccurrence(
                    externalTransactionId = matchedExternalTransactionId,
                    amountAbsCents = item.amountCents,
                    transactionDate = txDate,
                    item = savedItem,
                    scheduledDate = scheduledDate
                )
            }
            if (item.autoApplyToDebtOnDue && item.linkedDebtId != null) {
                repository.runAutomatedUpdates()
            }
            snackbarMessage.value = UiText.StringResource(
                if (item.id == 0L) R.string.msg_item_added else R.string.msg_item_updated,
                listOf(item.title)
            )
        }
    }

    fun toggleBudgetItemActive(item: BudgetItemEntity) {
        viewModelScope.launch(Dispatchers.IO) {
            val nextActive = !item.isActive
            repository.saveBudgetItem(item.copy(isActive = nextActive))
            snackbarMessage.value = UiText.StringResource(
                if (nextActive) R.string.msg_item_resumed else R.string.msg_item_paused,
                listOf(item.title)
            )
        }
    }

    fun deleteBudgetItem(item: BudgetItemEntity) {
        viewModelScope.launch(Dispatchers.IO) {
            repository.deleteBudgetItem(item)
            snackbarMessage.value = UiText.StringResource(R.string.msg_item_deleted, listOf(item.title))
        }
    }

    // --- Select SimpleFIN Items -> Add as Recurring Bill / Income ---

    fun startRecurringFromSelectedItems(selectedItems: List<SelectedSimpleFinItem>) {
        if (selectedItems.isEmpty()) return
        val drafts = SimpleFinMapper.buildDraftsFromSelectedTransactions(
            selectedItems = selectedItems,
            existingItems = uiState.value.allItems
        )
        if (drafts.isEmpty()) {
            snackbarMessage.value = UiText.StringResource(R.string.msg_selected_zero_amount)
            return
        }
        if (drafts.size == 1) {
            prefillBudgetItemDraft.value = drafts.first()
        } else {
            pendingImportDraft.value = ImportReviewDraft(
                sourceLabel = "Selected SimpleFIN Items",
                sourceType = ImportSourceType.SIMPLEFIN,
                summaryNote = "Review ${Formatters.pluralize(drafts.size, "recurring item")} from selected account activity",
                sourceLabelUiText = UiText.StringResource(R.string.review_source_selected_simplefin),
                summaryNoteUiText = UiText.StringResource(
                    R.string.review_summary_selected_simplefin,
                    listOf(
                        pluralUiText(
                            drafts.size,
                            R.string.count_recurring_item_one,
                            R.string.count_recurring_item_other
                        )
                    )
                ),
                items = drafts
            )
        }
    }

    fun dismissPrefillBudgetItemDraft() {
        prefillBudgetItemDraft.value = null
    }

    // --- Manual Match / Unmatch SimpleFIN Transaction to Budget Occurrence ---

    fun matchTransactionToOccurrence(
        externalTransactionId: String,
        amountAbsCents: Long,
        transactionDate: LocalDate,
        item: BudgetItemEntity,
        scheduledDate: LocalDate,
        onDone: (() -> Unit)? = null
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            repository.matchTransactionToOccurrence(
                externalTransactionId = externalTransactionId,
                amountAbsCents = amountAbsCents,
                transactionDate = transactionDate,
                item = item,
                scheduledDate = scheduledDate
            )
            snackbarMessage.value = UiText.StringResource(
                R.string.msg_matched_to_item,
                listOf(item.title, Formatters.formatMonthDay(scheduledDate))
            )
            if (onDone != null) withContext(Dispatchers.Main) { onDone() }
        }
    }

    fun unmatchTransaction(externalTransactionId: String, onDone: (() -> Unit)? = null) {
        viewModelScope.launch(Dispatchers.IO) {
            val ok = repository.unmatchOccurrenceByExternalTransactionId(externalTransactionId)
            if (ok) snackbarMessage.value = UiText.StringResource(R.string.msg_unmatched_tx)
            if (onDone != null) withContext(Dispatchers.Main) { onDone() }
        }
    }

    // --- Occurrence Completion, Reschedule, Skip & Note ---

    fun toggleOccurrenceCompleted(occurrence: ScheduledOccurrence) {
        val newCompleted = !occurrence.isCompleted
        updateOccurrence(
            occurrence = occurrence,
            isCompleted = newCompleted,
            actualAmountCents = occurrence.amountCents
        )
    }

    fun updateOccurrence(
        occurrence: ScheduledOccurrence,
        isCompleted: Boolean,
        actualAmountCents: Long,
        overrideDate: LocalDate? = null,
        note: String? = null
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            repository.setOccurrenceStatus(
                item = occurrence.item,
                date = occurrence.scheduledDate,
                isCompleted = isCompleted,
                actualAmountCents = actualAmountCents,
                overrideDate = overrideDate,
                note = note
            )
            val isRescheduledNow = overrideDate != null && overrideDate != occurrence.date
            val linkedDebt = occurrence.item.linkedDebtId?.let { id -> uiState.value.debts.find { it.id == id } }
            val linkedAcc = occurrence.item.linkedAccountId?.let { id -> uiState.value.bankAccounts.find { it.id == id } }

            val parts = buildList<UiText> {
                if (isRescheduledNow) {
                    add(UiText.StringResource(R.string.msg_occ_moved_to, listOf(Formatters.formatMonthDay(overrideDate!!))))
                }
                if (linkedDebt != null && !linkedDebt.isSimpleFinSynced && occurrence.item.kind.isExpense) {
                    val res = when {
                        isCompleted && occurrence.item.linkedPromoId != null -> R.string.msg_occ_deducted_promo
                        isCompleted -> R.string.msg_occ_deducted_debt
                        occurrence.item.linkedPromoId != null -> R.string.msg_occ_restored_promo
                        else -> R.string.msg_occ_restored_debt
                    }
                    add(UiText.StringResource(res))
                }
                if (linkedAcc != null && !linkedAcc.isSimpleFinSynced) {
                    val res = when {
                        isCompleted && occurrence.item.kind.isIncome -> R.string.msg_occ_added_account
                        isCompleted -> R.string.msg_occ_deducted_account
                        else -> R.string.msg_occ_reversed_account
                    }
                    add(UiText.StringResource(res))
                }
            }
            if (parts.isNotEmpty()) {
                val verbRes = when {
                    isCompleted && occurrence.item.kind.isIncome -> R.string.msg_occ_marked_received
                    isCompleted -> R.string.msg_occ_marked_paid
                    isRescheduledNow -> R.string.msg_occ_updated_date
                    else -> R.string.msg_occ_marked_pending
                }
                snackbarMessage.value = UiText.Joined(
                    listOf(UiText.StringResource(verbRes), UiText.Joined(parts, ", ")),
                    " • "
                )
            }
        }
    }

    fun upcomingPaycheckTargets(fromDate: LocalDate = LocalDate.now()): List<ScheduledOccurrence> {
        val state = uiState.value
        return PaycheckPlanner.listUpcomingPaycheckTargets(
            items = state.allItems,
            records = state.allOccurrences,
            fromDate = fromDate,
            recordMap = latestRecordMap
        )
    }

    fun delayOccurrenceToNextPaycheck(
        occurrence: ScheduledOccurrence,
        fromPaycheckDate: LocalDate? = null
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            val state = uiState.value
            val resolution = PaycheckPlanner.resolveDelayToNextPaycheck(
                occurrence = occurrence,
                fromPaycheckDate = fromPaycheckDate,
                items = state.allItems,
                records = state.allOccurrences,
                today = LocalDate.now(),
                recordMap = latestRecordMap
            )
            repository.delayOccurrenceToPaycheck(
                item = occurrence.item,
                scheduledDate = occurrence.scheduledDate,
                actualAmountCents = occurrence.amountCents,
                targetEffectiveDate = resolution.targetEffectiveDate,
                targetMinPaycheckDate = resolution.targetMinPaycheckDate
            )
            snackbarMessage.value = if (resolution.targetPaycheck != null) {
                UiText.StringResource(
                    R.string.msg_delayed_to_check,
                    listOf(occurrence.item.title, Formatters.formatMonthDay(resolution.targetPaycheck.date))
                )
            } else {
                UiText.StringResource(
                    R.string.msg_delayed_no_check,
                    listOf(occurrence.item.title, Formatters.formatMonthDay(resolution.targetEffectiveDate))
                )
            }
        }
    }

    fun delayOccurrenceToPaycheck(
        occurrence: ScheduledOccurrence,
        targetPaycheck: ScheduledOccurrence
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            val resolution = PaycheckPlanner.resolveDelayToPaycheck(
                occurrence = occurrence,
                targetPaycheck = targetPaycheck
            )
            repository.delayOccurrenceToPaycheck(
                item = occurrence.item,
                scheduledDate = occurrence.scheduledDate,
                actualAmountCents = occurrence.amountCents,
                targetEffectiveDate = resolution.targetEffectiveDate,
                targetMinPaycheckDate = resolution.targetMinPaycheckDate
            )
            snackbarMessage.value = UiText.StringResource(
                R.string.msg_delayed_to_check,
                listOf(occurrence.item.title, Formatters.formatMonthDay(targetPaycheck.date))
            )
        }
    }

    fun delayAllPastDueToNextPaycheck() {
        val pastDue = uiState.value.pastDueOccurrences
        if (pastDue.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            val state = uiState.value
            val today = LocalDate.now()
            val recordMap = latestRecordMap.ifEmpty {
                state.allOccurrences.associateBy { it.budgetItemId to it.scheduledDateEpochDay }
            }
            var firstTargetCheckDate: LocalDate? = null
            for (occ in pastDue) {
                val resolution = PaycheckPlanner.resolveDelayToNextPaycheck(
                    occurrence = occ,
                    fromPaycheckDate = null,
                    items = state.allItems,
                    records = state.allOccurrences,
                    today = today,
                    recordMap = recordMap
                )
                if (firstTargetCheckDate == null) {
                    firstTargetCheckDate = resolution.targetPaycheck?.date
                }
                repository.delayOccurrenceToPaycheck(
                    item = occ.item,
                    scheduledDate = occ.scheduledDate,
                    actualAmountCents = occ.amountCents,
                    targetEffectiveDate = resolution.targetEffectiveDate,
                    targetMinPaycheckDate = resolution.targetMinPaycheckDate
                )
            }
            val countText = pluralUiText(
                pastDue.size,
                R.string.count_past_due_bill_one,
                R.string.count_past_due_bill_other
            )
            snackbarMessage.value = if (firstTargetCheckDate != null) {
                UiText.StringResource(
                    R.string.msg_delayed_past_due_to_check,
                    listOf(countText, Formatters.formatMonthDay(firstTargetCheckDate))
                )
            } else {
                UiText.StringResource(R.string.msg_delayed_past_due_fallback, listOf(countText))
            }
        }
    }

    fun resetOccurrenceSchedule(occurrence: ScheduledOccurrence) {
        viewModelScope.launch(Dispatchers.IO) {
            repository.resetOccurrenceSchedule(
                item = occurrence.item,
                scheduledDate = occurrence.scheduledDate
            )
            snackbarMessage.value = UiText.StringResource(
                R.string.msg_reset_schedule,
                listOf(occurrence.item.title, Formatters.formatMonthDay(occurrence.scheduledDate))
            )
        }
    }

    fun setOccurrenceSkipped(occurrence: ScheduledOccurrence, isSkipped: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            repository.setOccurrenceSkipped(
                item = occurrence.item,
                scheduledDate = occurrence.scheduledDate,
                isSkipped = isSkipped
            )
            snackbarMessage.value = UiText.StringResource(
                if (isSkipped) R.string.msg_skipped_item else R.string.msg_restored_item,
                listOf(occurrence.item.title, Formatters.formatMonthDay(occurrence.date))
            )
        }
    }

    // --- Cards, Loans & Special Financing (0% Promos) ---

    fun saveDebt(debt: DebtEntity, onSaved: ((Long) -> Unit)? = null) {
        viewModelScope.launch(Dispatchers.IO) {
            val savedId = repository.saveDebt(debt)
            snackbarMessage.value = if (debt.id == 0L) {
                UiText.StringResource(
                    R.string.msg_debt_added,
                    listOf(UiText.StringResource(debt.debtType.labelRes), debt.name)
                )
            } else {
                UiText.StringResource(R.string.msg_account_updated, listOf(debt.name))
            }
            if (onSaved != null) {
                withContext(Dispatchers.Main) { onSaved(savedId) }
            }
        }
    }

    fun deleteDebt(debt: DebtEntity) {
        viewModelScope.launch(Dispatchers.IO) {
            repository.deleteDebt(debt)
            snackbarMessage.value = UiText.StringResource(R.string.msg_debt_removed, listOf(debt.name))
        }
    }

    fun toggleDebtPriority(debt: DebtEntity) {
        viewModelScope.launch(Dispatchers.IO) {
            val newRank = repository.toggleDebtPriority(debt.id)
            if (newRank != null) {
                snackbarMessage.value = if (newRank > 0) {
                    UiText.StringResource(R.string.msg_priority_marked, listOf(debt.name, newRank))
                } else {
                    UiText.StringResource(R.string.msg_priority_removed, listOf(debt.name))
                }
            }
        }
    }

    fun moveDebtPriority(debt: DebtEntity, moveUp: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            val newRank = repository.moveDebtPriority(debt.id, moveUp)
            if (newRank != null && newRank > 0) {
                snackbarMessage.value = UiText.StringResource(R.string.msg_priority_moved, listOf(debt.name, newRank))
            }
        }
    }

    fun togglePaycheckPriorityDebtPaid(
        allocation: PriorityDebtPaycheckAllocation,
        paycheckSourceAccountId: Long?
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            val paidNow = repository.togglePaycheckPriorityDebtPayment(
                debtId = allocation.debt.id,
                paycheckKey = allocation.paycheckKey,
                amountCents = allocation.suggestedAmountCents,
                paycheckDate = allocation.paycheckDate,
                sourceAccountId = paycheckSourceAccountId
            )
            snackbarMessage.value = if (paidNow) {
                UiText.StringResource(
                    R.string.msg_priority_paid_extra,
                    listOf(Formatters.formatCents(allocation.suggestedAmountCents), allocation.debt.name)
                )
            } else {
                UiText.StringResource(R.string.msg_priority_undid_extra, listOf(allocation.debt.name))
            }
        }
    }

    fun saveDebtPromo(
        promo: DebtPromoEntity,
        addToParentBalance: Boolean,
        autoBudgetMonthly: Boolean
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            val savedId = repository.saveDebtPromo(
                promo = promo,
                addToParentBalance = addToParentBalance,
                autoBudgetMonthly = autoBudgetMonthly
            )
            val budgetNote: UiText = if (autoBudgetMonthly) {
                UiText.StringResource(R.string.msg_promo_scheduled_suffix)
            } else {
                UiText.DynamicString("")
            }
            snackbarMessage.value = when {
                savedId == 0L && promo.id != 0L ->
                    UiText.StringResource(R.string.msg_promo_removed_zero, listOf(promo.name))
                savedId == 0L ->
                    UiText.StringResource(R.string.msg_promo_must_be_positive)
                promo.id == 0L ->
                    UiText.StringResource(R.string.msg_promo_added, listOf(promo.name, budgetNote))
                else ->
                    UiText.StringResource(R.string.msg_promo_updated, listOf(promo.name, budgetNote))
            }
        }
    }

    fun deleteDebtPromo(promo: DebtPromoEntity) {
        viewModelScope.launch(Dispatchers.IO) {
            repository.deleteDebtPromo(promo)
            snackbarMessage.value = UiText.StringResource(R.string.msg_promo_deleted, listOf(promo.name))
        }
    }

    fun recordPromoPayment(promo: DebtPromoEntity, paymentCents: Long, note: String) {
        if (paymentCents <= 0L) return
        viewModelScope.launch(Dispatchers.IO) {
            val applied = minOf(paymentCents, promo.currentBalanceCents)
            val paidOff = applied >= promo.currentBalanceCents
            repository.recordPromoPayment(
                promoId = promo.id,
                paymentCents = paymentCents,
                note = note.ifBlank { "0% Promo payment: ${promo.name}" }
            )
            snackbarMessage.value = if (paidOff) {
                UiText.StringResource(R.string.msg_promo_paid_off, listOf(promo.name))
            } else {
                UiText.StringResource(
                    R.string.msg_promo_applied,
                    listOf(Formatters.formatCents(applied), promo.name)
                )
            }
        }
    }

    fun recordManualDebtPayment(debt: DebtEntity, paymentCents: Long, note: String) {
        if (paymentCents <= 0L) return
        viewModelScope.launch(Dispatchers.IO) {
            val applied = minOf(paymentCents, debt.currentBalanceCents)
            repository.recordDebtTransaction(
                debtId = debt.id,
                type = DebtTransactionType.PAYMENT,
                signedAmountCents = -applied,
                note = note.ifBlank { "Manual payment" }
            )
            snackbarMessage.value = UiText.StringResource(
                R.string.msg_debt_payment_recorded,
                listOf(Formatters.formatCents(applied), debt.name)
            )
        }
    }

    fun recordManualDebtCharge(debt: DebtEntity, chargeCents: Long, note: String) {
        if (chargeCents <= 0L) return
        viewModelScope.launch(Dispatchers.IO) {
            repository.recordDebtTransaction(
                debtId = debt.id,
                type = DebtTransactionType.MANUAL_ADJUSTMENT,
                signedAmountCents = chargeCents,
                note = note.ifBlank { "New charge" }
            )
            snackbarMessage.value = UiText.StringResource(
                R.string.msg_debt_charge_logged,
                listOf(Formatters.formatCents(chargeCents), debt.name)
            )
        }
    }

    fun applyMonthlyInterestNow(debt: DebtEntity) {
        if (debt.isSimpleFinSynced) {
            snackbarMessage.value = UiText.StringResource(R.string.msg_debt_interest_sfin, listOf(debt.name))
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            val added = repository.applyMonthlyInterestNow(debt.id)
            snackbarMessage.value = if (added > 0L) {
                UiText.StringResource(
                    R.string.msg_debt_interest_added,
                    listOf(Formatters.formatCents(added), debt.name)
                )
            } else {
                UiText.StringResource(R.string.msg_debt_interest_none)
            }
        }
    }

    fun updateLinkedPaymentAmount(item: BudgetItemEntity, newAmountCents: Long) {
        if (newAmountCents <= 0L) return
        viewModelScope.launch(Dispatchers.IO) {
            repository.saveBudgetItem(item.copy(amountCents = newAmountCents))
            snackbarMessage.value = UiText.StringResource(
                R.string.msg_item_updated_to,
                listOf(item.title, Formatters.formatCents(newAmountCents))
            )
        }
    }

    // --- Unified Import Review Flow (Spreadsheet, .bak Merge, SimpleFIN) ---

    fun importSpreadsheetBytes(
        fileName: String,
        bytes: ByteArray,
        localizedHeaderAliases: Map<String, String> = emptyMap()
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            val snapshot = repository.exportMetadataSnapshot()
            val result = SpreadsheetImporter.parseSpreadsheet(
                fileName = fileName,
                bytes = bytes,
                existingItems = snapshot.budgetItems,
                existingDebts = snapshot.debts,
                existingPromos = snapshot.debtPromos,
                existingAccounts = snapshot.bankAccounts,
                existingGoals = snapshot.savingsGoals,
                localizedHeaderAliases = localizedHeaderAliases
            )
            result.fold(
                onSuccess = { draft ->
                    if (draft.totalCount == 0) {
                        snackbarMessage.value = UiText.StringResource(R.string.msg_import_no_rows, listOf(fileName))
                    } else {
                        pendingImportDraft.value = draft
                    }
                },
                onFailure = { err ->
                    val detail: UiText = when (err) {
                        is LocalizedException -> err.uiText
                        else -> err.message?.takeIf { it.isNotBlank() }?.let { UiText.DynamicString(it) }
                            ?: UiText.StringResource(R.string.msg_import_unsupported_format)
                    }
                    snackbarMessage.value = UiText.StringResource(R.string.msg_import_parse_error, listOf(detail))
                }
            )
        }
    }

    fun openBackupMergeReview(backup: BudgetBackupFile, sourceLabel: String = "Backup (.bak)") {
        viewModelScope.launch(Dispatchers.IO) {
            val snapshot = repository.exportMetadataSnapshot()
            val draft = BackupManager.toImportReviewDraft(
                backup = backup,
                sourceLabel = sourceLabel,
                existingItems = snapshot.budgetItems,
                existingDebts = snapshot.debts,
                existingPromos = snapshot.debtPromos,
                existingAccounts = snapshot.bankAccounts,
                existingGoals = snapshot.savingsGoals
            )
            if (draft.totalCount == 0) {
                snackbarMessage.value = UiText.StringResource(R.string.msg_backup_empty)
            } else {
                pendingImportDraft.value = draft
            }
        }
    }

    fun updatePendingImportDraft(transform: (ImportReviewDraft) -> ImportReviewDraft) {
        val current = pendingImportDraft.value ?: return
        pendingImportDraft.value = transform(current)
    }

    fun reclassifyImportAccountToDebt(accountKey: String, targetDebtType: DebtAccountType) {
        val current = pendingImportDraft.value ?: return
        val acc = current.accounts.find { it.key == accountKey } ?: return
        val converted = SimpleFinMapper.reclassifyAccountDraftToDebt(
            accountDraft = acc,
            targetDebtType = targetDebtType,
            existingDebts = uiState.value.debts
        )
        pendingImportDraft.value = current.copy(
            accounts = current.accounts.filterNot { it.key == accountKey },
            debts = current.debts + converted
        )
    }

    fun reclassifyImportDebtToAccount(debtKey: String, targetAccountType: BankAccountType) {
        val current = pendingImportDraft.value ?: return
        val debt = current.debts.find { it.key == debtKey } ?: return
        val converted = SimpleFinMapper.reclassifyDebtDraftToAccount(
            debtDraft = debt,
            targetAccountType = targetAccountType,
            existingAccounts = uiState.value.bankAccounts
        )
        pendingImportDraft.value = current.copy(
            debts = current.debts.filterNot { it.key == debtKey },
            accounts = current.accounts + converted
        )
    }

    fun associateImportAccountWithExisting(
        accountKey: String,
        targetKind: MergeTargetKind?,
        targetId: Long?
    ) = associateImportEntryWithExisting(accountKey = accountKey, debtKey = null, targetKind = targetKind, targetId = targetId)

    fun associateImportDebtWithExisting(
        debtKey: String,
        targetKind: MergeTargetKind?,
        targetId: Long?
    ) = associateImportEntryWithExisting(accountKey = null, debtKey = debtKey, targetKind = targetKind, targetId = targetId)

    private fun associateImportEntryWithExisting(
        accountKey: String?,
        debtKey: String?,
        targetKind: MergeTargetKind?,
        targetId: Long?
    ) {
        val current = pendingImportDraft.value ?: return
        val targetAccount = if (targetKind == MergeTargetKind.BANK_ACCOUNT && targetId != null) {
            uiState.value.bankAccounts.find { it.id == targetId }
        } else null
        val targetDebt = if (targetKind == MergeTargetKind.DEBT && targetId != null) {
            uiState.value.debts.find { it.id == targetId }
        } else null

        pendingImportDraft.value = current.copy(
            accounts = current.accounts.map { acc ->
                when {
                    accountKey != null && acc.key == accountKey ->
                        SimpleFinMapper.associateAccountDraftWithExisting(acc, targetAccount, targetDebt)
                    targetKind != null && targetId != null &&
                        acc.conflictExistingId == targetId &&
                        (acc.conflictExistingKind ?: MergeTargetKind.BANK_ACCOUNT) == targetKind ->
                        SimpleFinMapper.associateAccountDraftWithExisting(acc, null, null)
                    else -> acc
                }
            },
            debts = current.debts.map { debt ->
                when {
                    debtKey != null && debt.key == debtKey ->
                        SimpleFinMapper.associateDebtDraftWithExisting(debt, targetDebt, targetAccount)
                    targetKind != null && targetId != null &&
                        debt.conflictExistingId == targetId &&
                        (debt.conflictExistingKind ?: MergeTargetKind.DEBT) == targetKind ->
                        SimpleFinMapper.associateDebtDraftWithExisting(debt, null, null)
                    else -> debt
                }
            }
        )
    }

    fun appendSelectedItemsToPendingDraft(selectedItems: List<SelectedSimpleFinItem>) {
        val current = pendingImportDraft.value ?: return
        val newDrafts = SimpleFinMapper.buildDraftsFromSelectedTransactions(
            selectedItems = selectedItems,
            existingItems = uiState.value.allItems
        )
        if (newDrafts.isEmpty()) return
        val existingTitles = current.items.map { Formatters.normalizeName(it.title) }.toSet()
        val deduped = newDrafts.filterNot { Formatters.normalizeName(it.title) in existingTitles }
        pendingImportDraft.value = current.copy(items = current.items + deduped)
        snackbarMessage.value = UiText.StringResource(
            R.string.msg_added_recurring_to_tab,
            listOf(pluralUiText(deduped.size, R.string.count_recurring_item_one, R.string.count_recurring_item_other))
        )
    }

    fun dismissImportDraft() {
        pendingImportDraft.value = null
    }

    fun commitPendingImportDraft() {
        val draft = pendingImportDraft.value ?: return
        viewModelScope.launch(Dispatchers.IO) {
            val summary = repository.applyImportDraft(draft)
            pendingImportDraft.value = null
            snackbarMessage.value = summary.toUiText()
        }
    }

    // --- SimpleFIN Bridge Integration ---

    fun connectSimpleFin(
        rawTokenOrUrl: String,
        matchPostedTransactions: Boolean,
        autoSyncDaily: Boolean
    ) {
        val store = simpleFinStore ?: return
        if (isSimpleFinSyncing.value) return
        viewModelScope.launch(Dispatchers.IO) {
            isSimpleFinSyncing.value = true
            try {
                val accessUrl = SimpleFinClient.claimAccessUrl(rawTokenOrUrl).getOrThrow()
                store.saveAccessUrl(accessUrl)
                store.setMatchPostedTransactionsEnabled(matchPostedTransactions)
                store.setAutoSyncDailyEnabled(autoSyncDaily)

                val startSec = Instant.now().minus(90, ChronoUnit.DAYS).epochSecond
                val accountSet = SimpleFinClient.fetchAccountSet(
                    accessUrl = accessUrl,
                    startDateEpochSeconds = startSec
                ).getOrThrow()

                store.setLastSyncEpochMillis(System.currentTimeMillis())
                simpleFinState.value = store.getState()

                val snapshot = repository.exportMetadataSnapshot()
                val draft = SimpleFinMapper.toImportReviewDraft(
                    accountSet = accountSet,
                    existingAccounts = snapshot.bankAccounts,
                    existingDebts = snapshot.debts,
                    existingItems = snapshot.budgetItems
                )
                if (draft.totalCount == 0) {
                    snackbarMessage.value = UiText.StringResource(R.string.msg_sfin_connected_empty)
                } else {
                    pendingImportDraft.value = draft
                    snackbarMessage.value = UiText.StringResource(R.string.msg_sfin_connected_review)
                }
            } catch (e: Exception) {
                simpleFinState.value = store.getState()
                snackbarMessage.value = when (e) {
                    is LocalizedException -> e.uiText
                    else -> e.message?.takeIf { it.isNotBlank() }?.let { UiText.DynamicString(it) }
                        ?: UiText.StringResource(R.string.msg_sfin_connect_failed)
                }
            } finally {
                isSimpleFinSyncing.value = false
            }
        }
    }

    fun syncSimpleFinNow() {
        val store = simpleFinStore ?: return
        if (isSimpleFinSyncing.value) return
        viewModelScope.launch(Dispatchers.IO) {
            val accessUrl = store.getAccessUrl()
            if (accessUrl.isNullOrBlank()) {
                snackbarMessage.value = UiText.StringResource(R.string.msg_sfin_not_connected)
                return@launch
            }
            isSimpleFinSyncing.value = true
            try {
                val nowMs = System.currentTimeMillis()
                val startSec = Instant.now().minus(30, ChronoUnit.DAYS).epochSecond
                val accountSet = SimpleFinClient.fetchAccountSet(
                    accessUrl = accessUrl,
                    startDateEpochSeconds = startSec
                ).getOrThrow()
                val summary = repository.syncSimpleFinAccountSet(
                    accountSet = accountSet,
                    matchPostedTransactions = store.isMatchPostedTransactionsEnabled(),
                    syncTimestampMillis = nowMs
                )
                store.setLastSyncEpochMillis(nowMs)
                simpleFinState.value = store.getState()
                snackbarMessage.value = summary.toUiText()
            } catch (e: Exception) {
                snackbarMessage.value = when (e) {
                    is LocalizedException -> e.uiText
                    else -> e.message?.takeIf { it.isNotBlank() }?.let { UiText.DynamicString(it) }
                        ?: UiText.StringResource(R.string.msg_sfin_sync_failed)
                }
            } finally {
                isSimpleFinSyncing.value = false
            }
        }
    }

    fun discoverSimpleFinAccounts() = fetchSimpleFinDiscoveryDraft(onlyUnlinkedAccounts = false)

    fun checkForNewSimpleFinAccounts() = fetchSimpleFinDiscoveryDraft(onlyUnlinkedAccounts = true)

    private fun fetchSimpleFinDiscoveryDraft(onlyUnlinkedAccounts: Boolean) {
        val store = simpleFinStore ?: return
        if (isSimpleFinSyncing.value) return
        viewModelScope.launch(Dispatchers.IO) {
            val accessUrl = store.getAccessUrl()
            if (accessUrl.isNullOrBlank()) {
                snackbarMessage.value = UiText.StringResource(R.string.msg_sfin_not_connected)
                return@launch
            }
            isSimpleFinSyncing.value = true
            try {
                val startSec = Instant.now().minus(90, ChronoUnit.DAYS).epochSecond
                val accountSet = SimpleFinClient.fetchAccountSet(
                    accessUrl = accessUrl,
                    startDateEpochSeconds = startSec
                ).getOrThrow()
                val snapshot = repository.exportMetadataSnapshot()
                val draft = SimpleFinMapper.toImportReviewDraft(
                    accountSet = accountSet,
                    existingAccounts = snapshot.bankAccounts,
                    existingDebts = snapshot.debts,
                    existingItems = snapshot.budgetItems,
                    onlyUnlinkedAccounts = onlyUnlinkedAccounts
                )
                if (draft.totalCount == 0) {
                    if (onlyUnlinkedAccounts) {
                        val linkedCount = accountSet.accounts.count { it.id.isNotBlank() }
                        snackbarMessage.value = if (linkedCount > 0) {
                            UiText.StringResource(
                                R.string.msg_sfin_no_new_all_linked,
                                listOf(pluralUiText(linkedCount, R.string.count_account_one, R.string.count_account_other))
                            )
                        } else {
                            UiText.StringResource(R.string.msg_sfin_no_accounts_returned)
                        }
                    } else {
                        snackbarMessage.value = UiText.StringResource(R.string.msg_sfin_no_accounts_returned_alt)
                    }
                } else {
                    pendingImportDraft.value = draft
                }
            } catch (e: Exception) {
                snackbarMessage.value = when (e) {
                    is LocalizedException -> e.uiText
                    else -> e.message?.takeIf { it.isNotBlank() }?.let { UiText.DynamicString(it) }
                        ?: UiText.StringResource(
                            if (onlyUnlinkedAccounts) R.string.msg_sfin_check_new_failed else R.string.msg_sfin_fetch_failed
                        )
                }
            } finally {
                isSimpleFinSyncing.value = false
            }
        }
    }

    suspend fun fetchSimpleFinCandidatesForLinking(): Result<List<RemoteSimpleFinCandidate>> {
        val store = simpleFinStore ?: return Result.failure(
            LocalizedException(
                UiText.StringResource(R.string.msg_sfin_not_available),
                "SimpleFIN is not available"
            )
        )
        val accessUrl = store.getAccessUrl()
        if (accessUrl.isNullOrBlank()) {
            return Result.failure(
                LocalizedException(
                    UiText.StringResource(R.string.msg_sfin_not_connected),
                    "SimpleFIN is not connected"
                )
            )
        }
        return withContext(Dispatchers.IO) {
            runCatching {
                val startSec = Instant.now().minus(90, ChronoUnit.DAYS).epochSecond
                val accountSet = SimpleFinClient.fetchAccountSet(
                    accessUrl = accessUrl,
                    startDateEpochSeconds = startSec
                ).getOrThrow()
                val snapshot = repository.exportMetadataSnapshot()
                val linkedAccBySfin = snapshot.bankAccounts
                    .mapNotNull { a -> a.simpleFinAccountId?.let { it to a.name } }
                    .toMap()
                val linkedDebtBySfin = snapshot.debts
                    .mapNotNull { d -> d.simpleFinAccountId?.let { it to d.name } }
                    .toMap()

                accountSet.accounts
                    .filter { it.id.isNotBlank() }
                    .map { sfAcc ->
                        val orgName = accountSet.orgNameFor(sfAcc).orEmpty()
                        val displayName = SimpleFinMapper.buildAccountDisplayName(sfAcc, orgName)
                        val kind = SimpleFinMapper.classifyAccount(sfAcc, orgName)
                        val isDebt = kind == SimpleFinAccountKind.DEBT
                        val typeLabel: String
                        val typeLabelRes: Int
                        if (isDebt) {
                            val dt = SimpleFinMapper.classifyDebtSubtype(sfAcc, orgName)
                            typeLabel = dt.displayName
                            typeLabelRes = dt.labelRes
                        } else {
                            val bt = kind.toBankAccountTypeOrNull() ?: BankAccountType.CHECKING
                            typeLabel = bt.displayName
                            typeLabelRes = bt.labelRes
                        }
                        val balanceCents = SimpleFinClient.parseAmountToCents(sfAcc.balance)
                        RemoteSimpleFinCandidate(
                            account = sfAcc,
                            orgName = orgName,
                            displayName = displayName,
                            balanceCents = if (isDebt) kotlin.math.abs(balanceCents) else balanceCents,
                            isDebt = isDebt,
                            typeLabel = typeLabel,
                            typeLabelRes = typeLabelRes,
                            alreadyLinkedLocalName = linkedAccBySfin[sfAcc.id] ?: linkedDebtBySfin[sfAcc.id]
                        )
                    }
            }
        }
    }

    fun mergeLocalWithExistingSimpleFin(
        localKind: MergeTargetKind,
        localId: Long,
        simpleFinKind: MergeTargetKind,
        simpleFinId: Long
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val result = repository.mergeLocalWithExistingSimpleFin(
                    localKind = localKind,
                    localId = localId,
                    simpleFinKind = simpleFinKind,
                    simpleFinId = simpleFinId
                )
                snackbarMessage.value = UiText.StringResource(R.string.msg_sfin_merged_into, listOf(result.mergedName))
            } catch (e: Exception) {
                snackbarMessage.value = when (e) {
                    is LocalizedException -> e.uiText
                    else -> e.message?.takeIf { it.isNotBlank() }?.let { UiText.DynamicString(it) }
                        ?: UiText.StringResource(R.string.msg_sfin_merge_failed)
                }
            }
        }
    }

    fun linkLocalWithRemoteSimpleFin(
        localKind: MergeTargetKind,
        localId: Long,
        candidate: RemoteSimpleFinCandidate
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val nowMs = System.currentTimeMillis()
                val result = repository.linkAndMergeLocalWithRemoteSimpleFin(
                    localKind = localKind,
                    localId = localId,
                    remoteAccount = candidate.account,
                    orgName = candidate.orgName,
                    syncTimestampMillis = nowMs
                )
                simpleFinStore?.let { store ->
                    store.setLastSyncEpochMillis(nowMs)
                    simpleFinState.value = store.getState()
                }
                snackbarMessage.value = if (result.transactionsImported > 0) {
                    UiText.StringResource(
                        R.string.msg_sfin_linked_merged_imported,
                        listOf(
                            result.mergedName,
                            pluralUiText(result.transactionsImported, R.string.count_item_one, R.string.count_item_other)
                        )
                    )
                } else {
                    UiText.StringResource(R.string.msg_sfin_linked_merged, listOf(result.mergedName))
                }
            } catch (e: Exception) {
                snackbarMessage.value = when (e) {
                    is LocalizedException -> e.uiText
                    else -> e.message?.takeIf { it.isNotBlank() }?.let { UiText.DynamicString(it) }
                        ?: UiText.StringResource(R.string.msg_sfin_link_failed)
                }
            }
        }
    }

    fun setSimpleFinAutoSyncDaily(enabled: Boolean) {
        val store = simpleFinStore ?: return
        store.setAutoSyncDailyEnabled(enabled)
        simpleFinState.value = store.getState()
    }

    fun setSimpleFinMatchPostedTransactions(enabled: Boolean) {
        val store = simpleFinStore ?: return
        store.setMatchPostedTransactionsEnabled(enabled)
        simpleFinState.value = store.getState()
    }

    fun disconnectSimpleFin() {
        val store = simpleFinStore ?: return
        store.clearCredentials()
        simpleFinState.value = store.getState()
        snackbarMessage.value = UiText.StringResource(R.string.msg_sfin_disconnected)
    }

    // --- App Settings (Reminders, App Lock, Transaction Storage Pruning) ---

    fun setBillRemindersEnabled(enabled: Boolean) {
        val store = preferencesStore ?: return
        store.setBillRemindersEnabled(enabled)
        appSettings.value = store.load()
        snackbarMessage.value = UiText.StringResource(
            if (enabled) R.string.msg_bill_reminders_on else R.string.msg_bill_reminders_off
        )
    }

    fun setReminderDaysAhead(days: Int) {
        val store = preferencesStore ?: return
        store.setReminderDaysAhead(days)
        appSettings.value = store.load()
    }

    fun setPromoRemindersEnabled(enabled: Boolean) {
        val store = preferencesStore ?: return
        store.setPromoRemindersEnabled(enabled)
        appSettings.value = store.load()
    }

    fun setAppLockEnabled(enabled: Boolean) {
        val store = preferencesStore ?: return
        store.setAppLockEnabled(enabled)
        appSettings.value = store.load()
        snackbarMessage.value = UiText.StringResource(
            if (enabled) R.string.msg_app_lock_on else R.string.msg_app_lock_off
        )
    }

    fun setMaxPaycheckAllocationPercent(percent: Int) {
        val clamped = percent.coerceIn(
            AppPreferences.MIN_PAYCHECK_ALLOCATION_PERCENT,
            AppPreferences.MAX_PAYCHECK_ALLOCATION_PERCENT
        )
        val store = preferencesStore
        if (store != null) {
            store.setMaxPaycheckAllocationPercent(clamped)
            appSettings.value = store.load()
        } else {
            appSettings.value = appSettings.value.copy(maxPaycheckAllocationPercent = clamped)
        }
    }

    fun setSurplusAllocationOrder(order: SurplusAllocationOrder) {
        val store = preferencesStore
        if (store != null) {
            store.setSurplusAllocationOrder(order)
            appSettings.value = store.load()
        } else {
            appSettings.value = appSettings.value.copy(surplusAllocationOrder = order)
        }
    }

    fun pruneOldUnmatchedSyncedTransactions(olderThanDays: Int) {
        viewModelScope.launch(Dispatchers.IO) {
            val removed = repository.pruneOldUnmatchedSyncedTransactions(olderThanDays)
            snackbarMessage.value = if (removed > 0) {
                UiText.StringResource(
                    R.string.msg_pruned_items,
                    listOf(pluralUiText(removed, R.string.count_old_synced_item_one, R.string.count_old_synced_item_other))
                )
            } else {
                UiText.StringResource(R.string.msg_pruned_none)
            }
        }
    }

    // --- Exports & Backups ---

    suspend fun prepareMonthlyExportData(yearMonth: YearMonth): MonthlyExportData = withContext(Dispatchers.IO) {
        val rawSnapshot = repository.exportMetadataSnapshot()
        val settings = appSettings.value
        val recordMap = rawSnapshot.occurrences.associateBy { it.budgetItemId to it.scheduledDateEpochDay }
        val zeroBalanceDebtIds = rawSnapshot.debts.asSequence()
            .filter { it.currentBalanceCents <= 0L }
            .map { it.id }
            .toSet()
        val activePromos = rawSnapshot.debtPromos.filter {
            it.currentBalanceCents > 0L && it.debtId !in zeroBalanceDebtIds
        }
        val snapshot = rawSnapshot.copy(debtPromos = activePromos)
        val zeroBalancePromoIds = rawSnapshot.debtPromos.asSequence()
            .filter { it.currentBalanceCents <= 0L || it.debtId in zeroBalanceDebtIds }
            .map { it.id }
            .toSet()
        val occs = RecurrenceCalculator.generateOccurrencesForMonth(
            items = snapshot.budgetItems,
            records = snapshot.occurrences,
            yearMonth = yearMonth,
            recordMap = recordMap,
            zeroBalanceDebtIds = zeroBalanceDebtIds,
            zeroBalancePromoIds = zeroBalancePromoIds
        )
        val plan = PaycheckPlanner.buildMonthlyPlan(
            selectedMonth = yearMonth,
            items = snapshot.budgetItems,
            records = snapshot.occurrences,
            goals = snapshot.savingsGoals,
            goalContributions = snapshot.goalContributions,
            accounts = snapshot.bankAccounts,
            recordMap = recordMap,
            debts = snapshot.debts,
            paycheckDebtPayments = snapshot.paycheckDebtPayments,
            maxAllocationPercent = settings.maxPaycheckAllocationPercent,
            surplusAllocationOrder = settings.surplusAllocationOrder,
            debtPromos = snapshot.debtPromos
        )
        MonthlyExportData(snapshot, occs, plan)
    }

    suspend fun buildBackupBytes(): ByteArray = withContext(Dispatchers.IO) {
        val snapshot = repository.exportSnapshot()
        BackupManager.encodeBackup(snapshot)
    }

    fun parseBackupBytes(bytes: ByteArray): Result<BudgetBackupFile> {
        return BackupManager.decodeBackup(bytes)
    }

    fun restoreBackup(backup: BudgetBackupFile) {
        viewModelScope.launch(Dispatchers.IO) {
            val restored = repository.restoreSnapshot(BackupManager.toSnapshot(backup))
            val parts = buildList<UiText> {
                if (restored.budgetItems > 0) add(pluralUiText(restored.budgetItems, R.string.count_bill_or_income_one, R.string.count_bill_or_income_other))
                if (restored.bankAccounts > 0) add(pluralUiText(restored.bankAccounts, R.string.count_account_one, R.string.count_account_other))
                if (restored.savingsGoals > 0) add(pluralUiText(restored.savingsGoals, R.string.count_goal_one, R.string.count_goal_other))
                if (restored.debts > 0) add(pluralUiText(restored.debts, R.string.count_card_or_loan_one, R.string.count_card_or_loan_other))
                if (restored.debtPromos > 0) add(pluralUiText(restored.debtPromos, R.string.count_promo_one, R.string.count_promo_other))
            }
            snackbarMessage.value = if (parts.isEmpty()) {
                UiText.StringResource(R.string.msg_restored_empty)
            } else {
                UiText.StringResource(R.string.msg_restored_parts, listOf(UiText.Joined(parts, ", ")))
            }
        }
    }

    private data class FinancialSnapshot(
        val selectedMonth: YearMonth,
        val bankAccounts: List<BankAccountEntity>,
        val accountTransactionCounts: Map<Long, Int>,
        val savingsGoals: List<SavingsGoalEntity>,
        val goalContributions: List<GoalContributionEntity>,
        val allItems: List<BudgetItemEntity>,
        val allOccurrences: List<OccurrenceRecordEntity>,
        val debts: List<DebtEntity>,
        val debtPromos: List<DebtPromoEntity>,
        val debtBreakdowns: Map<Long, DebtBalanceBreakdown>,
        val debtTransactionCounts: Map<Long, Int>,
        val totalTransactionCount: Int,
        val monthOccurrences: List<ScheduledOccurrence>,
        val monthSkippedOccurrences: List<ScheduledOccurrence>,
        val pastDueOccurrences: List<ScheduledOccurrence>,
        val totalPastDueCents: Long,
        val paycheckPlan: MonthlyPaycheckPlan,
        val totalCheckingCents: Long,
        val totalSavingsCents: Long,
        val totalInvestmentsCents: Long,
        val totalAssetsCents: Long,
        val netWorthCents: Long,
        val totalGoalTargetCents: Long,
        val totalGoalSavedCents: Long,
        val totalIncomeCents: Long,
        val totalExpenseCents: Long,
        val netCashflowCents: Long,
        val receivedIncomeCents: Long,
        val paidExpenseCents: Long,
        val totalDebtBalanceCents: Long,
        val totalMonthlyInterestCents: Long
    )

    private data class BudgetDebtData(
        val items: List<BudgetItemEntity>,
        val occurrences: List<OccurrenceRecordEntity>,
        val debts: List<DebtEntity>,
        val promos: List<DebtPromoEntity>,
        val debtTransactionCounts: Map<Long, Int>
    )

    private data class AccountGoalData(
        val accounts: List<BankAccountEntity>,
        val accountTransactionCounts: Map<Long, Int>,
        val goals: List<SavingsGoalEntity>,
        val goalContributions: List<GoalContributionEntity>
    )

    private data class UiControlData(
        val selectedDate: LocalDate?,
        val simpleFinState: SimpleFinConnectionState,
        val isSimpleFinSyncing: Boolean,
        val pendingImportDraft: ImportReviewDraft?
    )

    private data class ExtraUiData(
        val prefillBudgetItemDraft: ImportBudgetItemDraft?,
        val appSettings: AppSettingsState,
        val snackbarMessage: UiText?
    )

    private data class EphemeralUiData(
        val selectedDate: LocalDate?,
        val simpleFinState: SimpleFinConnectionState,
        val isSimpleFinSyncing: Boolean,
        val pendingImportDraft: ImportReviewDraft?,
        val prefillBudgetItemDraft: ImportBudgetItemDraft?,
        val appSettings: AppSettingsState,
        val snackbarMessage: UiText?
    )

    class Factory(
        private val repository: BudgetRepository,
        private val simpleFinStore: SimpleFinCredentialStore? = null,
        private val preferencesStore: AppPreferencesStore? = null
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return BudgetViewModel(repository, simpleFinStore, preferencesStore) as T
        }
    }
}
