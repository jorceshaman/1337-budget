package com.danielsapps.budget1337.data.repository

import com.danielsapps.budget1337.data.local.AccountGoalDao
import com.danielsapps.budget1337.data.local.AccountTransactionEntity
import com.danielsapps.budget1337.data.local.BankAccountEntity
import com.danielsapps.budget1337.data.local.BudgetDatabase
import com.danielsapps.budget1337.data.local.DebtDao
import com.danielsapps.budget1337.data.local.DebtEntity
import com.danielsapps.budget1337.data.local.DebtTransactionEntity
import com.danielsapps.budget1337.data.local.ScheduleDao
import com.danielsapps.budget1337.data.local.TransactionHistoryDao
import com.danielsapps.budget1337.data.model.AccountTransactionType
import com.danielsapps.budget1337.data.model.BankAccountType
import com.danielsapps.budget1337.data.model.DebtAccountType
import com.danielsapps.budget1337.data.model.DebtTransactionType
import com.danielsapps.budget1337.domain.DebtPriorityManager
import kotlin.math.abs

/**
 * Cold-path engine for lossless chunked reclassification between asset [BankAccountEntity]
 * and liability [DebtEntity] tables. Also provides shared cross-table transaction migration
 * and item relinking helpers reused by [AccountMergeEngine].
 */
internal class AccountReclassificationEngine(
    private val accountGoalDao: AccountGoalDao,
    private val debtDao: DebtDao,
    private val scheduleDao: ScheduleDao,
    private val txDao: TransactionHistoryDao,
    private val txRunner: BudgetTxRunner
) {
    constructor(database: BudgetDatabase) : this(
        accountGoalDao = database.accountGoalDao(),
        debtDao = database.debtDao(),
        scheduleDao = database.scheduleDao(),
        txDao = database.transactionHistoryDao(),
        txRunner = RoomTxRunner(database)
    )

    companion object {
        private const val BULK_INSERT_CHUNK = 500
        private const val CURSOR_SAFE_PAGE_SIZE = 1_000
    }

    /**
     * Migrates all [AccountTransactionEntity] rows from [fromAccountId] into [DebtTransactionEntity]
     * rows on [toDebtId] in CursorWindow-safe pages, remapping non-FK occurrence transaction links
     * and clearing obsolete goal/paycheck account-tx links so no dangling IDs remain.
     */
    internal suspend fun migrateBankAccountTransactionsToDebt(fromAccountId: Long, toDebtId: Long) {
        var lastId = 0L
        while (true) {
            val chunk = txDao.getAccountTransactionsForAccountChunkAfter(
                accountId = fromAccountId,
                lastId = lastId,
                limit = CURSOR_SAFE_PAGE_SIZE
            )
            if (chunk.isEmpty()) break
            chunk.chunked(BULK_INSERT_CHUNK).forEach { oldBatch ->
                val converted = oldBatch.map { tx ->
                    val debtDelta = -tx.amountCents
                    DebtTransactionEntity(
                        debtId = toDebtId,
                        type = if (debtDelta < 0L) DebtTransactionType.PAYMENT else DebtTransactionType.MANUAL_ADJUSTMENT,
                        amountCents = debtDelta,
                        balanceAfterCents = abs(tx.balanceAfterCents),
                        dateEpochDay = tx.dateEpochDay,
                        note = tx.note,
                        externalTransactionId = tx.externalTransactionId,
                        isPending = tx.isPending,
                        rawDescription = tx.rawDescription,
                        createdAtEpochMillis = tx.createdAtEpochMillis
                    )
                }
                val insertedIds = txDao.insertDebtTransactionsIgnore(converted)
                val oldIds = oldBatch.map { it.id }
                val oldIdToNewId = HashMap<Long, Long?>(oldBatch.size)
                oldBatch.forEachIndexed { idx, oldTx ->
                    oldIdToNewId[oldTx.id] = insertedIds.getOrNull(idx)?.takeIf { it > 0L }
                }
                val affectedOccurrences = scheduleDao.getOccurrencesByLinkedAccountTxIds(oldIds)
                if (affectedOccurrences.isNotEmpty()) {
                    scheduleDao.updateOccurrences(
                        affectedOccurrences.map { occ ->
                            val newDebtTxId = oldIdToNewId[occ.linkedAccountTransactionId]
                            occ.copy(
                                linkedAccountTransactionId = null,
                                linkedDebtTransactionId = occ.linkedDebtTransactionId ?: newDebtTxId
                            )
                        }
                    )
                }
                accountGoalDao.clearGoalContributionSourceTxIds(oldIds)
                accountGoalDao.clearGoalContributionDestTxIds(oldIds)
                debtDao.clearPaycheckDebtPaymentAccountTxIds(oldIds)
            }
            lastId = chunk.last().id
        }
    }

    /**
     * Migrates all [DebtTransactionEntity] rows from [fromDebtId] into [AccountTransactionEntity]
     * rows on [toAccountId] in CursorWindow-safe pages, remapping occurrence transaction links
     * and batch-clearing obsolete paycheck debt-tx links so no dangling IDs remain.
     */
    internal suspend fun migrateDebtTransactionsToBankAccount(fromDebtId: Long, toAccountId: Long) {
        var lastId = 0L
        while (true) {
            val chunk = txDao.getDebtTransactionsForDebtChunkAfter(
                debtId = fromDebtId,
                lastId = lastId,
                limit = CURSOR_SAFE_PAGE_SIZE
            )
            if (chunk.isEmpty()) break
            chunk.chunked(BULK_INSERT_CHUNK).forEach { oldBatch ->
                val converted = oldBatch.map { tx ->
                    val bankDelta = -tx.amountCents
                    AccountTransactionEntity(
                        accountId = toAccountId,
                        type = if (bankDelta >= 0L) AccountTransactionType.INCOME_DEPOSIT else AccountTransactionType.BILL_PAYMENT,
                        amountCents = bankDelta,
                        balanceAfterCents = tx.balanceAfterCents,
                        dateEpochDay = tx.dateEpochDay,
                        note = tx.note,
                        externalTransactionId = tx.externalTransactionId,
                        isPending = tx.isPending,
                        rawDescription = tx.rawDescription,
                        createdAtEpochMillis = tx.createdAtEpochMillis
                    )
                }
                val insertedIds = txDao.insertAccountTransactionsIgnore(converted)
                val oldIds = oldBatch.map { it.id }
                val oldIdToNewId = HashMap<Long, Long?>(oldBatch.size)
                oldBatch.forEachIndexed { idx, oldTx ->
                    oldIdToNewId[oldTx.id] = insertedIds.getOrNull(idx)?.takeIf { it > 0L }
                }
                val affectedOccurrences = scheduleDao.getOccurrencesByLinkedDebtTxIds(oldIds)
                if (affectedOccurrences.isNotEmpty()) {
                    scheduleDao.updateOccurrences(
                        affectedOccurrences.map { occ ->
                            val newAccTxId = oldIdToNewId[occ.linkedDebtTransactionId]
                            occ.copy(
                                linkedDebtTransactionId = null,
                                linkedAccountTransactionId = occ.linkedAccountTransactionId ?: newAccTxId
                            )
                        }
                    )
                }
                debtDao.clearPaycheckDebtPaymentDebtTxIds(oldIds)
            }
            lastId = chunk.last().id
        }
    }

    internal suspend fun relinkItemsFromBankAccountToDebt(fromAccountId: Long, toDebtId: Long) {
        for (item in scheduleDao.getBudgetItemsForAccount(fromAccountId)) {
            scheduleDao.updateBudgetItem(
                item.copy(
                    linkedAccountId = null,
                    linkedDebtId = if (item.kind.isExpense && item.linkedDebtId == null) toDebtId else item.linkedDebtId
                )
            )
        }
    }

    internal suspend fun relinkItemsFromDebtToBankAccount(fromDebtId: Long, toAccountId: Long) {
        for (item in scheduleDao.getBudgetItemsForDebt(fromDebtId)) {
            scheduleDao.updateBudgetItem(
                item.copy(
                    linkedDebtId = null,
                    linkedPromoId = null,
                    autoApplyToDebtOnDue = false,
                    linkedAccountId = item.linkedAccountId ?: toAccountId
                )
            )
        }
    }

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
    ): Long {
        return txRunner.run {
            val account = accountGoalDao.getBankAccountById(accountId) ?: error("Account not found")
            val positiveBal = abs(balanceCentsOverride ?: account.balanceCents)
            val newDebtId = debtDao.insertDebt(
                DebtEntity(
                    name = (nameOverride ?: account.name).trim(),
                    debtType = debtType,
                    originalBalanceCents = if (debtType == DebtAccountType.CREDIT_CARD) 0L else positiveBal,
                    currentBalanceCents = positiveBal,
                    aprBasisPoints = aprBasisPoints.coerceAtLeast(0),
                    minimumPaymentCents = minimumPaymentCents.coerceAtLeast(0L),
                    dueDayOfMonth = dueDayOfMonth.coerceIn(1, 31),
                    autoIncrementMonthlyInterest = if (account.isSimpleFinSynced) false else autoIncrementMonthlyInterest,
                    interestDayOfMonth = interestDayOfMonth.coerceIn(1, 28),
                    notes = (notesOverride ?: account.notes).trim(),
                    simpleFinAccountId = account.simpleFinAccountId,
                    lastSimpleFinSyncEpochMillis = account.lastSimpleFinSyncEpochMillis,
                    availableCreditCents = account.availableBalanceCents,
                    holdingsJson = account.holdingsJson,
                    createdAtEpochMillis = account.createdAtEpochMillis
                )
            )

            migrateBankAccountTransactionsToDebt(fromAccountId = account.id, toDebtId = newDebtId)
            relinkItemsFromBankAccountToDebt(fromAccountId = account.id, toDebtId = newDebtId)

            // SavingsGoalEntity.linkedAccountId has ForeignKey(onDelete = SET_NULL), handled automatically by SQLite.
            accountGoalDao.deleteBankAccount(account)
            newDebtId
        }
    }

    suspend fun convertDebtToBankAccount(
        debtId: Long,
        accountType: BankAccountType,
        isDefaultForBills: Boolean = false,
        nameOverride: String? = null,
        balanceCentsOverride: Long? = null,
        notesOverride: String? = null
    ): Long {
        return txRunner.run {
            val debt = debtDao.getDebtById(debtId) ?: error("Card or loan not found")
            val finalDefault = accountType.canBeBillDefault && isDefaultForBills
            if (finalDefault) {
                accountGoalDao.clearOtherDefaultForBills(0L)
            }
            val newAccountId = accountGoalDao.insertBankAccount(
                BankAccountEntity(
                    name = (nameOverride ?: debt.name).trim(),
                    type = accountType,
                    balanceCents = balanceCentsOverride ?: debt.currentBalanceCents,
                    isDefaultForBills = finalDefault,
                    notes = (notesOverride ?: debt.notes).trim(),
                    simpleFinAccountId = debt.simpleFinAccountId,
                    lastSimpleFinSyncEpochMillis = debt.lastSimpleFinSyncEpochMillis,
                    availableBalanceCents = debt.availableCreditCents,
                    holdingsJson = debt.holdingsJson,
                    createdAtEpochMillis = debt.createdAtEpochMillis
                )
            )

            migrateDebtTransactionsToBankAccount(fromDebtId = debt.id, toAccountId = newAccountId)
            relinkItemsFromDebtToBankAccount(fromDebtId = debt.id, toAccountId = newAccountId)

            debtDao.deleteDebt(debt)
            if (debt.priorityRank > 0) {
                DebtPriorityManager.normalizeRankUpdates(debtDao.getAllDebtsOnce())
                    .forEach { debtDao.updateDebt(it) }
            }
            newAccountId
        }
    }
}
