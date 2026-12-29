package com.danielsapps.budget1337.data.repository

import androidx.room.immediateTransaction
import androidx.room.useWriterConnection
import com.danielsapps.budget1337.data.local.AccountGoalDao
import com.danielsapps.budget1337.data.local.AccountTransactionEntity
import com.danielsapps.budget1337.data.local.BudgetDatabase
import com.danielsapps.budget1337.data.local.BudgetItemEntity
import com.danielsapps.budget1337.data.local.DebtDao
import com.danielsapps.budget1337.data.local.DebtEntity
import com.danielsapps.budget1337.data.local.DebtPromoEntity
import com.danielsapps.budget1337.data.local.DebtTransactionEntity
import com.danielsapps.budget1337.data.local.GoalContributionEntity
import com.danielsapps.budget1337.data.local.OccurrenceRecordEntity
import com.danielsapps.budget1337.data.local.PaycheckDebtPaymentEntity
import com.danielsapps.budget1337.data.local.SavingsGoalEntity
import com.danielsapps.budget1337.data.local.ScheduleDao
import com.danielsapps.budget1337.data.local.TransactionHistoryDao
import com.danielsapps.budget1337.data.model.AccountTransactionType
import com.danielsapps.budget1337.data.model.DebtTransactionType
import java.time.LocalDate
import kotlin.math.max

/**
 * Lightweight transaction abstraction enabling cold-path repository engines to run
 * inside Room's writer transaction in production (and with BundledSQLiteDriver in JVM tests)
 * or directly in fake-DAO unit tests.
 */
internal interface BudgetTxRunner {
    suspend fun <R> run(block: suspend () -> R): R
}

internal class RoomTxRunner(private val database: BudgetDatabase) : BudgetTxRunner {
    override suspend fun <R> run(block: suspend () -> R): R =
        database.useWriterConnection { transactor ->
            transactor.immediateTransaction { block() }
        }
}

/**
 * Single source of truth for atomic occurrence completion/reversal side effects,
 * goal transfers, and consistent transaction Undo across bank accounts, debts,
 * 0% APR promos, and scheduled occurrences.
 *
 * Strictly enforces the SimpleFIN total-only invariant: accounts and debts synced
 * from SimpleFIN are never double-mutated by local occurrence or goal side effects.
 */
internal class OccurrenceLedgerEngine(
    private val accountGoalDao: AccountGoalDao,
    private val debtDao: DebtDao,
    private val scheduleDao: ScheduleDao,
    private val txDao: TransactionHistoryDao
) {
    constructor(database: BudgetDatabase) : this(
        accountGoalDao = database.accountGoalDao(),
        debtDao = database.debtDao(),
        scheduleDao = database.scheduleDao(),
        txDao = database.transactionHistoryDao()
    )

    data class AppliedSideEffects(
        val debtTransactionId: Long?,
        val accountTransactionId: Long?
    )

    /**
     * Deletes [promo] together with any promo-specific recurring [BudgetItemEntity] schedules
     * so deleting a promo never orphans its payment schedule onto the parent debt.
     * Must be called inside a database transaction.
     */
    suspend fun removePromoAndLinkedSchedule(promo: DebtPromoEntity) {
        scheduleDao.getBudgetItemsForPromo(promo.id).forEach { scheduleDao.deleteBudgetItem(it) }
        debtDao.deleteDebtPromo(promo)
    }

    /**
     * Removes any sub-debt promos on [debtId] whose balance has reached $0 — or all promos on
     * [debtId] if the parent debt itself has reached $0 — leaving only the parent debt.
     * Must be called inside a database transaction.
     */
    suspend fun cleanupZeroBalancePromosForDebt(debtId: Long): Int {
        val debt = debtDao.getDebtById(debtId) ?: return 0
        val promos = debtDao.getDebtPromosForDebt(debtId)
        if (promos.isEmpty()) return 0
        var removed = 0
        for (promo in promos) {
            if (debt.currentBalanceCents <= 0L || promo.currentBalanceCents <= 0L) {
                removePromoAndLinkedSchedule(promo)
                removed++
            }
        }
        return removed
    }

    /**
     * Sweeps all sub-debt promos and removes any promo with $0 balance or a $0-balance parent debt.
     * Must be called inside a database transaction.
     */
    suspend fun cleanupAllZeroBalancePromos(): Int {
        val debtsById = debtDao.getAllDebtsOnce().associateBy { it.id }
        val allPromos = debtDao.getAllDebtPromosOnce()
        var removed = 0
        for (promo in allPromos) {
            val parent = debtsById[promo.debtId]
            if (parent == null || parent.currentBalanceCents <= 0L || promo.currentBalanceCents <= 0L) {
                removePromoAndLinkedSchedule(promo)
                removed++
            }
        }
        return removed
    }

    suspend fun reverseAccountTransaction(txId: Long?) {
        if (txId == null) return
        val oldTx = txDao.getAccountTransactionById(txId) ?: return
        val account = accountGoalDao.getBankAccountById(oldTx.accountId)
        if (account != null && !account.isSimpleFinSynced) {
            accountGoalDao.updateBankAccount(
                account.copy(balanceCents = account.balanceCents - oldTx.amountCents)
            )
        }
        txDao.deleteAccountTransactionById(oldTx.id)
    }

    suspend fun reverseDebtTransaction(txId: Long?) {
        if (txId == null) return
        val oldTx = txDao.getDebtTransactionById(txId) ?: return
        val debt = debtDao.getDebtById(oldTx.debtId)
        if (debt != null && !debt.isSimpleFinSynced) {
            debtDao.updateDebt(
                debt.copy(currentBalanceCents = max(0L, debt.currentBalanceCents - oldTx.amountCents))
            )
        }
        if (oldTx.linkedPromoId != null) {
            val promo = debtDao.getDebtPromoById(oldTx.linkedPromoId)
            if (promo != null) {
                debtDao.updateDebtPromo(
                    promo.copy(currentBalanceCents = max(0L, promo.currentBalanceCents - oldTx.amountCents))
                )
            }
        }
        txDao.deleteDebtTransactionById(oldTx.id)
    }

    /**
     * Atomically reverses all local debt, 0% promo, and bank account side effects
     * previously created by [occ]. Must be called inside a database transaction.
     */
    suspend fun reverseOccurrenceSideEffects(
        occ: OccurrenceRecordEntity,
        item: BudgetItemEntity? = null
    ) {
        if (occ.linkedDebtTransactionId != null) {
            reverseDebtTransaction(occ.linkedDebtTransactionId)
        } else if (occ.isCompleted && occ.actualAmountCents > 0L) {
            // Handle 0% promo sub-debts attached to a SimpleFIN-synced parent debt
            // (where no local DebtTransactionEntity was created, but the promo balance was reduced).
            val resolvedItem = item ?: scheduleDao.getBudgetItemById(occ.budgetItemId)
            val linkedPromoId = resolvedItem?.linkedPromoId
            if (resolvedItem != null && resolvedItem.kind.isExpense && linkedPromoId != null) {
                val promo = debtDao.getDebtPromoById(linkedPromoId)
                if (promo != null) {
                    val restored = if (promo.originalBalanceCents > 0L) {
                        minOf(promo.originalBalanceCents, promo.currentBalanceCents + occ.actualAmountCents)
                    } else {
                        promo.currentBalanceCents + occ.actualAmountCents
                    }
                    debtDao.updateDebtPromo(promo.copy(currentBalanceCents = max(promo.currentBalanceCents, restored)))
                }
            }
        }
        reverseAccountTransaction(occ.linkedAccountTransactionId)
    }

    /**
     * Applies local promo, non-SimpleFIN debt, and non-SimpleFIN account side effects
     * for a completed occurrence. Must be called inside a database transaction.
     */
    suspend fun applyOccurrenceCompletionSideEffects(
        item: BudgetItemEntity,
        amountAbsCents: Long,
        effectiveDate: LocalDate,
        debtNotePrefix: String,
        accountNote: String,
        externalDebtTxId: String? = null,
        skipAccountIds: Set<Long> = emptySet(),
        skipDebtIds: Set<Long> = emptySet()
    ): AppliedSideEffects {
        if (amountAbsCents <= 0L) return AppliedSideEffects(null, null)

        var newDebtTxId: Long? = null
        val linkedDebtId = item.linkedDebtId
        val linkedPromoId = item.linkedPromoId

        if (item.kind.isExpense && linkedDebtId != null) {
            val debt = debtDao.getDebtById(linkedDebtId)
            if (debt != null) {
                if (linkedPromoId != null) {
                    val promo = debtDao.getDebtPromoById(linkedPromoId)
                    if (promo != null && promo.debtId == debt.id) {
                        val appliedPromo = minOf(amountAbsCents, promo.currentBalanceCents)
                        debtDao.updateDebtPromo(
                            promo.copy(currentBalanceCents = max(0L, promo.currentBalanceCents - appliedPromo))
                        )
                    }
                }
                if (!debt.isSimpleFinSynced && debt.id !in skipDebtIds) {
                    val appliedPayment = minOf(amountAbsCents, debt.currentBalanceCents)
                    val newBalance = max(0L, debt.currentBalanceCents - appliedPayment)
                    debtDao.updateDebt(debt.copy(currentBalanceCents = newBalance))
                    if (appliedPayment > 0L) {
                        newDebtTxId = txDao.insertDebtTransaction(
                            DebtTransactionEntity(
                                debtId = debt.id,
                                type = DebtTransactionType.PAYMENT,
                                amountCents = -appliedPayment,
                                balanceAfterCents = newBalance,
                                dateEpochDay = effectiveDate.toEpochDay(),
                                note = "$debtNotePrefix${item.title}",
                                linkedPromoId = linkedPromoId,
                                externalTransactionId = externalDebtTxId
                            )
                        )
                    }
                }
            }
        }

        var newAccountTxId: Long? = null
        val linkedAccountId = item.linkedAccountId
        if (linkedAccountId != null && linkedAccountId !in skipAccountIds) {
            val account = accountGoalDao.getBankAccountById(linkedAccountId)
            if (account != null && !account.isSimpleFinSynced) {
                val signedDelta = if (item.kind.isIncome) amountAbsCents else -amountAbsCents
                val newBalance = account.balanceCents + signedDelta
                accountGoalDao.updateBankAccount(account.copy(balanceCents = newBalance))
                newAccountTxId = txDao.insertAccountTransaction(
                    AccountTransactionEntity(
                        accountId = account.id,
                        type = if (item.kind.isIncome) {
                            AccountTransactionType.INCOME_DEPOSIT
                        } else {
                            AccountTransactionType.BILL_PAYMENT
                        },
                        amountCents = signedDelta,
                        balanceAfterCents = newBalance,
                        dateEpochDay = effectiveDate.toEpochDay(),
                        note = accountNote
                    )
                )
            }
        }

        return AppliedSideEffects(
            debtTransactionId = newDebtTxId,
            accountTransactionId = newAccountTxId
        )
    }

    suspend fun unmatchOccurrence(occ: OccurrenceRecordEntity) {
        reverseOccurrenceSideEffects(occ)
        scheduleDao.updateOccurrence(
            occ.copy(
                isCompleted = false,
                completedAtEpochMillis = null,
                linkedDebtTransactionId = null,
                linkedAccountTransactionId = null,
                externalTransactionId = null
            )
        )
    }

    /**
     * Applies a goal contribution transfer across source/destination non-SimpleFIN accounts
     * and persists the [GoalContributionEntity]. Must be called inside a database transaction.
     */
    suspend fun applyGoalTransfer(
        goal: SavingsGoalEntity,
        signedAmountCents: Long,
        sourceAccountId: Long?,
        syncLinkedAccount: Boolean,
        date: LocalDate,
        paycheckKey: String? = null,
        sourceNote: String,
        destNote: String,
        contributionNote: String
    ) {
        val newSaved = (goal.savedAmountCents + signedAmountCents).coerceAtLeast(0L)
        val isNowDone = goal.targetAmountCents > 0L && newSaved >= goal.targetAmountCents
        accountGoalDao.updateSavingsGoal(goal.copy(savedAmountCents = newSaved, isCompleted = isNowDone))

        var sourceTxId: Long? = null
        var destTxId: Long? = null
        val destAccountId = if (syncLinkedAccount) goal.linkedAccountId else null

        if (sourceAccountId != null && sourceAccountId != destAccountId) {
            val src = accountGoalDao.getBankAccountById(sourceAccountId)
            if (src != null && !src.isSimpleFinSynced) {
                val newSrcBal = src.balanceCents - signedAmountCents
                accountGoalDao.updateBankAccount(src.copy(balanceCents = newSrcBal))
                sourceTxId = txDao.insertAccountTransaction(
                    AccountTransactionEntity(
                        accountId = src.id,
                        type = AccountTransactionType.GOAL_TRANSFER,
                        amountCents = -signedAmountCents,
                        balanceAfterCents = newSrcBal,
                        dateEpochDay = date.toEpochDay(),
                        note = sourceNote
                    )
                )
            }
        }

        if (destAccountId != null) {
            val dst = accountGoalDao.getBankAccountById(destAccountId)
            if (dst != null && !dst.isSimpleFinSynced) {
                val newDstBal = dst.balanceCents + signedAmountCents
                accountGoalDao.updateBankAccount(dst.copy(balanceCents = newDstBal))
                destTxId = txDao.insertAccountTransaction(
                    AccountTransactionEntity(
                        accountId = dst.id,
                        type = AccountTransactionType.GOAL_TRANSFER,
                        amountCents = signedAmountCents,
                        balanceAfterCents = newDstBal,
                        dateEpochDay = date.toEpochDay(),
                        note = destNote
                    )
                )
            }
        }

        accountGoalDao.insertGoalContribution(
            GoalContributionEntity(
                goalId = goal.id,
                amountCents = signedAmountCents,
                dateEpochDay = date.toEpochDay(),
                paycheckKey = paycheckKey,
                sourceAccountTransactionId = sourceTxId,
                destAccountTransactionId = destTxId,
                note = contributionNote
            )
        )
    }

    /**
     * Reverses a [GoalContributionEntity] along with both linked account transfer transactions.
     * Must be called inside a database transaction.
     */
    suspend fun reverseGoalTransfer(contrib: GoalContributionEntity) {
        val goal = accountGoalDao.getSavingsGoalById(contrib.goalId)
        reverseAccountTransaction(contrib.sourceAccountTransactionId)
        reverseAccountTransaction(contrib.destAccountTransactionId)
        if (goal != null) {
            val restoredSaved = (goal.savedAmountCents - contrib.amountCents).coerceAtLeast(0L)
            accountGoalDao.updateSavingsGoal(
                goal.copy(
                    savedAmountCents = restoredSaved,
                    isCompleted = goal.targetAmountCents > 0L && restoredSaved >= goal.targetAmountCents
                )
            )
        }
        accountGoalDao.deleteGoalContributionById(contrib.id)
    }

    /**
     * Applies an extra priority-debt payment from a paycheck, reducing non-SimpleFIN source account
     * and non-SimpleFIN debt balances atomically, and persists [PaycheckDebtPaymentEntity].
     * Must be called inside a database transaction.
     */
    suspend fun applyPaycheckPriorityDebtPayment(
        debt: DebtEntity,
        paycheckKey: String,
        amountCents: Long,
        date: LocalDate,
        sourceAccountId: Long?,
        note: String
    ) {
        if (amountCents <= 0L) return

        var sourceTxId: Long? = null
        if (sourceAccountId != null) {
            val src = accountGoalDao.getBankAccountById(sourceAccountId)
            if (src != null && !src.isSimpleFinSynced) {
                val newSrcBal = src.balanceCents - amountCents
                accountGoalDao.updateBankAccount(src.copy(balanceCents = newSrcBal))
                sourceTxId = txDao.insertAccountTransaction(
                    AccountTransactionEntity(
                        accountId = src.id,
                        type = AccountTransactionType.BILL_PAYMENT,
                        amountCents = -amountCents,
                        balanceAfterCents = newSrcBal,
                        dateEpochDay = date.toEpochDay(),
                        note = note
                    )
                )
            }
        }

        var debtTxId: Long? = null
        if (!debt.isSimpleFinSynced) {
            val appliedDebt = minOf(amountCents, debt.currentBalanceCents)
            val newDebtBal = max(0L, debt.currentBalanceCents - appliedDebt)
            debtDao.updateDebt(debt.copy(currentBalanceCents = newDebtBal))
            if (appliedDebt > 0L) {
                debtTxId = txDao.insertDebtTransaction(
                    DebtTransactionEntity(
                        debtId = debt.id,
                        type = DebtTransactionType.PAYMENT,
                        amountCents = -appliedDebt,
                        balanceAfterCents = newDebtBal,
                        dateEpochDay = date.toEpochDay(),
                        note = note
                    )
                )
            }
            if (newDebtBal <= 0L) {
                cleanupZeroBalancePromosForDebt(debt.id)
            }
        }

        debtDao.insertPaycheckDebtPayment(
            PaycheckDebtPaymentEntity(
                debtId = debt.id,
                paycheckKey = paycheckKey,
                amountCents = amountCents,
                dateEpochDay = date.toEpochDay(),
                sourceAccountTransactionId = sourceTxId,
                debtTransactionId = debtTxId,
                note = note
            )
        )
    }

    /**
     * Reverses a [PaycheckDebtPaymentEntity] along with its linked source account and debt transactions.
     * Must be called inside a database transaction.
     */
    suspend fun reversePaycheckPriorityDebtPayment(payment: PaycheckDebtPaymentEntity) {
        reverseAccountTransaction(payment.sourceAccountTransactionId)
        reverseDebtTransaction(payment.debtTransactionId)
        debtDao.deletePaycheckDebtPaymentById(payment.id)
    }

    /**
     * Undoes a manual bank account transaction, atomically uncompleting any linked
     * [OccurrenceRecordEntity], reversing any linked [GoalContributionEntity], or
     * reversing any linked [PaycheckDebtPaymentEntity].
     */
    suspend fun undoAccountTransaction(txId: Long): Boolean {
        val tx = txDao.getAccountTransactionById(txId) ?: return false
        if (tx.externalTransactionId != null) return false

        val linkedOcc = scheduleDao.getOccurrenceByLinkedAccountTxId(tx.id)
        if (linkedOcc != null) {
            unmatchOccurrence(linkedOcc)
            return true
        }

        val linkedContrib = accountGoalDao.getGoalContributionByAccountTxId(tx.id)
        if (linkedContrib != null) {
            reverseGoalTransfer(linkedContrib)
            return true
        }

        val linkedPriorityPay = debtDao.getPaycheckDebtPaymentByAccountTxId(tx.id)
        if (linkedPriorityPay != null) {
            reversePaycheckPriorityDebtPayment(linkedPriorityPay)
            return true
        }

        reverseAccountTransaction(tx.id)
        return true
    }

    /**
     * Undoes a manual debt transaction, atomically uncompleting any linked
     * [OccurrenceRecordEntity] or reversing any linked [PaycheckDebtPaymentEntity].
     */
    suspend fun undoDebtTransaction(txId: Long): Boolean {
        val tx = txDao.getDebtTransactionById(txId) ?: return false
        if (tx.externalTransactionId != null) return false

        val linkedOcc = scheduleDao.getOccurrenceByLinkedDebtTxId(tx.id)
        if (linkedOcc != null) {
            unmatchOccurrence(linkedOcc)
            return true
        }

        val linkedPriorityPay = debtDao.getPaycheckDebtPaymentByDebtTxId(tx.id)
        if (linkedPriorityPay != null) {
            reversePaycheckPriorityDebtPayment(linkedPriorityPay)
            return true
        }

        reverseDebtTransaction(tx.id)
        return true
    }
}
