package com.danielsapps.budget1337.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedButton
import com.danielsapps.budget1337.R
import com.danielsapps.budget1337.domain.CalendarScheduleEntry
import com.danielsapps.budget1337.domain.Formatters
import com.danielsapps.budget1337.domain.PriorityDebtPaycheckAllocation
import com.danielsapps.budget1337.domain.ScheduledOccurrence
import com.danielsapps.budget1337.ui.components.AutoSizeSingleLineText
import com.danielsapps.budget1337.ui.components.BadgeChip
import com.danielsapps.budget1337.ui.i18n.asString
import com.danielsapps.budget1337.ui.theme.AppIcons
import com.danielsapps.budget1337.ui.theme.LocalFinanceColors
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/**
 * Actionable banner listing unpaid expense occurrences whose effective date is strictly before today.
 * Supports 1-tap marking paid, 1-tap delaying an item to the next upcoming paycheck, or delaying
 * all past-due bills at once.
 */
@Composable
internal fun PastDueItemsCard(
    pastDueOccurrences: List<ScheduledOccurrence>,
    totalPastDueCents: Long,
    onToggleCompleted: (ScheduledOccurrence) -> Unit,
    onDelayToNextPaycheck: (ScheduledOccurrence) -> Unit,
    onDelayAllToNextPaycheck: () -> Unit,
    onClickOccurrence: (ScheduledOccurrence) -> Unit
) {
    if (pastDueOccurrences.isEmpty()) return
    val finance = LocalFinanceColors.current
    val today = LocalDate.now()

    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = finance.expenseContainer.copy(alpha = 0.5f)
        ),
        border = BorderStroke(1.dp, finance.expense.copy(alpha = 0.7f))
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
                        imageVector = AppIcons.Warning,
                        contentDescription = null,
                        tint = finance.expense,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = stringResource(R.string.cal_past_due_title, pastDueOccurrences.size),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = finance.expense,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                AutoSizeSingleLineText(
                    text = Formatters.formatCents(totalPastDueCents),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = finance.expense,
                    minFontSize = 11.sp
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.cal_past_due_subtitle),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.width(8.dp))
                OutlinedButton(
                    onClick = onDelayAllToNextPaycheck,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Icon(
                        imageVector = AppIcons.SkipNext,
                        contentDescription = null,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = stringResource(if (pastDueOccurrences.size == 1) R.string.cal_delay_to_next_check else R.string.cal_delay_all),
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }

            HorizontalDivider(color = finance.expense.copy(alpha = 0.3f))

            pastDueOccurrences.forEach { occ ->
                val daysLate = ChronoUnit.DAYS.between(occ.date, today).coerceAtLeast(1L)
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
                            contentDescription = stringResource(R.string.cd_mark_paid),
                            tint = finance.expense,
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
                            text = stringResource(R.string.cal_due_days_overdue, Formatters.formatMonthDay(occ.date), daysLate),
                            style = MaterialTheme.typography.labelSmall,
                            color = finance.expense,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(modifier = Modifier.width(4.dp))
                    AutoSizeSingleLineText(
                        text = "-" + Formatters.formatCents(occ.amountCents),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Bold,
                        color = finance.expense,
                        minFontSize = 11.sp
                    )
                    IconButton(
                        onClick = { onDelayToNextPaycheck(occ) },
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

/**
 * Calendar-view card showing a bill save-aside share (`isSaveAside == true`) on the paycheck day
 * it should be set aside, without duplicating the bill on its due date.
 */
@Composable
internal fun SaveAsideOccurrenceCard(
    entry: CalendarScheduleEntry.SaveAsideBill,
    onClick: () -> Unit,
    onDelayToNextPaycheck: (() -> Unit)? = null
) {
    val finance = LocalFinanceColors.current
    val alloc = entry.allocation
    val bill = alloc.billOccurrence

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.20f)
        ),
        border = BorderStroke(1.dp, finance.warning.copy(alpha = 0.45f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = if (bill.isCompleted) AppIcons.CheckCircle else AppIcons.Savings,
                contentDescription = null,
                tint = if (bill.isCompleted) finance.income else finance.warning,
                modifier = Modifier.size(22.dp)
            )
            Spacer(modifier = Modifier.width(10.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = bill.item.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    textDecoration = if (bill.isCompleted) TextDecoration.LineThrough else TextDecoration.None,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(3.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = Formatters.formatMonthDay(entry.paycheckDate),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        softWrap = false
                    )
                    BadgeChip(
                        text = stringResource(R.string.label_save_aside),
                        containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                        contentColor = MaterialTheme.colorScheme.onTertiaryContainer
                    )
                    if (alloc.isSplit) {
                        BadgeChip(
                            text = alloc.fractionLabel,
                            containerColor = MaterialTheme.colorScheme.secondaryContainer,
                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    }
                    if (bill.isDelayedToCheck) {
                        BadgeChip(
                            text = stringResource(R.string.label_delayed),
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = alloc.actionNoteUiText.asString(),
                    style = MaterialTheme.typography.labelSmall,
                    color = finance.warning,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(modifier = Modifier.width(8.dp))

            Column(horizontalAlignment = Alignment.End) {
                AutoSizeSingleLineText(
                    text = Formatters.formatCents(alloc.allocatedAmountCents),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = if (bill.isCompleted) finance.income else finance.warning,
                    minFontSize = 11.sp
                )
                Text(
                    text = stringResource(if (bill.isCompleted) R.string.label_bill_paid else R.string.label_to_save),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    softWrap = false
                )
            }

            if (!bill.isCompleted && onDelayToNextPaycheck != null) {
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

/**
 * Calendar-view card showing a suggested (or completed) savings goal transfer on paycheck day.
 * Tapping toggles the goal transfer as saved for that paycheck.
 */
@Composable
internal fun GoalSaveOccurrenceCard(
    entry: CalendarScheduleEntry.GoalSave,
    onToggleSaved: () -> Unit
) {
    val finance = LocalFinanceColors.current
    val alloc = entry.allocation

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onToggleSaved),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (alloc.isSavedForPaycheck) {
                finance.incomeContainer.copy(alpha = 0.25f)
            } else {
                MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.20f)
            }
        ),
        border = BorderStroke(
            1.dp,
            if (alloc.isSavedForPaycheck) {
                finance.income.copy(alpha = 0.45f)
            } else {
                MaterialTheme.colorScheme.tertiary.copy(alpha = 0.45f)
            }
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onToggleSaved) {
                Icon(
                    imageVector = if (alloc.isSavedForPaycheck) AppIcons.CheckCircle else AppIcons.RadioButtonUnchecked,
                    contentDescription = stringResource(if (alloc.isSavedForPaycheck) R.string.cd_undo_goal_transfer else R.string.cd_mark_goal_saved),
                    tint = if (alloc.isSavedForPaycheck) finance.income else MaterialTheme.colorScheme.tertiary
                )
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = alloc.goal.name,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    textDecoration = if (alloc.isSavedForPaycheck) TextDecoration.LineThrough else TextDecoration.None,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(3.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = Formatters.formatMonthDay(entry.paycheckDate),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        softWrap = false
                    )
                    BadgeChip(
                        text = stringResource(if (alloc.isSavedForPaycheck) R.string.label_saved else R.string.cal_badge_save_for_goal),
                        containerColor = if (alloc.isSavedForPaycheck) {
                            finance.incomeContainer
                        } else {
                            MaterialTheme.colorScheme.tertiaryContainer
                        },
                        contentColor = if (alloc.isSavedForPaycheck) {
                            finance.income
                        } else {
                            MaterialTheme.colorScheme.onTertiaryContainer
                        }
                    )
                }
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = alloc.actionNoteUiText.asString(),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(modifier = Modifier.width(8.dp))

            Column(horizontalAlignment = Alignment.End) {
                AutoSizeSingleLineText(
                    text = Formatters.formatCents(alloc.suggestedAmountCents),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = if (alloc.isSavedForPaycheck) finance.income else MaterialTheme.colorScheme.tertiary,
                    minFontSize = 11.sp
                )
                Text(
                    text = stringResource(if (alloc.isSavedForPaycheck) R.string.label_saved else R.string.label_to_save),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
    }
}

/**
 * Calendar-view card showing an extra payoff suggestion (or completed extra payment) toward
 * a prioritized debt on paycheck day. Tapping marks it paid/unpaid for that paycheck.
 */
@Composable
internal fun PriorityDebtOccurrenceCard(
    entry: CalendarScheduleEntry.PriorityDebtSave,
    onTogglePaid: () -> Unit
) {
    val finance = LocalFinanceColors.current
    val alloc = entry.allocation
    val rankLabel = if (alloc.priorityRank > 0) {
        stringResource(R.string.label_priority_rank, alloc.priorityRank)
    } else {
        stringResource(R.string.label_priority_debt)
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onTogglePaid),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (alloc.isPaidForPaycheck) {
                finance.incomeContainer.copy(alpha = 0.25f)
            } else {
                MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.22f)
            }
        ),
        border = BorderStroke(
            1.dp,
            if (alloc.isPaidForPaycheck) {
                finance.income.copy(alpha = 0.45f)
            } else {
                finance.warning.copy(alpha = 0.55f)
            }
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onTogglePaid) {
                Icon(
                    imageVector = if (alloc.isPaidForPaycheck) AppIcons.CheckCircle else AppIcons.RadioButtonUnchecked,
                    contentDescription = stringResource(if (alloc.isPaidForPaycheck) R.string.cd_undo_priority_debt_payoff else R.string.cd_mark_priority_debt_paid),
                    tint = if (alloc.isPaidForPaycheck) finance.income else finance.warning
                )
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = alloc.debt.name,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    textDecoration = if (alloc.isPaidForPaycheck) TextDecoration.LineThrough else TextDecoration.None,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(3.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = Formatters.formatMonthDay(entry.paycheckDate),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        softWrap = false
                    )
                    BadgeChip(
                        text = if (alloc.isPaidForPaycheck) stringResource(R.string.label_paid) else rankLabel,
                        containerColor = if (alloc.isPaidForPaycheck) {
                            finance.incomeContainer
                        } else {
                            MaterialTheme.colorScheme.tertiaryContainer
                        },
                        contentColor = if (alloc.isPaidForPaycheck) {
                            finance.income
                        } else {
                            MaterialTheme.colorScheme.onTertiaryContainer
                        }
                    )
                    if (!alloc.isPaidForPaycheck) {
                        BadgeChip(
                            text = stringResource(R.string.label_extra_payoff),
                            containerColor = MaterialTheme.colorScheme.secondaryContainer,
                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    }
                }
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = alloc.actionNoteUiText.asString(),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(modifier = Modifier.width(8.dp))

            Column(horizontalAlignment = Alignment.End) {
                AutoSizeSingleLineText(
                    text = Formatters.formatCents(alloc.suggestedAmountCents),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = if (alloc.isPaidForPaycheck) finance.income else finance.warning,
                    minFontSize = 11.sp
                )
                Text(
                    text = stringResource(if (alloc.isPaidForPaycheck) R.string.label_paid else R.string.label_pay_extra),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
    }
}

/**
 * Compact row used inside [PaycheckBucketCard] for a priority debt extra payoff suggestion.
 */
@Composable
internal fun PaycheckPriorityDebtRow(
    allocation: PriorityDebtPaycheckAllocation,
    onTogglePaid: () -> Unit
) {
    val finance = LocalFinanceColors.current
    val rankLabel = if (allocation.priorityRank > 0) {
        stringResource(R.string.label_priority_rank, allocation.priorityRank)
    } else {
        stringResource(R.string.debt_priority_short)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(
                if (allocation.isPaidForPaycheck) {
                    finance.incomeContainer.copy(alpha = 0.25f)
                } else {
                    Color.Transparent
                }
            )
            .clickable(onClick = onTogglePaid)
            .padding(horizontal = 4.dp, vertical = 6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onTogglePaid,
                modifier = Modifier.size(32.dp)
            ) {
                Icon(
                    imageVector = if (allocation.isPaidForPaycheck) AppIcons.CheckCircle else AppIcons.RadioButtonUnchecked,
                    contentDescription = stringResource(if (allocation.isPaidForPaycheck) R.string.cd_undo_priority_debt_payoff else R.string.cd_mark_priority_debt_paid),
                    tint = if (allocation.isPaidForPaycheck) finance.income else finance.warning,
                    modifier = Modifier.size(18.dp)
                )
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = allocation.debt.name,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    textDecoration = if (allocation.isPaidForPaycheck) TextDecoration.LineThrough else TextDecoration.None,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                BadgeChip(
                    text = if (allocation.isPaidForPaycheck) stringResource(R.string.label_paid) else rankLabel,
                    containerColor = if (allocation.isPaidForPaycheck) {
                        finance.incomeContainer
                    } else {
                        MaterialTheme.colorScheme.tertiaryContainer
                    },
                    contentColor = if (allocation.isPaidForPaycheck) {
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
                color = if (allocation.isPaidForPaycheck) finance.income else finance.warning,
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
