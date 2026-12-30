package com.danielsapps.budget1337.data.repository

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.room.withTransaction
import com.danielsapps.budget1337.R
import com.danielsapps.budget1337.data.local.AccountTransactionEntity
import com.danielsapps.budget1337.data.local.BankAccountEntity
import com.danielsapps.budget1337.data.local.BudgetDatabase
import com.danielsapps.budget1337.data.local.BudgetItemEntity
import com.danielsapps.budget1337.data.local.DebtEntity
import com.danielsapps.budget1337.data.local.DebtPromoEntity
import com.danielsapps.budget1337.data.local.DebtTransactionEntity
import com.danielsapps.budget1337.data.local.GoalContributionEntity
import com.danielsapps.budget1337.data.local.OccurrenceRecordEntity
import com.danielsapps.budget1337.data.local.PaycheckDebtPaymentEntity
import com.danielsapps.budget1337.data.local.SavingsGoalEntity
import com.danielsapps.budget1337.data.model.AccountTransactionType
import com.danielsapps.budget1337.data.model.BankAccountType
import com.danielsapps.budget1337.data.model.DebtAccountType
import com.danielsapps.budget1337.data.model.DebtTransactionType
import com.danielsapps.budget1337.data.model.ItemKind
import com.danielsapps.budget1337.data.model.MonthlyScheduleMode
import com.danielsapps.budget1337.data.model.RecurrenceFrequency
import com.danielsapps.budget1337.domain.DebtInterestEngine
import com.danielsapps.budget1337.domain.DebtPriorityManager
import com.danielsapps.budget1337.domain.RecurrenceCalculator
import com.danielsapps.budget1337.export.ImportCommitSummary
import com.danielsapps.budget1337.export.ImportReviewDraft
import com.danielsapps.budget1337.export.MergeTargetKind
import com.danielsapps.budget1337.sync.SimpleFinAccount
import com.danielsapps.budget1337.sync.SimpleFinAccountSet
import com.danielsapps.budget1337.sync.SimpleFinSyncSummary
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.util.Locale
import kotlin.math.max

enum class AccountItemFilterMode(
    val sqlKey: String,
    val label: String,
    @param:StringRes val labelRes: Int
) {
    ALL("ALL", "All", R.string.filter_all),
    UNMATCHED("UNMATCHED", "Unmatched", R.string.filter_unmatched),
    MATCHED("MATCHED", "Matched", R.string.filter_matched),
    INCOME("INCOME", "Deposits (+)", R.string.filter_deposits),
    EXPENSE("EXPENSE", "Charges (-)", R.string.filter_charges),
    PENDING("PENDING", "Pending", R.string.filter_pending);

    @Composable
    fun localizedName(): String = stringResource(labelRes)
}

data class AutomationSummary(
    val interestChargesApplied: Int,
    val linkedPaymentsApplied: Int
)

data class BackupSnapshot(
    val bankAccounts: List<BankAccountEntity> = emptyList(),
    val accountTransactions: List<AccountTransactionEntity> = emptyList(),
    val savingsGoals: List<SavingsGoalEntity> = emptyList(),
    val goalContributions: List<GoalContributionEntity> = emptyList(),
    val debts: List<DebtEntity> = emptyList(),
    val debtPromos: List<DebtPromoEntity> = emptyList(),
    val budgetItems: List<BudgetItemEntity> = emptyList(),
    val occurrences: List<OccurrenceRecordEntity> = emptyList(),
    val debtTransactions: List<DebtTransactionEntity> = emptyList(),
    val paycheckDebtPayments: List<PaycheckDebtPaymentEntity> = emptyList()
)

class BudgetRepository(
    private val database: BudgetDatabase
) {
    private val accountGoalDao get() = database.accountGoalDao()
    private val debtDao get() = database.debtDao()
    private val scheduleDao get() = database.scheduleDao()
    private val txDao get() = database.transactionHistoryDao()

    private val ledger = OccurrenceLedgerEngine(database)
    private val simpleFinSyncLazy = lazy { SimpleFinSyncEngine(database, ledger) }
    private val simpleFinSync by simpleFinSyncLazy
    private val reclassifierLazy = lazy { AccountReclassificationEngine(database) }
    private val reclassifier by reclassifierLazy
    private val importAndBackup by lazy { ImportAndBackupEngine(database, ledger, simpleFinSyncLazy, reclassifierLazy) }
    private val accountMerger by lazy { AccountMergeEngine(database, ledger, simpleFinSyncLazy, reclassifierLazy) }

    // --- Hot Reactive Streams ---

    fun observeAllBankAccounts(): Flow<List<BankAccountEntity>> = accountGoalDao.observeAllBankAccounts()

    fun observeAccountTransactionCounts(): Flow<Map<Long, Int>> =
        txDao.observeAccountTransactionCounts().map { rows -> rows.associate { it.id to it.count } }

    fun observeDebtTransactionCounts(): Flow<Map<Long, Int>> =
        txDao.observeDebtTransactionCounts().map { rows -> rows.associate { it.id to it.count } }

    fun observeAllSavingsGoals(): Flow<List<SavingsGoalEntity>> = accountGoalDao.observeAllSavingsGoals()

    fun observeAllGoalContributions(): Flow<List<GoalContributionEntity>> = accountGoalDao.observeAllGoalContributions()

    fun observeAllBudgetItems(): Flow<List<BudgetItemEntity>> = scheduleDao.observeAllBudgetItems()

    fun observeAllOccurrences(): Flow<List<OccurrenceRecordEntity>> =
        scheduleDao.observeRecentOccurrences(LocalDate.now().minusYears(3).toEpochDay())

    fun observeAllDebts(): Flow<List<DebtEntity>> = debtDao.observeAllDebts()

    fun observeAllDebtPromos(): Flow<List<DebtPromoEntity>> = debtDao.observeAllDebtPromos()

    fun observeAllPaycheckDebtPayments(): Flow<List<PaycheckDebtPaymentEntity>> =
        debtDao.observeAllPaycheckDebtPayments()

    // --- Scalable Paginated Transaction Queries ---

    suspend fun getAccountTransactionsPage(
        accountId: Long,
        searchQuery: String = "",
        filterMode: AccountItemFilterMode = AccountItemFilterMode.ALL,
        limit: Int = 100,
        offset: Int = 0
    ): List<AccountTransactionEntity> = txDao.getAccountTransactionsPage(
        accountId = accountId,
        searchQueryLower = searchQuery.trim().lowercase(Locale.US),
        filterMode = filterMode.sqlKey,
        limit = limit,
        offset = offset
    )

    suspend fun getDebtTransactionsPage(
        debtId: Long,
        searchQuery: String = "",
        filterMode: AccountItemFilterMode = AccountItemFilterMode.ALL,
        limit: Int = 100,
        offset: Int = 0
    ): List<DebtTransactionEntity> = txDao.getDebtTransactionsPage(
        debtId = debtId,
        searchQueryLower = searchQuery.trim().lowercase(Locale.US),
        filterMode = filterMode.sqlKey,
        limit = limit,
        offset = offset
    )

    suspend fun getRecentDebtTransactions(debtId: Long, limit: Int = 100): List<DebtTransactionEntity> =
        txDao.getRecentDebtTransactionsForDebt(debtId, limit)

    suspend fun pruneOldUnmatchedSyncedTransactions(
        olderThanDays: Int,
        today: LocalDate = LocalDate.now()
    ): Int {
        val cutoff = today.minusDays(olderThanDays.coerceAtLeast(30).toLong()).toEpochDay()
        return database.withTransaction {
            txDao.pruneOldUnmatchedAccountTransactions(cutoff) +
                txDao.pruneOldUnmatchedDebtTransactions(cutoff)
        }
    }

    private fun normalizeSimpleFinId(id: String?): String? = id?.trim()?.takeIf { it.isNotEmpty() }

    // --- Bank Account CRUD & Balance Updates ---

    suspend fun saveBankAccount(account: BankAccountEntity): Long {
        return database.withTransaction {
            val normalized = account.copy(
                isDefaultForBills = account.type.canBeBillDefault && account.isDefaultForBills,
                simpleFinAccountId = normalizeSimpleFinId(account.simpleFinAccountId)
            )
            if (normalized.isDefaultForBills) {
                accountGoalDao.clearOtherDefaultForBills(normalized.id)
            }
            if (normalized.id == 0L) {
                val id = accountGoalDao.insertBankAccount(normalized)
                if (normalized.balanceCents != 0L && !normalized.isSimpleFinSynced) {
                    txDao.insertAccountTransaction(
                        AccountTransactionEntity(
                            accountId = id,
                            type = AccountTransactionType.MANUAL_ADJUSTMENT,
                            amountCents = normalized.balanceCents,
                            balanceAfterCents = normalized.balanceCents,
                            dateEpochDay = LocalDate.now().toEpochDay(),
                            note = "Opening balance"
                        )
                    )
                }
                id
            } else {
                val existing = accountGoalDao.getBankAccountById(normalized.id)
                accountGoalDao.updateBankAccount(normalized)
                if (existing != null && existing.balanceCents != normalized.balanceCents && !existing.isSimpleFinSynced && !normalized.isSimpleFinSynced) {
                    val delta = normalized.balanceCents - existing.balanceCents
                    txDao.insertAccountTransaction(
                        AccountTransactionEntity(
                            accountId = normalized.id,
                            type = AccountTransactionType.MANUAL_ADJUSTMENT,
                            amountCents = delta,
                            balanceAfterCents = normalized.balanceCents,
                            dateEpochDay = LocalDate.now().toEpochDay(),
                            note = "Balance update"
                        )
                    )
                }
                normalized.id
            }
        }
    }

    suspend fun deleteBankAccount(account: BankAccountEntity) {
        accountGoalDao.deleteBankAccount(account)
    }

    suspend fun setBankAccountBalance(
        accountId: Long,
        newBalanceCents: Long,
        note: String = "Manual balance update",
        date: LocalDate = LocalDate.now()
    ) {
        database.withTransaction {
            val account = accountGoalDao.getBankAccountById(accountId) ?: return@withTransaction
            if (account.isSimpleFinSynced) return@withTransaction
            val delta = newBalanceCents - account.balanceCents
            if (delta == 0L) return@withTransaction
            accountGoalDao.updateBankAccount(account.copy(balanceCents = newBalanceCents))
            txDao.insertAccountTransaction(
                AccountTransactionEntity(
                    accountId = accountId,
                    type = AccountTransactionType.MANUAL_ADJUSTMENT,
                    amountCents = delta,
                    balanceAfterCents = newBalanceCents,
                    dateEpochDay = date.toEpochDay(),
                    note = note.ifBlank { "Manual balance update" }
                )
            )
        }
    }

    suspend fun adjustBankAccountBalance(
        accountId: Long,
        signedDeltaCents: Long,
        type: AccountTransactionType = AccountTransactionType.MANUAL_ADJUSTMENT,
        note: String = "",
        date: LocalDate = LocalDate.now()
    ) {
        if (signedDeltaCents == 0L) return
        database.withTransaction {
            val account = accountGoalDao.getBankAccountById(accountId) ?: return@withTransaction
            val newBalance = if (account.isSimpleFinSynced) {
                account.balanceCents
            } else {
                account.balanceCents + signedDeltaCents
            }
            if (!account.isSimpleFinSynced) {
                accountGoalDao.updateBankAccount(account.copy(balanceCents = newBalance))
            }
            txDao.insertAccountTransaction(
                AccountTransactionEntity(
                    accountId = accountId,
                    type = type,
                    amountCents = signedDeltaCents,
                    balanceAfterCents = newBalance,
                    dateEpochDay = date.toEpochDay(),
                    note = note.ifBlank { type.displayName }
                )
            )
        }
    }

    suspend fun transferBetweenAccounts(
        fromAccountId: Long,
        toAccountId: Long,
        amountCents: Long,
        note: String = "",
        date: LocalDate = LocalDate.now()
    ) {
        if (fromAccountId == toAccountId || amountCents <= 0L) return
        database.withTransaction {
            val from = accountGoalDao.getBankAccountById(fromAccountId) ?: return@withTransaction
            val to = accountGoalDao.getBankAccountById(toAccountId) ?: return@withTransaction
            val newFromBal = if (from.isSimpleFinSynced) from.balanceCents else from.balanceCents - amountCents
            val newToBal = if (to.isSimpleFinSynced) to.balanceCents else to.balanceCents + amountCents
            if (!from.isSimpleFinSynced) {
                accountGoalDao.updateBankAccount(from.copy(balanceCents = newFromBal))
            }
            if (!to.isSimpleFinSynced) {
                accountGoalDao.updateBankAccount(to.copy(balanceCents = newToBal))
            }
            txDao.insertAccountTransaction(
                AccountTransactionEntity(
                    accountId = from.id,
                    type = AccountTransactionType.ACCOUNT_TRANSFER,
                    amountCents = -amountCents,
                    balanceAfterCents = newFromBal,
                    dateEpochDay = date.toEpochDay(),
                    note = note.ifBlank { "Transfer to ${to.name}" }
                )
            )
            txDao.insertAccountTransaction(
                AccountTransactionEntity(
                    accountId = to.id,
                    type = AccountTransactionType.ACCOUNT_TRANSFER,
                    amountCents = amountCents,
                    balanceAfterCents = newToBal,
                    dateEpochDay = date.toEpochDay(),
                    note = note.ifBlank { "Transfer from ${from.name}" }
                )
            )
        }
    }

    // --- Lossless Account <-> Debt Reclassification (Cold Lazy Engine) ---

    suspend fun convertBankAccountToDebt(
        accountId: Long,
        debtType: DebtAccountType,
        aprBasisPoints: Int = 0,
        minimumPaymentCents: Long = 0L,
        dueDayOfMonth: Int = 1,
        autoIncrementMonthlyInterest: Boolean = false,
        interestDayOfMonth: Int = 1,
        nameOverride: String? = null,
        balanceCentsOverride: Long? = null,
        notesOverride: String? = null
    ): Long = reclassifier.convertBankAccountToDebt(
        accountId = accountId,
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

    suspend fun convertDebtToBankAccount(
        debtId: Long,
        accountType: BankAccountType,
        isDefaultForBills: Boolean = false,
        nameOverride: String? = null,
        balanceCentsOverride: Long? = null,
        notesOverride: String? = null
    ): Long = reclassifier.convertDebtToBankAccount(
        debtId = debtId,
        accountType = accountType,
        isDefaultForBills = isDefaultForBills,
        nameOverride = nameOverride,
        balanceCentsOverride = balanceCentsOverride,
        notesOverride = notesOverride
    )

    // --- Undo / Reverse Manual Transactions & Contributions ---

    suspend fun undoAccountTransaction(txId: Long): Boolean =
        database.withTransaction { ledger.undoAccountTransaction(txId) }

    suspend fun undoDebtTransaction(txId: Long): Boolean =
        database.withTransaction { ledger.undoDebtTransaction(txId) }

    suspend fun undoGoalContribution(contribId: Long): Boolean {
        return database.withTransaction {
            val contrib = accountGoalDao.getGoalContributionById(contribId) ?: return@withTransaction false
            ledger.reverseGoalTransfer(contrib)
            true
        }
    }

    // --- Savings Goal CRUD & Contributions ---

    suspend fun saveSavingsGoal(goal: SavingsGoalEntity): Long {
        val normalized = goal.copy(
            savedAmountCents = goal.savedAmountCents.coerceAtLeast(0L),
            isCompleted = goal.isCompleted || (goal.targetAmountCents > 0L && goal.savedAmountCents >= goal.targetAmountCents)
        )
        return if (normalized.id == 0L) {
            accountGoalDao.insertSavingsGoal(normalized)
        } else {
            accountGoalDao.updateSavingsGoal(normalized)
            normalized.id
        }
    }

    suspend fun deleteSavingsGoal(goal: SavingsGoalEntity) {
        accountGoalDao.deleteSavingsGoal(goal)
    }

    suspend fun recordGoalContribution(
        goalId: Long,
        signedAmountCents: Long,
        sourceAccountId: Long? = null,
        syncLinkedAccount: Boolean = true,
        date: LocalDate = LocalDate.now(),
        note: String = ""
    ) {
        if (signedAmountCents == 0L) return
        database.withTransaction {
            val goal = accountGoalDao.getSavingsGoalById(goalId) ?: return@withTransaction
            ledger.applyGoalTransfer(
                goal = goal,
                signedAmountCents = signedAmountCents,
                sourceAccountId = sourceAccountId,
                syncLinkedAccount = syncLinkedAccount,
                date = date,
                sourceNote = note.ifBlank { "Goal transfer: ${goal.name}" },
                destNote = note.ifBlank { "Goal savings: ${goal.name}" },
                contributionNote = note.ifBlank { if (signedAmountCents > 0) "Goal deposit" else "Goal withdrawal" }
            )
        }
    }

    suspend fun togglePaycheckGoalContribution(
        goalId: Long,
        paycheckKey: String,
        amountCents: Long,
        paycheckDate: LocalDate,
        sourceAccountId: Long?
    ): Boolean {
        var isNowSaved = false
        database.withTransaction {
            val goal = accountGoalDao.getSavingsGoalById(goalId) ?: return@withTransaction
            val existing = accountGoalDao.getGoalContributionForPaycheck(goalId, paycheckKey)

            if (existing != null) {
                ledger.reverseGoalTransfer(existing)
                isNowSaved = false
            } else if (amountCents > 0L) {
                ledger.applyGoalTransfer(
                    goal = goal,
                    signedAmountCents = amountCents,
                    sourceAccountId = sourceAccountId,
                    syncLinkedAccount = true,
                    date = paycheckDate,
                    paycheckKey = paycheckKey,
                    sourceNote = "Paycheck goal save: ${goal.name}",
                    destNote = "Paycheck goal save: ${goal.name}",
                    contributionNote = "Saved from paycheck ($paycheckDate)"
                )
                isNowSaved = true
            }
        }
        return isNowSaved
    }

    // --- Budget Item CRUD ---

    suspend fun saveBudgetItem(item: BudgetItemEntity): Long {
        return if (item.id == 0L) {
            scheduleDao.insertBudgetItem(item)
        } else {
            scheduleDao.updateBudgetItem(item)
            item.id
        }
    }

    suspend fun deleteBudgetItem(item: BudgetItemEntity) {
        scheduleDao.deleteBudgetItem(item)
    }

    // --- Debt CRUD & Priority Ranking ---

    suspend fun saveDebt(debt: DebtEntity): Long {
        return database.withTransaction {
            val normalizedSfinId = normalizeSimpleFinId(debt.simpleFinAccountId)
            val sanitized = debt.copy(
                simpleFinAccountId = normalizedSfinId,
                autoIncrementMonthlyInterest = if (normalizedSfinId != null) false else debt.autoIncrementMonthlyInterest
            )
            val baseDebt = if (sanitized.debtType == DebtAccountType.CREDIT_CARD) {
                sanitized.copy(originalBalanceCents = 0L)
            } else {
                sanitized
            }
            val rankChanged: Boolean
            val savedId = if (baseDebt.id == 0L) {
                val withAutoInterest = if (baseDebt.autoIncrementMonthlyInterest && baseDebt.lastInterestAppliedYearMonth == null) {
                    val today = LocalDate.now()
                    val dueDay = baseDebt.interestDayOfMonth.coerceIn(1, 28)
                    val lastYm = if (today.dayOfMonth >= dueDay) YearMonth.from(today).toString() else null
                    baseDebt.copy(lastInterestAppliedYearMonth = lastYm)
                } else {
                    baseDebt
                }
                val resolvedRank = if (withAutoInterest.priorityRank > 0) {
                    DebtPriorityManager.nextPriorityRank(debtDao.getAllDebtsOnce())
                } else {
                    0
                }
                rankChanged = resolvedRank > 0
                debtDao.insertDebt(withAutoInterest.copy(priorityRank = resolvedRank))
            } else {
                val existing = debtDao.getDebtById(baseDebt.id)
                val existingRank = existing?.priorityRank ?: 0
                val resolvedRank = when {
                    baseDebt.priorityRank > 0 && existingRank <= 0 ->
                        DebtPriorityManager.nextPriorityRank(debtDao.getAllDebtsOnce())
                    baseDebt.priorityRank > 0 -> existingRank
                    else -> 0
                }
                rankChanged = resolvedRank != existingRank
                debtDao.updateDebt(baseDebt.copy(priorityRank = resolvedRank))
                baseDebt.id
            }
            if (rankChanged) {
                DebtPriorityManager.normalizeRankUpdates(debtDao.getAllDebtsOnce())
                    .forEach { debtDao.updateDebt(it) }
            }
            if (baseDebt.currentBalanceCents <= 0L) {
                ledger.cleanupZeroBalancePromosForDebt(savedId)
            }
            savedId
        }
    }

    suspend fun deleteDebt(debt: DebtEntity) {
        database.withTransaction {
            debtDao.deleteDebt(debt)
            if (debt.priorityRank > 0) {
                DebtPriorityManager.normalizeRankUpdates(debtDao.getAllDebtsOnce())
                    .forEach { debtDao.updateDebt(it) }
            }
        }
    }

    /**
     * Toggles priority elimination status for [debtId].
     * Returns the new rank (`> 0` if prioritized, `0` if cleared), or `null` if debt not found.
     */
    suspend fun toggleDebtPriority(debtId: Long): Int? {
        var newRank: Int? = null
        database.withTransaction {
            val all = debtDao.getAllDebtsOnce()
            val updates = DebtPriorityManager.togglePriorityUpdates(all, debtId)
            updates.forEach { debtDao.updateDebt(it) }
            newRank = updates.find { it.id == debtId }?.priorityRank
                ?: all.find { it.id == debtId }?.priorityRank
        }
        return newRank
    }

    /**
     * Moves a prioritized debt up ([moveUp] = true) or down ([moveUp] = false) in the priority queue.
     * Returns the new rank if moved, or `null` if no change occurred.
     */
    suspend fun moveDebtPriority(debtId: Long, moveUp: Boolean): Int? {
        var newRank: Int? = null
        database.withTransaction {
            val all = debtDao.getAllDebtsOnce()
            val updates = DebtPriorityManager.movePriorityUpdates(all, debtId, moveUp)
            updates.forEach { debtDao.updateDebt(it) }
            newRank = updates.find { it.id == debtId }?.priorityRank
        }
        return newRank
    }

    suspend fun togglePaycheckPriorityDebtPayment(
        debtId: Long,
        paycheckKey: String,
        amountCents: Long,
        paycheckDate: LocalDate,
        sourceAccountId: Long?
    ): Boolean {
        var isNowPaid = false
        database.withTransaction {
            val debt = debtDao.getDebtById(debtId) ?: return@withTransaction
            val existing = debtDao.getPaycheckDebtPayment(debtId, paycheckKey)
            if (existing != null) {
                ledger.reversePaycheckPriorityDebtPayment(existing)
                isNowPaid = false
            } else if (amountCents > 0L) {
                ledger.applyPaycheckPriorityDebtPayment(
                    debt = debt,
                    paycheckKey = paycheckKey,
                    amountCents = amountCents,
                    date = paycheckDate,
                    sourceAccountId = sourceAccountId,
                    note = "Priority payoff: ${debt.name} ($paycheckDate)"
                )
                isNowPaid = true
            }
        }
        return isNowPaid
    }

    // --- Special Financing (0% APR Promotional Sub-Debts) ---

    suspend fun saveDebtPromo(
        promo: DebtPromoEntity,
        addToParentBalance: Boolean = false,
        autoBudgetMonthly: Boolean = false,
        today: LocalDate = LocalDate.now()
    ): Long {
        return database.withTransaction {
            val parentDebt = debtDao.getDebtById(promo.debtId) ?: error("Parent debt not found")
            val isNew = promo.id == 0L
            // Sub-debt promos with $0 balance (or on a $0 parent when not adding to parent balance)
            // are removed rather than stored; only the parent debt remains.
            if (promo.currentBalanceCents <= 0L || (!addToParentBalance && parentDebt.currentBalanceCents <= 0L)) {
                if (!isNew) {
                    ledger.removePromoAndLinkedSchedule(promo)
                }
                return@withTransaction 0L
            }
            var effectiveParentDebt = parentDebt
            val savedId = if (isNew) {
                val id = debtDao.insertDebtPromo(promo)
                if (addToParentBalance && !parentDebt.isSimpleFinSynced) {
                    val newParentBal = parentDebt.currentBalanceCents + promo.currentBalanceCents
                    val newParentOrig = if (parentDebt.debtType == DebtAccountType.CREDIT_CARD) {
                        0L
                    } else {
                        max(parentDebt.originalBalanceCents, newParentBal)
                    }
                    effectiveParentDebt = parentDebt.copy(
                        currentBalanceCents = newParentBal,
                        originalBalanceCents = newParentOrig
                    )
                    debtDao.updateDebt(effectiveParentDebt)
                    txDao.insertDebtTransaction(
                        DebtTransactionEntity(
                            debtId = parentDebt.id,
                            type = DebtTransactionType.MANUAL_ADJUSTMENT,
                            amountCents = promo.currentBalanceCents,
                            balanceAfterCents = newParentBal,
                            dateEpochDay = promo.startDateEpochDay,
                            note = "0% Promo added: ${promo.name}",
                            linkedPromoId = id
                        )
                    )
                }
                id
            } else {
                debtDao.updateDebtPromo(promo)
                promo.id
            }

            if (autoBudgetMonthly) {
                val savedPromo = promo.copy(id = savedId)
                val summary = DebtInterestEngine.computePromoSummary(
                    promo = savedPromo,
                    parentDebt = effectiveParentDebt,
                    today = today
                )
                val requiredMonthly = summary.requiredMonthlyPaymentCents
                if (requiredMonthly > 0L) {
                    val existingLinked = scheduleDao.getBudgetItemsForPromo(savedId)
                    if (existingLinked.isNotEmpty()) {
                        val first = existingLinked.first()
                        scheduleDao.updateBudgetItem(
                            first.copy(
                                amountCents = requiredMonthly,
                                endDateEpochDay = savedPromo.promoEndDateEpochDay,
                                isActive = true
                            )
                        )
                    } else {
                        val allAccounts = accountGoalDao.getAllBankAccountsOnce()
                        val defaultCheckingId = allAccounts.firstOrNull { it.isDefaultForBills }?.id
                            ?: allAccounts.firstOrNull { it.type.isSpendableCash }?.id
                        val dueDay = parentDebt.dueDayOfMonth.coerceIn(1, 31)
                        val firstDue = RecurrenceCalculator.nextDueDateForDayOfMonth(dueDay, today)
                        scheduleDao.insertBudgetItem(
                            BudgetItemEntity(
                                title = "${parentDebt.name} — ${savedPromo.name}",
                                amountCents = requiredMonthly,
                                kind = ItemKind.DEBT_PAYMENT,
                                category = "0% Financing",
                                notes = "${savedPromo.financingMonths} mo special financing payoff",
                                isActive = true,
                                frequency = RecurrenceFrequency.MONTHLY,
                                interval = 1,
                                scheduleMode = MonthlyScheduleMode.DAY_OF_MONTH,
                                dayOfMonth = dueDay,
                                startDateEpochDay = firstDue.toEpochDay(),
                                endDateEpochDay = savedPromo.promoEndDateEpochDay,
                                linkedDebtId = parentDebt.id,
                                linkedPromoId = savedId,
                                autoApplyToDebtOnDue = false,
                                paycheckSplitCount = 0,
                                linkedAccountId = defaultCheckingId
                            )
                        )
                    }
                }
            }
            savedId
        }
    }

    suspend fun deleteDebtPromo(promo: DebtPromoEntity) {
        database.withTransaction {
            ledger.removePromoAndLinkedSchedule(promo)
        }
    }

    suspend fun recordPromoPayment(
        promoId: Long,
        paymentCents: Long,
        date: LocalDate = LocalDate.now(),
        note: String = ""
    ) {
        if (paymentCents <= 0L) return
        database.withTransaction {
            val promo = debtDao.getDebtPromoById(promoId) ?: return@withTransaction
            val debt = debtDao.getDebtById(promo.debtId) ?: return@withTransaction

            val appliedPromo = minOf(paymentCents, promo.currentBalanceCents)
            val newPromoBalance = max(0L, promo.currentBalanceCents - appliedPromo)
            val newDebtBalance = if (!debt.isSimpleFinSynced) {
                val appliedDebt = minOf(paymentCents, debt.currentBalanceCents)
                val nextBal = max(0L, debt.currentBalanceCents - appliedDebt)
                debtDao.updateDebt(debt.copy(currentBalanceCents = nextBal))
                txDao.insertDebtTransaction(
                    DebtTransactionEntity(
                        debtId = debt.id,
                        type = DebtTransactionType.PAYMENT,
                        amountCents = -appliedDebt,
                        balanceAfterCents = nextBal,
                        dateEpochDay = date.toEpochDay(),
                        note = note.ifBlank { "0% Promo payment: ${promo.name}" },
                        linkedPromoId = if (newPromoBalance > 0L && nextBal > 0L) promo.id else null
                    )
                )
                nextBal
            } else {
                debt.currentBalanceCents
            }

            if (newPromoBalance <= 0L || newDebtBalance <= 0L) {
                debtDao.updateDebtPromo(promo.copy(currentBalanceCents = newPromoBalance))
                ledger.cleanupZeroBalancePromosForDebt(debt.id)
            } else {
                debtDao.updateDebtPromo(promo.copy(currentBalanceCents = newPromoBalance))
            }
        }
    }

    suspend fun recordDebtTransaction(
        debtId: Long,
        type: DebtTransactionType,
        signedAmountCents: Long,
        date: LocalDate = LocalDate.now(),
        note: String = ""
    ) {
        database.withTransaction {
            val debt = debtDao.getDebtById(debtId) ?: return@withTransaction
            val newBalance = if (debt.isSimpleFinSynced) {
                debt.currentBalanceCents
            } else {
                max(0L, debt.currentBalanceCents + signedAmountCents)
            }
            if (!debt.isSimpleFinSynced) {
                val newOriginal = if (debt.debtType == DebtAccountType.CREDIT_CARD) {
                    0L
                } else {
                    max(debt.originalBalanceCents, newBalance)
                }
                debtDao.updateDebt(debt.copy(currentBalanceCents = newBalance, originalBalanceCents = newOriginal))
            }
            txDao.insertDebtTransaction(
                DebtTransactionEntity(
                    debtId = debtId,
                    type = type,
                    amountCents = signedAmountCents,
                    balanceAfterCents = newBalance,
                    dateEpochDay = date.toEpochDay(),
                    note = note
                )
            )
            if (newBalance <= 0L) {
                ledger.cleanupZeroBalancePromosForDebt(debtId)
            }
        }
    }

    suspend fun applyMonthlyInterestNow(debtId: Long, today: LocalDate = LocalDate.now()): Long {
        var interestAdded = 0L
        database.withTransaction {
            val debt = debtDao.getDebtById(debtId) ?: return@withTransaction
            if (debt.isSimpleFinSynced) return@withTransaction
            val promos = debtDao.getDebtPromosForDebt(debtId)
            val interest = DebtInterestEngine.calculateDebtMonthlyInterestCents(
                debt = debt,
                promos = promos,
                today = today
            )
            if (interest <= 0L) return@withTransaction
            interestAdded = interest
            val newBalance = debt.currentBalanceCents + interest
            debtDao.updateDebt(
                debt.copy(
                    currentBalanceCents = newBalance,
                    lastInterestAppliedYearMonth = YearMonth.from(today).toString()
                )
            )
            txDao.insertDebtTransaction(
                DebtTransactionEntity(
                    debtId = debt.id,
                    type = DebtTransactionType.INTEREST_ACCRUAL,
                    amountCents = interest,
                    balanceAfterCents = newBalance,
                    dateEpochDay = today.toEpochDay(),
                    note = "Monthly APR interest (${YearMonth.from(today)} • ${debt.debtType.interestAccrualMethod.shortLabel})"
                )
            )
        }
        return interestAdded
    }

    // --- Occurrence Status, Skipping, Delaying & SimpleFIN Matching ---

    suspend fun setOccurrenceStatus(
        item: BudgetItemEntity,
        date: LocalDate,
        isCompleted: Boolean,
        actualAmountCents: Long = item.amountCents,
        overrideDate: LocalDate? = null,
        note: String? = null,
        minPaycheckDate: LocalDate? = null,
        clearMinPaycheckDate: Boolean = false
    ) {
        database.withTransaction {
            val existing = scheduleDao.getOccurrence(item.id, date.toEpochDay())
            if (existing != null) {
                ledger.reverseOccurrenceSideEffects(existing, item)
            }

            val effectiveDate = overrideDate ?: existing?.overrideDateEpochDay?.let(LocalDate::ofEpochDay) ?: date
            val applied = if (isCompleted) {
                ledger.applyOccurrenceCompletionSideEffects(
                    item = item,
                    amountAbsCents = actualAmountCents,
                    effectiveDate = effectiveDate,
                    debtNotePrefix = "Linked payment: ",
                    accountNote = item.title
                )
            } else {
                OccurrenceLedgerEngine.AppliedSideEffects(null, null)
            }

            val finalOverrideEpoch = when {
                overrideDate == null -> existing?.overrideDateEpochDay
                overrideDate == date -> null
                else -> overrideDate.toEpochDay()
            }
            val finalMinPaycheckEpoch = when {
                clearMinPaycheckDate -> null
                minPaycheckDate != null -> minPaycheckDate.toEpochDay()
                else -> existing?.minPaycheckDateEpochDay
            }
            val finalNote = note ?: existing?.note.orEmpty()

            val updatedRecord = OccurrenceRecordEntity(
                id = existing?.id ?: 0L,
                budgetItemId = item.id,
                scheduledDateEpochDay = date.toEpochDay(),
                actualAmountCents = actualAmountCents,
                isCompleted = isCompleted,
                completedAtEpochMillis = if (isCompleted) System.currentTimeMillis() else null,
                isSkipped = false,
                linkedDebtTransactionId = applied.debtTransactionId,
                linkedAccountTransactionId = applied.accountTransactionId,
                externalTransactionId = if (isCompleted) existing?.externalTransactionId else null,
                overrideDateEpochDay = finalOverrideEpoch,
                minPaycheckDateEpochDay = finalMinPaycheckEpoch,
                note = finalNote
            )

            if (existing == null) scheduleDao.insertOccurrence(updatedRecord) else scheduleDao.updateOccurrence(updatedRecord)
            if (isCompleted && item.linkedDebtId != null) {
                ledger.cleanupZeroBalancePromosForDebt(item.linkedDebtId)
            }
        }
    }

    suspend fun delayOccurrenceToPaycheck(
        item: BudgetItemEntity,
        scheduledDate: LocalDate,
        actualAmountCents: Long,
        targetEffectiveDate: LocalDate,
        targetMinPaycheckDate: LocalDate?
    ) {
        database.withTransaction {
            val existing = scheduleDao.getOccurrence(item.id, scheduledDate.toEpochDay())
            if (existing != null) {
                ledger.reverseOccurrenceSideEffects(existing, item)
            }
            val updated = OccurrenceRecordEntity(
                id = existing?.id ?: 0L,
                budgetItemId = item.id,
                scheduledDateEpochDay = scheduledDate.toEpochDay(),
                actualAmountCents = actualAmountCents,
                isCompleted = false,
                completedAtEpochMillis = null,
                isSkipped = false,
                linkedDebtTransactionId = null,
                linkedAccountTransactionId = null,
                externalTransactionId = null,
                overrideDateEpochDay = if (targetEffectiveDate == scheduledDate) null else targetEffectiveDate.toEpochDay(),
                minPaycheckDateEpochDay = targetMinPaycheckDate?.toEpochDay(),
                note = existing?.note.orEmpty()
            )
            if (existing == null) scheduleDao.insertOccurrence(updated) else scheduleDao.updateOccurrence(updated)
        }
    }

    suspend fun resetOccurrenceSchedule(
        item: BudgetItemEntity,
        scheduledDate: LocalDate
    ) {
        database.withTransaction {
            val existing = scheduleDao.getOccurrence(item.id, scheduledDate.toEpochDay()) ?: return@withTransaction
            scheduleDao.updateOccurrence(
                existing.copy(
                    overrideDateEpochDay = null,
                    minPaycheckDateEpochDay = null,
                    isSkipped = false
                )
            )
        }
    }

    suspend fun setOccurrenceSkipped(
        item: BudgetItemEntity,
        scheduledDate: LocalDate,
        isSkipped: Boolean
    ) {
        database.withTransaction {
            val existing = scheduleDao.getOccurrence(item.id, scheduledDate.toEpochDay())
            if (isSkipped) {
                if (existing != null) {
                    ledger.reverseOccurrenceSideEffects(existing, item)
                }
                val skippedRecord = OccurrenceRecordEntity(
                    id = existing?.id ?: 0L,
                    budgetItemId = item.id,
                    scheduledDateEpochDay = scheduledDate.toEpochDay(),
                    actualAmountCents = existing?.actualAmountCents ?: RecurrenceCalculator.scheduledAmountForDate(item, scheduledDate),
                    isCompleted = false,
                    completedAtEpochMillis = null,
                    isSkipped = true,
                    linkedDebtTransactionId = null,
                    linkedAccountTransactionId = null,
                    externalTransactionId = null,
                    overrideDateEpochDay = existing?.overrideDateEpochDay,
                    minPaycheckDateEpochDay = existing?.minPaycheckDateEpochDay,
                    note = existing?.note.orEmpty()
                )
                if (existing == null) scheduleDao.insertOccurrence(skippedRecord) else scheduleDao.updateOccurrence(skippedRecord)
            } else if (existing != null) {
                scheduleDao.updateOccurrence(existing.copy(isSkipped = false))
            }
        }
    }

    suspend fun matchTransactionToOccurrence(
        externalTransactionId: String,
        amountAbsCents: Long,
        transactionDate: LocalDate,
        item: BudgetItemEntity,
        scheduledDate: LocalDate
    ) {
        if (externalTransactionId.isBlank() || amountAbsCents <= 0L) return
        database.withTransaction {
            val priorMatch = scheduleDao.getOccurrenceByExternalId(externalTransactionId)
            if (priorMatch != null && (priorMatch.budgetItemId != item.id || priorMatch.scheduledDateEpochDay != scheduledDate.toEpochDay())) {
                ledger.unmatchOccurrence(priorMatch)
            }

            val existing = scheduleDao.getOccurrence(item.id, scheduledDate.toEpochDay())
            if (existing != null) {
                ledger.reverseOccurrenceSideEffects(existing, item)
            }

            val applied = ledger.applyOccurrenceCompletionSideEffects(
                item = item,
                amountAbsCents = amountAbsCents,
                effectiveDate = transactionDate,
                debtNotePrefix = "Matched SimpleFIN item: ",
                accountNote = "Matched SimpleFIN item: ${item.title}"
            )

            val updated = OccurrenceRecordEntity(
                id = existing?.id ?: 0L,
                budgetItemId = item.id,
                scheduledDateEpochDay = scheduledDate.toEpochDay(),
                actualAmountCents = amountAbsCents,
                isCompleted = true,
                completedAtEpochMillis = System.currentTimeMillis(),
                isSkipped = false,
                linkedDebtTransactionId = applied.debtTransactionId,
                linkedAccountTransactionId = applied.accountTransactionId,
                externalTransactionId = externalTransactionId,
                overrideDateEpochDay = existing?.overrideDateEpochDay,
                minPaycheckDateEpochDay = existing?.minPaycheckDateEpochDay,
                note = existing?.note.orEmpty()
            )
            if (existing == null) scheduleDao.insertOccurrence(updated) else scheduleDao.updateOccurrence(updated)
            if (item.linkedDebtId != null) {
                ledger.cleanupZeroBalancePromosForDebt(item.linkedDebtId)
            }
        }
    }

    suspend fun unmatchOccurrenceByExternalTransactionId(externalTransactionId: String): Boolean {
        return database.withTransaction {
            val occ = scheduleDao.getOccurrenceByExternalId(externalTransactionId) ?: return@withTransaction false
            ledger.unmatchOccurrence(occ)
            true
        }
    }

    // --- Automated Updates ---

    suspend fun runAutomatedUpdates(today: LocalDate = LocalDate.now()): AutomationSummary {
        var interestCount = 0
        var paymentCount = 0

        database.withTransaction {
            // 0. Remove any pre-existing $0-balance sub-debt promos (leaving only the parent debt).
            ledger.cleanupAllZeroBalancePromos()

            // 1. Auto-increment monthly APR interest (skip SimpleFIN-synced debts whose balance comes from SimpleFIN)
            val debts = debtDao.getAllDebtsOnce()
            val promosByDebtId = debtDao.getAllDebtPromosOnce().groupBy { it.debtId }
            for (debt in debts) {
                if (debt.isSimpleFinSynced) continue
                val pendingMonths = DebtInterestEngine.pendingAutoInterestMonths(debt, today)
                if (pendingMonths.isEmpty()) continue

                val promos = promosByDebtId[debt.id].orEmpty()
                var runningDebt = debt
                for (ym in pendingMonths) {
                    if (runningDebt.currentBalanceCents <= 0L) break
                    val interestDay = runningDebt.interestDayOfMonth.coerceIn(1, ym.lengthOfMonth())
                    val accrualDate = ym.atDay(interestDay)
                    val interest = DebtInterestEngine.calculateDebtMonthlyInterestCents(
                        debt = runningDebt,
                        promos = promos,
                        today = accrualDate
                    )
                    if (interest <= 0L) {
                        runningDebt = runningDebt.copy(lastInterestAppliedYearMonth = ym.toString())
                        continue
                    }
                    val newBalance = runningDebt.currentBalanceCents + interest
                    runningDebt = runningDebt.copy(
                        currentBalanceCents = newBalance,
                        lastInterestAppliedYearMonth = ym.toString()
                    )
                    txDao.insertDebtTransaction(
                        DebtTransactionEntity(
                            debtId = runningDebt.id,
                            type = DebtTransactionType.INTEREST_ACCRUAL,
                            amountCents = interest,
                            balanceAfterCents = newBalance,
                            dateEpochDay = accrualDate.toEpochDay(),
                            note = "Auto monthly APR interest ($ym • ${runningDebt.debtType.interestAccrualMethod.shortLabel})"
                        )
                    )
                    interestCount++
                }
                debtDao.updateDebt(runningDebt)
            }

            // 2. Auto-apply due recurring payments linked to debts (skip $0-balance debts & promos)
            val items = scheduleDao.getAllBudgetItemsOnce()
                .filter { it.isActive && it.autoApplyToDebtOnDue && it.linkedDebtId != null && it.kind.isExpense }
            if (items.isNotEmpty()) {
                val occByKey = mutableMapOf<Pair<Long, Long>, OccurrenceRecordEntity>()
                items.map { it.id }.chunked(500).forEach { idChunk ->
                    scheduleDao.getOccurrencesForBudgetItems(idChunk).forEach { occ ->
                        occByKey[occ.budgetItemId to occ.scheduledDateEpochDay] = occ
                    }
                }
                val liveDebtById = debtDao.getAllDebtsOnce().associateBy { it.id }.toMutableMap()
                val livePromoById = debtDao.getAllDebtPromosOnce().associateBy { it.id }.toMutableMap()

                for (item in items) {
                    val linkedDebtId = item.linkedDebtId ?: continue
                    val initialDebt = liveDebtById[linkedDebtId] ?: continue
                    if (initialDebt.currentBalanceCents <= 0L) continue
                    val linkedPromoId = item.linkedPromoId
                    if (linkedPromoId != null) {
                        val initialPromo = livePromoById[linkedPromoId]
                        if (initialPromo == null || initialPromo.currentBalanceCents <= 0L) continue
                    }
                    val startDate = RecurrenceCalculator.effectiveSeriesStartDate(item)
                    val scanEnd = today.plusDays(31)
                    if (startDate.isAfter(scanEnd)) continue
                    val dates = RecurrenceCalculator.generateDatesForItem(item, startDate, scanEnd)
                    for (date in dates) {
                        val liveDebt = liveDebtById[linkedDebtId] ?: break
                        if (liveDebt.currentBalanceCents <= 0L) break
                        if (linkedPromoId != null) {
                            val livePromo = livePromoById[linkedPromoId]
                            if (livePromo == null || livePromo.currentBalanceCents <= 0L) break
                        }

                        val epoch = date.toEpochDay()
                        val existing = occByKey[item.id to epoch]
                        if (existing != null && (existing.isCompleted || existing.isSkipped)) continue

                        val effectiveDate = existing?.overrideDateEpochDay?.let(LocalDate::ofEpochDay) ?: date
                        if (effectiveDate.isAfter(today)) continue

                        val amount = existing?.actualAmountCents ?: RecurrenceCalculator.scheduledAmountForDate(item, date)
                        val applied = ledger.applyOccurrenceCompletionSideEffects(
                            item = item,
                            amountAbsCents = amount,
                            effectiveDate = effectiveDate,
                            debtNotePrefix = "Auto linked payment: ",
                            accountNote = "Auto payment: ${item.title}"
                        )

                        val record = OccurrenceRecordEntity(
                            id = existing?.id ?: 0L,
                            budgetItemId = item.id,
                            scheduledDateEpochDay = epoch,
                            actualAmountCents = amount,
                            isCompleted = true,
                            completedAtEpochMillis = System.currentTimeMillis(),
                            isSkipped = false,
                            linkedDebtTransactionId = applied.debtTransactionId,
                            linkedAccountTransactionId = applied.accountTransactionId,
                            overrideDateEpochDay = existing?.overrideDateEpochDay,
                            minPaycheckDateEpochDay = existing?.minPaycheckDateEpochDay,
                            note = existing?.note.orEmpty()
                        )
                        if (existing == null) {
                            val newId = scheduleDao.insertOccurrence(record)
                            occByKey[item.id to epoch] = record.copy(id = newId)
                        } else {
                            scheduleDao.updateOccurrence(record)
                            occByKey[item.id to epoch] = record
                        }
                        paymentCount++

                        // Refresh cached parent debt and promo state after applying side effects
                        debtDao.getDebtById(linkedDebtId)?.let { liveDebtById[linkedDebtId] = it }
                        val removedPromos = ledger.cleanupZeroBalancePromosForDebt(linkedDebtId)
                        if (linkedPromoId != null) {
                            val refreshedPromo = debtDao.getDebtPromoById(linkedPromoId)
                            if (refreshedPromo == null) {
                                livePromoById.remove(linkedPromoId)
                                if (removedPromos > 0) break
                            } else {
                                livePromoById[linkedPromoId] = refreshedPromo
                            }
                        } else if (removedPromos > 0) {
                            livePromoById.values.removeAll { it.debtId == linkedDebtId && it.currentBalanceCents <= 0L }
                        }
                    }
                }
            }
        }

        return AutomationSummary(
            interestChargesApplied = interestCount,
            linkedPaymentsApplied = paymentCount
        )
    }

    // --- Cold-Path Delegations ---

    suspend fun applyImportDraft(
        draft: ImportReviewDraft,
        today: LocalDate = LocalDate.now(),
        zoneId: ZoneId = ZoneId.systemDefault()
    ): ImportCommitSummary = importAndBackup.applyImportDraft(draft, today, zoneId)

    suspend fun syncSimpleFinAccountSet(
        accountSet: SimpleFinAccountSet,
        matchPostedTransactions: Boolean,
        syncTimestampMillis: Long = System.currentTimeMillis(),
        today: LocalDate = LocalDate.now(),
        zoneId: ZoneId = ZoneId.systemDefault()
    ): SimpleFinSyncSummary = simpleFinSync.syncSimpleFinAccountSet(
        accountSet = accountSet,
        matchPostedTransactions = matchPostedTransactions,
        syncTimestampMillis = syncTimestampMillis,
        today = today,
        zoneId = zoneId
    )

    suspend fun mergeLocalWithExistingSimpleFin(
        localKind: MergeTargetKind,
        localId: Long,
        simpleFinKind: MergeTargetKind,
        simpleFinId: Long
    ): AccountMergeResult = accountMerger.mergeLocalWithExistingSimpleFin(
        localKind = localKind,
        localId = localId,
        simpleFinKind = simpleFinKind,
        simpleFinId = simpleFinId
    )

    suspend fun linkAndMergeLocalWithRemoteSimpleFin(
        localKind: MergeTargetKind,
        localId: Long,
        remoteAccount: SimpleFinAccount,
        orgName: String = "",
        syncTimestampMillis: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault()
    ): AccountMergeResult = accountMerger.linkAndMergeLocalWithRemoteSimpleFin(
        localKind = localKind,
        localId = localId,
        remoteAccount = remoteAccount,
        orgName = orgName,
        syncTimestampMillis = syncTimestampMillis,
        zoneId = zoneId
    )

    suspend fun exportMetadataSnapshot(): BackupSnapshot = importAndBackup.exportMetadataSnapshot()

    suspend fun exportSnapshot(): BackupSnapshot = importAndBackup.exportSnapshot()

    suspend fun restoreSnapshot(snapshot: BackupSnapshot): RestoreSummary = importAndBackup.restoreSnapshot(snapshot)
}
