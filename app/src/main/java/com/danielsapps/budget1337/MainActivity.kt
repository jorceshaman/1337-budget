package com.danielsapps.budget1337

import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import android.graphics.Color
import android.os.Bundle
import androidx.annotation.StringRes
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteDefaults
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.danielsapps.budget1337.data.local.BudgetItemEntity
import com.danielsapps.budget1337.ui.BudgetViewModel
import com.danielsapps.budget1337.ui.i18n.AppLocaleManager
import com.danielsapps.budget1337.ui.i18n.UiText
import com.danielsapps.budget1337.ui.components.AppBrandIcon
import com.danielsapps.budget1337.ui.components.AutoSizeSingleLineText
import com.danielsapps.budget1337.ui.components.ImportReviewDialog
import com.danielsapps.budget1337.ui.screens.AccountsGoalsScreen
import com.danielsapps.budget1337.ui.screens.AddEditBudgetItemDialog
import com.danielsapps.budget1337.ui.screens.BillsAndDebtsScreen
import com.danielsapps.budget1337.ui.screens.ExportBackupScreen
import com.danielsapps.budget1337.ui.screens.OverviewCalendarScreen
import com.danielsapps.budget1337.ui.theme.AppIcons
import com.danielsapps.budget1337.ui.theme.AppPreferences
import com.danielsapps.budget1337.ui.theme.ThemeMode
import com.danielsapps.budget1337.ui.theme._1337BudgetTheme
import com.danielsapps.budget1337.ui.theme.isDarkForThemeMode
import java.time.LocalDate

class MainActivity : ComponentActivity() {
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLocaleManager.wrapContext(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            var themeMode by remember {
                mutableStateOf(AppPreferences.loadThemeMode(this))
            }
            val useDark = isDarkForThemeMode(themeMode)

            LaunchedEffect(useDark) {
                if (useDark) {
                    enableEdgeToEdge(
                        statusBarStyle = SystemBarStyle.dark(Color.BLACK),
                        navigationBarStyle = SystemBarStyle.dark(Color.BLACK)
                    )
                } else {
                    enableEdgeToEdge(
                        statusBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
                        navigationBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                    )
                }
            }

            _1337BudgetTheme(themeMode = themeMode) {
                Budget1337App(
                    themeMode = themeMode,
                    onSelectThemeMode = { newMode ->
                        themeMode = newMode
                        AppPreferences.saveThemeMode(this, newMode)
                    }
                )
            }
        }
    }
}

enum class AppDestinations(
    val label: String,
    @param:StringRes val labelRes: Int,
    val icon: ImageVector
) {
    CALENDAR("Calendar", R.string.nav_calendar, AppIcons.CalendarMonth),
    BILLS_AND_DEBTS("Bills & Debts", R.string.nav_bills_and_debts, AppIcons.ReceiptLong),
    ACCOUNTS("Accounts", R.string.nav_accounts, AppIcons.AccountBalanceWallet),
    MORE("More", R.string.nav_more, AppIcons.Tune);

    @Composable
    fun localizedName(): String = stringResource(labelRes)
}

@Composable
fun Budget1337App(
    themeMode: ThemeMode,
    onSelectThemeMode: (ThemeMode) -> Unit
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val app = context.applicationContext as BudgetApplication
    val viewModel: BudgetViewModel = viewModel(
        factory = BudgetViewModel.Factory(app.repository, app.simpleFinCredentialStore, app.appPreferencesStore)
    )
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    var currentDestination by rememberSaveable { mutableStateOf(AppDestinations.CALENDAR) }
    val snackbarHostState = remember { SnackbarHostState() }

    var showItemDialog by remember { mutableStateOf(value = false) }
    var editingItem by remember { mutableStateOf<BudgetItemEntity?>(null) }
    var prefilledDate by remember { mutableStateOf<LocalDate?>(null) }
    var preLinkedDebtId by remember { mutableStateOf<Long?>(null) }

    // --- Optional Device App Lock (uses Android's native PIN/Pattern/Biometric credential prompt) ---
    val initiallyLocked = remember { AppPreferences.load(app).appLockEnabled }
    var isUnlocked by rememberSaveable { mutableStateOf(!initiallyLocked) }
    var awaitingCredentialResult by remember { mutableStateOf(false) }

    val credentialLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        awaitingCredentialResult = false
        if (result.resultCode == Activity.RESULT_OK) {
            isUnlocked = true
        }
    }

    @Suppress("DEPRECATION")
    fun launchDeviceUnlock() {
        val km = context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
        if (km == null || !km.isDeviceSecure) {
            isUnlocked = true
            return
        }
        val intent = km.createConfirmDeviceCredentialIntent(
            resources.getString(R.string.app_lock_prompt_title),
            resources.getString(R.string.app_lock_prompt_subtitle)
        )
        if (intent == null) {
            isUnlocked = true
            return
        }
        awaitingCredentialResult = true
        credentialLauncher.launch(intent)
    }

    LaunchedEffect(uiState.appSettings.appLockEnabled) {
        if (!uiState.appSettings.appLockEnabled) {
            isUnlocked = true
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, uiState.appSettings.appLockEnabled) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP && uiState.appSettings.appLockEnabled && !awaitingCredentialResult) {
                isUnlocked = false
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(uiState.appSettings.appLockEnabled, isUnlocked) {
        if (uiState.appSettings.appLockEnabled && !isUnlocked && !awaitingCredentialResult) {
            launchDeviceUnlock()
        }
    }

    val cycleThemeMode = {
        val entries = ThemeMode.entries
        val next = entries[(entries.indexOf(themeMode) + 1) % entries.size]
        onSelectThemeMode(next)
        viewModel.showMessage(
            UiText.StringResource(
                R.string.msg_theme_changed,
                listOf(UiText.StringResource(next.labelRes))
            )
        )
    }

    LaunchedEffect(uiState.snackbarMessage) {
        val msg = uiState.snackbarMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg.asString(context))
        viewModel.clearMessage()
    }

    Box(modifier = Modifier.fillMaxSize()) {
        NavigationSuiteScaffold(
            navigationSuiteColors = NavigationSuiteDefaults.colors(
                navigationBarContainerColor = MaterialTheme.colorScheme.background,
                navigationRailContainerColor = MaterialTheme.colorScheme.background,
                navigationDrawerContainerColor = MaterialTheme.colorScheme.background
            ),
            containerColor = MaterialTheme.colorScheme.background,
            navigationSuiteItems = {
                AppDestinations.entries.forEach { dest ->
                    item(
                        icon = { Icon(dest.icon, contentDescription = dest.localizedName()) },
                        label = {
                            AutoSizeSingleLineText(
                                text = dest.localizedName(),
                                style = MaterialTheme.typography.labelMedium,
                                minFontSize = 9.sp
                            )
                        },
                        selected = dest == currentDestination,
                        onClick = { currentDestination = dest }
                    )
                }
            }
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                when (currentDestination) {
                    AppDestinations.CALENDAR -> OverviewCalendarScreen(
                        uiState = uiState,
                        themeMode = themeMode,
                        onCycleThemeMode = cycleThemeMode,
                        onPreviousMonth = viewModel::previousMonth,
                        onNextMonth = viewModel::nextMonth,
                        onJumpToday = viewModel::jumpToCurrentMonth,
                        onSelectDate = viewModel::selectDate,
                        onToggleCompleted = viewModel::toggleOccurrenceCompleted,
                        onUpdateOccurrence = viewModel::updateOccurrence,
                        onToggleGoalSaved = viewModel::togglePaycheckGoalSaved,
                        onTogglePriorityDebtPaid = viewModel::togglePaycheckPriorityDebtPaid,
                        onChangeMaxPaycheckAllocationPercent = viewModel::setMaxPaycheckAllocationPercent,
                        onChangeSurplusAllocationOrder = viewModel::setSurplusAllocationOrder,
                        onDelayOccurrenceToNextPaycheck = viewModel::delayOccurrenceToNextPaycheck,
                        onDelayOccurrenceToPaycheck = viewModel::delayOccurrenceToPaycheck,
                        onDelayAllPastDueToNextPaycheck = viewModel::delayAllPastDueToNextPaycheck,
                        onResetOccurrenceSchedule = viewModel::resetOccurrenceSchedule,
                        upcomingPaycheckTargets = viewModel::upcomingPaycheckTargets,
                        onAddItemClick = { date ->
                            editingItem = null
                            prefilledDate = date
                            preLinkedDebtId = null
                            showItemDialog = true
                        },
                        onSetOccurrenceSkipped = viewModel::setOccurrenceSkipped,
                        onEditBudgetItem = { item ->
                            editingItem = item
                            prefilledDate = null
                            preLinkedDebtId = null
                            showItemDialog = true
                        },
                        onSyncSimpleFin = viewModel::syncSimpleFinNow,
                        onCheckNewSimpleFinAccounts = viewModel::checkForNewSimpleFinAccounts,
                        onOpenAccountsTab = { currentDestination = AppDestinations.ACCOUNTS }
                    )

                    AppDestinations.BILLS_AND_DEBTS -> BillsAndDebtsScreen(
                        items = uiState.allItems,
                        debts = uiState.debts,
                        accounts = uiState.bankAccounts,
                        debtPromos = uiState.debtPromos,
                        debtBreakdowns = uiState.debtBreakdowns,
                        debtTransactionCounts = uiState.debtTransactionCounts,
                        allOccurrences = uiState.allOccurrences,
                        monthlyIncomeCents = uiState.totalIncomeCents,
                        monthlyExpenseCents = uiState.totalExpenseCents,
                        totalDebtBalanceCents = uiState.totalDebtBalanceCents,
                        totalMonthlyInterestCents = uiState.totalMonthlyInterestCents,
                        themeMode = themeMode,
                        onCycleThemeMode = cycleThemeMode,
                        onAddBudgetItem = {
                            editingItem = null
                            prefilledDate = null
                            preLinkedDebtId = null
                            showItemDialog = true
                        },
                        onEditBudgetItem = { item ->
                            editingItem = item
                            prefilledDate = null
                            preLinkedDebtId = null
                            showItemDialog = true
                        },
                        onDeleteBudgetItem = viewModel::deleteBudgetItem,
                        onSaveBudgetItem = { viewModel.saveBudgetItem(it) },
                        onSaveDebt = { viewModel.saveDebt(it) },
                        onDeleteDebt = viewModel::deleteDebt,
                        onRecordManualPayment = viewModel::recordManualDebtPayment,
                        onApplyMonthlyInterestNow = viewModel::applyMonthlyInterestNow,
                        onUpdateLinkedPaymentAmount = viewModel::updateLinkedPaymentAmount,
                        onCreateLinkedRecurringPayment = { debt ->
                            editingItem = null
                            prefilledDate = null
                            preLinkedDebtId = debt.id
                            showItemDialog = true
                        },
                        onSaveDebtPromo = viewModel::saveDebtPromo,
                        onDeleteDebtPromo = viewModel::deleteDebtPromo,
                        onRecordPromoPayment = viewModel::recordPromoPayment,
                        onToggleBudgetItemActive = viewModel::toggleBudgetItemActive,
                        onSaveAccount = { viewModel.saveBankAccount(it) },
                        onRecordManualCharge = viewModel::recordManualDebtCharge,
                        onLoadDebtItemsPage = viewModel::loadDebtTransactionsPage,
                        onLoadRecentDebtTransactions = { debtId -> viewModel.loadRecentDebtTransactions(debtId) },
                        onConvertDebtToAccount = { debt, accType, isDef, nameOvr, balOvr, notesOvr ->
                            viewModel.convertDebtToBankAccount(debt, accType, isDef, nameOvr, balOvr, notesOvr)
                        },
                        onAddRecurringFromSelectedItems = viewModel::startRecurringFromSelectedItems,
                        onMatchTransactionToOccurrence = { extId, amt, txDate, item, schedDate, onDone ->
                            viewModel.matchTransactionToOccurrence(extId, amt, txDate, item, schedDate, onDone)
                        },
                        onUnmatchTransaction = { extId, onDone -> viewModel.unmatchTransaction(extId, onDone) },
                        onUndoDebtTransaction = { txId, onDone -> viewModel.undoDebtTransaction(txId, onDone) },
                        onToggleDebtPriority = viewModel::toggleDebtPriority,
                        onMoveDebtPriority = viewModel::moveDebtPriority,
                        simpleFinConnected = uiState.simpleFinState.isConnected,
                        isSimpleFinSyncing = uiState.isSimpleFinSyncing,
                        onSyncSimpleFin = viewModel::syncSimpleFinNow,
                        onCheckNewSimpleFinAccounts = viewModel::checkForNewSimpleFinAccounts,
                        onFetchRemoteSimpleFin = viewModel::fetchSimpleFinCandidatesForLinking,
                        onMergeLocalWithExistingSimpleFin = viewModel::mergeLocalWithExistingSimpleFin,
                        onLinkLocalWithRemoteSimpleFin = viewModel::linkLocalWithRemoteSimpleFin
                    )

                    AppDestinations.ACCOUNTS -> AccountsGoalsScreen(
                        accounts = uiState.bankAccounts,
                        accountTransactionCounts = uiState.accountTransactionCounts,
                        goals = uiState.savingsGoals,
                        goalContributions = uiState.goalContributions,
                        goalSummaries = uiState.paycheckPlan.goalSummaries,
                        allBudgetItems = uiState.allItems,
                        allOccurrences = uiState.allOccurrences,
                        totalCheckingCents = uiState.totalCheckingCents,
                        totalSavingsCents = uiState.totalSavingsCents,
                        totalGoalTargetCents = uiState.totalGoalTargetCents,
                        totalGoalSavedCents = uiState.totalGoalSavedCents,
                        themeMode = themeMode,
                        onCycleThemeMode = cycleThemeMode,
                        onSaveAccount = { viewModel.saveBankAccount(it) },
                        onDeleteAccount = viewModel::deleteBankAccount,
                        onSetAccountBalance = viewModel::setBankAccountBalance,
                        onAdjustAccountBalance = viewModel::adjustBankAccountBalance,
                        onTransferBetweenAccounts = viewModel::transferBetweenAccounts,
                        onSaveGoal = viewModel::saveSavingsGoal,
                        onDeleteGoal = viewModel::deleteSavingsGoal,
                        onRecordGoalContribution = viewModel::recordGoalContribution,
                        debts = uiState.debts,
                        debtBreakdowns = uiState.debtBreakdowns,
                        debtTransactionCounts = uiState.debtTransactionCounts,
                        totalInvestmentsCents = uiState.totalInvestmentsCents,
                        totalAssetsCents = uiState.totalAssetsCents,
                        netWorthCents = uiState.netWorthCents,
                        onSaveDebt = { viewModel.saveDebt(it) },
                        onDeleteDebt = viewModel::deleteDebt,
                        onRecordManualDebtPayment = viewModel::recordManualDebtPayment,
                        onRecordManualDebtCharge = viewModel::recordManualDebtCharge,
                        onApplyMonthlyInterestNow = viewModel::applyMonthlyInterestNow,
                        onUpdateLinkedPaymentAmount = viewModel::updateLinkedPaymentAmount,
                        onCreateLinkedRecurringPayment = { debt ->
                            editingItem = null
                            prefilledDate = null
                            preLinkedDebtId = debt.id
                            showItemDialog = true
                        },
                        onSaveDebtPromo = viewModel::saveDebtPromo,
                        onLoadAccountItemsPage = viewModel::loadAccountTransactionsPage,
                        onLoadDebtItemsPage = viewModel::loadDebtTransactionsPage,
                        onLoadRecentDebtTransactions = { debtId -> viewModel.loadRecentDebtTransactions(debtId) },
                        onConvertAccountToDebt = { acc, dt, apr, minP, dueD, autoInt, intD, nameOvr, balOvr, notesOvr ->
                            viewModel.convertBankAccountToDebt(acc, dt, apr, minP, dueD, autoInt, intD, nameOvr, balOvr, notesOvr)
                        },
                        onConvertDebtToAccount = { debt, accType, isDef, nameOvr, balOvr, notesOvr ->
                            viewModel.convertDebtToBankAccount(debt, accType, isDef, nameOvr, balOvr, notesOvr)
                        },
                        onAddRecurringFromSelectedItems = viewModel::startRecurringFromSelectedItems,
                        onMatchTransactionToOccurrence = { extId, amt, txDate, item, schedDate, onDone ->
                            viewModel.matchTransactionToOccurrence(extId, amt, txDate, item, schedDate, onDone)
                        },
                        onUnmatchTransaction = { extId, onDone -> viewModel.unmatchTransaction(extId, onDone) },
                        onUndoAccountTransaction = { txId, onDone -> viewModel.undoAccountTransaction(txId, onDone) },
                        onUndoDebtTransaction = { txId, onDone -> viewModel.undoDebtTransaction(txId, onDone) },
                        onUndoGoalContribution = viewModel::undoGoalContribution,
                        onToggleDebtPriority = viewModel::toggleDebtPriority,
                        simpleFinConnected = uiState.simpleFinState.isConnected,
                        isSimpleFinSyncing = uiState.isSimpleFinSyncing,
                        onSyncSimpleFin = viewModel::syncSimpleFinNow,
                        onCheckNewSimpleFinAccounts = viewModel::checkForNewSimpleFinAccounts,
                        onFetchRemoteSimpleFin = viewModel::fetchSimpleFinCandidatesForLinking,
                        onMergeLocalWithExistingSimpleFin = viewModel::mergeLocalWithExistingSimpleFin,
                        onLinkLocalWithRemoteSimpleFin = viewModel::linkLocalWithRemoteSimpleFin
                    )

                    AppDestinations.MORE -> ExportBackupScreen(
                        selectedMonth = uiState.selectedMonth,
                        itemCount = uiState.allItems.size,
                        debtCount = uiState.debts.size,
                        promoCount = uiState.debtPromos.size,
                        accountCount = uiState.bankAccounts.size,
                        goalCount = uiState.savingsGoals.size,
                        totalTransactionCount = uiState.totalTransactionCount,
                        appSettings = uiState.appSettings,
                        themeMode = themeMode,
                        onSelectThemeMode = onSelectThemeMode,
                        onPreviousMonth = viewModel::previousMonth,
                        onNextMonth = viewModel::nextMonth,
                        prepareMonthlyExportData = viewModel::prepareMonthlyExportData,
                        buildBackupBytes = viewModel::buildBackupBytes,
                        parseBackupBytes = viewModel::parseBackupBytes,
                        onConfirmRestoreBackup = viewModel::restoreBackup,
                        onOpenBackupMergeReview = viewModel::openBackupMergeReview,
                        onImportSpreadsheet = viewModel::importSpreadsheetBytes,
                        simpleFinState = uiState.simpleFinState,
                        isSimpleFinSyncing = uiState.isSimpleFinSyncing,
                        onConnectSimpleFin = viewModel::connectSimpleFin,
                        onSyncSimpleFin = viewModel::syncSimpleFinNow,
                        onCheckNewSimpleFinAccounts = viewModel::checkForNewSimpleFinAccounts,
                        onDiscoverSimpleFin = viewModel::discoverSimpleFinAccounts,
                        onSetSimpleFinAutoSync = viewModel::setSimpleFinAutoSyncDaily,
                        onSetSimpleFinMatchPosted = viewModel::setSimpleFinMatchPostedTransactions,
                        onDisconnectSimpleFin = viewModel::disconnectSimpleFin,
                        onSetBillRemindersEnabled = viewModel::setBillRemindersEnabled,
                        onSetReminderDaysAhead = viewModel::setReminderDaysAhead,
                        onSetPromoRemindersEnabled = viewModel::setPromoRemindersEnabled,
                        onSetAppLockEnabled = viewModel::setAppLockEnabled,
                        onSetMaxPaycheckAllocationPercent = viewModel::setMaxPaycheckAllocationPercent,
                        onSetSurplusAllocationOrder = viewModel::setSurplusAllocationOrder,
                        onPruneOldTransactions = viewModel::pruneOldUnmatchedSyncedTransactions,
                        onShowMessage = viewModel::showMessage
                    )
                }

                SnackbarHost(
                    hostState = snackbarHostState,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 12.dp),
                )
            }
        }

        if (uiState.appSettings.appLockEnabled && !isUnlocked) {
            AppLockOverlay(onUnlockClick = ::launchDeviceUnlock)
        }
    }

    if (showItemDialog) {
        AddEditBudgetItemDialog(
            initialItem = editingItem,
            initialDate = prefilledDate,
            preLinkedDebtId = preLinkedDebtId,
            debts = uiState.debts,
            accounts = uiState.bankAccounts,
            debtPromos = uiState.debtPromos,
            debtBreakdowns = uiState.debtBreakdowns,
            onCreateDebt = { debt, onSaved -> viewModel.saveDebt(debt, onSaved) },
            onCreateAccount = { account, onSaved -> viewModel.saveBankAccount(account, onSaved) },
            onDismiss = { showItemDialog = false },
            onSave = { item ->
                viewModel.saveBudgetItem(item)
                showItemDialog = false
            }
        )
    }

    uiState.prefillBudgetItemDraft?.let { draft ->
        AddEditBudgetItemDialog(
            initialItem = null,
            initialDate = null,
            preLinkedDebtId = null,
            debts = uiState.debts,
            accounts = uiState.bankAccounts,
            debtPromos = uiState.debtPromos,
            debtBreakdowns = uiState.debtBreakdowns,
            prefillDraft = draft,
            onCreateDebt = { debt, onSaved -> viewModel.saveDebt(debt, onSaved) },
            onCreateAccount = { account, onSaved -> viewModel.saveBankAccount(account, onSaved) },
            onDismiss = viewModel::dismissPrefillBudgetItemDraft,
            onSave = { item ->
                viewModel.saveBudgetItem(item)
                viewModel.dismissPrefillBudgetItemDraft()
            },
            onSaveWithMatch = { item, extId, epochDay ->
                viewModel.saveBudgetItem(item, extId, epochDay)
                viewModel.dismissPrefillBudgetItemDraft()
            }
        )
    }

    uiState.pendingImportDraft?.let { draft ->
        ImportReviewDialog(
            draft = draft,
            onUpdateDraft = viewModel::updatePendingImportDraft,
            onDismiss = viewModel::dismissImportDraft,
            onConfirmImport = viewModel::commitPendingImportDraft,
            onReclassifyAccountToDebt = viewModel::reclassifyImportAccountToDebt,
            onReclassifyDebtToAccount = viewModel::reclassifyImportDebtToAccount,
            onAssociateAccountWithExisting = viewModel::associateImportAccountWithExisting,
            onAssociateDebtWithExisting = viewModel::associateImportDebtWithExisting,
            onAddRecurringFromDraftItems = viewModel::appendSelectedItemsToPendingDraft,
            existingItems = uiState.allItems,
            existingOccurrences = uiState.allOccurrences,
            existingAccounts = uiState.bankAccounts,
            existingDebts = uiState.debts
        )
    }
}

@Composable
private fun AppLockOverlay(onUnlockClick: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier.padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            AppBrandIcon(size = 72.dp)
            Text(
                text = stringResource(R.string.app_lock_overlay_title),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            )
            Text(
                text = stringResource(R.string.app_lock_overlay_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(6.dp))
            Button(onClick = onUnlockClick) {
                Icon(AppIcons.Lock, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(stringResource(R.string.action_unlock), maxLines = 1, softWrap = false)
            }
        }
    }
}
