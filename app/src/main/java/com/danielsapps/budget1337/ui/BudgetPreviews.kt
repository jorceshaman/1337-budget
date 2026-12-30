package com.danielsapps.budget1337.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.danielsapps.budget1337.R
import com.danielsapps.budget1337.data.local.BankAccountEntity
import com.danielsapps.budget1337.data.local.BudgetItemEntity
import com.danielsapps.budget1337.data.local.DebtEntity
import com.danielsapps.budget1337.data.local.DebtPromoEntity
import com.danielsapps.budget1337.data.local.SavingsGoalEntity
import com.danielsapps.budget1337.data.model.BankAccountType
import com.danielsapps.budget1337.data.model.DebtAccountType
import com.danielsapps.budget1337.data.model.ItemKind
import com.danielsapps.budget1337.data.model.MonthlyScheduleMode
import com.danielsapps.budget1337.data.model.RecurrenceFrequency
import com.danielsapps.budget1337.data.repository.BackupSnapshot
import com.danielsapps.budget1337.domain.DebtInterestEngine
import com.danielsapps.budget1337.domain.MonthlyPaycheckPlan
import com.danielsapps.budget1337.domain.PaycheckPlanner
import com.danielsapps.budget1337.domain.RecurrenceCalculator
import com.danielsapps.budget1337.sync.SimpleFinTransaction
import com.danielsapps.budget1337.ui.components.AppBrandIcon
import com.danielsapps.budget1337.ui.components.SimpleFinAccountItemsDialog
import com.danielsapps.budget1337.ui.screens.AccountsGoalsScreen
import com.danielsapps.budget1337.ui.screens.BillsAndDebtsScreen
import com.danielsapps.budget1337.ui.screens.ExportBackupScreen
import com.danielsapps.budget1337.ui.screens.OverviewCalendarScreen
import com.danielsapps.budget1337.ui.screens.PayoffStrategyDialog
import com.danielsapps.budget1337.ui.screens.ScheduleViewMode
import com.danielsapps.budget1337.ui.theme.AppSettingsState
import com.danielsapps.budget1337.ui.theme.ThemeMode
import com.danielsapps.budget1337.ui.theme._1337BudgetTheme
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth

private fun previewSampleState(): BudgetUiState {
    val ym = YearMonth.of(2026, 11)
    val today = LocalDate.of(2026, 11, 1)
    val accounts = listOf(
        BankAccountEntity(
            id = 1L,
            name = "Main Checking",
            type = BankAccountType.CHECKING,
            balanceCents = 245_000L,
            availableBalanceCents = 238_000L,
            isDefaultForBills = true
        ),
        BankAccountEntity(
            id = 2L,
            name = "High-Yield Savings",
            type = BankAccountType.SAVINGS,
            balanceCents = 1_150_000L
        ),
        BankAccountEntity(
            id = 3L,
            name = "Fidelity Brokerage",
            type = BankAccountType.INVESTMENT,
            balanceCents = 2_840_000L,
            holdingsJson = """[{"symbol":"VTI","description":"Vanguard Total Stock ETF","shares":"80","market_value":"22400.00","cost_basis":"18500.00"},{"symbol":"VXUS","description":"Vanguard Intl Stock ETF","shares":"100","market-value":"6000.00","cost-basis":"5200.00"}]"""
        ),
        BankAccountEntity(
            id = 4L,
            name = "Employer 401(k)",
            type = BankAccountType.RETIREMENT,
            balanceCents = 6_420_000L
        ),
        BankAccountEntity(
            id = 5L,
            name = "HealthEquity HSA",
            type = BankAccountType.HSA,
            balanceCents = 415_000L
        )
    )
    val goals = listOf(
        SavingsGoalEntity(
            id = 1L,
            name = "Hawaii Vacation",
            targetAmountCents = 400_000L,
            savedAmountCents = 125_000L,
            targetDateEpochDay = LocalDate.of(2027, 6, 15).toEpochDay(),
            linkedAccountId = 2L,
            includeInPaycheckPlan = true
        ),
        SavingsGoalEntity(
            id = 2L,
            name = "Emergency Fund",
            targetAmountCents = 1_000_000L,
            savedAmountCents = 650_000L,
            targetDateEpochDay = LocalDate.of(2027, 11, 1).toEpochDay(),
            linkedAccountId = 2L,
            includeInPaycheckPlan = true
        )
    )
    val card = DebtEntity(
        id = 1L,
        name = "Chase Sapphire Preferred",
        debtType = DebtAccountType.CREDIT_CARD,
        originalBalanceCents = 850_000L,
        currentBalanceCents = 642_550L,
        availableCreditCents = 857_450L,
        aprBasisPoints = 2499,
        minimumPaymentCents = 18_500L,
        autoIncrementMonthlyInterest = true,
        interestDayOfMonth = 15,
        priorityRank = 1
    )
    val autoLoan = DebtEntity(
        id = 2L,
        name = "Civic Auto Loan",
        debtType = DebtAccountType.LOAN,
        originalBalanceCents = 2_200_000L,
        currentBalanceCents = 1_450_000L,
        aprBasisPoints = 549,
        minimumPaymentCents = 38_500L,
        autoIncrementMonthlyInterest = false,
        interestDayOfMonth = 1
    )
    val debts = listOf(card, autoLoan)
    val promos = listOf(
        DebtPromoEntity(
            id = 1L,
            debtId = 1L,
            name = "Best Buy Laptop 12mo 0%",
            originalBalanceCents = 180_000L,
            currentBalanceCents = 120_000L,
            promoAprBasisPoints = 0,
            financingMonths = 12,
            startDateEpochDay = LocalDate.of(2026, 7, 1).toEpochDay(),
            promoEndDateEpochDay = LocalDate.of(2027, 7, 1).toEpochDay()
        )
    )
    val items = listOf(
        BudgetItemEntity(
            id = 1L,
            title = "Bi-Weekly Payroll",
            amountCents = 240_000L,
            kind = ItemKind.PAYROLL,
            frequency = RecurrenceFrequency.WEEKLY,
            interval = 2,
            dayOfWeek = DayOfWeek.FRIDAY.value,
            startDateEpochDay = LocalDate.of(2026, 9, 4).toEpochDay(),
            linkedAccountId = 1L
        ),
        BudgetItemEntity(
            id = 2L,
            title = "Apartment Rent",
            amountCents = 180_000L,
            kind = ItemKind.BILL,
            frequency = RecurrenceFrequency.MONTHLY,
            scheduleMode = MonthlyScheduleMode.DAY_OF_MONTH,
            dayOfMonth = 1,
            startDateEpochDay = LocalDate.of(2026, 9, 1).toEpochDay(),
            paycheckSplitCount = 0,
            linkedAccountId = 1L
        ),
        BudgetItemEntity(
            id = 3L,
            title = "Chase Card Payment",
            amountCents = 45_000L,
            kind = ItemKind.DEBT_PAYMENT,
            frequency = RecurrenceFrequency.MONTHLY,
            scheduleMode = MonthlyScheduleMode.DAY_OF_MONTH,
            dayOfMonth = 18,
            startDateEpochDay = LocalDate.of(2026, 9, 1).toEpochDay(),
            linkedDebtId = 1L,
            autoApplyToDebtOnDue = true,
            linkedAccountId = 1L
        ),
        BudgetItemEntity(
            id = 4L,
            title = "Electric & Internet",
            amountCents = 19_500L,
            kind = ItemKind.BILL,
            frequency = RecurrenceFrequency.MONTHLY,
            scheduleMode = MonthlyScheduleMode.DAY_OF_MONTH,
            dayOfMonth = 22,
            startDateEpochDay = LocalDate.of(2026, 9, 1).toEpochDay(),
            linkedAccountId = 1L
        )
    )
    val occs = RecurrenceCalculator.generateOccurrencesForMonth(items, emptyList(), ym)
    val plan = PaycheckPlanner.buildMonthlyPlan(
        selectedMonth = ym,
        items = items,
        records = emptyList(),
        goals = goals,
        goalContributions = emptyList(),
        accounts = accounts,
        debts = debts,
        maxAllocationPercent = 90,
        today = today
    )
    val breakdowns = debts.associate { d ->
        d.id to DebtInterestEngine.computeDebtBreakdown(
            debt = d,
            allPromos = promos,
            allItems = items,
            today = today
        )
    }
    val totalIncome = occs.filter { it.item.kind.isIncome }.sumOf { it.amountCents }
    val totalExpense = occs.filter { it.item.kind.isExpense }.sumOf { it.amountCents }
    val totalChecking = accounts.filter { it.type.isSpendableCash }.sumOf { it.balanceCents }
    val totalSavings = accounts.filter { it.type.isSavingsLike }.sumOf { it.balanceCents }
    val totalInvestments = accounts.filter { it.type.isInvestmentOrBenefit }.sumOf { it.balanceCents }
    val totalAssets = totalChecking + totalSavings + totalInvestments
    val totalDebt = debts.sumOf { it.currentBalanceCents }

    return BudgetUiState(
        selectedMonth = ym,
        bankAccounts = accounts,
        accountTransactionCounts = mapOf(1L to 42, 2L to 12, 3L to 8),
        savingsGoals = goals,
        allItems = items,
        debts = debts,
        debtPromos = promos,
        debtBreakdowns = breakdowns,
        debtTransactionCounts = mapOf(1L to 35, 2L to 6),
        totalTransactionCount = 103,
        monthOccurrences = occs,
        paycheckPlan = plan,
        totalCheckingCents = totalChecking,
        totalSavingsCents = totalSavings,
        totalInvestmentsCents = totalInvestments,
        totalAssetsCents = totalAssets,
        netWorthCents = totalAssets - totalDebt,
        totalGoalTargetCents = goals.sumOf { it.targetAmountCents },
        totalGoalSavedCents = goals.sumOf { it.savedAmountCents },
        totalIncomeCents = totalIncome,
        totalExpenseCents = totalExpense,
        netCashflowCents = totalIncome - totalExpense,
        receivedIncomeCents = 240_000L,
        paidExpenseCents = 0L,
        totalDebtBalanceCents = totalDebt,
        totalMonthlyInterestCents = breakdowns.values.sumOf { it.estimatedMonthlyInterestCents },
        appSettings = AppSettingsState(maxPaycheckAllocationPercent = 90)
    )
}

@Preview(name = "OLED Calendar (360dp)", widthDp = 360, heightDp = 780, showBackground = true)
@Composable
fun OledCalendarPreview() {
    val state = previewSampleState()
    _1337BudgetTheme(themeMode = ThemeMode.OLED_BLACK) {
        OverviewCalendarScreen(
            uiState = state,
            themeMode = ThemeMode.OLED_BLACK,
            onCycleThemeMode = {},
            onPreviousMonth = {},
            onNextMonth = {},
            onJumpToday = {},
            onSelectDate = {},
            onToggleCompleted = {},
            onUpdateOccurrence = { _, _, _, _, _ -> },
            onToggleGoalSaved = { _, _ -> },
            onAddItemClick = {},
            initialViewMode = ScheduleViewMode.BY_DATE
        )
    }
}

@Preview(name = "OLED Paycheck Plan (360dp)", widthDp = 360, heightDp = 780, showBackground = true)
@Composable
fun OledPaycheckPlanPreview() {
    val state = previewSampleState()
    _1337BudgetTheme(themeMode = ThemeMode.OLED_BLACK) {
        OverviewCalendarScreen(
            uiState = state,
            themeMode = ThemeMode.OLED_BLACK,
            onCycleThemeMode = {},
            onPreviousMonth = {},
            onNextMonth = {},
            onJumpToday = {},
            onSelectDate = {},
            onToggleCompleted = {},
            onUpdateOccurrence = { _, _, _, _, _ -> },
            onToggleGoalSaved = { _, _ -> },
            onAddItemClick = {},
            initialViewMode = ScheduleViewMode.BY_PAYCHECK
        )
    }
}

@Preview(name = "OLED Insights (360dp, 1.25x Font)", widthDp = 360, heightDp = 780, fontScale = 1.25f, showBackground = true)
@Composable
fun OledInsightsPreview() {
    val state = previewSampleState()
    _1337BudgetTheme(themeMode = ThemeMode.OLED_BLACK) {
        OverviewCalendarScreen(
            uiState = state,
            themeMode = ThemeMode.OLED_BLACK,
            onCycleThemeMode = {},
            onPreviousMonth = {},
            onNextMonth = {},
            onJumpToday = {},
            onSelectDate = {},
            onToggleCompleted = {},
            onUpdateOccurrence = { _, _, _, _, _ -> },
            onToggleGoalSaved = { _, _ -> },
            onAddItemClick = {},
            initialViewMode = ScheduleViewMode.INSIGHTS
        )
    }
}

@Preview(name = "OLED Bills & Debts (360dp)", widthDp = 360, heightDp = 780, showBackground = true)
@Composable
fun OledBillsAndDebtsPreview() {
    val state = previewSampleState()
    _1337BudgetTheme(themeMode = ThemeMode.OLED_BLACK) {
        BillsAndDebtsScreen(
            items = state.allItems,
            debts = state.debts,
            accounts = state.bankAccounts,
            debtPromos = state.debtPromos,
            debtBreakdowns = state.debtBreakdowns,
            debtTransactionCounts = state.debtTransactionCounts,
            monthlyIncomeCents = state.totalIncomeCents,
            monthlyExpenseCents = state.totalExpenseCents,
            totalDebtBalanceCents = state.totalDebtBalanceCents,
            totalMonthlyInterestCents = state.totalMonthlyInterestCents,
            themeMode = ThemeMode.OLED_BLACK,
            onCycleThemeMode = {},
            onAddBudgetItem = {},
            onEditBudgetItem = {},
            onDeleteBudgetItem = {},
            onSaveBudgetItem = {},
            onSaveDebt = {},
            onDeleteDebt = {},
            onRecordManualPayment = { _, _, _ -> },
            onApplyMonthlyInterestNow = {},
            onUpdateLinkedPaymentAmount = { _, _ -> },
            onCreateLinkedRecurringPayment = {},
            onSaveDebtPromo = { _, _, _ -> },
            onDeleteDebtPromo = {},
            onRecordPromoPayment = { _, _, _ -> }
        )
    }
}

@Preview(
    name = "OLED Bills & Debts (360dp, 1.25x Font)",
    widthDp = 360,
    heightDp = 780,
    fontScale = 1.25f,
    showBackground = true
)
@Composable
fun OledBillsAndDebtsLargeFontPreview() {
    OledBillsAndDebtsPreview()
}

@Preview(name = "OLED Accounts (360dp)", widthDp = 360, heightDp = 780, showBackground = true)
@Composable
fun OledAccountsPreview() {
    val state = previewSampleState()
    _1337BudgetTheme(themeMode = ThemeMode.OLED_BLACK) {
        AccountsGoalsScreen(
            accounts = state.bankAccounts,
            accountTransactionCounts = state.accountTransactionCounts,
            goals = state.savingsGoals,
            goalContributions = emptyList(),
            goalSummaries = state.paycheckPlan.goalSummaries,
            allBudgetItems = state.allItems,
            allOccurrences = emptyList(),
            totalCheckingCents = state.totalCheckingCents,
            totalSavingsCents = state.totalSavingsCents,
            totalGoalTargetCents = state.totalGoalTargetCents,
            totalGoalSavedCents = state.totalGoalSavedCents,
            themeMode = ThemeMode.OLED_BLACK,
            onCycleThemeMode = {},
            onSaveAccount = {},
            onDeleteAccount = {},
            onSetAccountBalance = { _, _, _ -> },
            onAdjustAccountBalance = { _, _, _ -> },
            onTransferBetweenAccounts = { _, _, _, _ -> },
            onSaveGoal = {},
            onDeleteGoal = {},
            onRecordGoalContribution = { _, _, _, _, _ -> },
            debts = state.debts,
            debtBreakdowns = state.debtBreakdowns,
            debtTransactionCounts = state.debtTransactionCounts,
            totalInvestmentsCents = state.totalInvestmentsCents,
            totalAssetsCents = state.totalAssetsCents,
            netWorthCents = state.netWorthCents
        )
    }
}

@Preview(
    name = "OLED Accounts (360dp, 1.25x Font)",
    widthDp = 360,
    heightDp = 780,
    fontScale = 1.25f,
    showBackground = true
)
@Composable
fun OledAccountsLargeFontPreview() {
    OledAccountsPreview()
}

@Preview(name = "OLED SimpleFIN Account Items (360dp)", widthDp = 360, heightDp = 780, showBackground = true)
@Composable
fun OledSimpleFinItemsDialogPreview() {
    val state = previewSampleState()
    val nowSec = 1793534400L
    _1337BudgetTheme(themeMode = ThemeMode.OLED_BLACK) {
        SimpleFinAccountItemsDialog(
            accountName = "Main Checking",
            categoryLabel = "Checking",
            balanceCents = 245_000L,
            isDebtAccount = false,
            isSimpleFinSynced = true,
            totalItemCount = 3,
            holdingsJson = "",
            allItems = state.allItems,
            allOccurrences = emptyList(),
            draftTransactions = listOf(
                SimpleFinTransaction(id = "tx1", posted = nowSec, amount = "-149.99", description = "COMCAST XFINITY", pending = false),
                SimpleFinTransaction(id = "tx2", posted = nowSec - 86400, amount = "2400.00", description = "ACME CORP PAYROLL", pending = false),
                SimpleFinTransaction(id = "tx3", posted = 0L, transactedAt = nowSec, amount = "-54.20", description = "TRADER JOES #104", pending = true)
            ),
            onDismiss = {},
            onAddRecurringFromSelected = {}
        )
    }
}

@Preview(name = "OLED Payoff Strategy (360dp)", widthDp = 360, heightDp = 780, showBackground = true)
@Composable
fun OledPayoffStrategyPreview() {
    val state = previewSampleState()
    _1337BudgetTheme(themeMode = ThemeMode.OLED_BLACK) {
        PayoffStrategyDialog(
            debts = state.debts,
            promos = state.debtPromos,
            onDismiss = {}
        )
    }
}

@Preview(name = "OLED More Tab (360dp)", widthDp = 360, heightDp = 780, showBackground = true)
@Composable
fun OledMorePreview() {
    _1337BudgetTheme(themeMode = ThemeMode.OLED_BLACK) {
        ExportBackupScreen(
            selectedMonth = YearMonth.of(2026, 11),
            itemCount = 12,
            debtCount = 2,
            promoCount = 1,
            accountCount = 5,
            goalCount = 2,
            totalTransactionCount = 1482,
            themeMode = ThemeMode.OLED_BLACK,
            onSelectThemeMode = {},
            onPreviousMonth = {},
            onNextMonth = {},
            prepareMonthlyExportData = { ym ->
                MonthlyExportData(
                    snapshot = BackupSnapshot(),
                    occurrences = emptyList(),
                    paycheckPlan = MonthlyPaycheckPlan(
                        selectedMonth = ym,
                        buckets = emptyList(),
                        priorMonthCoveredBills = emptyList(),
                        uncoveredBills = emptyList(),
                        goalSummaries = emptyList(),
                        totalCheckingCents = 0L,
                        totalSavingsCents = 0L
                    )
                )
            },
            buildBackupBytes = { ByteArray(0) },
            parseBackupBytes = { Result.failure(IllegalStateException()) },
            onConfirmRestoreBackup = {},
            onShowMessage = {}
        )
    }
}

@Preview(name = "1337 App Icon Masks", widthDp = 380, heightDp = 180, showBackground = true, backgroundColor = 0xFF18181B)
@Composable
fun AppIconPreview() {
    Column(
        modifier = Modifier
            .background(Color(0xFF18181B))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text("1337 Budgeting — Adaptive Launcher Icons", color = Color.White, fontSize = 14.sp) // i18n-ignore
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            IconMaskSample("Circle", CircleShape) // i18n-ignore
            IconMaskSample("Rounded", RoundedCornerShape(18.dp)) // i18n-ignore
            IconMaskSample("Squircle", RoundedCornerShape(24.dp)) // i18n-ignore
            MonochromeIconSample()
        }
    }
}

@Composable
private fun IconMaskSample(label: String, shape: androidx.compose.ui.graphics.Shape) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        AppBrandIcon(
            size = 72.dp,
            shape = shape,
            showBorder = false
        )
        Text(label, color = Color(0xFFA1A1AA), fontSize = 11.sp)
    }
}

@Composable
private fun MonochromeIconSample() {
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(
            modifier = Modifier
                .size(72.dp)
                .clip(CircleShape)
                .background(Color(0xFF0F3D39)),
            contentAlignment = Alignment.Center
        ) {
            Image(
                painter = painterResource(R.drawable.ic_launcher_monochrome),
                contentDescription = "1337 monochrome icon", // i18n-ignore
                colorFilter = ColorFilter.tint(Color(0xFFCCFBF1)),
                contentScale = ContentScale.FillBounds,
                modifier = Modifier.requiredSize(108.dp)
            )
        }
        Text("Themed", color = Color(0xFFA1A1AA), fontSize = 11.sp) // i18n-ignore
    }
}
