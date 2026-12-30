package com.danielsapps.budget1337.ui.screens

import android.app.DatePickerDialog
import androidx.annotation.StringRes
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
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenu
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
import com.danielsapps.budget1337.data.model.BankAccountType
import com.danielsapps.budget1337.data.model.DebtAccountType
import com.danielsapps.budget1337.data.repository.AccountItemFilterMode
import com.danielsapps.budget1337.domain.DebtBalanceBreakdown
import com.danielsapps.budget1337.domain.DebtInterestEngine
import com.danielsapps.budget1337.domain.DebtPriorityManager
import com.danielsapps.budget1337.domain.Formatters
import com.danielsapps.budget1337.domain.GoalPaycheckSummary
import com.danielsapps.budget1337.domain.PaycheckPlanner
import com.danielsapps.budget1337.export.MergeTargetKind
import com.danielsapps.budget1337.sync.SelectedSimpleFinItem
import com.danielsapps.budget1337.sync.SimpleFinClient
import com.danielsapps.budget1337.ui.RemoteSimpleFinCandidate
import com.danielsapps.budget1337.ui.components.AutoSizeSingleLineText
import com.danielsapps.budget1337.ui.components.BadgeChip
import com.danielsapps.budget1337.ui.components.EmptyStateView
import com.danielsapps.budget1337.ui.components.LinkSimpleFinAccountDialog
import com.danielsapps.budget1337.ui.components.QuickAccountCategoryDialog
import com.danielsapps.budget1337.ui.components.SectionHeaderBar
import com.danielsapps.budget1337.ui.components.SimpleFinAccountItemsDialog
import com.danielsapps.budget1337.ui.components.SimpleFinSyncIconButton
import com.danielsapps.budget1337.ui.components.SummaryMetricCard
import com.danielsapps.budget1337.ui.components.TappableCategoryBadge
import com.danielsapps.budget1337.ui.components.ThemeCycleIconButton
import com.danielsapps.budget1337.ui.components.UnifiedAccountCategory
import com.danielsapps.budget1337.ui.components.UnifiedAccountCategoryChips
import com.danielsapps.budget1337.ui.components.toDisplayRow
import com.danielsapps.budget1337.ui.i18n.LocalizedException
import com.danielsapps.budget1337.ui.i18n.UiText
import com.danielsapps.budget1337.ui.i18n.pluralString
import com.danielsapps.budget1337.ui.theme.AppIcons
import com.danielsapps.budget1337.ui.theme.LocalFinanceColors
import com.danielsapps.budget1337.ui.theme.ThemeMode
import java.time.LocalDate

private enum class AccountsSectionFilter(@param:StringRes val labelRes: Int) {
    ALL(R.string.acct_filter_all),
    CASH_SAVINGS(R.string.acct_filter_cash_savings),
    INVESTMENTS(R.string.acct_filter_investments),
    CREDIT_LOANS(R.string.acct_filter_credit_loans),
    GOALS(R.string.acct_filter_goals)
}

@Composable
fun AccountsGoalsScreen(
    accounts: List<BankAccountEntity>,
    accountTransactionCounts: Map<Long, Int> = emptyMap(),
    goals: List<SavingsGoalEntity>,
    goalContributions: List<GoalContributionEntity>,
    goalSummaries: List<GoalPaycheckSummary>,
    allBudgetItems: List<BudgetItemEntity>,
    allOccurrences: List<OccurrenceRecordEntity>,
    totalCheckingCents: Long,
    totalSavingsCents: Long,
    totalGoalTargetCents: Long,
    totalGoalSavedCents: Long,
    themeMode: ThemeMode,
    onCycleThemeMode: () -> Unit,
    onSaveAccount: (BankAccountEntity) -> Unit,
    onDeleteAccount: (BankAccountEntity) -> Unit,
    onSetAccountBalance: (BankAccountEntity, Long, String) -> Unit,
    onAdjustAccountBalance: (BankAccountEntity, Long, String) -> Unit,
    onTransferBetweenAccounts: (BankAccountEntity, BankAccountEntity, Long, String) -> Unit,
    onSaveGoal: (SavingsGoalEntity) -> Unit,
    onDeleteGoal: (SavingsGoalEntity) -> Unit,
    onRecordGoalContribution: (SavingsGoalEntity, Long, Long?, Boolean, String) -> Unit,
    debts: List<DebtEntity> = emptyList(),
    debtBreakdowns: Map<Long, DebtBalanceBreakdown> = emptyMap(),
    debtTransactionCounts: Map<Long, Int> = emptyMap(),
    totalInvestmentsCents: Long = accounts.filter { it.type.isInvestmentOrBenefit }.sumOf { it.balanceCents },
    totalAssetsCents: Long = totalCheckingCents + totalSavingsCents + totalInvestmentsCents,
    netWorthCents: Long = totalAssetsCents - debts.sumOf { it.currentBalanceCents },
    onSaveDebt: (DebtEntity) -> Unit = {},
    onDeleteDebt: (DebtEntity) -> Unit = {},
    onRecordManualDebtPayment: (DebtEntity, Long, String) -> Unit = { _, _, _ -> },
    onRecordManualDebtCharge: (DebtEntity, Long, String) -> Unit = { _, _, _ -> },
    onApplyMonthlyInterestNow: (DebtEntity) -> Unit = {},
    onUpdateLinkedPaymentAmount: (BudgetItemEntity, Long) -> Unit = { _, _ -> },
    onCreateLinkedRecurringPayment: (DebtEntity) -> Unit = {},
    onSaveDebtPromo: (DebtPromoEntity, Boolean, Boolean) -> Unit = { _, _, _ -> },
    onLoadAccountItemsPage: suspend (Long, String, AccountItemFilterMode, Int, Int) -> List<AccountTransactionEntity> = { _, _, _, _, _ -> emptyList() },
    onLoadDebtItemsPage: suspend (Long, String, AccountItemFilterMode, Int, Int) -> List<DebtTransactionEntity> = { _, _, _, _, _ -> emptyList() },
    onLoadRecentDebtTransactions: suspend (Long) -> List<DebtTransactionEntity> = { emptyList() },
    onConvertAccountToDebt: (BankAccountEntity, DebtAccountType, Int, Long, Int, Boolean, Int, String?, Long?, String?) -> Unit = { _, _, _, _, _, _, _, _, _, _ -> },
    onConvertDebtToAccount: (DebtEntity, BankAccountType, Boolean, String?, Long?, String?) -> Unit = { _, _, _, _, _, _ -> },
    onAddRecurringFromSelectedItems: (List<SelectedSimpleFinItem>) -> Unit = {},
    onMatchTransactionToOccurrence: (String, Long, LocalDate, BudgetItemEntity, LocalDate, () -> Unit) -> Unit = { _, _, _, _, _, done -> done() },
    onUnmatchTransaction: (String, () -> Unit) -> Unit = { _, done -> done() },
    onUndoAccountTransaction: (Long, () -> Unit) -> Unit = { _, done -> done() },
    onUndoDebtTransaction: (Long, () -> Unit) -> Unit = { _, done -> done() },
    onUndoGoalContribution: (Long) -> Unit = {},
    onToggleDebtPriority: (DebtEntity) -> Unit = {},
    simpleFinConnected: Boolean = false,
    isSimpleFinSyncing: Boolean = false,
    onSyncSimpleFin: () -> Unit = {},
    onCheckNewSimpleFinAccounts: () -> Unit = {},
    onFetchRemoteSimpleFin: suspend () -> Result<List<RemoteSimpleFinCandidate>> = {
        Result.failure(
            LocalizedException(
                UiText.StringResource(R.string.debt_sfin_not_configured),
                "SimpleFIN not configured"
            )
        )
    },
    onMergeLocalWithExistingSimpleFin: (MergeTargetKind, Long, MergeTargetKind, Long) -> Unit = { _, _, _, _ -> },
    onLinkLocalWithRemoteSimpleFin: (MergeTargetKind, Long, RemoteSimpleFinCandidate) -> Unit = { _, _, _ -> }
) {
    val context = LocalContext.current
    val finance = LocalFinanceColors.current
    var sectionFilter by remember { mutableStateOf(AccountsSectionFilter.ALL) }
    var searchQuery by remember { mutableStateOf("") }

    var showAddChoiceDialog by remember { mutableStateOf(false) }
    var showEditAccountDialog by remember { mutableStateOf(false) }
    var editingAccount by remember { mutableStateOf<BankAccountEntity?>(null) }
    var setBalanceAccount by remember { mutableStateOf<BankAccountEntity?>(null) }
    var adjustAccount by remember { mutableStateOf<BankAccountEntity?>(null) }
    var viewingItemsAccount by remember { mutableStateOf<BankAccountEntity?>(null) }
    var deletingAccount by remember { mutableStateOf<BankAccountEntity?>(null) }
    var quickReclassifyAccount by remember { mutableStateOf<BankAccountEntity?>(null) }
    var linkingSimpleFinAccount by remember { mutableStateOf<BankAccountEntity?>(null) }
    var showTransferDialog by remember { mutableStateOf(false) }

    var showEditDebtDialog by remember { mutableStateOf(false) }
    var editingDebt by remember { mutableStateOf<DebtEntity?>(null) }
    var detailDebtId by remember { mutableStateOf<Long?>(null) }
    var viewingItemsDebt by remember { mutableStateOf<DebtEntity?>(null) }
    var quickReclassifyDebt by remember { mutableStateOf<DebtEntity?>(null) }
    var linkingSimpleFinDebt by remember { mutableStateOf<DebtEntity?>(null) }
    var paymentDebt by remember { mutableStateOf<DebtEntity?>(null) }
    var deletingDebt by remember { mutableStateOf<DebtEntity?>(null) }
    var promoParentDebt by remember { mutableStateOf<DebtEntity?>(null) }

    val canLinkToSimpleFin = remember(simpleFinConnected, accounts, debts) {
        simpleFinConnected ||
            accounts.any { it.isSimpleFinSynced } ||
            debts.any { it.isSimpleFinSynced }
    }

    var showAddGoalDialog by remember { mutableStateOf(false) }
    var editingGoal by remember { mutableStateOf<SavingsGoalEntity?>(null) }
    var contributingGoal by remember { mutableStateOf<SavingsGoalEntity?>(null) }
    var historyGoal by remember { mutableStateOf<SavingsGoalEntity?>(null) }
    var deletingGoal by remember { mutableStateOf<SavingsGoalEntity?>(null) }

    val accountMap = remember(accounts) { accounts.associateBy { it.id } }
    val summaryByGoalId = remember(goalSummaries) { goalSummaries.associateBy { it.goal.id } }
    val normalizedQuery = searchQuery.trim().lowercase()
    val filteredAccounts = remember(accounts, normalizedQuery) {
        if (normalizedQuery.isEmpty()) {
            accounts
        } else {
            accounts.filter {
                it.name.lowercase().contains(normalizedQuery) ||
                    it.type.displayName.lowercase().contains(normalizedQuery) ||
                    it.notes.lowercase().contains(normalizedQuery)
            }
        }
    }
    val filteredDebts = remember(debts, normalizedQuery) {
        val base = if (normalizedQuery.isEmpty()) {
            debts
        } else {
            debts.filter {
                it.name.lowercase().contains(normalizedQuery) ||
                    it.debtType.displayName.lowercase().contains(normalizedQuery) ||
                    it.notes.lowercase().contains(normalizedQuery)
            }
        }
        base.sortedWith(DebtPriorityManager.displayComparator)
    }
    val cashAndSavingsAccounts = remember(filteredAccounts) { filteredAccounts.filter { it.type.isCashOrSavingsGroup } }
    val investmentAccounts = remember(filteredAccounts) { filteredAccounts.filter { it.type.isInvestmentOrBenefit } }
    val totalCashAndSavingsCents = totalCheckingCents + totalSavingsCents
    val totalDebtCents = remember(debts) { debts.sumOf { it.currentBalanceCents } }
    val detailDebt = remember(detailDebtId, debts) { debts.find { it.id == detailDebtId } }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                ),
                title = {
                    Column {
                        Text(
                            text = stringResource(R.string.nav_accounts),
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = stringResource(R.string.acct_subtitle),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                },
                actions = {
                    if (simpleFinConnected) {
                        SimpleFinSyncIconButton(
                            isSyncing = isSimpleFinSyncing,
                            onSync = onSyncSimpleFin,
                            onCheckNewAccounts = onCheckNewSimpleFinAccounts
                        )
                    }
                    ThemeCycleIconButton(
                        themeMode = themeMode,
                        onCycleThemeMode = onCycleThemeMode
                    )
                }
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item(key = "accounts_metrics", contentType = "metrics") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SummaryMetricCard(
                        label = stringResource(R.string.acct_filter_cash_savings),
                        amountText = Formatters.formatCents(totalCashAndSavingsCents),
                        accentColor = MaterialTheme.colorScheme.primary,
                        subtitle = pluralString(cashAndSavingsAccounts.size, R.string.count_account_one, R.string.count_account_other),
                        modifier = Modifier.weight(1f)
                    )
                    if (investmentAccounts.isNotEmpty() || totalInvestmentsCents > 0L) {
                        SummaryMetricCard(
                            label = stringResource(R.string.acct_metric_invested_hsa),
                            amountText = Formatters.formatCents(totalInvestmentsCents),
                            accentColor = MaterialTheme.colorScheme.tertiary,
                            subtitle = pluralString(investmentAccounts.size, R.string.count_account_one, R.string.count_account_other),
                            modifier = Modifier.weight(1f)
                        )
                    } else {
                        SummaryMetricCard(
                            label = stringResource(R.string.acct_metric_goals_saved),
                            amountText = Formatters.formatCents(totalGoalSavedCents),
                            accentColor = MaterialTheme.colorScheme.tertiary,
                            subtitle = if (totalGoalTargetCents > 0L) {
                                stringResource(R.string.label_of_amount, Formatters.formatCents(totalGoalTargetCents))
                            } else {
                                pluralString(goals.size, R.string.count_goal_one, R.string.count_goal_other)
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    SummaryMetricCard(
                        label = stringResource(R.string.acct_metric_net_worth),
                        amountText = Formatters.formatSignedCents(netWorthCents),
                        accentColor = if (netWorthCents >= 0L) finance.income else finance.expense,
                        subtitle = if (totalDebtCents > 0L) {
                            stringResource(R.string.acct_metric_debts_sub, Formatters.formatCents(totalDebtCents))
                        } else {
                            stringResource(R.string.acct_metric_assets_sub, Formatters.formatCents(totalAssetsCents))
                        },
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            if (accounts.size + debts.size > 5) {
                item(key = "accounts_search", contentType = "search") {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = { Text(stringResource(R.string.acct_search_placeholder), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        leadingIcon = { Icon(AppIcons.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
                        trailingIcon = {
                            if (searchQuery.isNotEmpty()) {
                                IconButton(onClick = { searchQuery = "" }) {
                                    Icon(AppIcons.Close, contentDescription = stringResource(R.string.cd_clear_search), modifier = Modifier.size(18.dp))
                                }
                            }
                        },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            item(key = "accounts_section_filter", contentType = "filter_bar") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AccountsSectionFilter.entries.forEach { filter ->
                        FilterChip(
                            selected = sectionFilter == filter,
                            onClick = { sectionFilter = filter },
                            label = { Text(stringResource(filter.labelRes), maxLines = 1, softWrap = false) }
                        )
                    }
                }
            }

            item(key = "accounts_quick_actions", contentType = "action_bar") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilledTonalButton(
                        onClick = { showAddChoiceDialog = true },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(AppIcons.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(stringResource(R.string.acct_action_account), maxLines = 1, softWrap = false)
                    }
                    Button(
                        onClick = {
                            editingGoal = null
                            showAddGoalDialog = true
                        },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(AppIcons.Flag, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(stringResource(R.string.acct_action_new_goal), maxLines = 1, softWrap = false)
                    }
                    if (accounts.size >= 2) {
                        OutlinedButton(
                            onClick = { showTransferDialog = true },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp)
                        ) {
                            Icon(AppIcons.SwapHoriz, contentDescription = stringResource(R.string.cd_transfer_between_accounts), modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }

            // --- 1. CASH & SAVINGS ---
            if (sectionFilter == AccountsSectionFilter.ALL || sectionFilter == AccountsSectionFilter.CASH_SAVINGS) {
                item(key = "header_cash", contentType = "section_header") {
                    SectionHeaderBar(
                        title = stringResource(R.string.acct_header_cash, cashAndSavingsAccounts.size),
                        trailing = Formatters.formatCents(totalCashAndSavingsCents)
                    )
                }

                if (cashAndSavingsAccounts.isEmpty()) {
                    item(key = "empty_cash", contentType = "empty_state") {
                        EmptyStateView(
                            icon = AppIcons.AccountBalanceWallet,
                            title = stringResource(R.string.acct_empty_cash_title),
                            message = stringResource(R.string.acct_empty_cash_msg)
                        )
                    }
                } else {
                    items(cashAndSavingsAccounts, key = { "cash_${it.id}" }, contentType = { "bank_account" }) { account ->
                        BankAccountCard(
                            account = account,
                            itemCount = accountTransactionCounts[account.id] ?: 0,
                            onSetBalance = { setBalanceAccount = account },
                            onAdjust = { adjustAccount = account },
                            onViewItems = { viewingItemsAccount = account },
                            onChangeCategory = { quickReclassifyAccount = account },
                            onEdit = {
                                editingAccount = account
                                showEditAccountDialog = true
                            },
                            onDelete = { deletingAccount = account },
                            onLinkSimpleFin = if (canLinkToSimpleFin && !account.isSimpleFinSynced) {
                                { linkingSimpleFinAccount = account }
                            } else {
                                null
                            }
                        )
                    }
                }
            }

            // --- 2. INVESTMENTS, RETIREMENT & HSA ---
            val showInvestmentsSection = sectionFilter == AccountsSectionFilter.INVESTMENTS ||
                (sectionFilter == AccountsSectionFilter.ALL && investmentAccounts.isNotEmpty())
            if (showInvestmentsSection) {
                item(key = "header_investments", contentType = "section_header") {
                    SectionHeaderBar(
                        title = stringResource(R.string.acct_header_investments, investmentAccounts.size),
                        trailing = Formatters.formatCents(totalInvestmentsCents)
                    )
                }

                if (investmentAccounts.isEmpty()) {
                    item(key = "empty_investments", contentType = "empty_state") {
                        EmptyStateView(
                            icon = AppIcons.TrendingUp,
                            title = stringResource(R.string.acct_empty_investments_title),
                            message = stringResource(R.string.acct_empty_investments_msg)
                        )
                    }
                } else {
                    items(investmentAccounts, key = { "inv_${it.id}" }, contentType = { "bank_account" }) { account ->
                        BankAccountCard(
                            account = account,
                            itemCount = accountTransactionCounts[account.id] ?: 0,
                            onSetBalance = { setBalanceAccount = account },
                            onAdjust = { adjustAccount = account },
                            onViewItems = { viewingItemsAccount = account },
                            onChangeCategory = { quickReclassifyAccount = account },
                            onEdit = {
                                editingAccount = account
                                showEditAccountDialog = true
                            },
                            onDelete = { deletingAccount = account },
                            onLinkSimpleFin = if (canLinkToSimpleFin && !account.isSimpleFinSynced) {
                                { linkingSimpleFinAccount = account }
                            } else {
                                null
                            }
                        )
                    }
                }
            }

            // --- 3. CREDIT & LOANS (synced with Bills & Debts) ---
            val showCreditSection = sectionFilter == AccountsSectionFilter.CREDIT_LOANS ||
                (sectionFilter == AccountsSectionFilter.ALL && filteredDebts.isNotEmpty())
            if (showCreditSection) {
                item(key = "header_credit", contentType = "section_header") {
                    SectionHeaderBar(
                        title = stringResource(R.string.acct_header_credit, filteredDebts.size),
                        trailing = Formatters.formatCents(totalDebtCents)
                    )
                }

                if (filteredDebts.isEmpty()) {
                    item(key = "empty_credit", contentType = "empty_state") {
                        EmptyStateView(
                            icon = AppIcons.CreditCard,
                            title = stringResource(R.string.acct_empty_credit_title),
                            message = stringResource(R.string.acct_empty_credit_msg)
                        )
                    }
                } else {
                    items(filteredDebts, key = { "acct_debt_${it.id}" }, contentType = { "debt_account" }) { debt ->
                        val breakdown = debtBreakdowns[debt.id]
                        AccountDebtCard(
                            debt = debt,
                            breakdown = breakdown,
                            itemCount = debtTransactionCounts[debt.id] ?: 0,
                            onTogglePriority = { onToggleDebtPriority(debt) },
                            onOpenPayoffPlan = { detailDebtId = debt.id },
                            onViewItems = { viewingItemsDebt = debt },
                            onChangeCategory = { quickReclassifyDebt = debt },
                            onLogPayment = { paymentDebt = debt },
                            onAddPromo = { promoParentDebt = debt },
                            onEdit = {
                                editingDebt = debt
                                showEditDebtDialog = true
                            },
                            onDelete = { deletingDebt = debt },
                            onLinkSimpleFin = if (canLinkToSimpleFin && !debt.isSimpleFinSynced) {
                                { linkingSimpleFinDebt = debt }
                            } else {
                                null
                            }
                        )
                    }
                }
            }

            // --- 4. SAVINGS GOALS ---
            if (sectionFilter == AccountsSectionFilter.ALL || sectionFilter == AccountsSectionFilter.GOALS) {
                item(key = "header_goals", contentType = "section_header") {
                    SectionHeaderBar(
                        title = stringResource(R.string.acct_header_goals, goals.size),
                        trailing = if (totalGoalTargetCents > 0L) {
                            stringResource(
                                R.string.label_amount_to_go,
                                Formatters.formatCents((totalGoalTargetCents - totalGoalSavedCents).coerceAtLeast(0L))
                            )
                        } else {
                            ""
                        }
                    )
                }

                if (goals.isEmpty()) {
                    item(key = "empty_goals", contentType = "empty_state") {
                        EmptyStateView(
                            icon = AppIcons.Savings,
                            title = stringResource(R.string.acct_empty_goals_title),
                            message = stringResource(R.string.acct_empty_goals_msg)
                        )
                    }
                } else {
                    items(goals, key = { "goal_${it.id}" }, contentType = { "savings_goal" }) { goal ->
                        val summary = summaryByGoalId[goal.id] ?: PaycheckPlanner.computeGoalSummary(
                            goal = goal,
                            items = allBudgetItems,
                            records = allOccurrences,
                            contributions = goalContributions
                        )
                        SavingsGoalCard(
                            goal = goal,
                            summary = summary,
                            linkedAccount = goal.linkedAccountId?.let { accountMap[it] },
                            onContribute = { contributingGoal = goal },
                            onHistory = { historyGoal = goal },
                            onEdit = {
                                editingGoal = goal
                                showAddGoalDialog = true
                            },
                            onDelete = { deletingGoal = goal }
                        )
                    }
                }
            }

            item(key = "bottom_spacer", contentType = "spacer") { Spacer(modifier = Modifier.height(32.dp)) }
        }
    }

    // --- DIALOGS ---

    if (showAddChoiceDialog) {
        AlertDialog(
            onDismissRequest = { showAddChoiceDialog = false },
            title = { Text(stringResource(R.string.acct_add_choice_title), fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = stringResource(R.string.acct_add_choice_msg),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Button(
                        onClick = {
                            showAddChoiceDialog = false
                            editingAccount = null
                            showEditAccountDialog = true
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(stringResource(R.string.acct_add_choice_bank), maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                    FilledTonalButton(
                        onClick = {
                            showAddChoiceDialog = false
                            editingDebt = null
                            showEditDebtDialog = true
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(stringResource(R.string.acct_add_choice_debt), maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                    if (simpleFinConnected) {
                        OutlinedButton(
                            onClick = {
                                showAddChoiceDialog = false
                                onCheckNewSimpleFinAccounts()
                            },
                            enabled = !isSimpleFinSyncing,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(AppIcons.CloudSync, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.acct_add_choice_simplefin), maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { showAddChoiceDialog = false }) {
                    Text(stringResource(R.string.action_cancel), maxLines = 1, softWrap = false)
                }
            }
        )
    }

    if (showEditAccountDialog) {
        AddEditBankAccountDialog(
            initialAccount = editingAccount,
            onDismiss = { showEditAccountDialog = false },
            onSave = { account ->
                onSaveAccount(account)
                showEditAccountDialog = false
            },
            onSaveNewDebt = { newDebt ->
                onSaveDebt(newDebt)
                showEditAccountDialog = false
            },
            onConvertToDebt = { debtType, aprBps, minPay, dueDay, newName, newBal, newNotes ->
                editingAccount?.let { acc ->
                    onConvertAccountToDebt(acc, debtType, aprBps, minPay, dueDay, false, 1, newName, newBal, newNotes)
                }
                showEditAccountDialog = false
            },
            onLinkSimpleFin = editingAccount?.takeIf { canLinkToSimpleFin && !it.isSimpleFinSynced }?.let { acc ->
                {
                    showEditAccountDialog = false
                    linkingSimpleFinAccount = acc
                }
            }
        )
    }

    if (showEditDebtDialog) {
        AddEditDebtDialog(
            initialDebt = editingDebt,
            onDismiss = { showEditDebtDialog = false },
            onSave = { debt ->
                onSaveDebt(debt)
                showEditDebtDialog = false
            },
            onSaveNewAccount = { newAcc ->
                onSaveAccount(newAcc)
                showEditDebtDialog = false
            },
            onConvertToAccount = { accType, isDefault, newName, newBal, newNotes ->
                editingDebt?.let { d ->
                    onConvertDebtToAccount(d, accType, isDefault, newName, newBal, newNotes)
                }
                showEditDebtDialog = false
            },
            onLinkSimpleFin = editingDebt?.takeIf { canLinkToSimpleFin && !it.isSimpleFinSynced }?.let { d ->
                {
                    showEditDebtDialog = false
                    linkingSimpleFinDebt = d
                }
            }
        )
    }

    linkingSimpleFinAccount?.let { acc ->
        LinkSimpleFinAccountDialog(
            sourceName = acc.name,
            sourceTypeLabel = acc.type.localizedName(),
            sourceBalanceCents = acc.balanceCents,
            sourceKind = MergeTargetKind.BANK_ACCOUNT,
            sourceId = acc.id,
            allAccounts = accounts,
            allDebts = debts,
            simpleFinConnected = simpleFinConnected,
            onFetchRemoteSimpleFin = onFetchRemoteSimpleFin,
            onMergeWithExistingSimpleFin = { sfKind, sfId ->
                onMergeLocalWithExistingSimpleFin(MergeTargetKind.BANK_ACCOUNT, acc.id, sfKind, sfId)
                linkingSimpleFinAccount = null
            },
            onLinkWithRemoteSimpleFin = { candidate ->
                onLinkLocalWithRemoteSimpleFin(MergeTargetKind.BANK_ACCOUNT, acc.id, candidate)
                linkingSimpleFinAccount = null
            },
            onDismiss = { linkingSimpleFinAccount = null }
        )
    }

    linkingSimpleFinDebt?.let { debt ->
        LinkSimpleFinAccountDialog(
            sourceName = debt.name,
            sourceTypeLabel = debt.debtType.localizedName(),
            sourceBalanceCents = debt.currentBalanceCents,
            sourceKind = MergeTargetKind.DEBT,
            sourceId = debt.id,
            allAccounts = accounts,
            allDebts = debts,
            simpleFinConnected = simpleFinConnected,
            onFetchRemoteSimpleFin = onFetchRemoteSimpleFin,
            onMergeWithExistingSimpleFin = { sfKind, sfId ->
                onMergeLocalWithExistingSimpleFin(MergeTargetKind.DEBT, debt.id, sfKind, sfId)
                linkingSimpleFinDebt = null
            },
            onLinkWithRemoteSimpleFin = { candidate ->
                onLinkLocalWithRemoteSimpleFin(MergeTargetKind.DEBT, debt.id, candidate)
                linkingSimpleFinDebt = null
            },
            onDismiss = { linkingSimpleFinDebt = null }
        )
    }

    quickReclassifyAccount?.let { acc ->
        QuickAccountCategoryDialog(
            accountName = acc.name,
            currentCategory = UnifiedAccountCategory.Bank(acc.type),
            subtitle = stringResource(R.string.acct_reclassify_subtitle),
            onDismiss = { quickReclassifyAccount = null },
            onSelectCategory = { chosen ->
                when (chosen) {
                    is UnifiedAccountCategory.Bank -> {
                        if (chosen.type != acc.type) {
                            onSaveAccount(acc.copy(type = chosen.type, isDefaultForBills = chosen.type.canBeBillDefault && acc.isDefaultForBills))
                        }
                    }
                    is UnifiedAccountCategory.Debt -> {
                        onConvertAccountToDebt(acc, chosen.type, 0, 0L, 1, false, 1, null, null, null)
                    }
                }
                quickReclassifyAccount = null
            }
        )
    }

    quickReclassifyDebt?.let { debt ->
        QuickAccountCategoryDialog(
            accountName = debt.name,
            currentCategory = UnifiedAccountCategory.Debt(debt.debtType),
            subtitle = stringResource(R.string.acct_reclassify_subtitle),
            onDismiss = { quickReclassifyDebt = null },
            onSelectCategory = { chosen ->
                when (chosen) {
                    is UnifiedAccountCategory.Debt -> {
                        if (chosen.type != debt.debtType) {
                            onSaveDebt(debt.copy(debtType = chosen.type))
                        }
                    }
                    is UnifiedAccountCategory.Bank -> {
                        onConvertDebtToAccount(debt, chosen.type, false, null, null, null)
                    }
                }
                quickReclassifyDebt = null
            }
        )
    }

    detailDebt?.let { debt ->
        val linkedItems = allBudgetItems.filter { it.linkedDebtId == debt.id }
        val breakdown = debtBreakdowns[debt.id] ?: DebtInterestEngine.computeDebtBreakdown(debt, emptyList(), linkedItems)
        DebtSimulatorAndDetailDialog(
            debt = debt,
            breakdown = breakdown,
            linkedItems = linkedItems,
            totalTransactionCount = debtTransactionCounts[debt.id] ?: 0,
            onLoadRecentTransactions = { onLoadRecentDebtTransactions(debt.id) },
            onOpenAllItems = {
                detailDebtId = null
                viewingItemsDebt = debt
            },
            onUndoManualTransaction = onUndoDebtTransaction,
            onDismiss = { detailDebtId = null },
            onApplyInterestNow = { onApplyMonthlyInterestNow(debt) },
            onUpdateLinkedPaymentAmount = onUpdateLinkedPaymentAmount,
            onCreateLinkedRecurringPayment = {
                detailDebtId = null
                onCreateLinkedRecurringPayment(debt)
            },
            onAddPromoClick = {
                detailDebtId = null
                promoParentDebt = debt
            },
            onRecordPaymentClick = { paymentDebt = debt }
        )
    }

    promoParentDebt?.let { parentDebt ->
        AddEditPromoSubDebtDialog(
            parentDebt = parentDebt,
            initialPromo = null,
            allBudgetItems = allBudgetItems,
            onDismiss = { promoParentDebt = null },
            onSave = { promo, addToParent, autoBudget ->
                onSaveDebtPromo(promo, addToParent, autoBudget)
                promoParentDebt = null
            }
        )
    }

    paymentDebt?.let { debt ->
        ManualDebtPaymentDialog(
            debt = debt,
            onDismiss = { paymentDebt = null },
            onConfirm = { amountCents, note ->
                onRecordManualDebtPayment(debt, amountCents, note)
                paymentDebt = null
            },
            onConfirmCharge = { chargeCents, note ->
                onRecordManualDebtCharge(debt, chargeCents, note)
                paymentDebt = null
            }
        )
    }

    deletingDebt?.let { debt ->
        AlertDialog(
            onDismissRequest = { deletingDebt = null },
            title = {
                Text(
                    text = stringResource(R.string.bills_delete_named_title, debt.name),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            },
            text = {
                Text(stringResource(R.string.bills_delete_debt_msg))
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteDebt(debt)
                        deletingDebt = null
                    }
                ) {
                    Text(stringResource(R.string.action_delete), maxLines = 1, softWrap = false)
                }
            },
            dismissButton = {
                TextButton(onClick = { deletingDebt = null }) {
                    Text(stringResource(R.string.action_cancel), maxLines = 1, softWrap = false)
                }
            }
        )
    }

    setBalanceAccount?.let { account ->
        SetBalanceDialog(
            account = account,
            onDismiss = { setBalanceAccount = null },
            onConfirm = { newBalance, note ->
                onSetAccountBalance(account, newBalance, note)
                setBalanceAccount = null
            }
        )
    }

    adjustAccount?.let { account ->
        QuickAdjustAccountDialog(
            account = account,
            onDismiss = { adjustAccount = null },
            onConfirm = { delta, note ->
                onAdjustAccountBalance(account, delta, note)
                adjustAccount = null
            }
        )
    }

    if (showTransferDialog && accounts.size >= 2) {
        TransferAccountsDialog(
            accounts = accounts,
            onDismiss = { showTransferDialog = false },
            onConfirm = { from, to, amount, note ->
                onTransferBetweenAccounts(from, to, amount, note)
                showTransferDialog = false
            }
        )
    }

    viewingItemsAccount?.let { account ->
        SimpleFinAccountItemsDialog(
            accountName = account.name,
            categoryLabel = account.type.localizedName(),
            balanceCents = account.balanceCents,
            isDebtAccount = false,
            isSimpleFinSynced = account.isSimpleFinSynced,
            totalItemCount = accountTransactionCounts[account.id] ?: 0,
            holdingsJson = account.holdingsJson,
            allItems = allBudgetItems,
            allOccurrences = allOccurrences,
            loadSavedPage = { query, mode, limit, offset ->
                onLoadAccountItemsPage(account.id, query, mode, limit, offset).map { it.toDisplayRow(context) }
            },
            onDismiss = { viewingItemsAccount = null },
            onAddRecurringFromSelected = { selected ->
                viewingItemsAccount = null
                onAddRecurringFromSelectedItems(selected)
            },
            onMatchToOccurrence = onMatchTransactionToOccurrence,
            onUnmatchTransaction = onUnmatchTransaction,
            onUndoManualTransaction = onUndoAccountTransaction
        )
    }

    viewingItemsDebt?.let { debt ->
        SimpleFinAccountItemsDialog(
            accountName = debt.name,
            categoryLabel = debt.debtType.localizedName(),
            balanceCents = debt.currentBalanceCents,
            isDebtAccount = true,
            isSimpleFinSynced = debt.isSimpleFinSynced,
            totalItemCount = debtTransactionCounts[debt.id] ?: 0,
            holdingsJson = debt.holdingsJson,
            allItems = allBudgetItems,
            allOccurrences = allOccurrences,
            loadSavedPage = { query, mode, limit, offset ->
                onLoadDebtItemsPage(debt.id, query, mode, limit, offset).map { it.toDisplayRow(context) }
            },
            onDismiss = { viewingItemsDebt = null },
            onAddRecurringFromSelected = { selected ->
                viewingItemsDebt = null
                onAddRecurringFromSelectedItems(selected)
            },
            onMatchToOccurrence = onMatchTransactionToOccurrence,
            onUnmatchTransaction = onUnmatchTransaction,
            onUndoManualTransaction = onUndoDebtTransaction
        )
    }

    deletingAccount?.let { account ->
        AlertDialog(
            onDismissRequest = { deletingAccount = null },
            title = {
                Text(
                    text = stringResource(R.string.bills_delete_named_title, account.name),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            },
            text = {
                Text(stringResource(R.string.acct_delete_account_msg))
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteAccount(account)
                        deletingAccount = null
                    }
                ) {
                    Text(stringResource(R.string.action_delete), maxLines = 1, softWrap = false)
                }
            },
            dismissButton = {
                TextButton(onClick = { deletingAccount = null }) {
                    Text(stringResource(R.string.action_cancel), maxLines = 1, softWrap = false)
                }
            }
        )
    }

    if (showAddGoalDialog) {
        AddEditSavingsGoalDialog(
            initialGoal = editingGoal,
            accounts = accounts,
            allBudgetItems = allBudgetItems,
            allOccurrences = allOccurrences,
            goalContributions = goalContributions,
            onDismiss = { showAddGoalDialog = false },
            onSave = { goal ->
                onSaveGoal(goal)
                showAddGoalDialog = false
            }
        )
    }

    contributingGoal?.let { goal ->
        val summary = summaryByGoalId[goal.id]
        GoalContributionDialog(
            goal = goal,
            suggestedPerCheckCents = summary?.suggestedPerCheckCents ?: 0L,
            accounts = accounts,
            linkedAccount = goal.linkedAccountId?.let { accountMap[it] },
            onDismiss = { contributingGoal = null },
            onConfirm = { signedCents, sourceAccountId, syncLinked, note ->
                onRecordGoalContribution(goal, signedCents, sourceAccountId, syncLinked, note)
                contributingGoal = null
            }
        )
    }

    historyGoal?.let { goal ->
        val contribs = remember(goalContributions, goal.id) {
            goalContributions.filter { it.goalId == goal.id }
        }
        GoalHistoryDialog(
            goal = goal,
            contributions = contribs,
            onUndoContribution = onUndoGoalContribution,
            onDismiss = { historyGoal = null }
        )
    }

    deletingGoal?.let { goal ->
        AlertDialog(
            onDismissRequest = { deletingGoal = null },
            title = {
                Text(
                    text = stringResource(R.string.bills_delete_named_title, goal.name),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            },
            text = {
                Text(stringResource(R.string.acct_delete_goal_msg))
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteGoal(goal)
                        deletingGoal = null
                    }
                ) {
                    Text(stringResource(R.string.action_delete), maxLines = 1, softWrap = false)
                }
            },
            dismissButton = {
                TextButton(onClick = { deletingGoal = null }) {
                    Text(stringResource(R.string.action_cancel), maxLines = 1, softWrap = false)
                }
            }
        )
    }
}

@Composable
private fun BankAccountCard(
    account: BankAccountEntity,
    itemCount: Int,
    onSetBalance: () -> Unit,
    onAdjust: () -> Unit,
    onViewItems: () -> Unit,
    onChangeCategory: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onLinkSimpleFin: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val finance = LocalFinanceColors.current
    val holdings = remember(account.holdingsJson) { SimpleFinClient.decodeHoldingsJson(account.holdingsJson) }

    val icon = when (account.type) {
        BankAccountType.CHECKING -> AppIcons.AccountBalance
        BankAccountType.CASH -> AppIcons.AccountBalanceWallet
        BankAccountType.SAVINGS, BankAccountType.MONEY_MARKET, BankAccountType.CD -> AppIcons.Savings
        BankAccountType.HSA -> AppIcons.HealthAndSafety
        BankAccountType.INVESTMENT, BankAccountType.RETIREMENT -> AppIcons.TrendingUp
    }
    val accent = when {
        account.type.isSavingsLike -> finance.income
        account.type.isInvestmentOrBenefit -> MaterialTheme.colorScheme.tertiary
        else -> MaterialTheme.colorScheme.primary
    }
    val badgeBg = when {
        account.type.isSavingsLike -> finance.incomeContainer
        account.type.isInvestmentOrBenefit -> MaterialTheme.colorScheme.tertiaryContainer
        else -> MaterialTheme.colorScheme.primaryContainer
    }
    val badgeFg = when {
        account.type.isSavingsLike -> finance.income
        account.type.isInvestmentOrBenefit -> MaterialTheme.colorScheme.onTertiaryContainer
        else -> MaterialTheme.colorScheme.onPrimaryContainer
    }

    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Header: Icon + Name + Edit/Delete icons
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = account.name,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Row {
                    IconButton(onClick = onEdit, modifier = Modifier.size(32.dp)) {
                        Icon(AppIcons.Edit, contentDescription = stringResource(R.string.action_edit), modifier = Modifier.size(17.dp))
                    }
                    IconButton(onClick = onDelete, modifier = Modifier.size(32.dp)) {
                        Icon(AppIcons.Delete, contentDescription = stringResource(R.string.action_delete), modifier = Modifier.size(17.dp))
                    }
                }
            }

            // Balance + Available balance
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom
            ) {
                AutoSizeSingleLineText(
                    text = Formatters.formatCents(account.balanceCents),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = if (account.balanceCents < 0L) finance.expense else accent,
                    minFontSize = 15.sp,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (account.availableBalanceCents != null && account.availableBalanceCents != account.balanceCents) {
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.label_avail_value, Formatters.formatCents(account.availableBalanceCents)),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                TappableCategoryBadge(
                    text = account.type.localizedName(),
                    containerColor = badgeBg,
                    contentColor = badgeFg,
                    onClick = onChangeCategory
                )
                if (account.isDefaultForBills) {
                    BadgeChip(
                        text = stringResource(R.string.label_default),
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                }
                if (holdings.isNotEmpty()) {
                    BadgeChip(
                        text = pluralString(holdings.size, R.string.count_holding_one, R.string.count_holding_other),
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                }
                if (account.isSimpleFinSynced) {
                    BadgeChip(
                        text = stringResource(R.string.brand_simplefin),
                        containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                        contentColor = MaterialTheme.colorScheme.onTertiaryContainer
                    )
                }
            }

            if (holdings.isNotEmpty()) {
                val tickers = holdings.mapNotNull { it.symbol.takeIf { s -> s.isNotBlank() } }
                if (tickers.isNotEmpty()) {
                    val moreSuffix = if (tickers.size > 4) stringResource(R.string.acct_holdings_more, tickers.size - 4) else ""
                    val preview = tickers.take(4).joinToString(" • ") + moreSuffix
                    Text(
                        text = stringResource(R.string.acct_holdings_preview, preview),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (account.notes.isNotBlank()) {
                Text(
                    text = account.notes,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                FilledTonalButton(
                    onClick = onViewItems,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    Icon(AppIcons.ReceiptLong, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = if (itemCount > 0) stringResource(R.string.label_items_count, itemCount) else stringResource(R.string.label_items),
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                        softWrap = false
                    )
                }
                OutlinedButton(
                    onClick = onSetBalance,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    Text(stringResource(R.string.acct_action_update_balance), style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false)
                }
                OutlinedButton(
                    onClick = onAdjust,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    Text(stringResource(R.string.symbol_plus_minus), style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false)
                }
                if (onLinkSimpleFin != null) {
                    OutlinedButton(
                        onClick = onLinkSimpleFin,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Icon(AppIcons.Link, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(stringResource(R.string.debt_action_link_simplefin), style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false)
                    }
                }
            }
        }
    }
}

@Composable
private fun AccountDebtCard(
    debt: DebtEntity,
    breakdown: DebtBalanceBreakdown?,
    itemCount: Int,
    onTogglePriority: () -> Unit = {},
    onOpenPayoffPlan: () -> Unit,
    onViewItems: () -> Unit,
    onChangeCategory: () -> Unit,
    onLogPayment: () -> Unit,
    onAddPromo: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onLinkSimpleFin: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val finance = LocalFinanceColors.current
    val icon = when (debt.debtType) {
        DebtAccountType.CREDIT_CARD, DebtAccountType.LINE_OF_CREDIT -> AppIcons.CreditCard
        DebtAccountType.MORTGAGE -> AppIcons.Home
        DebtAccountType.LOAN -> AppIcons.AccountBalance
    }

    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        border = BorderStroke(
            width = if (debt.isPriority) 1.5.dp else 1.dp,
            color = if (debt.isPriority) finance.warning.copy(alpha = 0.7f) else MaterialTheme.colorScheme.outlineVariant
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = finance.expense,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = debt.name,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Row {
                    IconButton(onClick = onEdit, modifier = Modifier.size(32.dp)) {
                        Icon(AppIcons.Edit, contentDescription = stringResource(R.string.action_edit), modifier = Modifier.size(17.dp))
                    }
                    IconButton(onClick = onDelete, modifier = Modifier.size(32.dp)) {
                        Icon(AppIcons.Delete, contentDescription = stringResource(R.string.action_delete), modifier = Modifier.size(17.dp))
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom
            ) {
                AutoSizeSingleLineText(
                    text = Formatters.formatCents(debt.currentBalanceCents),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = if (debt.currentBalanceCents == 0L) finance.income else finance.expense,
                    minFontSize = 15.sp,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (debt.availableCreditCents != null) {
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.label_avail_value, Formatters.formatCents(debt.availableCreditCents)),
                        style = MaterialTheme.typography.labelSmall,
                        color = finance.income,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (debt.isPriority) {
                    Surface(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable(onClick = onTogglePriority),
                        shape = RoundedCornerShape(6.dp),
                        color = finance.warning.copy(alpha = 0.16f),
                        border = BorderStroke(1.dp, finance.warning.copy(alpha = 0.55f))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Icon(
                                imageVector = AppIcons.Flag,
                                contentDescription = stringResource(R.string.cd_remove_priority),
                                tint = finance.warning,
                                modifier = Modifier.size(12.dp)
                            )
                            Text(
                                text = stringResource(R.string.label_priority_rank, debt.priorityRank),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = finance.warning,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                } else if (debt.currentBalanceCents > 0L) {
                    Surface(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable(onClick = onTogglePriority),
                        shape = RoundedCornerShape(6.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Icon(
                                imageVector = AppIcons.Flag,
                                contentDescription = stringResource(R.string.cd_mark_priority_debt),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(12.dp)
                            )
                            Text(
                                text = stringResource(R.string.label_prioritize),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
                TappableCategoryBadge(
                    text = debt.debtType.localizedName(),
                    containerColor = finance.expenseContainer,
                    contentColor = finance.expense,
                    onClick = onChangeCategory
                )
                if (debt.aprBasisPoints > 0) {
                    BadgeChip(
                        text = stringResource(R.string.label_apr_value, Formatters.formatApr(debt.aprBasisPoints)),
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                }
                if (breakdown != null && breakdown.activePromoBalanceCents > 0L) {
                    BadgeChip(
                        text = stringResource(R.string.acct_badge_at_zero, Formatters.formatCents(breakdown.activePromoBalanceCents)),
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
                if (debt.isSimpleFinSynced) {
                    BadgeChip(
                        text = stringResource(R.string.brand_simplefin),
                        containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                        contentColor = MaterialTheme.colorScheme.onTertiaryContainer
                    )
                }
            }

            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                FilledTonalButton(
                    onClick = onOpenPayoffPlan,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    Icon(AppIcons.Calculate, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(stringResource(R.string.debt_action_payoff_plan), style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false)
                }
                OutlinedButton(
                    onClick = onViewItems,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    Icon(AppIcons.ReceiptLong, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = if (itemCount > 0) stringResource(R.string.label_items_count, itemCount) else stringResource(R.string.label_items),
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                        softWrap = false
                    )
                }
                OutlinedButton(
                    onClick = onLogPayment,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    Icon(AppIcons.Payments, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(stringResource(R.string.debt_action_log_payment), style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false)
                }
                OutlinedButton(
                    onClick = onAddPromo,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    Text(stringResource(R.string.debt_action_add_promo), style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false)
                }
                if (onLinkSimpleFin != null) {
                    OutlinedButton(
                        onClick = onLinkSimpleFin,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Icon(AppIcons.Link, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(stringResource(R.string.debt_action_link_simplefin), style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false)
                    }
                }
            }
        }
    }
}

@Composable
private fun SavingsGoalCard(
    goal: SavingsGoalEntity,
    summary: GoalPaycheckSummary,
    linkedAccount: BankAccountEntity?,
    onContribute: () -> Unit,
    onHistory: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val context = LocalContext.current
    val finance = LocalFinanceColors.current
    val progress = if (goal.targetAmountCents > 0L) {
        (goal.savedAmountCents.toFloat() / goal.targetAmountCents.toFloat()).coerceIn(0f, 1f)
    } else {
        1f
    }
    val pct = (progress * 100f).toInt()
    val isDone = goal.isCompleted || goal.remainingCents <= 0L

    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = goal.name,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = if (goal.includeInPaycheckPlan) {
                            stringResource(R.string.goal_target_label, Formatters.formatDate(summary.targetDate))
                        } else {
                            stringResource(R.string.goal_manual_label)
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (goal.includeInPaycheckPlan && summary.isPastDue) {
                            finance.expense
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Row {
                    IconButton(onClick = onHistory, modifier = Modifier.size(32.dp)) {
                        Icon(AppIcons.History, contentDescription = stringResource(R.string.cd_history), modifier = Modifier.size(17.dp))
                    }
                    IconButton(onClick = onEdit, modifier = Modifier.size(32.dp)) {
                        Icon(AppIcons.Edit, contentDescription = stringResource(R.string.action_edit), modifier = Modifier.size(17.dp))
                    }
                    IconButton(onClick = onDelete, modifier = Modifier.size(32.dp)) {
                        Icon(AppIcons.Delete, contentDescription = stringResource(R.string.action_delete), modifier = Modifier.size(17.dp))
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom
            ) {
                AutoSizeSingleLineText(
                    text = "${Formatters.formatCents(goal.savedAmountCents)} / ${Formatters.formatCents(goal.targetAmountCents)}",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = if (isDone) finance.income else MaterialTheme.colorScheme.onSurface,
                    minFontSize = 12.sp,
                    modifier = Modifier.weight(1f, fill = false)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (isDone) {
                        stringResource(R.string.label_percent_done)
                    } else {
                        stringResource(R.string.label_percent_to_go, pct, Formatters.formatCents(goal.remainingCents))
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    softWrap = false
                )
            }

            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .clip(RoundedCornerShape(4.dp)),
                color = if (isDone) finance.income else MaterialTheme.colorScheme.tertiary,
                trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
            )

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (isDone) {
                    BadgeChip(stringResource(R.string.goal_badge_reached), finance.incomeContainer, finance.income)
                } else if (goal.includeInPaycheckPlan && summary.isPastDue) {
                    BadgeChip(stringResource(R.string.goal_badge_target_passed), finance.expenseContainer, finance.expense)
                }
                if (goal.includeInPaycheckPlan && !isDone) {
                    BadgeChip(
                        text = stringResource(R.string.goal_badge_in_plan),
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                } else if (!isDone) {
                    BadgeChip(
                        text = stringResource(R.string.label_manual),
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (linkedAccount != null) {
                    BadgeChip(
                        text = linkedAccount.name,
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                }
            }

            if (isDone || goal.includeInPaycheckPlan) {
                Card(
                    shape = RoundedCornerShape(10.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = if (isDone) {
                            finance.incomeContainer.copy(alpha = 0.7f)
                        } else {
                            MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.55f)
                        }
                    )
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = when {
                                isDone -> stringResource(R.string.goal_card_done_msg)
                                summary.paychecksUntilGoal > 0 ->
                                    stringResource(R.string.goal_card_save_per_check, Formatters.formatCents(summary.suggestedPerCheckCents))
                                summary.isPastDue ->
                                    stringResource(R.string.goal_card_past_due, Formatters.formatCents(summary.remainingCents))
                                else ->
                                    stringResource(R.string.goal_card_save_per_month, Formatters.formatCents(summary.suggestedPerMonthCents))
                            },
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = if (isDone) finance.income else MaterialTheme.colorScheme.onTertiaryContainer,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (!isDone) {
                            val sub = if (summary.paychecksUntilGoal > 0) {
                                stringResource(
                                    R.string.goal_card_sub_checks,
                                    pluralString(summary.paychecksUntilGoal, R.string.count_paycheck_one, R.string.count_paycheck_other),
                                    pluralString(summary.monthsUntilGoal, R.string.count_month_one, R.string.count_month_other),
                                    Formatters.formatCents(summary.suggestedPerMonthCents)
                                )
                            } else {
                                stringResource(R.string.goal_card_sub_add_paycheck)
                            }
                            Text(
                                text = sub,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            FilledTonalButton(
                onClick = onContribute,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(stringResource(R.string.goal_action_add_withdraw), maxLines = 1, softWrap = false, fontSize = 12.sp)
            }
        }
    }
}

// --- ACCOUNT DIALOGS ---

@Composable
internal fun AddEditBankAccountDialog(
    initialAccount: BankAccountEntity?,
    onDismiss: () -> Unit,
    onSave: (BankAccountEntity) -> Unit,
    onSaveNewDebt: ((DebtEntity) -> Unit)? = null,
    onConvertToDebt: ((DebtAccountType, Int, Long, Int, String, Long, String) -> Unit)? = null,
    onLinkSimpleFin: (() -> Unit)? = null
) {
    val canPickDebtCategory = (initialAccount != null && onConvertToDebt != null) ||
        (initialAccount == null && onSaveNewDebt != null)
    var name by remember(initialAccount) { mutableStateOf(initialAccount?.name ?: "") }
    var selectedCategory by remember(initialAccount) {
        mutableStateOf<UnifiedAccountCategory>(
            UnifiedAccountCategory.Bank(initialAccount?.type ?: BankAccountType.CHECKING)
        )
    }
    var balanceText by remember(initialAccount) {
        mutableStateOf(
            if (initialAccount != null) Formatters.centsToInputString(initialAccount.balanceCents) else "0.00"
        )
    }
    var availableBalanceText by remember(initialAccount) {
        mutableStateOf(
            initialAccount?.availableBalanceCents?.let { Formatters.centsToInputString(it) } ?: ""
        )
    }
    var isDefault by remember(initialAccount) { mutableStateOf(initialAccount?.isDefaultForBills ?: false) }
    var aprText by remember(initialAccount) { mutableStateOf("0") }
    var minPayText by remember(initialAccount) { mutableStateOf("") }
    var dueDayText by remember(initialAccount) { mutableStateOf("1") }
    var notes by remember(initialAccount) { mutableStateOf(initialAccount?.notes ?: "") }

    val parsedBalance = Formatters.parseDollarsToCents(balanceText)
    val parsedAvailable = if (availableBalanceText.isBlank()) null else Formatters.parseDollarsToCents(availableBalanceText)
    val parsedApr = Formatters.parseAprToBasisPoints(aprText) ?: 0
    val parsedMinPay = Formatters.parseDollarsToCents(minPayText) ?: 0L
    val parsedDueDay = dueDayText.toIntOrNull()?.coerceIn(1, 31) ?: 1
    val isValid = name.isNotBlank() && parsedBalance != null

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = stringResource(if (initialAccount == null) R.string.acct_dialog_add_title else R.string.acct_dialog_edit_title),
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (canPickDebtCategory) {
                    UnifiedAccountCategoryChips(
                        selected = selectedCategory,
                        onSelect = { selectedCategory = it }
                    )
                } else {
                    Text(stringResource(R.string.acct_dialog_type_label), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        val bankSelected = (selectedCategory as? UnifiedAccountCategory.Bank)?.type ?: BankAccountType.CHECKING
                        BankAccountType.entries.forEach { option ->
                            FilterChip(
                                selected = bankSelected == option,
                                onClick = { selectedCategory = UnifiedAccountCategory.Bank(option) },
                                label = { Text(option.localizedName(), maxLines = 1, softWrap = false) }
                            )
                        }
                    }
                }

                if (selectedCategory is UnifiedAccountCategory.Debt && initialAccount != null) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f)
                    ) {
                        Text(
                            text = stringResource(R.string.acct_dialog_move_to_debt_info),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }

                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.acct_dialog_name_required), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    placeholder = { Text(stringResource(R.string.acct_dialog_name_placeholder), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = balanceText,
                    onValueChange = { balanceText = it },
                    label = { Text(stringResource(R.string.label_current_balance_required), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    isError = parsedBalance == null,
                    modifier = Modifier.fillMaxWidth()
                )

                when (val cat = selectedCategory) {
                    is UnifiedAccountCategory.Bank -> {
                        if (cat.type.isCashOrSavingsGroup) {
                            OutlinedTextField(
                                value = availableBalanceText,
                                onValueChange = { availableBalanceText = it },
                                label = { Text(stringResource(R.string.acct_dialog_avail_balance_optional), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }

                        if (cat.type.canBeBillDefault) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = stringResource(R.string.acct_dialog_default_bills_title),
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = FontWeight.Medium
                                    )
                                    Text(
                                        text = stringResource(R.string.acct_dialog_default_bills_desc),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                Switch(checked = isDefault, onCheckedChange = { isDefault = it })
                            }
                        }
                    }

                    is UnifiedAccountCategory.Debt -> {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = aprText,
                                onValueChange = { aprText = it },
                                label = { Text(stringResource(R.string.label_apr_percent), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = minPayText,
                                onValueChange = { minPayText = it },
                                label = { Text(stringResource(R.string.debt_min_pay_label), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        OutlinedTextField(
                            value = dueDayText,
                            onValueChange = { dueDayText = it.filter(Char::isDigit).take(2) },
                            label = { Text(stringResource(R.string.debt_due_day_label), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text(stringResource(R.string.label_notes_optional), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    maxLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )

                if (initialAccount != null && !initialAccount.isSimpleFinSynced && onLinkSimpleFin != null) {
                    HorizontalDivider()
                    OutlinedButton(
                        onClick = onLinkSimpleFin,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(AppIcons.Link, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.debt_link_merge_simplefin), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        },
        confirmButton = {
            Button(
                enabled = isValid,
                onClick = {
                    val bal = parsedBalance ?: 0L
                    when (val cat = selectedCategory) {
                        is UnifiedAccountCategory.Bank -> {
                            onSave(
                                BankAccountEntity(
                                    id = initialAccount?.id ?: 0L,
                                    name = name.trim(),
                                    type = cat.type,
                                    balanceCents = bal,
                                    availableBalanceCents = if (cat.type.isCashOrSavingsGroup) parsedAvailable else initialAccount?.availableBalanceCents,
                                    holdingsJson = initialAccount?.holdingsJson ?: "",
                                    isDefaultForBills = cat.type.canBeBillDefault && isDefault,
                                    notes = notes.trim(),
                                    simpleFinAccountId = initialAccount?.simpleFinAccountId,
                                    lastSimpleFinSyncEpochMillis = initialAccount?.lastSimpleFinSyncEpochMillis,
                                    createdAtEpochMillis = initialAccount?.createdAtEpochMillis ?: System.currentTimeMillis()
                                )
                            )
                        }

                        is UnifiedAccountCategory.Debt -> {
                            if (initialAccount != null && onConvertToDebt != null) {
                                onConvertToDebt(
                                    cat.type,
                                    parsedApr,
                                    parsedMinPay,
                                    parsedDueDay,
                                    name.trim(),
                                    kotlin.math.abs(bal),
                                    notes.trim()
                                )
                            } else if (onSaveNewDebt != null) {
                                val absBal = kotlin.math.abs(bal)
                                onSaveNewDebt(
                                    DebtEntity(
                                        name = name.trim(),
                                        debtType = cat.type,
                                        originalBalanceCents = if (cat.type == DebtAccountType.CREDIT_CARD) 0L else absBal,
                                        currentBalanceCents = absBal,
                                        aprBasisPoints = parsedApr,
                                        minimumPaymentCents = parsedMinPay,
                                        dueDayOfMonth = parsedDueDay,
                                        notes = notes.trim()
                                    )
                                )
                            }
                        }
                    }
                }
            ) {
                Text(
                    text = stringResource(
                        when {
                            initialAccount != null && selectedCategory is UnifiedAccountCategory.Debt -> R.string.action_move_and_save
                            initialAccount == null -> R.string.action_save
                            else -> R.string.action_save_changes
                        }
                    ),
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

@Composable
private fun SetBalanceDialog(
    account: BankAccountEntity,
    onDismiss: () -> Unit,
    onConfirm: (Long, String) -> Unit
) {
    var balanceText by remember(account) {
        mutableStateOf(Formatters.centsToInputString(account.balanceCents))
    }
    var note by remember { mutableStateOf("") }
    val parsed = Formatters.parseDollarsToCents(balanceText)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = stringResource(R.string.set_balance_title, account.name),
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = stringResource(R.string.manual_debt_current_balance, Formatters.formatCents(account.balanceCents)),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = balanceText,
                    onValueChange = { balanceText = it },
                    label = { Text(stringResource(R.string.set_balance_new_label), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    isError = parsed == null,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text(stringResource(R.string.label_note_optional), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    placeholder = { Text(stringResource(R.string.set_balance_placeholder), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                enabled = parsed != null,
                onClick = { onConfirm(parsed ?: account.balanceCents, note.trim()) }
            ) {
                Text(stringResource(R.string.action_update), maxLines = 1, softWrap = false)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel), maxLines = 1, softWrap = false)
            }
        }
    )
}

@Composable
private fun QuickAdjustAccountDialog(
    account: BankAccountEntity,
    onDismiss: () -> Unit,
    onConfirm: (Long, String) -> Unit
) {
    var isDeposit by remember { mutableStateOf(true) }
    var amountText by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    val parsed = Formatters.parseDollarsToCents(amountText)
    val isValid = parsed != null && parsed > 0L

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = stringResource(R.string.adjust_balance_title, account.name),
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = isDeposit,
                        onClick = { isDeposit = true },
                        label = { Text(stringResource(R.string.adjust_balance_add), maxLines = 1, softWrap = false) }
                    )
                    FilterChip(
                        selected = !isDeposit,
                        onClick = { isDeposit = false },
                        label = { Text(stringResource(R.string.adjust_balance_subtract), maxLines = 1, softWrap = false) }
                    )
                }
                OutlinedTextField(
                    value = amountText,
                    onValueChange = { amountText = it },
                    label = { Text(stringResource(R.string.label_amount_dollars), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text(stringResource(R.string.label_note_optional), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                enabled = isValid,
                onClick = {
                    val amt = parsed ?: 0L
                    onConfirm(if (isDeposit) amt else -amt, note.trim())
                }
            ) {
                Text(stringResource(R.string.action_apply), maxLines = 1, softWrap = false)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel), maxLines = 1, softWrap = false)
            }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TransferAccountsDialog(
    accounts: List<BankAccountEntity>,
    onDismiss: () -> Unit,
    onConfirm: (BankAccountEntity, BankAccountEntity, Long, String) -> Unit
) {
    var fromAccount by remember { mutableStateOf(accounts.first()) }
    var toAccount by remember { mutableStateOf(accounts.getOrElse(1) { accounts.first() }) }
    var fromExpanded by remember { mutableStateOf(false) }
    var toExpanded by remember { mutableStateOf(false) }
    var amountText by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }

    val parsed = Formatters.parseDollarsToCents(amountText)
    val isValid = fromAccount.id != toAccount.id && parsed != null && parsed > 0L

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.transfer_dialog_title), fontWeight = FontWeight.Bold, maxLines = 2) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                ExposedDropdownMenuBox(
                    expanded = fromExpanded,
                    onExpandedChange = { fromExpanded = !fromExpanded }
                ) {
                    OutlinedTextField(
                        value = "${fromAccount.name} (${Formatters.formatCents(fromAccount.balanceCents)})",
                        onValueChange = {},
                        readOnly = true,
                        singleLine = true,
                        label = { Text(stringResource(R.string.transfer_from_account), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = fromExpanded) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                    )
                    ExposedDropdownMenu(
                        expanded = fromExpanded,
                        onDismissRequest = { fromExpanded = false }
                    ) {
                        accounts.forEach { acct ->
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        "${acct.name} • ${acct.type.localizedName()} (${Formatters.formatCents(acct.balanceCents)})",
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                },
                                onClick = {
                                    fromAccount = acct
                                    fromExpanded = false
                                }
                            )
                        }
                    }
                }

                ExposedDropdownMenuBox(
                    expanded = toExpanded,
                    onExpandedChange = { toExpanded = !toExpanded }
                ) {
                    OutlinedTextField(
                        value = "${toAccount.name} (${Formatters.formatCents(toAccount.balanceCents)})",
                        onValueChange = {},
                        readOnly = true,
                        singleLine = true,
                        label = { Text(stringResource(R.string.transfer_to_account), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = toExpanded) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                    )
                    ExposedDropdownMenu(
                        expanded = toExpanded,
                        onDismissRequest = { toExpanded = false }
                    ) {
                        accounts.forEach { acct ->
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        "${acct.name} • ${acct.type.localizedName()} (${Formatters.formatCents(acct.balanceCents)})",
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                },
                                onClick = {
                                    toAccount = acct
                                    toExpanded = false
                                }
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = amountText,
                    onValueChange = { amountText = it },
                    label = { Text(stringResource(R.string.label_amount_dollars), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text(stringResource(R.string.label_note_optional), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                enabled = isValid,
                onClick = { onConfirm(fromAccount, toAccount, parsed ?: 0L, note.trim()) }
            ) {
                Text(stringResource(R.string.action_transfer), maxLines = 1, softWrap = false)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel), maxLines = 1, softWrap = false)
            }
        }
    )
}

// --- SAVINGS GOAL DIALOGS ---

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddEditSavingsGoalDialog(
    initialGoal: SavingsGoalEntity?,
    accounts: List<BankAccountEntity>,
    allBudgetItems: List<BudgetItemEntity>,
    allOccurrences: List<OccurrenceRecordEntity>,
    goalContributions: List<GoalContributionEntity>,
    onDismiss: () -> Unit,
    onSave: (SavingsGoalEntity) -> Unit
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val today = remember { LocalDate.now() }

    var name by remember(initialGoal) { mutableStateOf(initialGoal?.name ?: "") }
    var targetText by remember(initialGoal) {
        mutableStateOf(
            if (initialGoal != null) Formatters.centsToInputString(initialGoal.targetAmountCents) else ""
        )
    }
    var savedText by remember(initialGoal) {
        mutableStateOf(
            if (initialGoal != null) Formatters.centsToInputString(initialGoal.savedAmountCents) else "0.00"
        )
    }
    var targetDate by remember(initialGoal) {
        mutableStateOf(
            initialGoal?.let { LocalDate.ofEpochDay(it.targetDateEpochDay) } ?: today.plusMonths(6)
        )
    }
    var linkedAccountId by remember(initialGoal) { mutableStateOf(initialGoal?.linkedAccountId) }
    var accountDropdownExpanded by remember { mutableStateOf(false) }
    var includeInPaycheckPlan by remember(initialGoal) {
        mutableStateOf(initialGoal?.includeInPaycheckPlan ?: true)
    }
    var notes by remember(initialGoal) { mutableStateOf(initialGoal?.notes ?: "") }

    val parsedTarget = Formatters.parseDollarsToCents(targetText)
    val parsedSaved = Formatters.parseDollarsToCents(savedText) ?: 0L
    val linkedAccount = remember(linkedAccountId, accounts) { accounts.find { it.id == linkedAccountId } }
    val sortedGoalAccounts = remember(accounts) {
        accounts.sortedWith(
            compareByDescending<BankAccountEntity> { it.type.isSavingsLike }
                .thenByDescending { it.type.isInvestmentOrBenefit }
                .thenBy { it.name.lowercase() }
        )
    }
    val isValid = name.isNotBlank() && parsedTarget != null && parsedTarget > 0L

    val livePreview = remember(parsedTarget, parsedSaved, targetDate, includeInPaycheckPlan, allBudgetItems, allOccurrences, goalContributions) {
        if (includeInPaycheckPlan && parsedTarget != null && parsedTarget > 0L) {
            val previewGoal = SavingsGoalEntity(
                id = initialGoal?.id ?: -1L,
                name = name.ifBlank { resources.getString(R.string.label_goal) },
                targetAmountCents = parsedTarget,
                savedAmountCents = parsedSaved.coerceAtLeast(0L),
                targetDateEpochDay = targetDate.toEpochDay(),
                includeInPaycheckPlan = includeInPaycheckPlan
            )
            PaycheckPlanner.computeGoalSummary(
                goal = previewGoal,
                items = allBudgetItems,
                records = allOccurrences,
                contributions = goalContributions,
                fromDate = today
            )
        } else {
            null
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = stringResource(if (initialGoal == null) R.string.goal_dialog_new_title else R.string.goal_dialog_edit_title),
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.goal_name_required), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    placeholder = { Text(stringResource(R.string.goal_name_placeholder), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = targetText,
                        onValueChange = { targetText = it },
                        label = { Text(stringResource(R.string.goal_target_required), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = savedText,
                        onValueChange = { savedText = it },
                        label = { Text(stringResource(R.string.goal_saved_dollars), maxLines = 1, overflow = TextOverflow.Ellipsis) },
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
                            text = stringResource(R.string.goal_auto_budget_desc),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Switch(checked = includeInPaycheckPlan, onCheckedChange = { includeInPaycheckPlan = it })
                }

                if (includeInPaycheckPlan) {
                    OutlinedButton(
                        onClick = {
                            DatePickerDialog(
                                context,
                                { _, y, m, d -> targetDate = LocalDate.of(y, m + 1, d) },
                                targetDate.year,
                                targetDate.monthValue - 1,
                                targetDate.dayOfMonth
                            ).show()
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(AppIcons.CalendarToday, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.label_target_date_value, Formatters.formatDate(targetDate)),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(
                            R.string.goal_preset_3m to today.plusMonths(3),
                            R.string.goal_preset_6m to today.plusMonths(6),
                            R.string.goal_preset_1y to today.plusYears(1),
                            R.string.goal_preset_2y to today.plusYears(2)
                        ).forEach { (labelRes, presetDate) ->
                            FilterChip(
                                selected = targetDate == presetDate,
                                onClick = { targetDate = presetDate },
                                label = { Text(stringResource(labelRes), maxLines = 1, softWrap = false) }
                            )
                        }
                    }

                    if (livePreview != null && livePreview.remainingCents > 0L) {
                        Card(
                            shape = RoundedCornerShape(10.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.6f)
                            ),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = if (livePreview.paychecksUntilGoal > 0) {
                                        stringResource(R.string.goal_card_save_per_check, Formatters.formatCents(livePreview.suggestedPerCheckCents))
                                    } else {
                                        stringResource(R.string.goal_card_save_per_month, Formatters.formatCents(livePreview.suggestedPerMonthCents))
                                    },
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onTertiaryContainer
                                )
                                Text(
                                    text = if (livePreview.paychecksUntilGoal > 0) {
                                        stringResource(
                                            R.string.goal_preview_sub_checks,
                                            pluralString(livePreview.paychecksUntilGoal, R.string.count_upcoming_paycheck_one, R.string.count_upcoming_paycheck_other),
                                            pluralString(livePreview.monthsUntilGoal, R.string.count_month_one, R.string.count_month_other),
                                            Formatters.formatCents(livePreview.suggestedPerMonthCents)
                                        )
                                    } else {
                                        stringResource(
                                            R.string.goal_preview_sub_add_paycheck,
                                            pluralString(livePreview.monthsUntilGoal, R.string.count_month_one, R.string.count_month_other)
                                        )
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }

                if (sortedGoalAccounts.isNotEmpty()) {
                    val noneLabel = stringResource(R.string.action_none)
                    ExposedDropdownMenuBox(
                        expanded = accountDropdownExpanded,
                        onExpandedChange = { accountDropdownExpanded = !accountDropdownExpanded }
                    ) {
                        OutlinedTextField(
                            value = linkedAccount?.let {
                                "${it.name} (${it.type.localizedName()})"
                            } ?: noneLabel,
                            onValueChange = {},
                            readOnly = true,
                            singleLine = true,
                            label = { Text(stringResource(R.string.goal_holding_account_label), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = accountDropdownExpanded) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                        )
                        ExposedDropdownMenu(
                            expanded = accountDropdownExpanded,
                            onDismissRequest = { accountDropdownExpanded = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text(noneLabel, maxLines = 1, softWrap = false) },
                                onClick = {
                                    linkedAccountId = null
                                    accountDropdownExpanded = false
                                }
                            )
                            sortedGoalAccounts.forEach { acct ->
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            "${acct.name} • ${acct.type.localizedName()} (${Formatters.formatCents(acct.balanceCents)})",
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    },
                                    onClick = {
                                        linkedAccountId = acct.id
                                        accountDropdownExpanded = false
                                    }
                                )
                            }
                        }
                    }
                }

                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text(stringResource(R.string.label_notes_optional), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    maxLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                enabled = isValid,
                onClick = {
                    val target = parsedTarget ?: 0L
                    val saved = parsedSaved.coerceAtLeast(0L)
                    onSave(
                        SavingsGoalEntity(
                            id = initialGoal?.id ?: 0L,
                            name = name.trim(),
                            targetAmountCents = target,
                            savedAmountCents = saved,
                            targetDateEpochDay = targetDate.toEpochDay(),
                            linkedAccountId = linkedAccountId,
                            includeInPaycheckPlan = includeInPaycheckPlan,
                            isCompleted = saved >= target,
                            notes = notes.trim(),
                            createdAtEpochMillis = initialGoal?.createdAtEpochMillis ?: System.currentTimeMillis()
                        )
                    )
                }
            ) {
                Text(stringResource(if (initialGoal == null) R.string.action_save else R.string.action_save_changes), maxLines = 1, softWrap = false)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel), maxLines = 1, softWrap = false)
            }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun GoalContributionDialog(
    goal: SavingsGoalEntity,
    suggestedPerCheckCents: Long,
    accounts: List<BankAccountEntity>,
    linkedAccount: BankAccountEntity?,
    onDismiss: () -> Unit,
    onConfirm: (Long, Long?, Boolean, String) -> Unit
) {
    var isDeposit by remember { mutableStateOf(true) }
    var amountText by remember(goal.includeInPaycheckPlan, suggestedPerCheckCents) {
        mutableStateOf(
            if (goal.includeInPaycheckPlan && suggestedPerCheckCents > 0L) {
                Formatters.centsToInputString(suggestedPerCheckCents)
            } else {
                ""
            }
        )
    }
    var sourceAccountId by remember(accounts, linkedAccount) {
        mutableStateOf(
            accounts.firstOrNull { it.isDefaultForBills && it.id != linkedAccount?.id }?.id
                ?: accounts.firstOrNull { it.type.isSpendableCash && it.id != linkedAccount?.id }?.id
        )
    }
    var sourceExpanded by remember { mutableStateOf(false) }
    var syncLinked by remember(linkedAccount) { mutableStateOf(linkedAccount != null) }
    var note by remember { mutableStateOf("") }

    val parsed = Formatters.parseDollarsToCents(amountText)
    val isValid = parsed != null && parsed > 0L
    val sourceCandidates = remember(accounts, linkedAccount) {
        accounts.filter { it.id != linkedAccount?.id }
            .sortedWith(
                compareByDescending<BankAccountEntity> { it.isDefaultForBills }
                    .thenByDescending { it.type.isSpendableCash }
                    .thenBy { it.name.lowercase() }
            )
    }
    val selectedSource = remember(sourceAccountId, sourceCandidates) {
        sourceCandidates.find { it.id == sourceAccountId }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = stringResource(R.string.goal_update_title, goal.name),
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = stringResource(R.string.goal_saved_of_target, Formatters.formatCents(goal.savedAmountCents), Formatters.formatCents(goal.targetAmountCents)),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = isDeposit,
                        onClick = { isDeposit = true },
                        label = { Text(stringResource(R.string.goal_chip_save_money), maxLines = 1, softWrap = false) }
                    )
                    FilterChip(
                        selected = !isDeposit,
                        onClick = { isDeposit = false },
                        label = { Text(stringResource(R.string.goal_chip_withdraw), maxLines = 1, softWrap = false) }
                    )
                }
                OutlinedTextField(
                    value = amountText,
                    onValueChange = { amountText = it },
                    label = { Text(stringResource(R.string.label_amount_dollars), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                if (sourceCandidates.isNotEmpty()) {
                    val dontAdjustLabel = stringResource(R.string.goal_dont_adjust_account)
                    ExposedDropdownMenuBox(
                        expanded = sourceExpanded,
                        onExpandedChange = { sourceExpanded = !sourceExpanded }
                    ) {
                        OutlinedTextField(
                            value = selectedSource?.let {
                                "${it.name} (${Formatters.formatCents(it.balanceCents)})"
                            } ?: dontAdjustLabel,
                            onValueChange = {},
                            readOnly = true,
                            singleLine = true,
                            label = {
                                Text(
                                    text = stringResource(if (isDeposit) R.string.goal_move_from_account else R.string.goal_move_back_to_account),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = sourceExpanded) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                        )
                        ExposedDropdownMenu(
                            expanded = sourceExpanded,
                            onDismissRequest = { sourceExpanded = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text(dontAdjustLabel, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                onClick = {
                                    sourceAccountId = null
                                    sourceExpanded = false
                                }
                            )
                            sourceCandidates.forEach { acct ->
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            "${acct.name} • ${acct.type.localizedName()} (${Formatters.formatCents(acct.balanceCents)})",
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    },
                                    onClick = {
                                        sourceAccountId = acct.id
                                        sourceExpanded = false
                                    }
                                )
                            }
                        }
                    }
                }

                if (linkedAccount != null) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.goal_also_update_linked, linkedAccount.name),
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                text = stringResource(R.string.goal_also_update_linked_desc),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Switch(checked = syncLinked, onCheckedChange = { syncLinked = it })
                    }
                }

                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text(stringResource(R.string.label_note_optional), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                enabled = isValid,
                onClick = {
                    val amt = parsed ?: 0L
                    onConfirm(if (isDeposit) amt else -amt, sourceAccountId, syncLinked, note.trim())
                }
            ) {
                Text(stringResource(R.string.action_apply), maxLines = 1, softWrap = false)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel), maxLines = 1, softWrap = false)
            }
        }
    )
}

@Composable
private fun GoalHistoryDialog(
    goal: SavingsGoalEntity,
    contributions: List<GoalContributionEntity>,
    onUndoContribution: (Long) -> Unit = {},
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val finance = LocalFinanceColors.current
    var pendingUndo by remember { mutableStateOf<GoalContributionEntity?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text(
                    text = stringResource(R.string.goal_activity_title, goal.name),
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${Formatters.formatCents(goal.savedAmountCents)} / ${Formatters.formatCents(goal.targetAmountCents)}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        text = {
            if (contributions.isEmpty()) {
                Text(stringResource(R.string.goal_activity_empty), style = MaterialTheme.typography.bodyMedium)
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    contributions.take(40).forEach { item ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = item.note.ifBlank {
                                        stringResource(if (item.amountCents >= 0L) R.string.label_saved else R.string.goal_withdrawal_default)
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = Formatters.formatDate(LocalDate.ofEpochDay(item.dateEpochDay)),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = Formatters.formatSignedCents(item.amountCents),
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Bold,
                                color = if (item.amountCents >= 0L) finance.income else finance.expense,
                                maxLines = 1,
                                softWrap = false
                            )
                            IconButton(
                                onClick = { pendingUndo = item },
                                modifier = Modifier.size(30.dp)
                            ) {
                                Icon(
                                    AppIcons.Undo,
                                    contentDescription = stringResource(R.string.cd_undo_contribution),
                                    modifier = Modifier.size(16.dp),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_close), maxLines = 1, softWrap = false)
            }
        }
    )

    pendingUndo?.let { item ->
        AlertDialog(
            onDismissRequest = { pendingUndo = null },
            title = { Text(stringResource(R.string.goal_undo_entry_title), fontWeight = FontWeight.Bold) },
            text = {
                Text(stringResource(R.string.goal_undo_entry_msg, Formatters.formatSignedCents(item.amountCents), goal.name))
            },
            confirmButton = {
                Button(onClick = {
                    onUndoContribution(item.id)
                    pendingUndo = null
                }) { Text(stringResource(R.string.action_undo)) }
            },
            dismissButton = {
                TextButton(onClick = { pendingUndo = null }) { Text(stringResource(R.string.action_cancel)) }
            }
        )
    }
}
