package com.danielsapps.budget1337.ui.screens

import android.app.DatePickerDialog
import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.danielsapps.budget1337.R
import com.danielsapps.budget1337.data.local.BankAccountEntity
import com.danielsapps.budget1337.data.local.BudgetItemEntity
import com.danielsapps.budget1337.data.local.DebtEntity
import com.danielsapps.budget1337.data.model.SurplusAllocationOrder
import com.danielsapps.budget1337.domain.BillPaycheckAllocation
import com.danielsapps.budget1337.domain.CalendarDayIndicators
import com.danielsapps.budget1337.domain.CalendarScheduleBuilder
import com.danielsapps.budget1337.domain.CalendarScheduleEntry
import com.danielsapps.budget1337.domain.DebtInterestEngine
import com.danielsapps.budget1337.domain.Formatters
import com.danielsapps.budget1337.domain.GoalPaycheckAllocation
import com.danielsapps.budget1337.domain.PaycheckBucket
import com.danielsapps.budget1337.domain.PriorityDebtPaycheckAllocation
import com.danielsapps.budget1337.domain.ScheduledOccurrence
import com.danielsapps.budget1337.ui.BudgetUiState
import com.danielsapps.budget1337.ui.components.AppBrandIcon
import com.danielsapps.budget1337.ui.components.AprInterestEstimateCard
import com.danielsapps.budget1337.ui.components.AutoSizeSingleLineText
import com.danielsapps.budget1337.ui.components.BadgeChip
import com.danielsapps.budget1337.ui.components.EmptyStateView
import com.danielsapps.budget1337.ui.components.MonthSelectorBar
import com.danielsapps.budget1337.ui.components.PaycheckCapConfigDialog
import com.danielsapps.budget1337.ui.components.SimpleFinSyncIconButton
import com.danielsapps.budget1337.ui.components.SummaryMetricCard
import com.danielsapps.budget1337.ui.components.ThemeCycleIconButton
import com.danielsapps.budget1337.ui.i18n.asString
import com.danielsapps.budget1337.ui.i18n.pluralString
import com.danielsapps.budget1337.ui.theme.AppIcons
import com.danielsapps.budget1337.ui.theme.LocalFinanceColors
import com.danielsapps.budget1337.ui.theme.ThemeMode
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import kotlin.math.ceil

enum class ScheduleViewMode(
    val label: String,
    @param:StringRes val labelRes: Int
) {
    BY_DATE("Calendar", R.string.cal_view_by_date),
    BY_PAYCHECK("By Paycheck", R.string.cal_view_by_paycheck),
    INSIGHTS("Insights", R.string.cal_view_insights)
}

@Composable
fun OverviewCalendarScreen(
    uiState: BudgetUiState,
    themeMode: ThemeMode,
    onCycleThemeMode: () -> Unit,
    onPreviousMonth: () -> Unit,
    onNextMonth: () -> Unit,
    onJumpToday: () -> Unit,
    onSelectDate: (LocalDate?) -> Unit,
    onToggleCompleted: (ScheduledOccurrence) -> Unit,
    onUpdateOccurrence: (ScheduledOccurrence, Boolean, Long, LocalDate?, String?) -> Unit,
    onToggleGoalSaved: (GoalPaycheckAllocation, Long?) -> Unit,
    onAddItemClick: (LocalDate?) -> Unit,
    initialViewMode: ScheduleViewMode = ScheduleViewMode.BY_DATE,
    onSetOccurrenceSkipped: (ScheduledOccurrence, Boolean) -> Unit = { _, _ -> },
    onEditBudgetItem: (BudgetItemEntity) -> Unit = {},
    onSyncSimpleFin: () -> Unit = {},
    onCheckNewSimpleFinAccounts: () -> Unit = {},
    onOpenAccountsTab: () -> Unit = {},
    onTogglePriorityDebtPaid: (PriorityDebtPaycheckAllocation, Long?) -> Unit = { _, _ -> },
    onChangeMaxPaycheckAllocationPercent: (Int) -> Unit = {},
    onChangeSurplusAllocationOrder: (SurplusAllocationOrder) -> Unit = {},
    onDelayOccurrenceToNextPaycheck: (ScheduledOccurrence, LocalDate?) -> Unit = { _, _ -> },
    onDelayOccurrenceToPaycheck: (ScheduledOccurrence, ScheduledOccurrence) -> Unit = { _, _ -> },
    onDelayAllPastDueToNextPaycheck: () -> Unit = {},
    onResetOccurrenceSchedule: (ScheduledOccurrence) -> Unit = {},
    upcomingPaycheckTargets: () -> List<ScheduledOccurrence> = { emptyList() }
) {
    val finance = LocalFinanceColors.current
    val debtMap = remember(uiState.debts) { uiState.debts.associateBy { it.id } }
    val accountMap = remember(uiState.bankAccounts) { uiState.bankAccounts.associateBy { it.id } }
    val paycheckSourceAccountByKey = remember(uiState.paycheckPlan.buckets) {
        uiState.paycheckPlan.buckets.associate { it.paycheckKey to it.paycheckOccurrence.item.linkedAccountId }
    }
    var editingOccurrence by remember { mutableStateOf<ScheduledOccurrence?>(null) }
    var viewMode by rememberSaveable { mutableStateOf(initialViewMode) }
    var showSkipped by remember { mutableStateOf(false) }
    var showCapConfigDialog by remember { mutableStateOf(false) }

    val calendarSchedule = remember(uiState.monthOccurrences, uiState.paycheckPlan, uiState.selectedDate) {
        CalendarScheduleBuilder.buildCalendarSchedule(
            monthOccurrences = uiState.monthOccurrences,
            paycheckPlan = uiState.paycheckPlan,
            selectedDate = uiState.selectedDate
        )
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                ),
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        AppBrandIcon(size = 36.dp)
                        Column {
                            Text(
                                text = stringResource(R.string.app_name),
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = stringResource(
                                    when (viewMode) {
                                        ScheduleViewMode.BY_DATE -> R.string.cal_subtitle_date
                                        ScheduleViewMode.BY_PAYCHECK -> R.string.cal_subtitle_paycheck
                                        ScheduleViewMode.INSIGHTS -> R.string.cal_subtitle_insights
                                    }
                                ),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                },
                actions = {
                    if (uiState.simpleFinState.isConnected) {
                        SimpleFinSyncIconButton(
                            isSyncing = uiState.isSimpleFinSyncing,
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
        },
        floatingActionButton = {
            FloatingActionButton(onClick = { onAddItemClick(uiState.selectedDate) }) {
                Icon(AppIcons.Add, contentDescription = stringResource(R.string.cd_add_bill_or_paycheck))
            }
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item(key = "month_selector", contentType = "month_selector") {
                MonthSelectorBar(
                    yearMonth = uiState.selectedMonth,
                    onPrevious = onPreviousMonth,
                    onNext = onNextMonth,
                    onToday = onJumpToday
                )
            }

            item(key = "overview_metrics", contentType = "metrics") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SummaryMetricCard(
                        label = stringResource(R.string.cal_metric_income),
                        amountText = Formatters.formatCents(uiState.totalIncomeCents),
                        accentColor = finance.income,
                        subtitle = stringResource(R.string.cal_metric_received_sub, Formatters.formatCents(uiState.receivedIncomeCents)),
                        modifier = Modifier.weight(1f)
                    )
                    SummaryMetricCard(
                        label = stringResource(R.string.cal_metric_bills_debts),
                        amountText = Formatters.formatCents(uiState.totalExpenseCents),
                        accentColor = finance.expense,
                        subtitle = stringResource(R.string.cal_metric_paid_sub, Formatters.formatCents(uiState.paidExpenseCents)),
                        modifier = Modifier.weight(1f)
                    )
                    SummaryMetricCard(
                        label = stringResource(R.string.cal_metric_left_over),
                        amountText = Formatters.formatSignedCents(uiState.netCashflowCents),
                        accentColor = if (uiState.netCashflowCents >= 0) finance.income else finance.expense,
                        subtitle = pluralString(uiState.monthOccurrences.size, R.string.count_item_one, R.string.count_item_other),
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            if (uiState.bankAccounts.isNotEmpty()) {
                item(key = "balances_strip", contentType = "balances_strip") {
                    AccountBalancesStrip(
                        checkingCents = uiState.totalCheckingCents,
                        savingsCents = uiState.totalSavingsCents,
                        investmentsCents = uiState.totalInvestmentsCents,
                        onClick = onOpenAccountsTab
                    )
                }
            }

            if (uiState.pastDueOccurrences.isNotEmpty()) {
                item(key = "past_due_banner", contentType = "past_due_banner") {
                    PastDueItemsCard(
                        pastDueOccurrences = uiState.pastDueOccurrences,
                        totalPastDueCents = uiState.totalPastDueCents,
                        onToggleCompleted = onToggleCompleted,
                        onDelayToNextPaycheck = { occ -> onDelayOccurrenceToNextPaycheck(occ, null) },
                        onDelayAllToNextPaycheck = onDelayAllPastDueToNextPaycheck,
                        onClickOccurrence = { editingOccurrence = it }
                    )
                }
            }

            item(key = "view_mode_chips", contentType = "filter_bar") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ScheduleViewMode.entries.forEach { mode ->
                        FilterChip(
                            selected = viewMode == mode,
                            onClick = { viewMode = mode },
                            leadingIcon = {
                                Icon(
                                    imageVector = when (mode) {
                                        ScheduleViewMode.BY_DATE -> AppIcons.CalendarMonth
                                        ScheduleViewMode.BY_PAYCHECK -> AppIcons.Payments
                                        ScheduleViewMode.INSIGHTS -> AppIcons.BarChart
                                    },
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            },
                            label = { Text(stringResource(mode.labelRes), maxLines = 1, softWrap = false) }
                        )
                    }
                    if (viewMode == ScheduleViewMode.BY_DATE || viewMode == ScheduleViewMode.BY_PAYCHECK) {
                        FilterChip(
                            selected = uiState.appSettings.maxPaycheckAllocationPercent < 100,
                            onClick = { showCapConfigDialog = true },
                            leadingIcon = {
                                Icon(AppIcons.Tune, contentDescription = null, modifier = Modifier.size(15.dp))
                            },
                            label = {
                                Text(
                                    text = stringResource(R.string.cal_chip_cap, uiState.appSettings.maxPaycheckAllocationPercent),
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        )
                    }
                    if (viewMode == ScheduleViewMode.BY_DATE && uiState.monthSkippedOccurrences.isNotEmpty()) {
                        FilterChip(
                            selected = showSkipped,
                            onClick = { showSkipped = !showSkipped },
                            leadingIcon = {
                                Icon(AppIcons.EventBusy, contentDescription = null, modifier = Modifier.size(15.dp))
                            },
                            label = {
                                Text(
                                    text = stringResource(R.string.cal_chip_skipped_count, uiState.monthSkippedOccurrences.size),
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        )
                    }
                }
            }

            when (viewMode) {
                ScheduleViewMode.BY_DATE -> {
                    item(key = "calendar_grid", contentType = "calendar_grid") {
                        MonthlyCalendarGrid(
                            yearMonth = uiState.selectedMonth,
                            indicatorsByDate = calendarSchedule.indicatorsByDate,
                            showSaveLegend = calendarSchedule.hasAnySaveInMonth,
                            selectedDate = uiState.selectedDate,
                            onDateClick = onSelectDate
                        )
                    }

                    item(key = "schedule_header", contentType = "section_header") {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            AutoSizeSingleLineText(
                                text = if (uiState.selectedDate != null) {
                                    stringResource(R.string.cal_scheduled_date, Formatters.formatDate(uiState.selectedDate))
                                } else {
                                    stringResource(R.string.cal_month_schedule, Formatters.formatYearMonth(uiState.selectedMonth))
                                },
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                minFontSize = 12.sp,
                                modifier = Modifier.weight(1f)
                            )
                            if (calendarSchedule.visibleTotalToSaveCents > 0L) {
                                Spacer(modifier = Modifier.width(6.dp))
                                BadgeChip(
                                    text = stringResource(R.string.cal_badge_save_amount, Formatters.formatCents(calendarSchedule.visibleTotalToSaveCents)),
                                    containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                                    contentColor = MaterialTheme.colorScheme.onTertiaryContainer
                                )
                            }
                            if (uiState.selectedDate != null) {
                                Spacer(modifier = Modifier.width(6.dp))
                                TextButton(
                                    onClick = { onSelectDate(null) },
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                                ) {
                                    Text(stringResource(R.string.action_show_all), maxLines = 1, softWrap = false)
                                }
                            }
                        }
                    }

                    if (calendarSchedule.visibleEntries.isEmpty()) {
                        item(key = "empty_schedule", contentType = "empty_state") {
                            EmptyStateView(
                                icon = AppIcons.CalendarMonth,
                                title = stringResource(
                                    if (uiState.selectedDate != null) {
                                        R.string.cal_empty_day_title
                                    } else {
                                        R.string.cal_empty_month_title
                                    }
                                ),
                                message = stringResource(R.string.cal_empty_message)
                            )
                        }
                    } else {
                        items(
                            items = calendarSchedule.visibleEntries,
                            key = { it.stableKey },
                            contentType = {
                                when (it) {
                                    is CalendarScheduleEntry.Occurrence -> "occurrence_row"
                                    is CalendarScheduleEntry.SaveAsideBill -> "save_aside_row"
                                    is CalendarScheduleEntry.GoalSave -> "goal_save_row"
                                    is CalendarScheduleEntry.PriorityDebtSave -> "priority_debt_row"
                                }
                            }
                        ) { entry ->
                            when (entry) {
                                is CalendarScheduleEntry.Occurrence -> {
                                    val occ = entry.occurrence
                                    OccurrenceRowCard(
                                        occurrence = occ,
                                        linkedDebt = occ.item.linkedDebtId?.let { debtMap[it] },
                                        linkedAccount = occ.item.linkedAccountId?.let { accountMap[it] },
                                        onToggleCompleted = { onToggleCompleted(occ) },
                                        onDelayToNextPaycheck = if (occ.item.kind.isExpense && !occ.isCompleted) {
                                            { onDelayOccurrenceToNextPaycheck(occ, null) }
                                        } else {
                                            null
                                        },
                                        onClick = { editingOccurrence = occ }
                                    )
                                }
                                is CalendarScheduleEntry.SaveAsideBill -> {
                                    SaveAsideOccurrenceCard(
                                        entry = entry,
                                        onClick = { editingOccurrence = entry.allocation.billOccurrence },
                                        onDelayToNextPaycheck = if (!entry.allocation.billOccurrence.isCompleted) {
                                            { onDelayOccurrenceToNextPaycheck(entry.allocation.billOccurrence, entry.paycheckDate) }
                                        } else {
                                            null
                                        }
                                    )
                                }
                                is CalendarScheduleEntry.GoalSave -> {
                                    GoalSaveOccurrenceCard(
                                        entry = entry,
                                        onToggleSaved = {
                                            onToggleGoalSaved(
                                                entry.allocation,
                                                paycheckSourceAccountByKey[entry.allocation.paycheckKey]
                                            )
                                        }
                                    )
                                }
                                is CalendarScheduleEntry.PriorityDebtSave -> {
                                    PriorityDebtOccurrenceCard(
                                        entry = entry,
                                        onTogglePaid = {
                                            onTogglePriorityDebtPaid(
                                                entry.allocation,
                                                paycheckSourceAccountByKey[entry.allocation.paycheckKey]
                                            )
                                        }
                                    )
                                }
                            }
                        }
                    }

                    if (showSkipped && uiState.monthSkippedOccurrences.isNotEmpty()) {
                        item(key = "skipped_header", contentType = "section_header") {
                            Text(
                                text = stringResource(R.string.cal_skipped_dates_header, uiState.monthSkippedOccurrences.size),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 6.dp)
                            )
                        }
                        items(
                            items = uiState.monthSkippedOccurrences,
                            key = { "skipped_${it.item.id}_${it.scheduledDate.toEpochDay()}" },
                            contentType = { "skipped_row" }
                        ) { skipped ->
                            SkippedOccurrenceCard(
                                occurrence = skipped,
                                onRestore = { onSetOccurrenceSkipped(skipped, false) }
                            )
                        }
                    }
                }

                ScheduleViewMode.BY_PAYCHECK -> {
                    // --- BY PAYCHECK MODE ---
                    val plan = uiState.paycheckPlan

                    if (plan.uncoveredBills.isNotEmpty()) {
                        item(key = "checking_cushion", contentType = "cushion_card") {
                            CheckingCushionCard(
                                uncoveredBills = plan.uncoveredBills,
                                totalUncoveredCents = plan.uncoveredTotalCents,
                                totalCheckingCents = plan.totalCheckingCents,
                                checkingCovers = plan.checkingCoversUncovered,
                                onToggleBillCompleted = onToggleCompleted,
                                onDelayBillToNextPaycheck = { bill -> onDelayOccurrenceToNextPaycheck(bill, null) },
                                onBillClick = { editingOccurrence = it }
                            )
                        }
                    }

                    if (plan.priorMonthCoveredBills.isNotEmpty()) {
                        item(key = "prior_month_covered", contentType = "prior_covered_card") {
                            PriorMonthCoveredCard(
                                allocations = plan.priorMonthCoveredBills,
                                onBillClick = { editingOccurrence = it }
                            )
                        }
                    }

                    if (plan.buckets.isEmpty()) {
                        item(key = "empty_paychecks", contentType = "empty_state") {
                            EmptyStateView(
                                icon = AppIcons.Payments,
                                title = stringResource(R.string.cal_empty_paychecks_title, Formatters.formatYearMonth(uiState.selectedMonth)),
                                message = stringResource(R.string.cal_empty_paychecks_message)
                            )
                        }
                    } else {
                        items(
                            items = plan.buckets,
                            key = { "bucket_${it.paycheckKey}" },
                            contentType = { "paycheck_bucket" }
                        ) { bucket ->
                            PaycheckBucketCard(
                                bucket = bucket,
                                onPaycheckClick = { editingOccurrence = bucket.paycheckOccurrence },
                                onToggleBillCompleted = onToggleCompleted,
                                onDelayBillToNextPaycheck = { bill ->
                                    onDelayOccurrenceToNextPaycheck(bill, bucket.paycheckOccurrence.date)
                                },
                                onBillClick = { editingOccurrence = it },
                                onToggleGoalSaved = { goalAlloc ->
                                    onToggleGoalSaved(goalAlloc, bucket.paycheckOccurrence.item.linkedAccountId)
                                },
                                onTogglePriorityDebtPaid = { debtAlloc ->
                                    onTogglePriorityDebtPaid(debtAlloc, bucket.paycheckOccurrence.item.linkedAccountId)
                                }
                            )
                        }
                    }
                }

                ScheduleViewMode.INSIGHTS -> {
                    item(key = "insights_cashflow", contentType = "insights_card") {
                        MonthlyCashflowInsightsCard(
                            incomeCents = uiState.totalIncomeCents,
                            receivedIncomeCents = uiState.receivedIncomeCents,
                            expenseCents = uiState.totalExpenseCents,
                            paidExpenseCents = uiState.paidExpenseCents,
                            netCashflowCents = uiState.netCashflowCents
                        )
                    }

                    item(key = "insights_categories", contentType = "insights_card") {
                        SpendingByCategoryCard(
                            occurrences = uiState.monthOccurrences
                        )
                    }

                    item(key = "insights_upcoming", contentType = "insights_card") {
                        UpcomingItemsInsightsCard(
                            selectedMonth = uiState.selectedMonth,
                            occurrences = uiState.monthOccurrences,
                            onToggleCompleted = onToggleCompleted,
                            onClickOccurrence = { editingOccurrence = it }
                        )
                    }
                }
            }

            item(key = "bottom_spacer", contentType = "spacer") { Spacer(modifier = Modifier.height(72.dp)) }
        }
    }

    editingOccurrence?.let { occ ->
        val linkedDebt = occ.item.linkedDebtId?.let { debtMap[it] }
        val standardAprBalanceCents = linkedDebt?.let { debt ->
            uiState.debtBreakdowns[debt.id]?.standardAprBalanceCents ?: debt.currentBalanceCents
        } ?: 0L
        val upcomingPaychecks = remember(occ, uiState.allItems, uiState.allOccurrences) {
            upcomingPaycheckTargets()
        }
        OccurrenceDetailDialog(
            occurrence = occ,
            linkedDebt = linkedDebt,
            standardAprBalanceCents = standardAprBalanceCents,
            linkedAccount = occ.item.linkedAccountId?.let { accountMap[it] },
            upcomingPaychecks = upcomingPaychecks,
            onDismiss = { editingOccurrence = null },
            onSave = { completed, amountCents, overrideDate, note ->
                onUpdateOccurrence(occ, completed, amountCents, overrideDate, note)
                editingOccurrence = null
            },
            onDelayToNextPaycheck = {
                onDelayOccurrenceToNextPaycheck(occ, null)
                editingOccurrence = null
            },
            onDelayToPaycheck = { targetCheck ->
                onDelayOccurrenceToPaycheck(occ, targetCheck)
                editingOccurrence = null
            },
            onResetSchedule = {
                onResetOccurrenceSchedule(occ)
                editingOccurrence = null
            },
            onSkip = {
                onSetOccurrenceSkipped(occ, true)
                editingOccurrence = null
            },
            onEditRecurringRule = {
                editingOccurrence = null
                onEditBudgetItem(occ.item)
            }
        )
    }

    if (showCapConfigDialog) {
        PaycheckCapConfigDialog(
            maxAllocationPercent = uiState.appSettings.maxPaycheckAllocationPercent,
            surplusAllocationOrder = uiState.appSettings.surplusAllocationOrder,
            onChangeMaxAllocationPercent = onChangeMaxPaycheckAllocationPercent,
            onChangeSurplusAllocationOrder = onChangeSurplusAllocationOrder,
            onDismiss = { showCapConfigDialog = false }
        )
    }
}

@Composable
private fun AccountBalancesStrip(
    checkingCents: Long,
    savingsCents: Long,
    investmentsCents: Long,
    onClick: () -> Unit
) {
    val finance = LocalFinanceColors.current
    val showInvestments = investmentsCents > 0L

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = AppIcons.AccountBalanceWallet,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp)
            )

            Row(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                BalanceStripMetric(
                    label = stringResource(R.string.cal_strip_cash),
                    value = Formatters.formatCents(checkingCents),
                    valueColor = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.weight(1f)
                )
                BalanceStripMetric(
                    label = stringResource(R.string.cal_strip_savings),
                    value = Formatters.formatCents(savingsCents),
                    valueColor = finance.income,
                    modifier = Modifier.weight(1f)
                )
                if (showInvestments) {
                    BalanceStripMetric(
                        label = stringResource(R.string.cal_strip_invested),
                        value = Formatters.formatCents(investmentsCents),
                        valueColor = MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            Icon(
                imageVector = AppIcons.KeyboardArrowRight,
                contentDescription = stringResource(R.string.cd_open_accounts),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
private fun BalanceStripMetric(
    label: String,
    value: String,
    valueColor: Color,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier) {
        AutoSizeSingleLineText(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            minFontSize = 9.sp
        )
        AutoSizeSingleLineText(
            text = value,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            color = valueColor,
            minFontSize = 10.sp
        )
    }
}

@Composable
private fun CheckingCushionCard(
    uncoveredBills: List<ScheduledOccurrence>,
    totalUncoveredCents: Long,
    totalCheckingCents: Long,
    checkingCovers: Boolean,
    onToggleBillCompleted: (ScheduledOccurrence) -> Unit,
    onDelayBillToNextPaycheck: (ScheduledOccurrence) -> Unit,
    onBillClick: (ScheduledOccurrence) -> Unit
) {
    val finance = LocalFinanceColors.current
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (checkingCovers) {
                MaterialTheme.colorScheme.surfaceContainerLow
            } else {
                finance.expenseContainer.copy(alpha = 0.45f)
            }
        ),
        border = BorderStroke(
            1.dp,
            if (checkingCovers) MaterialTheme.colorScheme.outlineVariant else finance.expense.copy(alpha = 0.7f)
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
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = AppIcons.WarningAmber,
                        contentDescription = null,
                        tint = if (checkingCovers) finance.warning else finance.expense,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = stringResource(R.string.cal_due_before_first_paycheck),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                AutoSizeSingleLineText(
                    text = Formatters.formatCents(totalUncoveredCents),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = finance.expense,
                    minFontSize = 11.sp
                )
            }

            Text(
                text = if (checkingCovers) {
                    stringResource(R.string.cal_covered_by_cash, Formatters.formatCents(totalCheckingCents))
                } else {
                    stringResource(
                        R.string.cal_cash_short_by,
                        Formatters.formatCents(totalCheckingCents),
                        Formatters.formatCents(totalUncoveredCents - totalCheckingCents)
                    )
                },
                style = MaterialTheme.typography.labelSmall,
                color = if (checkingCovers) finance.income else finance.expense,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

            uncoveredBills.forEach { bill ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onBillClick(bill) }
                        .padding(vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = { onToggleBillCompleted(bill) },
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(
                            imageVector = if (bill.isCompleted) AppIcons.CheckCircle else AppIcons.RadioButtonUnchecked,
                            contentDescription = stringResource(R.string.cd_toggle_paid),
                            tint = if (bill.isCompleted) finance.income else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = bill.item.title,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = stringResource(R.string.cal_due_pay_from_cash, Formatters.formatMonthDay(bill.date)),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(modifier = Modifier.width(4.dp))
                    AutoSizeSingleLineText(
                        text = "-" + Formatters.formatCents(bill.amountCents),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Bold,
                        color = finance.expense,
                        minFontSize = 11.sp
                    )
                    if (!bill.isCompleted) {
                        IconButton(
                            onClick = { onDelayBillToNextPaycheck(bill) },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(
                                imageVector = AppIcons.SkipNext,
                                contentDescription = stringResource(R.string.cd_delay_to_next_paycheck),
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PriorMonthCoveredCard(
    allocations: List<BillPaycheckAllocation>,
    onBillClick: (ScheduledOccurrence) -> Unit
) {
    val finance = LocalFinanceColors.current
    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.cal_already_set_aside_last_month),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(8.dp))
                AutoSizeSingleLineText(
                    text = Formatters.formatCents(allocations.sumOf { it.allocatedAmountCents }),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = finance.income,
                    minFontSize = 11.sp
                )
            }
            allocations.forEach { alloc ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onBillClick(alloc.billOccurrence) }
                        .padding(vertical = 2.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (alloc.isSplit) {
                            BadgeChip(
                                text = alloc.fractionLabel,
                                containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                                contentColor = MaterialTheme.colorScheme.onTertiaryContainer
                            )
                        }
                        Text(
                            text = stringResource(
                                R.string.cal_title_due_date,
                                alloc.billOccurrence.item.title,
                                Formatters.formatMonthDay(alloc.billOccurrence.date)
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    AutoSizeSingleLineText(
                        text = Formatters.formatCents(alloc.allocatedAmountCents),
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold,
                        minFontSize = 10.sp
                    )
                }
            }
        }
    }
}

@Composable
private fun PaycheckBucketCard(
    bucket: PaycheckBucket,
    onPaycheckClick: () -> Unit,
    onToggleBillCompleted: (ScheduledOccurrence) -> Unit,
    onDelayBillToNextPaycheck: (ScheduledOccurrence) -> Unit,
    onBillClick: (ScheduledOccurrence) -> Unit,
    onToggleGoalSaved: (GoalPaycheckAllocation) -> Unit,
    onTogglePriorityDebtPaid: (PriorityDebtPaycheckAllocation) -> Unit
) {
    val finance = LocalFinanceColors.current
    val paycheck = bucket.paycheckOccurrence
    val leftoverColor = if (bucket.leftoverAfterGoalsCents >= 0L) finance.income else finance.expense
    val hasPriorityDebt = bucket.priorityDebtAllocations.isNotEmpty()
    val goalsAndDebtTotalCents = bucket.totalGoalSavingsCents + bucket.totalPriorityDebtExtraCents

    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Paycheck header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onPaycheckClick),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = paycheck.item.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = Formatters.formatDate(paycheck.date),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            softWrap = false
                        )
                        if (paycheck.isCompleted) {
                            BadgeChip(stringResource(R.string.label_received), finance.incomeContainer, finance.income)
                        }
                        if (bucket.maxAllocationPercent < 100) {
                            BadgeChip(
                                text = stringResource(R.string.cal_bucket_cap_badge, bucket.maxAllocationPercent),
                                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.width(8.dp))
                AutoSizeSingleLineText(
                    text = "+" + Formatters.formatCents(bucket.paycheckAmountCents),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = finance.income,
                    minFontSize = 12.sp
                )
            }

            // Compact 3-column mini-stats bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainer)
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                BucketMiniStat(
                    label = stringResource(R.string.cal_bucket_for_bills),
                    value = Formatters.formatCents(bucket.totalBillsCents),
                    valueColor = finance.expense,
                    modifier = Modifier.weight(1f)
                )
                BucketMiniStat(
                    label = stringResource(if (hasPriorityDebt) R.string.cal_bucket_goals_debt else R.string.cal_bucket_for_goals),
                    value = Formatters.formatCents(goalsAndDebtTotalCents),
                    valueColor = MaterialTheme.colorScheme.tertiary,
                    modifier = Modifier.weight(1f)
                )
                BucketMiniStat(
                    label = stringResource(if (bucket.maxAllocationPercent < 100) R.string.cal_bucket_breathing_room else R.string.cal_bucket_left_to_spend),
                    value = Formatters.formatSignedCents(bucket.leftoverAfterGoalsCents),
                    valueColor = leftoverColor,
                    modifier = Modifier.weight(1f)
                )
            }

            // Bill, goal, and priority debt allocations
            if (bucket.billAllocations.isEmpty() && bucket.goalAllocations.isEmpty() && bucket.priorityDebtAllocations.isEmpty()) {
                Text(
                    text = stringResource(R.string.cal_bucket_empty),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                if (bucket.billAllocations.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        bucket.billAllocations.forEach { alloc ->
                            PaycheckBillRow(
                                allocation = alloc,
                                onToggleCompleted = { onToggleBillCompleted(alloc.billOccurrence) },
                                onDelayToNextPaycheck = { onDelayBillToNextPaycheck(alloc.billOccurrence) },
                                onClick = { onBillClick(alloc.billOccurrence) }
                            )
                        }
                    }
                }

                if (bucket.goalAllocations.isNotEmpty()) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = AppIcons.Savings,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.tertiary,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = stringResource(R.string.cal_bucket_goals_header),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.tertiary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        bucket.goalAllocations.forEach { goalAlloc ->
                            PaycheckGoalRow(
                                allocation = goalAlloc,
                                onToggleSaved = { onToggleGoalSaved(goalAlloc) }
                            )
                        }
                    }
                }

                if (bucket.priorityDebtAllocations.isNotEmpty()) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = AppIcons.Flag,
                            contentDescription = null,
                            tint = finance.warning,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = stringResource(R.string.cal_bucket_priority_debts_header),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = finance.warning,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        bucket.priorityDebtAllocations.forEach { debtAlloc ->
                            PaycheckPriorityDebtRow(
                                allocation = debtAlloc,
                                onTogglePaid = { onTogglePriorityDebtPaid(debtAlloc) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BucketMiniStat(
    label: String,
    value: String,
    valueColor: Color,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier) {
        AutoSizeSingleLineText(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            minFontSize = 9.sp
        )
        AutoSizeSingleLineText(
            text = value,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            color = valueColor,
            minFontSize = 10.sp
        )
    }
}

@Composable
private fun PaycheckBillRow(
    allocation: BillPaycheckAllocation,
    onToggleCompleted: () -> Unit,
    onDelayToNextPaycheck: () -> Unit,
    onClick: () -> Unit
) {
    val finance = LocalFinanceColors.current
    val today = remember { LocalDate.now() }
    val occ = allocation.billOccurrence
    val isPastDue = occ.isPastDue(today)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(
                if (allocation.isSaveAside) {
                    MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.22f)
                } else {
                    Color.Transparent
                }
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onToggleCompleted,
                modifier = Modifier.size(32.dp)
            ) {
                Icon(
                    imageVector = if (occ.isCompleted) AppIcons.CheckCircle else AppIcons.RadioButtonUnchecked,
                    contentDescription = stringResource(if (occ.isCompleted) R.string.cd_mark_pending else R.string.cd_mark_paid),
                    tint = if (occ.isCompleted) finance.income else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = occ.item.title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    textDecoration = if (occ.isCompleted) TextDecoration.LineThrough else TextDecoration.None,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (occ.installmentLabel != null || allocation.isSplit || allocation.isSaveAside || isPastDue || occ.isDelayedToCheck) {
                    Spacer(modifier = Modifier.height(2.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        if (isPastDue) {
                            BadgeChip(
                                text = stringResource(R.string.label_past_due),
                                containerColor = finance.expenseContainer,
                                contentColor = finance.expense
                            )
                        }
                        if (occ.isDelayedToCheck) {
                            BadgeChip(
                                text = stringResource(R.string.label_delayed),
                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                                contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                        occ.installmentLabel?.let { label ->
                            BadgeChip(
                                text = stringResource(R.string.label_pay_fraction, label),
                                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                        }
                        if (allocation.isSplit) {
                            BadgeChip(
                                text = allocation.fractionLabel,
                                containerColor = if (allocation.isSaveAside) {
                                    MaterialTheme.colorScheme.tertiaryContainer
                                } else {
                                    MaterialTheme.colorScheme.primaryContainer
                                },
                                contentColor = if (allocation.isSaveAside) {
                                    MaterialTheme.colorScheme.onTertiaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                }
                            )
                        } else if (allocation.isSaveAside) {
                            BadgeChip(
                                text = stringResource(R.string.label_save_short),
                                containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                                contentColor = MaterialTheme.colorScheme.onTertiaryContainer
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.width(6.dp))

            AutoSizeSingleLineText(
                text = "-" + Formatters.formatCents(allocation.allocatedAmountCents),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Bold,
                color = if (allocation.isSaveAside) finance.warning else finance.expense,
                minFontSize = 11.sp
            )

            if (!occ.isCompleted) {
                IconButton(
                    onClick = onDelayToNextPaycheck,
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(
                        imageVector = AppIcons.SkipNext,
                        contentDescription = stringResource(R.string.cd_delay_to_next_paycheck),
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }

        Text(
            text = allocation.actionNoteUiText.asString(),
            style = MaterialTheme.typography.labelSmall,
            color = if (allocation.isSaveAside) finance.warning else MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 32.dp, end = 4.dp, top = 2.dp)
        )
    }
}

@Composable
private fun PaycheckGoalRow(
    allocation: GoalPaycheckAllocation,
    onToggleSaved: () -> Unit
) {
    val finance = LocalFinanceColors.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(
                if (allocation.isSavedForPaycheck) {
                    finance.incomeContainer.copy(alpha = 0.25f)
                } else {
                    Color.Transparent
                }
            )
            .clickable(onClick = onToggleSaved)
            .padding(horizontal = 4.dp, vertical = 6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onToggleSaved,
                modifier = Modifier.size(32.dp)
            ) {
                Icon(
                    imageVector = if (allocation.isSavedForPaycheck) AppIcons.CheckCircle else AppIcons.RadioButtonUnchecked,
                    contentDescription = stringResource(if (allocation.isSavedForPaycheck) R.string.cd_undo_goal_transfer else R.string.cd_mark_goal_saved),
                    tint = if (allocation.isSavedForPaycheck) finance.income else MaterialTheme.colorScheme.tertiary,
                    modifier = Modifier.size(18.dp)
                )
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = allocation.goal.name,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    textDecoration = if (allocation.isSavedForPaycheck) TextDecoration.LineThrough else TextDecoration.None,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                BadgeChip(
                    text = stringResource(if (allocation.isSavedForPaycheck) R.string.label_saved else R.string.label_goal),
                    containerColor = if (allocation.isSavedForPaycheck) {
                        finance.incomeContainer
                    } else {
                        MaterialTheme.colorScheme.tertiaryContainer
                    },
                    contentColor = if (allocation.isSavedForPaycheck) {
                        finance.income
                    } else {
                        MaterialTheme.colorScheme.onTertiaryContainer
                    }
                )
            }

            Spacer(modifier = Modifier.width(8.dp))

            AutoSizeSingleLineText(
                text = "-" + Formatters.formatCents(allocation.suggestedAmountCents),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Bold,
                color = if (allocation.isSavedForPaycheck) finance.income else MaterialTheme.colorScheme.tertiary,
                minFontSize = 11.sp
            )
        }

        Text(
            text = allocation.actionNoteUiText.asString(),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 32.dp, end = 4.dp, top = 2.dp)
        )
    }
}

@Composable
private fun MonthlyCalendarGrid(
    yearMonth: YearMonth,
    indicatorsByDate: Map<LocalDate, CalendarDayIndicators>,
    showSaveLegend: Boolean,
    selectedDate: LocalDate?,
    onDateClick: (LocalDate) -> Unit
) {
    val finance = LocalFinanceColors.current
    val today = remember { LocalDate.now() }

    val firstDay = yearMonth.atDay(1)
    val leadingBlanks = if (firstDay.dayOfWeek == DayOfWeek.SUNDAY) 0 else firstDay.dayOfWeek.value
    val daysInMonth = yearMonth.lengthOfMonth()
    val totalRows = ceil((leadingBlanks + daysInMonth) / 7.0).toInt()
    val dayHeaders = remember {
        listOf(
            DayOfWeek.SUNDAY,
            DayOfWeek.MONDAY,
            DayOfWeek.TUESDAY,
            DayOfWeek.WEDNESDAY,
            DayOfWeek.THURSDAY,
            DayOfWeek.FRIDAY,
            DayOfWeek.SATURDAY
        )
    }

    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            Row(modifier = Modifier.fillMaxWidth()) {
                dayHeaders.forEach { dow ->
                    Text(
                        text = Formatters.dayOfWeekName(dow.value, short = true),
                        modifier = Modifier.weight(1f),
                        textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
            Spacer(modifier = Modifier.height(4.dp))

            for (row in 0 until totalRows) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    for (col in 0 until 7) {
                        val dayNumber = (row * 7) + col - leadingBlanks + 1
                        if (dayNumber !in 1..daysInMonth) {
                            Box(modifier = Modifier.weight(1f).height(46.dp))
                        } else {
                            val date = yearMonth.atDay(dayNumber)
                            val indicators = indicatorsByDate[date]
                            val hasIncome = indicators?.hasIncome == true
                            val hasExpense = indicators?.hasExpense == true
                            val hasSave = indicators?.hasSave == true
                            val entryCount = indicators?.entryCount ?: 0
                            val isSelected = selectedDate == date
                            val isToday = today == date

                            val bgColor = when {
                                isSelected -> MaterialTheme.colorScheme.primaryContainer
                                isToday -> MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f)
                                else -> MaterialTheme.colorScheme.surfaceContainerLowest
                            }
                            val borderMod = if (isSelected) {
                                Modifier.border(1.5.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(10.dp))
                            } else if (isToday) {
                                Modifier.border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(10.dp))
                            } else {
                                Modifier
                            }

                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(46.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(bgColor)
                                    .then(borderMod)
                                    .clickable { onDateClick(date) }
                                    .padding(vertical = 4.dp, horizontal = 2.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = dayNumber.toString(),
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = if (isToday || isSelected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    softWrap = false
                                )
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    if (hasIncome) {
                                        Box(
                                            modifier = Modifier
                                                .size(5.dp)
                                                .clip(CircleShape)
                                                .background(finance.income)
                                        )
                                    }
                                    if (hasExpense) {
                                        Box(
                                            modifier = Modifier
                                                .size(5.dp)
                                                .clip(CircleShape)
                                                .background(finance.expense)
                                        )
                                    }
                                    if (hasSave) {
                                        Box(
                                            modifier = Modifier
                                                .size(5.dp)
                                                .clip(CircleShape)
                                                .background(finance.warning)
                                        )
                                    }
                                    if (entryCount > 2) {
                                        Text(
                                            text = entryCount.toString(),
                                            style = MaterialTheme.typography.labelSmall,
                                            fontSize = 9.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(2.dp))
            }

            if (showSaveLegend) {
                Spacer(modifier = Modifier.height(4.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CalendarLegendItem(color = finance.income, label = stringResource(R.string.cal_legend_income))
                    CalendarLegendItem(color = finance.expense, label = stringResource(R.string.cal_legend_bills))
                    CalendarLegendItem(color = finance.warning, label = stringResource(R.string.cal_legend_to_save))
                }
            }
        }
    }
}

@Composable
private fun CalendarLegendItem(
    color: Color,
    label: String
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(color)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            softWrap = false
        )
    }
}

@Composable
private fun OccurrenceRowCard(
    occurrence: ScheduledOccurrence,
    linkedDebt: DebtEntity?,
    linkedAccount: BankAccountEntity?,
    onToggleCompleted: () -> Unit,
    onDelayToNextPaycheck: (() -> Unit)? = null,
    onClick: () -> Unit
) {
    val finance = LocalFinanceColors.current
    val today = remember { LocalDate.now() }
    val isIncome = occurrence.item.kind.isIncome
    val isPastDue = occurrence.isPastDue(today)
    val accent = if (isIncome) finance.income else finance.expense
    val chipBg = if (isIncome) finance.incomeContainer else finance.expenseContainer

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (occurrence.isCompleted) {
                MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.65f)
            } else {
                MaterialTheme.colorScheme.surfaceContainerLow
            }
        ),
        border = BorderStroke(
            1.dp,
            if (isPastDue) finance.expense.copy(alpha = 0.6f) else MaterialTheme.colorScheme.outlineVariant
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onToggleCompleted) {
                Icon(
                    imageVector = if (occurrence.isCompleted) AppIcons.CheckCircle else AppIcons.RadioButtonUnchecked,
                    contentDescription = stringResource(if (occurrence.isCompleted) R.string.cd_mark_pending else R.string.cd_mark_completed),
                    tint = if (occurrence.isCompleted) finance.income else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = occurrence.item.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    textDecoration = if (occurrence.isCompleted) TextDecoration.LineThrough else TextDecoration.None,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(3.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = Formatters.formatMonthDay(occurrence.date),
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isPastDue) finance.expense else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        softWrap = false
                    )
                    BadgeChip(
                        text = occurrence.item.kind.localizedName(),
                        containerColor = chipBg,
                        contentColor = accent
                    )
                    if (isPastDue) {
                        BadgeChip(
                            text = stringResource(R.string.label_past_due),
                            containerColor = finance.expenseContainer,
                            contentColor = finance.expense
                        )
                    }
                    occurrence.installmentLabel?.let { label ->
                        BadgeChip(
                            text = stringResource(R.string.label_payment_fraction, label),
                            containerColor = MaterialTheme.colorScheme.secondaryContainer,
                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    }
                    if (occurrence.isDelayedToCheck) {
                        BadgeChip(
                            text = stringResource(if (occurrence.minPaycheckDate != null) R.string.label_delayed else R.string.label_moved),
                            containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                            contentColor = MaterialTheme.colorScheme.onTertiaryContainer
                        )
                    }
                }
                if (occurrence.note.isNotBlank()) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = occurrence.note,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (linkedDebt != null) {
                    Spacer(modifier = Modifier.height(3.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            AppIcons.Link,
                            contentDescription = null,
                            modifier = Modifier.size(12.dp),
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Spacer(modifier = Modifier.width(3.dp))
                        Text(
                            text = linkedDebt.name,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                if (linkedAccount != null) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            AppIcons.AccountBalanceWallet,
                            contentDescription = null,
                            modifier = Modifier.size(12.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.width(3.dp))
                        Text(
                            text = linkedAccount.name,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.width(6.dp))

            Column(horizontalAlignment = Alignment.End) {
                AutoSizeSingleLineText(
                    text = (if (isIncome) "+" else "-") + Formatters.formatCents(occurrence.amountCents),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = accent,
                    minFontSize = 11.sp
                )
                Text(
                    text = stringResource(
                        when {
                            occurrence.isCompleted && isIncome -> R.string.label_received
                            occurrence.isCompleted -> R.string.label_paid
                            isPastDue -> R.string.label_past_due
                            else -> R.string.label_scheduled
                        }
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isPastDue) finance.expense else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    softWrap = false
                )
            }

            if (onDelayToNextPaycheck != null && !occurrence.isCompleted) {
                IconButton(
                    onClick = onDelayToNextPaycheck,
                    modifier = Modifier.size(34.dp)
                ) {
                    Icon(
                        imageVector = AppIcons.SkipNext,
                        contentDescription = stringResource(R.string.cd_delay_to_next_paycheck),
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun SkippedOccurrenceCard(
    occurrence: ScheduledOccurrence,
    onRestore: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.7f)
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = occurrence.item.title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    textDecoration = TextDecoration.LineThrough,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = stringResource(
                        R.string.cal_skipped_row_meta,
                        Formatters.formatMonthDay(occurrence.date),
                        Formatters.formatCents(occurrence.amountCents)
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            TextButton(onClick = onRestore) {
                Icon(AppIcons.Restore, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text(stringResource(R.string.action_restore), maxLines = 1, softWrap = false)
            }
        }
    }
}

@Composable
private fun MonthlyCashflowInsightsCard(
    incomeCents: Long,
    receivedIncomeCents: Long,
    expenseCents: Long,
    paidExpenseCents: Long,
    netCashflowCents: Long
) {
    val finance = LocalFinanceColors.current
    val expenseRatio = if (incomeCents > 0L) {
        (expenseCents.toFloat() / incomeCents.toFloat()).coerceIn(0f, 1f)
    } else if (expenseCents > 0L) {
        1f
    } else {
        0f
    }
    val savingsRatePct = if (incomeCents > 0L) {
        ((incomeCents - expenseCents).toDouble() / incomeCents.toDouble() * 100.0).toInt()
    } else {
        null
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
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.insights_cashflow_split),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                if (savingsRatePct != null) {
                    BadgeChip(
                        text = if (savingsRatePct >= 0) {
                            stringResource(R.string.insights_percent_left_over, savingsRatePct)
                        } else {
                            stringResource(R.string.insights_percent_over_income, -savingsRatePct)
                        },
                        containerColor = if (savingsRatePct >= 0) finance.incomeContainer else finance.expenseContainer,
                        contentColor = if (savingsRatePct >= 0) finance.income else finance.expense
                    )
                }
            }

            LinearProgressIndicator(
                progress = { expenseRatio },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(10.dp)
                    .clip(RoundedCornerShape(5.dp)),
                color = if (expenseCents > incomeCents) finance.expense else MaterialTheme.colorScheme.primary,
                trackColor = finance.incomeContainer
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.insights_paid_so_far),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    AutoSizeSingleLineText(
                        text = "${Formatters.formatCents(paidExpenseCents)} / ${Formatters.formatCents(expenseCents)}",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = finance.expense,
                        minFontSize = 10.sp
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Column(
                    modifier = Modifier.weight(1f),
                    horizontalAlignment = Alignment.End
                ) {
                    Text(
                        text = stringResource(R.string.insights_received_income),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    AutoSizeSingleLineText(
                        text = "${Formatters.formatCents(receivedIncomeCents)} / ${Formatters.formatCents(incomeCents)}",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = finance.income,
                        minFontSize = 10.sp
                    )
                }
            }

            if (netCashflowCents < 0L) {
                Text(
                    text = stringResource(R.string.insights_bills_exceed_income, Formatters.formatCents(-netCashflowCents)),
                    style = MaterialTheme.typography.labelSmall,
                    color = finance.expense
                )
            }
        }
    }
}

@Composable
private fun SpendingByCategoryCard(
    occurrences: List<ScheduledOccurrence>
) {
    val context = LocalContext.current
    val finance = LocalFinanceColors.current
    val expenses = remember(occurrences) { occurrences.filter { it.item.kind.isExpense } }
    val totalExpenseCents = remember(expenses) { expenses.sumOf { it.amountCents }.coerceAtLeast(1L) }

    val breakdown = remember(expenses, context) {
        expenses
            .groupBy { it.item.category.trim().ifBlank { it.item.kind.localizedName(context) } }
            .map { (category, list) ->
                val total = list.sumOf { it.amountCents }
                val paid = list.filter { it.isCompleted }.sumOf { it.amountCents }
                Triple(category, total, paid)
            }
            .sortedByDescending { it.second }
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
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = stringResource(R.string.insights_spending_by_category),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold
            )

            if (breakdown.isEmpty()) {
                Text(
                    text = stringResource(R.string.insights_no_expenses),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                breakdown.forEach { (category, totalCents, paidCents) ->
                    val share = (totalCents.toFloat() / totalExpenseCents.toFloat()).coerceIn(0f, 1f)
                    val pct = (share * 100f).toInt()
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = stringResource(R.string.insights_category_share, category, pct),
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            AutoSizeSingleLineText(
                                text = Formatters.formatCents(totalCents),
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Bold,
                                color = finance.expense,
                                minFontSize = 10.sp
                            )
                        }
                        LinearProgressIndicator(
                            progress = { share },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(3.dp)),
                            color = MaterialTheme.colorScheme.primary,
                            trackColor = MaterialTheme.colorScheme.surfaceVariant
                        )
                        if (paidCents > 0L) {
                            Text(
                                text = stringResource(
                                    R.string.insights_paid_of,
                                    Formatters.formatCents(paidCents),
                                    Formatters.formatCents(totalCents)
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                color = finance.income
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun UpcomingItemsInsightsCard(
    selectedMonth: YearMonth,
    occurrences: List<ScheduledOccurrence>,
    onToggleCompleted: (ScheduledOccurrence) -> Unit,
    onClickOccurrence: (ScheduledOccurrence) -> Unit
) {
    val finance = LocalFinanceColors.current
    val today = remember { LocalDate.now() }
    val isCurrentMonth = selectedMonth == YearMonth.from(today)

    val upcoming = remember(occurrences, isCurrentMonth, today) {
        val pending = occurrences.filter { !it.isCompleted }
        if (isCurrentMonth) {
            val end = today.plusDays(7)
            pending.filter { !it.date.isBefore(today) && !it.date.isAfter(end) }
        } else {
            pending.take(6)
        }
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
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = AppIcons.Schedule,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = if (isCurrentMonth) {
                        stringResource(R.string.insights_upcoming_7_days)
                    } else {
                        stringResource(R.string.insights_pending_in_month, Formatters.formatYearMonth(selectedMonth))
                    },
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
            }

            if (upcoming.isEmpty()) {
                Text(
                    text = stringResource(if (isCurrentMonth) R.string.insights_all_caught_up else R.string.insights_all_completed),
                    style = MaterialTheme.typography.bodySmall,
                    color = finance.income
                )
            } else {
                upcoming.forEachIndexed { idx, occ ->
                    if (idx > 0) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onClickOccurrence(occ) }
                            .padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = { onToggleCompleted(occ) },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(
                                imageVector = AppIcons.RadioButtonUnchecked,
                                contentDescription = stringResource(R.string.cd_mark_completed),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = occ.item.title,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${Formatters.formatMonthDay(occ.date)} • ${occ.item.kind.localizedName()}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        AutoSizeSingleLineText(
                            text = (if (occ.item.kind.isIncome) "+" else "-") + Formatters.formatCents(occ.amountCents),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Bold,
                            color = if (occ.item.kind.isIncome) finance.income else finance.expense,
                            minFontSize = 11.sp
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun OccurrenceDetailDialog(
    occurrence: ScheduledOccurrence,
    linkedDebt: DebtEntity?,
    standardAprBalanceCents: Long,
    linkedAccount: BankAccountEntity?,
    upcomingPaychecks: List<ScheduledOccurrence> = emptyList(),
    onDismiss: () -> Unit,
    onSave: (Boolean, Long, LocalDate?, String?) -> Unit,
    onDelayToNextPaycheck: () -> Unit = {},
    onDelayToPaycheck: (ScheduledOccurrence) -> Unit = {},
    onResetSchedule: () -> Unit = {},
    onSkip: () -> Unit = {},
    onEditRecurringRule: () -> Unit = {}
) {
    val context = LocalContext.current
    var amountText by remember(occurrence) {
        mutableStateOf(Formatters.centsToInputString(occurrence.amountCents))
    }
    var isCompleted by remember(occurrence) { mutableStateOf(occurrence.isCompleted) }
    var effectiveDate by remember(occurrence) { mutableStateOf(occurrence.date) }
    var noteText by remember(occurrence) { mutableStateOf(occurrence.note) }
    var showPaycheckPicker by remember(occurrence) { mutableStateOf(false) }
    val parsedCents = Formatters.parseDollarsToCents(amountText)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text(
                    text = occurrence.item.title,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                val dateHeader = if (effectiveDate != occurrence.scheduledDate) {
                    stringResource(
                        R.string.occ_moved_from,
                        Formatters.formatDate(effectiveDate),
                        Formatters.formatMonthDay(occurrence.scheduledDate)
                    )
                } else {
                    Formatters.formatDate(effectiveDate)
                }
                Text(
                    text = "$dateHeader • ${occurrence.item.kind.localizedName()}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedTextField(
                    value = amountText,
                    onValueChange = { amountText = it },
                    label = { Text(stringResource(R.string.occ_amount_this_date)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    isError = parsedCents == null || parsedCents < 0L,
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(
                        onClick = {
                            DatePickerDialog(
                                context,
                                { _, y, m, d -> effectiveDate = LocalDate.of(y, m + 1, d) },
                                effectiveDate.year,
                                effectiveDate.monthValue - 1,
                                effectiveDate.dayOfMonth
                            ).show()
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(AppIcons.CalendarToday, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.label_date_value, Formatters.formatDate(effectiveDate)),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (effectiveDate != occurrence.scheduledDate) {
                        TextButton(onClick = { effectiveDate = occurrence.scheduledDate }) {
                            Text(stringResource(R.string.action_reset), maxLines = 1, softWrap = false)
                        }
                    }
                }

                if (occurrence.item.kind.isExpense && !occurrence.isCompleted) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = stringResource(R.string.occ_delay_section_title),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        occurrence.minPaycheckDate?.let { minCheck ->
                            Text(
                                text = stringResource(R.string.occ_assigned_paycheck_note, Formatters.formatDate(minCheck)),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            OutlinedButton(
                                onClick = onDelayToNextPaycheck,
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                Icon(AppIcons.SkipNext, contentDescription = null, modifier = Modifier.size(15.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(stringResource(R.string.occ_action_next_check), style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false)
                            }
                            if (upcomingPaychecks.isNotEmpty()) {
                                OutlinedButton(
                                    onClick = { showPaycheckPicker = !showPaycheckPicker },
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                                ) {
                                    Icon(AppIcons.Payments, contentDescription = null, modifier = Modifier.size(15.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = stringResource(if (showPaycheckPicker) R.string.occ_action_hide_checks else R.string.occ_action_pick_check),
                                        style = MaterialTheme.typography.labelMedium,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            }
                            if (occurrence.isDelayedToCheck) {
                                OutlinedButton(
                                    onClick = onResetSchedule,
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                                ) {
                                    Icon(AppIcons.Restore, contentDescription = null, modifier = Modifier.size(15.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(stringResource(R.string.occ_action_reset_schedule), style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false)
                                }
                            }
                        }
                        if (showPaycheckPicker && upcomingPaychecks.isNotEmpty()) {
                            FlowRow(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                upcomingPaychecks.forEach { check ->
                                    val isCurrentFloor = occurrence.minPaycheckDate == check.date
                                    FilterChip(
                                        selected = isCurrentFloor,
                                        onClick = { onDelayToPaycheck(check) },
                                        label = {
                                            Text(
                                                text = "${Formatters.formatMonthDay(check.date)} • ${check.item.title}",
                                                style = MaterialTheme.typography.labelSmall,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    )
                                }
                            }
                        }
                    }
                }

                OutlinedTextField(
                    value = noteText,
                    onValueChange = { noteText = it },
                    label = { Text(stringResource(R.string.occ_note_label), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    placeholder = { Text(stringResource(R.string.occ_note_placeholder), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(if (occurrence.item.kind.isIncome) R.string.occ_mark_as_received else R.string.occ_mark_as_paid),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Switch(checked = isCompleted, onCheckedChange = { isCompleted = it })
                }

                if (linkedAccount != null) {
                    Text(
                        text = stringResource(
                            if (occurrence.item.kind.isIncome) R.string.occ_linked_account_adds else R.string.occ_linked_account_deducts,
                            linkedAccount.name,
                            Formatters.formatCents(linkedAccount.balanceCents)
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                if (linkedDebt != null && occurrence.item.kind.isExpense) {
                    Text(
                        text = stringResource(
                            R.string.occ_linked_debt_info,
                            linkedDebt.name,
                            Formatters.formatCents(linkedDebt.currentBalanceCents)
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                    if (linkedDebt.aprBasisPoints > 0 && parsedCents != null && parsedCents > 0L) {
                        if (standardAprBalanceCents > 0L) {
                            val estimate = DebtInterestEngine.estimatePaymentImpact(
                                balanceCents = standardAprBalanceCents,
                                aprBasisPoints = linkedDebt.aprBasisPoints,
                                proposedMonthlyPaymentCents = parsedCents,
                                baselinePaymentCents = occurrence.item.amountCents.takeIf { it != parsedCents },
                                debtType = linkedDebt.debtType
                            )
                            AprInterestEstimateCard(estimate = estimate, debtName = linkedDebt.name)
                        } else if (linkedDebt.currentBalanceCents > 0L) {
                            Text(
                                text = stringResource(R.string.occ_fully_covered_promo),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.tertiary
                            )
                        }
                    }
                }

                HorizontalDivider()

                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    OutlinedButton(
                        onClick = onSkip,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Icon(AppIcons.EventBusy, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(stringResource(R.string.occ_skip_cycle), style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false)
                    }
                    OutlinedButton(
                        onClick = onEditRecurringRule,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Icon(AppIcons.Edit, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(stringResource(R.string.occ_edit_rule), style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false)
                    }
                }
            }
        },
        confirmButton = {
            Button(
                enabled = parsedCents != null && parsedCents >= 0L,
                onClick = {
                    onSave(isCompleted, parsedCents ?: occurrence.amountCents, effectiveDate, noteText.trim())
                }
            ) {
                Text(stringResource(R.string.action_save), maxLines = 1, softWrap = false)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel), maxLines = 1, softWrap = false)
            }
        }
    )
}
