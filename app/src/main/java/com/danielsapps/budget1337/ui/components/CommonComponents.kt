package com.danielsapps.budget1337.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.text.modifiers.TextAutoSizeLayoutScope
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.floor
import com.danielsapps.budget1337.R
import com.danielsapps.budget1337.domain.DebtPayoffEstimate
import com.danielsapps.budget1337.domain.Formatters
import com.danielsapps.budget1337.ui.theme.AppIcons
import com.danielsapps.budget1337.ui.theme.LocalFinanceColors
import com.danielsapps.budget1337.ui.theme.ThemeMode
import java.time.YearMonth

/**
 * Renders the 1337 Budgeting adaptive launcher icon layers at the exact Android
 * adaptive icon crop ratio (72dp visible viewport out of the 108dp vector canvas).
 */
@Composable
fun AppBrandIcon(
    modifier: Modifier = Modifier,
    size: Dp = 36.dp,
    shape: Shape = RoundedCornerShape(10.dp),
    showBorder: Boolean = true
) {
    val borderModifier = if (showBorder) {
        Modifier.border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape)
    } else {
        Modifier
    }
    Box(
        modifier = modifier
            .size(size)
            .clip(shape)
            .then(borderModifier),
        contentAlignment = Alignment.Center
    ) {
        Image(
            painter = painterResource(R.drawable.ic_launcher_background),
            contentDescription = null,
            contentScale = ContentScale.FillBounds,
            modifier = Modifier.requiredSize(size * 1.5f)
        )
        Image(
            painter = painterResource(R.drawable.ic_launcher_foreground),
            contentDescription = stringResource(R.string.cd_brand_icon),
            contentScale = ContentScale.FillBounds,
            modifier = Modifier.requiredSize(size * 1.5f)
        )
    }
}

/**
 * Layout-phase [TextAutoSize] that renders at [maxFontSize] in a single pass when the text fits,
 * and otherwise binary-searches down to [minFontSize] in [stepSize] increments without triggering
 * recomposition or wrap-content feedback loops.
 */
private data class ShrinkOnlyTextAutoSize(
    private val minFontSize: TextUnit,
    private val maxFontSize: TextUnit,
    private val stepSize: TextUnit = 0.5.sp
) : TextAutoSize {
    override fun TextAutoSizeLayoutScope.getFontSize(
        constraints: Constraints,
        text: AnnotatedString
    ): TextUnit {
        // Fast path: single layout pass when text already fits at maxFontSize (cache-hit on draw).
        if (!performLayout(constraints, text, maxFontSize).overflowedSingleLine()) {
            return maxFontSize
        }

        val minSp = minFontSize.value
        val maxSp = maxFontSize.value
        val stepSp = stepSize.value.coerceAtLeast(0.25f)
        val totalSteps = floor((maxSp - minSp) / stepSp).toInt()
        if (totalSteps <= 0) return minFontSize

        var low = 0
        var high = totalSteps - 1
        var bestStep = 0
        while (low <= high) {
            val mid = (low + high) ushr 1
            val candidate = (minSp + mid * stepSp).sp
            if (!performLayout(constraints, text, candidate).overflowedSingleLine()) {
                bestStep = mid
                low = mid + 1
            } else {
                high = mid - 1
            }
        }
        return (minSp + bestStep * stepSp).sp
    }

    private fun TextLayoutResult.overflowedSingleLine(): Boolean =
        didOverflowWidth || (lineCount > 0 && isLineEllipsized(0))
}

/**
 * Single-line text that smoothly shrinks its font size down to [minFontSize]
 * whenever the text would overflow horizontally, preventing mid-word wrapping or truncation.
 * Sizing runs entirely inside Compose's layout phase via [TextAutoSize], avoiding recomposition
 * loops and `BoxWithConstraints` subcomposition overhead.
 */
@Composable
fun AutoSizeSingleLineText(
    text: String,
    style: TextStyle,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    fontWeight: FontWeight? = null,
    minFontSize: TextUnit = 10.sp
) {
    val startSize = if (style.fontSize != TextUnit.Unspecified) style.fontSize else 14.sp
    val resolvedStyle = if (style.fontSize != TextUnit.Unspecified) style else style.copy(fontSize = startSize)
    val autoSize = if (startSize.isSp && minFontSize.isSp && minFontSize < startSize) {
        ShrinkOnlyTextAutoSize(minFontSize = minFontSize, maxFontSize = startSize)
    } else {
        null
    }

    Text(
        text = text,
        style = resolvedStyle,
        color = color,
        fontWeight = fontWeight,
        autoSize = autoSize,
        maxLines = 1,
        softWrap = false,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier
    )
}

@Composable
fun SectionHeaderBar(
    title: String,
    modifier: Modifier = Modifier,
    trailing: String = ""
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        if (trailing.isNotBlank()) {
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = trailing,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}

@Composable
fun ThemeCycleIconButton(
    themeMode: ThemeMode,
    onCycleThemeMode: () -> Unit,
    modifier: Modifier = Modifier
) {
    val icon = when (themeMode) {
        ThemeMode.OLED_BLACK -> AppIcons.DarkMode
        ThemeMode.LIGHT -> AppIcons.LightMode
        ThemeMode.SYSTEM -> AppIcons.BrightnessAuto
    }
    IconButton(onClick = onCycleThemeMode, modifier = modifier) {
        Icon(
            imageVector = icon,
            contentDescription = stringResource(R.string.cd_theme_value, themeMode.localizedName())
        )
    }
}

@Composable
fun SimpleFinSyncIconButton(
    isSyncing: Boolean,
    onSync: () -> Unit,
    modifier: Modifier = Modifier,
    onCheckNewAccounts: (() -> Unit)? = null
) {
    if (onCheckNewAccounts == null) {
        IconButton(
            onClick = onSync,
            enabled = !isSyncing,
            modifier = modifier
        ) {
            if (isSyncing) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp
                )
            } else {
                Icon(
                    imageVector = AppIcons.Sync,
                    contentDescription = stringResource(R.string.cd_sync_simplefin)
                )
            }
        }
        return
    }

    var menuExpanded by remember { mutableStateOf(false) }
    Box(modifier = modifier) {
        IconButton(
            onClick = { menuExpanded = true },
            enabled = !isSyncing
        ) {
            if (isSyncing) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp
                )
            } else {
                Icon(
                    imageVector = AppIcons.Sync,
                    contentDescription = stringResource(R.string.cd_simplefin_sync_options)
                )
            }
        }
        DropdownMenu(
            expanded = menuExpanded,
            onDismissRequest = { menuExpanded = false }
        ) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.simplefin_menu_sync_chosen)) },
                leadingIcon = {
                    Icon(
                        imageVector = AppIcons.Sync,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                },
                onClick = {
                    menuExpanded = false
                    onSync()
                }
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.simplefin_menu_check_new)) },
                leadingIcon = {
                    Icon(
                        imageVector = AppIcons.Add,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                },
                onClick = {
                    menuExpanded = false
                    onCheckNewAccounts()
                }
            )
        }
    }
}

@Composable
fun MonthSelectorBar(
    yearMonth: YearMonth,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    modifier: Modifier = Modifier,
    onToday: (() -> Unit)? = null
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        IconButton(onClick = onPrevious) {
            Icon(AppIcons.KeyboardArrowLeft, contentDescription = stringResource(R.string.cd_previous_month))
        }
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            AutoSizeSingleLineText(
                text = Formatters.formatYearMonth(yearMonth),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                minFontSize = 13.sp
            )
            if (onToday != null && yearMonth != YearMonth.now()) {
                TextButton(onClick = onToday) {
                    Text(
                        text = stringResource(R.string.action_today),
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
        IconButton(onClick = onNext) {
            Icon(AppIcons.KeyboardArrowRight, contentDescription = stringResource(R.string.cd_next_month))
        }
    }
}

@Composable
fun SummaryMetricCard(
    label: String,
    amountText: String,
    accentColor: Color,
    modifier: Modifier = Modifier,
    subtitle: String? = null
) {
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(lineHeight = 13.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(4.dp))
            AutoSizeSingleLineText(
                text = amountText,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = accentColor,
                minFontSize = 11.sp
            )
            if (subtitle != null) {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall.copy(lineHeight = 12.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
fun BadgeChip(
    text: String,
    containerColor: Color,
    contentColor: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(6.dp),
        color = containerColor
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = contentColor,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun EmptyStateView(
    icon: ImageVector,
    title: String,
    message: String,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            modifier = Modifier.size(48.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
        )
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun KeyValueSingleLineRow(
    label: String,
    value: String,
    valueColor: Color = MaterialTheme.colorScheme.onSurface,
    valueWeight: FontWeight = FontWeight.SemiBold
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = valueWeight,
            color = valueColor,
            maxLines = 1,
            softWrap = false
        )
    }
}

@Composable
fun AprInterestEstimateCard(
    estimate: DebtPayoffEstimate,
    modifier: Modifier = Modifier,
    debtName: String? = null
) {
    val finance = LocalFinanceColors.current
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (estimate.coversMonthlyInterest) {
                MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f)
            } else {
                finance.expenseContainer.copy(alpha = 0.8f)
            }
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            val aprDesc = "${Formatters.formatApr(estimate.aprBasisPoints)} ${estimate.interestAccrualMethod.localizedName()}"
            Text(
                text = if (debtName != null) {
                    stringResource(R.string.apr_preview_title_with_debt, debtName, aprDesc)
                } else {
                    stringResource(R.string.apr_preview_title, aprDesc)
                },
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            KeyValueSingleLineRow(
                label = stringResource(R.string.apr_interest_this_month),
                value = Formatters.formatCents(estimate.currentMonthlyInterestCents),
                valueColor = finance.expense
            )
            KeyValueSingleLineRow(
                label = stringResource(R.string.apr_goes_toward_balance),
                value = Formatters.formatSignedCents(estimate.principalReductionFirstMonthCents),
                valueColor = if (estimate.principalReductionFirstMonthCents > 0) finance.income else finance.expense
            )
            KeyValueSingleLineRow(
                label = stringResource(R.string.apr_next_month_interest),
                value = Formatters.formatCents(estimate.nextMonthEstimatedInterestCents)
            )

            if (!estimate.coversMonthlyInterest) {
                Text(
                    text = stringResource(R.string.apr_doesnt_cover_warning),
                    style = MaterialTheme.typography.labelSmall,
                    color = finance.expense,
                    fontWeight = FontWeight.SemiBold
                )
            } else if (estimate.monthsToPayoff != null && estimate.totalInterestPaidCents != null) {
                val years = estimate.monthsToPayoff / 12
                val remMonths = estimate.monthsToPayoff % 12
                val timeStr = when {
                    years > 0 && remMonths > 0 -> stringResource(R.string.label_duration_ym, years, remMonths, estimate.monthsToPayoff)
                    years > 0 -> stringResource(R.string.label_duration_y, years, estimate.monthsToPayoff)
                    else -> stringResource(R.string.label_duration_m, estimate.monthsToPayoff)
                }
                KeyValueSingleLineRow(
                    label = stringResource(R.string.apr_est_time_to_payoff),
                    value = timeStr,
                    valueWeight = FontWeight.Bold
                )
                KeyValueSingleLineRow(
                    label = stringResource(R.string.apr_est_total_interest),
                    value = Formatters.formatCents(estimate.totalInterestPaidCents),
                    valueColor = finance.expense,
                    valueWeight = FontWeight.Bold
                )

                val saved = estimate.interestSavedVsBaselineCents
                val monthsSaved = estimate.monthsSavedVsBaseline
                if (saved != null && saved != 0L) {
                    val deltaText = if (saved > 0) {
                        stringResource(R.string.apr_saves_interest, Formatters.formatCents(saved)) +
                            if (monthsSaved != null && monthsSaved > 0) stringResource(R.string.apr_saves_months_suffix, monthsSaved) else ""
                    } else {
                        stringResource(R.string.apr_costs_more_interest, Formatters.formatCents(-saved)) +
                            if (monthsSaved != null && monthsSaved < 0) stringResource(R.string.apr_costs_months_suffix, -monthsSaved) else ""
                    }
                    AutoSizeSingleLineText(
                        text = deltaText,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = if (saved > 0) finance.income else finance.expense,
                        minFontSize = 9.5.sp
                    )
                }
            }
        }
    }
}
