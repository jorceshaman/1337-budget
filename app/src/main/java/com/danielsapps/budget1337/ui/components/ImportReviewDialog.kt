package com.danielsapps.budget1337.ui.components

import android.app.DatePickerDialog
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.danielsapps.budget1337.R
import com.danielsapps.budget1337.data.local.BankAccountEntity
import com.danielsapps.budget1337.data.local.BudgetItemEntity
import com.danielsapps.budget1337.data.local.DebtEntity
import com.danielsapps.budget1337.data.local.OccurrenceRecordEntity
import com.danielsapps.budget1337.data.model.BankAccountType
import com.danielsapps.budget1337.data.model.DebtAccountType
import com.danielsapps.budget1337.data.model.ItemKind
import com.danielsapps.budget1337.data.model.RecurrenceFrequency
import com.danielsapps.budget1337.domain.Formatters
import com.danielsapps.budget1337.domain.RecurrenceCalculator
import com.danielsapps.budget1337.export.ConflictResolutionMode
import com.danielsapps.budget1337.export.ImportAccountDraft
import com.danielsapps.budget1337.export.ImportBudgetItemDraft
import com.danielsapps.budget1337.export.ImportDebtDraft
import com.danielsapps.budget1337.export.ImportGoalDraft
import com.danielsapps.budget1337.export.ImportPromoDraft
import com.danielsapps.budget1337.export.ImportReviewDraft
import com.danielsapps.budget1337.export.ImportSourceType
import com.danielsapps.budget1337.export.MergeTargetKind
import com.danielsapps.budget1337.sync.SelectedSimpleFinItem
import com.danielsapps.budget1337.sync.SimpleFinClient
import com.danielsapps.budget1337.ui.i18n.asString
import com.danielsapps.budget1337.ui.i18n.pluralString
import com.danielsapps.budget1337.ui.theme.AppIcons
import com.danielsapps.budget1337.ui.theme.LocalFinanceColors
import java.time.DayOfWeek
import java.time.LocalDate

private enum class ReviewCategoryTab(@param:StringRes val labelRes: Int) {
    ITEMS(R.string.review_tab_items),
    ACCOUNTS(R.string.review_tab_accounts),
    DEBTS(R.string.review_tab_debts),
    PROMOS(R.string.review_tab_promos),
    GOALS(R.string.review_tab_goals)
}

/**
 * Unified full-screen review, edit, and conflict-resolution dialog shared by:
 * - External Spreadsheet Imports (.xlsx, .csv, .tsv)
 * - `.bak` Backup Add / Merge Restore
 * - SimpleFIN Bridge Account & Recurring Discovery
 */
@Composable
fun ImportReviewDialog(
    draft: ImportReviewDraft,
    onUpdateDraft: ((ImportReviewDraft) -> ImportReviewDraft) -> Unit,
    onDismiss: () -> Unit,
    onConfirmImport: () -> Unit,
    onReclassifyAccountToDebt: (String, DebtAccountType) -> Unit = { _, _ -> },
    onReclassifyDebtToAccount: (String, BankAccountType) -> Unit = { _, _ -> },
    onAssociateAccountWithExisting: (String, MergeTargetKind?, Long?) -> Unit = { _, _, _ -> },
    onAssociateDebtWithExisting: (String, MergeTargetKind?, Long?) -> Unit = { _, _, _ -> },
    onAddRecurringFromDraftItems: (List<SelectedSimpleFinItem>) -> Unit = {},
    existingItems: List<BudgetItemEntity> = emptyList(),
    existingOccurrences: List<OccurrenceRecordEntity> = emptyList(),
    existingAccounts: List<BankAccountEntity> = emptyList(),
    existingDebts: List<DebtEntity> = emptyList()
) {
    val availableTabs = remember(
        draft.items.size,
        draft.accounts.size,
        draft.debts.size,
        draft.promos.size,
        draft.goals.size
    ) {
        buildList {
            if (draft.items.isNotEmpty()) add(ReviewCategoryTab.ITEMS)
            if (draft.accounts.isNotEmpty()) add(ReviewCategoryTab.ACCOUNTS)
            if (draft.debts.isNotEmpty()) add(ReviewCategoryTab.DEBTS)
            if (draft.promos.isNotEmpty()) add(ReviewCategoryTab.PROMOS)
            if (draft.goals.isNotEmpty()) add(ReviewCategoryTab.GOALS)
        }
    }

    var selectedTab by remember { mutableStateOf(availableTabs.firstOrNull() ?: ReviewCategoryTab.ITEMS) }
    LaunchedEffect(availableTabs) {
        if (selectedTab !in availableTabs && availableTabs.isNotEmpty()) {
            selectedTab = availableTabs.first()
        }
    }

    var expandedKey by remember { mutableStateOf<String?>(null) }
    var reclassifyingAccount by remember { mutableStateOf<ImportAccountDraft?>(null) }
    var reclassifyingDebt by remember { mutableStateOf<ImportDebtDraft?>(null) }
    var associatingAccount by remember { mutableStateOf<ImportAccountDraft?>(null) }
    var associatingDebt by remember { mutableStateOf<ImportDebtDraft?>(null) }
    var previewingAccountItems by remember { mutableStateOf<ImportAccountDraft?>(null) }
    var previewingDebtItems by remember { mutableStateOf<ImportDebtDraft?>(null) }

    val canAssociateExisting = draft.sourceType == ImportSourceType.SIMPLEFIN &&
        (existingAccounts.isNotEmpty() || existingDebts.isNotEmpty())
    val allSelected = draft.totalCount > 0 && draft.selectedCount == draft.totalCount

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = true,
            dismissOnClickOutside = false
        )
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background
        ) {
            Scaffold(
                containerColor = MaterialTheme.colorScheme.background,
                topBar = {
                    TopAppBar(
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = MaterialTheme.colorScheme.background
                        ),
                        navigationIcon = {
                            IconButton(onClick = onDismiss) {
                                Icon(AppIcons.Close, contentDescription = stringResource(R.string.cd_close))
                            }
                        },
                        title = {
                            Column {
                                Text(
                                    text = stringResource(R.string.review_title, draft.sourceType.localizedName()),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = draft.sourceLabelUiText?.asString() ?: draft.sourceLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        },
                        actions = {
                            Button(
                                onClick = onConfirmImport,
                                enabled = draft.selectedCount > 0 && !draft.hasInvalidSelected,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                modifier = Modifier.padding(end = 8.dp)
                            ) {
                                Text(
                                    text = stringResource(R.string.review_action_import_count, draft.selectedCount),
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    )
                }
            ) { padding ->
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(padding)
                ) {
                    val resolvedSummary = draft.summaryNoteUiText?.asString() ?: draft.summaryNote
                    if (resolvedSummary.isNotBlank()) {
                        Text(
                            text = resolvedSummary,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    // Bulk actions bar
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        AssistChip(
                            onClick = {
                                val target = !allSelected
                                onUpdateDraft { current ->
                                    current.copy(
                                        items = current.items.map { it.copy(selected = target) },
                                        accounts = current.accounts.map { it.copy(selected = target) },
                                        debts = current.debts.map { it.copy(selected = target) },
                                        promos = current.promos.map { it.copy(selected = target) },
                                        goals = current.goals.map { it.copy(selected = target) }
                                    )
                                }
                            },
                            label = {
                                Text(
                                    stringResource(if (allSelected) R.string.action_clear_all else R.string.action_select_all),
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        )

                        if (draft.conflictCount > 0) {
                            AssistChip(
                                onClick = {
                                    onUpdateDraft { current ->
                                        current.copy(
                                            items = current.items.map {
                                                if (it.hasConflict) it.copy(conflictResolution = ConflictResolutionMode.OVERWRITE_EXISTING, selected = true) else it
                                            },
                                            accounts = current.accounts.map {
                                                if (it.hasConflict) it.copy(conflictResolution = ConflictResolutionMode.OVERWRITE_EXISTING, selected = true) else it
                                            },
                                            debts = current.debts.map {
                                                if (it.hasConflict) it.copy(conflictResolution = ConflictResolutionMode.OVERWRITE_EXISTING, selected = true) else it
                                            },
                                            promos = current.promos.map {
                                                if (it.hasConflict) it.copy(conflictResolution = ConflictResolutionMode.OVERWRITE_EXISTING, selected = true) else it
                                            },
                                            goals = current.goals.map {
                                                if (it.hasConflict) it.copy(conflictResolution = ConflictResolutionMode.OVERWRITE_EXISTING, selected = true) else it
                                            }
                                        )
                                    }
                                },
                                label = {
                                    Text(
                                        stringResource(R.string.review_action_update_matching, draft.conflictCount),
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            )

                            AssistChip(
                                onClick = {
                                    onUpdateDraft { current ->
                                        current.copy(
                                            items = current.items.map {
                                                if (it.hasConflict) it.copy(conflictResolution = ConflictResolutionMode.ADD_AS_NEW, selected = true) else it
                                            },
                                            accounts = current.accounts.map {
                                                if (it.hasConflict) it.copy(conflictResolution = ConflictResolutionMode.ADD_AS_NEW, selected = true) else it
                                            },
                                            debts = current.debts.map {
                                                if (it.hasConflict) it.copy(conflictResolution = ConflictResolutionMode.ADD_AS_NEW, selected = true) else it
                                            },
                                            promos = current.promos.map {
                                                if (it.hasConflict) it.copy(conflictResolution = ConflictResolutionMode.ADD_AS_NEW, selected = true) else it
                                            },
                                            goals = current.goals.map {
                                                if (it.hasConflict) it.copy(conflictResolution = ConflictResolutionMode.ADD_AS_NEW, selected = true) else it
                                            }
                                        )
                                    }
                                },
                                label = { Text(stringResource(R.string.review_action_keep_both), maxLines = 1, softWrap = false) }
                            )

                            AssistChip(
                                onClick = {
                                    onUpdateDraft { current ->
                                        current.copy(
                                            items = current.items.map { if (it.hasConflict) it.copy(selected = false) else it },
                                            accounts = current.accounts.map { if (it.hasConflict) it.copy(selected = false) else it },
                                            debts = current.debts.map { if (it.hasConflict) it.copy(selected = false) else it },
                                            promos = current.promos.map { if (it.hasConflict) it.copy(selected = false) else it },
                                            goals = current.goals.map { if (it.hasConflict) it.copy(selected = false) else it }
                                        )
                                    }
                                },
                                label = { Text(stringResource(R.string.review_action_skip_matching), maxLines = 1, softWrap = false) }
                            )
                        }
                    }

                    // Category tabs
                    if (availableTabs.size > 1) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .padding(horizontal = 16.dp, vertical = 2.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            availableTabs.forEach { tab ->
                                val count = when (tab) {
                                    ReviewCategoryTab.ITEMS -> draft.items.count { it.selected } to draft.items.size
                                    ReviewCategoryTab.ACCOUNTS -> draft.accounts.count { it.selected } to draft.accounts.size
                                    ReviewCategoryTab.DEBTS -> draft.debts.count { it.selected } to draft.debts.size
                                    ReviewCategoryTab.PROMOS -> draft.promos.count { it.selected } to draft.promos.size
                                    ReviewCategoryTab.GOALS -> draft.goals.count { it.selected } to draft.goals.size
                                }
                                FilterChip(
                                    selected = selectedTab == tab,
                                    onClick = { selectedTab = tab },
                                    label = {
                                        Text(
                                            text = "${stringResource(tab.labelRes)} (${count.first}/${count.second})",
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                    }
                                )
                            }
                        }
                    }

                    HorizontalDivider(modifier = Modifier.padding(top = 4.dp))

                    Text(
                        text = stringResource(R.string.review_hint),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                    )

                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        when (selectedTab) {
                            ReviewCategoryTab.ITEMS -> {
                                items(draft.items, key = { it.key }, contentType = { "import_item" }) { item ->
                                    ImportItemRow(
                                        item = item,
                                        expanded = expandedKey == item.key,
                                        onToggleExpand = {
                                            expandedKey = if (expandedKey == item.key) null else item.key
                                        },
                                        onChange = { updated ->
                                            onUpdateDraft { d ->
                                                d.copy(items = d.items.map { if (it.key == updated.key) updated else it })
                                            }
                                        }
                                    )
                                }
                            }

                            ReviewCategoryTab.ACCOUNTS -> {
                                items(draft.accounts, key = { it.key }, contentType = { "import_account" }) { acct ->
                                    ImportAccountRow(
                                        account = acct,
                                        expanded = expandedKey == acct.key,
                                        canAssociateExisting = canAssociateExisting,
                                        onToggleExpand = {
                                            expandedKey = if (expandedKey == acct.key) null else acct.key
                                        },
                                        onChange = { updated ->
                                            onUpdateDraft { d ->
                                                d.copy(accounts = d.accounts.map { if (it.key == updated.key) updated else it })
                                            }
                                        },
                                        onOpenCategoryPicker = { reclassifyingAccount = acct },
                                        onReclassifyToDebt = { debtType ->
                                            onReclassifyAccountToDebt(acct.key, debtType)
                                        },
                                        onOpenAssociatePicker = { associatingAccount = acct },
                                        onViewItems = { previewingAccountItems = acct }
                                    )
                                }
                            }

                            ReviewCategoryTab.DEBTS -> {
                                items(draft.debts, key = { it.key }, contentType = { "import_debt" }) { debt ->
                                    ImportDebtRow(
                                        debt = debt,
                                        expanded = expandedKey == debt.key,
                                        canAssociateExisting = canAssociateExisting,
                                        onToggleExpand = {
                                            expandedKey = if (expandedKey == debt.key) null else debt.key
                                        },
                                        onChange = { updated ->
                                            onUpdateDraft { d ->
                                                d.copy(debts = d.debts.map { if (it.key == updated.key) updated else it })
                                            }
                                        },
                                        onOpenCategoryPicker = { reclassifyingDebt = debt },
                                        onReclassifyToAccount = { accType ->
                                            onReclassifyDebtToAccount(debt.key, accType)
                                        },
                                        onOpenAssociatePicker = { associatingDebt = debt },
                                        onViewItems = { previewingDebtItems = debt }
                                    )
                                }
                            }

                            ReviewCategoryTab.PROMOS -> {
                                items(draft.promos, key = { it.key }, contentType = { "import_promo" }) { promo ->
                                    ImportPromoRow(
                                        promo = promo,
                                        expanded = expandedKey == promo.key,
                                        onToggleExpand = {
                                            expandedKey = if (expandedKey == promo.key) null else promo.key
                                        },
                                        onChange = { updated ->
                                            onUpdateDraft { d ->
                                                d.copy(promos = d.promos.map { if (it.key == updated.key) updated else it })
                                            }
                                        }
                                    )
                                }
                            }

                            ReviewCategoryTab.GOALS -> {
                                items(draft.goals, key = { it.key }, contentType = { "import_goal" }) { goal ->
                                    ImportGoalRow(
                                        goal = goal,
                                        expanded = expandedKey == goal.key,
                                        onToggleExpand = {
                                            expandedKey = if (expandedKey == goal.key) null else goal.key
                                        },
                                        onChange = { updated ->
                                            onUpdateDraft { d ->
                                                d.copy(goals = d.goals.map { if (it.key == updated.key) updated else it })
                                            }
                                        }
                                    )
                                }
                            }
                        }

                        item(key = "bottom_spacer", contentType = "spacer") { Spacer(modifier = Modifier.height(24.dp)) }
                    }
                }
            }
        }
    }

    reclassifyingAccount?.let { acct ->
        QuickAccountCategoryDialog(
            accountName = acct.name.ifBlank { stringResource(R.string.review_untitled_account) },
            currentCategory = UnifiedAccountCategory.Bank(acct.type),
            subtitle = stringResource(R.string.review_reclassify_to_debt_sub),
            onDismiss = { reclassifyingAccount = null },
            onSelectCategory = { chosen ->
                when (chosen) {
                    is UnifiedAccountCategory.Bank -> {
                        onUpdateDraft { d ->
                            d.copy(accounts = d.accounts.map { if (it.key == acct.key) it.copy(type = chosen.type) else it })
                        }
                    }
                    is UnifiedAccountCategory.Debt -> {
                        onReclassifyAccountToDebt(acct.key, chosen.type)
                    }
                }
                reclassifyingAccount = null
            }
        )
    }

    reclassifyingDebt?.let { debt ->
        QuickAccountCategoryDialog(
            accountName = debt.name.ifBlank { stringResource(R.string.review_untitled_debt) },
            currentCategory = UnifiedAccountCategory.Debt(debt.debtType),
            subtitle = stringResource(R.string.review_reclassify_to_bank_sub),
            onDismiss = { reclassifyingDebt = null },
            onSelectCategory = { chosen ->
                when (chosen) {
                    is UnifiedAccountCategory.Debt -> {
                        onUpdateDraft { d ->
                            d.copy(debts = d.debts.map { if (it.key == debt.key) it.copy(debtType = chosen.type) else it })
                        }
                    }
                    is UnifiedAccountCategory.Bank -> {
                        onReclassifyDebtToAccount(debt.key, chosen.type)
                    }
                }
                reclassifyingDebt = null
            }
        )
    }

    previewingAccountItems?.let { acct ->
        val draftTxs = remember(acct.simpleFinTransactionsJson) {
            SimpleFinClient.decodeTransactionsJson(acct.simpleFinTransactionsJson)
        }
        SimpleFinAccountItemsDialog(
            accountName = acct.name.ifBlank { stringResource(R.string.review_fallback_account) },
            categoryLabel = acct.type.localizedName(),
            balanceCents = acct.balanceCents,
            isDebtAccount = false,
            isSimpleFinSynced = acct.simpleFinAccountId != null,
            totalItemCount = draftTxs.size,
            holdingsJson = acct.holdingsJson,
            allItems = existingItems,
            allOccurrences = existingOccurrences,
            draftTransactions = draftTxs,
            onDismiss = { previewingAccountItems = null },
            onAddRecurringFromSelected = { selected ->
                onAddRecurringFromDraftItems(selected)
                previewingAccountItems = null
            }
        )
    }

    previewingDebtItems?.let { debt ->
        val draftTxs = remember(debt.simpleFinTransactionsJson) {
            SimpleFinClient.decodeTransactionsJson(debt.simpleFinTransactionsJson)
        }
        SimpleFinAccountItemsDialog(
            accountName = debt.name.ifBlank { stringResource(R.string.review_fallback_debt) },
            categoryLabel = debt.debtType.localizedName(),
            balanceCents = debt.currentBalanceCents,
            isDebtAccount = true,
            isSimpleFinSynced = debt.simpleFinAccountId != null,
            totalItemCount = draftTxs.size,
            holdingsJson = debt.holdingsJson,
            allItems = existingItems,
            allOccurrences = existingOccurrences,
            draftTransactions = draftTxs,
            onDismiss = { previewingDebtItems = null },
            onAddRecurringFromSelected = { selected ->
                onAddRecurringFromDraftItems(selected)
                previewingDebtItems = null
            }
        )
    }

    associatingAccount?.let { acct ->
        PickExistingMergeTargetDialog(
            importedName = acct.name.ifBlank { stringResource(R.string.review_fallback_sfin_account) },
            currentTargetKind = acct.conflictExistingId?.let { acct.conflictExistingKind ?: MergeTargetKind.BANK_ACCOUNT },
            currentTargetId = acct.conflictExistingId,
            existingAccounts = existingAccounts,
            existingDebts = existingDebts,
            preferDebtsFirst = false,
            onSelect = { kind, id ->
                onAssociateAccountWithExisting(acct.key, kind, id)
                associatingAccount = null
            },
            onDismiss = { associatingAccount = null }
        )
    }

    associatingDebt?.let { debt ->
        PickExistingMergeTargetDialog(
            importedName = debt.name.ifBlank { stringResource(R.string.review_fallback_sfin_debt) },
            currentTargetKind = debt.conflictExistingId?.let { debt.conflictExistingKind ?: MergeTargetKind.DEBT },
            currentTargetId = debt.conflictExistingId,
            existingAccounts = existingAccounts,
            existingDebts = existingDebts,
            preferDebtsFirst = true,
            onSelect = { kind, id ->
                onAssociateDebtWithExisting(debt.key, kind, id)
                associatingDebt = null
            },
            onDismiss = { associatingDebt = null }
        )
    }
}

@Composable
private fun ConflictBadgeRow(
    existingName: String?,
    resolution: ConflictResolutionMode,
    isSimpleFinMerge: Boolean = false,
    onToggleResolution: () -> Unit
) {
    val finance = LocalFinanceColors.current
    val resolvedExisting = existingName ?: stringResource(R.string.review_conflict_entry_fallback)
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
        itemVerticalAlignment = Alignment.CenterVertically
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                AppIcons.Warning,
                contentDescription = null,
                tint = finance.warning,
                modifier = Modifier.size(14.dp)
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = if (isSimpleFinMerge && resolution == ConflictResolutionMode.OVERWRITE_EXISTING) {
                    stringResource(R.string.review_conflict_merging, resolvedExisting)
                } else {
                    stringResource(R.string.review_conflict_matches, resolvedExisting)
                },
                style = MaterialTheme.typography.labelSmall,
                color = finance.warning,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        FilterChip(
            selected = resolution == ConflictResolutionMode.OVERWRITE_EXISTING,
            onClick = onToggleResolution,
            label = {
                Text(
                    text = if (isSimpleFinMerge && resolution == ConflictResolutionMode.OVERWRITE_EXISTING) {
                        stringResource(R.string.review_conflict_merge_chip)
                    } else {
                        resolution.localizedName()
                    },
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1,
                    softWrap = false
                )
            }
        )
    }
}

@Composable
private fun ImportItemRow(
    item: ImportBudgetItemDraft,
    expanded: Boolean,
    onToggleExpand: () -> Unit,
    onChange: (ImportBudgetItemDraft) -> Unit
) {
    val context = LocalContext.current
    val finance = LocalFinanceColors.current
    val accent = if (item.kind.isIncome) finance.income else finance.expense
    val startDate = LocalDate.ofEpochDay(item.startDateEpochDay)
    var amountText by remember(item.key) { mutableStateOf(Formatters.centsToInputString(item.amountCents)) }
    var dayText by remember(item.key) { mutableStateOf(item.dayOfMonth.toString()) }
    var intervalText by remember(item.key) { mutableStateOf(item.interval.toString()) }

    val scheduleSubtitle = when (item.frequency) {
        RecurrenceFrequency.ONE_TIME -> stringResource(R.string.item_schedule_one_time_paren, Formatters.formatDate(startDate))
        RecurrenceFrequency.WEEKLY -> stringResource(R.string.item_schedule_weekly_paren, item.frequency.localizedName(), Formatters.dayOfWeekName(item.dayOfWeek, short = true))
        RecurrenceFrequency.MONTHLY -> stringResource(R.string.item_schedule_monthly_paren, item.frequency.localizedName(), item.dayOfMonth)
        RecurrenceFrequency.YEARLY -> stringResource(R.string.item_schedule_yearly_paren, item.frequency.localizedName(), Formatters.monthName(item.monthOfYear, short = true), item.dayOfMonth)
    }

    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        border = BorderStroke(
            1.dp,
            if (item.selected && !item.isValid) finance.expense else MaterialTheme.colorScheme.outlineVariant
        )
    ) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onToggleExpand),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Checkbox(
                    checked = item.selected,
                    onCheckedChange = { onChange(item.copy(selected = it)) }
                )
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        text = item.title.ifBlank { stringResource(R.string.review_untitled_item) },
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        itemVerticalAlignment = Alignment.CenterVertically
                    ) {
                        TappableCategoryBadge(
                            text = item.kind.localizedName(),
                            containerColor = accent.copy(alpha = 0.14f),
                            contentColor = accent,
                            onClick = {
                                val entries = ItemKind.entries
                                val nextKind = entries[(entries.indexOf(item.kind) + 1) % entries.size]
                                onChange(item.copy(kind = nextKind))
                            }
                        )
                        Text(
                            text = scheduleSubtitle,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Text(
                    text = (if (item.kind.isIncome) "+" else "-") + Formatters.formatCents(item.amountCents),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Bold,
                    color = accent,
                    maxLines = 1,
                    softWrap = false
                )
                Icon(
                    imageVector = if (expanded) AppIcons.ExpandLess else AppIcons.ExpandMore,
                    contentDescription = stringResource(R.string.cd_edit_row),
                    modifier = Modifier.padding(start = 4.dp)
                )
            }

            if (item.hasConflict && item.selected) {
                ConflictBadgeRow(
                    existingName = item.conflictExistingName,
                    resolution = item.conflictResolution,
                    onToggleResolution = {
                        val next = if (item.conflictResolution == ConflictResolutionMode.OVERWRITE_EXISTING) {
                            ConflictResolutionMode.ADD_AS_NEW
                        } else {
                            ConflictResolutionMode.OVERWRITE_EXISTING
                        }
                        onChange(item.copy(conflictResolution = next))
                    }
                )
            }

            AnimatedVisibility(visible = expanded) {
                Column(
                    modifier = Modifier.padding(top = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    HorizontalDivider()
                    OutlinedTextField(
                        value = item.title,
                        onValueChange = { onChange(item.copy(title = it)) },
                        label = { Text(stringResource(R.string.label_name_required), maxLines = 1, softWrap = false) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = amountText,
                            onValueChange = { raw ->
                                amountText = raw
                                Formatters.parseDollarsToCents(raw)?.let { cents ->
                                    onChange(item.copy(amountCents = cents))
                                }
                            },
                            label = { Text(stringResource(R.string.label_amount_required), maxLines = 1, softWrap = false) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = item.category,
                            onValueChange = { onChange(item.copy(category = it)) },
                            label = { Text(stringResource(R.string.label_category), maxLines = 1, softWrap = false) },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        ItemKind.entries.forEach { k ->
                            FilterChip(
                                selected = item.kind == k,
                                onClick = { onChange(item.copy(kind = k)) },
                                label = { Text(k.localizedName(), maxLines = 1, softWrap = false) }
                            )
                        }
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        RecurrenceFrequency.entries.forEach { f ->
                            FilterChip(
                                selected = item.frequency == f,
                                onClick = {
                                    val synced = when (f) {
                                        RecurrenceFrequency.ONE_TIME -> item.copy(frequency = f)
                                        RecurrenceFrequency.WEEKLY -> item.copy(
                                            frequency = f,
                                            dayOfWeek = startDate.dayOfWeek.value
                                        )
                                        RecurrenceFrequency.MONTHLY -> item.copy(
                                            frequency = f,
                                            dayOfMonth = startDate.dayOfMonth
                                        ).also { dayText = startDate.dayOfMonth.toString() }
                                        RecurrenceFrequency.YEARLY -> item.copy(
                                            frequency = f,
                                            monthOfYear = startDate.monthValue,
                                            dayOfMonth = startDate.dayOfMonth
                                        ).also { dayText = startDate.dayOfMonth.toString() }
                                    }
                                    onChange(synced)
                                },
                                label = { Text(f.localizedName(), maxLines = 1, softWrap = false) }
                            )
                        }
                    }

                    OutlinedButton(
                        onClick = {
                            DatePickerDialog(
                                context,
                                { _, y, m, d ->
                                    val picked = LocalDate.of(y, m + 1, d)
                                    dayText = picked.dayOfMonth.toString()
                                    onChange(
                                        item.copy(
                                            startDateEpochDay = picked.toEpochDay(),
                                            dayOfMonth = picked.dayOfMonth,
                                            monthOfYear = picked.monthValue,
                                            dayOfWeek = picked.dayOfWeek.value
                                        )
                                    )
                                },
                                startDate.year,
                                startDate.monthValue - 1,
                                startDate.dayOfMonth
                            ).show()
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(AppIcons.CalendarToday, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (item.frequency == RecurrenceFrequency.ONE_TIME) {
                                stringResource(R.string.label_date_value, Formatters.formatDate(startDate))
                            } else {
                                stringResource(R.string.label_first_due_date_value, Formatters.formatDate(startDate))
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    if (item.frequency == RecurrenceFrequency.WEEKLY) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            DayOfWeek.entries.forEach { dow ->
                                FilterChip(
                                    selected = item.dayOfWeek == dow.value,
                                    onClick = {
                                        val nextDate = RecurrenceCalculator.nextDueDateForWeekly(dow.value, startDate)
                                        dayText = nextDate.dayOfMonth.toString()
                                        onChange(
                                            item.copy(
                                                dayOfWeek = dow.value,
                                                startDateEpochDay = nextDate.toEpochDay(),
                                                dayOfMonth = nextDate.dayOfMonth,
                                                monthOfYear = nextDate.monthValue
                                            )
                                        )
                                    },
                                    label = { Text(Formatters.dayOfWeekName(dow.value, short = true), maxLines = 1, softWrap = false) }
                                )
                            }
                        }
                    }

                    if (item.frequency != RecurrenceFrequency.ONE_TIME) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (item.frequency == RecurrenceFrequency.MONTHLY) {
                                OutlinedTextField(
                                    value = dayText,
                                    onValueChange = { raw ->
                                        val filtered = raw.filter(Char::isDigit).take(2)
                                        dayText = filtered
                                        filtered.toIntOrNull()?.coerceIn(1, 31)?.let { d ->
                                            val syncedDate = RecurrenceCalculator.nextDueDateForDayOfMonth(
                                                dueDay = d,
                                                anchorDate = startDate,
                                                keepAnchorMonth = true
                                            )
                                            onChange(
                                                item.copy(
                                                    dayOfMonth = d,
                                                    startDateEpochDay = syncedDate.toEpochDay(),
                                                    dayOfWeek = syncedDate.dayOfWeek.value
                                                )
                                            )
                                        }
                                    },
                                    label = { Text(stringResource(R.string.review_day_1_31), maxLines = 1, softWrap = false) },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    singleLine = true,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            OutlinedTextField(
                                value = intervalText,
                                onValueChange = { raw ->
                                    val filtered = raw.filter(Char::isDigit).take(2)
                                    intervalText = filtered
                                    filtered.toIntOrNull()?.coerceIn(1, 52)?.let { i ->
                                        onChange(item.copy(interval = i))
                                    }
                                },
                                label = {
                                    Text(
                                        text = when (item.frequency) {
                                            RecurrenceFrequency.WEEKLY -> stringResource(R.string.review_every_n_wks)
                                            RecurrenceFrequency.MONTHLY -> stringResource(R.string.review_every_n_mos)
                                            RecurrenceFrequency.YEARLY -> stringResource(R.string.review_every_n_yrs)
                                            RecurrenceFrequency.ONE_TIME -> stringResource(R.string.review_every_n)
                                        },
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ImportAccountRow(
    account: ImportAccountDraft,
    expanded: Boolean,
    canAssociateExisting: Boolean = false,
    onToggleExpand: () -> Unit,
    onChange: (ImportAccountDraft) -> Unit,
    onOpenCategoryPicker: () -> Unit,
    onReclassifyToDebt: (DebtAccountType) -> Unit,
    onOpenAssociatePicker: () -> Unit = {},
    onViewItems: () -> Unit
) {
    val finance = LocalFinanceColors.current
    var balanceText by remember(account.key) { mutableStateOf(Formatters.centsToInputString(account.balanceCents)) }
    val holdingsCount = remember(account.holdingsJson) {
        SimpleFinClient.decodeHoldingsJson(account.holdingsJson).size
    }
    val txCount = remember(account.simpleFinTransactionsJson) {
        SimpleFinClient.decodeTransactionsJson(account.simpleFinTransactionsJson).size
    }

    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        border = BorderStroke(
            1.dp,
            if (account.selected && !account.isValid) finance.expense else MaterialTheme.colorScheme.outlineVariant
        )
    ) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onToggleExpand),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Checkbox(
                    checked = account.selected,
                    onCheckedChange = { onChange(account.copy(selected = it)) }
                )
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        text = account.name.ifBlank { stringResource(R.string.review_untitled_account) },
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        itemVerticalAlignment = Alignment.CenterVertically
                    ) {
                        TappableCategoryBadge(
                            text = account.type.localizedName(),
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            onClick = onOpenCategoryPicker
                        )
                        val holdingStr = if (holdingsCount > 0) {
                            pluralString(holdingsCount, R.string.count_holding_one, R.string.count_holding_other)
                        } else null
                        val availStr = account.availableBalanceCents?.takeIf { it != account.balanceCents }?.let {
                            stringResource(R.string.review_avail_short, Formatters.formatCents(it))
                        }
                        val extras = buildList {
                            if (holdingStr != null) add(holdingStr)
                            if (availStr != null) add(availStr)
                            if (account.notes.isNotBlank()) add(account.notes)
                        }.joinToString(" • ")
                        if (extras.isNotBlank()) {
                            Text(
                                text = extras,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
                Text(
                    text = Formatters.formatCents(account.balanceCents),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Bold,
                    color = if (account.balanceCents >= 0L) finance.income else finance.expense,
                    maxLines = 1,
                    softWrap = false
                )
                Icon(
                    imageVector = if (expanded) AppIcons.ExpandLess else AppIcons.ExpandMore,
                    contentDescription = stringResource(R.string.cd_edit_account),
                    modifier = Modifier.padding(start = 4.dp)
                )
            }

            if (txCount > 0 || holdingsCount > 0 || canAssociateExisting) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (canAssociateExisting) {
                        AssistChip(
                            onClick = onOpenAssociatePicker,
                            leadingIcon = {
                                Icon(
                                    AppIcons.Link,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            },
                            label = {
                                Text(
                                    text = if (account.hasConflict) {
                                        stringResource(
                                            R.string.review_merge_target_chip,
                                            account.conflictExistingName ?: stringResource(R.string.review_existing_fallback)
                                        )
                                    } else {
                                        stringResource(R.string.review_link_to_existing)
                                    },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        )
                    }
                    if (txCount > 0 || holdingsCount > 0) {
                        AssistChip(
                            onClick = onViewItems,
                            leadingIcon = {
                                Icon(
                                    AppIcons.ReceiptLong,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            },
                            label = {
                                val label = when {
                                    txCount > 0 && holdingsCount > 0 -> stringResource(R.string.review_view_items_and_holdings, txCount, holdingsCount)
                                    txCount > 0 -> stringResource(R.string.review_view_items, txCount)
                                    else -> stringResource(R.string.review_view_holdings, holdingsCount)
                                }
                                Text(label, maxLines = 1, softWrap = false)
                            }
                        )
                    }
                }
            }

            if (account.hasConflict && account.selected) {
                ConflictBadgeRow(
                    existingName = account.conflictExistingName,
                    resolution = account.conflictResolution,
                    isSimpleFinMerge = !account.simpleFinAccountId.isNullOrBlank(),
                    onToggleResolution = {
                        val next = if (account.conflictResolution == ConflictResolutionMode.OVERWRITE_EXISTING) {
                            ConflictResolutionMode.ADD_AS_NEW
                        } else {
                            ConflictResolutionMode.OVERWRITE_EXISTING
                        }
                        onChange(account.copy(conflictResolution = next))
                    }
                )
            }

            AnimatedVisibility(visible = expanded) {
                Column(
                    modifier = Modifier.padding(top = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    HorizontalDivider()
                    OutlinedTextField(
                        value = account.name,
                        onValueChange = { onChange(account.copy(name = it)) },
                        label = { Text(stringResource(R.string.acct_dialog_name_required), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = balanceText,
                        onValueChange = { raw ->
                            balanceText = raw
                            Formatters.parseDollarsToCents(raw)?.let { cents ->
                                onChange(account.copy(balanceCents = cents))
                            }
                        },
                        label = { Text(stringResource(R.string.label_balance_dollars), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    UnifiedAccountCategoryChips(
                        selected = UnifiedAccountCategory.Bank(account.type),
                        onSelect = { chosen ->
                            when (chosen) {
                                is UnifiedAccountCategory.Bank -> onChange(account.copy(type = chosen.type))
                                is UnifiedAccountCategory.Debt -> onReclassifyToDebt(chosen.type)
                            }
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun ImportDebtRow(
    debt: ImportDebtDraft,
    expanded: Boolean,
    canAssociateExisting: Boolean = false,
    onToggleExpand: () -> Unit,
    onChange: (ImportDebtDraft) -> Unit,
    onOpenCategoryPicker: () -> Unit,
    onReclassifyToAccount: (BankAccountType) -> Unit,
    onOpenAssociatePicker: () -> Unit = {},
    onViewItems: () -> Unit
) {
    val finance = LocalFinanceColors.current
    var balText by remember(debt.key) { mutableStateOf(Formatters.centsToInputString(debt.currentBalanceCents)) }
    var aprText by remember(debt.key) { mutableStateOf(Formatters.aprToInputString(debt.aprBasisPoints)) }
    var minPayText by remember(debt.key) { mutableStateOf(Formatters.centsToInputString(debt.minimumPaymentCents)) }
    val txCount = remember(debt.simpleFinTransactionsJson) {
        SimpleFinClient.decodeTransactionsJson(debt.simpleFinTransactionsJson).size
    }
    val holdingsCount = remember(debt.holdingsJson) {
        SimpleFinClient.decodeHoldingsJson(debt.holdingsJson).size
    }

    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        border = BorderStroke(
            1.dp,
            if (debt.selected && !debt.isValid) finance.expense else MaterialTheme.colorScheme.outlineVariant
        )
    ) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onToggleExpand),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Checkbox(
                    checked = debt.selected,
                    onCheckedChange = { onChange(debt.copy(selected = it)) }
                )
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        text = debt.name.ifBlank { stringResource(R.string.review_untitled_debt) },
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        itemVerticalAlignment = Alignment.CenterVertically
                    ) {
                        TappableCategoryBadge(
                            text = debt.debtType.localizedName(),
                            containerColor = finance.expense.copy(alpha = 0.14f),
                            contentColor = finance.expense,
                            onClick = onOpenCategoryPicker
                        )
                        Text(
                            text = stringResource(
                                R.string.review_debt_apr_min,
                                Formatters.formatApr(debt.aprBasisPoints),
                                Formatters.formatCents(debt.minimumPaymentCents)
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Text(
                    text = Formatters.formatCents(debt.currentBalanceCents),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Bold,
                    color = finance.expense,
                    maxLines = 1,
                    softWrap = false
                )
                Icon(
                    imageVector = if (expanded) AppIcons.ExpandLess else AppIcons.ExpandMore,
                    contentDescription = stringResource(R.string.cd_edit_card_or_loan),
                    modifier = Modifier.padding(start = 4.dp)
                )
            }

            if (txCount > 0 || holdingsCount > 0 || canAssociateExisting) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (canAssociateExisting) {
                        AssistChip(
                            onClick = onOpenAssociatePicker,
                            leadingIcon = {
                                Icon(
                                    AppIcons.Link,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            },
                            label = {
                                Text(
                                    text = if (debt.hasConflict) {
                                        stringResource(
                                            R.string.review_merge_target_chip,
                                            debt.conflictExistingName ?: stringResource(R.string.review_existing_fallback)
                                        )
                                    } else {
                                        stringResource(R.string.review_link_to_existing)
                                    },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        )
                    }
                    if (txCount > 0 || holdingsCount > 0) {
                        AssistChip(
                            onClick = onViewItems,
                            leadingIcon = {
                                Icon(
                                    AppIcons.ReceiptLong,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            },
                            label = {
                                val label = if (txCount > 0) {
                                    stringResource(R.string.review_view_items, txCount)
                                } else {
                                    stringResource(R.string.review_view_holdings, holdingsCount)
                                }
                                Text(label, maxLines = 1, softWrap = false)
                            }
                        )
                    }
                }
            }

            if (debt.hasConflict && debt.selected) {
                ConflictBadgeRow(
                    existingName = debt.conflictExistingName,
                    resolution = debt.conflictResolution,
                    isSimpleFinMerge = !debt.simpleFinAccountId.isNullOrBlank(),
                    onToggleResolution = {
                        val next = if (debt.conflictResolution == ConflictResolutionMode.OVERWRITE_EXISTING) {
                            ConflictResolutionMode.ADD_AS_NEW
                        } else {
                            ConflictResolutionMode.OVERWRITE_EXISTING
                        }
                        onChange(debt.copy(conflictResolution = next))
                    }
                )
            }

            AnimatedVisibility(visible = expanded) {
                Column(
                    modifier = Modifier.padding(top = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    HorizontalDivider()
                    OutlinedTextField(
                        value = debt.name,
                        onValueChange = { onChange(debt.copy(name = it)) },
                        label = { Text(stringResource(R.string.review_debt_name_required), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    UnifiedAccountCategoryChips(
                        selected = UnifiedAccountCategory.Debt(debt.debtType),
                        onSelect = { chosen ->
                            when (chosen) {
                                is UnifiedAccountCategory.Debt -> onChange(
                                    debt.copy(
                                        debtType = chosen.type,
                                        originalBalanceCents = if (chosen.type == DebtAccountType.CREDIT_CARD) {
                                            0L
                                        } else {
                                            maxOf(debt.currentBalanceCents, debt.originalBalanceCents)
                                        }
                                    )
                                )
                                is UnifiedAccountCategory.Bank -> onReclassifyToAccount(chosen.type)
                            }
                        }
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = balText,
                            onValueChange = { raw ->
                                balText = raw
                                Formatters.parseDollarsToCents(raw)?.let { cents ->
                                    onChange(
                                        debt.copy(
                                            currentBalanceCents = cents,
                                            originalBalanceCents = if (debt.debtType == DebtAccountType.CREDIT_CARD) {
                                                0L
                                            } else {
                                                maxOf(cents, debt.originalBalanceCents)
                                            }
                                        )
                                    )
                                }
                            },
                            label = { Text(stringResource(R.string.label_balance_dollars), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = aprText,
                            onValueChange = { raw ->
                                aprText = raw
                                Formatters.parseAprToBasisPoints(raw)?.let { bps ->
                                    onChange(debt.copy(aprBasisPoints = bps))
                                }
                            },
                            label = { Text(stringResource(R.string.label_apr_percent), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    OutlinedTextField(
                        value = minPayText,
                        onValueChange = { raw ->
                            minPayText = raw
                            Formatters.parseDollarsToCents(raw)?.let { cents ->
                                onChange(debt.copy(minimumPaymentCents = cents))
                            }
                        },
                        label = { Text(stringResource(R.string.review_min_payment_dollars), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}

@Composable
private fun ImportPromoRow(
    promo: ImportPromoDraft,
    expanded: Boolean,
    onToggleExpand: () -> Unit,
    onChange: (ImportPromoDraft) -> Unit
) {
    val finance = LocalFinanceColors.current
    var balText by remember(promo.key) { mutableStateOf(Formatters.centsToInputString(promo.currentBalanceCents)) }
    var monthsText by remember(promo.key) { mutableStateOf(promo.financingMonths.toString()) }
    var endDateText by remember(promo.key) { mutableStateOf(LocalDate.ofEpochDay(promo.promoEndDateEpochDay).toString()) }

    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        border = BorderStroke(
            1.dp,
            if (promo.selected && !promo.isValid) finance.expense else MaterialTheme.colorScheme.outlineVariant
        )
    ) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onToggleExpand),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Checkbox(
                    checked = promo.selected,
                    onCheckedChange = { onChange(promo.copy(selected = it)) }
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = promo.name.ifBlank { stringResource(R.string.review_untitled_promo) },
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = stringResource(
                            R.string.review_promo_meta,
                            promo.parentDebtName,
                            promo.financingMonths,
                            LocalDate.ofEpochDay(promo.promoEndDateEpochDay).toString()
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Text(
                    text = Formatters.formatCents(promo.currentBalanceCents),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    softWrap = false
                )
                Icon(
                    imageVector = if (expanded) AppIcons.ExpandLess else AppIcons.ExpandMore,
                    contentDescription = stringResource(R.string.cd_edit_promo),
                    modifier = Modifier.padding(start = 4.dp)
                )
            }

            if (promo.hasConflict && promo.selected) {
                ConflictBadgeRow(
                    existingName = promo.conflictExistingName,
                    resolution = promo.conflictResolution,
                    onToggleResolution = {
                        val next = if (promo.conflictResolution == ConflictResolutionMode.OVERWRITE_EXISTING) {
                            ConflictResolutionMode.ADD_AS_NEW
                        } else {
                            ConflictResolutionMode.OVERWRITE_EXISTING
                        }
                        onChange(promo.copy(conflictResolution = next))
                    }
                )
            }

            AnimatedVisibility(visible = expanded) {
                Column(
                    modifier = Modifier.padding(top = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    HorizontalDivider()
                    OutlinedTextField(
                        value = promo.parentDebtName,
                        onValueChange = { onChange(promo.copy(parentDebtName = it)) },
                        label = { Text(stringResource(R.string.review_promo_parent_required), maxLines = 1, softWrap = false) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = promo.name,
                        onValueChange = { onChange(promo.copy(name = it)) },
                        label = { Text(stringResource(R.string.review_promo_name_required), maxLines = 1, softWrap = false) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = balText,
                            onValueChange = { raw ->
                                balText = raw
                                Formatters.parseDollarsToCents(raw)?.let { cents ->
                                    onChange(promo.copy(currentBalanceCents = cents, originalBalanceCents = maxOf(cents, promo.originalBalanceCents)))
                                }
                            },
                            label = { Text(stringResource(R.string.label_balance_dollars), maxLines = 1, softWrap = false) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = monthsText,
                            onValueChange = { raw ->
                                val filtered = raw.filter(Char::isDigit).take(3)
                                monthsText = filtered
                                filtered.toIntOrNull()?.coerceIn(1, 120)?.let { m ->
                                    val newEnd = LocalDate.ofEpochDay(promo.startDateEpochDay).plusMonths(m.toLong())
                                    endDateText = newEnd.toString()
                                    onChange(promo.copy(financingMonths = m, promoEndDateEpochDay = newEnd.toEpochDay()))
                                }
                            },
                            label = { Text(stringResource(R.string.review_promo_term_mo), maxLines = 1, softWrap = false) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    OutlinedTextField(
                        value = endDateText,
                        onValueChange = { raw ->
                            endDateText = raw
                            runCatching { LocalDate.parse(raw.trim()) }.getOrNull()?.let { d ->
                                onChange(promo.copy(promoEndDateEpochDay = d.toEpochDay()))
                            }
                        },
                        label = { Text(stringResource(R.string.review_promo_end_date_label), maxLines = 1, softWrap = false) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(R.string.review_promo_create_budget_item),
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f)
                        )
                        Switch(
                            checked = promo.autoBudgetMonthly,
                            onCheckedChange = { onChange(promo.copy(autoBudgetMonthly = it)) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ImportGoalRow(
    goal: ImportGoalDraft,
    expanded: Boolean,
    onToggleExpand: () -> Unit,
    onChange: (ImportGoalDraft) -> Unit
) {
    val finance = LocalFinanceColors.current
    var targetText by remember(goal.key) { mutableStateOf(Formatters.centsToInputString(goal.targetAmountCents)) }
    var savedText by remember(goal.key) { mutableStateOf(Formatters.centsToInputString(goal.savedAmountCents)) }
    var dateText by remember(goal.key) { mutableStateOf(LocalDate.ofEpochDay(goal.targetDateEpochDay).toString()) }

    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        border = BorderStroke(
            1.dp,
            if (goal.selected && !goal.isValid) finance.expense else MaterialTheme.colorScheme.outlineVariant
        )
    ) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onToggleExpand),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Checkbox(
                    checked = goal.selected,
                    onCheckedChange = { onChange(goal.copy(selected = it)) }
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = goal.name.ifBlank { stringResource(R.string.review_untitled_goal) },
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = if (goal.includeInPaycheckPlan) {
                            stringResource(
                                R.string.review_goal_meta_plan,
                                Formatters.formatCents(goal.savedAmountCents),
                                LocalDate.ofEpochDay(goal.targetDateEpochDay).toString()
                            )
                        } else {
                            stringResource(
                                R.string.review_goal_meta_manual,
                                Formatters.formatCents(goal.savedAmountCents)
                            )
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Text(
                    text = Formatters.formatCents(goal.targetAmountCents),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    softWrap = false
                )
                Icon(
                    imageVector = if (expanded) AppIcons.ExpandLess else AppIcons.ExpandMore,
                    contentDescription = stringResource(R.string.cd_edit_goal),
                    modifier = Modifier.padding(start = 4.dp)
                )
            }

            if (goal.hasConflict && goal.selected) {
                ConflictBadgeRow(
                    existingName = goal.conflictExistingName,
                    resolution = goal.conflictResolution,
                    onToggleResolution = {
                        val next = if (goal.conflictResolution == ConflictResolutionMode.OVERWRITE_EXISTING) {
                            ConflictResolutionMode.ADD_AS_NEW
                        } else {
                            ConflictResolutionMode.OVERWRITE_EXISTING
                        }
                        onChange(goal.copy(conflictResolution = next))
                    }
                )
            }

            AnimatedVisibility(visible = expanded) {
                Column(
                    modifier = Modifier.padding(top = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    HorizontalDivider()
                    OutlinedTextField(
                        value = goal.name,
                        onValueChange = { onChange(goal.copy(name = it)) },
                        label = { Text(stringResource(R.string.goal_name_required), maxLines = 1, softWrap = false) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = targetText,
                            onValueChange = { raw ->
                                targetText = raw
                                Formatters.parseDollarsToCents(raw)?.let { cents ->
                                    onChange(goal.copy(targetAmountCents = cents))
                                }
                            },
                            label = { Text(stringResource(R.string.goal_target_required), maxLines = 1, softWrap = false) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = savedText,
                            onValueChange = { raw ->
                                savedText = raw
                                Formatters.parseDollarsToCents(raw)?.let { cents ->
                                    onChange(goal.copy(savedAmountCents = cents))
                                }
                            },
                            label = { Text(stringResource(R.string.goal_saved_dollars), maxLines = 1, softWrap = false) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.goal_auto_budget_title),
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                text = stringResource(R.string.review_goal_manual_hint),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Switch(
                            checked = goal.includeInPaycheckPlan,
                            onCheckedChange = { onChange(goal.copy(includeInPaycheckPlan = it)) }
                        )
                    }
                    if (goal.includeInPaycheckPlan) {
                        OutlinedTextField(
                            value = dateText,
                            onValueChange = { raw ->
                                dateText = raw
                                runCatching { LocalDate.parse(raw.trim()) }.getOrNull()?.let { d ->
                                    onChange(goal.copy(targetDateEpochDay = d.toEpochDay()))
                                }
                            },
                            label = { Text(stringResource(R.string.review_goal_target_date_label), maxLines = 1, softWrap = false) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PickExistingMergeTargetDialog(
    importedName: String,
    currentTargetKind: MergeTargetKind?,
    currentTargetId: Long?,
    existingAccounts: List<BankAccountEntity>,
    existingDebts: List<DebtEntity>,
    preferDebtsFirst: Boolean,
    onSelect: (MergeTargetKind?, Long?) -> Unit,
    onDismiss: () -> Unit
) {
    val finance = LocalFinanceColors.current
    var selectedKind by remember(currentTargetKind, currentTargetId) { mutableStateOf(currentTargetKind) }
    var selectedId by remember(currentTargetKind, currentTargetId) { mutableStateOf(currentTargetId) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = stringResource(R.string.review_assoc_title),
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = stringResource(R.string.review_assoc_desc, importedName),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                val isNewSelected = selectedKind == null || selectedId == null
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (isNewSelected) {
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerLow
                    },
                    border = BorderStroke(
                        1.dp,
                        if (isNewSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            selectedKind = null
                            selectedId = null
                        }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = isNewSelected,
                            onClick = {
                                selectedKind = null
                                selectedId = null
                            }
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.review_assoc_import_new_title),
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = stringResource(R.string.review_assoc_import_new_desc),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                val alreadySfinSuffix = stringResource(R.string.review_assoc_already_sfin)
                @Composable
                fun renderTargetRow(
                    title: String,
                    typeDisplayName: String,
                    balanceCents: Long,
                    alreadyLinked: Boolean,
                    isSelected: Boolean,
                    onClick: () -> Unit
                ) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (isSelected) {
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerLow
                        },
                        border = BorderStroke(
                            1.dp,
                            if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(onClick = onClick)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(selected = isSelected, onClick = onClick)
                            Spacer(modifier = Modifier.width(6.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = title,
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = buildString {
                                        append(typeDisplayName)
                                        append(" • ")
                                        append(Formatters.formatCents(balanceCents))
                                        if (alreadyLinked) append(alreadySfinSuffix)
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (alreadyLinked) finance.warning else MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                @Composable
                fun renderAccountsSection() {
                    if (existingAccounts.isNotEmpty()) {
                        Text(
                            text = stringResource(R.string.review_assoc_bank_section),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                        existingAccounts.forEach { acc ->
                            renderTargetRow(
                                title = acc.name,
                                typeDisplayName = acc.type.localizedName(),
                                balanceCents = acc.balanceCents,
                                alreadyLinked = acc.isSimpleFinSynced,
                                isSelected = selectedKind == MergeTargetKind.BANK_ACCOUNT && selectedId == acc.id,
                                onClick = {
                                    selectedKind = MergeTargetKind.BANK_ACCOUNT
                                    selectedId = acc.id
                                }
                            )
                        }
                    }
                }

                @Composable
                fun renderDebtsSection() {
                    if (existingDebts.isNotEmpty()) {
                        Text(
                            text = stringResource(R.string.picker_cards_and_loans),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                        existingDebts.forEach { d ->
                            renderTargetRow(
                                title = d.name,
                                typeDisplayName = d.debtType.localizedName(),
                                balanceCents = d.currentBalanceCents,
                                alreadyLinked = d.isSimpleFinSynced,
                                isSelected = selectedKind == MergeTargetKind.DEBT && selectedId == d.id,
                                onClick = {
                                    selectedKind = MergeTargetKind.DEBT
                                    selectedId = d.id
                                }
                            )
                        }
                    }
                }

                if (preferDebtsFirst) {
                    renderDebtsSection()
                    renderAccountsSection()
                } else {
                    renderAccountsSection()
                    renderDebtsSection()
                }
            }
        },
        confirmButton = {
            Button(onClick = { onSelect(selectedKind, selectedId) }) {
                Text(
                    text = stringResource(if (selectedId != null) R.string.review_assoc_confirm_merge else R.string.review_assoc_confirm_new),
                    maxLines = 1,
                    softWrap = false
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel), maxLines = 1, softWrap = false)
            }
        }
    )
}
