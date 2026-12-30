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
                            stringResource(R.string.bills_no_payment_due_zero)
                        } else {
                            Formatters.describeScheduleLocalized(item)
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
                                    contentDescription = stringResource(if (item.isActive) R.string.action_pause else R.string.action_resume),
                                    modifier = Modifier.size(17.dp)
                                )
                            }
                        }
                        IconButton(onClick = onEdit, modifier = Modifier.size(32.dp)) {
                            Icon(AppIcons.Edit, contentDescription = stringResource(R.string.action_edit), modifier = Modifier.size(17.dp))
                        }
                        IconButton(onClick = onDelete, modifier = Modifier.size(32.dp)) {
                            Icon(AppIcons.Delete, contentDescription = stringResource(R.string.action_delete), modifier = Modifier.size(17.dp))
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
                        text = stringResource(R.string.bills_no_payment_due_badge),
                        containerColor = finance.incomeContainer,
                        contentColor = finance.income
                    )
                } else if (!item.isActive) {
                    BadgeChip(
                        text = stringResource(R.string.label_paused),
                        containerColor = MaterialTheme.colorScheme.surfaceVariant,
                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                BadgeChip(item.kind.localizedName(), chipBg, accent)
                BadgeChip(
                    item.frequency.localizedName(),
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
                        text = stringResource(R.string.label_multiplier_chip, item.paybackSplitCount, item.paybackSplitFrequency.localizedName()),
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
                if (item.kind.isExpense && item.paycheckSplitCount > 0) {
                    val splitLabel = if (item.paycheckSplitCount == 1) {
                        stringResource(R.string.split_no_split)
                    } else {
                        stringResource(R.string.label_split_fraction, item.paycheckSplitCount)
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
                            val promoSuffix = linkedPromo?.let { stringResource(R.string.bills_promo_suffix, it.name) }.orEmpty()
                            val leftSuffix = stringResource(R.string.bills_left_suffix, Formatters.formatCents(linkedDebt.currentBalanceCents))
                            val autoSuffix = if (item.autoApplyToDebtOnDue) stringResource(R.string.bills_auto_suffix) else ""
                            Text(
                                text = linkedDebt.name + promoSuffix + leftSuffix + autoSuffix,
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
                                contentDescription = stringResource(R.string.cd_open_payoff_plan),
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
                        text = "${linkedAccount.name} (${linkedAccount.type.localizedName()})",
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

private val BUDGET_CATEGORY_PRESET_RES: List<Int> = listOf(
    R.string.cat_housing,
    R.string.cat_utilities,
    R.string.cat_groceries,
    R.string.cat_subscriptions,
    R.string.cat_insurance,
    R.string.cat_auto,
    R.string.cat_dining,
    R.string.cat_healthcare,
    R.string.cat_debt,
    R.string.cat_payroll,
    R.string.cat_side_income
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
    val resources = LocalResources.current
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
            initialItem?.title ?: prefillDraft?.title ?: preLinkedDebt?.let {
                resources.getString(R.string.item_default_payment_title, it.name)
            } ?: ""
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
    val schedulePreviewSummary = remember(schedulePreviewItem, context) {
        val description = Formatters.describeSchedule(schedulePreviewItem, context)
        if (schedulePreviewItem.frequency == RecurrenceFrequency.ONE_TIME) {
            if (RecurrenceCalculator.isOneTimePaybackSplit(schedulePreviewItem)) {
                val slots = RecurrenceCalculator.generateOneTimePaybackSchedule(schedulePreviewItem)
                val lastDate = slots.lastOrNull()?.date
                if (lastDate != null) {
                    resources.getString(R.string.schedule_preview_ends, description, Formatters.formatDate(lastDate))
                } else description
            } else {
                description
            }
        } else {
            val firstDue = RecurrenceCalculator.firstScheduledDate(schedulePreviewItem)
            if (firstDue != null) {
                resources.getString(R.string.schedule_preview_first_due, description, Formatters.formatDate(firstDue))
            } else description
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
                text = stringResource(
                    when {
                        initialItem != null -> R.string.item_dialog_edit_title
                        prefillDraft != null -> R.string.item_dialog_from_item_title
                        else -> R.string.item_dialog_new_title
                    }
                ),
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
                Text(stringResource(R.string.label_type), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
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
                            label = { Text(option.localizedName(), maxLines = 1, softWrap = false) }
                        )
                    }
                }

                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text(stringResource(R.string.label_name_required), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    placeholder = { Text(stringResource(R.string.item_name_placeholder), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = amountText,
                        onValueChange = { amountText = it },
                        label = { Text(stringResource(R.string.label_amount_required), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = category,
                        onValueChange = { category = it },
                        label = { Text(stringResource(R.string.label_category), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        placeholder = { Text(stringResource(R.string.item_category_placeholder), maxLines = 1, overflow = TextOverflow.Ellipsis) },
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
                    BUDGET_CATEGORY_PRESET_RES.forEach { presetRes ->
                        val preset = stringResource(presetRes)
                        FilterChip(
                            selected = category.equals(preset, ignoreCase = true),
                            onClick = { category = if (category.equals(preset, ignoreCase = true)) "" else preset },
                            label = { Text(preset, maxLines = 1, softWrap = false) }
                        )
                    }
                }

                HorizontalDivider()

                Text(stringResource(R.string.item_how_often), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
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
                            label = { Text(freq.localizedName(), maxLines = 1, softWrap = false) }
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
                                stringResource(R.string.item_expense_date_value, Formatters.formatDate(startDate))
                            } else {
                                stringResource(R.string.label_date_value, Formatters.formatDate(startDate))
                            }
                        } else {
                            stringResource(R.string.label_first_due_date_value, Formatters.formatDate(startDate))
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (frequency == RecurrenceFrequency.ONE_TIME && kind.isExpense) {
                    Text(stringResource(R.string.item_payback_plan), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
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
                                label = { Text(option.localizedName(), maxLines = 1, softWrap = false) }
                            )
                        }
                    }

                    if (paybackSplitFrequency != OneTimePaybackFrequency.NONE) {
                        Text(
                            text = stringResource(R.string.item_num_payback_payments, paybackSplitFrequency.localizedName()),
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
                            label = { Text(stringResource(R.string.item_payments_range_label), maxLines = 1, overflow = TextOverflow.Ellipsis) },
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
                                text = stringResource(R.string.item_payback_starts_on, Formatters.formatDate(paybackStartDate)),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                if (frequency == RecurrenceFrequency.WEEKLY) {
                    Text(stringResource(R.string.item_day_of_week), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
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
                        label = { Text(stringResource(R.string.item_repeat_weeks), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        supportingText = { Text(stringResource(R.string.item_repeat_weeks_help)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                if (frequency == RecurrenceFrequency.MONTHLY || frequency == RecurrenceFrequency.YEARLY) {
                    Text(stringResource(R.string.item_schedule_pattern), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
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
                                label = { Text(mode.localizedName(), maxLines = 1, softWrap = false) }
                            )
                        }
                    }

                    if (frequency == RecurrenceFrequency.YEARLY && scheduleMode == MonthlyScheduleMode.NTH_WEEKDAY) {
                        Text(stringResource(R.string.item_month_label), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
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
                                label = { Text(stringResource(R.string.item_day_of_month_label), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                supportingText = { Text(stringResource(R.string.item_day_of_month_help)) },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    } else {
                        Text(
                            stringResource(R.string.item_nth_weekday_help),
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
                                    label = { Text(ord.localizedName(), maxLines = 1, softWrap = false) }
                                )
                            }
                        }
                        Text(stringResource(R.string.item_day_of_week), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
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
                                text = stringResource(
                                    if (frequency == RecurrenceFrequency.MONTHLY) {
                                        R.string.item_repeat_months
                                    } else {
                                        R.string.item_repeat_years
                                    }
                                ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        supportingText = {
                            Text(stringResource(if (frequency == RecurrenceFrequency.MONTHLY) R.string.item_repeat_months_help else R.string.item_repeat_years_help))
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
                            text = stringResource(R.string.item_link_card_or_loan),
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
                                Text(stringResource(R.string.item_add_card_loan), style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false)
                            }
                        }
                    }

                    if (debts.isNotEmpty()) {
                        val noneLabel = stringResource(R.string.action_none)
                        ExposedDropdownMenuBox(
                            expanded = debtDropdownExpanded,
                            onExpandedChange = { debtDropdownExpanded = !debtDropdownExpanded }
                        ) {
                            OutlinedTextField(
                                value = linkedDebt?.let {
                                    "${it.name} (${Formatters.formatCents(it.currentBalanceCents)})"
                                } ?: noneLabel,
                                onValueChange = {},
                                readOnly = true,
                                singleLine = true,
                                label = { Text(stringResource(R.string.item_card_loan_optional), maxLines = 1, overflow = TextOverflow.Ellipsis) },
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
                                    text = { Text(noneLabel, maxLines = 1, softWrap = false) },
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
                                                text = "${debt.name} • ${debt.debtType.localizedName()} • ${Formatters.formatCents(debt.currentBalanceCents)}",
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
                                                title = resources.getString(R.string.item_default_payment_title, debt.name)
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
                        val regularBalLabel = stringResource(R.string.item_regular_card_balance)
                        ExposedDropdownMenuBox(
                            expanded = promoDropdownExpanded,
                            onExpandedChange = { promoDropdownExpanded = !promoDropdownExpanded }
                        ) {
                            OutlinedTextField(
                                value = linkedPromo?.let {
                                    stringResource(R.string.item_promo_dropdown_value, it.name, Formatters.formatCents(it.currentBalanceCents))
                                } ?: regularBalLabel,
                                onValueChange = {},
                                readOnly = true,
                                singleLine = true,
                                label = { Text(stringResource(R.string.item_target_promo_optional), maxLines = 1, overflow = TextOverflow.Ellipsis) },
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
                                    text = { Text(regularBalLabel, maxLines = 1, softWrap = false) },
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
                                                text = stringResource(
                                                    R.string.item_promo_dropdown_item,
                                                    promo.name,
                                                    Formatters.formatCents(promo.currentBalanceCents),
                                                    Formatters.formatCents(pSummary.requiredMonthlyPaymentCents)
                                                ),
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
                                            text = stringResource(R.string.item_set_promo_amount_chip, Formatters.formatCents(reqMonthly)),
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
                                    text = stringResource(R.string.item_auto_deduct_title),
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.Medium
                                )
                                Text(
                                    text = stringResource(R.string.item_auto_deduct_desc),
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
                    Text(stringResource(R.string.item_paycheck_split), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        PaycheckSplitOption.entries.forEach { option ->
                            FilterChip(
                                selected = paycheckSplitCount == option.splitCount,
                                onClick = { paycheckSplitCount = option.splitCount },
                                label = { Text(option.localizedName(), maxLines = 1, softWrap = false) }
                            )
                        }
                    }
                    Text(
                        text = stringResource(R.string.item_paycheck_split_help),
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
                            text = stringResource(R.string.item_linked_account),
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
                                Text(stringResource(R.string.item_add_account), style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false)
                            }
                        }
                    }

                    if (sortedAccounts.isNotEmpty()) {
                        val noneLabel = stringResource(R.string.action_none)
                        ExposedDropdownMenuBox(
                            expanded = accountDropdownExpanded,
                            onExpandedChange = { accountDropdownExpanded = !accountDropdownExpanded }
                        ) {
                            OutlinedTextField(
                                value = linkedAccount?.let {
                                    "${it.name} (${Formatters.formatCents(it.balanceCents)})"
                                } ?: noneLabel,
                                onValueChange = {},
                                readOnly = true,
                                singleLine = true,
                                label = { Text(stringResource(R.string.item_account_optional), maxLines = 1, overflow = TextOverflow.Ellipsis) },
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
                                sortedAccounts.forEach { acct ->
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                text = "${acct.name} • ${acct.type.localizedName()} (${Formatters.formatCents(acct.balanceCents)})",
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
                            text = stringResource(
                                R.string.item_account_update_hint,
                                stringResource(if (kind.isIncome) R.string.label_received else R.string.label_paid)
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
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
                Text(stringResource(if (initialItem == null) R.string.action_save else R.string.action_save_changes), maxLines = 1, softWrap = false)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel), maxLines = 1, softWrap = false)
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
                    if (title.isBlank()) title = resources.getString(R.string.item_default_payment_title, newDebt.name)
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
