package com.danielsapps.budget1337.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import com.danielsapps.budget1337.R
import com.danielsapps.budget1337.data.local.BankAccountEntity
import com.danielsapps.budget1337.data.local.DebtEntity
import com.danielsapps.budget1337.domain.Formatters
import com.danielsapps.budget1337.export.MergeTargetKind
import com.danielsapps.budget1337.ui.RemoteSimpleFinCandidate
import com.danielsapps.budget1337.ui.i18n.LocalizedException
import com.danielsapps.budget1337.ui.theme.AppIcons
import com.danielsapps.budget1337.ui.theme.LocalFinanceColors
import kotlinx.coroutines.launch

private sealed interface SimpleFinLinkSelection {
    data class ExistingLocal(val kind: MergeTargetKind, val id: Long, val name: String) : SimpleFinLinkSelection
    data class Remote(val candidate: RemoteSimpleFinCandidate) : SimpleFinLinkSelection
}

/**
 * Dialog allowing the user to associate an already-added manual [BankAccountEntity] or [DebtEntity]
 * with a SimpleFIN account and merge them.
 *
 * Supports both:
 * 1. Merging with an already-imported local SimpleFIN account/debt (instant, offline), and
 * 2. Fetching live accounts from SimpleFIN Bridge and linking/merging directly.
 *
 * Conflicting fields keep the SimpleFIN imported values; local bills, goals, promos, history,
 * and non-conflicting debt settings are preserved, and auto-interest is disabled.
 */
@Composable
fun LinkSimpleFinAccountDialog(
    sourceName: String,
    sourceTypeLabel: String,
    sourceBalanceCents: Long,
    sourceKind: MergeTargetKind,
    sourceId: Long,
    allAccounts: List<BankAccountEntity>,
    allDebts: List<DebtEntity>,
    simpleFinConnected: Boolean,
    onFetchRemoteSimpleFin: suspend () -> Result<List<RemoteSimpleFinCandidate>>,
    onMergeWithExistingSimpleFin: (MergeTargetKind, Long) -> Unit,
    onLinkWithRemoteSimpleFin: (RemoteSimpleFinCandidate) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val finance = LocalFinanceColors.current
    val scope = rememberCoroutineScope()

    val existingSfinAccounts = remember(allAccounts, sourceKind, sourceId) {
        allAccounts.filter {
            it.isSimpleFinSynced &&
                !(sourceKind == MergeTargetKind.BANK_ACCOUNT && it.id == sourceId)
        }
    }
    val existingSfinDebts = remember(allDebts, sourceKind, sourceId) {
        allDebts.filter {
            it.isSimpleFinSynced &&
                !(sourceKind == MergeTargetKind.DEBT && it.id == sourceId)
        }
    }

    var selection by remember { mutableStateOf<SimpleFinLinkSelection?>(null) }
    var isLoadingRemote by remember { mutableStateOf(false) }
    var remoteError by remember { mutableStateOf<String?>(null) }
    var remoteCandidates by remember { mutableStateOf<List<RemoteSimpleFinCandidate>?>(null) }

    fun loadRemoteAccounts() {
        if (!simpleFinConnected || isLoadingRemote) return
        scope.launch {
            isLoadingRemote = true
            remoteError = null
            val res = onFetchRemoteSimpleFin()
            res.fold(
                onSuccess = { list -> remoteCandidates = list },
                onFailure = { err ->
                    remoteError = when (err) {
                        is LocalizedException -> err.uiText.asString(context)
                        else -> err.message?.takeIf { it.isNotBlank() }
                            ?: resources.getString(R.string.link_sfin_load_error)
                    }
                }
            )
            isLoadingRemote = false
        }
    }

    // Auto-fetch remote accounts if SimpleFIN is connected and there are no already-imported SimpleFIN records yet
    LaunchedEffect(simpleFinConnected, existingSfinAccounts.size, existingSfinDebts.size) {
        if (simpleFinConnected && existingSfinAccounts.isEmpty() && existingSfinDebts.isEmpty() && remoteCandidates == null) {
            loadRemoteAccounts()
        }
    }

    val existingLinkedSfinIds = remember(existingSfinAccounts, existingSfinDebts) {
        existingSfinAccounts.mapNotNull { it.simpleFinAccountId }.toSet() +
            existingSfinDebts.mapNotNull { it.simpleFinAccountId }.toSet()
    }

    val unlinkedRemoteCandidates = remember(remoteCandidates, existingLinkedSfinIds) {
        remoteCandidates?.filter { it.account.id !in existingLinkedSfinIds }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = AppIcons.Link,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = stringResource(R.string.link_sfin_title),
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 460.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Source summary
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.link_sfin_merging_label),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = "$sourceName • $sourceTypeLabel • ${Formatters.formatCents(sourceBalanceCents)}",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                // Conflict policy callout
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)
                ) {
                    Text(
                        text = stringResource(R.string.link_sfin_conflict_policy),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(10.dp)
                    )
                }

                // Section 1: Already-imported SimpleFIN accounts & debts
                if (existingSfinAccounts.isNotEmpty() || existingSfinDebts.isNotEmpty()) {
                    Text(
                        text = stringResource(R.string.link_sfin_existing_header),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )

                    existingSfinAccounts.forEach { acc ->
                        val isSelected = selection is SimpleFinLinkSelection.ExistingLocal &&
                            (selection as SimpleFinLinkSelection.ExistingLocal).kind == MergeTargetKind.BANK_ACCOUNT &&
                            (selection as SimpleFinLinkSelection.ExistingLocal).id == acc.id
                        MergeCandidateRow(
                            title = acc.name,
                            subtitle = stringResource(R.string.link_sfin_synced_sub, acc.type.localizedName()),
                            balanceText = Formatters.formatCents(acc.balanceCents),
                            balanceColor = if (acc.balanceCents >= 0L) finance.income else finance.expense,
                            selected = isSelected,
                            onClick = {
                                selection = SimpleFinLinkSelection.ExistingLocal(
                                    kind = MergeTargetKind.BANK_ACCOUNT,
                                    id = acc.id,
                                    name = acc.name
                                )
                            }
                        )
                    }

                    existingSfinDebts.forEach { debt ->
                        val isSelected = selection is SimpleFinLinkSelection.ExistingLocal &&
                            (selection as SimpleFinLinkSelection.ExistingLocal).kind == MergeTargetKind.DEBT &&
                            (selection as SimpleFinLinkSelection.ExistingLocal).id == debt.id
                        MergeCandidateRow(
                            title = debt.name,
                            subtitle = stringResource(R.string.link_sfin_synced_sub, debt.debtType.localizedName()),
                            balanceText = Formatters.formatCents(debt.currentBalanceCents),
                            balanceColor = finance.expense,
                            selected = isSelected,
                            onClick = {
                                selection = SimpleFinLinkSelection.ExistingLocal(
                                    kind = MergeTargetKind.DEBT,
                                    id = debt.id,
                                    name = debt.name
                                )
                            }
                        )
                    }
                }

                // Section 2: Fetch live accounts from SimpleFIN Bridge
                if (simpleFinConnected) {
                    HorizontalDivider()
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(R.string.link_sfin_bridge_header),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedButton(
                            onClick = { loadRemoteAccounts() },
                            enabled = !isLoadingRemote,
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Icon(AppIcons.Sync, contentDescription = null, modifier = Modifier.size(14.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = stringResource(if (remoteCandidates == null) R.string.action_fetch else R.string.action_refresh),
                                style = MaterialTheme.typography.labelSmall,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }

                    if (isLoadingRemote) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 12.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = stringResource(R.string.link_sfin_fetching),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    remoteError?.let { err ->
                        Text(
                            text = err,
                            style = MaterialTheme.typography.bodySmall,
                            color = finance.expense
                        )
                    }

                    unlinkedRemoteCandidates?.let { list ->
                        if (list.isEmpty()) {
                            Text(
                                text = stringResource(
                                    if (existingSfinAccounts.isNotEmpty() || existingSfinDebts.isNotEmpty()) {
                                        R.string.link_sfin_all_listed
                                    } else {
                                        R.string.link_sfin_none_returned
                                    }
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            list.forEach { candidate ->
                                val isSelected = selection is SimpleFinLinkSelection.Remote &&
                                    (selection as SimpleFinLinkSelection.Remote).candidate.account.id == candidate.account.id
                                val unlinkedTag = stringResource(R.string.link_sfin_unlinked_tag)
                                val localizedType = stringResource(candidate.typeLabelRes)
                                val subtitle = buildList {
                                    add(localizedType)
                                    if (candidate.orgName.isNotBlank()) add(candidate.orgName)
                                    add(unlinkedTag)
                                }.joinToString(" • ")
                                MergeCandidateRow(
                                    title = candidate.displayName,
                                    subtitle = subtitle,
                                    balanceText = Formatters.formatCents(candidate.balanceCents),
                                    balanceColor = if (candidate.isDebt) finance.expense else finance.income,
                                    selected = isSelected,
                                    onClick = { selection = SimpleFinLinkSelection.Remote(candidate) }
                                )
                            }
                        }
                    }
                } else if (existingSfinAccounts.isEmpty() && existingSfinDebts.isEmpty()) {
                    Text(
                        text = stringResource(R.string.link_sfin_connect_first),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        confirmButton = {
            Button(
                enabled = selection != null,
                onClick = {
                    when (val picked = selection) {
                        is SimpleFinLinkSelection.ExistingLocal ->
                            onMergeWithExistingSimpleFin(picked.kind, picked.id)
                        is SimpleFinLinkSelection.Remote ->
                            onLinkWithRemoteSimpleFin(picked.candidate)
                        null -> Unit
                    }
                }
            ) {
                Text(stringResource(R.string.link_sfin_confirm), maxLines = 1, softWrap = false)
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
private fun MergeCandidateRow(
    title: String,
    subtitle: String,
    balanceText: String,
    balanceColor: androidx.compose.ui.graphics.Color,
    selected: Boolean,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(10.dp),
        color = if (selected) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        },
        border = BorderStroke(
            width = if (selected) 1.5.dp else 1.dp,
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            RadioButton(selected = selected, onClick = onClick)
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = balanceText,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.Bold,
                color = balanceColor,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}
