package com.danielsapps.budget1337.ui.screens

import android.app.DatePickerDialog
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExposedDropdownMenu
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.danielsapps.budget1337.data.local.BankAccountEntity
import com.danielsapps.budget1337.data.local.BudgetItemEntity
import com.danielsapps.budget1337.data.local.DebtEntity
import com.danielsapps.budget1337.data.local.DebtPromoEntity
import com.danielsapps.budget1337.data.model.ItemKind
import com.danielsapps.budget1337.data.model.MonthlyScheduleMode
import com.danielsapps.budget1337.data.model.OneTimePaybackFrequency
import com.danielsapps.budget1337.data.model.PaycheckSplitOption
import com.danielsapps.budget1337.data.model.RecurrenceFrequency
import com.danielsapps.budget1337.data.model.WeekdayOrdinal
import com.danielsapps.budget1337.domain.DebtBalanceBreakdown
import com.danielsapps.budget1337.domain.DebtInterestEngine
import com.danielsapps.budget1337.domain.Formatters
import com.danielsapps.budget1337.domain.RecurrenceCalculator
import com.danielsapps.budget1337.export.ImportBudgetItemDraft
import com.danielsapps.budget1337.ui.components.AprInterestEstimateCard
import com.danielsapps.budget1337.ui.components.AutoSizeSingleLineText
import com.danielsapps.budget1337.ui.components.BadgeChip
import com.danielsapps.budget1337.ui.theme.AppIcons
import com.danielsapps.budget1337.ui.theme.LocalFinanceColors
import java.time.DayOfWeek
import java.time.LocalDate

@Composable
internal fun BudgetItemCard(
    item: BudgetItemEntity,
    linkedDebt: DebtEntity?,
    linkedPromo: DebtPromoEntity? = null,
    linkedAccount: BankAccountEntity?,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onToggleActive: (() -> Unit)? = null,
    onOpenDebtDetail: ((DebtEntity) -> Unit)? = null
) {
    val finance = LocalFinanceColors.current
    val accent = if (item.kind.isIncome) finance.income else finance.expense
    val chipBg = if (item.kind.isIncome) finance.incomeContainer else finance.expenseContainer
    val isZeroBalanceLinkedDebt = item.kind.isExpense && (
        (linkedDebt != null && linkedDebt.currentBalanceCents <= 0L) ||
            (linkedPromo != null && linkedPromo.currentBalanceCents <= 0L)
        )
    val isEffectivelyActive = item.isActive && !isZeroBalanceLinkedDebt

    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isEffectivelyActive) {
                MaterialTheme.colorScheme.surfaceContainerLow
            } else {
                MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.7f)
            }
        ),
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
                        text = item.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = if (isEffectivelyActive) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = if (isZeroBalanceLinkedDebt) {
                            "No payment due ($0.00 balance)"
                        } else {
                            Formatters.describeSchedule(item)
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Column(horizontalAlignment = Alignment.End) {
                    AutoSizeSingleLineText(
                        text = (if (item.kind.isIncome) "+" else "-") + Formatters.formatCents(item.amountCents),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = if (isEffectivelyActive) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                        minFontSize = 13.sp
                    )
                    Row {
                        if (onToggleActive != null) {
                            IconButton(onClick = onToggleActive, modifier = Modifier.size(32.dp)) {
                                Icon(
                                    imageVector = if (item.isActive) AppIcons.Pause else AppIcons.PlayArrow,
                                    contentDescription = if (item.isActive) "Pause" else "Resume",
                                    modifier = Modifier.size(17.dp)
                                )
                            }
                        }
                        IconButton(onClick = onEdit, modifier = Modifier.size(32.dp)) {
                            Icon(AppIcons.Edit, contentDescription = "Edit", modifier = Modifier.size(17.dp))
                        }
                        IconButton(onClick = onDelete, modifier = Modifier.size(32.dp)) {
                            Icon(AppIcons.Delete, contentDescription = "Delete", modifier = Modifier.size(17.dp))
                        }
                    }
                }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (isZeroBalanceLinkedDebt) {
                    BadgeChip(
                        text = "No Payment Due",
                        containerColor = finance.incomeContainer,
                        contentColor = finance.income
                    )
                } else if (!item.isActive) {
                    BadgeChip(
                        text = "Paused",
                        containerColor = MaterialTheme.colorScheme.surfaceVariant,
                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                BadgeChip(item.kind.displayName, chipBg, accent)
                BadgeChip(
                    item.frequency.displayName,
                    MaterialTheme.colorScheme.secondaryContainer,
                    MaterialTheme.colorScheme.onSecondaryContainer
                )
                if (item.category.isNotBlank()) {
                    BadgeChip(
                        item.category,
                        MaterialTheme.colorScheme.surfaceContainerHigh,
                        MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (RecurrenceCalculator.isOneTimePaybackSplit(item)) {
                    BadgeChip(
                        text = "${item.paybackSplitCount}× ${item.paybackSplitFrequency.displayName}",
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
                if (item.kind.isExpense && item.paycheckSplitCount > 0) {
                    val splitLabel = if (item.paycheckSplitCount == 1) {
                        "Pay in Full"
                    } else {
                        "Split 1/${item.paycheckSplitCount}"
                    }
                    BadgeChip(
                        text = splitLabel,
                        containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                        contentColor = MaterialTheme.colorScheme.onTertiaryContainer
                    )
                }
            }

            if (linkedDebt != null) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(
                            if (onOpenDebtDetail != null) {
                                Modifier.clickable { onOpenDebtDetail(linkedDebt) }
                            } else {
                                Modifier
                            }
                        )
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                AppIcons.Link,
                                contentDescription = null,
                                modifier = Modifier.size(14.dp),
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = buildString {
                                    append(linkedDebt.name)
                                    if (linkedPromo != null) {
                                        append(" • 0%: ${linkedPromo.name}")
                                    }
                                    append(" • ${Formatters.formatCents(linkedDebt.currentBalanceCents)} left")
                                    if (item.autoApplyToDebtOnDue) append(" • Auto")
                                },
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (onOpenDebtDetail != null) {
                            Icon(
                                AppIcons.KeyboardArrowRight,
                                contentDescription = "Open payoff plan",
                                modifier = Modifier.size(16.dp),
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }

            if (linkedAccount != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        AppIcons.AccountBalanceWallet,
                        contentDescription = null,
                        modifier = Modifier.size(14.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.width(5.dp))
                    Text(
                        text = "${linkedAccount.name} (${linkedAccount.type.displayName})",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

private val BUDGET_CATEGORY_PRESETS = listOf(
    "Housing",
    "Utilities",
    "Groceries",
    "Subscriptions",
    "Insurance",
    "Auto",
    "Dining",
    "Healthcare",
    "Debt",
    "Payroll",
    "Side Income"
)

@Composable
fun AddEditBudgetItemDialog(
    initialItem: BudgetItemEntity?,
    initialDate: LocalDate?,
    preLinkedDebtId: Long?,
    debts: List<DebtEntity>,
    accounts: List<BankAccountEntity> = emptyList(),
    debtPromos: List<DebtPromoEntity> = emptyList(),
    debtBreakdowns: Map<Long, DebtBalanceBreakdown> = emptyMap(),
    prefillDraft: ImportBudgetItemDraft? = null,
    onCreateDebt: ((DebtEntity, (Long) -> Unit) -> Unit)? = null,
    onCreateAccount: ((BankAccountEntity, (Long) -> Unit) -> Unit)? = null,
    onDismiss: () -> Unit,
    onSave: (BudgetItemEntity) -> Unit,
    onSaveWithMatch: ((BudgetItemEntity, String?, Long?) -> Unit)? = null
) {
    val context = LocalContext.current
    val today = remember { LocalDate.now() }
    val preLinkedDebt = remember(preLinkedDebtId, debts) { debts.find { it.id == preLinkedDebtId } }
    val initialStartDate = remember(initialItem, initialDate, preLinkedDebt, prefillDraft) {
        when {
            initialItem != null -> {
                if (initialItem.frequency == RecurrenceFrequency.YEARLY &&
                    initialItem.scheduleMode == MonthlyScheduleMode.DAY_OF_MONTH
                ) {
                    RecurrenceCalculator.firstScheduledDate(initialItem)
                        ?: LocalDate.ofEpochDay(initialItem.startDateEpochDay)
                } else {
                    LocalDate.ofEpochDay(initialItem.startDateEpochDay)
                }
            }
            initialDate != null -> initialDate
            prefillDraft != null -> LocalDate.ofEpochDay(prefillDraft.startDateEpochDay)
            preLinkedDebt != null -> RecurrenceCalculator.nextDueDateForDayOfMonth(preLinkedDebt.dueDayOfMonth, today)
            else -> today
        }
    }

    var title by remember(initialItem, preLinkedDebt, prefillDraft) {
        mutableStateOf(
            initialItem?.title ?: prefillDraft?.title ?: preLinkedDebt?.let { "${it.name} Payment" } ?: ""
        )
    }
    var amountText by remember(initialItem, preLinkedDebt, prefillDraft) {
        mutableStateOf(
            when {
                initialItem != null -> Formatters.centsToInputString(initialItem.amountCents)
                prefillDraft != null && prefillDraft.amountCents > 0L -> Formatters.centsToInputString(prefillDraft.amountCents)
                (preLinkedDebt != null) && (preLinkedDebt.minimumPaymentCents > 0L) ->
                    Formatters.centsToInputString(preLinkedDebt.minimumPaymentCents)
                else -> ""
            }
        )
    }
    var kind by remember(initialItem, preLinkedDebt, prefillDraft) {
        mutableStateOf(
            initialItem?.kind ?: prefillDraft?.kind ?: if (preLinkedDebt != null) ItemKind.DEBT_PAYMENT else ItemKind.BILL
        )
    }
    var category by remember(initialItem, prefillDraft) {
        mutableStateOf(initialItem?.category ?: prefillDraft?.category ?: "")
    }
    var notes by remember(initialItem, prefillDraft) {
        mutableStateOf(initialItem?.notes ?: prefillDraft?.notes ?: "")
    }
    var frequency by remember(initialItem, prefillDraft) {
        mutableStateOf(initialItem?.frequency ?: prefillDraft?.frequency ?: RecurrenceFrequency.MONTHLY)
    }
    var intervalText by remember(initialItem, prefillDraft) {
        mutableStateOf((initialItem?.interval ?: prefillDraft?.interval ?: 1).toString())
    }
    var scheduleMode by remember(initialItem, prefillDraft) {
        mutableStateOf(initialItem?.scheduleMode ?: prefillDraft?.scheduleMode ?: MonthlyScheduleMode.DAY_OF_MONTH)
    }
    var dayOfMonthText by remember(initialItem, preLinkedDebt, prefillDraft, initialStartDate) {
        mutableStateOf(
            (initialItem?.dayOfMonth ?: prefillDraft?.dayOfMonth ?: preLinkedDebt?.dueDayOfMonth ?: initialStartDate.dayOfMonth).toString()
        )
    }
    var dayOfWeek by remember(initialItem, prefillDraft, initialStartDate) {
        mutableIntStateOf(initialItem?.dayOfWeek ?: prefillDraft?.dayOfWeek ?: initialStartDate.dayOfWeek.value)
    }
    var selectedOrdinals by remember(initialItem, prefillDraft, initialStartDate) {
        mutableStateOf(
            when {
                initialItem != null -> WeekdayOrdinal.parseOrdinals(initialItem.weekOrdinalsCsv).toSet()
                prefillDraft != null -> WeekdayOrdinal.parseOrdinals(prefillDraft.weekOrdinalsCsv).toSet()
                else -> setOf(WeekdayOrdinal.fromDate(initialStartDate))
            }
        )
    }
    var monthOfYear by remember(initialItem, prefillDraft, initialStartDate) {
        mutableIntStateOf(initialItem?.monthOfYear ?: prefillDraft?.monthOfYear ?: initialStartDate.monthValue)
    }
    var startDate by remember(initialItem, initialDate, preLinkedDebt, prefillDraft) {
        mutableStateOf(initialStartDate)
    }
    var paybackSplitFrequency by remember(initialItem, prefillDraft) {
        mutableStateOf(initialItem?.paybackSplitFrequency ?: prefillDraft?.paybackSplitFrequency ?: OneTimePaybackFrequency.NONE)
    }
    var paybackSplitCountText by remember(initialItem, prefillDraft) {
        mutableStateOf((initialItem?.paybackSplitCount ?: prefillDraft?.paybackSplitCount ?: 2).coerceAtLeast(2).toString())
    }
    var paybackStartDate by remember(initialItem, initialDate, prefillDraft) {
        mutableStateOf(
            initialItem?.paybackStartDateEpochDay?.let(LocalDate::ofEpochDay)
                ?: prefillDraft?.paybackStartDateEpochDay?.let(LocalDate::ofEpochDay)
                ?: initialStartDate
        )
    }
    var paybackStartDateCustomized by remember(initialItem, prefillDraft) {
        mutableStateOf(initialItem?.paybackStartDateEpochDay != null || prefillDraft?.paybackStartDateEpochDay != null)
    }
    var anchorDate by remember(initialItem, initialDate, preLinkedDebt, prefillDraft) {
        mutableStateOf(
            when {
                initialItem != null -> initialStartDate
                initialDate != null -> initialDate
                prefillDraft != null -> initialStartDate
                else -> today
            }
        )
    }
    var hasExplicitAnchor by remember(initialItem, initialDate, preLinkedDebt, prefillDraft) {
        mutableStateOf(initialItem != null || initialDate != null || prefillDraft != null)
    }
    var linkedDebtId by remember(initialItem, preLinkedDebtId) {
        mutableStateOf(initialItem?.linkedDebtId ?: preLinkedDebtId)
    }
    var linkedPromoId by remember(initialItem, preLinkedDebtId) {
        mutableStateOf(initialItem?.linkedPromoId)
    }
    var autoApplyToDebt by remember(initialItem, preLinkedDebtId) {
        mutableStateOf(initialItem?.autoApplyToDebtOnDue ?: (preLinkedDebtId != null))
    }
    var debtDropdownExpanded by remember { mutableStateOf(value = false) }
    var promoDropdownExpanded by remember { mutableStateOf(value = false) }

    var paycheckSplitCount by remember(initialItem) {
        mutableIntStateOf(initialItem?.paycheckSplitCount ?: 0)
    }
    var linkedAccountId by remember(initialItem) {
        mutableStateOf(initialItem?.linkedAccountId)
    }
    var accountDropdownExpanded by remember { mutableStateOf(value = false) }

    var showInlineCreateDebt by remember { mutableStateOf(false) }
    var showInlineCreateAccount by remember { mutableStateOf(false) }

    val parsedAmountCents = Formatters.parseDollarsToCents(amountText)
    val parsedInterval = intervalText.toIntOrNull()?.coerceIn(1, 52) ?: 1
    val parsedDayOfMonth = dayOfMonthText.toIntOrNull()?.coerceIn(1, 31) ?: startDate.dayOfMonth
    val parsedPaybackCount = paybackSplitCountText.toIntOrNull()?.coerceIn(2, 60) ?: 2
    val isPaybackSplitActive = frequency == RecurrenceFrequency.ONE_TIME &&
        kind.isExpense &&
        paybackSplitFrequency != OneTimePaybackFrequency.NONE
    val effectiveDayOfMonth = if (frequency == RecurrenceFrequency.YEARLY && scheduleMode == MonthlyScheduleMode.DAY_OF_MONTH) {
        startDate.dayOfMonth
    } else {
        parsedDayOfMonth
    }
    val effectiveMonthOfYear = if (frequency == RecurrenceFrequency.YEARLY && scheduleMode == MonthlyScheduleMode.DAY_OF_MONTH) {
        startDate.monthValue
    } else {
        monthOfYear
    }

    fun applyPickedStartDate(picked: LocalDate) {
        anchorDate = picked
        hasExplicitAnchor = true
        startDate = picked
        if (!paybackStartDateCustomized) {
            paybackStartDate = picked
        }
        monthOfYear = picked.monthValue
        dayOfMonthText = picked.dayOfMonth.toString()
        dayOfWeek = picked.dayOfWeek.value
        if (selectedOrdinals.size <= 1) {
            selectedOrdinals = setOf(WeekdayOrdinal.fromDate(picked))
        }
    }

    fun syncStartDateFromRecurrence(
        targetFrequency: RecurrenceFrequency = frequency,
        targetMode: MonthlyScheduleMode = scheduleMode,
        targetDayOfMonth: Int = dayOfMonthText.toIntOrNull()?.coerceIn(1, 31) ?: startDate.dayOfMonth,
        targetDayOfWeek: Int = dayOfWeek,
        targetOrdinals: Set<WeekdayOrdinal> = selectedOrdinals,
        targetMonthOfYear: Int = monthOfYear
    ) {
        val resolved = when (targetFrequency) {
            RecurrenceFrequency.ONE_TIME -> startDate
            RecurrenceFrequency.WEEKLY ->
                RecurrenceCalculator.nextDueDateForWeekly(targetDayOfWeek, anchorDate)
            RecurrenceFrequency.MONTHLY -> when (targetMode) {
                MonthlyScheduleMode.DAY_OF_MONTH ->
                    RecurrenceCalculator.nextDueDateForDayOfMonth(
                        dueDay = targetDayOfMonth,
                        anchorDate = anchorDate,
                        keepAnchorMonth = hasExplicitAnchor
                    )
                MonthlyScheduleMode.NTH_WEEKDAY ->
                    RecurrenceCalculator.nextDueDateForNthWeekday(
                        ordinals = targetOrdinals,
                        dayOfWeek = targetDayOfWeek,
                        anchorDate = anchorDate,
                        keepAnchorMonth = hasExplicitAnchor
                    )
            }
            RecurrenceFrequency.YEARLY -> when (targetMode) {
                MonthlyScheduleMode.DAY_OF_MONTH -> startDate
                MonthlyScheduleMode.NTH_WEEKDAY ->
                    RecurrenceCalculator.nextDueDateForYearlyNthWeekday(
                        monthOfYear = targetMonthOfYear,
                        ordinals = targetOrdinals,
                        dayOfWeek = targetDayOfWeek,
                        anchorDate = anchorDate,
                        keepAnchorYear = hasExplicitAnchor
                    )
            }
        }
        startDate = resolved
        if (targetFrequency == RecurrenceFrequency.WEEKLY) {
            monthOfYear = resolved.monthValue
        }
    }

    fun syncRecurrenceToDebtDueDay(debt: DebtEntity) {
        if (initialItem != null || hasExplicitAnchor) return
        val dueDay = debt.dueDayOfMonth.coerceIn(1, 31)
        val nextDue = RecurrenceCalculator.nextDueDateForDayOfMonth(dueDay, anchorDate, keepAnchorMonth = false)
        dayOfMonthText = dueDay.toString()
        startDate = nextDue
        monthOfYear = nextDue.monthValue
        dayOfWeek = nextDue.dayOfWeek.value
        if (selectedOrdinals.size <= 1) {
            selectedOrdinals = setOf(WeekdayOrdinal.fromDate(nextDue))
        }
    }

    val schedulePreviewItem = remember(
        parsedAmountCents,
        kind,
        frequency,
        parsedInterval,
        scheduleMode,
        effectiveDayOfMonth,
        dayOfWeek,
        selectedOrdinals,
        effectiveMonthOfYear,
        startDate,
        isPaybackSplitActive,
        paybackSplitFrequency,
        parsedPaybackCount,
        paybackStartDate
    ) {
        BudgetItemEntity(
            title = "",
            amountCents = parsedAmountCents ?: 0L,
            kind = kind,
            frequency = frequency,
            interval = parsedInterval,
            scheduleMode = scheduleMode,
            dayOfMonth = effectiveDayOfMonth,
            dayOfWeek = dayOfWeek,
            weekOrdinalsCsv = WeekdayOrdinal.toCsv(selectedOrdinals),
            monthOfYear = effectiveMonthOfYear,
            startDateEpochDay = startDate.toEpochDay(),
            paybackSplitFrequency = if (isPaybackSplitActive) paybackSplitFrequency else OneTimePaybackFrequency.NONE,
            paybackSplitCount = if (isPaybackSplitActive) parsedPaybackCount else 1,
            paybackStartDateEpochDay = if (isPaybackSplitActive) paybackStartDate.toEpochDay() else null
        )
    }
    val schedulePreviewSummary = remember(schedulePreviewItem) {
        val description = Formatters.describeSchedule(schedulePreviewItem)
        if (schedulePreviewItem.frequency == RecurrenceFrequency.ONE_TIME) {
            if (RecurrenceCalculator.isOneTimePaybackSplit(schedulePreviewItem)) {
                val slots = RecurrenceCalculator.generateOneTimePaybackSchedule(schedulePreviewItem)
                val lastDate = slots.lastOrNull()?.date
                if (lastDate != null) "$description • Ends ${Formatters.formatDate(lastDate)}" else description
            } else {
                description
            }
        } else {
            val firstDue = RecurrenceCalculator.firstScheduledDate(schedulePreviewItem)
            if (firstDue != null) "$description • First due: ${Formatters.formatDate(firstDue)}" else description
        }
    }
    val linkedDebt = remember(linkedDebtId, debts) { debts.find { it.id == linkedDebtId } }
    val debtActivePromos = remember(linkedDebtId, debtPromos) {
        debtPromos.filter { it.debtId == linkedDebtId && it.currentBalanceCents > 0L }
    }
    val linkedPromo = remember(linkedPromoId, debtActivePromos) {
        debtActivePromos.find { it.id == linkedPromoId }
    }
    val sortedAccounts = remember(accounts) {
        accounts.sortedWith(
            compareByDescending<BankAccountEntity> { it.isDefaultForBills }
                .thenByDescending { it.type.isSpendableCash }
                .thenByDescending { it.type.isSavingsLike }
                .thenBy { it.name.lowercase() }
        )
    }
    val linkedAccount = remember(linkedAccountId, accounts) { accounts.find { it.id == linkedAccountId } }

    val isValid = title.isNotBlank() && parsedAmountCents != null && parsedAmountCents > 0L

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = when {
                    initialItem != null -> "Edit Bill or Income"
                    prefillDraft != null -> "Add Recurring from Item"
                    else -> "New Bill or Income"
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
                Text("Type", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    ItemKind.entries.forEach { option ->
                        FilterChip(
                            selected = kind == option,
                            onClick = {
                                kind = option
                                if (option.isIncome) {
                                    linkedDebtId = null
                                    linkedPromoId = null
                                    autoApplyToDebt = false
                                }
                            },
                            label = { Text(option.displayName, maxLines = 1, softWrap = false) }
                        )
                    }
                }

                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Name *", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    placeholder = { Text("Rent, Paycheck, Visa Card", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = amountText,
                        onValueChange = { amountText = it },
                        label = { Text("Amount ($) *", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = category,
                        onValueChange = { category = it },
                        label = { Text("Category", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        placeholder = { Text("Utilities", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    BUDGET_CATEGORY_PRESETS.forEach { preset ->
                        FilterChip(
                            selected = category.equals(preset, ignoreCase = true),
                            onClick = { category = if (category.equals(preset, ignoreCase = true)) "" else preset },
                            label = { Text(preset, maxLines = 1, softWrap = false) }
                        )
                    }
                }

                HorizontalDivider()

                Text("How Often", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    RecurrenceFrequency.entries.forEach { freq ->
                        FilterChip(
                            selected = frequency == freq,
                            onClick = {
                                frequency = freq
                                when (freq) {
                                    RecurrenceFrequency.ONE_TIME -> Unit
                                    RecurrenceFrequency.WEEKLY -> {
                                        dayOfWeek = startDate.dayOfWeek.value
                                    }
                                    RecurrenceFrequency.MONTHLY -> {
                                        if (scheduleMode == MonthlyScheduleMode.DAY_OF_MONTH && dayOfMonthText.toIntOrNull() == null) {
                                            dayOfMonthText = startDate.dayOfMonth.toString()
                                        }
                                        syncStartDateFromRecurrence(targetFrequency = freq)
                                    }
                                    RecurrenceFrequency.YEARLY -> {
                                        monthOfYear = startDate.monthValue
                                        if (scheduleMode == MonthlyScheduleMode.DAY_OF_MONTH) {
                                            dayOfMonthText = startDate.dayOfMonth.toString()
                                        } else {
                                            syncStartDateFromRecurrence(targetFrequency = freq)
                                        }
                                    }
                                }
                            },
                            label = { Text(freq.displayName, maxLines = 1, softWrap = false) }
                        )
                    }
                }

                OutlinedButton(
                    onClick = {
                        DatePickerDialog(
                            context,
                            { _, y, m, d -> applyPickedStartDate(LocalDate.of(y, m + 1, d)) },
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
                        text = if (frequency == RecurrenceFrequency.ONE_TIME) {
                            if (isPaybackSplitActive) {
                                "Expense Date: ${Formatters.formatDate(startDate)}"
                            } else {
                                "Date: ${Formatters.formatDate(startDate)}"
                            }
                        } else {
                            "First Due Date: ${Formatters.formatDate(startDate)}"
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (frequency == RecurrenceFrequency.ONE_TIME && kind.isExpense) {
                    Text("Payback Plan", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        OneTimePaybackFrequency.entries.forEach { option ->
                            FilterChip(
                                selected = paybackSplitFrequency == option,
                                onClick = {
                                    paybackSplitFrequency = option
                                    if (option != OneTimePaybackFrequency.NONE && (paybackSplitCountText.toIntOrNull() ?: 0) < 2) {
                                        paybackSplitCountText = "2"
                                    }
                                },
                                label = { Text(option.displayName, maxLines = 1, softWrap = false) }
                            )
                        }
                    }

                    if (paybackSplitFrequency != OneTimePaybackFrequency.NONE) {
                        Text(
                            text = "Number of ${paybackSplitFrequency.displayName} Payments",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            listOf(2, 3, 4, 6, 12).forEach { preset ->
                                FilterChip(
                                    selected = parsedPaybackCount == preset,
                                    onClick = { paybackSplitCountText = preset.toString() },
                                    label = { Text("$preset", maxLines = 1, softWrap = false) }
                                )
                            }
                        }
                        OutlinedTextField(
                            value = paybackSplitCountText,
                            onValueChange = { paybackSplitCountText = it.filter(Char::isDigit).take(2) },
                            label = { Text("Payments (2–60)", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedButton(
                            onClick = {
                                DatePickerDialog(
                                    context,
                                    { _, y, m, d ->
                                        paybackStartDate = LocalDate.of(y, m + 1, d)
                                        paybackStartDateCustomized = true
                                    },
                                    paybackStartDate.year,
                                    paybackStartDate.monthValue - 1,
                                    paybackStartDate.dayOfMonth
                                ).show()
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(AppIcons.CalendarToday, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Payback Starts On: ${Formatters.formatDate(paybackStartDate)}",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                if (frequency == RecurrenceFrequency.WEEKLY) {
                    Text("Day of Week", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        DayOfWeek.entries.forEach { dow ->
                            FilterChip(
                                selected = dayOfWeek == dow.value,
                                onClick = {
                                    dayOfWeek = dow.value
                                    syncStartDateFromRecurrence(targetDayOfWeek = dow.value)
                                },
                                label = { Text(Formatters.dayOfWeekName(dow.value, short = true), maxLines = 1, softWrap = false) }
                            )
                        }
                    }
                    OutlinedTextField(
                        value = intervalText,
                        onValueChange = { intervalText = it.filter(Char::isDigit) },
                        label = { Text("Repeat every (weeks)", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        supportingText = { Text("1 = every week, 2 = every two weeks") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                if (frequency == RecurrenceFrequency.MONTHLY || frequency == RecurrenceFrequency.YEARLY) {
                    Text("Schedule Pattern", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        MonthlyScheduleMode.entries.forEach { mode ->
                            FilterChip(
                                selected = scheduleMode == mode,
                                onClick = {
                                    scheduleMode = mode
                                    if (mode == MonthlyScheduleMode.DAY_OF_MONTH) {
                                        monthOfYear = startDate.monthValue
                                        dayOfMonthText = startDate.dayOfMonth.toString()
                                    } else {
                                        val syncedMonth = startDate.monthValue
                                        val syncedDow = startDate.dayOfWeek.value
                                        val syncedOrdinals = if (selectedOrdinals.size <= 1) {
                                            setOf(WeekdayOrdinal.fromDate(startDate))
                                        } else {
                                            selectedOrdinals
                                        }
                                        monthOfYear = syncedMonth
                                        dayOfWeek = syncedDow
                                        selectedOrdinals = syncedOrdinals
                                        syncStartDateFromRecurrence(
                                            targetMode = mode,
                                            targetDayOfWeek = syncedDow,
                                            targetOrdinals = syncedOrdinals,
                                            targetMonthOfYear = syncedMonth
                                        )
                                    }
                                },
                                label = { Text(mode.displayName, maxLines = 1, softWrap = false) }
                            )
                        }
                    }

                    if (frequency == RecurrenceFrequency.YEARLY && scheduleMode == MonthlyScheduleMode.NTH_WEEKDAY) {
                        Text("Month", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            for (m in 1..12) {
                                FilterChip(
                                    selected = monthOfYear == m,
                                    onClick = {
                                        monthOfYear = m
                                        syncStartDateFromRecurrence(targetMonthOfYear = m)
                                    },
                                    label = { Text(Formatters.monthName(m, short = true), maxLines = 1, softWrap = false) }
                                )
                            }
                        }
                    }

                    if (scheduleMode == MonthlyScheduleMode.DAY_OF_MONTH) {
                        if (frequency == RecurrenceFrequency.MONTHLY) {
                            OutlinedTextField(
                                value = dayOfMonthText,
                                onValueChange = { raw ->
                                    val filtered = raw.filter(Char::isDigit).take(2)
                                    dayOfMonthText = filtered
                                    filtered.toIntOrNull()?.coerceIn(1, 31)?.let { d ->
                                        syncStartDateFromRecurrence(targetDayOfMonth = d)
                                    }
                                },
                                label = { Text("Day of Month (1–31)", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                supportingText = { Text("Days that don't exist in shorter months move to the last day of the month.") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    } else {
                        Text(
                            "Pick which weeks of the month (e.g., 2nd & 4th Friday)",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            WeekdayOrdinal.entries.forEach { ord ->
                                val isSel = ord in selectedOrdinals
                                FilterChip(
                                    selected = isSel,
                                    onClick = {
                                        val nextOrdinals = if (isSel && selectedOrdinals.size > 1) {
                                            selectedOrdinals - ord
                                        } else {
                                            selectedOrdinals + ord
                                        }
                                        selectedOrdinals = nextOrdinals
                                        syncStartDateFromRecurrence(targetOrdinals = nextOrdinals)
                                    },
                                    label = { Text(ord.shortLabel, maxLines = 1, softWrap = false) }
                                )
                            }
                        }
                        Text("Day of Week", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            DayOfWeek.entries.forEach { dow ->
                                FilterChip(
                                    selected = dayOfWeek == dow.value,
                                    onClick = {
                                        dayOfWeek = dow.value
                                        syncStartDateFromRecurrence(targetDayOfWeek = dow.value)
                                    },
                                    label = { Text(Formatters.dayOfWeekName(dow.value, short = true), maxLines = 1, softWrap = false) }
                                )
                            }
                        }
                    }

                    OutlinedTextField(
                        value = intervalText,
                        onValueChange = { intervalText = it.filter(Char::isDigit) },
                        label = {
                            Text(
                                text = if (frequency == RecurrenceFrequency.MONTHLY) {
                                    "Repeat every (months)"
                                } else {
                                    "Repeat every (years)"
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        supportingText = {
                            Text(if (frequency == RecurrenceFrequency.MONTHLY) "1 = every month, 3 = quarterly" else "1 = every year")
                        },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = schedulePreviewSummary,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                    )
                }

                if (kind.isExpense && (debts.isNotEmpty() || onCreateDebt != null)) {
                    HorizontalDivider()
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Link to Card or Loan",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f)
                        )
                        if (onCreateDebt != null) {
                            TextButton(
                                onClick = { showInlineCreateDebt = true },
                                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)
                            ) {
                                Icon(AppIcons.Add, contentDescription = null, modifier = Modifier.size(15.dp))
                                Spacer(modifier = Modifier.width(3.dp))
                                Text("Add Card/Loan", style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false)
                            }
                        }
                    }

                    if (debts.isNotEmpty()) {
                        ExposedDropdownMenuBox(
                            expanded = debtDropdownExpanded,
                            onExpandedChange = { debtDropdownExpanded = !debtDropdownExpanded }
                        ) {
                            OutlinedTextField(
                                value = linkedDebt?.let {
                                    "${it.name} (${Formatters.formatCents(it.currentBalanceCents)})"
                                } ?: "None",
                                onValueChange = {},
                                readOnly = true,
                                singleLine = true,
                                label = { Text("Card or Loan (Optional)", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = debtDropdownExpanded) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                            )
                            ExposedDropdownMenu(
                                expanded = debtDropdownExpanded,
                                onDismissRequest = { debtDropdownExpanded = false }
                            ) {
                                DropdownMenuItem(
                                    text = { Text("None", maxLines = 1, softWrap = false) },
                                    onClick = {
                                        linkedDebtId = null
                                        linkedPromoId = null
                                        autoApplyToDebt = false
                                        debtDropdownExpanded = false
                                    }
                                )
                                debts.forEach { debt ->
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                text = "${debt.name} • ${debt.debtType.displayName} • ${Formatters.formatCents(debt.currentBalanceCents)}",
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        },
                                        onClick = {
                                            if (linkedDebtId != debt.id) {
                                                linkedPromoId = null
                                            }
                                            linkedDebtId = debt.id
                                            if (kind == ItemKind.BILL) {
                                                kind = ItemKind.DEBT_PAYMENT
                                            }
                                            if (title.isBlank()) {
                                                title = "${debt.name} Payment"
                                            }
                                            if (amountText.isBlank() && debt.minimumPaymentCents > 0L) {
                                                amountText = Formatters.centsToInputString(debt.minimumPaymentCents)
                                            }
                                            syncRecurrenceToDebtDueDay(debt)
                                            debtDropdownExpanded = false
                                        }
                                    )
                                }
                            }
                        }
                    }

                    if (linkedDebt != null && debtActivePromos.isNotEmpty()) {
                        ExposedDropdownMenuBox(
                            expanded = promoDropdownExpanded,
                            onExpandedChange = { promoDropdownExpanded = !promoDropdownExpanded }
                        ) {
                            OutlinedTextField(
                                value = linkedPromo?.let {
                                    "${it.name} (${Formatters.formatCents(it.currentBalanceCents)} at 0%)"
                                } ?: "Regular Card Balance",
                                onValueChange = {},
                                readOnly = true,
                                singleLine = true,
                                label = { Text("Target 0% Promo (Optional)", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = promoDropdownExpanded) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                            )
                            ExposedDropdownMenu(
                                expanded = promoDropdownExpanded,
                                onDismissRequest = { promoDropdownExpanded = false }
                            ) {
                                DropdownMenuItem(
                                    text = { Text("Regular Card Balance", maxLines = 1, softWrap = false) },
                                    onClick = {
                                        linkedPromoId = null
                                        promoDropdownExpanded = false
                                    }
                                )
                                debtActivePromos.forEach { promo ->
                                    val pSummary = DebtInterestEngine.computePromoSummary(promo, linkedDebt)
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                text = "${promo.name} • ${Formatters.formatCents(promo.currentBalanceCents)} (Pay ${Formatters.formatCents(pSummary.requiredMonthlyPaymentCents)}/mo)",
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        },
                                        onClick = {
                                            linkedPromoId = promo.id
                                            promoDropdownExpanded = false
                                        }
                                    )
                                }
                            }
                        }

                        if (linkedPromo != null) {
                            val reqMonthly = DebtInterestEngine.computePromoSummary(linkedPromo, linkedDebt).requiredMonthlyPaymentCents
                            if (reqMonthly > 0L && parsedAmountCents != reqMonthly) {
                                AssistChip(
                                    onClick = { amountText = Formatters.centsToInputString(reqMonthly) },
                                    label = {
                                        Text(
                                            text = "Set to ${Formatters.formatCents(reqMonthly)}/mo to pay off in time",
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                )
                            }
                        }
                    }

                    if (linkedDebt != null) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Auto-deduct from balance on due date",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.Medium
                                )
                                Text(
                                    text = "Automatically lowers the balance on the due date (also updates when marked Paid).",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Switch(checked = autoApplyToDebt, onCheckedChange = { autoApplyToDebt = it })
                        }

                        val standardAprBalance = debtBreakdowns[linkedDebt.id]?.standardAprBalanceCents
                            ?: linkedDebt.currentBalanceCents
                        if (linkedPromo == null && linkedDebt.aprBasisPoints > 0 && standardAprBalance > 0L && parsedAmountCents != null && parsedAmountCents > 0L) {
                            val baseline = initialItem?.amountCents?.takeIf { it != parsedAmountCents }
                                ?: linkedDebt.minimumPaymentCents.takeIf { it > 0L && it != parsedAmountCents }
                            val estimate = DebtInterestEngine.estimatePaymentImpact(
                                balanceCents = standardAprBalance,
                                aprBasisPoints = linkedDebt.aprBasisPoints,
                                proposedMonthlyPaymentCents = parsedAmountCents,
                                baselinePaymentCents = baseline,
                                debtType = linkedDebt.debtType
                            )
                            AprInterestEstimateCard(estimate = estimate, debtName = linkedDebt.name)
                        }
                    }
                }

                if (kind.isExpense) {
                    HorizontalDivider()
                    Text("Paycheck Split", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        PaycheckSplitOption.entries.forEach { option ->
                            FilterChip(
                                selected = paycheckSplitCount == option.splitCount,
                                onClick = { paycheckSplitCount = option.splitCount },
                                label = { Text(option.label, maxLines = 1, softWrap = false) }
                            )
                        }
                    }
                    Text(
                        text = "Auto pays bills in full on their check whenever they fit, and only splits when a bill doesn't fit.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                if (accounts.isNotEmpty() || onCreateAccount != null) {
                    HorizontalDivider()
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Linked Account",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f)
                        )
                        if (onCreateAccount != null) {
                            TextButton(
                                onClick = { showInlineCreateAccount = true },
                                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)
                            ) {
                                Icon(AppIcons.Add, contentDescription = null, modifier = Modifier.size(15.dp))
                                Spacer(modifier = Modifier.width(3.dp))
                                Text("Add Account", style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false)
                            }
                        }
                    }

                    if (sortedAccounts.isNotEmpty()) {
                        ExposedDropdownMenuBox(
                            expanded = accountDropdownExpanded,
                            onExpandedChange = { accountDropdownExpanded = !accountDropdownExpanded }
                        ) {
                            OutlinedTextField(
                                value = linkedAccount?.let {
                                    "${it.name} (${Formatters.formatCents(it.balanceCents)})"
                                } ?: "None",
                                onValueChange = {},
                                readOnly = true,
                                singleLine = true,
                                label = { Text("Account (Optional)", maxLines = 1, overflow = TextOverflow.Ellipsis) },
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
                                    text = { Text("None", maxLines = 1, softWrap = false) },
                                    onClick = {
                                        linkedAccountId = null
                                        accountDropdownExpanded = false
                                    }
                                )
                                sortedAccounts.forEach { acct ->
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                text = "${acct.name} • ${acct.type.displayName} (${Formatters.formatCents(acct.balanceCents)})",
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
                        Text(
                            text = "Updates this account's balance when marked ${if (kind.isIncome) "Received" else "Paid"}.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Notes (Optional)", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    maxLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                enabled = isValid,
                onClick = {
                    val entity = BudgetItemEntity(
                        id = initialItem?.id ?: 0L,
                        title = title.trim(),
                        amountCents = parsedAmountCents ?: 0L,
                        kind = kind,
                        category = category.trim(),
                        notes = notes.trim(),
                        isActive = initialItem?.isActive ?: true,
                        frequency = frequency,
                        interval = parsedInterval,
                        scheduleMode = scheduleMode,
                        dayOfMonth = effectiveDayOfMonth,
                        dayOfWeek = dayOfWeek,
                        weekOrdinalsCsv = WeekdayOrdinal.toCsv(selectedOrdinals),
                        monthOfYear = effectiveMonthOfYear,
                        startDateEpochDay = startDate.toEpochDay(),
                        endDateEpochDay = initialItem?.endDateEpochDay,
                        paybackSplitFrequency = if (isPaybackSplitActive) paybackSplitFrequency else OneTimePaybackFrequency.NONE,
                        paybackSplitCount = if (isPaybackSplitActive) parsedPaybackCount else 1,
                        paybackStartDateEpochDay = if (isPaybackSplitActive) paybackStartDate.toEpochDay() else null,
                        linkedDebtId = if (kind.isExpense) linkedDebtId else null,
                        linkedPromoId = if (kind.isExpense && linkedDebtId != null) linkedPromoId else null,
                        autoApplyToDebtOnDue = kind.isExpense && linkedDebtId != null && autoApplyToDebt,
                        paycheckSplitCount = if (kind.isExpense) paycheckSplitCount else 0,
                        linkedAccountId = linkedAccountId,
                        createdAtEpochMillis = initialItem?.createdAtEpochMillis ?: System.currentTimeMillis()
                    )
                    if (onSaveWithMatch != null && prefillDraft?.matchedExternalTransactionId != null) {
                        onSaveWithMatch(
                            entity,
                            prefillDraft.matchedExternalTransactionId,
                            prefillDraft.matchedOccurrenceEpochDay
                        )
                    } else {
                        onSave(entity)
                    }
                }
            ) {
                Text(if (initialItem == null) "Save" else "Save Changes", maxLines = 1, softWrap = false)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", maxLines = 1, softWrap = false)
            }
        }
    )

    if (showInlineCreateDebt && onCreateDebt != null) {
        AddEditDebtDialog(
            initialDebt = null,
            onDismiss = { showInlineCreateDebt = false },
            onSave = { newDebt ->
                showInlineCreateDebt = false
                onCreateDebt(newDebt) { newId ->
                    linkedDebtId = newId
                    linkedPromoId = null
                    autoApplyToDebt = true
                    if (kind == ItemKind.BILL) kind = ItemKind.DEBT_PAYMENT
                    if (title.isBlank()) title = "${newDebt.name} Payment"
                    if (amountText.isBlank() && newDebt.minimumPaymentCents > 0L) {
                        amountText = Formatters.centsToInputString(newDebt.minimumPaymentCents)
                    }
                    syncRecurrenceToDebtDueDay(newDebt)
                }
            }
        )
    }

    if (showInlineCreateAccount && onCreateAccount != null) {
        AddEditBankAccountDialog(
            initialAccount = null,
            onDismiss = { showInlineCreateAccount = false },
            onSave = { newAccount ->
                showInlineCreateAccount = false
                onCreateAccount(newAccount) { newId ->
                    linkedAccountId = newId
                }
            }
        )
    }
}
