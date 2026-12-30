package com.danielsapps.budget1337.ui.components

import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.danielsapps.budget1337.R
import com.danielsapps.budget1337.data.local.AccountTransactionEntity
import com.danielsapps.budget1337.data.local.BudgetItemEntity
import com.danielsapps.budget1337.data.local.DebtTransactionEntity
import com.danielsapps.budget1337.data.local.OccurrenceRecordEntity
import com.danielsapps.budget1337.data.repository.AccountItemFilterMode
import com.danielsapps.budget1337.domain.Formatters
import com.danielsapps.budget1337.domain.RecurrenceCalculator
import com.danielsapps.budget1337.domain.ScheduledOccurrence
import com.danielsapps.budget1337.sync.SelectedSimpleFinItem
import com.danielsapps.budget1337.sync.SimpleFinClient
import com.danielsapps.budget1337.sync.SimpleFinHolding
import com.danielsapps.budget1337.sync.SimpleFinTransaction
import com.danielsapps.budget1337.ui.theme.AppIcons
import com.danielsapps.budget1337.ui.theme.LocalFinanceColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlin.math.abs
import kotlin.time.Duration.Companion.milliseconds

/**
 * Normalized display row inside [SimpleFinAccountItemsDialog], abstracting over:
 * - saved [AccountTransactionEntity]
 * - saved [DebtTransactionEntity]
 * - unsaved [SimpleFinTransaction] from an Import Review draft
 */
data class AccountItemDisplayRow(
    val rowKey: String,
    val localRowId: Long?,
    val externalTransactionId: String?,
    val title: String,
    val subtitle: String,
    val date: LocalDate,
    /** Positive = inflow (bank deposit OR card payment), Negative = outflow (bank charge OR card purchase). */
    val displaySignedCents: Long,
    /** Positive = cash in (income), Negative = cash out (bill/charge/debt payment). */
    val cashFlowImpactCents: Long,
    val isPending: Boolean,
    val isFromDebtAccount: Boolean,
    /** True when this is a payment toward a credit card / loan balance (positive in SimpleFIN, negative in DebtTransactionEntity). */
    val isDebtPayment: Boolean,
    val typeLabel: String
)

private enum class ItemsViewerTab {
    TRANSACTIONS,
    HOLDINGS
}

private const val PAGE_SIZE = 100

/**
 * High-volume paginated Account & Card Items dialog.
 *
 * Upholds the SimpleFIN Total-Only Invariant: displays individual items & holdings transparently,
 * clearly notes that only the account total affects net worth/totals unless matched to an
 * already-added bill/debt/income, supports manual Match/Unmatch, Undo for manual entries, and
 * multi-select -> "+ Recurring" creation.
 */
@Composable
fun SimpleFinAccountItemsDialog(
    accountName: String,
    categoryLabel: String,
    balanceCents: Long,
    isDebtAccount: Boolean,
    isSimpleFinSynced: Boolean,
    totalItemCount: Int,
    holdingsJson: String,
    allItems: List<BudgetItemEntity>,
    allOccurrences: List<OccurrenceRecordEntity>,
    /** Either supply [loadSavedPage] (SQL-paginated mode) OR [draftTransactions] (in-memory draft preview mode). */
    loadSavedPage: (suspend (searchQuery: String, filterMode: AccountItemFilterMode, limit: Int, offset: Int) -> List<AccountItemDisplayRow>)? = null,
    draftTransactions: List<SimpleFinTransaction>? = null,
    onDismiss: () -> Unit,
    onAddRecurringFromSelected: (List<SelectedSimpleFinItem>) -> Unit,
    onMatchToOccurrence: ((externalTxId: String, amountAbsCents: Long, txDate: LocalDate, item: BudgetItemEntity, scheduledDate: LocalDate, onDone: () -> Unit) -> Unit)? = null,
    onUnmatchTransaction: ((externalTxId: String, onDone: () -> Unit) -> Unit)? = null,
    onUndoManualTransaction: ((localRowId: Long, onDone: () -> Unit) -> Unit)? = null
) {
    val context = LocalContext.current
    val finance = LocalFinanceColors.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    val holdings = remember(holdingsJson) { SimpleFinClient.decodeHoldingsJson(holdingsJson) }
    val itemTitleById = remember(allItems) { allItems.associate { it.id to it.title } }
    val matchedOccByExternalId = remember(allOccurrences) {
        allOccurrences.mapNotNull { occ -> occ.externalTransactionId?.let { it to occ } }.toMap()
    }

    var activeTab by remember { mutableStateOf(ItemsViewerTab.TRANSACTIONS) }
    var searchQuery by remember { mutableStateOf("") }
    var debouncedQuery by remember { mutableStateOf("") }
    var filterMode by remember { mutableStateOf(AccountItemFilterMode.ALL) }
    var reloadNonce by remember { mutableIntStateOf(0) }

    LaunchedEffect(searchQuery) {
        if (searchQuery.isEmpty()) {
            debouncedQuery = ""
        } else {
            delay(150.milliseconds)
            debouncedQuery = searchQuery
        }
    }

    val loadedRows = remember { mutableStateListOf<AccountItemDisplayRow>() }
    var isLoading by remember { mutableStateOf(false) }
    var hasMore by remember { mutableStateOf(false) }

    val selectedRows = remember { mutableStateMapOf<String, AccountItemDisplayRow>() }

    var matchingRow by remember { mutableStateOf<AccountItemDisplayRow?>(null) }
    var undoConfirmRow by remember { mutableStateOf<AccountItemDisplayRow?>(null) }

    // Draft in-memory rows (for ImportReviewDialog preview)
    val allDraftRows = remember(draftTransactions, isDebtAccount, accountName) {
        if (draftTransactions == null) {
            emptyList()
        } else {
            val zone = ZoneId.systemDefault()
            draftTransactions.mapIndexed { idx, tx ->
                val rawAmt = SimpleFinClient.parseAmountToCents(tx.amount)
                val epochSec = tx.posted.takeIf { it > 0L } ?: tx.transactedAt ?: (System.currentTimeMillis() / 1000L)
                val date = Instant.ofEpochSecond(epochSec).atZone(zone).toLocalDate()
                val title = tx.payee?.takeIf { it.isNotBlank() } ?: tx.description.ifBlank {
                    resources.getString(R.string.items_dialog_default_sfin_item)
                }
                val subtitle = if (tx.description.isNotBlank() && !tx.description.equals(title, ignoreCase = true)) tx.description else ""
                val isDebtPay = isDebtAccount && rawAmt > 0L
                AccountItemDisplayRow(
                    rowKey = tx.id.ifBlank { "draft_$idx" },
                    localRowId = null,
                    externalTransactionId = tx.id.takeIf { it.isNotBlank() },
                    title = title,
                    subtitle = subtitle,
                    date = date,
                    displaySignedCents = rawAmt,
                    cashFlowImpactCents = if (isDebtPay) -abs(rawAmt) else rawAmt,
                    isPending = tx.pending,
                    isFromDebtAccount = isDebtAccount,
                    isDebtPayment = isDebtPay,
                    typeLabel = when {
                        isDebtPay -> resources.getString(R.string.items_dialog_type_payment)
                        isDebtAccount -> resources.getString(R.string.items_dialog_type_charge)
                        rawAmt >= 0L -> resources.getString(R.string.items_dialog_type_deposit)
                        else -> resources.getString(R.string.items_dialog_type_charge)
                    }
                )
            }.sortedWith(compareByDescending<AccountItemDisplayRow> { it.isPending }.thenByDescending { it.date })
        }
    }

    // Load first page whenever debounced search, filter, or reloadNonce changes
    LaunchedEffect(debouncedQuery, filterMode, reloadNonce, allDraftRows) {
        if (loadSavedPage != null) {
            isLoading = true
            val firstPage = loadSavedPage(debouncedQuery, filterMode, PAGE_SIZE, 0)
            loadedRows.clear()
            loadedRows.addAll(firstPage)
            hasMore = firstPage.size >= PAGE_SIZE
            isLoading = false
        } else {
            val q = debouncedQuery.trim().lowercase()
            val filtered = allDraftRows.filter { row ->
                val matchesQuery = q.isEmpty() ||
                    row.title.lowercase().contains(q) ||
                    row.subtitle.lowercase().contains(q)
                val isMatched = row.externalTransactionId != null && row.externalTransactionId in matchedOccByExternalId
                val matchesFilter = when (filterMode) {
                    AccountItemFilterMode.ALL -> true
                    AccountItemFilterMode.UNMATCHED -> !isMatched
                    AccountItemFilterMode.MATCHED -> isMatched
                    AccountItemFilterMode.INCOME -> row.displaySignedCents > 0L
                    AccountItemFilterMode.EXPENSE -> row.displaySignedCents < 0L
                    AccountItemFilterMode.PENDING -> row.isPending
                }
                matchesQuery && matchesFilter
            }
            loadedRows.clear()
            loadedRows.addAll(filtered)
            hasMore = false
        }
    }

    fun loadNextPage() {
        if (loadSavedPage == null || isLoading || !hasMore) return
        scope.launch {
            isLoading = true
            val next = loadSavedPage(debouncedQuery, filterMode, PAGE_SIZE, loadedRows.size)
            loadedRows.addAll(next)
            hasMore = next.size >= PAGE_SIZE
            isLoading = false
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .fillMaxHeight(0.88f),
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                // Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 8.dp, top = 14.dp, bottom = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = accountName,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            BadgeChip(
                                text = categoryLabel,
                                containerColor = if (isDebtAccount) finance.expenseContainer else MaterialTheme.colorScheme.primaryContainer,
                                contentColor = if (isDebtAccount) finance.expense else MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            BadgeChip(
                                text = stringResource(R.string.label_total_value, Formatters.formatCents(balanceCents)),
                                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                contentColor = MaterialTheme.colorScheme.onSurface
                            )
                            if (isSimpleFinSynced) {
                                BadgeChip(
                                    text = stringResource(R.string.brand_simplefin),
                                    containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                                    contentColor = MaterialTheme.colorScheme.onTertiaryContainer
                                )
                            }
                        }
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(AppIcons.Close, contentDescription = stringResource(R.string.cd_close))
                    }
                }

                // Total-only calculation disclaimer for SimpleFIN accounts
                if (isSimpleFinSynced) {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 2.dp),
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)
                    ) {
                        Text(
                            text = stringResource(R.string.items_dialog_disclaimer),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                        )
                    }
                }

                // Holdings vs Transactions tabs (when holdings exist)
                if (holdings.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = activeTab == ItemsViewerTab.TRANSACTIONS,
                            onClick = { activeTab = ItemsViewerTab.TRANSACTIONS },
                            label = {
                                Text(
                                    text = stringResource(R.string.label_items_count, totalItemCount),
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        )
                        FilterChip(
                            selected = activeTab == ItemsViewerTab.HOLDINGS,
                            onClick = { activeTab = ItemsViewerTab.HOLDINGS },
                            label = {
                                Text(
                                    text = stringResource(R.string.label_holdings_count, holdings.size),
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        )
                    }
                }

                if (activeTab == ItemsViewerTab.HOLDINGS) {
                    HoldingsListContent(
                        holdings = holdings,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                    )
                } else {
                    // Search + Filter Chips
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            placeholder = { Text(stringResource(R.string.items_dialog_search_placeholder)) },
                            leadingIcon = { Icon(AppIcons.Search, contentDescription = null) },
                            trailingIcon = {
                                if (searchQuery.isNotBlank()) {
                                    IconButton(onClick = { searchQuery = "" }) {
                                        Icon(AppIcons.Close, contentDescription = stringResource(R.string.cd_clear_search))
                                    }
                                }
                            },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            AccountItemFilterMode.entries.forEach { mode ->
                                val chipLabel = when {
                                    isDebtAccount && mode == AccountItemFilterMode.INCOME -> stringResource(R.string.filter_payments)
                                    isDebtAccount && mode == AccountItemFilterMode.EXPENSE -> stringResource(R.string.filter_charges_short)
                                    else -> mode.localizedName()
                                }
                                FilterChip(
                                    selected = filterMode == mode,
                                    onClick = { filterMode = mode },
                                    label = {
                                        Text(
                                            text = chipLabel,
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                    }
                                )
                            }
                        }
                    }

                    HorizontalDivider()

                    // Items List
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                    ) {
                        if (isLoading && loadedRows.isEmpty()) {
                            CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
                        } else if (loadedRows.isEmpty()) {
                            EmptyStateView(
                                icon = AppIcons.ReceiptLong,
                                title = stringResource(
                                    if (searchQuery.isNotBlank() || filterMode != AccountItemFilterMode.ALL) {
                                        R.string.items_dialog_empty_filtered
                                    } else {
                                        R.string.items_dialog_empty_all
                                    }
                                ),
                                message = stringResource(
                                    if (isSimpleFinSynced) {
                                        R.string.items_dialog_empty_sfin_msg
                                    } else {
                                        R.string.items_dialog_empty_local_msg
                                    }
                                )
                            )
                        } else {
                            LazyColumn(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                item(key = "top_spacer", contentType = "spacer") {
                                    Spacer(modifier = Modifier.height(6.dp))
                                }

                                items(
                                    items = loadedRows,
                                    key = { it.rowKey },
                                    contentType = { "account_item" }
                                ) { row ->
                                    val isSelected = row.rowKey in selectedRows
                                    val matchedOcc = row.externalTransactionId?.let { matchedOccByExternalId[it] }
                                    val matchedItemTitle = matchedOcc?.let { itemTitleById[it.budgetItemId] }

                                    AccountItemCard(
                                        row = row,
                                        isSelected = isSelected,
                                        matchedItemTitle = matchedItemTitle,
                                        matchedOccDate = matchedOcc?.let { LocalDate.ofEpochDay(it.scheduledDateEpochDay) },
                                        canMatch = loadSavedPage != null &&
                                            onMatchToOccurrence != null &&
                                            !row.isPending &&
                                            !row.externalTransactionId.isNullOrBlank(),
                                        canUndo = loadSavedPage != null &&
                                            onUndoManualTransaction != null &&
                                            row.externalTransactionId == null &&
                                            row.localRowId != null,
                                        onToggleSelect = {
                                            if (row.rowKey in selectedRows) {
                                                selectedRows.remove(row.rowKey)
                                            } else {
                                                selectedRows[row.rowKey] = row
                                            }
                                        },
                                        onMatchClick = { matchingRow = row },
                                        onUnmatchClick = {
                                            val extId = row.externalTransactionId ?: return@AccountItemCard
                                            onUnmatchTransaction?.invoke(extId) { reloadNonce++ }
                                        },
                                        onUndoClick = { undoConfirmRow = row }
                                    )
                                }

                                if (hasMore) {
                                    item(key = "load_more", contentType = "load_more") {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(vertical = 8.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            if (isLoading) {
                                                CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
                                            } else {
                                                OutlinedButton(onClick = ::loadNextPage) {
                                                    Text(stringResource(R.string.action_load_more_items))
                                                }
                                            }
                                        }
                                    }
                                }

                                item(key = "bottom_spacer", contentType = "spacer") {
                                    Spacer(modifier = Modifier.height(10.dp))
                                }
                            }
                        }
                    }
                }

                HorizontalDivider()

                // Sticky Bottom Action Bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (selectedRows.isNotEmpty()) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.items_dialog_selected_count, selectedRows.size),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                softWrap = false
                            )
                            TextButton(onClick = { selectedRows.clear() }) {
                                Text(stringResource(R.string.action_clear), maxLines = 1, softWrap = false)
                            }
                        }
                        Button(
                            onClick = {
                                val chosen = selectedRows.values.map { r ->
                                    SelectedSimpleFinItem(
                                        externalTransactionId = r.externalTransactionId,
                                        label = r.title,
                                        signedCashImpactCents = r.cashFlowImpactCents,
                                        date = r.date,
                                        isPending = r.isPending,
                                        isFromDebtAccount = r.isFromDebtAccount,
                                        isDebtPayment = r.isDebtPayment,
                                        accountOrDebtName = accountName
                                    )
                                }
                                if (chosen.isNotEmpty()) {
                                    onAddRecurringFromSelected(chosen)
                                }
                            }
                        ) {
                            Icon(AppIcons.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = stringResource(R.string.items_dialog_recurring_count, selectedRows.size),
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    } else {
                        Text(
                            text = stringResource(
                                if (activeTab == ItemsViewerTab.HOLDINGS) {
                                    R.string.items_dialog_holdings_hint
                                } else {
                                    R.string.items_dialog_select_hint
                                }
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        TextButton(onClick = onDismiss) {
                            Text(stringResource(R.string.action_close), maxLines = 1, softWrap = false)
                        }
                    }
                }
            }
        }
    }

    // Manual Match-to-Occurrence Picker Dialog
    matchingRow?.let { row ->
        val extId = row.externalTransactionId
        if (extId != null && onMatchToOccurrence != null) {
            MatchItemToOccurrenceDialog(
                row = row,
                allItems = allItems,
                allOccurrences = allOccurrences,
                onDismiss = { matchingRow = null },
                onSelectOccurrence = { occ ->
                    onMatchToOccurrence(
                        extId,
                        abs(row.displaySignedCents),
                        row.date,
                        occ.item,
                        occ.scheduledDate
                    ) {
                        reloadNonce++
                    }
                    matchingRow = null
                }
            )
        }
    }

    // Confirm Undo Manual Transaction Dialog
    undoConfirmRow?.let { row ->
        val localId = row.localRowId
        if (localId != null && onUndoManualTransaction != null) {
            AlertDialog(
                onDismissRequest = { undoConfirmRow = null },
                title = { Text(stringResource(R.string.items_dialog_undo_title)) },
                text = {
                    Text(
                        stringResource(
                            R.string.items_dialog_undo_msg,
                            row.title,
                            Formatters.formatSignedCents(row.displaySignedCents)
                        )
                    )
                },
                confirmButton = {
                    Button(
                        onClick = {
                            onUndoManualTransaction(localId) { reloadNonce++ }
                            undoConfirmRow = null
                        }
                    ) {
                        Text(stringResource(R.string.action_undo))
                    }
                },
                dismissButton = {
                    TextButton(onClick = { undoConfirmRow = null }) { Text(stringResource(R.string.action_cancel)) }
                }
            )
        }
    }
}

@Composable
private fun AccountItemCard(
    row: AccountItemDisplayRow,
    isSelected: Boolean,
    matchedItemTitle: String?,
    matchedOccDate: LocalDate?,
    canMatch: Boolean,
    canUndo: Boolean,
    onToggleSelect: () -> Unit,
    onMatchClick: () -> Unit,
    onUnmatchClick: () -> Unit,
    onUndoClick: () -> Unit
) {
    val context = LocalContext.current
    val finance = LocalFinanceColors.current
    val isPositiveColor = row.displaySignedCents > 0L

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onToggleSelect),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isSelected) {
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
            } else {
                MaterialTheme.colorScheme.surfaceContainerLow
            }
        ),
        border = BorderStroke(
            width = if (isSelected) 1.5.dp else 1.dp,
            color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
        )
    ) {
        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Checkbox(
                    checked = isSelected,
                    onCheckedChange = { onToggleSelect() },
                    modifier = Modifier.size(36.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = row.title,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (row.subtitle.isNotBlank()) {
                        Text(
                            text = row.subtitle,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Text(
                        text = "${Formatters.formatDate(row.date)} • ${row.typeLabel}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                AutoSizeSingleLineText(
                    text = Formatters.formatSignedCents(row.displaySignedCents),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = if (isPositiveColor) finance.income else finance.expense,
                    minFontSize = 11.sp
                )
            }

            // Status Badges & Action Row
            val hasBadgesOrActions = row.isPending || matchedItemTitle != null || row.externalTransactionId == null || canMatch || canUndo
            if (hasBadgesOrActions) {
                Spacer(modifier = Modifier.height(6.dp))
                FlowRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 42.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (row.isPending) {
                        BadgeChip(
                            text = stringResource(R.string.label_pending),
                            containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                            contentColor = MaterialTheme.colorScheme.onTertiaryContainer
                        )
                    }
                    if (matchedItemTitle != null) {
                        val dateSuffix = matchedOccDate?.let { " (${Formatters.formatMonthDay(it)})" }.orEmpty()
                        BadgeChip(
                            text = stringResource(R.string.items_dialog_matched_badge, matchedItemTitle, dateSuffix),
                            containerColor = finance.incomeContainer,
                            contentColor = finance.income
                        )
                    }
                    if (row.externalTransactionId == null) {
                        BadgeChip(
                            text = stringResource(R.string.label_manual),
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                            contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                if (canMatch || canUndo) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 34.dp, top = 2.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (canMatch) {
                            if (matchedItemTitle != null) {
                                TextButton(onClick = onUnmatchClick) {
                                    Icon(AppIcons.LinkOff, contentDescription = null, modifier = Modifier.size(15.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(stringResource(R.string.items_dialog_action_unmatch), maxLines = 1, softWrap = false)
                                }
                            } else {
                                TextButton(onClick = onMatchClick) {
                                    Icon(AppIcons.Link, contentDescription = null, modifier = Modifier.size(15.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(stringResource(R.string.items_dialog_action_match), maxLines = 1, softWrap = false)
                                }
                            }
                        }
                        if (canUndo) {
                            TextButton(onClick = onUndoClick) {
                                Icon(AppIcons.Delete, contentDescription = null, modifier = Modifier.size(15.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(stringResource(R.string.action_undo), maxLines = 1, softWrap = false)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HoldingsListContent(
    holdings: List<SimpleFinHolding>,
    modifier: Modifier = Modifier
) {
    LazyColumn(
        modifier = modifier.padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        itemsIndexed(
            items = holdings,
            key = { index, h -> "${h.id}_${h.symbol}_$index" },
            contentType = { _, _ -> "holding" }
        ) { _, h ->
            val marketValueCents = SimpleFinClient.parseOptionalAmountToCents(h.effectiveMarketValue)
            val costBasisCents = SimpleFinClient.parseOptionalAmountToCents(h.effectiveCostBasis)
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = h.symbol.takeIf { it.isNotBlank() } ?: h.description.ifBlank { stringResource(R.string.items_dialog_holding_fallback) },
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (h.description.isNotBlank() && !h.description.equals(h.symbol, ignoreCase = true)) {
                            Text(
                                text = h.description,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        val sharesLabel = if (h.shares.isNotBlank()) stringResource(R.string.count_shares_value, h.shares) else null
                        val costLabel = costBasisCents?.let { stringResource(R.string.items_dialog_cost_value, Formatters.formatCents(it)) }
                        val metaLine = buildList {
                            if (sharesLabel != null) add(sharesLabel)
                            if (costLabel != null) add(costLabel)
                        }.joinToString(" • ")
                        if (metaLine.isNotBlank()) {
                            Text(
                                text = metaLine,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    if (marketValueCents != null) {
                        Spacer(modifier = Modifier.width(8.dp))
                        AutoSizeSingleLineText(
                            text = Formatters.formatCents(marketValueCents),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            minFontSize = 11.sp
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MatchItemToOccurrenceDialog(
    row: AccountItemDisplayRow,
    allItems: List<BudgetItemEntity>,
    allOccurrences: List<OccurrenceRecordEntity>,
    onDismiss: () -> Unit,
    onSelectOccurrence: (ScheduledOccurrence) -> Unit
) {
    val context = LocalContext.current
    val finance = LocalFinanceColors.current
    var search by remember { mutableStateOf("") }
    val txAbs = abs(row.displaySignedCents)

    val candidates = remember(row, allItems, allOccurrences, search) {
        val window = RecurrenceCalculator.generateOccurrencesForRange(
            items = allItems,
            records = allOccurrences,
            rangeStart = row.date.minusDays(35),
            rangeEnd = row.date.plusDays(35)
        )
        val q = search.trim().lowercase()
        window.filter { occ ->
            q.isEmpty() ||
                occ.item.title.lowercase().contains(q) ||
                occ.item.category.lowercase().contains(q)
        }.sortedWith(
            compareBy<ScheduledOccurrence> { it.isCompleted }
                .thenBy { abs(it.amountCents - txAbs) }
                .thenBy { abs(ChronoUnit.DAYS.between(it.date, row.date)) }
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = stringResource(R.string.items_dialog_match_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = stringResource(
                        R.string.items_dialog_match_sub,
                        row.title,
                        Formatters.formatCents(txAbs),
                        Formatters.formatMonthDay(row.date)
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = search,
                    onValueChange = { search = it },
                    placeholder = { Text(stringResource(R.string.items_dialog_match_placeholder)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (candidates.isEmpty()) {
                    Text(
                        text = stringResource(R.string.items_dialog_match_empty),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(280.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(
                            items = candidates,
                            key = { "${it.item.id}_${it.scheduledDate.toEpochDay()}" },
                            contentType = { "match_candidate" }
                        ) { occ ->
                            Card(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onSelectOccurrence(occ) },
                                shape = RoundedCornerShape(10.dp),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(10.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Text(
                                                text = occ.item.title,
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f, fill = false)
                                            )
                                            if (occ.isCompleted) {
                                                Icon(
                                                    imageVector = AppIcons.CheckCircle,
                                                    contentDescription = stringResource(R.string.cd_already_paid),
                                                    tint = finance.income,
                                                    modifier = Modifier.size(14.dp)
                                                )
                                            }
                                        }
                                        Text(
                                            text = "${Formatters.formatDate(occ.date)} • ${occ.item.kind.localizedName()}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = Formatters.formatCents(occ.amountCents),
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = if (occ.item.kind.isIncome) finance.income else finance.expense,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        }
    )
}

/**
 * Helper converters to map Room transaction entities into [AccountItemDisplayRow].
 */
fun AccountTransactionEntity.toDisplayRow(context: Context? = null): AccountItemDisplayRow {
    val typeLabel = context?.let { type.localizedName(it) } ?: type.displayName
    val cleanTitle = note.ifBlank { typeLabel }
    val cleanSub = if (rawDescription.isNotBlank() && !rawDescription.equals(cleanTitle, ignoreCase = true)) {
        rawDescription
    } else {
        ""
    }
    return AccountItemDisplayRow(
        rowKey = "acc_tx_$id",
        localRowId = id,
        externalTransactionId = externalTransactionId,
        title = cleanTitle,
        subtitle = cleanSub,
        date = LocalDate.ofEpochDay(dateEpochDay),
        displaySignedCents = amountCents,
        cashFlowImpactCents = amountCents,
        isPending = isPending,
        isFromDebtAccount = false,
        isDebtPayment = false,
        typeLabel = typeLabel
    )
}

fun DebtTransactionEntity.toDisplayRow(context: Context? = null): AccountItemDisplayRow {
    val baseTypeLabel = context?.let { type.localizedName(it) } ?: type.displayName
    val cleanTitle = note.ifBlank { baseTypeLabel }
    val cleanSub = if (rawDescription.isNotBlank() && !rawDescription.equals(cleanTitle, ignoreCase = true)) {
        rawDescription
    } else {
        ""
    }
    // On DebtTransactionEntity, negative = payment toward debt; positive = charge/interest.
    // Display payments in green (+) or clearly labeled, charges in red (-).
    val isPayment = amountCents < 0L
    val displaySigned = -amountCents // Payment shown as +$200 (green), charge shown as -$45 (red)
    val paymentLabel = context?.getString(R.string.items_dialog_type_payment) ?: "Payment"
    return AccountItemDisplayRow(
        rowKey = "debt_tx_$id",
        localRowId = id,
        externalTransactionId = externalTransactionId,
        title = cleanTitle,
        subtitle = cleanSub,
        date = LocalDate.ofEpochDay(dateEpochDay),
        displaySignedCents = displaySigned,
        cashFlowImpactCents = -abs(amountCents), // Both card charges and card payments are cash outflows
        isPending = isPending,
        isFromDebtAccount = true,
        isDebtPayment = isPayment,
        typeLabel = if (isPayment) paymentLabel else baseTypeLabel
    )
}
