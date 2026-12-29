package com.danielsapps.budget1337.data.repository

import com.danielsapps.budget1337.data.local.AccountGoalDao
import com.danielsapps.budget1337.data.local.AccountTransactionEntity
import com.danielsapps.budget1337.data.local.BankAccountEntity
import com.danielsapps.budget1337.data.local.BudgetDatabase
import com.danielsapps.budget1337.data.local.BudgetItemEntity
import com.danielsapps.budget1337.data.local.DebtDao
import com.danielsapps.budget1337.data.local.DebtEntity
import com.danielsapps.budget1337.data.local.DebtPromoEntity
import com.danielsapps.budget1337.data.local.DebtTransactionEntity
import com.danielsapps.budget1337.data.local.OccurrenceRecordEntity
import com.danielsapps.budget1337.data.local.SavingsGoalEntity
import com.danielsapps.budget1337.data.local.ScheduleDao
import com.danielsapps.budget1337.data.local.TransactionHistoryDao
import com.danielsapps.budget1337.data.model.AccountTransactionType
import com.danielsapps.budget1337.data.model.DebtAccountType
import com.danielsapps.budget1337.data.model.ItemKind
import com.danielsapps.budget1337.data.model.MonthlyScheduleMode
import com.danielsapps.budget1337.data.model.RecurrenceFrequency
import com.danielsapps.budget1337.domain.DebtInterestEngine
import com.danielsapps.budget1337.domain.DebtPriorityManager
import com.danielsapps.budget1337.domain.Formatters
import com.danielsapps.budget1337.domain.RecurrenceCalculator
import com.danielsapps.budget1337.export.ConflictResolutionMode
import com.danielsapps.budget1337.export.ImportCommitSummary
import com.danielsapps.budget1337.export.ImportReviewDraft
import com.danielsapps.budget1337.export.ImportSourceType
import com.danielsapps.budget1337.export.MergeTargetKind
import com.danielsapps.budget1337.sync.SimpleFinClient
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.max

data class RestoreSummary(
    val bankAccounts: Int,
    val debts: Int,
    val debtPromos: Int,
    val savingsGoals: Int,
    val budgetItems: Int,
    val occurrences: Int,
    val accountTransactions: Int,
    val debtTransactions: Int
)

/**
 * Cold-path engine handling unified import review commits (CSV/XLSX, .bak merge,
 * SimpleFIN account discovery), lightweight metadata snapshots, and chunked full
 * backup/restore streaming. Instantiated lazily by [BudgetRepository].
 */
internal class ImportAndBackupEngine(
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

    companion object {
        private const val BULK_INSERT_CHUNK = 500
        private const val CURSOR_SAFE_PAGE_SIZE = 1_000
    }

    suspend fun applyImportDraft(
        draft: ImportReviewDraft,
        today: LocalDate = LocalDate.now(),
        zoneId: ZoneId = ZoneId.systemDefault()
    ): ImportCommitSummary {
        var itemsAdded = 0
        var itemsUpdated = 0
        var debtsAdded = 0
        var debtsUpdated = 0
        var promosAdded = 0
        var promosUpdated = 0
        var accountsAdded = 0
        var accountsUpdated = 0
        var goalsAdded = 0
        var goalsUpdated = 0

        txRunner.run {
            val nowMs = System.currentTimeMillis()
            val accountIdByNormName = accountGoalDao.getAllBankAccountsOnce()
                .associate { Formatters.normalizeName(it.name) to it.id }
                .toMutableMap()
            val accountIdByBackupId = mutableMapOf<Long, Long>()

            // 1. Bank Accounts (enforcing single isDefaultForBills & simpleFinAccountId uniqueness)
            for (accDraft in draft.accounts.filter { it.selected && it.isValid }) {
                val normSfinId = accDraft.simpleFinAccountId?.trim()?.takeIf { it.isNotEmpty() }
                val shouldOverwrite = accDraft.hasConflict && accDraft.conflictResolution == ConflictResolutionMode.OVERWRITE_EXISTING
                val isCrossTypeDebtMerge = shouldOverwrite && accDraft.conflictExistingKind == MergeTargetKind.DEBT
                var existing = if (shouldOverwrite && !isCrossTypeDebtMerge) {
                    accDraft.conflictExistingId?.let { accountGoalDao.getBankAccountById(it) }
                } else {
                    null
                }
                if (isCrossTypeDebtMerge && accDraft.conflictExistingId != null) {
                    val existingDebt = debtDao.getDebtById(accDraft.conflictExistingId)
                    if (existingDebt != null) {
                        val convertedId = reclassifier.value.convertDebtToBankAccount(
                            debtId = existingDebt.id,
                            accountType = accDraft.type,
                            isDefaultForBills = accDraft.isDefaultForBills,
                            nameOverride = accDraft.name.trim(),
                            balanceCentsOverride = accDraft.balanceCents,
                            notesOverride = accDraft.notes.trim()
                        )
                        existing = accountGoalDao.getBankAccountById(convertedId)
                    }
                }
                // Deduplicate by simpleFinAccountId even if the user selected Keep Separate or imported from backup
                if (existing == null && normSfinId != null) {
                    existing = accountGoalDao.getBankAccountBySimpleFinId(normSfinId)
                        ?: debtDao.getDebtBySimpleFinId(normSfinId)?.let { existingDebt ->
                            val convertedId = reclassifier.value.convertDebtToBankAccount(
                                debtId = existingDebt.id,
                                accountType = accDraft.type,
                                isDefaultForBills = accDraft.isDefaultForBills,
                                nameOverride = accDraft.name.trim(),
                                balanceCentsOverride = accDraft.balanceCents,
                                notesOverride = accDraft.notes.trim()
                            )
                            accountGoalDao.getBankAccountById(convertedId)
                        }
                }
                val importedSfinTxs = if (accDraft.simpleFinTransactionsJson.isNotBlank()) {
                    SimpleFinClient.decodeTransactionsJson(accDraft.simpleFinTransactionsJson)
                } else {
                    emptyList()
                }
                val wantsDefault = accDraft.type.canBeBillDefault && accDraft.isDefaultForBills
                if (wantsDefault) {
                    accountGoalDao.clearOtherDefaultForBills(existing?.id ?: 0L)
                }

                val finalId = if (existing != null) {
                    val resolvedSfinId = normSfinId ?: existing.simpleFinAccountId
                    val updated = existing.copy(
                        name = accDraft.name.trim(),
                        type = accDraft.type,
                        balanceCents = accDraft.balanceCents,
                        isDefaultForBills = wantsDefault,
                        notes = accDraft.notes.trim().ifBlank { existing.notes },
                        simpleFinAccountId = resolvedSfinId,
                        lastSimpleFinSyncEpochMillis = if (normSfinId != null) nowMs else existing.lastSimpleFinSyncEpochMillis,
                        availableBalanceCents = accDraft.availableBalanceCents ?: existing.availableBalanceCents,
                        holdingsJson = accDraft.holdingsJson.ifBlank { existing.holdingsJson }
                    )
                    accountGoalDao.updateBankAccount(updated)
                    accountsUpdated++
                    existing.id
                } else {
                    val insertedId = accountGoalDao.insertBankAccount(
                        BankAccountEntity(
                            name = accDraft.name.trim(),
                            type = accDraft.type,
                            balanceCents = accDraft.balanceCents,
                            isDefaultForBills = wantsDefault,
                            notes = accDraft.notes.trim(),
                            simpleFinAccountId = normSfinId,
                            lastSimpleFinSyncEpochMillis = if (normSfinId != null) nowMs else null,
                            availableBalanceCents = accDraft.availableBalanceCents,
                            holdingsJson = accDraft.holdingsJson
                        )
                    )
                    if (accDraft.balanceCents != 0L && importedSfinTxs.isEmpty() && normSfinId == null) {
                        txDao.insertAccountTransaction(
                            AccountTransactionEntity(
                                accountId = insertedId,
                                type = AccountTransactionType.MANUAL_ADJUSTMENT,
                                amountCents = accDraft.balanceCents,
                                balanceAfterCents = accDraft.balanceCents,
                                dateEpochDay = today.toEpochDay(),
                                note = "Imported (${draft.sourceType.displayName})"
                            )
                        )
                    }
                    accountsAdded++
                    insertedId
                }

                if (importedSfinTxs.isNotEmpty()) {
                    simpleFinSyncEngine.value.persistSimpleFinTransactionsForAccount(
                        accountId = finalId,
                        transactions = importedSfinTxs,
                        currentBalanceCents = accDraft.balanceCents,
                        syncTimestampMillis = nowMs,
                        zoneId = zoneId
                    )
                }

                accountIdByNormName[Formatters.normalizeName(accDraft.name)] = finalId
                accDraft.sourceBackupAccountId?.let { accountIdByBackupId[it] = finalId }
            }

            // 2. Debts (enforcing simpleFinAccountId uniqueness and disabling auto-interest on SimpleFIN debts)
            val debtIdByNormName = debtDao.getAllDebtsOnce()
                .associate { Formatters.normalizeName(it.name) to it.id }
                .toMutableMap()
            val debtIdByBackupId = mutableMapOf<Long, Long>()

            for (debtDraft in draft.debts.filter { it.selected && it.isValid }) {
                val normSfinId = debtDraft.simpleFinAccountId?.trim()?.takeIf { it.isNotEmpty() }
                val shouldOverwrite = debtDraft.hasConflict && debtDraft.conflictResolution == ConflictResolutionMode.OVERWRITE_EXISTING
                val isCrossTypeBankMerge = shouldOverwrite && debtDraft.conflictExistingKind == MergeTargetKind.BANK_ACCOUNT
                var existing = if (shouldOverwrite && !isCrossTypeBankMerge) {
                    debtDraft.conflictExistingId?.let { debtDao.getDebtById(it) }
                } else {
                    null
                }
                if (isCrossTypeBankMerge && debtDraft.conflictExistingId != null) {
                    val existingAcc = accountGoalDao.getBankAccountById(debtDraft.conflictExistingId)
                    if (existingAcc != null) {
                        val convertedId = reclassifier.value.convertBankAccountToDebt(
                            accountId = existingAcc.id,
                            debtType = debtDraft.debtType,
                            aprBasisPoints = debtDraft.aprBasisPoints,
                            minimumPaymentCents = debtDraft.minimumPaymentCents,
                            dueDayOfMonth = debtDraft.dueDayOfMonth.coerceIn(1, 31),
                            autoIncrementMonthlyInterest = false,
                            interestDayOfMonth = debtDraft.interestDayOfMonth.coerceIn(1, 28),
                            nameOverride = debtDraft.name.trim(),
                            balanceCentsOverride = debtDraft.currentBalanceCents,
                            notesOverride = debtDraft.notes.trim()
                        )
                        existing = debtDao.getDebtById(convertedId)
                    }
                }
                if (existing == null && normSfinId != null) {
                    existing = debtDao.getDebtBySimpleFinId(normSfinId)
                        ?: accountGoalDao.getBankAccountBySimpleFinId(normSfinId)?.let { existingAcc ->
                            val convertedId = reclassifier.value.convertBankAccountToDebt(
                                accountId = existingAcc.id,
                                debtType = debtDraft.debtType,
                                aprBasisPoints = debtDraft.aprBasisPoints,
                                minimumPaymentCents = debtDraft.minimumPaymentCents,
                                dueDayOfMonth = debtDraft.dueDayOfMonth.coerceIn(1, 31),
                                autoIncrementMonthlyInterest = false,
                                interestDayOfMonth = debtDraft.interestDayOfMonth.coerceIn(1, 28),
                                nameOverride = debtDraft.name.trim(),
                                balanceCentsOverride = debtDraft.currentBalanceCents,
                                notesOverride = debtDraft.notes.trim()
                            )
                            debtDao.getDebtById(convertedId)
                        }
                }
                val importedSfinTxs = if (debtDraft.simpleFinTransactionsJson.isNotBlank()) {
                    SimpleFinClient.decodeTransactionsJson(debtDraft.simpleFinTransactionsJson)
                } else {
                    emptyList()
                }

                val resolvedOriginal = if (debtDraft.debtType == DebtAccountType.CREDIT_CARD) {
                    0L
                } else {
                    max(debtDraft.originalBalanceCents, debtDraft.currentBalanceCents)
                }

                val finalId = if (existing != null) {
                    val resolvedSfinId = normSfinId ?: existing.simpleFinAccountId?.trim()?.takeIf { it.isNotEmpty() }
                    val updated = existing.copy(
                        name = debtDraft.name.trim(),
                        debtType = debtDraft.debtType,
                        currentBalanceCents = debtDraft.currentBalanceCents,
                        originalBalanceCents = resolvedOriginal,
                        aprBasisPoints = debtDraft.aprBasisPoints,
                        minimumPaymentCents = debtDraft.minimumPaymentCents,
                        dueDayOfMonth = debtDraft.dueDayOfMonth.coerceIn(1, 31),
                        autoIncrementMonthlyInterest = if (resolvedSfinId != null) false else debtDraft.autoIncrementMonthlyInterest,
                        interestDayOfMonth = debtDraft.interestDayOfMonth.coerceIn(1, 28),
                        lastInterestAppliedYearMonth = debtDraft.lastInterestAppliedYearMonth ?: existing.lastInterestAppliedYearMonth,
                        notes = debtDraft.notes.trim().ifBlank { existing.notes },
                        simpleFinAccountId = resolvedSfinId,
                        lastSimpleFinSyncEpochMillis = if (normSfinId != null) nowMs else existing.lastSimpleFinSyncEpochMillis,
                        availableCreditCents = debtDraft.availableCreditCents ?: existing.availableCreditCents,
                        holdingsJson = debtDraft.holdingsJson.ifBlank { existing.holdingsJson },
                        priorityRank = if (debtDraft.priorityRank > 0) debtDraft.priorityRank else existing.priorityRank
                    )
                    debtDao.updateDebt(updated)
                    debtsUpdated++
                    existing.id
                } else {
                    val insertedId = debtDao.insertDebt(
                        DebtEntity(
                            name = debtDraft.name.trim(),
                            debtType = debtDraft.debtType,
                            currentBalanceCents = debtDraft.currentBalanceCents,
                            originalBalanceCents = resolvedOriginal,
                            aprBasisPoints = debtDraft.aprBasisPoints,
                            minimumPaymentCents = debtDraft.minimumPaymentCents,
                            dueDayOfMonth = debtDraft.dueDayOfMonth.coerceIn(1, 31),
                            autoIncrementMonthlyInterest = if (normSfinId != null) false else debtDraft.autoIncrementMonthlyInterest,
                            interestDayOfMonth = debtDraft.interestDayOfMonth.coerceIn(1, 28),
                            lastInterestAppliedYearMonth = debtDraft.lastInterestAppliedYearMonth,
                            notes = debtDraft.notes.trim(),
                            simpleFinAccountId = normSfinId,
                            lastSimpleFinSyncEpochMillis = if (normSfinId != null) nowMs else null,
                            availableCreditCents = debtDraft.availableCreditCents,
                            holdingsJson = debtDraft.holdingsJson,
                            priorityRank = debtDraft.priorityRank.coerceAtLeast(0)
                        )
                    )
                    debtsAdded++
                    insertedId
                }

                if (importedSfinTxs.isNotEmpty()) {
                    simpleFinSyncEngine.value.persistSimpleFinTransactionsForDebt(
                        debtId = finalId,
                        transactions = importedSfinTxs,
                        currentDebtBalanceCents = debtDraft.currentBalanceCents,
                        syncTimestampMillis = nowMs,
                        zoneId = zoneId
                    )
                }
                if (debtDraft.currentBalanceCents <= 0L) {
                    ledger.cleanupZeroBalancePromosForDebt(finalId)
                }

                debtIdByNormName[Formatters.normalizeName(debtDraft.name)] = finalId
                debtDraft.sourceBackupDebtId?.let { debtIdByBackupId[it] = finalId }
            }

            // 3. Special Financing (0% Promo Sub-Debts)
            val promoIdByKey = mutableMapOf<String, Long>()
            val promoIdByBackupId = mutableMapOf<Long, Long>()
            val existingDebtNameById = debtDao.getAllDebtsOnce().associate { it.id to Formatters.normalizeName(it.name) }
            for (existingPromo in debtDao.getAllDebtPromosOnce()) {
                val parentNorm = existingDebtNameById[existingPromo.debtId].orEmpty()
                promoIdByKey["$parentNorm|${Formatters.normalizeName(existingPromo.name)}"] = existingPromo.id
            }

            val autoBudgetPromoPairs = mutableListOf<Pair<DebtPromoEntity, DebtEntity>>()
            for (promoDraft in draft.promos.filter { it.selected && it.isValid }) {
                val parentNorm = Formatters.normalizeName(promoDraft.parentDebtName)
                val parentDebtId = promoDraft.sourceBackupDebtId?.let { debtIdByBackupId[it] }
                    ?: debtIdByNormName[parentNorm]
                    ?: run {
                        val createdParentId = debtDao.insertDebt(
                            DebtEntity(
                                name = promoDraft.parentDebtName.trim(),
                                currentBalanceCents = promoDraft.currentBalanceCents,
                                originalBalanceCents = max(promoDraft.originalBalanceCents, promoDraft.currentBalanceCents),
                                aprBasisPoints = 0
                            )
                        )
                        debtIdByNormName[parentNorm] = createdParentId
                        debtsAdded++
                        createdParentId
                    }

                val shouldOverwrite = promoDraft.hasConflict && promoDraft.conflictResolution == ConflictResolutionMode.OVERWRITE_EXISTING
                val existing = if (shouldOverwrite) promoDraft.conflictExistingId?.let { debtDao.getDebtPromoById(it) } else null
                val parentDebtForPromo = debtDao.getDebtById(parentDebtId)
                if (promoDraft.currentBalanceCents <= 0L || (parentDebtForPromo != null && parentDebtForPromo.currentBalanceCents <= 0L)) {
                    if (existing != null) {
                        ledger.removePromoAndLinkedSchedule(existing)
                    }
                    continue
                }
                val finalPromoId = if (existing != null) {
                    val updated = existing.copy(
                        debtId = parentDebtId,
                        name = promoDraft.name.trim(),
                        currentBalanceCents = promoDraft.currentBalanceCents,
                        originalBalanceCents = max(promoDraft.originalBalanceCents, promoDraft.currentBalanceCents),
                        promoAprBasisPoints = promoDraft.promoAprBasisPoints,
                        financingMonths = promoDraft.financingMonths.coerceAtLeast(1),
                        startDateEpochDay = promoDraft.startDateEpochDay,
                        promoEndDateEpochDay = promoDraft.promoEndDateEpochDay,
                        notes = promoDraft.notes.trim()
                    )
                    debtDao.updateDebtPromo(updated)
                    promosUpdated++
                    existing.id
                } else {
                    val inserted = DebtPromoEntity(
                        debtId = parentDebtId,
                        name = promoDraft.name.trim(),
                        currentBalanceCents = promoDraft.currentBalanceCents,
                        originalBalanceCents = max(promoDraft.originalBalanceCents, promoDraft.currentBalanceCents),
                        promoAprBasisPoints = promoDraft.promoAprBasisPoints,
                        financingMonths = promoDraft.financingMonths.coerceAtLeast(1),
                        startDateEpochDay = promoDraft.startDateEpochDay,
                        promoEndDateEpochDay = promoDraft.promoEndDateEpochDay,
                        notes = promoDraft.notes.trim()
                    )
                    val id = debtDao.insertDebtPromo(inserted)
                    promosAdded++
                    id
                }
                promoIdByKey["$parentNorm|${Formatters.normalizeName(promoDraft.name)}"] = finalPromoId
                promoDraft.sourceBackupPromoId?.let { promoIdByBackupId[it] = finalPromoId }

                if (promoDraft.autoBudgetMonthly && promoDraft.currentBalanceCents > 0L) {
                    val parentDebt = debtDao.getDebtById(parentDebtId)
                    val savedPromo = debtDao.getDebtPromoById(finalPromoId)
                    if (parentDebt != null && savedPromo != null) {
                        autoBudgetPromoPairs.add(savedPromo to parentDebt)
                    }
                }
            }

            // 4. Savings Goals
            for (goalDraft in draft.goals.filter { it.selected && it.isValid }) {
                val linkedAccId = goalDraft.sourceBackupAccountId?.let { accountIdByBackupId[it] }
                    ?: goalDraft.linkedAccountName.takeIf { it.isNotBlank() }?.let { accountIdByNormName[Formatters.normalizeName(it)] }
                val shouldOverwrite = goalDraft.hasConflict && goalDraft.conflictResolution == ConflictResolutionMode.OVERWRITE_EXISTING
                val existing = if (shouldOverwrite) goalDraft.conflictExistingId?.let { accountGoalDao.getSavingsGoalById(it) } else null
                val isCompleted = goalDraft.isCompleted ||
                    (goalDraft.targetAmountCents > 0L && goalDraft.savedAmountCents >= goalDraft.targetAmountCents)
                if (existing != null) {
                    accountGoalDao.updateSavingsGoal(
                        existing.copy(
                            name = goalDraft.name.trim(),
                            targetAmountCents = goalDraft.targetAmountCents,
                            savedAmountCents = goalDraft.savedAmountCents.coerceAtLeast(0L),
                            targetDateEpochDay = goalDraft.targetDateEpochDay,
                            linkedAccountId = linkedAccId ?: existing.linkedAccountId,
                            includeInPaycheckPlan = goalDraft.includeInPaycheckPlan,
                            isCompleted = isCompleted,
                            notes = goalDraft.notes.trim()
                        )
                    )
                    goalsUpdated++
                } else {
                    accountGoalDao.insertSavingsGoal(
                        SavingsGoalEntity(
                            name = goalDraft.name.trim(),
                            targetAmountCents = goalDraft.targetAmountCents,
                            savedAmountCents = goalDraft.savedAmountCents.coerceAtLeast(0L),
                            targetDateEpochDay = goalDraft.targetDateEpochDay,
                            linkedAccountId = linkedAccId,
                            includeInPaycheckPlan = goalDraft.includeInPaycheckPlan,
                            isCompleted = isCompleted,
                            notes = goalDraft.notes.trim()
                        )
                    )
                    goalsAdded++
                }
            }

            // 5. Budget Items
            val itemIdByBackupId = mutableMapOf<Long, Long>()
            for (itemDraft in draft.items.filter { it.selected && it.isValid }) {
                val linkedAccId = itemDraft.sourceBackupAccountId?.let { accountIdByBackupId[it] }
                    ?: itemDraft.linkedAccountName.takeIf { it.isNotBlank() }?.let { accountIdByNormName[Formatters.normalizeName(it)] }
                val linkedDebtId = itemDraft.sourceBackupDebtId?.let { debtIdByBackupId[it] }
                    ?: itemDraft.linkedDebtName.takeIf { it.isNotBlank() }?.let { debtIdByNormName[Formatters.normalizeName(it)] }
                val linkedPromoId = itemDraft.sourceBackupPromoId?.let { promoIdByBackupId[it] }
                    ?: itemDraft.linkedPromoName.takeIf { it.isNotBlank() }?.let { promoName ->
                        val promoNorm = Formatters.normalizeName(promoName)
                        promoIdByKey["${Formatters.normalizeName(itemDraft.linkedDebtName)}|$promoNorm"]
                            ?: promoIdByKey.entries.firstOrNull { it.key.endsWith("|$promoNorm") }?.value
                    }

                val shouldOverwrite = itemDraft.hasConflict && itemDraft.conflictResolution == ConflictResolutionMode.OVERWRITE_EXISTING
                val existing = if (shouldOverwrite) itemDraft.conflictExistingId?.let { scheduleDao.getBudgetItemById(it) } else null
                val finalItemId = if (existing != null) {
                    scheduleDao.updateBudgetItem(
                        existing.copy(
                            title = itemDraft.title.trim(),
                            amountCents = itemDraft.amountCents,
                            kind = itemDraft.kind,
                            category = itemDraft.category.trim(),
                            notes = itemDraft.notes.trim(),
                            isActive = itemDraft.isActive,
                            frequency = itemDraft.frequency,
                            interval = itemDraft.interval.coerceAtLeast(1),
                            scheduleMode = itemDraft.scheduleMode,
                            dayOfMonth = itemDraft.dayOfMonth.coerceIn(1, 31),
                            dayOfWeek = itemDraft.dayOfWeek.coerceIn(1, 7),
                            weekOrdinalsCsv = itemDraft.weekOrdinalsCsv.ifBlank { "1" },
                            monthOfYear = itemDraft.monthOfYear.coerceIn(1, 12),
                            startDateEpochDay = itemDraft.startDateEpochDay,
                            endDateEpochDay = itemDraft.endDateEpochDay,
                            linkedDebtId = linkedDebtId ?: existing.linkedDebtId,
                            linkedPromoId = linkedPromoId ?: existing.linkedPromoId,
                            autoApplyToDebtOnDue = itemDraft.autoApplyToDebtOnDue,
                            paycheckSplitCount = itemDraft.paycheckSplitCount,
                            linkedAccountId = linkedAccId ?: existing.linkedAccountId,
                            paybackSplitFrequency = itemDraft.paybackSplitFrequency,
                            paybackSplitCount = itemDraft.paybackSplitCount,
                            paybackStartDateEpochDay = itemDraft.paybackStartDateEpochDay
                        )
                    )
                    itemsUpdated++
                    existing.id
                } else {
                    val insertedId = scheduleDao.insertBudgetItem(
                        BudgetItemEntity(
                            title = itemDraft.title.trim(),
                            amountCents = itemDraft.amountCents,
                            kind = itemDraft.kind,
                            category = itemDraft.category.trim(),
                            notes = itemDraft.notes.trim(),
                            isActive = itemDraft.isActive,
                            frequency = itemDraft.frequency,
                            interval = itemDraft.interval.coerceAtLeast(1),
                            scheduleMode = itemDraft.scheduleMode,
                            dayOfMonth = itemDraft.dayOfMonth.coerceIn(1, 31),
                            dayOfWeek = itemDraft.dayOfWeek.coerceIn(1, 7),
                            weekOrdinalsCsv = itemDraft.weekOrdinalsCsv.ifBlank { "1" },
                            monthOfYear = itemDraft.monthOfYear.coerceIn(1, 12),
                            startDateEpochDay = itemDraft.startDateEpochDay,
                            endDateEpochDay = itemDraft.endDateEpochDay,
                            linkedDebtId = linkedDebtId,
                            linkedPromoId = linkedPromoId,
                            autoApplyToDebtOnDue = itemDraft.autoApplyToDebtOnDue,
                            paycheckSplitCount = itemDraft.paycheckSplitCount,
                            linkedAccountId = linkedAccId,
                            paybackSplitFrequency = itemDraft.paybackSplitFrequency,
                            paybackSplitCount = itemDraft.paybackSplitCount,
                            paybackStartDateEpochDay = itemDraft.paybackStartDateEpochDay
                        )
                    )
                    itemsAdded++
                    insertedId
                }

                val matchedExtId = itemDraft.matchedExternalTransactionId
                val matchedEpoch = itemDraft.matchedOccurrenceEpochDay
                if (!matchedExtId.isNullOrBlank() && matchedEpoch != null && scheduleDao.getOccurrenceByExternalId(matchedExtId) == null) {
                    val existingOcc = scheduleDao.getOccurrence(finalItemId, matchedEpoch)
                    if (existingOcc == null) {
                        scheduleDao.insertOccurrence(
                            OccurrenceRecordEntity(
                                budgetItemId = finalItemId,
                                scheduledDateEpochDay = matchedEpoch,
                                actualAmountCents = itemDraft.amountCents,
                                isCompleted = true,
                                completedAtEpochMillis = nowMs,
                                isSkipped = false,
                                externalTransactionId = matchedExtId
                            )
                        )
                    }
                }

                itemDraft.sourceBackupItemId?.let { itemIdByBackupId[it] = finalItemId }
            }

            // 6. Auto-create monthly budget items for imported 0% promos when requested and not already linked
            val allImportedAccounts = accountGoalDao.getAllBankAccountsOnce()
            val defaultCheckingId = allImportedAccounts.firstOrNull { it.isDefaultForBills }?.id
                ?: allImportedAccounts.firstOrNull { it.type.isSpendableCash }?.id
            for ((savedPromo, parentDebt) in autoBudgetPromoPairs) {
                if (scheduleDao.getBudgetItemsForPromo(savedPromo.id).isNotEmpty()) continue
                val summary = DebtInterestEngine.computePromoSummary(savedPromo, parentDebt, today = today)
                if (summary.requiredMonthlyPaymentCents > 0L) {
                    val dueDay = parentDebt.dueDayOfMonth.coerceIn(1, 31)
                    val firstDue = RecurrenceCalculator.nextDueDateForDayOfMonth(dueDay, today)
                    scheduleDao.insertBudgetItem(
                        BudgetItemEntity(
                            title = "${parentDebt.name} — ${savedPromo.name}",
                            amountCents = summary.requiredMonthlyPaymentCents,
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
                            linkedPromoId = savedPromo.id,
                            linkedAccountId = defaultCheckingId
                        )
                    )
                    itemsAdded++
                }
            }

            // 7. For .bak merge, batch-preload & batch-insert occurrence history without duplicating
            if (draft.sourceType == ImportSourceType.BACKUP_MERGE && draft.backupOccurrences.isNotEmpty()) {
                val mappedItemIds = itemIdByBackupId.values.distinct()
                val existingKeys = mutableSetOf<Pair<Long, Long>>()
                mappedItemIds.chunked(BULK_INSERT_CHUNK).forEach { idChunk ->
                    scheduleDao.getOccurrencesForBudgetItems(idChunk).forEach { occ ->
                        existingKeys.add(occ.budgetItemId to occ.scheduledDateEpochDay)
                    }
                }
                val occurrencesToInsert = mutableListOf<OccurrenceRecordEntity>()
                for (occ in draft.backupOccurrences) {
                    val mappedItemId = itemIdByBackupId[occ.budgetItemId] ?: continue
                    if (existingKeys.add(mappedItemId to occ.scheduledDateEpochDay)) {
                        occurrencesToInsert.add(
                            occ.copy(
                                id = 0L,
                                budgetItemId = mappedItemId,
                                linkedDebtTransactionId = null,
                                linkedAccountTransactionId = null
                            )
                        )
                    }
                }
                occurrencesToInsert.chunked(BULK_INSERT_CHUNK).forEach { batch ->
                    scheduleDao.insertOccurrences(batch)
                }
            }

            DebtPriorityManager.normalizeRankUpdates(debtDao.getAllDebtsOnce())
                .forEach { debtDao.updateDebt(it) }
        }

        return ImportCommitSummary(
            itemsAdded = itemsAdded,
            itemsUpdated = itemsUpdated,
            debtsAdded = debtsAdded,
            debtsUpdated = debtsUpdated,
            promosAdded = promosAdded,
            promosUpdated = promosUpdated,
            accountsAdded = accountsAdded,
            accountsUpdated = accountsUpdated,
            goalsAdded = goalsAdded,
            goalsUpdated = goalsUpdated
        )
    }

    private suspend fun loadAllOccurrencesChunked(): List<OccurrenceRecordEntity> {
        val all = mutableListOf<OccurrenceRecordEntity>()
        var lastId = 0L
        while (true) {
            val page = scheduleDao.getOccurrencesChunkAfter(lastId, CURSOR_SAFE_PAGE_SIZE)
            if (page.isEmpty()) break
            all.addAll(page)
            lastId = page.last().id
        }
        return all
    }

    private suspend fun loadAllGoalContributionsChunked(): List<com.danielsapps.budget1337.data.local.GoalContributionEntity> {
        val all = mutableListOf<com.danielsapps.budget1337.data.local.GoalContributionEntity>()
        var lastId = 0L
        while (true) {
            val page = accountGoalDao.getGoalContributionsChunkAfter(lastId, CURSOR_SAFE_PAGE_SIZE)
            if (page.isEmpty()) break
            all.addAll(page)
            lastId = page.last().id
        }
        return all
    }

    private suspend fun loadAllPaycheckDebtPaymentsChunked(): List<com.danielsapps.budget1337.data.local.PaycheckDebtPaymentEntity> {
        val all = mutableListOf<com.danielsapps.budget1337.data.local.PaycheckDebtPaymentEntity>()
        var lastId = 0L
        while (true) {
            val page = debtDao.getPaycheckDebtPaymentsChunkAfter(lastId, CURSOR_SAFE_PAGE_SIZE)
            if (page.isEmpty()) break
            all.addAll(page)
            lastId = page.last().id
        }
        return all
    }

    /**
     * Lightweight snapshot omitting high-volume bank/debt transaction ledgers.
     * Used by imports, SimpleFIN discovery, and monthly XLSX/CSV/PDF report exports.
     */
    suspend fun exportMetadataSnapshot(): BackupSnapshot {
        return txRunner.run {
            BackupSnapshot(
                bankAccounts = accountGoalDao.getAllBankAccountsOnce(),
                accountTransactions = emptyList(),
                savingsGoals = accountGoalDao.getAllSavingsGoalsOnce(),
                goalContributions = loadAllGoalContributionsChunked(),
                debts = debtDao.getAllDebtsOnce(),
                debtPromos = debtDao.getAllDebtPromosOnce(),
                budgetItems = scheduleDao.getAllBudgetItemsOnce(),
                occurrences = loadAllOccurrencesChunked(),
                debtTransactions = emptyList(),
                paycheckDebtPayments = loadAllPaycheckDebtPaymentsChunked()
            )
        }
    }

    /**
     * Full CursorWindow-safe backup snapshot including all account and debt transaction history.
     * Reserved strictly for `.bak` full backup export.
     */
    suspend fun exportSnapshot(): BackupSnapshot {
        return txRunner.run {
            val allAccTxs = mutableListOf<AccountTransactionEntity>()
            var lastAccTxId = 0L
            while (true) {
                val page = txDao.getAccountTransactionsChunkAfter(lastAccTxId, CURSOR_SAFE_PAGE_SIZE)
                if (page.isEmpty()) break
                allAccTxs.addAll(page)
                lastAccTxId = page.last().id
            }

            val allDebtTxs = mutableListOf<DebtTransactionEntity>()
            var lastDebtTxId = 0L
            while (true) {
                val page = txDao.getDebtTransactionsChunkAfter(lastDebtTxId, CURSOR_SAFE_PAGE_SIZE)
                if (page.isEmpty()) break
                allDebtTxs.addAll(page)
                lastDebtTxId = page.last().id
            }

            BackupSnapshot(
                bankAccounts = accountGoalDao.getAllBankAccountsOnce(),
                accountTransactions = allAccTxs,
                savingsGoals = accountGoalDao.getAllSavingsGoalsOnce(),
                goalContributions = loadAllGoalContributionsChunked(),
                debts = debtDao.getAllDebtsOnce(),
                debtPromos = debtDao.getAllDebtPromosOnce(),
                budgetItems = scheduleDao.getAllBudgetItemsOnce(),
                occurrences = loadAllOccurrencesChunked(),
                debtTransactions = allDebtTxs,
                paycheckDebtPayments = loadAllPaycheckDebtPaymentsChunked()
            )
        }
    }

    suspend fun restoreSnapshot(snapshot: BackupSnapshot): RestoreSummary {
        return txRunner.run {
            scheduleDao.deleteAllOccurrences()
            debtDao.deleteAllPaycheckDebtPayments()
            txDao.deleteAllDebtTransactions()
            accountGoalDao.deleteAllGoalContributions()
            txDao.deleteAllAccountTransactions()
            scheduleDao.deleteAllBudgetItems()
            accountGoalDao.deleteAllSavingsGoals()
            debtDao.deleteAllDebtPromos()
            debtDao.deleteAllDebts()
            accountGoalDao.deleteAllBankAccounts()

            // 1. Sanitize bank accounts (unique SimpleFIN IDs, single default-for-bills)
            val seenAccSfinIds = mutableSetOf<String>()
            var hasDefaultAccount = false
            val restoredAccounts = snapshot.bankAccounts
                .distinctBy { it.id }
                .map { acc ->
                    val normSfin = acc.simpleFinAccountId?.trim()?.takeIf { it.isNotEmpty() }
                    val uniqueSfin = if (normSfin != null && seenAccSfinIds.add(normSfin)) normSfin else null
                    val isDefault = acc.type.canBeBillDefault && acc.isDefaultForBills && !hasDefaultAccount
                    if (isDefault) hasDefaultAccount = true
                    acc.copy(
                        simpleFinAccountId = uniqueSfin,
                        isDefaultForBills = isDefault
                    )
                }
            val validAccountIds = restoredAccounts.mapTo(HashSet(restoredAccounts.size)) { it.id }

            // 2. Sanitize debts (unique SimpleFIN IDs, disable auto-interest on synced debts)
            val seenDebtSfinIds = mutableSetOf<String>()
            val restoredDebts = snapshot.debts
                .distinctBy { it.id }
                .map { debt ->
                    val normSfin = debt.simpleFinAccountId?.trim()?.takeIf { it.isNotEmpty() }
                    val uniqueSfin = if (normSfin != null && seenDebtSfinIds.add(normSfin)) normSfin else null
                    debt.copy(
                        simpleFinAccountId = uniqueSfin,
                        autoIncrementMonthlyInterest = if (uniqueSfin != null) false else debt.autoIncrementMonthlyInterest
                    )
                }
            val validDebtIds = restoredDebts.mapTo(HashSet(restoredDebts.size)) { it.id }
            val zeroBalanceDebtIds = restoredDebts
                .asSequence()
                .filter { it.currentBalanceCents <= 0L }
                .map { it.id }
                .toSet()

            // 3. Sanitize 0% promos (must reference valid positive-balance parent and have > $0 balance)
            val activePromos = snapshot.debtPromos
                .distinctBy { it.id }
                .filter { it.debtId in validDebtIds && it.currentBalanceCents > 0L && it.debtId !in zeroBalanceDebtIds }
            val validPromoIds = activePromos.mapTo(HashSet(activePromos.size)) { it.id }
            val removedPromoIds = snapshot.debtPromos
                .asSequence()
                .map { it.id }
                .filter { it !in validPromoIds }
                .toSet()

            // 4. Sanitize savings goals (null dangling linkedAccountId)
            val restoredGoals = snapshot.savingsGoals
                .distinctBy { it.id }
                .map { goal ->
                    goal.copy(linkedAccountId = goal.linkedAccountId?.takeIf { it in validAccountIds })
                }
            val validGoalIds = restoredGoals.mapTo(HashSet(restoredGoals.size)) { it.id }

            // 5. Sanitize budget items (drop removed promo schedules; null dangling FKs)
            val restoredBudgetItems = snapshot.budgetItems
                .distinctBy { it.id }
                .filter { it.linkedPromoId == null || it.linkedPromoId !in removedPromoIds }
                .map { item ->
                    item.copy(
                        linkedAccountId = item.linkedAccountId?.takeIf { it in validAccountIds },
                        linkedDebtId = item.linkedDebtId?.takeIf { it in validDebtIds },
                        linkedPromoId = item.linkedPromoId?.takeIf { it in validPromoIds }
                    )
                }
            val validItemIds = restoredBudgetItems.mapTo(HashSet(restoredBudgetItems.size)) { it.id }

            // 6. Sanitize account transactions (drop orphan accounts; dedupe (accountId, externalTransactionId))
            val seenAccExtKeys = mutableSetOf<Pair<Long, String>>()
            val restoredAccTxs = snapshot.accountTransactions
                .distinctBy { it.id }
                .mapNotNull { tx ->
                    if (tx.accountId !in validAccountIds) return@mapNotNull null
                    val normExt = tx.externalTransactionId?.trim()?.takeIf { it.isNotEmpty() }
                    if (normExt != null && !seenAccExtKeys.add(tx.accountId to normExt)) return@mapNotNull null
                    tx.copy(externalTransactionId = normExt)
                }
            val validAccTxIds = restoredAccTxs.mapTo(HashSet(restoredAccTxs.size)) { it.id }

            // 7. Sanitize debt transactions (drop orphan debts; null dangling promo; dedupe (debtId, externalTransactionId))
            val seenDebtExtKeys = mutableSetOf<Pair<Long, String>>()
            val restoredDebtTxs = snapshot.debtTransactions
                .distinctBy { it.id }
                .mapNotNull { tx ->
                    if (tx.debtId !in validDebtIds) return@mapNotNull null
                    val normExt = tx.externalTransactionId?.trim()?.takeIf { it.isNotEmpty() }
                    if (normExt != null && !seenDebtExtKeys.add(tx.debtId to normExt)) return@mapNotNull null
                    tx.copy(
                        externalTransactionId = normExt,
                        linkedPromoId = tx.linkedPromoId?.takeIf { it in validPromoIds }
                    )
                }
            val validDebtTxIds = restoredDebtTxs.mapTo(HashSet(restoredDebtTxs.size)) { it.id }

            // 8. Sanitize occurrences (drop orphan items; dedupe (budgetItemId, scheduledDateEpochDay); null dangling tx FKs)
            val seenOccKeys = mutableSetOf<Pair<Long, Long>>()
            val restoredOccurrences = snapshot.occurrences
                .distinctBy { it.id }
                .mapNotNull { occ ->
                    if (occ.budgetItemId !in validItemIds) return@mapNotNull null
                    if (!seenOccKeys.add(occ.budgetItemId to occ.scheduledDateEpochDay)) return@mapNotNull null
                    occ.copy(
                        linkedAccountTransactionId = occ.linkedAccountTransactionId?.takeIf { it in validAccTxIds },
                        linkedDebtTransactionId = occ.linkedDebtTransactionId?.takeIf { it in validDebtTxIds }
                    )
                }

            // 9. Sanitize goal contributions (drop orphan goals; dedupe (goalId, paycheckKey); null dangling tx FKs)
            val seenGoalPaycheckKeys = mutableSetOf<Pair<Long, String>>()
            val restoredGoalContributions = snapshot.goalContributions
                .distinctBy { it.id }
                .mapNotNull { contrib ->
                    if (contrib.goalId !in validGoalIds) return@mapNotNull null
                    val normKey = contrib.paycheckKey?.trim()?.takeIf { it.isNotEmpty() }
                    if (normKey != null && !seenGoalPaycheckKeys.add(contrib.goalId to normKey)) return@mapNotNull null
                    contrib.copy(
                        paycheckKey = normKey,
                        sourceAccountTransactionId = contrib.sourceAccountTransactionId?.takeIf { it in validAccTxIds },
                        destAccountTransactionId = contrib.destAccountTransactionId?.takeIf { it in validAccTxIds }
                    )
                }

            // 10. Sanitize paycheck debt payments (drop orphan debts; dedupe (debtId, paycheckKey); null dangling tx FKs)
            val seenDebtPaycheckKeys = mutableSetOf<Pair<Long, String>>()
            val restoredPaycheckDebtPayments = snapshot.paycheckDebtPayments
                .distinctBy { it.id }
                .mapNotNull { pay ->
                    if (pay.debtId !in validDebtIds || pay.paycheckKey.isBlank()) return@mapNotNull null
                    if (!seenDebtPaycheckKeys.add(pay.debtId to pay.paycheckKey)) return@mapNotNull null
                    pay.copy(
                        sourceAccountTransactionId = pay.sourceAccountTransactionId?.takeIf { it in validAccTxIds },
                        debtTransactionId = pay.debtTransactionId?.takeIf { it in validDebtTxIds }
                    )
                }

            // Insert in strict FK dependency order (transactions before occurrences/contributions/paycheck payments)
            restoredAccounts.chunked(BULK_INSERT_CHUNK).forEach { accountGoalDao.insertBankAccounts(it) }
            restoredDebts.chunked(BULK_INSERT_CHUNK).forEach { debtDao.insertDebts(it) }
            activePromos.chunked(BULK_INSERT_CHUNK).forEach { debtDao.insertDebtPromos(it) }
            restoredGoals.chunked(BULK_INSERT_CHUNK).forEach { accountGoalDao.insertSavingsGoals(it) }
            restoredBudgetItems.chunked(BULK_INSERT_CHUNK).forEach { scheduleDao.insertBudgetItems(it) }
            restoredAccTxs.chunked(BULK_INSERT_CHUNK).forEach { txDao.insertAccountTransactions(it) }
            restoredDebtTxs.chunked(BULK_INSERT_CHUNK).forEach { txDao.insertDebtTransactions(it) }
            restoredOccurrences.chunked(BULK_INSERT_CHUNK).forEach { scheduleDao.insertOccurrences(it) }
            restoredGoalContributions.chunked(BULK_INSERT_CHUNK).forEach { accountGoalDao.insertGoalContributions(it) }
            restoredPaycheckDebtPayments.chunked(BULK_INSERT_CHUNK).forEach { debtDao.insertPaycheckDebtPayments(it) }

            RestoreSummary(
                bankAccounts = restoredAccounts.size,
                debts = restoredDebts.size,
                debtPromos = activePromos.size,
                savingsGoals = restoredGoals.size,
                budgetItems = restoredBudgetItems.size,
                occurrences = restoredOccurrences.size,
                accountTransactions = restoredAccTxs.size,
                debtTransactions = restoredDebtTxs.size
            )
        }
    }
}
