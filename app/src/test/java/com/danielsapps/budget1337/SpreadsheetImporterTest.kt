package com.danielsapps.budget1337

import com.danielsapps.budget1337.data.local.BankAccountEntity
import com.danielsapps.budget1337.data.local.BudgetItemEntity
import com.danielsapps.budget1337.data.local.DebtEntity
import com.danielsapps.budget1337.data.local.DebtPromoEntity
import com.danielsapps.budget1337.data.local.SavingsGoalEntity
import com.danielsapps.budget1337.data.model.BankAccountType
import com.danielsapps.budget1337.data.model.DebtAccountType
import com.danielsapps.budget1337.data.model.ItemKind
import com.danielsapps.budget1337.data.model.RecurrenceFrequency
import com.danielsapps.budget1337.domain.PaycheckPlanner
import com.danielsapps.budget1337.domain.RecurrenceCalculator
import com.danielsapps.budget1337.export.ImportSourceType
import com.danielsapps.budget1337.export.SpreadsheetExporter
import com.danielsapps.budget1337.export.SpreadsheetImporter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

class SpreadsheetImporterTest {

    @Test
    fun parseCsv_handlesMessyHeadersCurrencyFormattingAndSkipsTotalRows() {
        val csv = """
            My Monthly Budget 2026
            Bill Name,Cost,Due Date,Frequency,Category,Type
            "Apartment Rent","$1,850.00",1,Monthly,Housing,Bill
            "Electric & Gas",($142.50),15,Monthly,Utilities,Expense
            "Acme Corp Payroll","$2,400.00",2026-11-06,Bi-Weekly,Job,Payroll
            "Total Monthly Expenses","$1,992.50",,,,
        """.trimIndent().toByteArray(Charsets.UTF_8)

        val existingRent = BudgetItemEntity(
            id = 42L,
            title = "Apartment Rent",
            amountCents = 180_000L,
            kind = ItemKind.BILL,
            frequency = RecurrenceFrequency.MONTHLY,
            dayOfMonth = 1,
            startDateEpochDay = LocalDate.of(2026, 1, 1).toEpochDay()
        )

        val draft = SpreadsheetImporter.parseSpreadsheet(
            fileName = "my_budget.csv",
            bytes = csv,
            existingItems = listOf(existingRent)
        ).getOrThrow()

        assertEquals(ImportSourceType.SPREADSHEET, draft.sourceType)
        assertEquals(3, draft.items.size)

        val rent = draft.items.first { it.title == "Apartment Rent" }
        assertEquals(185_000L, rent.amountCents)
        assertEquals(ItemKind.BILL, rent.kind)
        assertEquals(1, rent.dayOfMonth)
        assertEquals(42L, rent.conflictExistingId)

        val electric = draft.items.first { it.title == "Electric & Gas" }
        assertEquals(14_250L, electric.amountCents)
        assertEquals(15, electric.dayOfMonth)

        val payroll = draft.items.first { it.title == "Acme Corp Payroll" }
        assertEquals(240_000L, payroll.amountCents)
        assertEquals(ItemKind.PAYROLL, payroll.kind)
        assertEquals(RecurrenceFrequency.WEEKLY, payroll.frequency)
        assertEquals(2, payroll.interval)
    }

    @Test
    fun parseTsv_parsesCreditCardDebtsWithApr() {
        val tsv = listOf(
            "Card Name\tCurrent Balance\tAPR\tMin Payment\tInterest Day",
            "Chase Sapphire\t$3,450.25\t24.99%\t$95.00\t18",
            "Auto Loan\t$12,000\t5.5%\t$350\t5"
        ).joinToString("\n").toByteArray(Charsets.UTF_8)

        val draft = SpreadsheetImporter.parseSpreadsheet(
            fileName = "debts.tsv",
            bytes = tsv
        ).getOrThrow()

        assertEquals(2, draft.debts.size)
        val chase = draft.debts.first { it.name == "Chase Sapphire" }
        assertEquals(345_025L, chase.currentBalanceCents)
        assertEquals(2499, chase.aprBasisPoints)
        assertEquals(9_500L, chase.minimumPaymentCents)
        assertEquals(18, chase.interestDayOfMonth)

        val auto = draft.debts.first { it.name == "Auto Loan" }
        assertEquals(1_200_000L, auto.currentBalanceCents)
        assertEquals(550, auto.aprBasisPoints)
    }

    @Test
    fun parseXlsx_roundTripsExportedWorkbookIncludingItemsAccountsGoalsDebtsAndPromos() {
        val ym = YearMonth.of(2026, 11)
        val checking = BankAccountEntity(
            id = 1L,
            name = "Main Checking",
            type = BankAccountType.CHECKING,
            balanceCents = 250_000L
        )
        val goal = SavingsGoalEntity(
            id = 1L,
            name = "Emergency Reserve",
            targetAmountCents = 1_000_000L,
            savedAmountCents = 400_000L,
            targetDateEpochDay = LocalDate.of(2027, 11, 1).toEpochDay()
        )
        val debt = DebtEntity(
            id = 1L,
            name = "Best Buy Visa",
            originalBalanceCents = 200_000L,
            currentBalanceCents = 180_000L,
            aprBasisPoints = 2799,
            minimumPaymentCents = 5_000L
        )
        val promo = DebtPromoEntity(
            id = 1L,
            debtId = 1L,
            name = "OLED TV 12mo 0%",
            originalBalanceCents = 120_000L,
            currentBalanceCents = 100_000L,
            financingMonths = 12,
            startDateEpochDay = LocalDate.of(2026, 9, 1).toEpochDay(),
            promoEndDateEpochDay = LocalDate.of(2027, 9, 1).toEpochDay()
        )
        val rent = BudgetItemEntity(
            id = 1L,
            title = "Rent",
            amountCents = 175_000L,
            kind = ItemKind.BILL,
            frequency = RecurrenceFrequency.MONTHLY,
            dayOfMonth = 1,
            startDateEpochDay = LocalDate.of(2026, 11, 1).toEpochDay()
        )
        val items = listOf(rent)
        val occs = RecurrenceCalculator.generateOccurrencesForMonth(items, emptyList(), ym)
        val plan = PaycheckPlanner.buildMonthlyPlan(
            selectedMonth = ym,
            items = items,
            records = emptyList(),
            goals = listOf(goal),
            goalContributions = emptyList(),
            accounts = listOf(checking),
            today = LocalDate.of(2026, 11, 1)
        )

        val xlsxBytes = SpreadsheetExporter.exportToXlsx(
            yearMonth = ym,
            occurrences = occs,
            items = items,
            debts = listOf(debt),
            debtPromos = listOf(promo),
            accounts = listOf(checking),
            paycheckPlan = plan
        )

        val draft = SpreadsheetImporter.parseSpreadsheet(
            fileName = "1337_export.xlsx",
            bytes = xlsxBytes
        ).getOrThrow()

        assertTrue("Expected parsed budget items", draft.items.any { it.title == "Rent" })
        assertTrue("Expected parsed bank accounts", draft.accounts.any { it.name == "Main Checking" })
        assertTrue("Expected parsed savings goals", draft.goals.any { it.name == "Emergency Reserve" })
        assertTrue("Expected parsed debts", draft.debts.any { it.name == "Best Buy Visa" })
        assertTrue("Expected parsed 0% promos", draft.promos.any { it.name == "OLED TV 12mo 0%" })
        assertNotNull(draft.items.firstOrNull { it.title == "Rent" && it.amountCents == 175_000L })
    }

    @Test
    fun parseCsv_parsesExtendedAccountTypesAndDebtTypes() {
        val accountsCsv = """
            Account Name,Account Type,Current Balance
            "Fidelity Brokerage",Investment,"$25,000.00"
            "Employer 401k",Retirement,"$85,000.00"
            "HealthEquity HSA",HSA,"$3,500.00"
            "Ally MM",Money Market,"$12,000.00"
            "12mo CD",CD,"$5,000.00"
            "Wallet Cash",Cash,"$250.00"
        """.trimIndent().toByteArray(Charsets.UTF_8)

        val accountDraft = SpreadsheetImporter.parseSpreadsheet(
            fileName = "accounts.csv",
            bytes = accountsCsv
        ).getOrThrow()

        assertEquals(6, accountDraft.accounts.size)
        assertEquals(BankAccountType.INVESTMENT, accountDraft.accounts.first { it.name == "Fidelity Brokerage" }.type)
        assertEquals(BankAccountType.RETIREMENT, accountDraft.accounts.first { it.name == "Employer 401k" }.type)
        assertEquals(BankAccountType.HSA, accountDraft.accounts.first { it.name == "HealthEquity HSA" }.type)
        assertEquals(BankAccountType.MONEY_MARKET, accountDraft.accounts.first { it.name == "Ally MM" }.type)
        assertEquals(BankAccountType.CD, accountDraft.accounts.first { it.name == "12mo CD" }.type)
        assertEquals(BankAccountType.CASH, accountDraft.accounts.first { it.name == "Wallet Cash" }.type)

        val debtsCsv = """
            Account Name,Type,Current Balance,APR,Min Payment
            "Home Mortgage",Mortgage,"$295,000.00",6.25%,"$1,950.00"
            "Home HELOC",Line of Credit,"$18,000.00",8.50%,"$250.00"
            "Civic Auto Loan",Loan,"$14,200.00",5.49%,"$385.00"
        """.trimIndent().toByteArray(Charsets.UTF_8)

        val debtDraft = SpreadsheetImporter.parseSpreadsheet(
            fileName = "loans.csv",
            bytes = debtsCsv
        ).getOrThrow()

        assertEquals(3, debtDraft.debts.size)
        assertEquals(
            DebtAccountType.MORTGAGE,
            debtDraft.debts.first { it.name == "Home Mortgage" }.debtType
        )
        assertEquals(
            DebtAccountType.LINE_OF_CREDIT,
            debtDraft.debts.first { it.name == "Home HELOC" }.debtType
        )
        assertEquals(
            DebtAccountType.LOAN,
            debtDraft.debts.first { it.name == "Civic Auto Loan" }.debtType
        )
    }

    @Test
    fun parseCsv_skipsZeroBalancePromoRows() {
        val promosCsv = """
            Promo Name,Parent Card,Remaining Balance,Promo End Date
            "Active 12mo 0%","Best Buy Visa","$600.00",2027-06-01
            "Paid Off 6mo 0%","Best Buy Visa","$0.00",2026-12-01
        """.trimIndent().toByteArray(Charsets.UTF_8)

        val draft = SpreadsheetImporter.parseSpreadsheet(
            fileName = "promos.csv",
            bytes = promosCsv
        ).getOrThrow()

        assertEquals(1, draft.promos.size)
        assertEquals("Active 12mo 0%", draft.promos.single().name)
        assertEquals(60_000L, draft.promos.single().currentBalanceCents)
    }
}
