package com.danielsapps.budget1337.data.repository

import com.danielsapps.budget1337.data.local.AccountGoalDao
import com.danielsapps.budget1337.data.local.BankAccountEntity
import com.danielsapps.budget1337.data.local.BudgetDatabase
import com.danielsapps.budget1337.data.local.DebtDao
import com.danielsapps.budget1337.data.local.DebtEntity
import com.danielsapps.budget1337.data.local.ScheduleDao
import com.danielsapps.budget1337.data.local.TransactionHistoryDao
import com.danielsapps.budget1337.data.model.BankAccountType
import com.danielsapps.budget1337.data.model.DebtAccountType
import com.danielsapps.budget1337.domain.DebtPriorityManager
import com.danielsapps.budget1337.export.MergeTargetKind
import com.danielsapps.budget1337.sync.SimpleFinAccount
import com.danielsapps.budget1337.sync.SimpleFinAccountKind
import com.danielsapps.budget1337.sync.SimpleFinClient
import com.danielsapps.budget1337.sync.SimpleFinMapper
import java.time.ZoneId
import kotlin.math.abs
import kotlin.math.max

data class AccountMergeResult(
    val mergedName: String,
    val mergedKind: MergeTargetKind,
    val mergedId: Long,
    val transactionsImported: Int = 0,
    val mergedExistingDuplicate: Boolean = false
)

/**
 * Cold-path engine for associating and merging an already-added local [BankAccountEntity]
 * or [DebtEntity] with a SimpleFIN account (either already imported locally or fetched live
 * from SimpleFIN Bridge).
 *
 * Conflict policy:
 * - SimpleFIN values always win for conflicting fields (name, balance, available balance/credit,
 *   account classification/type, holdings, institution notes when non-blank, synced transactions).
 * - Non-conflicting local relationships and budget metadata are preserved (linked bills, savings
 *   goals, 0% promos, paycheck debt payments, manual history, default-for-bills flag, APR,
 *   minimum payment, due day, priority rank).
 * - Automatic monthly interest is always disabled for SimpleFIN-connected accounts.
 */
internal class AccountMergeEngine(
    private val accountGoalDao: AccountGoalDao,
    private val debtDao: DebtDao,
    private val scheduleDao: ScheduleDao,
    private val txDao: TransactionHistoryDao,
    private val txRunner: BudgetTxRunner,
    private val ledger: OccurrenceLedgerEngine,
    private val simpleFinSyncEngine: Lazy<SimpleFinSyncEngine>,
    private val reclassifier: Lazy<AccountReclassificationEngine>
) {
    constructor(
        database: BudgetDatabase,
        ledger: OccurrenceLedgerEngine,
        simpleFinSyncEngine: Lazy<SimpleFinSyncEngine>,
        reclassifier: Lazy<AccountReclassificationEngine>
    ) : this(
        accountGoalDao = database.accountGoalDao(),
        debtDao = database.debtDao(),
        scheduleDao = database.scheduleDao(),
        txDao = database.transactionHistoryDao(),
        txRunner = RoomTxRunner(database),
        ledger = ledger,
        simpleFinSyncEngine = simpleFinSyncEngine,
        reclassifier = reclassifier
    )

    /**
     * Merges an already-added local entity ([localKind], [localId]) with an already-imported
     * SimpleFIN entity ([simpleFinKind], [simpleFinId]). The SimpleFIN entity survives as the
     * authoritative record (keeping SimpleFIN fields on conflict) while all local relationships
     * and non-conflicting metadata are migrated onto it before the duplicate row is removed.
     */
    suspend fun mergeLocalWithExistingSimpleFin(
        localKind: MergeTargetKind,
        localId: Long,
        simpleFinKind: MergeTargetKind,
        simpleFinId: Long
    ): AccountMergeResult {
        require(!(localKind == simpleFinKind && localId == simpleFinId)) {
            "Cannot merge an account with itself"
        }
        return txRunner.run {
            when {
                localKind == MergeTargetKind.BANK_ACCOUNT && simpleFinKind == MergeTargetKind.BANK_ACCOUNT ->
                    mergeBankAccountsInTx(manualAccountId = localId, simpleFinAccountId = simpleFinId)

                localKind == MergeTargetKind.DEBT && simpleFinKind == MergeTargetKind.DEBT ->
                    mergeDebtsInTx(manualDebtId = localId, simpleFinDebtId = simpleFinId)

                localKind == MergeTargetKind.BANK_ACCOUNT && simpleFinKind == MergeTargetKind.DEBT ->
                    mergeBankAccountIntoSimpleFinDebtInTx(manualAccountId = localId, simpleFinDebtId = simpleFinId)

                else ->
                    mergeDebtIntoSimpleFinAccountInTx(manualDebtId = localId, simpleFinAccountId = simpleFinId)
            }
        }
    }

    /**
     * Associates an already-added local entity ([localKind], [localId]) directly with a live
     * [SimpleFinAccount] fetched from SimpleFIN Bridge.
     *
     * If `remoteAccount.id` is already linked to another local entity, merges both local entities
     * first so no duplicate `simpleFinAccountId` rows are created, then applies the fresh remote
     * SimpleFIN balances, metadata, and transactions.
     */
    suspend fun linkAndMergeLocalWithRemoteSimpleFin(
        localKind: MergeTargetKind,
        localId: Long,
        remoteAccount: SimpleFinAccount,
        orgName: String = "",
        syncTimestampMillis: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault()
    ): AccountMergeResult {
        val normalizedRemoteId = remoteAccount.id.trim()
        require(normalizedRemoteId.isNotEmpty()) { "SimpleFIN account ID is missing" }

        return txRunner.run {
            val resolvedOrg = orgName.ifBlank { remoteAccount.org?.name?.trim().orEmpty() }
            val displayName = SimpleFinMapper.buildAccountDisplayName(remoteAccount, resolvedOrg)
            val parsedBalance = SimpleFinClient.parseAmountToCents(remoteAccount.balance)
            val parsedAvailable = SimpleFinClient.parseOptionalAmountToCents(remoteAccount.availableBalance)
            val encodedHoldings = SimpleFinClient.encodeHoldingsJson(remoteAccount.holdings)

            // Check if another local row already holds this SimpleFIN account ID
            val existingLinkedAcc = accountGoalDao.getBankAccountBySimpleFinId(normalizedRemoteId)
                ?.takeUnless { localKind == MergeTargetKind.BANK_ACCOUNT && it.id == localId }
            val existingLinkedDebt = debtDao.getDebtBySimpleFinId(normalizedRemoteId)
                ?.takeUnless { localKind == MergeTargetKind.DEBT && it.id == localId }

            var targetKind = localKind
            var targetId = localId
            var mergedDuplicate = false

            if (existingLinkedAcc != null) {
                val res = when (localKind) {
                    MergeTargetKind.BANK_ACCOUNT -> mergeBankAccountsInTx(localId, existingLinkedAcc.id)
                    MergeTargetKind.DEBT -> mergeDebtIntoSimpleFinAccountInTx(localId, existingLinkedAcc.id)
                }
                targetKind = res.mergedKind
                targetId = res.mergedId
                mergedDuplicate = true
            } else if (existingLinkedDebt != null) {
                val res = when (localKind) {
                    MergeTargetKind.DEBT -> mergeDebtsInTx(localId, existingLinkedDebt.id)
                    MergeTargetKind.BANK_ACCOUNT -> mergeBankAccountIntoSimpleFinDebtInTx(localId, existingLinkedDebt.id)
                }
                targetKind = res.mergedKind
                targetId = res.mergedId
                mergedDuplicate = true
            }

            // Determine SimpleFIN's classification; SimpleFIN wins if not already linked to a chosen table
            val sfKind = SimpleFinMapper.classifyAccount(remoteAccount, resolvedOrg)
            val desiredKind = if (mergedDuplicate) {
                targetKind
            } else if (sfKind == SimpleFinAccountKind.DEBT) {
                MergeTargetKind.DEBT
            } else {
                MergeTargetKind.BANK_ACCOUNT
            }

            // Reclassify across tables if SimpleFIN classifies it differently from the manual entry
            if (targetKind == MergeTargetKind.BANK_ACCOUNT && desiredKind == MergeTargetKind.DEBT) {
                val debtType = SimpleFinMapper.classifyDebtSubtype(remoteAccount, resolvedOrg)
                targetId = reclassifier.value.convertBankAccountToDebt(
                    accountId = targetId,
                    debtType = debtType,
                    autoIncrementMonthlyInterest = false,
                    nameOverride = displayName,
                    balanceCentsOverride = abs(parsedBalance),
                    notesOverride = resolvedOrg.ifBlank { null }
                )
                targetKind = MergeTargetKind.DEBT
            } else if (targetKind == MergeTargetKind.DEBT && desiredKind == MergeTargetKind.BANK_ACCOUNT) {
                val bankType = sfKind.toBankAccountTypeOrNull() ?: BankAccountType.CHECKING
                targetId = reclassifier.value.convertDebtToBankAccount(
                    debtId = targetId,
                    accountType = bankType,
                    isDefaultForBills = false,
                    nameOverride = displayName,
                    balanceCentsOverride = parsedBalance,
                    notesOverride = resolvedOrg.ifBlank { null }
                )
                targetKind = MergeTargetKind.BANK_ACCOUNT
            }

            // Apply SimpleFIN fields (SimpleFIN wins on conflicts) & import transactions
            if (targetKind == MergeTargetKind.BANK_ACCOUNT) {
                val current = accountGoalDao.getBankAccountById(targetId)
                    ?: error("Account not found after merge")
                val resolvedType = if (mergedDuplicate) {
                    current.type
                } else {
                    sfKind.toBankAccountTypeOrNull() ?: current.type
                }
                val finalName = displayName.ifBlank { current.name }
                val finalDefault = resolvedType.canBeBillDefault && current.isDefaultForBills
                accountGoalDao.updateBankAccount(
                    current.copy(
                        name = finalName,
                        type = resolvedType,
                        balanceCents = parsedBalance,
                        isDefaultForBills = finalDefault,
                        notes = resolvedOrg.ifBlank { current.notes },
                        simpleFinAccountId = normalizedRemoteId,
                        lastSimpleFinSyncEpochMillis = syncTimestampMillis,
                        availableBalanceCents = parsedAvailable ?: current.availableBalanceCents,
                        holdingsJson = encodedHoldings.ifBlank { current.holdingsJson }
                    )
                )
                val txCount = simpleFinSyncEngine.value.persistSimpleFinTransactionsForAccount(
                    accountId = targetId,
                    transactions = remoteAccount.transactions,
                    currentBalanceCents = parsedBalance,
                    syncTimestampMillis = syncTimestampMillis,
                    zoneId = zoneId
                )
                AccountMergeResult(
                    mergedName = finalName,
                    mergedKind = MergeTargetKind.BANK_ACCOUNT,
                    mergedId = targetId,
                    transactionsImported = txCount,
                    mergedExistingDuplicate = mergedDuplicate
                )
            } else {
                val current = debtDao.getDebtById(targetId)
                    ?: error("Card or loan not found after merge")
                val resolvedDebtType = if (mergedDuplicate) {
                    current.debtType
                } else {
                    SimpleFinMapper.classifyDebtSubtype(remoteAccount, resolvedOrg)
                }
                val positiveBal = abs(parsedBalance)
                val resolvedOriginal = if (resolvedDebtType == DebtAccountType.CREDIT_CARD) {
                    0L
                } else {
                    max(current.originalBalanceCents, positiveBal)
                }
                val finalName = displayName.ifBlank { current.name }
                debtDao.updateDebt(
                    current.copy(
                        name = finalName,
                        debtType = resolvedDebtType,
                        currentBalanceCents = positiveBal,
                        originalBalanceCents = resolvedOriginal,
                        autoIncrementMonthlyInterest = false,
                        notes = resolvedOrg.ifBlank { current.notes },
                        simpleFinAccountId = normalizedRemoteId,
                        lastSimpleFinSyncEpochMillis = syncTimestampMillis,
                        availableCreditCents = parsedAvailable ?: current.availableCreditCents,
                        holdingsJson = encodedHoldings.ifBlank { current.holdingsJson }
                    )
                )
                val txCount = simpleFinSyncEngine.value.persistSimpleFinTransactionsForDebt(
                    debtId = targetId,
                    transactions = remoteAccount.transactions,
                    currentDebtBalanceCents = positiveBal,
                    syncTimestampMillis = syncTimestampMillis,
                    zoneId = zoneId
                )
                if (positiveBal <= 0L) {
                    ledger.cleanupZeroBalancePromosForDebt(targetId)
                }
                AccountMergeResult(
                    mergedName = finalName,
                    mergedKind = MergeTargetKind.DEBT,
                    mergedId = targetId,
                    transactionsImported = txCount,
                    mergedExistingDuplicate = mergedDuplicate
                )
            }
        }
    }

    private suspend fun mergeBankAccountsInTx(
        manualAccountId: Long,
        simpleFinAccountId: Long
    ): AccountMergeResult {
        val manual = accountGoalDao.getBankAccountById(manualAccountId)
            ?: error("Account to merge not found")
        val sfin = accountGoalDao.getBankAccountById(simpleFinAccountId)
            ?: error("SimpleFIN account not found")

        val wantsDefault = sfin.type.canBeBillDefault && (sfin.isDefaultForBills || manual.isDefaultForBills)
        if (wantsDefault) {
            accountGoalDao.clearOtherDefaultForBills(sfin.id)
        }

        // Migrate references & history BEFORE deleting manual row (avoids ON DELETE CASCADE)
        scheduleDao.repointBudgetItemsAccount(fromAccountId = manual.id, toAccountId = sfin.id)
        accountGoalDao.repointSavingsGoalsAccount(fromAccountId = manual.id, toAccountId = sfin.id)
        txDao.deleteConflictingAccountTransactions(fromAccountId = manual.id, toAccountId = sfin.id)
        txDao.repointAccountTransactions(fromAccountId = manual.id, toAccountId = sfin.id)

        // SimpleFIN fields win; preserve non-conflicting local metadata
        val merged = sfin.copy(
            isDefaultForBills = wantsDefault,
            notes = sfin.notes.ifBlank { manual.notes },
            availableBalanceCents = sfin.availableBalanceCents ?: manual.availableBalanceCents,
            holdingsJson = sfin.holdingsJson.ifBlank { manual.holdingsJson }
        )
        accountGoalDao.updateBankAccount(merged)
        accountGoalDao.deleteBankAccount(manual)

        return AccountMergeResult(
            mergedName = merged.name,
            mergedKind = MergeTargetKind.BANK_ACCOUNT,
            mergedId = merged.id,
            mergedExistingDuplicate = true
        )
    }

    private suspend fun mergeDebtsInTx(
        manualDebtId: Long,
        simpleFinDebtId: Long
    ): AccountMergeResult {
        val manual = debtDao.getDebtById(manualDebtId)
            ?: error("Card or loan to merge not found")
        val sfin = debtDao.getDebtById(simpleFinDebtId)
            ?: error("SimpleFIN card or loan not found")

        // Migrate child rows BEFORE deleting manual row (avoids ON DELETE CASCADE)
        scheduleDao.repointBudgetItemsDebt(fromDebtId = manual.id, toDebtId = sfin.id)
        debtDao.repointDebtPromos(fromDebtId = manual.id, toDebtId = sfin.id)
        debtDao.deleteConflictingPaycheckDebtPayments(fromDebtId = manual.id, toDebtId = sfin.id)
        debtDao.repointPaycheckDebtPayments(fromDebtId = manual.id, toDebtId = sfin.id)
        txDao.deleteConflictingDebtTransactions(fromDebtId = manual.id, toDebtId = sfin.id)
        txDao.repointDebtTransactions(fromDebtId = manual.id, toDebtId = sfin.id)

        val resolvedOriginal = if (sfin.debtType == DebtAccountType.CREDIT_CARD) {
            0L
        } else {
            maxOf(sfin.originalBalanceCents, sfin.currentBalanceCents, manual.originalBalanceCents)
        }
        // SimpleFIN wins on conflicting fields; preserve local-only budget metadata
        val merged = sfin.copy(
            originalBalanceCents = resolvedOriginal,
            aprBasisPoints = if (sfin.aprBasisPoints > 0) sfin.aprBasisPoints else manual.aprBasisPoints,
            minimumPaymentCents = if (sfin.minimumPaymentCents > 0L) sfin.minimumPaymentCents else manual.minimumPaymentCents,
            dueDayOfMonth = if (sfin.dueDayOfMonth != 1) sfin.dueDayOfMonth else manual.dueDayOfMonth,
            autoIncrementMonthlyInterest = false,
            interestDayOfMonth = if (sfin.interestDayOfMonth != 1) sfin.interestDayOfMonth else manual.interestDayOfMonth,
            priorityRank = if (sfin.priorityRank > 0) sfin.priorityRank else manual.priorityRank,
            notes = sfin.notes.ifBlank { manual.notes },
            availableCreditCents = sfin.availableCreditCents ?: manual.availableCreditCents,
            holdingsJson = sfin.holdingsJson.ifBlank { manual.holdingsJson }
        )
        debtDao.updateDebt(merged)
        debtDao.deleteDebt(manual)
        if (merged.currentBalanceCents <= 0L) {
            ledger.cleanupZeroBalancePromosForDebt(merged.id)
        }

        if (manual.priorityRank > 0 || sfin.priorityRank > 0) {
            DebtPriorityManager.normalizeRankUpdates(debtDao.getAllDebtsOnce())
                .forEach { debtDao.updateDebt(it) }
        }

        return AccountMergeResult(
            mergedName = merged.name,
            mergedKind = MergeTargetKind.DEBT,
            mergedId = merged.id,
            mergedExistingDuplicate = true
        )
    }

    private suspend fun mergeBankAccountIntoSimpleFinDebtInTx(
        manualAccountId: Long,
        simpleFinDebtId: Long
    ): AccountMergeResult {
        val manual = accountGoalDao.getBankAccountById(manualAccountId)
            ?: error("Account to merge not found")
        val sfinDebt = debtDao.getDebtById(simpleFinDebtId)
            ?: error("SimpleFIN card or loan not found")

        // Convert manual bank transactions into debt transactions on sfinDebt (SimpleFIN externalIds win via IGNORE)
        reclassifier.value.migrateBankAccountTransactionsToDebt(fromAccountId = manual.id, toDebtId = sfinDebt.id)
        reclassifier.value.relinkItemsFromBankAccountToDebt(fromAccountId = manual.id, toDebtId = sfinDebt.id)

        val merged = sfinDebt.copy(
            autoIncrementMonthlyInterest = false,
            notes = sfinDebt.notes.ifBlank { manual.notes },
            availableCreditCents = sfinDebt.availableCreditCents ?: manual.availableBalanceCents,
            holdingsJson = sfinDebt.holdingsJson.ifBlank { manual.holdingsJson }
        )
        debtDao.updateDebt(merged)
        // SavingsGoalEntity.linkedAccountId has ForeignKey(onDelete = SET_NULL), handled automatically by SQLite.
        accountGoalDao.deleteBankAccount(manual)

        return AccountMergeResult(
            mergedName = merged.name,
            mergedKind = MergeTargetKind.DEBT,
            mergedId = merged.id,
            mergedExistingDuplicate = true
        )
    }

    private suspend fun mergeDebtIntoSimpleFinAccountInTx(
        manualDebtId: Long,
        simpleFinAccountId: Long
    ): AccountMergeResult {
        val manual = debtDao.getDebtById(manualDebtId)
            ?: error("Card or loan to merge not found")
        val sfinAcc = accountGoalDao.getBankAccountById(simpleFinAccountId)
            ?: error("SimpleFIN account not found")

        // Convert manual debt transactions into bank account transactions on sfinAcc (SimpleFIN externalIds win via IGNORE)
        reclassifier.value.migrateDebtTransactionsToBankAccount(fromDebtId = manual.id, toAccountId = sfinAcc.id)
        reclassifier.value.relinkItemsFromDebtToBankAccount(fromDebtId = manual.id, toAccountId = sfinAcc.id)

        val merged = sfinAcc.copy(
            notes = sfinAcc.notes.ifBlank { manual.notes },
            availableBalanceCents = sfinAcc.availableBalanceCents ?: manual.availableCreditCents,
            holdingsJson = sfinAcc.holdingsJson.ifBlank { manual.holdingsJson }
        )
        accountGoalDao.updateBankAccount(merged)
        debtDao.deleteDebt(manual)

        if (manual.priorityRank > 0) {
            DebtPriorityManager.normalizeRankUpdates(debtDao.getAllDebtsOnce())
                .forEach { debtDao.updateDebt(it) }
        }

        return AccountMergeResult(
            mergedName = merged.name,
            mergedKind = MergeTargetKind.BANK_ACCOUNT,
            mergedId = merged.id,
            mergedExistingDuplicate = true
        )
    }
}
