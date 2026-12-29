package com.danielsapps.budget1337

import com.danielsapps.budget1337.data.local.AccountTransactionEntity
import com.danielsapps.budget1337.data.local.BankAccountEntity
import com.danielsapps.budget1337.data.local.BudgetItemEntity
import com.danielsapps.budget1337.data.local.DebtEntity
import com.danielsapps.budget1337.data.local.DebtPromoEntity
import com.danielsapps.budget1337.data.local.DebtTransactionEntity
import com.danielsapps.budget1337.data.local.GoalContributionEntity
import com.danielsapps.budget1337.data.local.OccurrenceRecordEntity
import com.danielsapps.budget1337.data.local.PaycheckDebtPaymentEntity
import com.danielsapps.budget1337.data.local.SavingsGoalEntity
import com.danielsapps.budget1337.data.model.AccountTransactionType
import com.danielsapps.budget1337.data.model.BankAccountType
import com.danielsapps.budget1337.data.model.DebtAccountType
import com.danielsapps.budget1337.data.model.DebtTransactionType
import com.danielsapps.budget1337.data.model.ItemKind
import com.danielsapps.budget1337.data.model.MonthlyScheduleMode
import com.danielsapps.budget1337.data.model.OneTimePaybackFrequency
import com.danielsapps.budget1337.data.model.RecurrenceFrequency
import com.danielsapps.budget1337.data.repository.BackupSnapshot
import com.danielsapps.budget1337.domain.Formatters
import com.danielsapps.budget1337.domain.PaycheckPlanner
import com.danielsapps.budget1337.domain.RecurrenceCalculator
import com.danielsapps.budget1337.export.BackupManager
import com.danielsapps.budget1337.export.BudgetBackupFile
import com.danielsapps.budget1337.export.ConflictResolutionMode
import com.danielsapps.budget1337.export.ImportSourceType
import com.danielsapps.budget1337.export.SpreadsheetExporter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

class ExportAndBackupTest {

    @Test
    fun backupRoundTrip_preservesAllEntitiesIncludingAccountsGoalsAndPromos() {
        val checking = BankAccountEntity(
            id = 1L,
            name = "Primary Checking",
            type = BankAccountType.CHECKING,
            balanceCents = 275_000L,
            availableBalanceCents = 260_000L,
            isDefaultForBills = true
        )
        val savings = BankAccountEntity(
            id = 2L,
            name = "Vacation HYSA",
            type = BankAccountType.SAVINGS,
            balanceCents = 420_000L
        )
        val investment = BankAccountEntity(
            id = 3L,
            name = "Fidelity Brokerage",
            type = BankAccountType.INVESTMENT,
            balanceCents = 1_850_000L,
            holdingsJson = """[{"symbol":"VTI","shares":"50","market_value":"18500.00"}]"""
        )
        val accountTx = AccountTransactionEntity(
            id = 5L,
            accountId = 1L,
            type = AccountTransactionType.INCOME_DEPOSIT,
            amountCents = 250_000L,
            balanceAfterCents = 275_000L,
            dateEpochDay = LocalDate.of(2026, 11, 13).toEpochDay(),
            note = "Payroll"
        )
        val goal = SavingsGoalEntity(
            id = 7L,
            name = "Hawaii Vacation",
            targetAmountCents = 400_000L,
            savedAmountCents = 120_000L,
            targetDateEpochDay = LocalDate.of(2027, 7, 1).toEpochDay(),
            linkedAccountId = 2L,
            includeInPaycheckPlan = true
        )
        val goalContrib = GoalContributionEntity(
            id = 8L,
            goalId = 7L,
            amountCents = 20_000L,
            dateEpochDay = LocalDate.of(2026, 11, 13).toEpochDay(),
            paycheckKey = "20_${LocalDate.of(2026, 11, 13).toEpochDay()}",
            note = "Paycheck goal transfer"
        )
        val debt = DebtEntity(
            id = 10L,
            name = "Visa Rewards",
            debtType = DebtAccountType.CREDIT_CARD,
            originalBalanceCents = 300_000L,
            currentBalanceCents = 250_000L,
            availableCreditCents = 750_000L,
            aprBasisPoints = 2499,
            minimumPaymentCents = 7_500L,
            autoIncrementMonthlyInterest = true,
            interestDayOfMonth = 5
        )
        val promo = DebtPromoEntity(
            id = 15L,
            debtId = 10L,
            name = "Laptop 12mo 0%",
            originalBalanceCents = 120_000L,
            currentBalanceCents = 90_000L,
            promoAprBasisPoints = 0,
            financingMonths = 12,
            startDateEpochDay = LocalDate.of(2026, 8, 1).toEpochDay(),
            promoEndDateEpochDay = LocalDate.of(2027, 8, 1).toEpochDay()
        )
        val item = BudgetItemEntity(
            id = 20L,
            title = "Visa Monthly Payment",
            amountCents = 25_000L,
            kind = ItemKind.DEBT_PAYMENT,
            frequency = RecurrenceFrequency.MONTHLY,
            scheduleMode = MonthlyScheduleMode.NTH_WEEKDAY,
            dayOfWeek = 5,
            weekOrdinalsCsv = "2",
            startDateEpochDay = LocalDate.of(2026, 11, 1).toEpochDay(),
            linkedDebtId = 10L,
            linkedPromoId = 15L,
            autoApplyToDebtOnDue = true,
            paycheckSplitCount = 2,
            linkedAccountId = 1L
        )
        val paybackItem = BudgetItemEntity(
            id = 21L,
            title = "Car Repair Payback",
            amountCents = 80_000L,
            kind = ItemKind.BILL,
            frequency = RecurrenceFrequency.ONE_TIME,
            startDateEpochDay = LocalDate.of(2026, 11, 1).toEpochDay(),
            paybackSplitFrequency = OneTimePaybackFrequency.BI_WEEKLY,
            paybackSplitCount = 4,
            paybackStartDateEpochDay = LocalDate.of(2026, 11, 13).toEpochDay()
        )
        val occurrence = OccurrenceRecordEntity(
            id = 30L,
            budgetItemId = 20L,
            scheduledDateEpochDay = LocalDate.of(2026, 11, 13).toEpochDay(),
            actualAmountCents = 25_000L,
            isCompleted = true
        )
        val tx = DebtTransactionEntity(
            id = 40L,
            debtId = 10L,
            linkedPromoId = 15L,
            type = DebtTransactionType.PAYMENT,
            amountCents = -25_000L,
            balanceAfterCents = 250_000L,
            dateEpochDay = LocalDate.of(2026, 11, 13).toEpochDay(),
            note = "Linked payment"
        )

        val encoded = BackupManager.encodeBackup(
            BackupSnapshot(
                bankAccounts = listOf(checking, savings, investment),
                accountTransactions = listOf(accountTx),
                savingsGoals = listOf(goal),
                goalContributions = listOf(goalContrib),
                debts = listOf(debt),
                debtPromos = listOf(promo),
                budgetItems = listOf(item, paybackItem),
                occurrences = listOf(occurrence),
                debtTransactions = listOf(tx)
            )
        )
        val decoded = BackupManager.decodeBackup(encoded).getOrThrow()

        assertEquals("1337 Budgeting", decoded.appName)
        assertEquals(9, decoded.schemaVersion)
        assertEquals(listOf(checking, savings, investment), decoded.bankAccounts)
        assertEquals(listOf(accountTx), decoded.accountTransactions)
        assertEquals(listOf(goal), decoded.savingsGoals)
        assertEquals(listOf(goalContrib), decoded.goalContributions)
        assertEquals(listOf(debt), decoded.debts)
        assertEquals(listOf(promo), decoded.debtPromos)
        assertEquals(listOf(item, paybackItem), decoded.budgetItems)
        assertEquals(listOf(occurrence), decoded.occurrences)
        assertEquals(listOf(tx), decoded.debtTransactions)
    }

    @Test
    fun backupLegacySchemas_v1V2V5DecodeCleanlyUnderV6() {
        val v1Json = """
            {
              "schemaVersion": 1,
              "appName": "1337 Budgeting",
              "exportedAtEpochMillis": 1700000000000,
              "debts": [],
              "budgetItems": [],
              "occurrences": [],
              "debtTransactions": []
            }
        """.trimIndent().toByteArray(Charsets.UTF_8)

        val decodedV1 = BackupManager.decodeBackup(v1Json).getOrThrow()
        assertEquals(1, decodedV1.schemaVersion)
        assertTrue(decodedV1.bankAccounts.isEmpty())
        assertTrue(decodedV1.savingsGoals.isEmpty())
        assertTrue(decodedV1.debtPromos.isEmpty())

        val v2Json = """
            {
              "schemaVersion": 2,
              "appName": "1337 Budgeting",
              "exportedAtEpochMillis": 1700000000000,
              "bankAccounts": [],
              "accountTransactions": [],
              "savingsGoals": [],
              "goalContributions": [],
              "debts": [],
              "budgetItems": [],
              "occurrences": [],
              "debtTransactions": []
            }
        """.trimIndent().toByteArray(Charsets.UTF_8)

        val decodedV2 = BackupManager.decodeBackup(v2Json).getOrThrow()
        assertEquals(2, decodedV2.schemaVersion)
        assertTrue(decodedV2.debtPromos.isEmpty())

        val v5Json = """
            {
              "schemaVersion": 5,
              "appName": "1337 Budgeting",
              "exportedAtEpochMillis": 1730000000000,
              "bankAccounts": [
                {
                  "id": 1,
                  "name": "Checking",
                  "type": "CHECKING",
                  "balanceCents": 100000,
                  "isDefaultForBills": true
                }
              ],
              "accountTransactions": [],
              "savingsGoals": [],
              "goalContributions": [],
              "debts": [],
              "debtPromos": [],
              "budgetItems": [],
              "occurrences": [],
              "debtTransactions": []
            }
        """.trimIndent().toByteArray(Charsets.UTF_8)

        val decodedV5 = BackupManager.decodeBackup(v5Json).getOrThrow()
        assertEquals(5, decodedV5.schemaVersion)
        assertEquals(1, decodedV5.bankAccounts.size)
        assertEquals("Checking", decodedV5.bankAccounts.first().name)
    }

    @Test
    fun backupToImportReviewDraft_detectsConflictsForMergeMode() {
        val existingDebt = DebtEntity(
            id = 5L,
            name = "Chase Freedom",
            originalBalanceCents = 400_000L,
            currentBalanceCents = 300_000L,
            aprBasisPoints = 2299
        )
        val existingItem = BudgetItemEntity(
            id = 12L,
            title = "Apartment Rent",
            amountCents = 180_000L,
            kind = ItemKind.BILL,
            frequency = RecurrenceFrequency.MONTHLY,
            dayOfMonth = 1,
            startDateEpochDay = LocalDate.of(2026, 1, 1).toEpochDay()
        )
        val newItem = BudgetItemEntity(
            id = 99L,
            title = "Internet Fiber",
            amountCents = 8_000L,
            kind = ItemKind.BILL,
            frequency = RecurrenceFrequency.MONTHLY,
            dayOfMonth = 15,
            startDateEpochDay = LocalDate.of(2026, 1, 1).toEpochDay()
        )
        val backupDebt = existingDebt.copy(id = 77L, currentBalanceCents = 250_000L)
        val backupPromo = DebtPromoEntity(
            id = 88L,
            debtId = 77L,
            name = "Appliance 18mo 0%",
            originalBalanceCents = 150_000L,
            currentBalanceCents = 100_000L,
            financingMonths = 18,
            startDateEpochDay = LocalDate.of(2026, 6, 1).toEpochDay(),
            promoEndDateEpochDay = LocalDate.of(2027, 12, 1).toEpochDay()
        )

        val backup = BudgetBackupFile(
            debts = listOf(backupDebt),
            debtPromos = listOf(backupPromo),
            budgetItems = listOf(existingItem.copy(id = 50L, amountCents = 190_000L), newItem)
        )

        val draft = BackupManager.toImportReviewDraft(
            backup = backup,
            sourceLabel = "my_backup.bak",
            existingItems = listOf(existingItem),
            existingDebts = listOf(existingDebt)
        )

        assertEquals(ImportSourceType.BACKUP_MERGE, draft.sourceType)
        assertEquals(2, draft.items.size)
        assertEquals(1, draft.debts.size)
        assertEquals(1, draft.promos.size)
        assertEquals("Chase Freedom", draft.promos.first().parentDebtName)

        val rentDraft = draft.items.first { it.title == "Apartment Rent" }
        assertEquals(12L, rentDraft.conflictExistingId)
        assertEquals(ConflictResolutionMode.OVERWRITE_EXISTING, rentDraft.conflictResolution)

        val internetDraft = draft.items.first { it.title == "Internet Fiber" }
        assertNull(internetDraft.conflictExistingId)

        val debtDraft = draft.debts.first()
        assertNotNull(debtDraft.conflictExistingId)
        assertEquals(5L, debtDraft.conflictExistingId)
    }

    @Test
    fun spreadsheetExporter_generatesValidSixSheetXlsxWithPaycheckPlanAccountsAndPromos() {
        val ym = YearMonth.of(2026, 11)
        val account = BankAccountEntity(
            id = 1L,
            name = "Main Checking",
            type = BankAccountType.CHECKING,
            balanceCents = 250_000L
        )
        val goal = SavingsGoalEntity(
            id = 1L,
            name = "Japan Trip",
            targetAmountCents = 300_000L,
            savedAmountCents = 50_000L,
            targetDateEpochDay = LocalDate.of(2027, 5, 1).toEpochDay(),
            includeInPaycheckPlan = true
        )
        val debt = DebtEntity(
            id = 1L,
            name = "Amex Card",
            originalBalanceCents = 400_000L,
            currentBalanceCents = 350_000L,
            aprBasisPoints = 1999
        )
        val promo = DebtPromoEntity(
            id = 1L,
            debtId = 1L,
            name = "Furniture 12mo 0%",
            originalBalanceCents = 120_000L,
            currentBalanceCents = 100_000L,
            financingMonths = 12,
            startDateEpochDay = LocalDate.of(2026, 9, 1).toEpochDay(),
            promoEndDateEpochDay = LocalDate.of(2027, 9, 1).toEpochDay()
        )
        val payroll = BudgetItemEntity(
            id = 1L,
            title = "Payroll",
            amountCents = 300_000L,
            kind = ItemKind.PAYROLL,
            frequency = RecurrenceFrequency.MONTHLY,
            scheduleMode = MonthlyScheduleMode.NTH_WEEKDAY,
            dayOfWeek = 5,
            weekOrdinalsCsv = "2,4",
            startDateEpochDay = LocalDate.of(2026, 11, 1).toEpochDay()
        )
        val rent = BudgetItemEntity(
            id = 2L,
            title = "Rent",
            amountCents = 180_000L,
            kind = ItemKind.BILL,
            frequency = RecurrenceFrequency.MONTHLY,
            scheduleMode = MonthlyScheduleMode.DAY_OF_MONTH,
            dayOfMonth = 28,
            startDateEpochDay = LocalDate.of(2026, 11, 1).toEpochDay()
        )
        val items = listOf(payroll, rent)
        val occs = RecurrenceCalculator.generateOccurrencesForMonth(items, emptyList(), ym)
        val plan = PaycheckPlanner.buildMonthlyPlan(
            selectedMonth = ym,
            items = items,
            records = emptyList(),
            goals = listOf(goal),
            goalContributions = emptyList(),
            accounts = listOf(account),
            today = LocalDate.of(2026, 11, 1)
        )
        val bytes = SpreadsheetExporter.exportToXlsx(
            yearMonth = ym,
            occurrences = occs,
            items = items,
            debts = listOf(debt),
            debtPromos = listOf(promo),
            accounts = listOf(account),
            paycheckPlan = plan
        )

        val entries = TestFixtures.unzipEntriesToText(bytes)

        assertTrue(entries.containsKey("xl/workbook.xml"))
        assertTrue(entries.containsKey("xl/worksheets/sheet1.xml"))
        assertTrue(entries.containsKey("xl/worksheets/sheet2.xml"))
        assertTrue(entries.containsKey("xl/worksheets/sheet3.xml"))
        assertTrue(entries.containsKey("xl/worksheets/sheet4.xml"))
        assertTrue(entries.containsKey("xl/worksheets/sheet5.xml"))
        assertTrue(entries.containsKey("xl/worksheets/sheet6.xml"))
        assertTrue(entries["xl/worksheets/sheet2.xml"]!!.contains("SUM(H2:H"))
        assertTrue(entries["xl/worksheets/sheet2.xml"]!!.contains("SUM(I2:I"))
        assertTrue(entries["xl/worksheets/sheet3.xml"]!!.contains("Save "))
        assertTrue(entries["xl/worksheets/sheet3.xml"]!!.contains("-SUM(G"))
        assertTrue(entries["xl/worksheets/sheet4.xml"]!!.contains("Main Checking"))
        assertTrue(entries["xl/worksheets/sheet4.xml"]!!.contains("Japan Trip"))
        assertTrue(entries["xl/worksheets/sheet6.xml"]!!.contains("Amex Card"))
        assertTrue(entries["xl/worksheets/sheet6.xml"]!!.contains("Furniture 12mo 0%"))
    }

    @Test
    fun backupRoundTrip_gzipCompressesHighVolumeTransactionsLosslessly() {
        val checking = BankAccountEntity(
            id = 1L,
            name = "Primary Checking",
            type = BankAccountType.CHECKING,
            balanceCents = 425_000L
        )
        val baseEpoch = LocalDate.of(2024, 1, 1).toEpochDay()
        val manyTxs = (1..350).map { i ->
            AccountTransactionEntity(
                id = i.toLong(),
                accountId = 1L,
                type = if (i % 10 == 0) AccountTransactionType.INCOME_DEPOSIT else AccountTransactionType.BILL_PAYMENT,
                amountCents = if (i % 10 == 0) 210_000L else -((i % 95) * 100L + 499L),
                balanceAfterCents = 425_000L,
                dateEpochDay = baseEpoch + (i % 350),
                note = "Merchant #$i POS Purchase",
                externalTransactionId = "SFIN_TX_$i",
                isPending = i == 350
            )
        }

        val encoded = BackupManager.encodeBackup(
            BackupSnapshot(
                bankAccounts = listOf(checking),
                accountTransactions = manyTxs
            )
        )

        // Verify GZIP magic header (0x1f, 0x8b) and high compression efficiency
        assertTrue("Expected GZIP magic bytes", encoded.size >= 2 && encoded[0] == 0x1f.toByte() && encoded[1] == 0x8b.toByte())
        assertTrue("Expected compact GZIP payload (<25 KB for 350 txs), got ${encoded.size}", encoded.size < 25_000)

        val decoded = BackupManager.decodeBackup(encoded).getOrThrow()
        assertEquals(9, decoded.schemaVersion)
        assertEquals(350, decoded.accountTransactions.size)
        assertEquals("SFIN_TX_1", decoded.accountTransactions.first().externalTransactionId)
        assertEquals("SFIN_TX_350", decoded.accountTransactions.last().externalTransactionId)
        assertTrue(decoded.accountTransactions.last().isPending)
    }

    @Test
    fun backupV8RoundTrip_preservesPriorityRanksAndPaycheckDebtPaymentsAndDecodesV7LegacyCleanly() {
        val priorityDebt = DebtEntity(
            id = 10L,
            name = "Priority Visa",
            debtType = DebtAccountType.CREDIT_CARD,
            originalBalanceCents = 0L,
            currentBalanceCents = 250_000L,
            aprBasisPoints = 2499,
            priorityRank = 1
        )
        val payment = PaycheckDebtPaymentEntity(
            id = 5L,
            debtId = 10L,
            paycheckKey = "1_${LocalDate.of(2026, 11, 13).toEpochDay()}",
            amountCents = 40_000L,
            dateEpochDay = LocalDate.of(2026, 11, 13).toEpochDay(),
            note = "Priority payoff"
        )

        val encoded = BackupManager.encodeBackup(
            BackupSnapshot(
                debts = listOf(priorityDebt),
                paycheckDebtPayments = listOf(payment)
            )
        )
        val decoded = BackupManager.decodeBackup(encoded).getOrThrow()
        assertEquals(9, decoded.schemaVersion)
        assertEquals(1, decoded.debts.single().priorityRank)
        assertEquals(listOf(payment), decoded.paycheckDebtPayments)

        // Legacy v7 JSON without priorityRank or paycheckDebtPayments decodes cleanly with defaults
        val v7Json = """
            {
              "schemaVersion": 7,
              "appName": "1337 Budgeting",
              "exportedAtEpochMillis": 1750000000000,
              "bankAccounts": [],
              "accountTransactions": [],
              "savingsGoals": [],
              "goalContributions": [],
              "debts": [
                {
                  "id": 10,
                  "name": "Legacy Card",
                  "debtType": "CREDIT_CARD",
                  "originalBalanceCents": 0,
                  "currentBalanceCents": 150000,
                  "aprBasisPoints": 1999,
                  "minimumPaymentCents": 5000,
                  "dueDayOfMonth": 15,
                  "autoIncrementMonthlyInterest": false,
                  "interestDayOfMonth": 1,
                  "notes": ""
                }
              ],
              "debtPromos": [],
              "budgetItems": [],
              "occurrences": [],
              "debtTransactions": []
            }
        """.trimIndent().toByteArray(Charsets.UTF_8)
        val decodedV7 = BackupManager.decodeBackup(v7Json).getOrThrow()
        assertEquals(7, decodedV7.schemaVersion)
        assertEquals(0, decodedV7.debts.single().priorityRank)
        assertTrue(decodedV7.paycheckDebtPayments.isEmpty())
    }

    @Test
    fun spreadsheetExporter_includesPriorityDebtPayoffRowsInPaycheckPlanSheetAndCsv() {
        val ym = YearMonth.of(2026, 11)
        val payroll = BudgetItemEntity(
            id = 1L,
            title = "Payroll",
            amountCents = 250_000L,
            kind = ItemKind.PAYROLL,
            frequency = RecurrenceFrequency.MONTHLY,
            scheduleMode = MonthlyScheduleMode.NTH_WEEKDAY,
            dayOfWeek = 5,
            weekOrdinalsCsv = "2,4",
            startDateEpochDay = LocalDate.of(2026, 11, 1).toEpochDay()
        )
        val priorityDebt = DebtEntity(
            id = 7L,
            name = "Sapphire Visa",
            debtType = DebtAccountType.CREDIT_CARD,
            originalBalanceCents = 0L,
            currentBalanceCents = 300_000L,
            aprBasisPoints = 2499,
            priorityRank = 1
        )
        val items = listOf(payroll)
        val occs = RecurrenceCalculator.generateOccurrencesForMonth(items, emptyList(), ym)
        val plan = PaycheckPlanner.buildMonthlyPlan(
            selectedMonth = ym,
            items = items,
            records = emptyList(),
            goals = emptyList(),
            goalContributions = emptyList(),
            accounts = emptyList(),
            debts = listOf(priorityDebt),
            maxAllocationPercent = 90,
            today = LocalDate.of(2026, 11, 1)
        )

        val xlsxBytes = SpreadsheetExporter.exportToXlsx(
            yearMonth = ym,
            occurrences = occs,
            items = items,
            debts = listOf(priorityDebt),
            debtPromos = emptyList(),
            accounts = emptyList(),
            paycheckPlan = plan
        )
        val entries = TestFixtures.unzipEntriesToText(xlsxBytes)
        val sheet3 = entries["xl/worksheets/sheet3.xml"]!!
        assertTrue("Expected Priority #1 rank tag in XLSX Paycheck Plan", sheet3.contains("Priority #1"))
        assertTrue("Expected Priority Debt: Sapphire Visa in XLSX Paycheck Plan", sheet3.contains("Priority Debt: Sapphire Visa"))

        val csv = SpreadsheetExporter.exportToCsv(
            yearMonth = ym,
            occurrences = occs,
            debts = listOf(priorityDebt),
            accounts = emptyList(),
            paycheckPlan = plan,
            debtPromos = emptyList()
        ).toString(Charsets.UTF_8)
        assertTrue("Expected Priority #1 rank tag in CSV Paycheck Plan", csv.contains("Priority #1"))
        assertTrue("Expected Priority Debt: Sapphire Visa in CSV Paycheck Plan", csv.contains("Priority Debt: Sapphire Visa"))
    }

    @Test
    fun formatters_normalizeNameAndParseDollarsToCentsOrNullHandleAllEdgeCases() {
        assertEquals("chase sapphire preferred", Formatters.normalizeName("  Chase   Sapphire\tPreferred  "))
        assertEquals(123_456L, Formatters.parseDollarsToCentsOrNull("$1,234.56"))
        assertEquals(-45_000L, Formatters.parseDollarsToCentsOrNull("($450.00)"))
        assertEquals(9_999L, Formatters.parseDollarsToCentsOrNull("+99.99"))
        assertNull(Formatters.parseDollarsToCentsOrNull(""))
        assertNull(Formatters.parseDollarsToCentsOrNull("N/A"))
        assertNull(Formatters.parseDollarsToCentsOrNull("—"))
    }

    @Test
    fun backupV9RoundTrip_preservesMinPaycheckDateAndDecodesV8LegacyCleanly() {
        val delayedOcc = OccurrenceRecordEntity(
            id = 42L,
            budgetItemId = 3L,
            scheduledDateEpochDay = LocalDate.of(2026, 11, 10).toEpochDay(),
            actualAmountCents = 18_500L,
            isCompleted = false,
            overrideDateEpochDay = LocalDate.of(2026, 11, 20).toEpochDay(),
            minPaycheckDateEpochDay = LocalDate.of(2026, 11, 20).toEpochDay(),
            note = "Delayed to Nov 20 check"
        )

        val encoded = BackupManager.encodeBackup(
            BackupSnapshot(occurrences = listOf(delayedOcc))
        )
        val decoded = BackupManager.decodeBackup(encoded).getOrThrow()
        assertEquals(9, decoded.schemaVersion)
        assertEquals(listOf(delayedOcc), decoded.occurrences)

        // Legacy v8 backup without minPaycheckDateEpochDay decodes cleanly with null default
        val v8Json = """
            {
              "schemaVersion": 8,
              "appName": "1337 Budgeting",
              "exportedAtEpochMillis": 1760000000000,
              "bankAccounts": [],
              "accountTransactions": [],
              "savingsGoals": [],
              "goalContributions": [],
              "debts": [],
              "debtPromos": [],
              "paycheckDebtPayments": [],
              "budgetItems": [],
              "occurrences": [
                {
                  "id": 9,
                  "budgetItemId": 2,
                  "scheduledDateEpochDay": 20767,
                  "actualAmountCents": 15000,
                  "isCompleted": false,
                  "isSkipped": false,
                  "overrideDateEpochDay": 20777,
                  "note": "Legacy move"
                }
              ],
              "debtTransactions": []
            }
        """.trimIndent().toByteArray(Charsets.UTF_8)

        val decodedV8 = BackupManager.decodeBackup(v8Json).getOrThrow()
        assertEquals(8, decodedV8.schemaVersion)
        assertNull(decodedV8.occurrences.single().minPaycheckDateEpochDay)
        assertEquals(20777L, decodedV8.occurrences.single().overrideDateEpochDay)
    }

    @Test
    fun backupToImportReviewDraft_matchesSimpleFinIdAndDisablesAutoInterestOnSyncedDebts() {
        val existingAcc = BankAccountEntity(
            id = 5L,
            name = "My Renamed Checking",
            type = BankAccountType.CHECKING,
            balanceCents = 100_000L,
            simpleFinAccountId = "SF-ACC-1"
        )
        val existingDebt = DebtEntity(
            id = 6L,
            name = "My Renamed Card",
            debtType = DebtAccountType.CREDIT_CARD,
            originalBalanceCents = 0L,
            currentBalanceCents = 50_000L,
            simpleFinAccountId = "SF-DEBT-1"
        )
        val backup = BudgetBackupFile(
            bankAccounts = listOf(
                BankAccountEntity(
                    id = 99L,
                    name = "Original Checking Name",
                    type = BankAccountType.CHECKING,
                    balanceCents = 250_000L,
                    simpleFinAccountId = " SF-ACC-1 "
                )
            ),
            debts = listOf(
                DebtEntity(
                    id = 88L,
                    name = "Original Card Name",
                    debtType = DebtAccountType.CREDIT_CARD,
                    originalBalanceCents = 0L,
                    currentBalanceCents = 75_000L,
                    autoIncrementMonthlyInterest = true,
                    simpleFinAccountId = " SF-DEBT-1 "
                )
            )
        )

        val draft = BackupManager.toImportReviewDraft(
            backup = backup,
            existingItems = emptyList(),
            existingDebts = listOf(existingDebt),
            existingPromos = emptyList(),
            existingAccounts = listOf(existingAcc),
            existingGoals = emptyList()
        )

        val accDraft = draft.accounts.single()
        assertEquals(5L, accDraft.conflictExistingId)
        assertEquals("SF-ACC-1", accDraft.simpleFinAccountId)

        val debtDraft = draft.debts.single()
        assertEquals(6L, debtDraft.conflictExistingId)
        assertEquals("SF-DEBT-1", debtDraft.simpleFinAccountId)
        assertEquals(false, debtDraft.autoIncrementMonthlyInterest)
    }

    @Test
    fun spreadsheetExporter_csvIncludesLinkedPromoPaymentsAndOmitsZeroBalancePromos() {
        val ym = YearMonth.of(2026, 11)
        val debt = TestFixtures.debt(id = 1L, name = "Best Buy Visa", currentBalanceCents = 150_000L)
        val activePromo = TestFixtures.debtPromo(id = 10L, debtId = 1L, name = "TV 12mo 0%", currentBalanceCents = 60_000L)
        val zeroPromo = TestFixtures.debtPromo(id = 11L, debtId = 1L, name = "Paid Off Promo", currentBalanceCents = 0L)
        val promoPaymentItem = TestFixtures.monthlyBill(
            id = 5L,
            title = "Best Buy Visa — TV 12mo 0%",
            amountCents = 10_000L,
            kind = ItemKind.DEBT_PAYMENT,
            linkedDebtId = 1L,
            linkedPromoId = 10L
        )
        val items = listOf(promoPaymentItem)
        val occs = RecurrenceCalculator.generateOccurrencesForMonth(items, emptyList(), ym)

        val csv = SpreadsheetExporter.exportToCsv(
            yearMonth = ym,
            occurrences = occs,
            items = items,
            debts = listOf(debt),
            accounts = emptyList(),
            paycheckPlan = null,
            debtPromos = listOf(activePromo, zeroPromo)
        ).toString(Charsets.UTF_8)

        assertTrue("Expected active promo in CSV", csv.contains("TV 12mo 0%"))
        assertTrue("Expected linked monthly payment ($100.00) in CSV promo row", csv.contains("100.00"))
        assertFalse("Expected $0.00 promo omitted defensively from CSV", csv.contains("Paid Off Promo"))
    }
}
