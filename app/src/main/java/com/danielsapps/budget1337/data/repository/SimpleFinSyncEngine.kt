package com.danielsapps.budget1337.data.repository

import com.danielsapps.budget1337.data.local.AccountGoalDao
import com.danielsapps.budget1337.data.local.AccountTransactionEntity
import com.danielsapps.budget1337.data.local.BudgetDatabase
import com.danielsapps.budget1337.data.local.DebtDao
import com.danielsapps.budget1337.data.local.DebtTransactionEntity
import com.danielsapps.budget1337.data.local.OccurrenceRecordEntity
import com.danielsapps.budget1337.data.local.ScheduleDao
import com.danielsapps.budget1337.data.local.TransactionHistoryDao
import com.danielsapps.budget1337.data.model.AccountTransactionType
import com.danielsapps.budget1337.data.model.DebtAccountType
import com.danielsapps.budget1337.data.model.DebtTransactionType
import com.danielsapps.budget1337.domain.RecurrenceCalculator
import com.danielsapps.budget1337.sync.SimpleFinAccountSet
import com.danielsapps.budget1337.sync.SimpleFinClient
import com.danielsapps.budget1337.sync.SimpleFinMapper
import com.danielsapps.budget1337.sync.SimpleFinSyncSummary
import com.danielsapps.budget1337.sync.SimpleFinTransaction
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.abs
import kotlin.math.max

/**
 * Cold-path engine for SimpleFIN Bridge synchronization and high-volume chunked
 * transaction ingestion. Instantiated lazily by [BudgetRepository].
 */
internal class SimpleFinSyncEngine(
    private val accountGoalDao: AccountGoalDao,
    private val debtDao: DebtDao,
    private val scheduleDao: ScheduleDao,
    private val txDao: TransactionHistoryDao,
    private val txRunner: BudgetTxRunner,
    private val ledger: OccurrenceLedgerEngine
) {
    constructor(
        database: BudgetDatabase,
        ledger: OccurrenceLedgerEngine
    ) : this(
        accountGoalDao = database.accountGoalDao(),
        debtDao = database.debtDao(),
        scheduleDao = database.scheduleDao(),
        txDao = database.transactionHistoryDao(),
        txRunner = RoomTxRunner(database),
        ledger = ledger
    )

    companion object {
        private const val SQLITE_IN_CLAUSE_CHUNK = 400
        private const val BULK_INSERT_CHUNK = 500
    }

    /**
     * Merged high-volume transaction ingestion loop shared by bank accounts and debts.
     */
    private suspend fun <T> persistSyncedTransactionsBatch(
        transactions: List<SimpleFinTransaction>,
        syncTimestampMillis: Long,
        zoneId: ZoneId,
        clearPending: suspend () -> Unit,
        buildEntity: (tx: SimpleFinTransaction, txAmountCents: Long, txDateEpochDay: Long, note: String) -> T,
        insertBatchIgnore: suspend (List<T>) -> List<Long>
    ): Int {
        if (transactions.isEmpty()) return 0

        clearPending()

        val seenIds = HashSet<String>(transactions.size)
        val toInsert = transactions.mapNotNull { tx ->
            if (tx.id.isBlank() || !seenIds.add(tx.id)) return@mapNotNull null
            val txAmt = SimpleFinClient.parseAmountToCents(tx.amount)
            val epochSec = tx.posted.takeIf { it > 0L } ?: tx.transactedAt ?: (syncTimestampMillis / 1000L)
            val txDateEpochDay = Instant.ofEpochSecond(epochSec).atZone(zoneId).toLocalDate().toEpochDay()
            val note = tx.payee?.takeIf { it.isNotBlank() } ?: tx.description.ifBlank { "SimpleFIN item" }
            buildEntity(tx, txAmt, txDateEpochDay, note)
        }
        if (toInsert.isEmpty()) return 0

        var insertedCount = 0
        toInsert.chunked(BULK_INSERT_CHUNK).forEach { batch ->
            val ids = insertBatchIgnore(batch)
            insertedCount += ids.count { it != -1L }
        }
        return insertedCount
    }

    suspend fun persistSimpleFinTransactionsForAccount(
        accountId: Long,
        transactions: List<SimpleFinTransaction>,
        currentBalanceCents: Long,
        syncTimestampMillis: Long,
        zoneId: ZoneId
    ): Int = persistSyncedTransactionsBatch(
        transactions = transactions,
        syncTimestampMillis = syncTimestampMillis,
        zoneId = zoneId,
        clearPending = { txDao.deletePendingSyncedAccountTransactions(accountId) },
        buildEntity = { tx, txAmt, txDateEpochDay, note ->
            AccountTransactionEntity(
                accountId = accountId,
                type = if (txAmt >= 0L) AccountTransactionType.INCOME_DEPOSIT else AccountTransactionType.BILL_PAYMENT,
                amountCents = txAmt,
                balanceAfterCents = currentBalanceCents,
                dateEpochDay = txDateEpochDay,
                note = note,
                externalTransactionId = tx.id,
                isPending = tx.pending,
                rawDescription = tx.description
            )
        },
        insertBatchIgnore = { batch -> txDao.insertAccountTransactionsIgnore(batch) }
    )

    suspend fun persistSimpleFinTransactionsForDebt(
        debtId: Long,
        transactions: List<SimpleFinTransaction>,
        currentDebtBalanceCents: Long,
        syncTimestampMillis: Long,
        zoneId: ZoneId
    ): Int = persistSyncedTransactionsBatch(
        transactions = transactions,
        syncTimestampMillis = syncTimestampMillis,
        zoneId = zoneId,
        clearPending = { txDao.deletePendingSyncedDebtTransactions(debtId) },
        buildEntity = { tx, txAmt, txDateEpochDay, note ->
            // SimpleFIN card payments are positive; charges are negative.
            // DebtTransactionEntity stores payments as negative and charges as positive.
            val debtSignedDelta = -txAmt
            DebtTransactionEntity(
                debtId = debtId,
                type = if (debtSignedDelta < 0L) DebtTransactionType.PAYMENT else DebtTransactionType.MANUAL_ADJUSTMENT,
                amountCents = debtSignedDelta,
                balanceAfterCents = currentDebtBalanceCents,
                dateEpochDay = txDateEpochDay,
                note = note,
                externalTransactionId = tx.id,
                isPending = tx.pending,
                rawDescription = tx.description
            )
        },
        insertBatchIgnore = { batch -> txDao.insertDebtTransactionsIgnore(batch) }
    )

    suspend fun syncSimpleFinAccountSet(
        accountSet: SimpleFinAccountSet,
        matchPostedTransactions: Boolean,
        syncTimestampMillis: Long = System.currentTimeMillis(),
        today: LocalDate = LocalDate.now(),
        zoneId: ZoneId = ZoneId.systemDefault()
    ): SimpleFinSyncSummary {
        var accountsUpdated = 0
        var debtsUpdated = 0
        var transactionsLogged = 0
        var occurrencesMatched = 0
        var unlinkedAccountsAvailable = 0

        txRunner.run {
            val linkedAccountIdBySfin = mutableMapOf<String, Long>()
            val linkedDebtIdBySfin = mutableMapOf<String, Long>()

            for (sfAcc in accountSet.accounts) {
                if (sfAcc.id.isBlank()) continue
                val parsedBalance = SimpleFinClient.parseAmountToCents(sfAcc.balance)
                val parsedAvailable = SimpleFinClient.parseOptionalAmountToCents(sfAcc.availableBalance)
                val encodedHoldings = SimpleFinClient.encodeHoldingsJson(sfAcc.holdings)

                val localAcc = accountGoalDao.getBankAccountBySimpleFinId(sfAcc.id)
                if (localAcc != null) {
                    linkedAccountIdBySfin[sfAcc.id] = localAcc.id
                    accountGoalDao.updateBankAccount(
                        localAcc.copy(
                            balanceCents = parsedBalance,
                            availableBalanceCents = parsedAvailable ?: localAcc.availableBalanceCents,
                            holdingsJson = if (sfAcc.holdings.isNotEmpty()) encodedHoldings else localAcc.holdingsJson,
                            lastSimpleFinSyncEpochMillis = syncTimestampMillis
                        )
                    )
                    accountsUpdated++

                    transactionsLogged += persistSimpleFinTransactionsForAccount(
                        accountId = localAcc.id,
                        transactions = sfAcc.transactions,
                        currentBalanceCents = parsedBalance,
                        syncTimestampMillis = syncTimestampMillis,
                        zoneId = zoneId
                    )
                    continue
                }

                val localDebt = debtDao.getDebtBySimpleFinId(sfAcc.id)
                if (localDebt != null) {
                    linkedDebtIdBySfin[sfAcc.id] = localDebt.id
                    val positiveDebtBal = abs(parsedBalance)
                    val resolvedOriginal = if (localDebt.debtType == DebtAccountType.CREDIT_CARD) {
                        0L
                    } else {
                        max(localDebt.originalBalanceCents, positiveDebtBal)
                    }
                    debtDao.updateDebt(
                        localDebt.copy(
                            currentBalanceCents = positiveDebtBal,
                            originalBalanceCents = resolvedOriginal,
                            autoIncrementMonthlyInterest = false,
                            availableCreditCents = parsedAvailable ?: localDebt.availableCreditCents,
                            holdingsJson = if (sfAcc.holdings.isNotEmpty()) encodedHoldings else localDebt.holdingsJson,
                            lastSimpleFinSyncEpochMillis = syncTimestampMillis
                        )
                    )
                    debtsUpdated++

                    transactionsLogged += persistSimpleFinTransactionsForDebt(
                        debtId = localDebt.id,
                        transactions = sfAcc.transactions,
                        currentDebtBalanceCents = positiveDebtBal,
                        syncTimestampMillis = syncTimestampMillis,
                        zoneId = zoneId
                    )
                    if (positiveDebtBal <= 0L) {
                        ledger.cleanupZeroBalancePromosForDebt(localDebt.id)
                    }
                } else {
                    unlinkedAccountsAvailable++
                }
            }

            if (matchPostedTransactions && (linkedAccountIdBySfin.isNotEmpty() || linkedDebtIdBySfin.isNotEmpty())) {
                val allItems = scheduleDao.getAllBudgetItemsOnce()
                val windowRecords = scheduleDao.getOccurrencesInWindow(today.minusDays(60).toEpochDay())
                val candidateExternalIds = accountSet.accounts
                    .asSequence()
                    .flatMap { it.transactions.asSequence() }
                    .map { it.id }
                    .filter { it.isNotBlank() }
                    .distinct()
                    .toList()
                val alreadyMatchedTxIds = mutableSetOf<String>()
                windowRecords.mapNotNullTo(alreadyMatchedTxIds) { it.externalTransactionId }
                candidateExternalIds.chunked(SQLITE_IN_CLAUSE_CHUNK).forEach { chunk ->
                    alreadyMatchedTxIds.addAll(scheduleDao.getExistingOccurrenceExternalIds(chunk))
                }
                val zeroBalanceDebtIds = debtDao.getAllDebtsOnce()
                    .asSequence()
                    .filter { it.currentBalanceCents <= 0L }
                    .map { it.id }
                    .toSet()
                val zeroBalancePromoIds = debtDao.getAllDebtPromosOnce()
                    .asSequence()
                    .filter { it.currentBalanceCents <= 0L }
                    .map { it.id }
                    .toSet()

                val windowOccurrences = RecurrenceCalculator.generateOccurrencesForRange(
                    items = allItems,
                    records = windowRecords,
                    rangeStart = today.minusDays(45),
                    rangeEnd = today.plusDays(7),
                    zeroBalanceDebtIds = zeroBalanceDebtIds,
                    zeroBalancePromoIds = zeroBalancePromoIds
                ).filter { !it.isCompleted }

                val matches = SimpleFinMapper.findTransactionMatches(
                    accountSet = accountSet,
                    unpaidOccurrences = windowOccurrences,
                    linkedAccountIdBySimpleFinId = linkedAccountIdBySfin,
                    linkedDebtIdBySimpleFinId = linkedDebtIdBySfin,
                    alreadyMatchedExternalTxIds = alreadyMatchedTxIds,
                    zoneId = zoneId
                )

                val syncedAccountIds = linkedAccountIdBySfin.values.toSet()
                val syncedDebtIds = linkedDebtIdBySfin.values.toSet()

                for (match in matches) {
                    val occ = match.occurrence
                    if (scheduleDao.getOccurrenceByExternalId(match.transaction.id) != null) continue
                    val existing = scheduleDao.getOccurrence(occ.item.id, occ.scheduledDate.toEpochDay())
                    if (existing != null && (existing.isCompleted || existing.isSkipped)) continue

                    val applied = ledger.applyOccurrenceCompletionSideEffects(
                        item = occ.item,
                        amountAbsCents = match.transactionAmountCents,
                        effectiveDate = match.transactionDate,
                        debtNotePrefix = "SimpleFIN matched: ",
                        accountNote = "SimpleFIN matched: ${occ.item.title}",
                        externalDebtTxId = "occ_${match.transaction.id}",
                        skipAccountIds = syncedAccountIds,
                        skipDebtIds = syncedDebtIds
                    )

                    val record = OccurrenceRecordEntity(
                        id = existing?.id ?: 0L,
                        budgetItemId = occ.item.id,
                        scheduledDateEpochDay = occ.scheduledDate.toEpochDay(),
                        actualAmountCents = match.transactionAmountCents,
                        isCompleted = true,
                        completedAtEpochMillis = syncTimestampMillis,
                        isSkipped = false,
                        linkedDebtTransactionId = applied.debtTransactionId,
                        linkedAccountTransactionId = applied.accountTransactionId,
                        externalTransactionId = match.transaction.id,
                        overrideDateEpochDay = existing?.overrideDateEpochDay,
                        minPaycheckDateEpochDay = existing?.minPaycheckDateEpochDay,
                        note = existing?.note.orEmpty()
                    )
                    if (existing == null) scheduleDao.insertOccurrence(record) else scheduleDao.updateOccurrence(record)
                    if (occ.item.linkedDebtId != null) {
                        ledger.cleanupZeroBalancePromosForDebt(occ.item.linkedDebtId)
                    }
                    occurrencesMatched++
                }
            }
        }

        return SimpleFinSyncSummary(
            accountsUpdated = accountsUpdated,
            debtsUpdated = debtsUpdated,
            transactionsLogged = transactionsLogged,
            occurrencesMatched = occurrencesMatched,
            unlinkedAccountsAvailable = unlinkedAccountsAvailable,
            providerErrors = accountSet.allErrors
        )
    }
}
