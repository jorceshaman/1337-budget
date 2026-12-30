package com.danielsapps.budget1337.export

import android.content.Context
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.danielsapps.budget1337.R
import com.danielsapps.budget1337.data.local.OccurrenceRecordEntity
import com.danielsapps.budget1337.data.model.BankAccountType
import com.danielsapps.budget1337.data.model.DebtAccountType
import com.danielsapps.budget1337.data.model.ItemKind
import com.danielsapps.budget1337.data.model.MonthlyScheduleMode
import com.danielsapps.budget1337.data.model.OneTimePaybackFrequency
import com.danielsapps.budget1337.data.model.RecurrenceFrequency
import com.danielsapps.budget1337.domain.Formatters
import com.danielsapps.budget1337.ui.i18n.UiText
import com.danielsapps.budget1337.ui.i18n.pluralUiText
import java.time.LocalDate

enum class ImportSourceType(
    val displayName: String,
    @param:StringRes val labelRes: Int
) {
    SPREADSHEET("Spreadsheet", R.string.import_source_spreadsheet),
    BACKUP_MERGE("Backup Merge", R.string.import_source_backup_merge),
    SIMPLEFIN("SimpleFIN", R.string.import_source_simplefin);

    fun localizedName(context: Context): String = context.getString(labelRes)

    @Composable
    fun localizedName(): String = stringResource(labelRes)
}

enum class ConflictResolutionMode(
    val label: String,
    @param:StringRes val labelRes: Int
) {
    OVERWRITE_EXISTING("Update Existing", R.string.conflict_overwrite),
    ADD_AS_NEW("Add as Copy", R.string.conflict_add_new);

    fun localizedName(context: Context): String = context.getString(labelRes)

    @Composable
    fun localizedName(): String = stringResource(labelRes)
}

enum class MergeTargetKind {
    BANK_ACCOUNT,
    DEBT
}

data class ImportBudgetItemDraft(
    val key: String,
    val selected: Boolean = true,
    val title: String,
    val amountCents: Long,
    val kind: ItemKind = ItemKind.BILL,
    val category: String = "",
    val notes: String = "",
    val isActive: Boolean = true,
    val frequency: RecurrenceFrequency = RecurrenceFrequency.MONTHLY,
    val interval: Int = 1,
    val scheduleMode: MonthlyScheduleMode = MonthlyScheduleMode.DAY_OF_MONTH,
    val dayOfMonth: Int = 1,
    val dayOfWeek: Int = 5,
    val weekOrdinalsCsv: String = "1",
    val monthOfYear: Int = 1,
    val startDateEpochDay: Long = LocalDate.now().toEpochDay(),
    val endDateEpochDay: Long? = null,
    val linkedDebtName: String = "",
    val linkedPromoName: String = "",
    val linkedAccountName: String = "",
    val autoApplyToDebtOnDue: Boolean = false,
    val paycheckSplitCount: Int = 0,
    val paybackSplitFrequency: OneTimePaybackFrequency = OneTimePaybackFrequency.NONE,
    val paybackSplitCount: Int = 1,
    val paybackStartDateEpochDay: Long? = null,
    val conflictExistingId: Long? = null,
    val conflictExistingName: String? = null,
    val conflictResolution: ConflictResolutionMode = ConflictResolutionMode.OVERWRITE_EXISTING,
    val sourceBackupItemId: Long? = null,
    val sourceBackupDebtId: Long? = null,
    val sourceBackupPromoId: Long? = null,
    val sourceBackupAccountId: Long? = null,
    /** Optional SimpleFIN transaction ID to mark matched immediately when this recurring item is saved. */
    val matchedExternalTransactionId: String? = null,
    val matchedOccurrenceEpochDay: Long? = null
) {
    val hasConflict: Boolean get() = conflictExistingId != null
    val isValid: Boolean get() = title.isNotBlank() && amountCents > 0L
}

data class ImportDebtDraft(
    val key: String,
    val selected: Boolean = true,
    val name: String,
    val debtType: DebtAccountType = DebtAccountType.CREDIT_CARD,
    val currentBalanceCents: Long,
    val originalBalanceCents: Long,
    val aprBasisPoints: Int = 0,
    val minimumPaymentCents: Long = 0L,
    val dueDayOfMonth: Int = 1,
    val autoIncrementMonthlyInterest: Boolean = false,
    val interestDayOfMonth: Int = 1,
    val lastInterestAppliedYearMonth: String? = null,
    val notes: String = "",
    val simpleFinAccountId: String? = null,
    val availableCreditCents: Long? = null,
    val holdingsJson: String = "",
    val priorityRank: Int = 0,
    val simpleFinTransactionsJson: String = "",
    val conflictExistingId: Long? = null,
    val conflictExistingName: String? = null,
    val conflictExistingKind: MergeTargetKind? = null,
    val conflictResolution: ConflictResolutionMode = ConflictResolutionMode.OVERWRITE_EXISTING,
    val sourceBackupDebtId: Long? = null
) {
    val hasConflict: Boolean get() = conflictExistingId != null
    val isValid: Boolean get() = name.isNotBlank() && currentBalanceCents >= 0L
}

data class ImportPromoDraft(
    val key: String,
    val selected: Boolean = true,
    val parentDebtName: String,
    val name: String,
    val currentBalanceCents: Long,
    val originalBalanceCents: Long,
    val promoAprBasisPoints: Int = 0,
    val financingMonths: Int = 12,
    val startDateEpochDay: Long = LocalDate.now().toEpochDay(),
    val promoEndDateEpochDay: Long = LocalDate.now().plusMonths(12).toEpochDay(),
    val autoBudgetMonthly: Boolean = true,
    val notes: String = "",
    val conflictExistingId: Long? = null,
    val conflictExistingName: String? = null,
    val conflictResolution: ConflictResolutionMode = ConflictResolutionMode.OVERWRITE_EXISTING,
    val sourceBackupPromoId: Long? = null,
    val sourceBackupDebtId: Long? = null
) {
    val hasConflict: Boolean get() = conflictExistingId != null
    val isValid: Boolean get() = name.isNotBlank() && parentDebtName.isNotBlank() && (currentBalanceCents > 0L || hasConflict) && financingMonths >= 1
}

data class ImportAccountDraft(
    val key: String,
    val selected: Boolean = true,
    val name: String,
    val type: BankAccountType = BankAccountType.CHECKING,
    val balanceCents: Long = 0L,
    val isDefaultForBills: Boolean = false,
    val notes: String = "",
    val simpleFinAccountId: String? = null,
    val availableBalanceCents: Long? = null,
    val holdingsJson: String = "",
    val simpleFinTransactionsJson: String = "",
    val conflictExistingId: Long? = null,
    val conflictExistingName: String? = null,
    val conflictExistingKind: MergeTargetKind? = null,
    val conflictResolution: ConflictResolutionMode = ConflictResolutionMode.OVERWRITE_EXISTING,
    val sourceBackupAccountId: Long? = null
) {
    val hasConflict: Boolean get() = conflictExistingId != null
    val isValid: Boolean get() = name.isNotBlank()
}

data class ImportGoalDraft(
    val key: String,
    val selected: Boolean = true,
    val name: String,
    val targetAmountCents: Long,
    val savedAmountCents: Long = 0L,
    val targetDateEpochDay: Long = LocalDate.now().plusMonths(6).toEpochDay(),
    val linkedAccountName: String = "",
    val includeInPaycheckPlan: Boolean = true,
    val isCompleted: Boolean = false,
    val notes: String = "",
    val conflictExistingId: Long? = null,
    val conflictExistingName: String? = null,
    val conflictResolution: ConflictResolutionMode = ConflictResolutionMode.OVERWRITE_EXISTING,
    val sourceBackupGoalId: Long? = null,
    val sourceBackupAccountId: Long? = null
) {
    val hasConflict: Boolean get() = conflictExistingId != null
    val isValid: Boolean get() = name.isNotBlank() && targetAmountCents > 0L
}

data class ImportReviewDraft(
    val sourceLabel: String,
    val sourceType: ImportSourceType,
    val summaryNote: String = "",
    val sourceLabelUiText: UiText? = null,
    val summaryNoteUiText: UiText? = null,
    val items: List<ImportBudgetItemDraft> = emptyList(),
    val debts: List<ImportDebtDraft> = emptyList(),
    val promos: List<ImportPromoDraft> = emptyList(),
    val accounts: List<ImportAccountDraft> = emptyList(),
    val goals: List<ImportGoalDraft> = emptyList(),
    val backupOccurrences: List<OccurrenceRecordEntity> = emptyList()
) {
    val totalCount: Int
        get() = items.size + debts.size + promos.size + accounts.size + goals.size

    val selectedCount: Int
        get() = items.count { it.selected } +
            debts.count { it.selected } +
            promos.count { it.selected } +
            accounts.count { it.selected } +
            goals.count { it.selected }

    val conflictCount: Int
        get() = items.count { it.hasConflict } +
            debts.count { it.hasConflict } +
            promos.count { it.hasConflict } +
            accounts.count { it.hasConflict } +
            goals.count { it.hasConflict }

    val hasInvalidSelected: Boolean
        get() = items.any { it.selected && !it.isValid } ||
            debts.any { it.selected && !it.isValid } ||
            promos.any { it.selected && !it.isValid } ||
            accounts.any { it.selected && !it.isValid } ||
            goals.any { it.selected && !it.isValid }
}

data class ImportCommitSummary(
    val itemsAdded: Int = 0,
    val itemsUpdated: Int = 0,
    val debtsAdded: Int = 0,
    val debtsUpdated: Int = 0,
    val promosAdded: Int = 0,
    val promosUpdated: Int = 0,
    val accountsAdded: Int = 0,
    val accountsUpdated: Int = 0,
    val goalsAdded: Int = 0,
    val goalsUpdated: Int = 0
) {
    fun toUserMessage(): String {
        val parts = buildList {
            val itemsTotal = itemsAdded + itemsUpdated
            val debtsTotal = debtsAdded + debtsUpdated
            val promosTotal = promosAdded + promosUpdated
            val accountsTotal = accountsAdded + accountsUpdated
            val goalsTotal = goalsAdded + goalsUpdated
            if (itemsTotal > 0) add(Formatters.pluralize(itemsTotal, "bill or income"))
            if (accountsTotal > 0) add(Formatters.pluralize(accountsTotal, "account"))
            if (debtsTotal > 0) add(Formatters.pluralize(debtsTotal, "card or loan"))
            if (promosTotal > 0) add(Formatters.pluralize(promosTotal, "0% promo"))
            if (goalsTotal > 0) add(Formatters.pluralize(goalsTotal, "goal"))
        }
        val updatedCount = itemsUpdated + debtsUpdated + promosUpdated + accountsUpdated + goalsUpdated
        return if (parts.isEmpty()) {
            "Nothing was imported"
        } else if (updatedCount > 0) {
            "Imported ${parts.joinToString(", ")} ($updatedCount updated)"
        } else {
            "Imported ${parts.joinToString(", ")}"
        }
    }

    fun toUiText(): UiText {
        val parts = buildList {
            val itemsTotal = itemsAdded + itemsUpdated
            val debtsTotal = debtsAdded + debtsUpdated
            val promosTotal = promosAdded + promosUpdated
            val accountsTotal = accountsAdded + accountsUpdated
            val goalsTotal = goalsAdded + goalsUpdated
            if (itemsTotal > 0) add(pluralUiText(itemsTotal, R.string.count_bill_or_income_one, R.string.count_bill_or_income_other))
            if (accountsTotal > 0) add(pluralUiText(accountsTotal, R.string.count_account_one, R.string.count_account_other))
            if (debtsTotal > 0) add(pluralUiText(debtsTotal, R.string.count_card_or_loan_one, R.string.count_card_or_loan_other))
            if (promosTotal > 0) add(pluralUiText(promosTotal, R.string.count_promo_one, R.string.count_promo_other))
            if (goalsTotal > 0) add(pluralUiText(goalsTotal, R.string.count_goal_one, R.string.count_goal_other))
        }
        val updatedCount = itemsUpdated + debtsUpdated + promosUpdated + accountsUpdated + goalsUpdated
        val joined = UiText.Joined(parts, ", ")
        return when {
            parts.isEmpty() -> UiText.StringResource(R.string.msg_import_nothing)
            updatedCount > 0 -> UiText.StringResource(R.string.msg_import_done_updated, listOf(joined, updatedCount))
            else -> UiText.StringResource(R.string.msg_import_done, listOf(joined))
        }
    }
}
