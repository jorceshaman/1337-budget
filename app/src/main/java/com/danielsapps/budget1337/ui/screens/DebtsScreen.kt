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
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import com.danielsapps.budget1337.data.local.BankAccountEntity
import com.danielsapps.budget1337.data.local.BudgetItemEntity
import com.danielsapps.budget1337.data.local.DebtEntity
import com.danielsapps.budget1337.data.local.DebtPromoEntity
import com.danielsapps.budget1337.data.local.DebtTransactionEntity
import com.danielsapps.budget1337.data.local.OccurrenceRecordEntity
import com.danielsapps.budget1337.data.model.BankAccountType
import com.danielsapps.budget1337.data.model.DebtAccountType
import com.danielsapps.budget1337.data.model.ItemKind
import com.danielsapps.budget1337.data.model.MonthlyScheduleMode
import com.danielsapps.budget1337.data.model.RecurrenceFrequency
import com.danielsapps.budget1337.data.repository.AccountItemFilterMode
import com.danielsapps.budget1337.domain.DebtBalanceBreakdown
import com.danielsapps.budget1337.domain.DebtInterestEngine
import com.danielsapps.budget1337.domain.Formatters
import com.danielsapps.budget1337.domain.MultiDebtStrategyResult
import com.danielsapps.budget1337.domain.PayoffStrategyMode
import com.danielsapps.budget1337.domain.PromoFinancingSummary
import com.danielsapps.budget1337.domain.RecurrenceCalculator
import com.danielsapps.budget1337.export.MergeTargetKind
import com.danielsapps.budget1337.sync.SelectedSimpleFinItem
import com.danielsapps.budget1337.ui.RemoteSimpleFinCandidate
import com.danielsapps.budget1337.ui.components.AprInterestEstimateCard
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
import java.time.temporal.ChronoUnit

private enum class BillsDebtsFilter(@param:StringRes val labelRes: Int) {
    ALL(R.string.bills_filter_all),
    DEBTS(R.string.bills_filter_debts),
    BILLS(R.string.bills_filter_bills),
    INCOME(R.string.bills_filter_income)
}

private enum class BillsSortMode(@param:StringRes val labelRes: Int) {
    DUE_DATE(R.string.bills_sort_due_date),
    AMOUNT_DESC(R.string.bills_sort_amount_desc),
    TITLE_AZ(R.string.bills_sort_title_az)
}

@Composable
fun BillsAndDebtsScreen(
    items: List<BudgetItemEntity>,
    debts: List<DebtEntity>,
    accounts: List<BankAccountEntity>,
    debtPromos: List<DebtPromoEntity>,
    debtBreakdowns: Map<Long, DebtBalanceBreakdown>,
    debtTransactionCounts: Map<Long, Int> = emptyMap(),
    allOccurrences: List<OccurrenceRecordEntity> = emptyList(),
    monthlyIncomeCents: Long,
    monthlyExpenseCents: Long,
    totalDebtBalanceCents: Long,
    totalMonthlyInterestCents: Long,
    themeMode: ThemeMode,
    onCycleThemeMode: () -> Unit,
    onAddBudgetItem: () -> Unit,
    onEditBudgetItem: (BudgetItemEntity) -> Unit,
    onDeleteBudgetItem: (BudgetItemEntity) -> Unit,
    onSaveBudgetItem: (BudgetItemEntity) -> Unit,
    onSaveDebt: (DebtEntity) -> Unit,
    onDeleteDebt: (DebtEntity) -> Unit,
    onRecordManualPayment: (DebtEntity, Long, String) -> Unit,
    onApplyMonthlyInterestNow: (DebtEntity) -> Unit,
    onUpdateLinkedPaymentAmount: (BudgetItemEntity, Long) -> Unit,
    onCreateLinkedRecurringPayment: (DebtEntity) -> Unit,
    onSaveDebtPromo: (DebtPromoEntity, Boolean, Boolean) -> Unit,
    onDeleteDebtPromo: (DebtPromoEntity) -> Unit,
    onRecordPromoPayment: (DebtPromoEntity, Long, String) -> Unit,
    onToggleBudgetItemActive: (BudgetItemEntity) -> Unit = {},
    onSaveAccount: (BankAccountEntity) -> Unit = {},
    onRecordManualCharge: (DebtEntity, Long, String) -> Unit = { _, _, _ -> },
    onLoadDebtItemsPage: suspend (Long, String, AccountItemFilterMode, Int, Int) -> List<DebtTransactionEntity> = { _, _, _, _, _ -> emptyList() },
    onLoadRecentDebtTransactions: suspend (Long) -> List<DebtTransactionEntity> = { emptyList() },
    onConvertDebtToAccount: (DebtEntity, BankAccountType, Boolean, String?, Long?, String?) -> Unit = { _, _, _, _, _, _ -> },
    onAddRecurringFromSelectedItems: (List<SelectedSimpleFinItem>) -> Unit = {},
    onMatchTransactionToOccurrence: (String, Long, LocalDate, BudgetItemEntity, LocalDate, () -> Unit) -> Unit = { _, _, _, _, _, done -> done() },
    onUnmatchTransaction: (String, () -> Unit) -> Unit = { _, done -> done() },
    onUndoDebtTransaction: (Long, () -> Unit) -> Unit = { _, done -> done() },
    onToggleDebtPriority: (DebtEntity) -> Unit = {},
    onMoveDebtPriority: (DebtEntity, Boolean) -> Unit = { _, _ -> },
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
    val resources = LocalResources.current
    val finance = LocalFinanceColors.current
    var selectedFilter by remember { mutableStateOf(BillsDebtsFilter.ALL) }
    var sortMode by remember { mutableStateOf(BillsSortMode.DUE_DATE) }
    var showSearchBar by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf<String?>(null) }

    var showAddEditDebtDialog by remember { mutableStateOf(false) }
    var editingDebt by remember { mutableStateOf<DebtEntity?>(null) }
    var detailDebtId by remember { mutableStateOf<Long?>(null) }
    var viewingItemsDebt by remember { mutableStateOf<DebtEntity?>(null) }
    var quickReclassifyDebt by remember { mutableStateOf<DebtEntity?>(null) }
    var linkingSimpleFinDebt by remember { mutableStateOf<DebtEntity?>(null) }
    var showPayoffStrategyDialog by remember { mutableStateOf(false) }
    var paymentDebt by remember { mutableStateOf<DebtEntity?>(null) }
    var deletingDebt by remember { mutableStateOf<DebtEntity?>(null) }
    var deletingItem by remember { mutableStateOf<BudgetItemEntity?>(null) }

    var promoDialogParentDebt by remember { mutableStateOf<DebtEntity?>(null) }
    var editingPromo by remember { mutableStateOf<DebtPromoEntity?>(null) }
    var payingPromo by remember { mutableStateOf<PromoFinancingSummary?>(null) }
    var deletingPromo by remember { mutableStateOf<DebtPromoEntity?>(null) }

    val canLinkToSimpleFin = remember(simpleFinConnected, accounts, debts) {
        simpleFinConnected ||
            accounts.any { it.isSimpleFinSynced } ||
            debts.any { it.isSimpleFinSynced }
    }

    val debtMap = remember(debts) { debts.associateBy { it.id } }
    val promoMap = remember(debtPromos) { debtPromos.associateBy { it.id } }
    val accountMap = remember(accounts) { accounts.associateBy { it.id } }
    val activeDebtsCount = remember(debts) { debts.count { it.currentBalanceCents > 0L } }
    val detailDebt = remember(detailDebtId, debts) { debts.find { it.id == detailDebtId } }

    val availableCategories = remember(items) {
        items.mapNotNull { it.category.trim().takeIf { c -> c.isNotBlank() } }
            .distinct()
            .sorted()
    }

    val zeroBalanceDebtIds = remember(debts) {
        debts.asSequence().filter { it.currentBalanceCents <= 0L }.map { it.id }.toSet()
    }
    val zeroBalancePromoIds = remember(debtPromos) {
        debtPromos.asSequence().filter { it.currentBalanceCents <= 0L }.map { it.id }.toSet()
    }
    val normalizedQuery = searchQuery.trim().lowercase()
    val today = remember { LocalDate.now() }
    val nextDueByItemId = remember(items, today, zeroBalanceDebtIds, zeroBalancePromoIds) {
        items.associate {
            it.id to (
                RecurrenceCalculator.nextOccurrenceOnOrAfter(
                    item = it,
                    fromDate = today,
                    zeroBalanceDebtIds = zeroBalanceDebtIds,
                    zeroBalancePromoIds = zeroBalancePromoIds
                ) ?: LocalDate.MAX
            )
        }
    }

    fun sortBudgetItems(list: List<BudgetItemEntity>): List<BudgetItemEntity> = when (sortMode) {
        BillsSortMode.DUE_DATE -> list.sortedWith(
            compareByDescending<BudgetItemEntity> { it.isActive }
                .thenBy { nextDueByItemId[it.id] ?: LocalDate.MAX }
                .thenBy { it.title.lowercase() }
        )
        BillsSortMode.AMOUNT_DESC -> list.sortedWith(
            compareByDescending<BudgetItemEntity> { it.isActive }
                .thenByDescending { it.amountCents }
                .thenBy { it.title.lowercase() }
        )
        BillsSortMode.TITLE_AZ -> list.sortedWith(
            compareByDescending<BudgetItemEntity> { it.isActive }
                .thenBy { it.title.lowercase() }
        )
    }

    val maxPriorityRank = remember(debts) { debts.maxOfOrNull { it.priorityRank } ?: 0 }

    val filteredDebts = remember(debts, normalizedQuery, sortMode, context) {
        val base = if (normalizedQuery.isBlank()) {
            debts
        } else {
            debts.filter { d ->
                d.name.lowercase().contains(normalizedQuery) ||
                    d.debtType.localizedName(context).lowercase().contains(normalizedQuery) ||
                    d.debtType.displayName.lowercase().contains(normalizedQuery) ||
                    d.notes.lowercase().contains(normalizedQuery)
            }
        }
        val modeComparator = when (sortMode) {
            BillsSortMode.DUE_DATE -> compareBy<DebtEntity> { if (it.currentBalanceCents <= 0L) 1 else 0 }
                .thenBy { it.dueDayOfMonth }
                .thenByDescending { it.currentBalanceCents }
            BillsSortMode.AMOUNT_DESC -> compareByDescending<DebtEntity> { it.currentBalanceCents }
            BillsSortMode.TITLE_AZ -> compareBy<DebtEntity> { it.name.lowercase() }
        }
        base.sortedWith(
            compareBy<DebtEntity> { if (it.priorityRank > 0) 0 else 1 }
                .thenBy { if (it.priorityRank > 0) it.priorityRank else Int.MAX_VALUE }
                .then(modeComparator)
        )
    }

    val expenseItems = remember(items, normalizedQuery, selectedCategory, sortMode, nextDueByItemId) {
        sortBudgetItems(
            items.filter { item ->
                item.kind.isExpense &&
                    (selectedCategory == null || item.category.equals(selectedCategory, ignoreCase = true)) &&
                    (normalizedQuery.isBlank() ||
                        item.title.lowercase().contains(normalizedQuery) ||
                        item.category.lowercase().contains(normalizedQuery) ||
                        item.notes.lowercase().contains(normalizedQuery))
            }
        )
    }

    val incomeItems = remember(items, normalizedQuery, selectedCategory, sortMode, nextDueByItemId) {
        sortBudgetItems(
            items.filter { item ->
                item.kind.isIncome &&
                    (selectedCategory == null || item.category.equals(selectedCategory, ignoreCase = true)) &&
                    (normalizedQuery.isBlank() ||
                        item.title.lowercase().contains(normalizedQuery) ||
                        item.category.lowercase().contains(normalizedQuery) ||
                        item.notes.lowercase().contains(normalizedQuery))
            }
        )
    }

    val allExpenseCount = remember(items, zeroBalanceDebtIds, zeroBalancePromoIds) {
        items.count { item ->
            item.kind.isExpense &&
                item.isActive &&
                !RecurrenceCalculator.isSuppressedZeroBalanceExpense(item, zeroBalanceDebtIds, zeroBalancePromoIds)
        }
    }
    val allIncomeCount = remember(items) { items.count { it.kind.isIncome && it.isActive } }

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
                            text = stringResource(R.string.nav_bills_and_debts),
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = stringResource(R.string.bills_subtitle),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                },
                actions = {
                    IconButton(
                        onClick = {
                            showSearchBar = !showSearchBar
                            if (!showSearchBar) searchQuery = ""
                        }
                    ) {
                        Icon(
                            imageVector = if (showSearchBar) AppIcons.Close else AppIcons.Search,
                            contentDescription = stringResource(
                                if (showSearchBar) R.string.cd_close_search else R.string.cd_search_bills_and_debts
                            )
                        )
                    }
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
            item(key = "bills_debts_metrics", contentType = "metrics") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SummaryMetricCard(
                        label = stringResource(R.string.bills_metric_monthly_income),
                        amountText = Formatters.formatCents(monthlyIncomeCents),
                        accentColor = finance.income,
                        subtitle = pluralString(allIncomeCount, R.string.count_source_one, R.string.count_source_other),
                        modifier = Modifier.weight(1f)
                    )
                    SummaryMetricCard(
                        label = stringResource(R.string.bills_metric_monthly_bills),
                        amountText = Formatters.formatCents(monthlyExpenseCents),
                        accentColor = finance.expense,
                        subtitle = pluralString(allExpenseCount, R.string.count_bill_one, R.string.count_bill_other),
                        modifier = Modifier.weight(1f)
                    )
                    SummaryMetricCard(
                        label = stringResource(R.string.bills_metric_total_debt),
                        amountText = Formatters.formatCents(totalDebtBalanceCents),
                        accentColor = finance.warning,
                        subtitle = if (totalMonthlyInterestCents > 0L) {
                            stringResource(R.string.bills_metric_monthly_int, Formatters.formatCents(totalMonthlyInterestCents))
                        } else {
                            pluralString(debts.size, R.string.count_account_one, R.string.count_account_other)
                        },
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            if (showSearchBar) {
                item(key = "bills_debts_search", contentType = "search") {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = { Text(stringResource(R.string.bills_search_placeholder), maxLines = 1, overflow = TextOverflow.Ellipsis) },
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

            item(key = "bills_debts_filter", contentType = "filter_bar") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    BillsDebtsFilter.entries.forEach { filter ->
                        FilterChip(
                            selected = selectedFilter == filter,
                            onClick = { selectedFilter = filter },
                            label = { Text(stringResource(filter.labelRes), maxLines = 1, softWrap = false) }
                        )
                    }
                }
            }

            // Sort + Category Filter strip
            if (items.size + debts.size >= 2) {
                item(key = "bills_debts_sort", contentType = "sort_bar") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        BillsSortMode.entries.forEach { mode ->
                            FilterChip(
                                selected = sortMode == mode,
                                onClick = { sortMode = mode },
                                label = { Text(stringResource(mode.labelRes), style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false) }
                            )
                        }
                        if (availableCategories.isNotEmpty()) {
                            if (selectedCategory != null) {
                                AssistChip(
                                    onClick = { selectedCategory = null },
                                    label = { Text(stringResource(R.string.bills_category_chip, selectedCategory!!), style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false) }
                                )
                            } else {
                                availableCategories.take(6).forEach { cat ->
                                    AssistChip(
                                        onClick = { selectedCategory = cat },
                                        label = { Text(cat, style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false) }
                                    )
                                }
                            }
                        }
                    }
                }
            }

            item(key = "bills_debts_actions", contentType = "action_bar") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilledTonalButton(
                        onClick = onAddBudgetItem,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(AppIcons.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(stringResource(R.string.bills_action_bill_income), maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                    }
                    Button(
                        onClick = {
                            editingDebt = null
                            showAddEditDebtDialog = true
                        },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(AppIcons.CreditCard, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(stringResource(R.string.bills_action_card_loan), maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                    }
                }
            }

            if (activeDebtsCount >= 2) {
                item(key = "payoff_strategy_btn", contentType = "action_button") {
                    OutlinedButton(
                        onClick = { showPayoffStrategyDialog = true },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(AppIcons.CompareArrows, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        AutoSizeSingleLineText(
                            text = stringResource(R.string.bills_compare_strategies),
                            style = MaterialTheme.typography.labelLarge,
                            minFontSize = 10.sp
                        )
                    }
                }
            }

            val showDebts = selectedFilter == BillsDebtsFilter.ALL || selectedFilter == BillsDebtsFilter.DEBTS
            val showBills = selectedFilter == BillsDebtsFilter.ALL || selectedFilter == BillsDebtsFilter.BILLS
            val showIncome = selectedFilter == BillsDebtsFilter.ALL || selectedFilter == BillsDebtsFilter.INCOME

            if (selectedFilter == BillsDebtsFilter.ALL && debts.isEmpty() && items.isEmpty()) {
                item(key = "empty_all", contentType = "empty_state") {
                    EmptyStateView(
                        icon = AppIcons.ReceiptLong,
                        title = stringResource(R.string.bills_empty_all_title),
                        message = stringResource(R.string.bills_empty_all_msg)
                    )
                }
            } else {
                // --- CARDS & LOANS ---
                if (showDebts && (selectedFilter == BillsDebtsFilter.DEBTS || filteredDebts.isNotEmpty())) {
                    item(key = "header_debts", contentType = "section_header") {
                        SectionHeaderBar(
                            title = stringResource(R.string.bills_header_debts, filteredDebts.size),
                            trailing = if (totalDebtBalanceCents > 0L) Formatters.formatCents(totalDebtBalanceCents) else ""
                        )
                    }
                    if (filteredDebts.isEmpty()) {
                        item(key = "empty_debts", contentType = "empty_state") {
                            EmptyStateView(
                                icon = AppIcons.AccountBalance,
                                title = stringResource(
                                    if (normalizedQuery.isNotBlank()) R.string.bills_empty_debts_search_title else R.string.bills_empty_debts_title
                                ),
                                message = stringResource(
                                    if (normalizedQuery.isNotBlank()) R.string.bills_empty_debts_search_msg else R.string.bills_empty_debts_msg
                                )
                            )
                        }
                    } else {
                        items(filteredDebts, key = { "debt_${it.id}" }, contentType = { "debt_card" }) { debt ->
                            val linkedItems = remember(items, debt.id) {
                                items.filter { it.linkedDebtId == debt.id }
                            }
                            val breakdown = debtBreakdowns[debt.id] ?: remember(debt, linkedItems) {
                                DebtInterestEngine.computeDebtBreakdown(debt, emptyList(), linkedItems)
                            }
                            DebtCard(
                                debt = debt,
                                breakdown = breakdown,
                                linkedItems = linkedItems,
                                itemCount = debtTransactionCounts[debt.id] ?: 0,
                                maxPriorityRank = maxPriorityRank,
                                onTogglePriority = { onToggleDebtPriority(debt) },
                                onMovePriorityUp = { onMoveDebtPriority(debt, true) },
                                onMovePriorityDown = { onMoveDebtPriority(debt, false) },
                                onOpenSimulator = { detailDebtId = debt.id },
                                onViewItems = { viewingItemsDebt = debt },
                                onChangeCategory = { quickReclassifyDebt = debt },
                                onRecordPayment = { paymentDebt = debt },
                                onAddPromo = {
                                    editingPromo = null
                                    promoDialogParentDebt = debt
                                },
                                onEditPromo = { promo ->
                                    editingPromo = promo
                                    promoDialogParentDebt = debt
                                },
                                onPayPromo = { summary -> payingPromo = summary },
                                onDeletePromo = { promo -> deletingPromo = promo },
                                onEditLinkedItem = onEditBudgetItem,
                                onCreateLinkedPayment = { onCreateLinkedRecurringPayment(debt) },
                                onAlignPromoPayment = { summary ->
                                    val existingPromoItem = linkedItems.firstOrNull { it.linkedPromoId == summary.promo.id }
                                    if (existingPromoItem != null) {
                                        onUpdateLinkedPaymentAmount(existingPromoItem, summary.requiredMonthlyPaymentCents)
                                    } else {
                                        val dueDay = debt.dueDayOfMonth.coerceIn(1, 31)
                                        val firstDue = RecurrenceCalculator.nextDueDateForDayOfMonth(dueDay, LocalDate.now())
                                        onSaveBudgetItem(
                                            BudgetItemEntity(
                                                title = resources.getString(R.string.debt_promo_item_title, debt.name, summary.promo.name),
                                                amountCents = summary.requiredMonthlyPaymentCents,
                                                kind = ItemKind.DEBT_PAYMENT,
                                                category = resources.getString(R.string.debt_promo_category),
                                                frequency = RecurrenceFrequency.MONTHLY,
                                                scheduleMode = MonthlyScheduleMode.DAY_OF_MONTH,
                                                dayOfMonth = dueDay,
                                                startDateEpochDay = firstDue.toEpochDay(),
                                                linkedDebtId = debt.id,
                                                linkedPromoId = summary.promo.id,
                                                autoApplyToDebtOnDue = true
                                            )
                                        )
                                    }
                                },
                                onEdit = {
                                    editingDebt = debt
                                    showAddEditDebtDialog = true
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

                // --- BILLS & PAYMENTS ---
                if (showBills && (selectedFilter == BillsDebtsFilter.BILLS || expenseItems.isNotEmpty())) {
                    item(key = "header_bills", contentType = "section_header") {
                        SectionHeaderBar(
                            title = stringResource(R.string.bills_header_bills, expenseItems.size),
                            trailing = if (monthlyExpenseCents > 0L) stringResource(R.string.bills_per_month_value, Formatters.formatCents(monthlyExpenseCents)) else ""
                        )
                    }
                    if (expenseItems.isEmpty()) {
                        item(key = "empty_bills", contentType = "empty_state") {
                            EmptyStateView(
                                icon = AppIcons.ReceiptLong,
                                title = stringResource(
                                    if (normalizedQuery.isNotBlank() || selectedCategory != null) R.string.bills_empty_bills_search_title else R.string.bills_empty_bills_title
                                ),
                                message = stringResource(
                                    if (normalizedQuery.isNotBlank() || selectedCategory != null) R.string.bills_empty_search_or_cat_msg else R.string.bills_empty_bills_msg
                                )
                            )
                        }
                    } else {
                        items(expenseItems, key = { "bill_${it.id}" }, contentType = { "budget_item" }) { item ->
                            BudgetItemCard(
                                item = item,
                                linkedDebt = item.linkedDebtId?.let { debtMap[it] },
                                linkedPromo = item.linkedPromoId?.let { promoMap[it] },
                                linkedAccount = item.linkedAccountId?.let { accountMap[it] },
                                onEdit = { onEditBudgetItem(item) },
                                onDelete = { deletingItem = item },
                                onToggleActive = { onToggleBudgetItemActive(item) },
                                onOpenDebtDetail = { debt -> detailDebtId = debt.id }
                            )
                        }
                    }
                }

                // --- PAYCHECKS & INCOME ---
                if (showIncome && (selectedFilter == BillsDebtsFilter.INCOME || incomeItems.isNotEmpty())) {
                    item(key = "header_income", contentType = "section_header") {
                        SectionHeaderBar(
                            title = stringResource(R.string.bills_header_income, incomeItems.size),
                            trailing = if (monthlyIncomeCents > 0L) stringResource(R.string.bills_per_month_value, Formatters.formatCents(monthlyIncomeCents)) else ""
                        )
                    }
                    if (incomeItems.isEmpty()) {
                        item(key = "empty_income", contentType = "empty_state") {
                            EmptyStateView(
                                icon = AppIcons.Payments,
                                title = stringResource(
                                    if (normalizedQuery.isNotBlank() || selectedCategory != null) R.string.bills_empty_income_search_title else R.string.bills_empty_income_title
                                ),
                                message = stringResource(
                                    if (normalizedQuery.isNotBlank() || selectedCategory != null) R.string.bills_empty_search_or_cat_msg else R.string.bills_empty_income_msg
                                )
                            )
                        }
                    } else {
                        items(incomeItems, key = { "inc_${it.id}" }, contentType = { "budget_item" }) { item ->
                            BudgetItemCard(
                                item = item,
                                linkedDebt = null,
                                linkedPromo = null,
                                linkedAccount = item.linkedAccountId?.let { accountMap[it] },
                                onEdit = { onEditBudgetItem(item) },
                                onDelete = { deletingItem = item },
                                onToggleActive = { onToggleBudgetItemActive(item) }
                            )
                        }
                    }
                }
            }

            item(key = "bottom_spacer", contentType = "spacer") { Spacer(modifier = Modifier.height(32.dp)) }
        }
    }

    if (showAddEditDebtDialog) {
        AddEditDebtDialog(
            initialDebt = editingDebt,
            onDismiss = { showAddEditDebtDialog = false },
            onSave = { debt ->
                onSaveDebt(debt)
                showAddEditDebtDialog = false
            },
            onSaveNewAccount = { newAcc ->
                onSaveAccount(newAcc)
                showAddEditDebtDialog = false
            },
            onConvertToAccount = { accType, isDefault, newName, newBal, newNotes ->
                editingDebt?.let { d ->
                    onConvertDebtToAccount(d, accType, isDefault, newName, newBal, newNotes)
                }
                showAddEditDebtDialog = false
            },
            onLinkSimpleFin = editingDebt?.takeIf { canLinkToSimpleFin && !it.isSimpleFinSynced }?.let { d ->
                {
                    showAddEditDebtDialog = false
                    linkingSimpleFinDebt = d
                }
            }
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

    if (showPayoffStrategyDialog) {
        PayoffStrategyDialog(
            debts = debts,
            promos = debtPromos,
            onDismiss = { showPayoffStrategyDialog = false }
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
            allItems = items,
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

    promoDialogParentDebt?.let { parentDebt ->
        AddEditPromoSubDebtDialog(
            parentDebt = parentDebt,
            initialPromo = editingPromo,
            allBudgetItems = items,
            onDismiss = {
                promoDialogParentDebt = null
                editingPromo = null
            },
            onSave = { promo, addToParent, autoBudget ->
                onSaveDebtPromo(promo, addToParent, autoBudget)
                promoDialogParentDebt = null
                editingPromo = null
            }
        )
    }

    payingPromo?.let { summary ->
        ManualPromoPaymentDialog(
            summary = summary,
            onDismiss = { payingPromo = null },
            onConfirm = { amountCents, note ->
                onRecordPromoPayment(summary.promo, amountCents, note)
                payingPromo = null
            }
        )
    }

    deletingPromo?.let { promo ->
        AlertDialog(
            onDismissRequest = { deletingPromo = null },
            title = {
                Text(
                    text = stringResource(R.string.bills_delete_promo_title, promo.name),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            },
            text = {
                Text(stringResource(R.string.bills_delete_promo_msg))
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteDebtPromo(promo)
                        deletingPromo = null
                    }
                ) {
                    Text(stringResource(R.string.action_delete), maxLines = 1, softWrap = false)
                }
            },
            dismissButton = {
                TextButton(onClick = { deletingPromo = null }) {
                    Text(stringResource(R.string.action_cancel), maxLines = 1, softWrap = false)
                }
            }
        )
    }

    detailDebt?.let { debt ->
        val linkedItems = items.filter { it.linkedDebtId == debt.id }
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
            onEditLinkedItem = { item ->
                detailDebtId = null
                onEditBudgetItem(item)
            },
            onCreateLinkedRecurringPayment = {
                detailDebtId = null
                onCreateLinkedRecurringPayment(debt)
            },
            onAddPromoClick = {
                detailDebtId = null
                editingPromo = null
                promoDialogParentDebt = debt
            },
            onRecordPaymentClick = { paymentDebt = debt }
        )
    }

    paymentDebt?.let { debt ->
        ManualDebtPaymentDialog(
            debt = debt,
            onDismiss = { paymentDebt = null },
            onConfirm = { amountCents, note ->
                onRecordManualPayment(debt, amountCents, note)
                paymentDebt = null
            },
            onConfirmCharge = { chargeCents, note ->
                onRecordManualCharge(debt, chargeCents, note)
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

    deletingItem?.let { item ->
        AlertDialog(
            onDismissRequest = { deletingItem = null },
            title = {
                Text(
                    text = stringResource(R.string.bills_delete_named_title, item.title),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            },
            text = { Text(stringResource(R.string.bills_delete_item_msg)) },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteBudgetItem(item)
                        deletingItem = null
                    }
                ) {
                    Text(stringResource(R.string.action_delete), maxLines = 1, softWrap = false)
                }
            },
            dismissButton = {
                TextButton(onClick = { deletingItem = null }) {
                    Text(stringResource(R.string.action_cancel), maxLines = 1, softWrap = false)
                }
            }
        )
    }
}

@Composable
private fun DebtCard(
    debt: DebtEntity,
    breakdown: DebtBalanceBreakdown,
    linkedItems: List<BudgetItemEntity>,
    itemCount: Int = 0,
    maxPriorityRank: Int = 0,
    onTogglePriority: () -> Unit = {},
    onMovePriorityUp: () -> Unit = {},
    onMovePriorityDown: () -> Unit = {},
    onOpenSimulator: () -> Unit,
    onViewItems: () -> Unit = {},
    onChangeCategory: () -> Unit = {},
    onRecordPayment: () -> Unit,
    onAddPromo: () -> Unit,
    onEditPromo: (DebtPromoEntity) -> Unit,
    onPayPromo: (PromoFinancingSummary) -> Unit,
    onDeletePromo: (DebtPromoEntity) -> Unit,
    onEditLinkedItem: (BudgetItemEntity) -> Unit,
    onCreateLinkedPayment: () -> Unit,
    onAlignPromoPayment: (PromoFinancingSummary) -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onLinkSimpleFin: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val finance = LocalFinanceColors.current
    val monthlyInterest = breakdown.estimatedMonthlyInterestCents
    val showStartingProgress = debt.debtType != DebtAccountType.CREDIT_CARD && debt.originalBalanceCents > 0L
    val paidFraction = if (showStartingProgress) {
        ((debt.originalBalanceCents - debt.currentBalanceCents).toFloat() / debt.originalBalanceCents.toFloat())
            .coerceIn(0f, 1f)
    } else {
        0f
    }

    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        border = BorderStroke(
            width = if (debt.isPriority) 1.5.dp else 1.dp,
            color = if (debt.isPriority) finance.warning.copy(alpha = 0.7f) else MaterialTheme.colorScheme.outlineVariant
        )
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            // Header: Title + Edit/Delete icons
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Text(
                    text = debt.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Row {
                    IconButton(onClick = onEdit, modifier = Modifier.size(32.dp)) {
                        Icon(AppIcons.Edit, contentDescription = stringResource(R.string.cd_edit_card_or_loan), modifier = Modifier.size(17.dp))
                    }
                    IconButton(onClick = onDelete, modifier = Modifier.size(32.dp)) {
                        Icon(AppIcons.Delete, contentDescription = stringResource(R.string.cd_delete_card_or_loan), modifier = Modifier.size(17.dp))
                    }
                }
            }

            // Balance + paid-off summary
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
                if (showStartingProgress) {
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.debt_paid_percent_of, (paidFraction * 100).toInt(), Formatters.formatCents(debt.originalBalanceCents)),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (showStartingProgress) {
                LinearProgressIndicator(
                    progress = { paidFraction },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(3.dp)),
                    color = finance.income,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant
                )
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (debt.isPriority) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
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
                        if (maxPriorityRank > 1) {
                            Surface(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable(enabled = debt.priorityRank > 1, onClick = onMovePriorityUp),
                                shape = RoundedCornerShape(6.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerHigh
                            ) {
                                Icon(
                                    imageVector = AppIcons.ExpandLess,
                                    contentDescription = stringResource(R.string.cd_move_priority_up),
                                    tint = if (debt.priorityRank > 1) finance.warning else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f),
                                    modifier = Modifier
                                        .padding(2.dp)
                                        .size(15.dp)
                                )
                            }
                            Surface(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable(enabled = debt.priorityRank < maxPriorityRank, onClick = onMovePriorityDown),
                                shape = RoundedCornerShape(6.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerHigh
                            ) {
                                Icon(
                                    imageVector = AppIcons.ExpandMore,
                                    contentDescription = stringResource(R.string.cd_move_priority_down),
                                    tint = if (debt.priorityRank < maxPriorityRank) finance.warning else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f),
                                    modifier = Modifier
                                        .padding(2.dp)
                                        .size(15.dp)
                                )
                            }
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
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    onClick = onChangeCategory
                )
                BadgeChip(
                    text = stringResource(R.string.label_apr_value, Formatters.formatApr(debt.aprBasisPoints)),
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                )
                if (monthlyInterest > 0L) {
                    BadgeChip(
                        text = stringResource(R.string.debt_est_monthly_interest, Formatters.formatCents(monthlyInterest)),
                        containerColor = finance.expenseContainer,
                        contentColor = finance.expense
                    )
                }
                if (debt.availableCreditCents != null) {
                    BadgeChip(
                        text = stringResource(R.string.label_avail_credit_value, Formatters.formatCents(debt.availableCreditCents)),
                        containerColor = finance.incomeContainer,
                        contentColor = finance.income
                    )
                }
                if (!debt.isSimpleFinSynced && debt.autoIncrementMonthlyInterest && debt.aprBasisPoints > 0) {
                    BadgeChip(
                        text = stringResource(R.string.debt_auto_interest_badge, Formatters.ordinalDay(debt.interestDayOfMonth, context)),
                        containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                        contentColor = MaterialTheme.colorScheme.onTertiaryContainer
                    )
                }
                if (debt.isSimpleFinSynced) {
                    BadgeChip(
                        text = stringResource(R.string.brand_simplefin),
                        containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                        contentColor = MaterialTheme.colorScheme.onTertiaryContainer
                    )
                }
                if (breakdown.hasUnderBudgetedPromo) {
                    BadgeChip(
                        text = stringResource(R.string.debt_promo_under_budgeted),
                        containerColor = finance.expenseContainer,
                        contentColor = finance.warning
                    )
                }
            }

            // Interactive Scheduled Payments strip
            if (linkedItems.isNotEmpty()) {
                val isZeroBalance = debt.currentBalanceCents <= 0L
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = stringResource(if (isZeroBalance) R.string.debt_no_payment_due_header else R.string.debt_scheduled_payments),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = if (isZeroBalance) finance.income else MaterialTheme.colorScheme.primary
                        )
                        linkedItems.forEach { item ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onEditLinkedItem(item) }
                                    .padding(vertical = 2.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = item.title,
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = if (isZeroBalance) {
                                            stringResource(R.string.debt_no_payment_date_zero)
                                        } else {
                                            Formatters.describeScheduleLocalized(item)
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = if (isZeroBalance) stringResource(R.string.label_zero_dollars) else Formatters.formatCents(item.amountCents),
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isZeroBalance) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }
                }
            } else if (debt.currentBalanceCents > 0L) {
                AssistChip(
                    onClick = onCreateLinkedPayment,
                    leadingIcon = {
                        Icon(AppIcons.Link, contentDescription = null, modifier = Modifier.size(15.dp))
                    },
                    label = {
                        Text(
                            text = stringResource(R.string.debt_schedule_monthly_payment),
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                )
            }

            // Special Financing / 0% APR sub-debts strip
            if (breakdown.promoSummaries.isNotEmpty()) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    AppIcons.Timer,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(15.dp)
                                )
                                Spacer(modifier = Modifier.width(5.dp))
                                Text(
                                    text = stringResource(R.string.debt_promo_section_header, breakdown.promoSummaries.size),
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Text(
                                text = stringResource(R.string.debt_interest_bearing_balance, Formatters.formatCents(breakdown.standardAprBalanceCents)),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        breakdown.promoSummaries.forEachIndexed { idx, summary ->
                            if (idx > 0) {
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                            }
                            val hasLinkedItem = linkedItems.any { it.linkedPromoId == summary.promo.id }
                            PromoSubDebtRow(
                                summary = summary,
                                hasLinkedBudgetItem = hasLinkedItem,
                                onPay = { onPayPromo(summary) },
                                onAlignBudget = { onAlignPromoPayment(summary) },
                                onEdit = { onEditPromo(summary.promo) },
                                onDelete = { onDeletePromo(summary.promo) }
                            )
                        }
                    }
                }
            }

            // Bottom action buttons wrapped cleanly in FlowRow
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                FilledTonalButton(
                    onClick = onOpenSimulator,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Icon(AppIcons.Calculate, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(modifier = Modifier.width(5.dp))
                    Text(
                        text = stringResource(R.string.debt_action_payoff_plan),
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                        softWrap = false
                    )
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
                    onClick = onRecordPayment,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Icon(AppIcons.Payments, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(modifier = Modifier.width(5.dp))
                    Text(
                        text = stringResource(R.string.debt_action_log_payment),
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                        softWrap = false
                    )
                }
                OutlinedButton(
                    onClick = onAddPromo,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = stringResource(R.string.debt_action_add_promo),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        softWrap = false
                    )
                }
                if (onLinkSimpleFin != null) {
                    OutlinedButton(
                        onClick = onLinkSimpleFin,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Icon(AppIcons.Link, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = stringResource(R.string.debt_action_link_simplefin),
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PromoSubDebtRow(
    summary: PromoFinancingSummary,
    hasLinkedBudgetItem: Boolean,
    onPay: () -> Unit,
    onAlignBudget: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val finance = LocalFinanceColors.current
    val promo = summary.promo
    val statusText = when {
        summary.isPaidOff -> stringResource(R.string.promo_status_paid_off)
        summary.isExpired -> stringResource(R.string.promo_status_expired, Formatters.formatDate(summary.endDate))
        else -> stringResource(
            R.string.promo_status_active,
            pluralString(summary.monthsRemaining, R.string.count_month_one, R.string.count_month_other),
            Formatters.formatDate(summary.endDate)
        )
    }

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = promo.name,
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = statusText,
                    style = MaterialTheme.typography.labelSmall,
                    color = when {
                        summary.isPaidOff -> finance.income
                        summary.isExpired -> finance.expense
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(modifier = Modifier.width(6.dp))
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = Formatters.formatCents(promo.currentBalanceCents),
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Bold,
                    color = if (summary.isPaidOff) finance.income else MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    softWrap = false
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onEdit, modifier = Modifier.size(28.dp)) {
                        Icon(AppIcons.Edit, contentDescription = stringResource(R.string.cd_edit_promo), modifier = Modifier.size(15.dp))
                    }
                    IconButton(onClick = onDelete, modifier = Modifier.size(28.dp)) {
                        Icon(AppIcons.Delete, contentDescription = stringResource(R.string.cd_delete_promo), modifier = Modifier.size(15.dp))
                    }
                }
            }
        }

        if (!summary.isPaidOff && !summary.isExpired) {
            val baseReqText = stringResource(R.string.promo_pay_per_month, Formatters.formatCents(summary.requiredMonthlyPaymentCents))
            val reqText = if (summary.paychecksRemaining > 0) {
                baseReqText + stringResource(R.string.promo_pay_per_check_suffix, Formatters.formatCents(summary.requiredPerPaycheckCents))
            } else {
                baseReqText
            }
            Text(
                text = reqText,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = if (summary.isUnderBudgeted) finance.warning else finance.income,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }

        if (!summary.isPaidOff) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                AssistChip(
                    onClick = onPay,
                    label = { Text(stringResource(R.string.debt_action_log_payment), style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false) }
                )
                if (!summary.isExpired && summary.isUnderBudgeted && summary.requiredMonthlyPaymentCents > 0L) {
                    AssistChip(
                        onClick = onAlignBudget,
                        label = {
                            Text(
                                text = stringResource(
                                    if (hasLinkedBudgetItem) R.string.promo_update_amount else R.string.promo_schedule_amount,
                                    Formatters.formatCents(summary.requiredMonthlyPaymentCents)
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    )
                }
            }
        }
    }
}

@Composable
internal fun AddEditPromoSubDebtDialog(
    parentDebt: DebtEntity,
    initialPromo: DebtPromoEntity?,
    allBudgetItems: List<BudgetItemEntity>,
    onDismiss: () -> Unit,
    onSave: (DebtPromoEntity, Boolean, Boolean) -> Unit
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val today = remember { LocalDate.now() }

    var name by remember(initialPromo) { mutableStateOf(initialPromo?.name ?: "") }
    var balanceText by remember(initialPromo) {
        mutableStateOf(initialPromo?.let { Formatters.centsToInputString(it.currentBalanceCents) } ?: "")
    }
    var monthsText by remember(initialPromo) {
        mutableStateOf((initialPromo?.financingMonths ?: 12).toString())
    }
    var startDate by remember(initialPromo) {
        mutableStateOf(initialPromo?.let { LocalDate.ofEpochDay(it.startDateEpochDay) } ?: today)
    }
    var endDate by remember(initialPromo) {
        mutableStateOf(
            initialPromo?.let { LocalDate.ofEpochDay(it.promoEndDateEpochDay) } ?: today.plusMonths(12)
        )
    }
    var promoAprText by remember(initialPromo) {
        mutableStateOf(
            if (initialPromo != null && initialPromo.promoAprBasisPoints > 0) {
                Formatters.aprToInputString(initialPromo.promoAprBasisPoints)
            } else {
                "0"
            }
        )
    }
    var alreadyInCardBalance by remember(initialPromo) { mutableStateOf(true) }
    var autoBudgetMonthly by remember(initialPromo) { mutableStateOf(initialPromo == null) }
    var notes by remember(initialPromo) { mutableStateOf(initialPromo?.notes ?: "") }

    val parsedBalance = Formatters.parseDollarsToCents(balanceText)
    val parsedMonths = monthsText.toIntOrNull()?.coerceIn(1, 120) ?: 12
    val parsedPromoApr = Formatters.parseAprToBasisPoints(promoAprText) ?: 0

    val previewSummary = remember(
        parsedBalance,
        parsedMonths,
        startDate,
        endDate,
        parsedPromoApr,
        parentDebt,
        allBudgetItems
    ) {
        val bal = parsedBalance ?: 0L
        if (bal > 0L) {
            DebtInterestEngine.computePromoSummary(
                promo = DebtPromoEntity(
                    id = initialPromo?.id ?: 0L,
                    debtId = parentDebt.id,
                    name = name.ifBlank { resources.getString(R.string.promo_default_name) },
                    originalBalanceCents = bal,
                    currentBalanceCents = bal,
                    promoAprBasisPoints = parsedPromoApr,
                    financingMonths = parsedMonths,
                    startDateEpochDay = startDate.toEpochDay(),
                    promoEndDateEpochDay = endDate.toEpochDay()
                ),
                parentDebt = parentDebt,
                allItems = allBudgetItems,
                today = today
            )
        } else {
            null
        }
    }

    val isValid = name.isNotBlank() &&
        parsedBalance != null &&
        (if (initialPromo == null) parsedBalance > 0L else parsedBalance >= 0L) &&
        !endDate.isBefore(startDate)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text(
                    text = stringResource(if (initialPromo == null) R.string.promo_dialog_add_title else R.string.promo_dialog_edit_title),
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = stringResource(R.string.promo_dialog_parent_apr, parentDebt.name, Formatters.formatApr(parentDebt.aprBasisPoints)),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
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
                    label = { Text(stringResource(R.string.promo_name_required), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    placeholder = { Text(stringResource(R.string.promo_name_placeholder), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = balanceText,
                        onValueChange = { balanceText = it },
                        label = { Text(stringResource(R.string.label_balance_required), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = promoAprText,
                        onValueChange = { promoAprText = it },
                        label = { Text(stringResource(R.string.promo_apr_label), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }

                if (initialPromo != null && parsedBalance == 0L) {
                    Text(
                        text = stringResource(R.string.promo_zero_removes_hint),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Text(
                    text = stringResource(R.string.promo_length_question),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(6, 12, 18, 24).forEach { m ->
                        FilterChip(
                            selected = parsedMonths == m,
                            onClick = {
                                monthsText = m.toString()
                                endDate = startDate.plusMonths(m.toLong())
                            },
                            label = { Text(stringResource(R.string.promo_months_chip, m), maxLines = 1, softWrap = false) }
                        )
                    }
                }

                OutlinedTextField(
                    value = monthsText,
                    onValueChange = { raw ->
                        val filtered = raw.filter(Char::isDigit).take(3)
                        monthsText = filtered
                        filtered.toIntOrNull()?.coerceIn(1, 120)?.let { m ->
                            endDate = startDate.plusMonths(m.toLong())
                        }
                    },
                    label = { Text(stringResource(R.string.promo_custom_length), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                // Stacked full-width date buttons to prevent clipping on narrow screens / large fonts
                OutlinedButton(
                    onClick = {
                        DatePickerDialog(
                            context,
                            { _, y, m, d ->
                                val picked = LocalDate.of(y, m + 1, d)
                                startDate = picked
                                endDate = picked.plusMonths(parsedMonths.toLong())
                            },
                            startDate.year,
                            startDate.monthValue - 1,
                            startDate.dayOfMonth
                        ).show()
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(AppIcons.CalendarToday, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.promo_start_date_value, Formatters.formatDate(startDate)),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                OutlinedButton(
                    onClick = {
                        DatePickerDialog(
                            context,
                            { _, y, m, d ->
                                val picked = LocalDate.of(y, m + 1, d)
                                endDate = picked
                                val mo = ChronoUnit.MONTHS.between(startDate, picked).toInt().coerceAtLeast(1)
                                monthsText = mo.toString()
                            },
                            endDate.year,
                            endDate.monthValue - 1,
                            endDate.dayOfMonth
                        ).show()
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(AppIcons.CalendarToday, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.promo_end_date_value, Formatters.formatDate(endDate)),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (previewSummary != null) {
                    val finance = LocalFinanceColors.current
                    Card(
                        shape = RoundedCornerShape(12.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f)
                        ),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.promo_plan_card_title),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = stringResource(
                                    R.string.promo_plan_monthly_line,
                                    Formatters.formatCents(previewSummary.requiredMonthlyPaymentCents),
                                    pluralString(previewSummary.monthsRemaining, R.string.count_month_one, R.string.count_month_other)
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary
                            )
                            if (previewSummary.paychecksRemaining > 0) {
                                Text(
                                    text = stringResource(
                                        R.string.promo_plan_check_line,
                                        Formatters.formatCents(previewSummary.requiredPerPaycheckCents),
                                        pluralString(previewSummary.paychecksRemaining, R.string.count_paycheck_one, R.string.count_paycheck_other)
                                    ),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (previewSummary.estimatedDeferredInterestSavedCents > 0L) {
                                Text(
                                    text = stringResource(
                                        R.string.promo_plan_saves_line,
                                        Formatters.formatCents(previewSummary.estimatedDeferredInterestSavedCents),
                                        Formatters.formatApr(parentDebt.aprBasisPoints)
                                    ),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Medium,
                                    color = finance.income
                                )
                            }
                        }
                    }
                }

                if (initialPromo == null) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.promo_included_title),
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = stringResource(
                                    if (alreadyInCardBalance) R.string.promo_included_yes else R.string.promo_included_no,
                                    parentDebt.name
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Switch(
                            checked = alreadyInCardBalance,
                            onCheckedChange = { alreadyInCardBalance = it }
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.promo_auto_schedule_title),
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = stringResource(R.string.promo_auto_schedule_desc, Formatters.formatDate(endDate)),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Switch(
                        checked = autoBudgetMonthly,
                        onCheckedChange = { autoBudgetMonthly = it }
                    )
                }

                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text(stringResource(R.string.label_notes_optional), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                enabled = isValid,
                onClick = {
                    val bal = parsedBalance ?: 0L
                    val entity = DebtPromoEntity(
                        id = initialPromo?.id ?: 0L,
                        debtId = parentDebt.id,
                        name = name.trim(),
                        originalBalanceCents = initialPromo?.originalBalanceCents?.coerceAtLeast(bal) ?: bal,
                        currentBalanceCents = bal,
                        promoAprBasisPoints = parsedPromoApr,
                        financingMonths = parsedMonths,
                        startDateEpochDay = startDate.toEpochDay(),
                        promoEndDateEpochDay = endDate.toEpochDay(),
                        notes = notes.trim(),
                        createdAtEpochMillis = initialPromo?.createdAtEpochMillis ?: System.currentTimeMillis()
                    )
                    val addToParent = initialPromo == null && !alreadyInCardBalance
                    onSave(entity, addToParent, autoBudgetMonthly)
                }
            ) {
                Text(stringResource(if (initialPromo == null) R.string.promo_save_action else R.string.action_save_changes), maxLines = 1, softWrap = false)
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
internal fun ManualPromoPaymentDialog(
    summary: PromoFinancingSummary,
    onDismiss: () -> Unit,
    onConfirm: (Long, String) -> Unit
) {
    val defaultAmt = summary.requiredMonthlyPaymentCents
        .takeIf { it > 0L }
        ?.coerceAtMost(summary.promo.currentBalanceCents)
        ?: summary.promo.currentBalanceCents
    var amountText by remember(summary) { mutableStateOf(Formatters.centsToInputString(defaultAmt)) }
    var note by remember { mutableStateOf("") }
    val parsedCents = Formatters.parseDollarsToCents(amountText)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = stringResource(R.string.promo_pay_title, summary.promo.name),
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = stringResource(R.string.promo_pay_desc, Formatters.formatCents(summary.promo.currentBalanceCents)),
                    style = MaterialTheme.typography.bodySmall
                )
                OutlinedTextField(
                    value = amountText,
                    onValueChange = { amountText = it },
                    label = { Text(stringResource(R.string.promo_pay_amount_label), maxLines = 1, overflow = TextOverflow.Ellipsis) },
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
                enabled = parsedCents != null && parsedCents > 0L,
                onClick = { onConfirm(parsedCents ?: 0L, note.trim()) }
            ) {
                Text(stringResource(R.string.debt_action_log_payment), maxLines = 1, softWrap = false)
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
internal fun AddEditDebtDialog(
    initialDebt: DebtEntity?,
    onDismiss: () -> Unit,
    onSave: (DebtEntity) -> Unit,
    onSaveNewAccount: ((BankAccountEntity) -> Unit)? = null,
    onConvertToAccount: ((BankAccountType, Boolean, String, Long, String) -> Unit)? = null,
    onLinkSimpleFin: (() -> Unit)? = null
) {
    val allowCrossCategory = onSaveNewAccount != null || onConvertToAccount != null
    val isSimpleFinSynced = initialDebt?.isSimpleFinSynced == true
    var selectedCategory by remember(initialDebt) {
        mutableStateOf<UnifiedAccountCategory>(
            UnifiedAccountCategory.Debt(initialDebt?.debtType ?: DebtAccountType.CREDIT_CARD)
        )
    }
    var name by remember(initialDebt) { mutableStateOf(initialDebt?.name ?: "") }
    var currentBalanceText by remember(initialDebt) {
        mutableStateOf(initialDebt?.let { Formatters.centsToInputString(it.currentBalanceCents) } ?: "")
    }
    var originalBalanceText by remember(initialDebt) {
        mutableStateOf(initialDebt?.let { Formatters.centsToInputString(it.originalBalanceCents) } ?: "")
    }
    var availableCreditText by remember(initialDebt) {
        mutableStateOf(initialDebt?.availableCreditCents?.let { Formatters.centsToInputString(it) } ?: "")
    }
    var aprText by remember(initialDebt) {
        mutableStateOf(initialDebt?.let { Formatters.aprToInputString(it.aprBasisPoints) } ?: "")
    }
    var minPaymentText by remember(initialDebt) {
        mutableStateOf(initialDebt?.let { Formatters.centsToInputString(it.minimumPaymentCents) } ?: "")
    }
    var dueDayText by remember(initialDebt) {
        mutableStateOf((initialDebt?.dueDayOfMonth ?: 1).toString())
    }
    var autoInterest by remember(initialDebt) {
        mutableStateOf(if (isSimpleFinSynced) false else (initialDebt?.autoIncrementMonthlyInterest ?: false))
    }
    var interestDayText by remember(initialDebt) {
        mutableStateOf((initialDebt?.interestDayOfMonth ?: 1).toString())
    }
    var isPriority by remember(initialDebt) {
        mutableStateOf(initialDebt?.isPriority ?: false)
    }
    var isDefaultForBills by remember(initialDebt) { mutableStateOf(false) }
    var notes by remember(initialDebt) { mutableStateOf(initialDebt?.notes ?: "") }

    val selectedDebtType = (selectedCategory as? UnifiedAccountCategory.Debt)?.type
    val selectedBankType = (selectedCategory as? UnifiedAccountCategory.Bank)?.type

    val parsedCurrent = Formatters.parseDollarsToCents(currentBalanceText)
    val parsedOriginal = if (originalBalanceText.isBlank()) parsedCurrent else Formatters.parseDollarsToCents(originalBalanceText)
    val parsedAvailCredit = if (availableCreditText.isBlank()) null else Formatters.parseDollarsToCents(availableCreditText)
    val parsedApr = Formatters.parseAprToBasisPoints(aprText)
    val parsedMinPayment = Formatters.parseDollarsToCents(minPaymentText) ?: 0L
    val parsedDueDay = dueDayText.toIntOrNull()?.coerceIn(1, 31) ?: 1
    val parsedInterestDay = interestDayText.toIntOrNull()?.coerceIn(1, 28) ?: 1

    val previewMonthlyInterest = if (selectedDebtType != null && parsedCurrent != null && parsedApr != null) {
        DebtInterestEngine.calculateMonthlyInterestCents(parsedCurrent, parsedApr, selectedDebtType)
    } else 0L

    val isValid = if (selectedDebtType != null) {
        name.isNotBlank() && parsedCurrent != null && parsedCurrent >= 0L && parsedApr != null
    } else {
        name.isNotBlank() && parsedCurrent != null
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = when {
                    initialDebt == null && selectedBankType != null -> stringResource(R.string.debt_dialog_add_named, selectedBankType.localizedName())
                    initialDebt == null -> stringResource(R.string.debt_dialog_add_title)
                    selectedBankType != null -> stringResource(R.string.debt_dialog_move_named, selectedBankType.localizedName())
                    else -> stringResource(R.string.debt_dialog_edit_title)
                },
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
                if (allowCrossCategory) {
                    UnifiedAccountCategoryChips(
                        selected = selectedCategory,
                        onSelect = { selectedCategory = it }
                    )
                } else {
                    Text(stringResource(R.string.label_type), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        DebtAccountType.entries.forEach { option ->
                            FilterChip(
                                selected = selectedDebtType == option,
                                onClick = { selectedCategory = UnifiedAccountCategory.Debt(option) },
                                label = { Text(option.localizedName(), maxLines = 1, softWrap = false) }
                            )
                        }
                    }
                }

                if (initialDebt != null && selectedBankType != null) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Text(
                            text = stringResource(R.string.debt_switch_to_bank_info, selectedBankType.localizedName()),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }

                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.label_name_required), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    placeholder = {
                        Text(
                            stringResource(if (selectedBankType != null) R.string.debt_name_placeholder_bank else R.string.debt_name_placeholder_debt),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                if (selectedDebtType != null) {
                    if (selectedDebtType == DebtAccountType.CREDIT_CARD) {
                        OutlinedTextField(
                            value = currentBalanceText,
                            onValueChange = { currentBalanceText = it },
                            label = { Text(stringResource(R.string.label_balance_required), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    } else {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = currentBalanceText,
                                onValueChange = { currentBalanceText = it },
                                label = { Text(stringResource(R.string.label_balance_required), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = originalBalanceText,
                                onValueChange = { originalBalanceText = it },
                                label = { Text(stringResource(R.string.debt_starting_label), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                placeholder = { Text(stringResource(R.string.label_optional), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = aprText,
                            onValueChange = { aprText = it },
                            label = { Text(stringResource(R.string.label_apr_percent), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            placeholder = { Text("24.99", maxLines = 1, softWrap = false) },
                            leadingIcon = { Icon(AppIcons.Percent, contentDescription = null, modifier = Modifier.size(16.dp)) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = minPaymentText,
                            onValueChange = { minPaymentText = it },
                            label = { Text(stringResource(R.string.debt_min_pay_label), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    if (selectedDebtType == DebtAccountType.CREDIT_CARD || selectedDebtType == DebtAccountType.LINE_OF_CREDIT) {
                        OutlinedTextField(
                            value = availableCreditText,
                            onValueChange = { availableCreditText = it },
                            label = { Text(stringResource(R.string.debt_available_credit_label), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    if (previewMonthlyInterest > 0L) {
                        val accrualLabel = selectedDebtType.interestAccrualMethod.localizedName()
                        Text(
                            text = stringResource(R.string.debt_est_monthly_interest_preview, accrualLabel, Formatters.formatCents(previewMonthlyInterest)),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Medium
                        )
                    }

                    if (parsedCurrent != null && parsedCurrent <= 0L) {
                        Text(
                            text = stringResource(R.string.debt_no_payment_date_zero),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        OutlinedTextField(
                            value = dueDayText,
                            onValueChange = { dueDayText = it.filter(Char::isDigit).take(2) },
                            label = { Text(stringResource(R.string.debt_due_day_label), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    HorizontalDivider()

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.debt_auto_interest_title),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = if (isSimpleFinSynced) {
                                    stringResource(R.string.debt_auto_interest_disabled_sfin)
                                } else {
                                    stringResource(R.string.debt_auto_interest_desc, selectedDebtType.interestAccrualMethod.localizedName())
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Switch(
                            checked = if (isSimpleFinSynced) false else autoInterest,
                            onCheckedChange = { if (!isSimpleFinSynced) autoInterest = it },
                            enabled = !isSimpleFinSynced
                        )
                    }

                    if (autoInterest && !isSimpleFinSynced) {
                        OutlinedTextField(
                            value = interestDayText,
                            onValueChange = { interestDayText = it.filter(Char::isDigit).take(2) },
                            label = { Text(stringResource(R.string.debt_interest_day_label), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    HorizontalDivider()

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.debt_priority_title),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = if (initialDebt?.isPriority == true) {
                                    stringResource(R.string.debt_priority_desc_active, initialDebt.priorityRank)
                                } else {
                                    stringResource(R.string.debt_priority_desc_inactive)
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Switch(checked = isPriority, onCheckedChange = { isPriority = it })
                    }
                } else if (selectedBankType != null) {
                    OutlinedTextField(
                        value = currentBalanceText,
                        onValueChange = { currentBalanceText = it },
                        label = { Text(stringResource(R.string.label_current_balance_required), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    if (selectedBankType.canBeBillDefault) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.debt_default_bills_title),
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = stringResource(R.string.debt_default_bills_desc),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Switch(checked = isDefaultForBills, onCheckedChange = { isDefaultForBills = it })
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

                if (initialDebt != null && !isSimpleFinSynced && onLinkSimpleFin != null) {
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
                    if (selectedDebtType != null) {
                        val entity = DebtEntity(
                            id = initialDebt?.id ?: 0L,
                            name = name.trim(),
                            debtType = selectedDebtType,
                            originalBalanceCents = if (selectedDebtType == DebtAccountType.CREDIT_CARD) {
                                0L
                            } else {
                                (parsedOriginal ?: parsedCurrent ?: 0L).coerceAtLeast(parsedCurrent ?: 0L)
                            },
                            currentBalanceCents = parsedCurrent ?: 0L,
                            availableCreditCents = if (selectedDebtType == DebtAccountType.CREDIT_CARD || selectedDebtType == DebtAccountType.LINE_OF_CREDIT) {
                                parsedAvailCredit
                            } else {
                                null
                            },
                            aprBasisPoints = parsedApr ?: 0,
                            minimumPaymentCents = parsedMinPayment,
                            dueDayOfMonth = parsedDueDay,
                            autoIncrementMonthlyInterest = if (isSimpleFinSynced) false else autoInterest,
                            interestDayOfMonth = parsedInterestDay,
                            lastInterestAppliedYearMonth = initialDebt?.lastInterestAppliedYearMonth,
                            priorityRank = if (isPriority) (initialDebt?.priorityRank?.takeIf { it > 0 } ?: 1) else 0,
                            notes = notes.trim(),
                            simpleFinAccountId = initialDebt?.simpleFinAccountId,
                            holdingsJson = initialDebt?.holdingsJson ?: "",
                            lastSimpleFinSyncEpochMillis = initialDebt?.lastSimpleFinSyncEpochMillis,
                            createdAtEpochMillis = initialDebt?.createdAtEpochMillis ?: System.currentTimeMillis()
                        )
                        onSave(entity)
                    } else if (selectedBankType != null) {
                        val bal = parsedCurrent ?: 0L
                        val defBill = selectedBankType.canBeBillDefault && isDefaultForBills
                        if (initialDebt != null && onConvertToAccount != null) {
                            onConvertToAccount(selectedBankType, defBill, name.trim(), bal, notes.trim())
                        } else if (onSaveNewAccount != null) {
                            onSaveNewAccount(
                                BankAccountEntity(
                                    name = name.trim(),
                                    type = selectedBankType,
                                    balanceCents = bal,
                                    isDefaultForBills = defBill,
                                    notes = notes.trim()
                                )
                            )
                        }
                    }
                }
            ) {
                Text(
                    text = stringResource(
                        when {
                            initialDebt != null && selectedBankType != null -> R.string.action_convert_and_save
                            initialDebt == null -> R.string.action_save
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
internal fun DebtSimulatorAndDetailDialog(
    debt: DebtEntity,
    breakdown: DebtBalanceBreakdown,
    linkedItems: List<BudgetItemEntity>,
    totalTransactionCount: Int = 0,
    initialTransactions: List<DebtTransactionEntity> = emptyList(),
    onLoadRecentTransactions: (suspend () -> List<DebtTransactionEntity>)? = null,
    onOpenAllItems: (() -> Unit)? = null,
    onUndoManualTransaction: ((Long, () -> Unit) -> Unit)? = null,
    onDismiss: () -> Unit,
    onApplyInterestNow: () -> Unit,
    onUpdateLinkedPaymentAmount: (BudgetItemEntity, Long) -> Unit,
    onCreateLinkedRecurringPayment: () -> Unit,
    onAddPromoClick: () -> Unit,
    onRecordPaymentClick: () -> Unit,
    onEditLinkedItem: ((BudgetItemEntity) -> Unit)? = null
) {
    val finance = LocalFinanceColors.current
    val primaryLinked = linkedItems.firstOrNull { it.linkedPromoId == null } ?: linkedItems.firstOrNull()
    val revolvingBalance = breakdown.standardAprBalanceCents
    val baselinePayment = primaryLinked?.amountCents
        ?: debt.minimumPaymentCents.takeIf { it > 0L }
        ?: (DebtInterestEngine.calculateMonthlyInterestCents(revolvingBalance, debt.aprBasisPoints, debt.debtType) + 5_000L)

    var simulatedPaymentText by remember(debt.id, baselinePayment) {
        mutableStateOf(Formatters.centsToInputString(baselinePayment))
    }
    var recentTransactions by remember(debt.id, initialTransactions) { mutableStateOf(initialTransactions) }
    var reloadNonce by remember { mutableIntStateOf(0) }

    LaunchedEffect(debt.id, reloadNonce, totalTransactionCount) {
        if (onLoadRecentTransactions != null) {
            recentTransactions = onLoadRecentTransactions()
        }
    }

    val simulatedPaymentCents = Formatters.parseDollarsToCents(simulatedPaymentText) ?: 0L

    val estimate = DebtInterestEngine.estimatePaymentImpact(
        balanceCents = revolvingBalance,
        aprBasisPoints = debt.aprBasisPoints,
        proposedMonthlyPaymentCents = simulatedPaymentCents,
        baselinePaymentCents = baselinePayment.takeIf { it != simulatedPaymentCents },
        debtType = debt.debtType
    )

    val displayedCount = maxOf(totalTransactionCount, recentTransactions.size)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text(
                    text = debt.name,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (breakdown.activePromoBalanceCents > 0L) {
                        stringResource(
                            R.string.sim_header_with_promo,
                            debt.debtType.localizedName(),
                            Formatters.formatCents(debt.currentBalanceCents),
                            Formatters.formatCents(revolvingBalance),
                            Formatters.formatCents(breakdown.activePromoBalanceCents)
                        )
                    } else {
                        stringResource(
                            R.string.sim_header_standard,
                            debt.debtType.localizedName(),
                            Formatters.formatCents(debt.currentBalanceCents),
                            Formatters.formatApr(debt.aprBasisPoints)
                        )
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = stringResource(
                        if (breakdown.activePromoBalanceCents > 0L) R.string.sim_title_with_promo else R.string.sim_title_standard
                    ),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                OutlinedTextField(
                    value = simulatedPaymentText,
                    onValueChange = { simulatedPaymentText = it },
                    label = { Text(stringResource(R.string.sim_try_monthly_payment), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(25_00L to "+$25", 50_00L to "+$50", 100_00L to "+$100", 250_00L to "+$250").forEach { (delta, label) ->
                        AssistChip(
                            onClick = {
                                simulatedPaymentText = Formatters.centsToInputString(simulatedPaymentCents + delta)
                            },
                            label = { Text(label, maxLines = 1, softWrap = false) }
                        )
                    }
                }

                AprInterestEstimateCard(estimate = estimate)

                if (debt.currentBalanceCents > 0L) {
                    if (primaryLinked != null && simulatedPaymentCents > 0L && simulatedPaymentCents != primaryLinked.amountCents) {
                        Button(
                            onClick = { onUpdateLinkedPaymentAmount(primaryLinked, simulatedPaymentCents) },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = stringResource(R.string.sim_update_scheduled_payment, Formatters.formatCents(simulatedPaymentCents)),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    } else if (primaryLinked == null) {
                        OutlinedButton(
                            onClick = onCreateLinkedRecurringPayment,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(AppIcons.Link, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = stringResource(R.string.debt_schedule_monthly_payment),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                if (linkedItems.isNotEmpty() && onEditLinkedItem != null) {
                    val isZeroBalance = debt.currentBalanceCents <= 0L
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = stringResource(if (isZeroBalance) R.string.sim_linked_inactive_zero else R.string.sim_linked_tap_to_edit),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        linkedItems.forEach { item ->
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.surfaceContainer,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onEditLinkedItem(item) }
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 10.dp, vertical = 6.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = if (isZeroBalance) {
                                            stringResource(R.string.sim_linked_zero_row, item.title)
                                        } else {
                                            "${item.title} • ${Formatters.describeScheduleLocalized(item)}"
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = if (isZeroBalance) stringResource(R.string.label_zero_dollars) else Formatters.formatCents(item.amountCents),
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = if (isZeroBalance) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        }
                    }
                }

                OutlinedButton(
                    onClick = onAddPromoClick,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(AppIcons.Timer, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.promo_dialog_add_title),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                HorizontalDivider()

                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    OutlinedButton(
                        onClick = onRecordPaymentClick,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Text(stringResource(R.string.sim_log_payment_charge), maxLines = 1, softWrap = false)
                    }
                    if (!debt.isSimpleFinSynced && debt.aprBasisPoints > 0 && breakdown.estimatedMonthlyInterestCents > 0L) {
                        OutlinedButton(
                            onClick = onApplyInterestNow,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                        ) {
                            Icon(AppIcons.Autorenew, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(stringResource(R.string.sim_add_one_month_interest), maxLines = 1, softWrap = false)
                        }
                    }
                }

                HorizontalDivider()

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.sim_recent_activity, displayedCount),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    if (onOpenAllItems != null) {
                        TextButton(
                            onClick = onOpenAllItems,
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                        ) {
                            Text(stringResource(R.string.sim_view_all_items), maxLines = 1, softWrap = false)
                        }
                    }
                }
                if (recentTransactions.isEmpty()) {
                    Text(
                        text = stringResource(R.string.sim_no_activity),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    recentTransactions.take(15).forEach { tx ->
                        val isManual = tx.externalTransactionId.isNullOrBlank()
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = tx.note.ifBlank { tx.type.localizedName() },
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                val formattedDate = Formatters.formatDate(LocalDate.ofEpochDay(tx.dateEpochDay))
                                Text(
                                    text = if (tx.isPending) {
                                        stringResource(R.string.sim_date_pending, formattedDate)
                                    } else {
                                        formattedDate
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    text = Formatters.formatSignedCents(tx.amountCents),
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.Bold,
                                    color = if (tx.amountCents < 0) finance.income else finance.expense,
                                    maxLines = 1,
                                    softWrap = false
                                )
                                if (isManual && onUndoManualTransaction != null) {
                                    TextButton(
                                        onClick = { onUndoManualTransaction(tx.id) { reloadNonce++ } },
                                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp),
                                        modifier = Modifier.height(24.dp)
                                    ) {
                                        Icon(AppIcons.Undo, contentDescription = null, modifier = Modifier.size(12.dp))
                                        Spacer(modifier = Modifier.width(2.dp))
                                        Text(stringResource(R.string.action_undo), style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false)
                                    }
                                } else {
                                    Text(
                                        text = stringResource(R.string.label_bal_value, Formatters.formatCents(tx.balanceAfterCents)),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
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
}

@Composable
internal fun ManualDebtPaymentDialog(
    debt: DebtEntity,
    onDismiss: () -> Unit,
    onConfirm: (Long, String) -> Unit,
    onConfirmCharge: ((Long, String) -> Unit)? = null
) {
    var isChargeMode by remember(debt) { mutableStateOf(false) }
    var amountText by remember(debt) {
        mutableStateOf(
            if (debt.minimumPaymentCents > 0L) Formatters.centsToInputString(debt.minimumPaymentCents) else ""
        )
    }
    var note by remember { mutableStateOf("") }
    val parsedCents = Formatters.parseDollarsToCents(amountText)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = stringResource(
                    if (isChargeMode) R.string.manual_debt_charge_title else R.string.manual_debt_pay_title,
                    debt.name
                ),
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = stringResource(R.string.manual_debt_current_balance, Formatters.formatCents(debt.currentBalanceCents)),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (onConfirmCharge != null) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = !isChargeMode,
                            onClick = { isChargeMode = false },
                            label = { Text(stringResource(R.string.manual_debt_chip_payment), maxLines = 1, softWrap = false) }
                        )
                        FilterChip(
                            selected = isChargeMode,
                            onClick = { isChargeMode = true },
                            label = { Text(stringResource(R.string.manual_debt_chip_charge), maxLines = 1, softWrap = false) }
                        )
                    }
                }
                OutlinedTextField(
                    value = amountText,
                    onValueChange = { amountText = it },
                    label = {
                        Text(
                            stringResource(if (isChargeMode) R.string.manual_debt_charge_amount_label else R.string.promo_pay_amount_label),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text(stringResource(R.string.label_note_optional), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    placeholder = {
                        Text(
                            stringResource(if (isChargeMode) R.string.manual_debt_charge_placeholder else R.string.manual_debt_payment_placeholder),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                enabled = parsedCents != null && parsedCents > 0L,
                onClick = {
                    val amt = parsedCents ?: 0L
                    if (isChargeMode && onConfirmCharge != null) {
                        onConfirmCharge(amt, note.trim())
                    } else {
                        onConfirm(amt, note.trim())
                    }
                }
            ) {
                Text(
                    stringResource(if (isChargeMode) R.string.manual_debt_action_charge else R.string.debt_action_log_payment),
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
internal fun PayoffStrategyDialog(
    debts: List<DebtEntity>,
    promos: List<DebtPromoEntity>,
    onDismiss: () -> Unit
) {
    val finance = LocalFinanceColors.current
    var extraMonthlyText by remember { mutableStateOf("100.00") }
    var selectedStrategy by remember { mutableStateOf(PayoffStrategyMode.AVALANCHE) }
    val extraCents = Formatters.parseDollarsToCents(extraMonthlyText)?.coerceAtLeast(0L) ?: 0L

    val comparison = remember(debts, promos, extraCents) {
        DebtInterestEngine.comparePayoffStrategies(
            debts = debts,
            allPromos = promos,
            extraMonthlyBudgetCents = extraCents
        )
    }

    val activeResult: MultiDebtStrategyResult = when (selectedStrategy) {
        PayoffStrategyMode.AVALANCHE -> comparison.avalanche
        PayoffStrategyMode.SNOWBALL -> comparison.snowball
        PayoffStrategyMode.CURRENT_MINIMUMS -> comparison.currentPlan
    }

    val interestDiffSnowballVsAvalanche =
        comparison.snowball.totalInterestPaidCents - comparison.avalanche.totalInterestPaidCents

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text(
                    text = stringResource(R.string.strategy_dialog_title),
                    fontWeight = FontWeight.Bold,
                    maxLines = 2
                )
                Text(
                    text = stringResource(
                        R.string.strategy_dialog_subtitle,
                        Formatters.formatCents(comparison.totalStartingBalanceCents),
                        Formatters.formatCents(comparison.baseMonthlyMinimumCents)
                    ),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = extraMonthlyText,
                    onValueChange = { extraMonthlyText = it },
                    label = { Text(stringResource(R.string.strategy_extra_budget_label), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(0L to "$0", 50_00L to "+$50", 100_00L to "+$100", 250_00L to "+$250", 500_00L to "+$500").forEach { (amt, label) ->
                        AssistChip(
                            onClick = { extraMonthlyText = Formatters.centsToInputString(amt) },
                            label = { Text(label, maxLines = 1, softWrap = false) }
                        )
                    }
                }

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    listOf(PayoffStrategyMode.AVALANCHE, PayoffStrategyMode.SNOWBALL, PayoffStrategyMode.CURRENT_MINIMUMS).forEach { mode ->
                        FilterChip(
                            selected = selectedStrategy == mode,
                            onClick = { selectedStrategy = mode },
                            label = { Text(mode.localizedName(), maxLines = 1, softWrap = false) }
                        )
                    }
                }

                // Side-by-side comparison cards
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    StrategySummaryBox(
                        title = stringResource(R.string.strategy_avalanche),
                        subtitle = stringResource(R.string.strategy_avalanche_short),
                        result = comparison.avalanche,
                        highlighted = selectedStrategy == PayoffStrategyMode.AVALANCHE,
                        onClick = { selectedStrategy = PayoffStrategyMode.AVALANCHE },
                        modifier = Modifier.weight(1f)
                    )
                    StrategySummaryBox(
                        title = stringResource(R.string.strategy_snowball),
                        subtitle = stringResource(R.string.strategy_snowball_short),
                        result = comparison.snowball,
                        highlighted = selectedStrategy == PayoffStrategyMode.SNOWBALL,
                        onClick = { selectedStrategy = PayoffStrategyMode.SNOWBALL },
                        modifier = Modifier.weight(1f)
                    )
                }

                if (interestDiffSnowballVsAvalanche > 0L) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = finance.incomeContainer.copy(alpha = 0.55f),
                        border = BorderStroke(1.dp, finance.income.copy(alpha = 0.4f))
                    ) {
                        Text(
                            text = stringResource(
                                R.string.strategy_diff_callout,
                                Formatters.formatCents(interestDiffSnowballVsAvalanche),
                                Formatters.formatCents(extraCents)
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = finance.income,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }

                HorizontalDivider()

                Text(
                    text = stringResource(R.string.strategy_order_title, activeResult.mode.localizedName()),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = activeResult.mode.localizedSubtitle(),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (activeResult.payoffOrder.any { it.priorityRank > 0 }) {
                    Text(
                        text = stringResource(R.string.strategy_priority_note, activeResult.mode.localizedName()),
                        style = MaterialTheme.typography.labelSmall,
                        color = finance.warning,
                        fontWeight = FontWeight.Medium
                    )
                }

                activeResult.payoffOrder.forEachIndexed { idx, step ->
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        border = BorderStroke(
                            width = if (step.priorityRank > 0) 1.5.dp else 1.dp,
                            color = if (step.priorityRank > 0) finance.warning.copy(alpha = 0.65f) else MaterialTheme.colorScheme.outlineVariant
                        )
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = "${idx + 1}. ${step.debtName}",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (step.priorityRank > 0) {
                                    BadgeChip(
                                        text = stringResource(R.string.label_priority_rank, step.priorityRank),
                                        containerColor = finance.warning.copy(alpha = 0.16f),
                                        contentColor = finance.warning
                                    )
                                }
                                Text(
                                    text = stringResource(
                                        R.string.strategy_step_meta,
                                        Formatters.formatCents(step.startingBalanceCents),
                                        Formatters.formatApr(step.aprBasisPoints)
                                    ),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = step.paidOffInMonth?.let { stringResource(R.string.label_month_short_number, it) } ?: stringResource(R.string.label_years_over_50),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = if (step.paidOffInMonth != null) finance.income else finance.expense,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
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
}

@Composable
private fun StrategySummaryBox(
    title: String,
    subtitle: String,
    result: MultiDebtStrategyResult,
    highlighted: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val finance = LocalFinanceColors.current
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (highlighted) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f) else MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(
            width = if (highlighted) 1.5.dp else 1.dp,
            color = if (highlighted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
        ),
        modifier = modifier.clickable(onClick = onClick)
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                softWrap = false
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            AutoSizeSingleLineText(
                text = result.monthsToDebtFree?.let { pluralString(it, R.string.count_month_one, R.string.count_month_other) } ?: stringResource(R.string.label_years_over_50),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = finance.income,
                minFontSize = 11.sp
            )
            AutoSizeSingleLineText(
                text = stringResource(R.string.strategy_int_label, Formatters.formatCents(result.totalInterestPaidCents)),
                style = MaterialTheme.typography.labelSmall,
                color = finance.expense,
                minFontSize = 9.sp
            )
        }
    }
}
