package com.danielsapps.budget1337

import com.danielsapps.budget1337.data.local.AccountTransactionEntity
import com.danielsapps.budget1337.data.local.GoalContributionEntity
import com.danielsapps.budget1337.data.local.PaycheckDebtPaymentEntity
import com.danielsapps.budget1337.data.model.AccountTransactionType
import com.danielsapps.budget1337.data.model.BankAccountType
import com.danielsapps.budget1337.data.model.DebtAccountType
import com.danielsapps.budget1337.data.model.ItemKind
import com.danielsapps.budget1337.data.repository.AccountMergeEngine
import com.danielsapps.budget1337.data.repository.AccountReclassificationEngine
import com.danielsapps.budget1337.data.repository.BackupSnapshot
import com.danielsapps.budget1337.data.repository.ImportAndBackupEngine
import com.danielsapps.budget1337.data.repository.OccurrenceLedgerEngine
import com.danielsapps.budget1337.data.repository.SimpleFinSyncEngine
import com.danielsapps.budget1337.export.BackupManager
import com.danielsapps.budget1337.export.ConflictResolutionMode
import com.danielsapps.budget1337.export.MergeTargetKind
import com.danielsapps.budget1337.sync.SimpleFinAccount
import com.danielsapps.budget1337.sync.SimpleFinAccountSet
import com.danielsapps.budget1337.sync.SimpleFinOrg
import com.danielsapps.budget1337.sync.SimpleFinTransaction
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset

class RepositoryEnginesTest {

    private fun createEngines(store: FakeBudgetDataStore): EngineBundle {
        val ledger = OccurrenceLedgerEngine(
            accountGoalDao = store.accountGoalDao,
            debtDao = store.debtDao,
            scheduleDao = store.scheduleDao,
            txDao = store.txDao
        )
        val reclassifier = AccountReclassificationEngine(
            accountGoalDao = store.accountGoalDao,
            debtDao = store.debtDao,
            scheduleDao = store.scheduleDao,
            txDao = store.txDao,
            txRunner = store.txRunner
        )
        val syncEngine = SimpleFinSyncEngine(
            accountGoalDao = store.accountGoalDao,
            debtDao = store.debtDao,
            scheduleDao = store.scheduleDao,
            txDao = store.txDao,
            txRunner = store.txRunner,
            ledger = ledger
        )
        val mergeEngine = AccountMergeEngine(
            accountGoalDao = store.accountGoalDao,
            debtDao = store.debtDao,
            scheduleDao = store.scheduleDao,
            txDao = store.txDao,
            txRunner = store.txRunner,
            ledger = ledger,
            simpleFinSyncEngine = lazyOf(syncEngine),
            reclassifier = lazyOf(reclassifier)
        )
        val importEngine = ImportAndBackupEngine(
            accountGoalDao = store.accountGoalDao,
            debtDao = store.debtDao,
            scheduleDao = store.scheduleDao,
            txDao = store.txDao,
            txRunner = store.txRunner,
            ledger = ledger,
            simpleFinSyncEngine = lazyOf(syncEngine),
            reclassifier = lazyOf(reclassifier)
        )
        return EngineBundle(ledger, reclassifier, syncEngine, mergeEngine, importEngine)
    }

    private data class EngineBundle(
        val ledger: OccurrenceLedgerEngine,
        val reclassifier: AccountReclassificationEngine,
        val syncEngine: SimpleFinSyncEngine,
        val mergeEngine: AccountMergeEngine,
        val importEngine: ImportAndBackupEngine
    )

    @Test
    fun occurrenceLedgerEngine_appliesAndReversesManualBalances_butNeverMutatesSimpleFinBalances() = runTest {
        val store = FakeBudgetDataStore()
        val engines = createEngines(store)

        val manualCheckingId = store.accountGoalDao.insertBankAccount(
            TestFixtures.bankAccount(name = "Manual Checking", balanceCents = 100_000L)
        )
        val sfinCheckingId = store.accountGoalDao.insertBankAccount(
            TestFixtures.bankAccount(name = "Synced Checking", balanceCents = 200_000L, simpleFinAccountId = "SF-CHK-1")
        )
        val manualDebtId = store.debtDao.insertDebt(
            TestFixtures.debt(name = "Manual Card", currentBalanceCents = 80_000L)
        )
        val sfinDebtId = store.debtDao.insertDebt(
            TestFixtures.debt(name = "Synced Card", currentBalanceCents = 90_000L, simpleFinAccountId = "SF-CC-1")
        )
        val sfinPromoId = store.debtDao.insertDebtPromo(
            TestFixtures.debtPromo(debtId = sfinDebtId, originalBalanceCents = 50_000L, currentBalanceCents = 50_000L)
        )

        // 1. Manual account + manual debt payment
        val manualItemId = store.scheduleDao.insertBudgetItem(
            TestFixtures.monthlyBill(
                id = 0L,
                title = "Card Payment",
                amountCents = 20_000L,
                kind = ItemKind.DEBT_PAYMENT,
                linkedAccountId = manualCheckingId,
                linkedDebtId = manualDebtId
            )
        )
        val manualItem = store.scheduleDao.getBudgetItemById(manualItemId)!!
        val appliedManual = engines.ledger.applyOccurrenceCompletionSideEffects(
            item = manualItem,
            amountAbsCents = 20_000L,
            effectiveDate = LocalDate.of(2026, 11, 15),
            debtNotePrefix = "Paid: ",
            accountNote = "Card Payment"
        )
        assertNotNull(appliedManual.accountTransactionId)
        assertNotNull(appliedManual.debtTransactionId)
        assertEquals(80_000L, store.accountGoalDao.getBankAccountById(manualCheckingId)!!.balanceCents)
        assertEquals(60_000L, store.debtDao.getDebtById(manualDebtId)!!.currentBalanceCents)

        val manualOcc = TestFixtures.occurrenceRecord(
            budgetItemId = manualItemId,
            scheduledDate = LocalDate.of(2026, 11, 15),
            actualAmountCents = 20_000L,
            isCompleted = true,
            linkedAccountTransactionId = appliedManual.accountTransactionId,
            linkedDebtTransactionId = appliedManual.debtTransactionId
        )
        engines.ledger.reverseOccurrenceSideEffects(manualOcc, manualItem)
        assertEquals(100_000L, store.accountGoalDao.getBankAccountById(manualCheckingId)!!.balanceCents)
        assertEquals(80_000L, store.debtDao.getDebtById(manualDebtId)!!.currentBalanceCents)
        assertNull(store.txDao.getAccountTransactionById(appliedManual.accountTransactionId!!))
        assertNull(store.txDao.getDebtTransactionById(appliedManual.debtTransactionId!!))

        // 2. SimpleFIN-synced account + SimpleFIN-synced debt with 0% promo:
        //    parent balances MUST stay unchanged (total-only invariant), while local 0% promo still tracks payments & reverses cleanly!
        val sfinItemId = store.scheduleDao.insertBudgetItem(
            TestFixtures.monthlyBill(
                id = 0L,
                title = "Synced Promo Payment",
                amountCents = 15_000L,
                kind = ItemKind.DEBT_PAYMENT,
                linkedAccountId = sfinCheckingId,
                linkedDebtId = sfinDebtId,
                linkedPromoId = sfinPromoId
            )
        )
        val sfinItem = store.scheduleDao.getBudgetItemById(sfinItemId)!!
        val appliedSfin = engines.ledger.applyOccurrenceCompletionSideEffects(
            item = sfinItem,
            amountAbsCents = 15_000L,
            effectiveDate = LocalDate.of(2026, 11, 15),
            debtNotePrefix = "Paid: ",
            accountNote = "Synced Promo Payment"
        )
        assertNull(appliedSfin.accountTransactionId)
        assertNull(appliedSfin.debtTransactionId)
        assertEquals(200_000L, store.accountGoalDao.getBankAccountById(sfinCheckingId)!!.balanceCents)
        assertEquals(90_000L, store.debtDao.getDebtById(sfinDebtId)!!.currentBalanceCents)
        assertEquals(35_000L, store.debtDao.getDebtPromoById(sfinPromoId)!!.currentBalanceCents)

        val sfinOcc = TestFixtures.occurrenceRecord(
            budgetItemId = sfinItemId,
            scheduledDate = LocalDate.of(2026, 11, 15),
            actualAmountCents = 15_000L,
            isCompleted = true
        )
        engines.ledger.reverseOccurrenceSideEffects(sfinOcc, sfinItem)
        assertEquals(200_000L, store.accountGoalDao.getBankAccountById(sfinCheckingId)!!.balanceCents)
        assertEquals(90_000L, store.debtDao.getDebtById(sfinDebtId)!!.currentBalanceCents)
        assertEquals(50_000L, store.debtDao.getDebtPromoById(sfinPromoId)!!.currentBalanceCents)
    }

    @Test
    fun reclassifier_migratesTransactionsAndRemapsNonFkOccurrenceLinksInBothDirections() = runTest {
        val store = FakeBudgetDataStore()
        val engines = createEngines(store)

        val accountId = store.accountGoalDao.insertBankAccount(
            TestFixtures.bankAccount(name = "Misclassified Card", balanceCents = -75_000L, simpleFinAccountId = "SF-RECLASS-1")
        )
        val billId = store.scheduleDao.insertBudgetItem(
            TestFixtures.monthlyBill(id = 0L, title = "Card Autopay", linkedAccountId = accountId)
        )
        val accTxId = store.txDao.insertAccountTransaction(
            AccountTransactionEntity(
                accountId = accountId,
                type = AccountTransactionType.BILL_PAYMENT,
                amountCents = -10_000L,
                balanceAfterCents = -75_000L,
                dateEpochDay = LocalDate.of(2026, 11, 10).toEpochDay(),
                note = "Autopay"
            )
        )
        val occId = store.scheduleDao.insertOccurrence(
            TestFixtures.occurrenceRecord(
                budgetItemId = billId,
                scheduledDate = LocalDate.of(2026, 11, 10),
                isCompleted = true,
                linkedAccountTransactionId = accTxId
            )
        )
        val goalId = store.accountGoalDao.insertSavingsGoal(
            TestFixtures.savingsGoal(name = "Goal", linkedAccountId = accountId)
        )
        val contribId = store.accountGoalDao.insertGoalContribution(
            GoalContributionEntity(
                goalId = goalId,
                amountCents = 5_000L,
                dateEpochDay = LocalDate.of(2026, 11, 10).toEpochDay(),
                sourceAccountTransactionId = accTxId
            )
        )

        // BankAccount -> Debt
        val newDebtId = engines.reclassifier.convertBankAccountToDebt(accountId, DebtAccountType.CREDIT_CARD)
        assertNull(store.accountGoalDao.getBankAccountById(accountId))
        val createdDebt = store.debtDao.getDebtById(newDebtId)!!
        assertEquals(75_000L, createdDebt.currentBalanceCents)
        assertEquals("SF-RECLASS-1", createdDebt.simpleFinAccountId)
        assertFalse(createdDebt.autoIncrementMonthlyInterest)

        val migratedDebtTxs = store.txDao.getDebtTransactionsForDebtChunkAfter(newDebtId, 0L, 50)
        assertEquals(1, migratedDebtTxs.size)
        val remappedOccAfterToDebt = store.occurrences[occId]!!
        assertNull(remappedOccAfterToDebt.linkedAccountTransactionId)
        assertEquals(migratedDebtTxs.single().id, remappedOccAfterToDebt.linkedDebtTransactionId)
        assertNull(store.accountGoalDao.getGoalContributionById(contribId)!!.sourceAccountTransactionId)
        val relinkedItem = store.scheduleDao.getBudgetItemById(billId)!!
        assertNull(relinkedItem.linkedAccountId)
        assertEquals(newDebtId, relinkedItem.linkedDebtId)

        // Debt -> BankAccount (round-trip)
        val paycheckDebtPayId = store.debtDao.insertPaycheckDebtPayment(
            PaycheckDebtPaymentEntity(
                debtId = newDebtId,
                paycheckKey = "1_20760",
                amountCents = 10_000L,
                dateEpochDay = LocalDate.of(2026, 11, 10).toEpochDay(),
                debtTransactionId = migratedDebtTxs.single().id
            )
        )
        val newAccountId = engines.reclassifier.convertDebtToBankAccount(newDebtId, BankAccountType.CHECKING)
        assertNull(store.debtDao.getDebtById(newDebtId))
        val recreatedAcc = store.accountGoalDao.getBankAccountById(newAccountId)!!
        assertEquals("SF-RECLASS-1", recreatedAcc.simpleFinAccountId)
        val migratedAccTxs = store.txDao.getAccountTransactionsForAccountChunkAfter(newAccountId, 0L, 50)
        assertEquals(1, migratedAccTxs.size)
        val remappedOccAfterToAcc = store.occurrences[occId]!!
        assertNull(remappedOccAfterToAcc.linkedDebtTransactionId)
        assertEquals(migratedAccTxs.single().id, remappedOccAfterToAcc.linkedAccountTransactionId)
        // PaycheckDebtPayment cascaded with debt deletion
        assertNull(store.paycheckDebtPayments[paycheckDebtPayId])
    }

    @Test
    fun accountMergeEngine_keepsSimpleFinOnConflictPreservesLocalMetadataAndDisablesAutoInterest() = runTest {
        val store = FakeBudgetDataStore()
        val engines = createEngines(store)

        // Same-table Debt merge: local debt has APR, minimum, priority, autoInterest=true, linked bill & promo
        val localDebtId = store.debtDao.insertDebt(
            TestFixtures.debt(
                name = "Old Chase Card",
                debtType = DebtAccountType.LOAN,
                currentBalanceCents = 120_000L,
                aprBasisPoints = 2399,
                minimumPaymentCents = 5_000L,
                dueDayOfMonth = 21,
                autoIncrementMonthlyInterest = true,
                priorityRank = 1,
                notes = "Local debt note"
            )
        )
        val sfinDebtId = store.debtDao.insertDebt(
            TestFixtures.debt(
                name = "Chase Sapphire Preferred",
                debtType = DebtAccountType.CREDIT_CARD,
                currentBalanceCents = 148_500L,
                aprBasisPoints = 0,
                minimumPaymentCents = 0L,
                dueDayOfMonth = 1,
                autoIncrementMonthlyInterest = false,
                priorityRank = 0,
                simpleFinAccountId = "SF-CHASE-CC",
                notes = "Chase"
            )
        )
        val promoId = store.debtDao.insertDebtPromo(TestFixtures.debtPromo(debtId = localDebtId, name = "0% Balance Transfer"))
        val billId = store.scheduleDao.insertBudgetItem(
            TestFixtures.monthlyBill(id = 0L, title = "Chase Autopay", kind = ItemKind.DEBT_PAYMENT, linkedDebtId = localDebtId)
        )

        val result = engines.mergeEngine.mergeLocalWithExistingSimpleFin(
            localKind = MergeTargetKind.DEBT,
            localId = localDebtId,
            simpleFinKind = MergeTargetKind.DEBT,
            simpleFinId = sfinDebtId
        )

        assertEquals(MergeTargetKind.DEBT, result.mergedKind)
        assertEquals(sfinDebtId, result.mergedId)
        assertNull(store.debtDao.getDebtById(localDebtId))

        val merged = store.debtDao.getDebtById(sfinDebtId)!!
        // SimpleFIN wins on conflicting values
        assertEquals("Chase Sapphire Preferred", merged.name)
        assertEquals(DebtAccountType.CREDIT_CARD, merged.debtType)
        assertEquals(148_500L, merged.currentBalanceCents)
        assertEquals("Chase", merged.notes)
        assertEquals("SF-CHASE-CC", merged.simpleFinAccountId)
        // Auto-interest strictly disabled on SimpleFIN debt
        assertFalse(merged.autoIncrementMonthlyInterest)
        // Non-conflicting local metadata & relationships preserved
        assertEquals(2399, merged.aprBasisPoints)
        assertEquals(5_000L, merged.minimumPaymentCents)
        assertEquals(21, merged.dueDayOfMonth)
        assertEquals(1, merged.priorityRank)
        assertEquals(sfinDebtId, store.debtDao.getDebtPromoById(promoId)!!.debtId)
        assertEquals(sfinDebtId, store.scheduleDao.getBudgetItemById(billId)!!.linkedDebtId)

        // Remote link with whitespace ID + duplicate detection
        val localManualAccId = store.accountGoalDao.insertBankAccount(
            TestFixtures.bankAccount(name = "Manual Checking", balanceCents = 50_000L, isDefaultForBills = true)
        )
        val existingSyncedAccId = store.accountGoalDao.insertBankAccount(
            TestFixtures.bankAccount(name = "Ally Checking", balanceCents = 180_000L, simpleFinAccountId = "SF-ALLY-1")
        )
        val remoteAcc = SimpleFinAccount(
            org = SimpleFinOrg(name = "Ally Bank"),
            id = "  SF-ALLY-1  ",
            name = "Interest Checking",
            balance = "1950.25",
            transactions = listOf(
                SimpleFinTransaction(
                    id = "TX-ALLY-1",
                    posted = LocalDate.of(2026, 11, 12).atStartOfDay(ZoneOffset.UTC).toEpochSecond(),
                    amount = "-45.00",
                    description = "GROCERY"
                )
            )
        )
        val remoteMerge = engines.mergeEngine.linkAndMergeLocalWithRemoteSimpleFin(
            localKind = MergeTargetKind.BANK_ACCOUNT,
            localId = localManualAccId,
            remoteAccount = remoteAcc,
            orgName = "Ally Bank",
            zoneId = ZoneOffset.UTC
        )
        assertTrue(remoteMerge.mergedExistingDuplicate)
        assertEquals(existingSyncedAccId, remoteMerge.mergedId)
        assertEquals(1, remoteMerge.transactionsImported)
        assertNull(store.accountGoalDao.getBankAccountById(localManualAccId))
        val finalAcc = store.accountGoalDao.getBankAccountById(existingSyncedAccId)!!
        assertEquals(195_025L, finalAcc.balanceCents)
        assertEquals("SF-ALLY-1", finalAcc.simpleFinAccountId)
        assertTrue(finalAcc.isDefaultForBills)
    }

    @Test
    fun simpleFinSyncEngine_updatesBalancesMatchesPostedBillsWithoutDoubleMutationAndPreservesDelayMetadata() = runTest {
        val store = FakeBudgetDataStore()
        val engines = createEngines(store)
        val zone = ZoneOffset.UTC

        val checkingId = store.accountGoalDao.insertBankAccount(
            TestFixtures.bankAccount(name = "Chase Checking", balanceCents = 200_000L, simpleFinAccountId = "SF-CHK-9")
        )
        val debtId = store.debtDao.insertDebt(
            TestFixtures.debt(
                name = "Synced Card",
                currentBalanceCents = 80_000L,
                autoIncrementMonthlyInterest = true, // Sync must force this to false
                simpleFinAccountId = "SF-CC-9"
            )
        )
        val internetId = store.scheduleDao.insertBudgetItem(
            TestFixtures.monthlyBill(
                id = 0L,
                title = "Xfinity Internet",
                amountCents = 8_000L,
                dayOfMonth = 15,
                start = LocalDate.of(2026, 10, 1),
                linkedAccountId = checkingId
            )
        )
        // Pre-existing delayed record for Nov 15 -> moved to Nov 20 check
        val delayedDate = LocalDate.of(2026, 11, 20)
        store.scheduleDao.insertOccurrence(
            TestFixtures.occurrenceRecord(
                budgetItemId = internetId,
                scheduledDate = LocalDate.of(2026, 11, 15),
                actualAmountCents = 8_000L,
                isCompleted = false,
                overrideDate = delayedDate,
                minPaycheckDate = delayedDate,
                note = "Delayed to Nov 20"
            )
        )

        val postedEpoch = LocalDate.of(2026, 11, 20).atStartOfDay(zone).toEpochSecond()
        val accountSet = SimpleFinAccountSet(
            accounts = listOf(
                SimpleFinAccount(
                    id = "SF-CHK-9",
                    name = "Chase Checking",
                    balance = "1920.00",
                    transactions = listOf(
                        SimpleFinTransaction(
                            id = "TX-XFINITY-NOV",
                            posted = postedEpoch,
                            amount = "-80.00",
                            description = "COMCAST XFINITY INTERNET",
                            pending = false
                        )
                    )
                ),
                SimpleFinAccount(
                    id = "SF-CC-9",
                    name = "Synced Card",
                    balance = "-650.00"
                )
            )
        )

        val summary = engines.syncEngine.syncSimpleFinAccountSet(
            accountSet = accountSet,
            matchPostedTransactions = true,
            today = LocalDate.of(2026, 11, 21),
            zoneId = zone
        )

        assertEquals(1, summary.accountsUpdated)
        assertEquals(1, summary.debtsUpdated)
        assertEquals(1, summary.transactionsLogged)
        assertEquals(1, summary.occurrencesMatched)

        // Synced checking balance MUST remain exact SimpleFIN reported $1,920.00 (no double-deduction of $80)
        assertEquals(192_000L, store.accountGoalDao.getBankAccountById(checkingId)!!.balanceCents)
        val updatedDebt = store.debtDao.getDebtById(debtId)!!
        assertEquals(65_000L, updatedDebt.currentBalanceCents)
        assertFalse(updatedDebt.autoIncrementMonthlyInterest)

        // Matched occurrence must preserve overrideDateEpochDay & minPaycheckDateEpochDay
        val matchedOcc = store.scheduleDao.getOccurrence(internetId, LocalDate.of(2026, 11, 15).toEpochDay())!!
        assertTrue(matchedOcc.isCompleted)
        assertEquals("TX-XFINITY-NOV", matchedOcc.externalTransactionId)
        assertEquals(delayedDate.toEpochDay(), matchedOcc.overrideDateEpochDay)
        assertEquals(delayedDate.toEpochDay(), matchedOcc.minPaycheckDateEpochDay)
        assertNull(matchedOcc.linkedAccountTransactionId)
    }

    @Test
    fun importAndBackupEngine_mergesOccurrencesInBatchesDeduplicatesSimpleFinAndDisablesAutoInterest() = runTest {
        val store = FakeBudgetDataStore()
        val engines = createEngines(store)

        val existingAccId = store.accountGoalDao.insertBankAccount(
            TestFixtures.bankAccount(name = "Local Name Checking", balanceCents = 100_000L, simpleFinAccountId = "SF-DUP-ACC")
        )
        val existingDebtId = store.debtDao.insertDebt(
            TestFixtures.debt(name = "Local Name Card", currentBalanceCents = 50_000L, simpleFinAccountId = "SF-DUP-DEBT")
        )

        val backupAccount = TestFixtures.bankAccount(
            id = 101L,
            name = "Backup Checking Name",
            balanceCents = 333_000L,
            simpleFinAccountId = " SF-DUP-ACC "
        )
        val backupDebt = TestFixtures.debt(
            id = 201L,
            name = "Backup Card Name",
            currentBalanceCents = 77_000L,
            autoIncrementMonthlyInterest = true,
            simpleFinAccountId = " SF-DUP-DEBT "
        )
        val backupBill = TestFixtures.monthlyBill(
            id = 301L,
            title = "Water Bill",
            amountCents = 6_500L,
            dayOfMonth = 10,
            linkedAccountId = 101L
        )
        val backupOcc = TestFixtures.occurrenceRecord(
            id = 401L,
            budgetItemId = 301L,
            scheduledDate = LocalDate.of(2026, 11, 10),
            actualAmountCents = 6_500L,
            overrideDate = LocalDate.of(2026, 11, 20),
            minPaycheckDate = LocalDate.of(2026, 11, 20),
            note = "Merged delayed bill"
        )

        val backupBytes = BackupManager.encodeBackup(
            BackupSnapshot(
                bankAccounts = listOf(backupAccount),
                debts = listOf(backupDebt),
                budgetItems = listOf(backupBill),
                occurrences = listOf(backupOcc)
            )
        )
        val decoded = BackupManager.decodeBackup(backupBytes).getOrThrow()
        val draft = BackupManager.toImportReviewDraft(
            backup = decoded,
            existingItems = store.scheduleDao.getAllBudgetItemsOnce(),
            existingDebts = store.debtDao.getAllDebtsOnce(),
            existingPromos = store.debtDao.getAllDebtPromosOnce(),
            existingAccounts = store.accountGoalDao.getAllBankAccountsOnce(),
            existingGoals = store.accountGoalDao.getAllSavingsGoalsOnce()
        ).let { d ->
            d.copy(
                accounts = d.accounts.map { it.copy(conflictResolution = ConflictResolutionMode.OVERWRITE_EXISTING) },
                debts = d.debts.map { it.copy(conflictResolution = ConflictResolutionMode.OVERWRITE_EXISTING) }
            )
        }

        val summary = engines.importEngine.applyImportDraft(draft, today = LocalDate.of(2026, 11, 1), zoneId = ZoneOffset.UTC)
        assertEquals(0, summary.accountsAdded)
        assertEquals(1, summary.accountsUpdated)
        assertEquals(0, summary.debtsAdded)
        assertEquals(1, summary.debtsUpdated)
        assertEquals(1, summary.itemsAdded)

        // No duplicate SimpleFIN accounts or debts created
        assertEquals(1, store.accountGoalDao.getAllBankAccountsOnce().size)
        assertEquals(1, store.debtDao.getAllDebtsOnce().size)
        assertEquals(333_000L, store.accountGoalDao.getBankAccountById(existingAccId)!!.balanceCents)
        val updatedDebt = store.debtDao.getDebtById(existingDebtId)!!
        assertEquals(77_000L, updatedDebt.currentBalanceCents)
        assertFalse(updatedDebt.autoIncrementMonthlyInterest)

        // Merged occurrence preserved minPaycheckDateEpochDay & overrideDateEpochDay and remapped budgetItemId
        val importedItem = store.scheduleDao.getAllBudgetItemsOnce().single()
        assertEquals(existingAccId, importedItem.linkedAccountId)
        val importedOcc = store.scheduleDao.getOccurrence(importedItem.id, LocalDate.of(2026, 11, 10).toEpochDay())!!
        assertEquals(LocalDate.of(2026, 11, 20).toEpochDay(), importedOcc.overrideDateEpochDay)
        assertEquals(LocalDate.of(2026, 11, 20).toEpochDay(), importedOcc.minPaycheckDateEpochDay)
        assertEquals("Merged delayed bill", importedOcc.note)
    }

    @Test
    fun zeroBalanceSubDebtPromo_isRemovedWithLinkedSchedule_leavingOnlyParentDebt() = runTest {
        val store = FakeBudgetDataStore()
        val engines = createEngines(store)

        val debtId = store.debtDao.insertDebt(
            TestFixtures.debt(name = "Best Buy Visa", currentBalanceCents = 150_000L, minimumPaymentCents = 5_000L)
        )
        val promoId = store.debtDao.insertDebtPromo(
            TestFixtures.debtPromo(
                debtId = debtId,
                name = "TV 12mo 0%",
                originalBalanceCents = 50_000L,
                currentBalanceCents = 50_000L
            )
        )
        val parentBillId = store.scheduleDao.insertBudgetItem(
            TestFixtures.monthlyBill(
                id = 0L,
                title = "Best Buy Card Payment",
                amountCents = 5_000L,
                kind = ItemKind.DEBT_PAYMENT,
                linkedDebtId = debtId,
                linkedPromoId = null
            )
        )
        val promoBillId = store.scheduleDao.insertBudgetItem(
            TestFixtures.monthlyBill(
                id = 0L,
                title = "Best Buy Visa — TV 12mo 0%",
                amountCents = 50_000L,
                kind = ItemKind.DEBT_PAYMENT,
                linkedDebtId = debtId,
                linkedPromoId = promoId
            )
        )

        // Paying off the promo to $0 reduces parent balance to $1,000 and removes the promo + its schedule
        val promoItem = store.scheduleDao.getBudgetItemById(promoBillId)!!
        val applied = engines.ledger.applyOccurrenceCompletionSideEffects(
            item = promoItem,
            amountAbsCents = 50_000L,
            effectiveDate = LocalDate.of(2026, 11, 15),
            debtNotePrefix = "Paid: ",
            accountNote = promoItem.title
        )
        assertNotNull(applied.debtTransactionId)
        val removedCount = engines.ledger.cleanupZeroBalancePromosForDebt(debtId)
        assertEquals(1, removedCount)

        // Promo and promo-only recurring item are gone; parent debt, parent schedule, and tx history remain
        assertNull(store.debtDao.getDebtPromoById(promoId))
        assertNull(store.scheduleDao.getBudgetItemById(promoBillId))
        val parentDebt = store.debtDao.getDebtById(debtId)!!
        assertEquals(100_000L, parentDebt.currentBalanceCents)
        assertNotNull(store.scheduleDao.getBudgetItemById(parentBillId))
        val savedTx = store.txDao.getDebtTransactionById(applied.debtTransactionId!!)
        assertNotNull(savedTx)
        assertNull(savedTx!!.linkedPromoId)
    }

    @Test
    fun simpleFinSync_removesSubDebtPromosWhenParentDebtReachesZero() = runTest {
        val store = FakeBudgetDataStore()
        val engines = createEngines(store)

        val debtId = store.debtDao.insertDebt(
            TestFixtures.debt(
                name = "Synced Store Card",
                currentBalanceCents = 40_000L,
                simpleFinAccountId = "SF-STORE-1"
            )
        )
        val promoId = store.debtDao.insertDebtPromo(
            TestFixtures.debtPromo(debtId = debtId, name = "Appliance 0%", originalBalanceCents = 40_000L, currentBalanceCents = 40_000L)
        )
        val promoBillId = store.scheduleDao.insertBudgetItem(
            TestFixtures.monthlyBill(
                id = 0L,
                title = "Synced Store Card — Appliance 0%",
                amountCents = 10_000L,
                kind = ItemKind.DEBT_PAYMENT,
                linkedDebtId = debtId,
                linkedPromoId = promoId
            )
        )

        val accountSet = SimpleFinAccountSet(
            accounts = listOf(
                SimpleFinAccount(
                    id = "SF-STORE-1",
                    org = SimpleFinOrg(name = "Synchrony"),
                    name = "Synced Store Card",
                    currency = "USD",
                    balance = "0.00",
                    transactions = emptyList()
                )
            )
        )

        engines.syncEngine.syncSimpleFinAccountSet(
            accountSet = accountSet,
            matchPostedTransactions = false,
            today = LocalDate.of(2026, 11, 20),
            zoneId = ZoneOffset.UTC
        )

        // Parent debt remains at $0; sub-debt promo and its promo schedule are removed
        val parentDebt = store.debtDao.getDebtById(debtId)
        assertNotNull(parentDebt)
        assertEquals(0L, parentDebt!!.currentBalanceCents)
        assertNull(store.debtDao.getDebtPromoById(promoId))
        assertNull(store.scheduleDao.getBudgetItemById(promoBillId))
    }

    @Test
    fun accountMergeEngine_removesSubDebtPromosWhenMergedSimpleFinBalanceIsZero() = runTest {
        val store = FakeBudgetDataStore()
        val engines = createEngines(store)

        val localDebtId = store.debtDao.insertDebt(
            TestFixtures.debt(name = "Store Card", currentBalanceCents = 40_000L)
        )
        val sfinDebtId = store.debtDao.insertDebt(
            TestFixtures.debt(name = "Store Card", currentBalanceCents = 0L, simpleFinAccountId = "SF-ZERO-DEBT")
        )
        val promoId = store.debtDao.insertDebtPromo(
            TestFixtures.debtPromo(debtId = localDebtId, name = "6mo 0% Promo", currentBalanceCents = 25_000L)
        )
        val promoBillId = store.scheduleDao.insertBudgetItem(
            TestFixtures.monthlyBill(
                id = 0L,
                title = "Store Card — 6mo 0% Promo",
                amountCents = 5_000L,
                kind = ItemKind.DEBT_PAYMENT,
                linkedDebtId = localDebtId,
                linkedPromoId = promoId
            )
        )

        val result = engines.mergeEngine.mergeLocalWithExistingSimpleFin(
            localKind = MergeTargetKind.DEBT,
            localId = localDebtId,
            simpleFinKind = MergeTargetKind.DEBT,
            simpleFinId = sfinDebtId
        )

        assertEquals(sfinDebtId, result.mergedId)
        assertEquals(0L, store.debtDao.getDebtById(sfinDebtId)!!.currentBalanceCents)
        assertNull(store.debtDao.getDebtPromoById(promoId))
        assertNull(store.scheduleDao.getBudgetItemById(promoBillId))
    }

    @Test
    fun importAndBackupEngine_removesSubDebtPromosWhenDebtOverwrittenToZero() = runTest {
        val store = FakeBudgetDataStore()
        val engines = createEngines(store)

        val existingDebtId = store.debtDao.insertDebt(
            TestFixtures.debt(name = "Retail Card", currentBalanceCents = 60_000L)
        )
        val promoId = store.debtDao.insertDebtPromo(
            TestFixtures.debtPromo(debtId = existingDebtId, name = "Sofa 12mo 0%", currentBalanceCents = 30_000L)
        )
        val promoBillId = store.scheduleDao.insertBudgetItem(
            TestFixtures.monthlyBill(
                id = 0L,
                title = "Retail Card — Sofa 12mo 0%",
                amountCents = 10_000L,
                kind = ItemKind.DEBT_PAYMENT,
                linkedDebtId = existingDebtId,
                linkedPromoId = promoId
            )
        )

        val backup = com.danielsapps.budget1337.export.BudgetBackupFile(
            debts = listOf(
                TestFixtures.debt(id = 99L, name = "Retail Card", currentBalanceCents = 0L)
            )
        )
        val draft = BackupManager.toImportReviewDraft(
            backup = backup,
            existingItems = store.scheduleDao.getAllBudgetItemsOnce(),
            existingDebts = store.debtDao.getAllDebtsOnce(),
            existingPromos = store.debtDao.getAllDebtPromosOnce(),
            existingAccounts = emptyList(),
            existingGoals = emptyList()
        ).let { d ->
            d.copy(debts = d.debts.map { it.copy(conflictResolution = ConflictResolutionMode.OVERWRITE_EXISTING) })
        }

        engines.importEngine.applyImportDraft(draft, today = LocalDate.of(2026, 11, 1), zoneId = ZoneOffset.UTC)

        assertEquals(0L, store.debtDao.getDebtById(existingDebtId)!!.currentBalanceCents)
        assertNull(store.debtDao.getDebtPromoById(promoId))
        assertNull(store.scheduleDao.getBudgetItemById(promoBillId))
    }

    @Test
    fun simpleFinSyncEngine_suppressesZeroBalanceDebtOccurrencesDuringMatching() = runTest {
        val store = FakeBudgetDataStore()
        val engines = createEngines(store)
        val zone = ZoneOffset.UTC

        val checkingId = store.accountGoalDao.insertBankAccount(
            TestFixtures.bankAccount(name = "Checking", balanceCents = 100_000L, simpleFinAccountId = "SF-CHK-Z")
        )
        val zeroDebtId = store.debtDao.insertDebt(
            TestFixtures.debt(name = "Paid Off Card", currentBalanceCents = 0L, minimumPaymentCents = 5_000L, simpleFinAccountId = "SF-CC-Z")
        )
        store.scheduleDao.insertBudgetItem(
            TestFixtures.monthlyBill(
                id = 0L,
                title = "Paid Off Card",
                amountCents = 5_000L,
                dayOfMonth = 15,
                start = LocalDate.of(2026, 10, 1),
                kind = ItemKind.DEBT_PAYMENT,
                linkedAccountId = checkingId,
                linkedDebtId = zeroDebtId
            )
        )

        val accountSet = SimpleFinAccountSet(
            accounts = listOf(
                SimpleFinAccount(
                    id = "SF-CHK-Z",
                    name = "Checking",
                    balance = "950.00",
                    transactions = listOf(
                        SimpleFinTransaction(
                            id = "TX-FALSE-MATCH",
                            posted = LocalDate.of(2026, 11, 15).atStartOfDay(zone).toEpochSecond(),
                            amount = "-50.00",
                            description = "PAID OFF CARD PAYMENT",
                            pending = false
                        )
                    )
                ),
                SimpleFinAccount(
                    id = "SF-CC-Z",
                    name = "Paid Off Card",
                    balance = "0.00"
                )
            )
        )

        val summary = engines.syncEngine.syncSimpleFinAccountSet(
            accountSet = accountSet,
            matchPostedTransactions = true,
            today = LocalDate.of(2026, 11, 16),
            zoneId = zone
        )

        assertEquals(0, summary.occurrencesMatched)
        assertTrue(store.occurrences.isEmpty())
    }

    @Test
    fun reclassifier_batchesMoreThan500TransactionsCleanly() = runTest {
        val store = FakeBudgetDataStore()
        val engines = createEngines(store)

        val accountId = store.accountGoalDao.insertBankAccount(
            TestFixtures.bankAccount(name = "High Volume Account", balanceCents = -100_000L)
        )
        val billId = store.scheduleDao.insertBudgetItem(
            TestFixtures.monthlyBill(id = 0L, title = "Recurring Bill", linkedAccountId = accountId)
        )
        val goalId = store.accountGoalDao.insertSavingsGoal(
            TestFixtures.savingsGoal(name = "Goal", linkedAccountId = accountId)
        )

        val txCount = 620
        val startDate = LocalDate.of(2025, 1, 1)
        val createdTxIds = (0 until txCount).map { idx ->
            store.txDao.insertAccountTransaction(
                AccountTransactionEntity(
                    accountId = accountId,
                    type = AccountTransactionType.BILL_PAYMENT,
                    amountCents = -1_000L,
                    balanceAfterCents = -100_000L,
                    dateEpochDay = startDate.plusDays(idx.toLong()).toEpochDay(),
                    note = "Tx #$idx"
                )
            )
        }
        // Link occurrences across first & second 500-row chunks
        val occFirstChunkId = store.scheduleDao.insertOccurrence(
            TestFixtures.occurrenceRecord(
                budgetItemId = billId,
                scheduledDate = LocalDate.of(2026, 1, 15),
                isCompleted = true,
                linkedAccountTransactionId = createdTxIds.first()
            )
        )
        val occSecondChunkId = store.scheduleDao.insertOccurrence(
            TestFixtures.occurrenceRecord(
                budgetItemId = billId,
                scheduledDate = LocalDate.of(2026, 2, 15),
                isCompleted = true,
                linkedAccountTransactionId = createdTxIds.last()
            )
        )
        val contribSecondChunkId = store.accountGoalDao.insertGoalContribution(
            GoalContributionEntity(
                goalId = goalId,
                amountCents = 1_000L,
                dateEpochDay = LocalDate.of(2026, 2, 15).toEpochDay(),
                sourceAccountTransactionId = createdTxIds.last()
            )
        )

        val newDebtId = engines.reclassifier.convertBankAccountToDebt(accountId, DebtAccountType.CREDIT_CARD)
        assertNull(store.accountGoalDao.getBankAccountById(accountId))

        var migratedCount = 0
        var lastId = 0L
        while (true) {
            val chunk = store.txDao.getDebtTransactionsForDebtChunkAfter(newDebtId, lastId, 200)
            if (chunk.isEmpty()) break
            migratedCount += chunk.size
            lastId = chunk.last().id
        }
        assertEquals(txCount, migratedCount)
        assertNull(store.occurrences[occFirstChunkId]!!.linkedAccountTransactionId)
        assertNotNull(store.occurrences[occFirstChunkId]!!.linkedDebtTransactionId)
        assertNull(store.occurrences[occSecondChunkId]!!.linkedAccountTransactionId)
        assertNotNull(store.occurrences[occSecondChunkId]!!.linkedDebtTransactionId)
        assertNull(store.accountGoalDao.getGoalContributionById(contribSecondChunkId)!!.sourceAccountTransactionId)
    }

    @Test
    fun importAndBackupEngine_restoreSnapshotSanitizesDanglingFksAndDuplicates() = runTest {
        val store = FakeBudgetDataStore()
        val engines = createEngines(store)

        val acc1 = TestFixtures.bankAccount(id = 1L, name = "Checking A", simpleFinAccountId = " SF-1 ")
        val acc2Dup = TestFixtures.bankAccount(id = 2L, name = "Checking B Dup", simpleFinAccountId = "SF-1")
        val debt1 = TestFixtures.debt(id = 10L, name = "Card A", simpleFinAccountId = "SF-D1")
        val orphanPromo = TestFixtures.debtPromo(id = 20L, debtId = 999L, name = "Orphan Promo")
        val validItem = TestFixtures.monthlyBill(id = 30L, title = "Bill", linkedAccountId = 999L, linkedDebtId = 10L, linkedPromoId = 888L)
        val removedPromoScheduleItem = TestFixtures.monthlyBill(id = 31L, title = "Orphan Promo Schedule", linkedDebtId = 10L, linkedPromoId = 20L)
        val occWithDanglingTx = TestFixtures.occurrenceRecord(
            id = 40L,
            budgetItemId = 30L,
            scheduledDate = LocalDate.of(2026, 11, 15),
            linkedAccountTransactionId = 888L,
            linkedDebtTransactionId = 777L
        )
        val orphanOcc = TestFixtures.occurrenceRecord(
            id = 41L,
            budgetItemId = 999L,
            scheduledDate = LocalDate.of(2026, 11, 15)
        )
        val goal1 = TestFixtures.savingsGoal(id = 50L, name = "Goal", linkedAccountId = 999L)
        val dupContrib1 = GoalContributionEntity(id = 60L, goalId = 50L, amountCents = 10_000L, dateEpochDay = 20700L, paycheckKey = "1_20700", sourceAccountTransactionId = 888L)
        val dupContrib2 = GoalContributionEntity(id = 61L, goalId = 50L, amountCents = 20_000L, dateEpochDay = 20700L, paycheckKey = "1_20700")

        val summary = engines.importEngine.restoreSnapshot(
            BackupSnapshot(
                bankAccounts = listOf(acc1, acc2Dup),
                debts = listOf(debt1),
                debtPromos = listOf(orphanPromo),
                budgetItems = listOf(validItem, removedPromoScheduleItem),
                occurrences = listOf(occWithDanglingTx, orphanOcc),
                savingsGoals = listOf(goal1),
                goalContributions = listOf(dupContrib1, dupContrib2)
            )
        )

        assertEquals(2, summary.bankAccounts)
        assertEquals(1, summary.debts)
        assertEquals(0, summary.debtPromos)
        assertEquals(1, summary.budgetItems)
        assertEquals(1, summary.occurrences)
        assertEquals(1, summary.savingsGoals)

        // Duplicate SimpleFIN ID cleared on second account; first trimmed
        assertEquals("SF-1", store.accountGoalDao.getBankAccountById(1L)!!.simpleFinAccountId)
        assertNull(store.accountGoalDao.getBankAccountById(2L)!!.simpleFinAccountId)
        // Dangling refs nulled out; schedule tied to removed promo dropped
        val restoredItem = store.scheduleDao.getBudgetItemById(30L)!!
        assertNull(restoredItem.linkedAccountId)
        assertEquals(10L, restoredItem.linkedDebtId)
        assertNull(restoredItem.linkedPromoId)
        assertNull(store.scheduleDao.getBudgetItemById(31L))
        val restoredOcc = store.scheduleDao.getOccurrence(30L, LocalDate.of(2026, 11, 15).toEpochDay())!!
        assertNull(restoredOcc.linkedAccountTransactionId)
        assertNull(restoredOcc.linkedDebtTransactionId)
        // Duplicate (goalId, paycheckKey) deduplicated keeping first & dangling tx ref nulled
        val restoredContribs = store.accountGoalDao.getGoalContributionsChunkAfter(0L, 50)
        assertEquals(1, restoredContribs.size)
        assertEquals(60L, restoredContribs.single().id)
        assertNull(restoredContribs.single().sourceAccountTransactionId)
    }
}
