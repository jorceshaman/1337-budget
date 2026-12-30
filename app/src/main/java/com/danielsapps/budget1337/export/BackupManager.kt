package com.danielsapps.budget1337.export

import com.danielsapps.budget1337.R
import com.danielsapps.budget1337.data.local.AccountTransactionEntity
import com.danielsapps.budget1337.data.local.BankAccountEntity
import com.danielsapps.budget1337.data.local.BudgetItemEntity
import com.danielsapps.budget1337.data.local.DebtEntity
import com.danielsapps.budget1337.data.local.DebtPromoEntity
import com.danielsapps.budget1337.data.local.DebtTransactionEntity
import com.danielsapps.budget1337.data.local.GoalContributionEntity
import com.danielsapps.budget1337.data.local.OccurrenceRecordEntity
import com.danielsapps.budget1337.data.local.PaycheckDebtPaymentEntity
import com.danielsapps.budget1337.data.local.SavingsGoalEntity
import com.danielsapps.budget1337.data.repository.BackupSnapshot
import com.danielsapps.budget1337.domain.Formatters
import com.danielsapps.budget1337.ui.i18n.LocalizedException
import com.danielsapps.budget1337.ui.i18n.UiText
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

@Serializable
data class BudgetBackupFile(
    val schemaVersion: Int = CURRENT_SCHEMA_VERSION,
    val appName: String = "1337 Budgeting",
    val exportedAtEpochMillis: Long = System.currentTimeMillis(),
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
) {
    companion object {
        const val CURRENT_SCHEMA_VERSION = 9
    }
}

object BackupManager {

    private val json = Json {
        prettyPrint = false
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    /**
     * Encodes a backup as GZIP-compressed compact JSON so backups with tens of thousands of
     * kept SimpleFIN transactions stay fast and compact (~8-10x smaller than uncompressed JSON).
     */
    fun encodeBackup(snapshot: BackupSnapshot): ByteArray {
        val payload = BudgetBackupFile(
            schemaVersion = BudgetBackupFile.CURRENT_SCHEMA_VERSION,
            appName = "1337 Budgeting",
            exportedAtEpochMillis = System.currentTimeMillis(),
            bankAccounts = snapshot.bankAccounts,
            accountTransactions = snapshot.accountTransactions,
            savingsGoals = snapshot.savingsGoals,
            goalContributions = snapshot.goalContributions,
            debts = snapshot.debts,
            debtPromos = snapshot.debtPromos,
            budgetItems = snapshot.budgetItems,
            occurrences = snapshot.occurrences,
            debtTransactions = snapshot.debtTransactions,
            paycheckDebtPayments = snapshot.paycheckDebtPayments
        )
        val rawBytes = json.encodeToString(payload).toByteArray(Charsets.UTF_8)
        val baos = ByteArrayOutputStream(rawBytes.size / 4)
        GZIPOutputStream(baos).use { it.write(rawBytes) }
        return baos.toByteArray()
    }

    /**
     * Decodes both GZIP-compressed v5+ `.bak` files and legacy plain-text JSON v1..v4 `.bak` files.
     */
    fun decodeBackup(bytes: ByteArray): Result<BudgetBackupFile> {
        return runCatching {
            val isGzip = bytes.size >= 2 && bytes[0] == 0x1f.toByte() && bytes[1] == 0x8b.toByte()
            val content = if (isGzip) {
                GZIPInputStream(ByteArrayInputStream(bytes)).bufferedReader(Charsets.UTF_8).use { it.readText() }
            } else {
                bytes.toString(Charsets.UTF_8)
            }
            val parsed = json.decodeFromString<BudgetBackupFile>(content)
            if (parsed.schemaVersion !in 1..BudgetBackupFile.CURRENT_SCHEMA_VERSION) {
                throw LocalizedException(
                    UiText.StringResource(R.string.err_unsupported_backup_version, listOf(parsed.schemaVersion)),
                    "Unsupported backup version: ${parsed.schemaVersion}"
                )
            }
            parsed
        }
    }

    fun toSnapshot(backup: BudgetBackupFile): BackupSnapshot {
        return BackupSnapshot(
            bankAccounts = backup.bankAccounts,
            accountTransactions = backup.accountTransactions,
            savingsGoals = backup.savingsGoals,
            goalContributions = backup.goalContributions,
            debts = backup.debts,
            debtPromos = backup.debtPromos,
            budgetItems = backup.budgetItems,
            occurrences = backup.occurrences,
            debtTransactions = backup.debtTransactions,
            paycheckDebtPayments = backup.paycheckDebtPayments
        )
    }

    /**
     * Converts a decoded `.bak` file into a unified [ImportReviewDraft] matched against the
     * current local database so the user can review, edit, overwrite conflicts, or add entries
     * using the exact same menu as spreadsheet imports.
     */
    fun toImportReviewDraft(
        backup: BudgetBackupFile,
        sourceLabel: String = "Backup (.bak)",
        existingItems: List<BudgetItemEntity> = emptyList(),
        existingDebts: List<DebtEntity> = emptyList(),
        existingPromos: List<DebtPromoEntity> = emptyList(),
        existingAccounts: List<BankAccountEntity> = emptyList(),
        existingGoals: List<SavingsGoalEntity> = emptyList()
    ): ImportReviewDraft {
        val existingItemByName = existingItems.associateBy { Formatters.normalizeName(it.title) }
        val existingDebtByName = existingDebts.associateBy { Formatters.normalizeName(it.name) }
        val existingDebtIdToName = existingDebts.associate { it.id to Formatters.normalizeName(it.name) }
        val existingPromoByKey = existingPromos.associateBy {
            "${existingDebtIdToName[it.debtId].orEmpty()}|${Formatters.normalizeName(it.name)}"
        }
        val existingAccountBySimpleFinId = existingAccounts
            .mapNotNull { acc -> acc.simpleFinAccountId?.trim()?.takeIf { it.isNotEmpty() }?.let { it to acc } }
            .toMap()
        val existingDebtBySimpleFinId = existingDebts
            .mapNotNull { debt -> debt.simpleFinAccountId?.trim()?.takeIf { it.isNotEmpty() }?.let { it to debt } }
            .toMap()
        val existingAccountByName = existingAccounts.associateBy { Formatters.normalizeName(it.name) }
        val existingGoalByName = existingGoals.associateBy { Formatters.normalizeName(it.name) }

        val backupAccountNameById = backup.bankAccounts.associate { it.id to it.name }
        val backupDebtNameById = backup.debts.associate { it.id to it.name }
        val backupPromoNameById = backup.debtPromos.associate { it.id to it.name }

        val accounts = backup.bankAccounts.mapIndexed { idx, acc ->
            val normSfinId = acc.simpleFinAccountId?.trim()?.takeIf { it.isNotEmpty() }
            val conflict = normSfinId?.let { existingAccountBySimpleFinId[it] }
                ?: existingAccountByName[Formatters.normalizeName(acc.name)]
            ImportAccountDraft(
                key = "bak_acct_${idx}_${acc.id}",
                selected = true,
                name = acc.name,
                type = acc.type,
                balanceCents = acc.balanceCents,
                isDefaultForBills = acc.isDefaultForBills,
                notes = acc.notes,
                simpleFinAccountId = normSfinId,
                availableBalanceCents = acc.availableBalanceCents,
                holdingsJson = acc.holdingsJson,
                conflictExistingId = conflict?.id,
                conflictExistingName = conflict?.name,
                conflictResolution = ConflictResolutionMode.OVERWRITE_EXISTING,
                sourceBackupAccountId = acc.id
            )
        }

        val debts = backup.debts.mapIndexed { idx, debt ->
            val normSfinId = debt.simpleFinAccountId?.trim()?.takeIf { it.isNotEmpty() }
            val conflict = normSfinId?.let { existingDebtBySimpleFinId[it] }
                ?: existingDebtByName[Formatters.normalizeName(debt.name)]
            ImportDebtDraft(
                key = "bak_debt_${idx}_${debt.id}",
                selected = true,
                name = debt.name,
                debtType = debt.debtType,
                currentBalanceCents = debt.currentBalanceCents,
                originalBalanceCents = debt.originalBalanceCents,
                aprBasisPoints = debt.aprBasisPoints,
                minimumPaymentCents = debt.minimumPaymentCents,
                dueDayOfMonth = debt.dueDayOfMonth,
                autoIncrementMonthlyInterest = if (normSfinId != null) false else debt.autoIncrementMonthlyInterest,
                interestDayOfMonth = debt.interestDayOfMonth,
                lastInterestAppliedYearMonth = debt.lastInterestAppliedYearMonth,
                notes = debt.notes,
                simpleFinAccountId = normSfinId,
                availableCreditCents = debt.availableCreditCents,
                holdingsJson = debt.holdingsJson,
                priorityRank = debt.priorityRank,
                conflictExistingId = conflict?.id,
                conflictExistingName = conflict?.name,
                conflictResolution = ConflictResolutionMode.OVERWRITE_EXISTING,
                sourceBackupDebtId = debt.id
            )
        }

        val promos = backup.debtPromos.mapIndexed { idx, promo ->
            val parentName = backupDebtNameById[promo.debtId].orEmpty()
            val conflict = existingPromoByKey["${Formatters.normalizeName(parentName)}|${Formatters.normalizeName(promo.name)}"]
            ImportPromoDraft(
                key = "bak_promo_${idx}_${promo.id}",
                selected = true,
                parentDebtName = parentName,
                name = promo.name,
                currentBalanceCents = promo.currentBalanceCents,
                originalBalanceCents = promo.originalBalanceCents,
                promoAprBasisPoints = promo.promoAprBasisPoints,
                financingMonths = promo.financingMonths,
                startDateEpochDay = promo.startDateEpochDay,
                promoEndDateEpochDay = promo.promoEndDateEpochDay,
                autoBudgetMonthly = false, // Backup already carries its own budget items if any
                notes = promo.notes,
                conflictExistingId = conflict?.id,
                conflictExistingName = conflict?.name,
                conflictResolution = ConflictResolutionMode.OVERWRITE_EXISTING,
                sourceBackupPromoId = promo.id,
                sourceBackupDebtId = promo.debtId
            )
        }

        val goals = backup.savingsGoals.mapIndexed { idx, goal ->
            val conflict = existingGoalByName[Formatters.normalizeName(goal.name)]
            ImportGoalDraft(
                key = "bak_goal_${idx}_${goal.id}",
                selected = true,
                name = goal.name,
                targetAmountCents = goal.targetAmountCents,
                savedAmountCents = goal.savedAmountCents,
                targetDateEpochDay = goal.targetDateEpochDay,
                linkedAccountName = goal.linkedAccountId?.let { backupAccountNameById[it] }.orEmpty(),
                includeInPaycheckPlan = goal.includeInPaycheckPlan,
                isCompleted = goal.isCompleted,
                notes = goal.notes,
                conflictExistingId = conflict?.id,
                conflictExistingName = conflict?.name,
                conflictResolution = ConflictResolutionMode.OVERWRITE_EXISTING,
                sourceBackupGoalId = goal.id,
                sourceBackupAccountId = goal.linkedAccountId
            )
        }

        val items = backup.budgetItems.mapIndexed { idx, item ->
            val conflict = existingItemByName[Formatters.normalizeName(item.title)]
            ImportBudgetItemDraft(
                key = "bak_item_${idx}_${item.id}",
                selected = true,
                title = item.title,
                amountCents = item.amountCents,
                kind = item.kind,
                category = item.category,
                notes = item.notes,
                isActive = item.isActive,
                frequency = item.frequency,
                interval = item.interval,
                scheduleMode = item.scheduleMode,
                dayOfMonth = item.dayOfMonth,
                dayOfWeek = item.dayOfWeek,
                weekOrdinalsCsv = item.weekOrdinalsCsv,
                monthOfYear = item.monthOfYear,
                startDateEpochDay = item.startDateEpochDay,
                endDateEpochDay = item.endDateEpochDay,
                linkedDebtName = item.linkedDebtId?.let { backupDebtNameById[it] }.orEmpty(),
                linkedPromoName = item.linkedPromoId?.let { backupPromoNameById[it] }.orEmpty(),
                linkedAccountName = item.linkedAccountId?.let { backupAccountNameById[it] }.orEmpty(),
                autoApplyToDebtOnDue = item.autoApplyToDebtOnDue,
                paycheckSplitCount = item.paycheckSplitCount,
                paybackSplitFrequency = item.paybackSplitFrequency,
                paybackSplitCount = item.paybackSplitCount,
                paybackStartDateEpochDay = item.paybackStartDateEpochDay,
                conflictExistingId = conflict?.id,
                conflictExistingName = conflict?.title,
                conflictResolution = ConflictResolutionMode.OVERWRITE_EXISTING,
                sourceBackupItemId = item.id,
                sourceBackupDebtId = item.linkedDebtId,
                sourceBackupPromoId = item.linkedPromoId,
                sourceBackupAccountId = item.linkedAccountId
            )
        }

        return ImportReviewDraft(
            sourceLabel = sourceLabel,
            sourceType = ImportSourceType.BACKUP_MERGE,
            summaryNote = "Backup v${backup.schemaVersion} • Choose entries to add or update",
            sourceLabelUiText = if (sourceLabel == "Backup (.bak)") {
                UiText.StringResource(R.string.review_source_backup)
            } else {
                UiText.DynamicString(sourceLabel)
            },
            summaryNoteUiText = UiText.StringResource(
                R.string.review_summary_backup,
                listOf(backup.schemaVersion)
            ),
            items = items,
            debts = debts,
            promos = promos,
            accounts = accounts,
            goals = goals,
            backupOccurrences = backup.occurrences
        )
    }
}
