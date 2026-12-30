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
import androidx.annotation.StringRes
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
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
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
import com.danielsapps.budget1337.export.PdfReportExporter
import com.danielsapps.budget1337.export.SpreadsheetExporter
import com.danielsapps.budget1337.export.SpreadsheetImporter
import com.danielsapps.budget1337.sync.SimpleFinConnectionState
import com.danielsapps.budget1337.ui.MonthlyExportData
import com.danielsapps.budget1337.ui.components.AppBrandIcon
import com.danielsapps.budget1337.ui.components.AutoSizeSingleLineText
import com.danielsapps.budget1337.ui.components.BadgeChip
import com.danielsapps.budget1337.ui.components.LanguagePickerDialog
import com.danielsapps.budget1337.ui.components.MonthSelectorBar
import com.danielsapps.budget1337.ui.components.PaycheckCapControlSection
import com.danielsapps.budget1337.ui.components.SimpleFinSyncIconButton
import com.danielsapps.budget1337.ui.i18n.AppLocaleManager
import com.danielsapps.budget1337.ui.i18n.LocalizedException
import com.danielsapps.budget1337.ui.i18n.UiText
import com.danielsapps.budget1337.ui.i18n.pluralString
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
import java.util.Locale

private enum class DataHubSection(@param:StringRes val labelRes: Int) {
    SYNC_IMPORT(R.string.more_tab_sync_backup),
    EXPORT(R.string.more_tab_reports),
    SETTINGS(R.string.more_tab_settings)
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
    prepareMonthlyExportData: suspend (YearMonth) -> MonthlyExportData,
    buildBackupBytes: suspend () -> ByteArray,
    parseBackupBytes: (ByteArray) -> Result<BudgetBackupFile>,
    onConfirmRestoreBackup: (BudgetBackupFile) -> Unit,
    onOpenBackupMergeReview: (BudgetBackupFile, String) -> Unit = { _, _ -> },
    onImportSpreadsheet: (String, ByteArray, Map<String, String>) -> Unit = { _, _, _ -> },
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
    onShowMessage: (UiText) -> Unit
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val configuration = LocalConfiguration.current
    val uriHandler = LocalUriHandler.current
    val scope = rememberCoroutineScope()
    val finance = LocalFinanceColors.current

    var selectedSection by rememberSaveable { mutableStateOf(DataHubSection.SYNC_IMPORT) }
    var pendingRestore by remember { mutableStateOf<PendingBackupFile?>(null) }
    var confirmFullOverwrite by remember { mutableStateOf<PendingBackupFile?>(null) }
    var showConnectSimpleFinDialog by remember { mutableStateOf(false) }
    var showDisconnectSimpleFinDialog by remember { mutableStateOf(false) }
    var showLanguagePickerDialog by remember { mutableStateOf(false) }
    var confirmPruneDays by remember { mutableStateOf<Int?>(null) }
    var pendingEnableReminderType by remember { mutableStateOf<String?>(null) }
    var selectedLanguageTag by remember(configuration) {
        mutableStateOf(AppLocaleManager.getSelectedLanguageTag(context))
    }

    fun errorUiText(err: Throwable): UiText = when (err) {
        is LocalizedException -> err.uiText
        else -> err.message?.takeIf { it.isNotBlank() }?.let { UiText.DynamicString(it) }
            ?: UiText.StringResource(R.string.msg_unknown_error)
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            when (pendingEnableReminderType) {
                "bills" -> onSetBillRemindersEnabled(true)
                "promos" -> onSetPromoRemindersEnabled(true)
            }
        } else {
            onShowMessage(UiText.StringResource(R.string.msg_notif_permission_denied))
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
                    val data = prepareMonthlyExportData(selectedMonth)
                    val bytes = withContext(Dispatchers.IO) {
                        SpreadsheetExporter.exportToXlsx(
                            yearMonth = selectedMonth,
                            occurrences = data.occurrences,
                            items = data.snapshot.budgetItems,
                            debts = data.snapshot.debts,
                            accounts = data.snapshot.bankAccounts,
                            paycheckPlan = data.paycheckPlan,
                            debtPromos = data.snapshot.debtPromos,
                            context = context
                        )
                    }
                    withContext(Dispatchers.IO) {
                        context.contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
                            ?: throw LocalizedException(
                                UiText.StringResource(R.string.msg_io_open_output_failed),
                                "Unable to open output stream"
                            )
                    }
                }.onSuccess {
                    onShowMessage(UiText.StringResource(R.string.msg_saved_xlsx))
                }.onFailure {
                    onShowMessage(UiText.StringResource(R.string.msg_save_xlsx_failed, listOf(errorUiText(it))))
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
                    val data = prepareMonthlyExportData(selectedMonth)
                    val bytes = withContext(Dispatchers.IO) {
                        SpreadsheetExporter.exportToCsv(
                            yearMonth = selectedMonth,
                            occurrences = data.occurrences,
                            debts = data.snapshot.debts,
                            accounts = data.snapshot.bankAccounts,
                            paycheckPlan = data.paycheckPlan,
                            debtPromos = data.snapshot.debtPromos,
                            items = data.snapshot.budgetItems,
                            context = context
                        )
                    }
                    withContext(Dispatchers.IO) {
                        context.contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
                            ?: throw LocalizedException(
                                UiText.StringResource(R.string.msg_io_open_output_failed),
                                "Unable to open output stream"
                            )
                    }
                }.onSuccess {
                    onShowMessage(UiText.StringResource(R.string.msg_saved_csv))
                }.onFailure {
                    onShowMessage(UiText.StringResource(R.string.msg_save_csv_failed, listOf(errorUiText(it))))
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
                    val data = prepareMonthlyExportData(selectedMonth)
                    val bytes = withContext(Dispatchers.IO) {
                        PdfReportExporter.exportMonthlyPdf(
                            yearMonth = selectedMonth,
                            occurrences = data.occurrences,
                            items = data.snapshot.budgetItems,
                            debts = data.snapshot.debts,
                            accounts = data.snapshot.bankAccounts,
                            paycheckPlan = data.paycheckPlan,
                            debtPromos = data.snapshot.debtPromos,
                            context = context
                        )
                    }
                    withContext(Dispatchers.IO) {
                        context.contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
                            ?: throw LocalizedException(
                                UiText.StringResource(R.string.msg_io_open_output_failed),
                                "Unable to open output stream"
                            )
                    }
                }.onSuccess {
                    onShowMessage(UiText.StringResource(R.string.msg_saved_pdf))
                }.onFailure {
                    onShowMessage(UiText.StringResource(R.string.msg_save_pdf_failed, listOf(errorUiText(it))))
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
                            ?: throw LocalizedException(
                                UiText.StringResource(R.string.msg_io_open_output_failed),
                                "Unable to open output stream"
                            )
                    }
                }.onSuccess {
                    onShowMessage(UiText.StringResource(R.string.msg_saved_bak))
                }.onFailure {
                    onShowMessage(UiText.StringResource(R.string.msg_save_bak_failed, listOf(errorUiText(it))))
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
                            ?: throw LocalizedException(
                                UiText.StringResource(R.string.msg_io_read_file_failed),
                                "Unable to read selected file"
                            )
                    }
                    PendingBackupFile(parseBackupBytes(bytes).getOrThrow(), fileName)
                }
                result.onSuccess { parsed ->
                    pendingRestore = parsed
                }.onFailure { err ->
                    onShowMessage(UiText.StringResource(R.string.msg_open_bak_failed, listOf(errorUiText(err))))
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
                    val (bytes, aliases) = withContext(Dispatchers.IO) {
                        val readBytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                            ?: throw LocalizedException(
                                UiText.StringResource(R.string.msg_io_read_spreadsheet_failed),
                                "Unable to read selected spreadsheet"
                            )
                        val aliasMap = SpreadsheetImporter.buildLocalizedAliases(context)
                        readBytes to aliasMap
                    }
                    Triple(fileName, bytes, aliases)
                }
                result.onSuccess { (fileName, bytes, aliases) ->
                    onImportSpreadsheet(fileName, bytes, aliases)
                }.onFailure { err ->
                    onShowMessage(UiText.StringResource(R.string.msg_open_spreadsheet_failed, listOf(errorUiText(err))))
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
                            text = stringResource(R.string.nav_more),
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = stringResource(R.string.more_subtitle),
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
                            label = { Text(stringResource(section.labelRes), maxLines = 1, softWrap = false) }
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
                            title = stringResource(R.string.simplefin_card_title),
                            description = stringResource(
                                if (simpleFinState.isConnected) {
                                    R.string.simplefin_card_desc_connected
                                } else {
                                    R.string.simplefin_card_desc_disconnected
                                }
                            )
                        ) {
                            if (simpleFinState.isConnected) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    BadgeChip(
                                        text = stringResource(R.string.label_connected),
                                        containerColor = finance.incomeContainer,
                                        contentColor = finance.income
                                    )
                                    val lastSync = simpleFinState.lastSyncEpochMillis
                                    if (lastSync != null && lastSync > 0L) {
                                        Text(
                                            text = stringResource(R.string.simplefin_synced_at, formatEpochMillis(lastSync)),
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
                                            text = stringResource(R.string.simplefin_action_sync_chosen),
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
                                            text = stringResource(R.string.simplefin_action_check_new),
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
                                    Text(stringResource(R.string.simplefin_action_review_all), maxLines = 1, softWrap = false)
                                }

                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                                SwitchSettingRow(
                                    title = stringResource(R.string.simplefin_match_title),
                                    subtitle = stringResource(R.string.simplefin_match_desc),
                                    checked = simpleFinState.matchPostedTransactions,
                                    onCheckedChange = onSetSimpleFinMatchPosted
                                )

                                SwitchSettingRow(
                                    title = stringResource(R.string.simplefin_auto_sync_title),
                                    subtitle = stringResource(R.string.simplefin_auto_sync_desc),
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
                                    Text(stringResource(R.string.simplefin_action_disconnect), maxLines = 1, softWrap = false)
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
                                    Text(stringResource(R.string.simplefin_action_connect), maxLines = 1, softWrap = false)
                                }
                            }
                        }
                    }

                    // 2. Import External Spreadsheet
                    item(key = "card_import_spreadsheet", contentType = "feature_card") {
                        ExportFeatureCard(
                            icon = AppIcons.UploadFile,
                            title = stringResource(R.string.import_card_title),
                            description = stringResource(R.string.import_card_desc)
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
                                    text = stringResource(R.string.import_choose_spreadsheet),
                                    style = MaterialTheme.typography.labelLarge,
                                    minFontSize = 11.sp
                                )
                            }
                        }
                    }

                    // 3. .bak Backup & Restore
                    item(key = "card_backup_restore", contentType = "feature_card") {
                        val itemsStr = pluralString(itemCount, R.string.count_bill_paycheck_one, R.string.count_bill_paycheck_other)
                        val acctsStr = pluralString(accountCount, R.string.count_account_one, R.string.count_account_other)
                        val goalsStr = pluralString(goalCount, R.string.count_goal_one, R.string.count_goal_other)
                        val debtsStr = pluralString(debtCount, R.string.count_card_loan_one, R.string.count_card_loan_other)
                        val backupDescription = if (promoCount > 0) {
                            val promosStr = pluralString(promoCount, R.string.count_promo_one, R.string.count_promo_other)
                            stringResource(R.string.backup_desc_with_promos, itemsStr, acctsStr, goalsStr, debtsStr, promosStr)
                        } else {
                            stringResource(R.string.backup_desc_without_promos, itemsStr, acctsStr, goalsStr, debtsStr)
                        }
                        ExportFeatureCard(
                            icon = AppIcons.Backup,
                            title = stringResource(R.string.backup_card_title),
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
                                        text = stringResource(R.string.backup_action_save),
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
                                                    resources.getString(R.string.backup_chooser_share)
                                                )
                                            }.onFailure {
                                                onShowMessage(UiText.StringResource(R.string.msg_share_failed, listOf(errorUiText(it))))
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
                                        text = stringResource(R.string.backup_action_share),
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
                                Text(stringResource(R.string.backup_action_restore), maxLines = 1, softWrap = false)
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
                                    text = stringResource(R.string.reports_month_label),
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
                            title = stringResource(R.string.reports_spreadsheet_title),
                            description = stringResource(R.string.reports_spreadsheet_desc)
                        ) {
                            Button(
                                onClick = {
                                    scope.launch {
                                        runCatching {
                                            val data = prepareMonthlyExportData(selectedMonth)
                                            val bytes = withContext(Dispatchers.IO) {
                                                SpreadsheetExporter.exportToXlsx(
                                                    yearMonth = selectedMonth,
                                                    occurrences = data.occurrences,
                                                    items = data.snapshot.budgetItems,
                                                    debts = data.snapshot.debts,
                                                    accounts = data.snapshot.bankAccounts,
                                                    paycheckPlan = data.paycheckPlan,
                                                    debtPromos = data.snapshot.debtPromos,
                                                    context = context
                                                )
                                            }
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
                                            onShowMessage(UiText.StringResource(R.string.msg_export_failed, listOf(errorUiText(it))))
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
                                    text = stringResource(R.string.reports_open_sheets),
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
                                        text = stringResource(R.string.reports_save_xlsx),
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
                                        text = stringResource(R.string.reports_save_csv),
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
                            title = stringResource(R.string.reports_pdf_title),
                            description = stringResource(R.string.reports_pdf_desc, Formatters.formatYearMonth(selectedMonth))
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Button(
                                    onClick = {
                                        scope.launch {
                                            runCatching {
                                                val data = prepareMonthlyExportData(selectedMonth)
                                                val bytes = withContext(Dispatchers.IO) {
                                                    PdfReportExporter.exportMonthlyPdf(
                                                        yearMonth = selectedMonth,
                                                        occurrences = data.occurrences,
                                                        items = data.snapshot.budgetItems,
                                                        debts = data.snapshot.debts,
                                                        accounts = data.snapshot.bankAccounts,
                                                        paycheckPlan = data.paycheckPlan,
                                                        debtPromos = data.snapshot.debtPromos,
                                                        context = context
                                                    )
                                                }
                                                val uri = ExportFileHelper.writeTempExportFile(
                                                    context,
                                                    "1337_budgeting_calendar_$selectedMonth.pdf",
                                                    bytes
                                                )
                                                ExportFileHelper.openOrSharePdf(context, uri)
                                            }.onFailure {
                                                onShowMessage(UiText.StringResource(R.string.msg_pdf_export_failed, listOf(errorUiText(it))))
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
                                        text = stringResource(R.string.reports_open_share),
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
                                        text = stringResource(R.string.reports_save_pdf),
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
                                        text = stringResource(R.string.app_name),
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    val itemsStr = pluralString(itemCount, R.string.count_bill_paycheck_one, R.string.count_bill_paycheck_other)
                                    val acctsStr = pluralString(accountCount, R.string.count_account_one, R.string.count_account_other)
                                    val goalsStr = pluralString(goalCount, R.string.count_goal_one, R.string.count_goal_other)
                                    val debtsStr = pluralString(debtCount, R.string.count_card_loan_one, R.string.count_card_loan_other)
                                    val promosStr = if (promoCount > 0) {
                                        pluralString(promoCount, R.string.count_promo_one, R.string.count_promo_other)
                                    } else null
                                    val summaryLine = buildList {
                                        add(itemsStr)
                                        add(acctsStr)
                                        add(goalsStr)
                                        add(debtsStr)
                                        if (promosStr != null) add(promosStr)
                                    }.joinToString(" • ")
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
                            title = stringResource(R.string.settings_appearance_title),
                            description = stringResource(R.string.settings_appearance_desc)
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
                                        label = { Text(mode.localizedName(), maxLines = 1, softWrap = false) }
                                    )
                                }
                            }
                        }
                    }

                    // Language Picker
                    item(key = "settings_language", contentType = "feature_card") {
                        val displayLocale = configuration.locales[0] ?: Locale.ROOT
                        val activeLang = AppLocaleManager.findLanguage(selectedLanguageTag)
                        val activeLangLabel = activeLang?.let {
                            AppLocaleManager.formatPickerDisplayName(it, displayLocale)
                        } ?: stringResource(R.string.language_system_default)
                        ExportFeatureCard(
                            icon = AppIcons.Language,
                            title = stringResource(R.string.settings_language_title),
                            description = stringResource(R.string.settings_language_desc)
                        ) {
                            OutlinedButton(
                                onClick = { showLanguagePickerDialog = true },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(
                                    AppIcons.Language,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                AutoSizeSingleLineText(
                                    text = activeLangLabel,
                                    style = MaterialTheme.typography.labelLarge,
                                    minFontSize = 10.sp
                                )
                            }
                        }
                    }

                    // Paycheck Limit & Breathing Room
                    item(key = "settings_paycheck_cap", contentType = "feature_card") {
                        ExportFeatureCard(
                            icon = AppIcons.Tune,
                            title = stringResource(R.string.settings_paycheck_cap_title),
                            description = stringResource(R.string.settings_paycheck_cap_desc)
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
                            title = stringResource(R.string.settings_reminders_title),
                            description = stringResource(R.string.settings_reminders_desc)
                        ) {
                            SwitchSettingRow(
                                title = stringResource(R.string.settings_bill_reminders_title),
                                subtitle = stringResource(R.string.settings_bill_reminders_desc),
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
                                        text = stringResource(R.string.settings_remind_days_label),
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
                                                        text = pluralString(days, R.string.count_day_one, R.string.count_day_other),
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
                                title = stringResource(R.string.settings_promo_reminders_title),
                                subtitle = stringResource(R.string.settings_promo_reminders_desc),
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
                            title = stringResource(R.string.settings_app_lock_title),
                            description = stringResource(R.string.settings_app_lock_desc)
                        ) {
                            SwitchSettingRow(
                                title = stringResource(R.string.settings_app_lock_toggle_title),
                                subtitle = stringResource(
                                    if (isDeviceSecure) {
                                        R.string.settings_app_lock_toggle_on
                                    } else {
                                        R.string.settings_app_lock_toggle_off
                                    }
                                ),
                                checked = appSettings.appLockEnabled,
                                onCheckedChange = { enabled ->
                                    if (enabled && !isDeviceSecure) {
                                        onShowMessage(UiText.StringResource(R.string.msg_setup_screen_lock_first))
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
                            title = stringResource(R.string.settings_storage_title),
                            description = stringResource(
                                R.string.settings_storage_desc,
                                pluralString(totalTransactionCount, R.string.count_transaction_one, R.string.count_transaction_other)
                            )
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
                                        text = stringResource(R.string.settings_clean_1y),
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
                                        text = stringResource(R.string.settings_clean_2y),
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
                                            .onFailure { onShowMessage(UiText.StringResource(R.string.about_open_link_error)) }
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

    if (showLanguagePickerDialog) {
        LanguagePickerDialog(
            currentTag = selectedLanguageTag,
            onSelectLanguage = { newTag ->
                selectedLanguageTag = newTag
                AppLocaleManager.setSelectedLanguageTag(context, newTag)
            },
            onDismiss = { showLanguagePickerDialog = false }
        )
    }

    confirmPruneDays?.let { days ->
        val label = stringResource(if (days >= 730) R.string.settings_clean_2y_label else R.string.settings_clean_1y_label)
        AlertDialog(
            onDismissRequest = { confirmPruneDays = null },
            title = { Text(stringResource(R.string.settings_clean_title), fontWeight = FontWeight.Bold, maxLines = 2) },
            text = {
                Text(stringResource(R.string.settings_clean_msg, label))
            },
            confirmButton = {
                Button(
                    onClick = {
                        onPruneOldTransactions(days)
                        confirmPruneDays = null
                    }
                ) {
                    Text(stringResource(R.string.action_clean_up), maxLines = 1, softWrap = false)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmPruneDays = null }) {
                    Text(stringResource(R.string.action_cancel), maxLines = 1, softWrap = false)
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
                    text = stringResource(R.string.backup_restore_title),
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
                        text = stringResource(R.string.backup_found_in, pending.fileName),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(stringResource(R.string.backup_found_line, pluralString(backup.budgetItems.size, R.string.count_bill_paycheck_one, R.string.count_bill_paycheck_other)))
                    Text(stringResource(R.string.backup_found_line, pluralString(backup.bankAccounts.size, R.string.count_account_one, R.string.count_account_other)))
                    Text(stringResource(R.string.backup_found_line, pluralString(backup.savingsGoals.size, R.string.count_savings_goal_one, R.string.count_savings_goal_other)))
                    Text(
                        stringResource(
                            R.string.backup_found_debts_promos,
                            pluralString(backup.debts.size, R.string.count_card_loan_one, R.string.count_card_loan_other),
                            pluralString(backup.debtPromos.size, R.string.count_promo_one, R.string.count_promo_other)
                        )
                    )
                    Text(stringResource(R.string.backup_found_line, pluralString(backup.occurrences.size, R.string.count_payment_record_one, R.string.count_payment_record_other)))
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = stringResource(R.string.backup_restore_hint),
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
                        Text(stringResource(R.string.backup_action_review_merge))
                    }
                    OutlinedButton(
                        onClick = {
                            confirmFullOverwrite = pending
                            pendingRestore = null
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(stringResource(R.string.backup_action_replace_all))
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { pendingRestore = null }) {
                    Text(stringResource(R.string.action_cancel), maxLines = 1, softWrap = false)
                }
            }
        )
    }

    // Secondary confirmation for full wipe & replace
    confirmFullOverwrite?.let { pending ->
        val backup = pending.backup
        AlertDialog(
            onDismissRequest = { confirmFullOverwrite = null },
            title = { Text(stringResource(R.string.backup_confirm_replace_title), fontWeight = FontWeight.Bold, maxLines = 2) },
            text = {
                Text(stringResource(R.string.backup_confirm_replace_msg, pending.fileName))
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
                    Text(stringResource(R.string.backup_action_replace_confirm), maxLines = 1, softWrap = false)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmFullOverwrite = null }) {
                    Text(stringResource(R.string.action_cancel), maxLines = 1, softWrap = false)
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
            title = { Text(stringResource(R.string.simplefin_disconnect_title), fontWeight = FontWeight.Bold, maxLines = 2) },
            text = {
                Text(stringResource(R.string.simplefin_disconnect_msg))
            },
            confirmButton = {
                Button(
                    onClick = {
                        showDisconnectSimpleFinDialog = false
                        onDisconnectSimpleFin()
                    }
                ) {
                    Text(stringResource(R.string.action_disconnect), maxLines = 1, softWrap = false)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDisconnectSimpleFinDialog = false }) {
                    Text(stringResource(R.string.action_cancel), maxLines = 1, softWrap = false)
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
                text = stringResource(R.string.simplefin_connect_dialog_title),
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
                    text = stringResource(R.string.simplefin_connect_dialog_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                OutlinedTextField(
                    value = tokenOrUrl,
                    onValueChange = { tokenOrUrl = it },
                    label = { Text(stringResource(R.string.simplefin_token_label)) },
                    placeholder = { Text(stringResource(R.string.placeholder_simplefin_token)) },
                    minLines = 2,
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth()
                )

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                SwitchSettingRow(
                    title = stringResource(R.string.simplefin_match_title),
                    subtitle = stringResource(R.string.simplefin_connect_match_desc),
                    checked = matchPostedTransactions,
                    onCheckedChange = { matchPostedTransactions = it }
                )

                SwitchSettingRow(
                    title = stringResource(R.string.simplefin_auto_sync_title),
                    subtitle = stringResource(R.string.simplefin_connect_auto_sync_desc),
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
                Text(stringResource(R.string.action_connect), maxLines = 1, softWrap = false)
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

private fun formatEpochMillis(epochMillis: Long): String {
    val formatter = DateTimeFormatter.ofPattern("MMM d, h:mm a", Locale.getDefault())
        .withZone(ZoneId.systemDefault())
    return formatter.format(Instant.ofEpochMilli(epochMillis))
}
