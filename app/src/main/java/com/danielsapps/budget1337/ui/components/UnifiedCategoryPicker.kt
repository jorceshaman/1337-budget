package com.danielsapps.budget1337.ui.components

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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.danielsapps.budget1337.R
import com.danielsapps.budget1337.data.model.BankAccountType
import com.danielsapps.budget1337.data.model.DebtAccountType
import com.danielsapps.budget1337.ui.theme.AppIcons

/**
 * Unified representation of all 12 account categories (8 asset/bank types + 4 card/loan types),
 * used across Add/Edit dialogs, quick card reclassification, and the Import Review flow.
 */
sealed class UnifiedAccountCategory {
    data class Bank(val type: BankAccountType) : UnifiedAccountCategory()
    data class Debt(val type: DebtAccountType) : UnifiedAccountCategory()

    val displayName: String
        get() = when (this) {
            is Bank -> type.displayName
            is Debt -> type.displayName
        }

    @Composable
    fun localizedName(): String = when (this) {
        is Bank -> type.localizedName()
        is Debt -> type.localizedName()
    }
}

@Composable
fun TappableCategoryBadge(
    text: String,
    containerColor: Color,
    contentColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.clickable(onClick = onClick),
        shape = RoundedCornerShape(6.dp),
        color = containerColor
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Text(
                text = text,
                style = MaterialTheme.typography.labelSmall,
                color = contentColor,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
            Icon(
                imageVector = AppIcons.Edit,
                contentDescription = stringResource(R.string.cd_change_category),
                tint = contentColor.copy(alpha = 0.78f),
                modifier = Modifier.size(11.dp)
            )
        }
    }
}

@Composable
fun UnifiedAccountCategoryChips(
    selected: UnifiedAccountCategory,
    onSelect: (UnifiedAccountCategory) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = stringResource(R.string.picker_cash_savings_investments),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            BankAccountType.entries.forEach { bankType ->
                val cat = UnifiedAccountCategory.Bank(bankType)
                FilterChip(
                    selected = selected == cat,
                    onClick = { onSelect(cat) },
                    label = {
                        Text(
                            text = bankType.localizedName(),
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                )
            }
        }

        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = stringResource(R.string.picker_cards_and_loans),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            DebtAccountType.entries.forEach { debtType ->
                val cat = UnifiedAccountCategory.Debt(debtType)
                FilterChip(
                    selected = selected == cat,
                    onClick = { onSelect(cat) },
                    label = {
                        Text(
                            text = debtType.localizedName(),
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                )
            }
        }
    }
}

@Composable
fun QuickAccountCategoryDialog(
    accountName: String,
    currentCategory: UnifiedAccountCategory,
    subtitle: String? = null,
    onDismiss: () -> Unit,
    onSelectCategory: (UnifiedAccountCategory) -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = stringResource(R.string.picker_change_category),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = accountName,
                    style = MaterialTheme.typography.bodySmall,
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
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                UnifiedAccountCategoryChips(
                    selected = currentCategory,
                    onSelect = { chosen ->
                        onSelectCategory(chosen)
                    }
                )
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_close)) }
        }
    )
}
