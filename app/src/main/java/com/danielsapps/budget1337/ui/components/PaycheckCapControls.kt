package com.danielsapps.budget1337.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.danielsapps.budget1337.R
import com.danielsapps.budget1337.data.model.SurplusAllocationOrder
import com.danielsapps.budget1337.ui.theme.AppPreferences
import com.danielsapps.budget1337.ui.theme.LocalFinanceColors
import kotlin.math.roundToInt

private val CAP_PRESETS = listOf(75, 80, 85, 90, 95, 100)

/**
 * Reusable control section for configuring the max paycheck allocation percentage
 * (breathing-room cap) and surplus allocation priority (Savings Goals vs. Priority Debts).
 */
@Composable
fun PaycheckCapControlSection(
    maxAllocationPercent: Int,
    surplusAllocationOrder: SurplusAllocationOrder,
    onChangeMaxAllocationPercent: (Int) -> Unit,
    onChangeSurplusAllocationOrder: (SurplusAllocationOrder) -> Unit,
    modifier: Modifier = Modifier
) {
    val finance = LocalFinanceColors.current
    val clamped = maxAllocationPercent.coerceIn(
        AppPreferences.MIN_PAYCHECK_ALLOCATION_PERCENT,
        AppPreferences.MAX_PAYCHECK_ALLOCATION_PERCENT
    )
    val breathingRoomPercent = 100 - clamped

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(R.string.cap_max_used, clamped),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Spacer(modifier = Modifier.width(8.dp))
            BadgeChip(
                text = if (breathingRoomPercent > 0) {
                    stringResource(R.string.cap_cushion_percent, breathingRoomPercent)
                } else {
                    stringResource(R.string.cap_no_cushion)
                },
                containerColor = if (breathingRoomPercent > 0) finance.incomeContainer else MaterialTheme.colorScheme.secondaryContainer,
                contentColor = if (breathingRoomPercent > 0) finance.income else MaterialTheme.colorScheme.onSecondaryContainer
            )
        }

        val sliderState = remember {
            SliderState(
                value = clamped.toFloat(),
                trackRange = AppPreferences.MIN_PAYCHECK_ALLOCATION_PERCENT.toFloat()..AppPreferences.MAX_PAYCHECK_ALLOCATION_PERCENT.toFloat()
            )
        }
        sliderState.value = clamped.toFloat()

        Slider(
            state = sliderState,
            onValueChange = { raw ->
                val snapped = raw.roundToInt().coerceIn(
                    AppPreferences.MIN_PAYCHECK_ALLOCATION_PERCENT,
                    AppPreferences.MAX_PAYCHECK_ALLOCATION_PERCENT
                )
                sliderState.value = snapped.toFloat()
                if (snapped != clamped) {
                    onChangeMaxAllocationPercent(snapped)
                }
            },
            modifier = Modifier.fillMaxWidth()
        )

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            CAP_PRESETS.forEach { preset ->
                FilterChip(
                    selected = clamped == preset,
                    onClick = { onChangeMaxAllocationPercent(preset) },
                    label = { Text(stringResource(R.string.label_percent_chip, preset), maxLines = 1, softWrap = false) }
                )
            }
        }

        Text(
            text = if (breathingRoomPercent > 0) {
                stringResource(R.string.cap_description_with_buffer, clamped, breathingRoomPercent)
            } else {
                stringResource(R.string.cap_description_full)
            },
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Spacer(modifier = Modifier.height(2.dp))
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Spacer(modifier = Modifier.height(2.dp))

        Text(
            text = stringResource(R.string.cap_surplus_order_title),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = stringResource(R.string.cap_surplus_order_desc),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            SurplusAllocationOrder.entries.forEach { order ->
                FilterChip(
                    selected = surplusAllocationOrder == order,
                    onClick = { onChangeSurplusAllocationOrder(order) },
                    label = { Text(order.localizedName(), maxLines = 1, softWrap = false) }
                )
            }
        }
    }
}

@Composable
fun PaycheckCapConfigDialog(
    maxAllocationPercent: Int,
    surplusAllocationOrder: SurplusAllocationOrder,
    onChangeMaxAllocationPercent: (Int) -> Unit,
    onChangeSurplusAllocationOrder: (SurplusAllocationOrder) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = stringResource(R.string.cap_dialog_title),
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
            ) {
                PaycheckCapControlSection(
                    maxAllocationPercent = maxAllocationPercent,
                    surplusAllocationOrder = surplusAllocationOrder,
                    onChangeMaxAllocationPercent = onChangeMaxAllocationPercent,
                    onChangeSurplusAllocationOrder = onChangeSurplusAllocationOrder
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_done), maxLines = 1, softWrap = false)
            }
        }
    )
}
