package com.danielsapps.budget1337.ui.screens

import android.Manifest
import android.app.KeyguardManager
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.danielsapps.budget1337.BuildConfig
import com.danielsapps.budget1337.R
import com.danielsapps.budget1337.data.model.SurplusAllocationOrder
import com.danielsapps.budget1337.domain.Formatters
import com.danielsapps.budget1337.export.BudgetBackupFile
import com.danielsapps.budget1337.export.ExportFileHelper
import com.danielsapps.budget1337.sync.SimpleFinConnectionState
import com.danielsapps.budget1337.ui.components.AppBrandIcon
import com.danielsapps.budget1337.ui.components.AutoSizeSingleLineText
import com.danielsapps.budget1337.ui.components.BadgeChip
import com.danielsapps.budget1337.ui.components.MonthSelectorBar
import com.danielsapps.budget1337.ui.components.PaycheckCapControlSection
import com.danielsapps.budget1337.ui.components.SimpleFinSyncIconButton
import com.danielsapps.budget1337.ui.theme.AppIcons
import com.danielsapps.budget1337.ui.theme.AppSettingsState
import com.danielsapps.budget1337.ui.theme.LocalFinanceColors
import com.danielsapps.budget1337.ui.theme.ThemeMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private enum class DataHubSection(val label: String) {
    SYNC_IMPORT("Sync & Backup"),
    EXPORT("Reports"),
    SETTINGS("Settings")
}

private data class PendingBackupFile(
    val backup: BudgetBackupFile,
    val fileName: String
)

@Composable
fun ExportBackupScreen(
    selectedMonth: YearMonth,
    itemCount: Int,
    debtCount: Int,
    promoCount: Int = 0,
    accountCount: Int = 0,
    goalCount: Int = 0,
    totalTransactionCount: Int = 0,
    appSettings: AppSettingsState = AppSettingsState(),
    themeMode: ThemeMode,
    onSelectThemeMode: (ThemeMode) -> Unit,
    onPreviousMonth: () -> Unit,
    onNextMonth: () -> Unit,
    buildXlsxBytes: suspend (YearMonth) -> ByteArray,
    buildCsvBytes: suspend (YearMonth) -> ByteArray,
    buildPdfBytes: suspend (YearMonth) -> ByteArray,
    buildBackupBytes: suspend () -> ByteArray,
    parseBackupBytes: (ByteArray) -> Result<BudgetBackupFile>,
    onConfirmRestoreBackup: (BudgetBackupFile) -> Unit,
    onOpenBackupMergeReview: (BudgetBackupFile, String) -> Unit = { _, _ -> },
    onImportSpreadsheet: (String, ByteArray) -> Unit = { _, _ -> },
    simpleFinState: SimpleFinConnectionState = SimpleFinConnectionState(),
    isSimpleFinSyncing: Boolean = false,
    onConnectSimpleFin: (String, Boolean, Boolean) -> Unit = { _, _, _ -> },
    onSyncSimpleFin: () -> Unit = {},
    onCheckNewSimpleFinAccounts: () -> Unit = {},
    onDiscoverSimpleFin: () -> Unit = {},
    onSetSimpleFinAutoSync: (Boolean) -> Unit = {},
    onSetSimpleFinMatchPosted: (Boolean) -> Unit = {},
    onDisconnectSimpleFin: () -> Unit = {},
    onSetBillRemindersEnabled: (Boolean) -> Unit = {},
    onSetReminderDaysAhead: (Int) -> Unit = {},
    onSetPromoRemindersEnabled: (Boolean) -> Unit = {},
    onSetAppLockEnabled: (Boolean) -> Unit = {},
    onSetMaxPaycheckAllocationPercent: (Int) -> Unit = {},
    onSetSurplusAllocationOrder: (SurplusAllocationOrder) -> Unit = {},
    onPruneOldTransactions: (Int) -> Unit = {},
    onShowMessage: (String) -> Unit
) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val scope = rememberCoroutineScope()
    val finance = LocalFinanceColors.current

    var selectedSection by rememberSaveable { mutableStateOf(DataHubSection.SYNC_IMPORT) }
    var pendingRestore by remember { mutableStateOf<PendingBackupFile?>(null) }
    var confirmFullOverwrite by remember { mutableStateOf<PendingBackupFile?>(null) }
    var showConnectSimpleFinDialog by remember { mutableStateOf(false) }
    var showDisconnectSimpleFinDialog by remember { mutableStateOf(false) }
    var confirmPruneDays by remember { mutableStateOf<Int?>(null) }
    var pendingEnableReminderType by remember { mutableStateOf<String?>(null) }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            when (pendingEnableReminderType) {
                "bills" -> onSetBillRemindersEnabled(true)
                "promos" -> onSetPromoRemindersEnabled(true)
            }
        } else {
            onShowMessage("Notification permission denied — reminders remain off")
        }
        pendingEnableReminderType = null
    }

    fun requestNotificationPermissionAndRun(type: String, action: () -> Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                pendingEnableReminderType = type
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                return
            }
        }
        action()
    }

    val saveXlsxLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument(ExportFileHelper.MIME_XLSX)
    ) { uri ->
        if (uri != null) {
            scope.launch {
                runCatching {
                    val bytes = buildXlsxBytes(selectedMonth)
                    withContext(Dispatchers.IO) {
                        context.contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
                            ?: error("Unable to open output stream")
                    }
                }.onSuccess {
                    onShowMessage("Saved Excel / Google Sheets workbook (.xlsx)")
                }.onFailure {
                    onShowMessage("Couldn't save workbook: ${it.message}")
                }
            }
        }
    }

    val saveCsvLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument(ExportFileHelper.MIME_CSV)
    ) { uri ->
        if (uri != null) {
            scope.launch {
                runCatching {
                    val bytes = buildCsvBytes(selectedMonth)
                    withContext(Dispatchers.IO) {
                        context.contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
                            ?: error("Unable to open output stream")
                    }
                }.onSuccess {
                    onShowMessage("Saved CSV spreadsheet")
                }.onFailure {
                    onShowMessage("Couldn't save CSV: ${it.message}")
                }
            }
        }
    }

    val savePdfLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument(ExportFileHelper.MIME_PDF)
    ) { uri ->
        if (uri != null) {
            scope.launch {
                runCatching {
                    val bytes = buildPdfBytes(selectedMonth)
                    withContext(Dispatchers.IO) {
                        context.contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
                            ?: error("Unable to open output stream")
                    }
                }.onSuccess {
                    onShowMessage("Saved Calendar PDF report")
                }.onFailure {
                    onShowMessage("Couldn't save PDF: ${it.message}")
                }
            }
        }
    }

    val saveBakLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument(ExportFileHelper.MIME_BAK)
    ) { uri ->
        if (uri != null) {
            scope.launch {
                runCatching {
                    val bytes = buildBackupBytes()
                    withContext(Dispatchers.IO) {
                        context.contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
                            ?: error("Unable to open output stream")
                    }
                }.onSuccess {
                    onShowMessage("Saved backup file (.bak)")
                }.onFailure {
                    onShowMessage("Couldn't save backup: ${it.message}")
                }
            }
        }
    }

    val openBakLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val result = runCatching {
                    val fileName = resolveDisplayName(context, uri, "backup.bak")
                    val bytes = withContext(Dispatchers.IO) {
                        context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                            ?: error("Unable to read selected file")
                    }
                    PendingBackupFile(parseBackupBytes(bytes).getOrThrow(), fileName)
                }
                result.onSuccess { parsed ->
                    pendingRestore = parsed
                }.onFailure { err ->
                    onShowMessage("That backup file couldn't be read: ${err.message}")
                }
            }
        }
    }

    val openSpreadsheetLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val result = runCatching {
                    val fileName = resolveDisplayName(context, uri, "import.xlsx")
                    val bytes = withContext(Dispatchers.IO) {
                        context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                            ?: error("Unable to read selected spreadsheet")
                    }
                    fileName to bytes
                }
                result.onSuccess { (fileName, bytes) ->
                    onImportSpreadsheet(fileName, bytes)
                }.onFailure { err ->
                    onShowMessage("Couldn't open spreadsheet: ${err.message}")
                }
            }
        }
    }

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
                            text = "More",
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "Bank Sync, Backup, Reports & Theme",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                },
                actions = {
                    if (simpleFinState.isConnected) {
                        SimpleFinSyncIconButton(
                            isSyncing = isSimpleFinSyncing,
                            onSync = onSyncSimpleFin,
                            onCheckNewAccounts = onCheckNewSimpleFinAccounts
                        )
                    }
                }
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item(key = "section_chips", contentType = "filter_bar") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    DataHubSection.entries.forEach { section ->
                        FilterChip(
                            selected = selectedSection == section,
                            onClick = { selectedSection = section },
                            label = { Text(section.label, maxLines = 1, softWrap = false) }
                        )
                    }
                }
            }

            when (selectedSection) {
                DataHubSection.SYNC_IMPORT -> {
                    // 1. SimpleFIN Bank Sync
                    item(key = "card_simplefin", contentType = "feature_card") {
                        ExportFeatureCard(
                            icon = AppIcons.CloudSync,
                            title = "Bank Sync (SimpleFIN)",
                            description = if (simpleFinState.isConnected) {
                                "Connected directly from this device via SimpleFIN Bridge. Your login key is stored encrypted with Android Keystore."
                            } else {
                                "Sync checking, savings, investments, retirement, HSA, credit cards, and loans using a SimpleFIN Bridge Setup Token."
                            }
                        ) {
                            if (simpleFinState.isConnected) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    BadgeChip(
                                        text = "Connected",
                                        containerColor = finance.incomeContainer,
                                        contentColor = finance.income
                                    )
                                    val lastSync = simpleFinState.lastSyncEpochMillis
                                    if (lastSync != null && lastSync > 0L) {
                                        Text(
                                            text = "Synced ${formatEpochMillis(lastSync)}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Button(
                                        onClick = onSyncSimpleFin,
                                        enabled = !isSimpleFinSyncing,
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        if (isSimpleFinSyncing) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(16.dp),
                                                strokeWidth = 2.dp,
                                                color = MaterialTheme.colorScheme.onPrimary
                                            )
                                        } else {
                                            Icon(
                                                AppIcons.Sync,
                                                contentDescription = null,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                        Spacer(modifier = Modifier.width(6.dp))
                                        AutoSizeSingleLineText(
                                            text = "Sync Chosen",
                                            style = MaterialTheme.typography.labelLarge,
                                            minFontSize = 10.sp
                                        )
                                    }
                                    FilledTonalButton(
                                        onClick = onCheckNewSimpleFinAccounts,
                                        enabled = !isSimpleFinSyncing,
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(
                                            AppIcons.Add,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        AutoSizeSingleLineText(
                                            text = "Check New",
                                            style = MaterialTheme.typography.labelLarge,
                                            minFontSize = 10.sp
                                        )
                                    }
                                }

                                OutlinedButton(
                                    onClick = onDiscoverSimpleFin,
                                    enabled = !isSimpleFinSyncing,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Icon(
                                        AppIcons.AccountBalance,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Review All SimpleFIN Accounts", maxLines = 1, softWrap = false)
                                }

                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                                SwitchSettingRow(
                                    title = "Auto-mark bills & paychecks from bank activity",
                                    subtitle = "Automatically mark scheduled bills paid and paychecks received when a posted bank transaction matches (pending charges are ignored).",
                                    checked = simpleFinState.matchPostedTransactions,
                                    onCheckedChange = onSetSimpleFinMatchPosted
                                )

                                SwitchSettingRow(
                                    title = "Refresh balances daily",
                                    subtitle = "Automatically update connected account balances once a day in the background.",
                                    checked = simpleFinState.autoSyncDaily,
                                    onCheckedChange = onSetSimpleFinAutoSync
                                )

                                OutlinedButton(
                                    onClick = { showDisconnectSimpleFinDialog = true },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Icon(
                                        AppIcons.LinkOff,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Disconnect Bank Sync", maxLines = 1, softWrap = false)
                                }
                            } else {
                                Button(
                                    onClick = { showConnectSimpleFinDialog = true },
                                    enabled = !isSimpleFinSyncing,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    if (isSimpleFinSyncing) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(16.dp),
                                            strokeWidth = 2.dp,
                                            color = MaterialTheme.colorScheme.onPrimary
                                        )
                                    } else {
                                        Icon(
                                            AppIcons.CloudSync,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Connect SimpleFIN", maxLines = 1, softWrap = false)
                                }
                            }
                        }
                    }

                    // 2. Import External Spreadsheet
                    item(key = "card_import_spreadsheet", contentType = "feature_card") {
                        ExportFeatureCard(
                            icon = AppIcons.UploadFile,
                            title = "Import from Spreadsheet",
                            description = "Bring in bills, paychecks, accounts, credit cards, loans, 0% promos, or goals from Excel (.xlsx), Google Sheets, or CSV/TSV. You can review and edit every row before saving."
                        ) {
                            FilledTonalButton(
                                onClick = {
                                    openSpreadsheetLauncher.launch(
                                        arrayOf(
                                            ExportFileHelper.MIME_XLSX,
                                            ExportFileHelper.MIME_CSV,
                                            "text/tab-separated-values",
                                            "text/comma-separated-values",
                                            "text/plain",
                                            "*/*"
                                        )
                                    )
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(
                                    AppIcons.UploadFile,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                AutoSizeSingleLineText(
                                    text = "Choose Spreadsheet File",
                                    style = MaterialTheme.typography.labelLarge,
                                    minFontSize = 11.sp
                                )
                            }
                        }
                    }

                    // 3. .bak Backup & Restore
                    item(key = "card_backup_restore", contentType = "feature_card") {
                        val backupDescription = buildString {
                            append("Back up ")
                            append(Formatters.pluralize(itemCount, "bill & paycheck", "bills & paychecks"))
                            append(", ")
                            append(Formatters.pluralize(accountCount, "account"))
                            append(", ")
                            append(Formatters.pluralize(goalCount, "goal"))
                            append(", ")
                            append(Formatters.pluralize(debtCount, "card & loan", "cards & loans"))
                            if (promoCount > 0) {
                                append(", and ")
                                append(Formatters.pluralize(promoCount, "0% promo"))
                            }
                            append(". When restoring, you can merge changes or replace everything.")
                        }
                        ExportFeatureCard(
                            icon = AppIcons.Backup,
                            title = "Backup & Restore (.bak)",
                            description = backupDescription
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Button(
                                    onClick = {
                                        saveBakLauncher.launch("1337_budgeting_${LocalDate.now()}.bak")
                                    },
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(
                                        AppIcons.Download,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    AutoSizeSingleLineText(
                                        text = "Save Backup",
                                        style = MaterialTheme.typography.labelLarge,
                                        minFontSize = 10.sp
                                    )
                                }
                                FilledTonalButton(
                                    onClick = {
                                        scope.launch {
                                            runCatching {
                                                val bytes = buildBackupBytes()
                                                val uri = ExportFileHelper.writeTempExportFile(
                                                    context,
                                                    "1337_budgeting_${LocalDate.now()}.bak",
                                                    bytes
                                                )
                                                ExportFileHelper.shareFile(
                                                    context,
                                                    uri,
                                                    ExportFileHelper.MIME_BAK,
                                                    "Share 1337 Budgeting Backup"
                                                )
                                            }.onFailure {
                                                onShowMessage("Share failed: ${it.message}")
                                            }
                                        }
                                    },
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(
                                        AppIcons.Share,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    AutoSizeSingleLineText(
                                        text = "Share Backup",
                                        style = MaterialTheme.typography.labelLarge,
                                        minFontSize = 10.sp
                                    )
                                }
                            }

                            OutlinedButton(
                                onClick = { openBakLauncher.launch(arrayOf("*/*")) },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(
                                    AppIcons.Restore,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Restore Backup", maxLines = 1, softWrap = false)
                            }
                        }
                    }
                }

                DataHubSection.EXPORT -> {
                    item(key = "export_month_selector", contentType = "month_selector") {
                        Card(
                            shape = RoundedCornerShape(14.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                            ),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                                Text(
                                    text = "Report Month",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1
                                )
                                MonthSelectorBar(
                                    yearMonth = selectedMonth,
                                    onPrevious = onPreviousMonth,
                                    onNext = onNextMonth
                                )
                            }
                        }
                    }

                    // 1. Google Sheets / Excel Export
                    item(key = "card_export_spreadsheet", contentType = "feature_card") {
                        ExportFeatureCard(
                            icon = AppIcons.TableChart,
                            title = "Spreadsheet Export (Excel / Sheets)",
                            description = "Builds a 6-tab workbook with live formulas: Summary, Monthly Schedule, Paycheck Plan, Accounts & Goals, Bills & Rules, and Cards, Loans & 0% Promos — or a flat CSV."
                        ) {
                            Button(
                                onClick = {
                                    scope.launch {
                                        runCatching {
                                            val bytes = buildXlsxBytes(selectedMonth)
                                            val uri = ExportFileHelper.writeTempExportFile(
                                                context,
                                                "1337_budgeting_$selectedMonth.xlsx",
                                                bytes
                                            )
                                            ExportFileHelper.openInGoogleSheetsOrShare(
                                                context,
                                                uri,
                                                ExportFileHelper.MIME_XLSX
                                            )
                                        }.onFailure {
                                            onShowMessage("Export failed: ${it.message}")
                                        }
                                    }
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(
                                    AppIcons.Share,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                AutoSizeSingleLineText(
                                    text = "Open in Google Sheets (.xlsx)",
                                    style = MaterialTheme.typography.labelLarge,
                                    minFontSize = 10.5.sp
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                FilledTonalButton(
                                    onClick = { saveXlsxLauncher.launch("1337_budgeting_$selectedMonth.xlsx") },
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(
                                        AppIcons.Download,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    AutoSizeSingleLineText(
                                        text = "Save .xlsx",
                                        style = MaterialTheme.typography.labelLarge,
                                        minFontSize = 10.sp
                                    )
                                }
                                OutlinedButton(
                                    onClick = { saveCsvLauncher.launch("1337_budgeting_$selectedMonth.csv") },
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(
                                        AppIcons.Download,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    AutoSizeSingleLineText(
                                        text = "Save .csv",
                                        style = MaterialTheme.typography.labelLarge,
                                        minFontSize = 10.sp
                                    )
                                }
                            }
                        }
                    }

                    // 2. PDF Report with Calendar View
                    item(key = "card_export_pdf", contentType = "feature_card") {
                        ExportFeatureCard(
                            icon = AppIcons.PictureAsPdf,
                            title = "PDF Calendar Report",
                            description = "Page 1 is a printable landscape ${Formatters.formatYearMonth(selectedMonth)} calendar. Following pages include all accounts & net worth, your paycheck plan, savings goals, schedule, and cards & loans."
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Button(
                                    onClick = {
                                        scope.launch {
                                            runCatching {
                                                val bytes = buildPdfBytes(selectedMonth)
                                                val uri = ExportFileHelper.writeTempExportFile(
                                                    context,
                                                    "1337_budgeting_calendar_$selectedMonth.pdf",
                                                    bytes
                                                )
                                                ExportFileHelper.openOrSharePdf(context, uri)
                                            }.onFailure {
                                                onShowMessage("PDF export failed: ${it.message}")
                                            }
                                        }
                                    },
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(
                                        AppIcons.Share,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    AutoSizeSingleLineText(
                                        text = "Open / Share",
                                        style = MaterialTheme.typography.labelLarge,
                                        minFontSize = 10.sp
                                    )
                                }
                                FilledTonalButton(
                                    onClick = {
                                        savePdfLauncher.launch("1337_budgeting_calendar_$selectedMonth.pdf")
                                    },
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(
                                        AppIcons.Download,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    AutoSizeSingleLineText(
                                        text = "Save PDF",
                                        style = MaterialTheme.typography.labelLarge,
                                        minFontSize = 10.sp
                                    )
                                }
                            }
                        }
                    }
                }

                DataHubSection.SETTINGS -> {
                    // 1337 Budgeting brand summary card
                    item(key = "settings_brand_card", contentType = "brand_card") {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                            ),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                AppBrandIcon(size = 44.dp, shape = RoundedCornerShape(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "1337 Budgeting",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    val summaryLine = buildString {
                                        append(Formatters.pluralize(itemCount, "bill & paycheck", "bills & paychecks"))
                                        append(" • ")
                                        append(Formatters.pluralize(accountCount, "account"))
                                        append(" • ")
                                        append(Formatters.pluralize(goalCount, "goal"))
                                        append(" • ")
                                        append(Formatters.pluralize(debtCount, "card & loan", "cards & loans"))
                                        if (promoCount > 0) {
                                            append(" • ")
                                            append(Formatters.pluralize(promoCount, "0% promo"))
                                        }
                                    }
                                    Text(
                                        text = summaryLine,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 3,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }

                    // Appearance / OLED True Black selector
                    item(key = "settings_appearance", contentType = "feature_card") {
                        ExportFeatureCard(
                            icon = AppIcons.Contrast,
                            title = "Appearance & Theme",
                            description = "Choose OLED True Black (#000000) for maximum contrast and battery savings, Light mode, or follow your phone's system theme."
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                ThemeMode.entries.forEach { mode ->
                                    FilterChip(
                                        selected = themeMode == mode,
                                        onClick = { onSelectThemeMode(mode) },
                                        label = { Text(mode.label, maxLines = 1, softWrap = false) }
                                    )
                                }
                            }
                        }
                    }

                    // Paycheck Limit & Breathing Room
                    item(key = "settings_paycheck_cap", contentType = "feature_card") {
                        ExportFeatureCard(
                            icon = AppIcons.Tune,
                            title = "Paycheck Limit & Breathing Room",
                            description = "Control the maximum percentage of each paycheck suggested for bills, savings goals, and priority debt payoffs so you always keep a buffer."
                        ) {
                            PaycheckCapControlSection(
                                maxAllocationPercent = appSettings.maxPaycheckAllocationPercent,
                                surplusAllocationOrder = appSettings.surplusAllocationOrder,
                                onChangeMaxAllocationPercent = onSetMaxPaycheckAllocationPercent,
                                onChangeSurplusAllocationOrder = onSetSurplusAllocationOrder
                            )
                        }
                    }

                    // Local Bill & 0% Promo Reminders
                    item(key = "settings_reminders", contentType = "feature_card") {
                        ExportFeatureCard(
                            icon = AppIcons.Notifications,
                            title = "Reminders (Local Only)",
                            description = "Get on-device alerts for upcoming unpaid bills and expiring 0% special financing promos. Zero cloud servers."
                        ) {
                            SwitchSettingRow(
                                title = "Upcoming bill reminders",
                                subtitle = "Notify once daily when unpaid bills are coming due soon.",
                                checked = appSettings.billRemindersEnabled,
                                onCheckedChange = { enabled ->
                                    if (enabled) {
                                        requestNotificationPermissionAndRun("bills") {
                                            onSetBillRemindersEnabled(true)
                                        }
                                    } else {
                                        onSetBillRemindersEnabled(false)
                                    }
                                }
                            )

                            if (appSettings.billRemindersEnabled) {
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(
                                        text = "Remind me before due date",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        listOf(1, 2, 3, 7).forEach { days ->
                                            FilterChip(
                                                selected = appSettings.reminderDaysAhead == days,
                                                onClick = { onSetReminderDaysAhead(days) },
                                                label = {
                                                    Text(
                                                        text = Formatters.pluralize(days, "day"),
                                                        maxLines = 1,
                                                        softWrap = false
                                                    )
                                                }
                                            )
                                        }
                                    }
                                }
                            }

                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                            SwitchSettingRow(
                                title = "0% Promo expiration alerts",
                                subtitle = "Warn 30 days and 7 days before a 0% special financing deadline.",
                                checked = appSettings.promoRemindersEnabled,
                                onCheckedChange = { enabled ->
                                    if (enabled) {
                                        requestNotificationPermissionAndRun("promos") {
                                            onSetPromoRemindersEnabled(true)
                                        }
                                    } else {
                                        onSetPromoRemindersEnabled(false)
                                    }
                                }
                            )
                        }
                    }

                    // Device App Lock
                    item(key = "settings_app_lock", contentType = "feature_card") {
                        val keyguard = remember(context) {
                            context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
                        }
                        val isDeviceSecure = keyguard?.isDeviceSecure == true

                        ExportFeatureCard(
                            icon = AppIcons.Lock,
                            title = "Privacy & App Lock",
                            description = "Protect your balances and synced accounts with your phone's existing PIN, pattern, fingerprint, or face unlock."
                        ) {
                            SwitchSettingRow(
                                title = "Require device unlock on open",
                                subtitle = if (isDeviceSecure) {
                                    "Locks the app whenever you leave and return."
                                } else {
                                    "Set a screen lock in Android Settings first to enable App Lock."
                                },
                                checked = appSettings.appLockEnabled,
                                onCheckedChange = { enabled ->
                                    if (enabled && !isDeviceSecure) {
                                        onShowMessage("Set up a phone PIN, pattern, or biometric in Android Settings first")
                                    } else {
                                        onSetAppLockEnabled(enabled)
                                    }
                                }
                            )
                        }
                    }

                    // Transaction Storage & Pruning
                    item(key = "settings_storage", contentType = "feature_card") {
                        ExportFeatureCard(
                            icon = AppIcons.Storage,
                            title = "Transaction Storage",
                            description = "Currently storing ${Formatters.pluralize(totalTransactionCount, "transaction")} locally across all accounts and cards (SQLite WAL indexed for 100k+ rows). Cleaning up removes only old unmatched synced items — manual entries, matched bills, and account totals are never touched."
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = { confirmPruneDays = 365 },
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    AutoSizeSingleLineText(
                                        text = "Clean > 1 Year",
                                        style = MaterialTheme.typography.labelLarge,
                                        minFontSize = 10.sp
                                    )
                                }
                                OutlinedButton(
                                    onClick = { confirmPruneDays = 730 },
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    AutoSizeSingleLineText(
                                        text = "Clean > 2 Years",
                                        style = MaterialTheme.typography.labelLarge,
                                        minFontSize = 10.sp
                                    )
                                }
                            }
                        }
                    }

                    // About & GNU GPLv3 License footer card
                    item(key = "settings_about_license", contentType = "about_card") {
                        val githubUrl = stringResource(R.string.about_github_url)
                        val openLinkError = stringResource(R.string.about_open_link_error)
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                            ),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    AppBrandIcon(size = 36.dp, shape = RoundedCornerShape(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = stringResource(
                                                R.string.about_app_version,
                                                BuildConfig.VERSION_NAME
                                            ),
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            softWrap = false,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = stringResource(R.string.about_section_title),
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            softWrap = false,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                Text(
                                    text = stringResource(R.string.about_copyright_license),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                OutlinedButton(
                                    onClick = {
                                        runCatching { uriHandler.openUri(githubUrl) }
                                            .onFailure { onShowMessage(openLinkError) }
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Icon(
                                        AppIcons.Link,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    AutoSizeSingleLineText(
                                        text = stringResource(R.string.about_source_code_link),
                                        style = MaterialTheme.typography.labelLarge,
                                        minFontSize = 10.sp
                                    )
                                }
                            }
                        }
                    }
                }
            }

            item(key = "bottom_spacer", contentType = "spacer") { Spacer(modifier = Modifier.height(24.dp)) }
        }
    }

    confirmPruneDays?.let { days ->
        val label = if (days >= 730) "2 years" else "1 year"
        AlertDialog(
            onDismissRequest = { confirmPruneDays = null },
            title = { Text("Clean Up Old Synced Items?", fontWeight = FontWeight.Bold, maxLines = 2) },
            text = {
                Text("This permanently removes unmatched SimpleFIN items older than $label. Your account balances, manual entries, and items matched to bills/income are kept.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        onPruneOldTransactions(days)
                        confirmPruneDays = null
                    }
                ) {
                    Text("Clean Up", maxLines = 1, softWrap = false)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmPruneDays = null }) {
                    Text("Cancel", maxLines = 1, softWrap = false)
                }
            }
        )
    }

    // .bak Restore Mode Chooser: Full-width stacked actions so nothing clips at large font sizes
    pendingRestore?.let { pending ->
        val backup = pending.backup
        AlertDialog(
            onDismissRequest = { pendingRestore = null },
            title = {
                Text(
                    text = "Restore Backup",
                    fontWeight = FontWeight.Bold,
                    maxLines = 2
                )
            },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Found in \"${pending.fileName}\":",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text("• ${Formatters.pluralize(backup.budgetItems.size, "bill & paycheck", "bills & paychecks")}")
                    Text("• ${Formatters.pluralize(backup.bankAccounts.size, "account")}")
                    Text("• ${Formatters.pluralize(backup.savingsGoals.size, "savings goal")}")
                    Text(
                        "• ${Formatters.pluralize(backup.debts.size, "card & loan", "cards & loans")} & " +
                            Formatters.pluralize(backup.debtPromos.size, "0% promo")
                    )
                    Text("• ${Formatters.pluralize(backup.occurrences.size, "payment record")}")
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "You can review and merge entries into your current data (choosing how to handle any duplicates), or replace everything on this device.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Button(
                        onClick = {
                            onOpenBackupMergeReview(backup, pending.fileName)
                            pendingRestore = null
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Review & Merge with Current Data")
                    }
                    OutlinedButton(
                        onClick = {
                            confirmFullOverwrite = pending
                            pendingRestore = null
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Replace Everything on This Device")
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { pendingRestore = null }) {
                    Text("Cancel", maxLines = 1, softWrap = false)
                }
            }
        )
    }

    // Secondary confirmation for full wipe & replace
    confirmFullOverwrite?.let { pending ->
        val backup = pending.backup
        AlertDialog(
            onDismissRequest = { confirmFullOverwrite = null },
            title = { Text("Replace Everything?", fontWeight = FontWeight.Bold, maxLines = 2) },
            text = {
                Text(
                    "This will clear all current bills, accounts, goals, cards, loans, 0% promos, and payment history on this device and replace them with \"${pending.fileName}\"."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onConfirmRestoreBackup(backup)
                        confirmFullOverwrite = null
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    )
                ) {
                    Text("Replace Everything", maxLines = 1, softWrap = false)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmFullOverwrite = null }) {
                    Text("Cancel", maxLines = 1, softWrap = false)
                }
            }
        )
    }

    if (showConnectSimpleFinDialog) {
        SimpleFinConnectDialog(
            onDismiss = { showConnectSimpleFinDialog = false },
            onConnect = { tokenOrUrl, matchPosted, autoSyncDaily ->
                showConnectSimpleFinDialog = false
                onConnectSimpleFin(tokenOrUrl, matchPosted, autoSyncDaily)
            }
        )
    }

    if (showDisconnectSimpleFinDialog) {
        AlertDialog(
            onDismissRequest = { showDisconnectSimpleFinDialog = false },
            title = { Text("Disconnect Bank Sync?", fontWeight = FontWeight.Bold, maxLines = 2) },
            text = {
                Text("This removes your encrypted SimpleFIN connection from this device. Your existing accounts, cards, loans, and bills stay untouched.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        showDisconnectSimpleFinDialog = false
                        onDisconnectSimpleFin()
                    }
                ) {
                    Text("Disconnect", maxLines = 1, softWrap = false)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDisconnectSimpleFinDialog = false }) {
                    Text("Cancel", maxLines = 1, softWrap = false)
                }
            }
        )
    }
}

@Composable
private fun SimpleFinConnectDialog(
    onDismiss: () -> Unit,
    onConnect: (tokenOrUrl: String, matchPostedTransactions: Boolean, autoSyncDaily: Boolean) -> Unit
) {
    var tokenOrUrl by remember { mutableStateOf("") }
    // Off by default per user preference
    var matchPostedTransactions by remember { mutableStateOf(false) }
    var autoSyncDaily by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "Connect SimpleFIN Bridge",
                fontWeight = FontWeight.Bold,
                maxLines = 2
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "Paste a Setup Token from beta-bridge.simplefin.org (or an existing Access URL). Tokens are claimed once and stored encrypted on this device.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                OutlinedTextField(
                    value = tokenOrUrl,
                    onValueChange = { tokenOrUrl = it },
                    label = { Text("Setup Token or Access URL") },
                    placeholder = { Text("aHR0cHM6Ly9iZXRhLWJyaWRnZS5zaW1wbGVmaW4ub3Jn...") },
                    minLines = 2,
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth()
                )

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                SwitchSettingRow(
                    title = "Auto-mark bills & paychecks from bank activity",
                    subtitle = "Automatically mark scheduled bills paid and paychecks received when a matching posted transaction syncs (off by default; pending charges ignored).",
                    checked = matchPostedTransactions,
                    onCheckedChange = { matchPostedTransactions = it }
                )

                SwitchSettingRow(
                    title = "Refresh balances daily",
                    subtitle = "Update synced account balances automatically once per day in the background.",
                    checked = autoSyncDaily,
                    onCheckedChange = { autoSyncDaily = it }
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onConnect(tokenOrUrl.trim(), matchPostedTransactions, autoSyncDaily) },
                enabled = tokenOrUrl.isNotBlank()
            ) {
                Text("Connect", maxLines = 1, softWrap = false)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", maxLines = 1, softWrap = false)
            }
        }
    )
}

@Composable
private fun SwitchSettingRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange
        )
    }
}

@Composable
private fun ExportFeatureCard(
    icon: ImageVector,
    title: String,
    description: String,
    actions: @Composable () -> Unit
) {
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(24.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            actions()
        }
    }
}

private fun resolveDisplayName(context: Context, uri: Uri, fallback: String): String {
    runCatching {
        context.contentResolver.query(
            uri,
            arrayOf(OpenableColumns.DISPLAY_NAME),
            null,
            null,
            null
        )?.use { cursor ->
            if (cursor.moveToFirst()) {
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0) {
                    val name = cursor.getString(idx)
                    if (!name.isNullOrBlank()) return name
                }
            }
        }
    }
    return uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() } ?: fallback
}

private val syncTimeFormatter: DateTimeFormatter =
    DateTimeFormatter.ofPattern("MMM d, h:mm a").withZone(ZoneId.systemDefault())

private fun formatEpochMillis(epochMillis: Long): String =
    syncTimeFormatter.format(Instant.ofEpochMilli(epochMillis))
