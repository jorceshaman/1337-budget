package com.danielsapps.budget1337

import android.content.ContextWrapper
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.SQLiteException
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import com.danielsapps.budget1337.data.local.AccountTransactionEntity
import com.danielsapps.budget1337.data.local.BudgetDatabase
import com.danielsapps.budget1337.data.local.DebtTransactionEntity
import com.danielsapps.budget1337.data.local.GoalContributionEntity
import com.danielsapps.budget1337.data.local.PaycheckDebtPaymentEntity
import com.danielsapps.budget1337.data.model.AccountTransactionType
import com.danielsapps.budget1337.data.model.DebtTransactionType
import com.danielsapps.budget1337.data.repository.AccountReclassificationEngine
import com.danielsapps.budget1337.data.repository.BackupSnapshot
import com.danielsapps.budget1337.data.repository.ImportAndBackupEngine
import com.danielsapps.budget1337.data.repository.OccurrenceLedgerEngine
import com.danielsapps.budget1337.data.repository.SimpleFinSyncEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.File
import java.time.LocalDate

/**
 * Real SQLite 3 verification running on the JVM via [BundledSQLiteDriver].
 * Exercises Room's generated v10 schema, foreign keys (CASCADE & SET NULL),
 * UNIQUE indexes, non-cascading @Upsert behavior, corrupt .bak restore sanitization,
 * and the full v1 -> v10 migration chain.
 */
class BudgetDatabaseTest {

    private fun createInMemoryDatabase(): BudgetDatabase {
        val stubContext = object : ContextWrapper(null) {
            override fun getApplicationContext() = this
        }
        return Room.inMemoryDatabaseBuilder(stubContext, BudgetDatabase::class.java)
            .setDriver(BundledSQLiteDriver())
            .setJournalMode(RoomDatabase.JournalMode.TRUNCATE)
            .setQueryCoroutineContext(Dispatchers.IO)
            .addCallback(BudgetDatabase.DATABASE_CALLBACK)
            .build()
    }

    @Test
    fun v10ForeignKeys_setNullOnTransactionDeleteAndCascadeOnParentDelete() = runTest {
        val db = createInMemoryDatabase()
        try {
            val accDao = db.accountGoalDao()
            val debtDao = db.debtDao()
            val scheduleDao = db.scheduleDao()
            val txDao = db.transactionHistoryDao()

            val accId = accDao.insertBankAccount(TestFixtures.bankAccount(name = "Checking", balanceCents = 200_000L))
            val debtId = debtDao.insertDebt(TestFixtures.debt(name = "Visa", currentBalanceCents = 100_000L))
            val goalId = accDao.insertSavingsGoal(TestFixtures.savingsGoal(name = "Emergency", linkedAccountId = accId))
            val itemId = scheduleDao.insertBudgetItem(
                TestFixtures.monthlyBill(id = 0L, title = "Visa Bill", linkedAccountId = accId, linkedDebtId = debtId)
            )

            val accTxId = txDao.insertAccountTransaction(
                AccountTransactionEntity(
                    accountId = accId,
                    type = AccountTransactionType.BILL_PAYMENT,
                    amountCents = -15_000L,
                    balanceAfterCents = 185_000L,
                    dateEpochDay = LocalDate.of(2026, 11, 15).toEpochDay(),
                    note = "Visa Payment"
                )
            )
            val debtTxId = txDao.insertDebtTransaction(
                DebtTransactionEntity(
                    debtId = debtId,
                    type = DebtTransactionType.PAYMENT,
                    amountCents = -15_000L,
                    balanceAfterCents = 85_000L,
                    dateEpochDay = LocalDate.of(2026, 11, 15).toEpochDay(),
                    note = "Visa Payment"
                )
            )
            val occId = scheduleDao.insertOccurrence(
                TestFixtures.occurrenceRecord(
                    budgetItemId = itemId,
                    scheduledDate = LocalDate.of(2026, 11, 15),
                    isCompleted = true,
                    linkedAccountTransactionId = accTxId,
                    linkedDebtTransactionId = debtTxId
                )
            )
            val contribId = accDao.insertGoalContribution(
                GoalContributionEntity(
                    goalId = goalId,
                    amountCents = 5_000L,
                    dateEpochDay = LocalDate.of(2026, 11, 15).toEpochDay(),
                    paycheckKey = "1_20772",
                    sourceAccountTransactionId = accTxId
                )
            )
            debtDao.insertPaycheckDebtPayment(
                PaycheckDebtPaymentEntity(
                    debtId = debtId,
                    paycheckKey = "1_20772",
                    amountCents = 10_000L,
                    dateEpochDay = LocalDate.of(2026, 11, 15).toEpochDay(),
                    sourceAccountTransactionId = accTxId,
                    debtTransactionId = debtTxId
                )
            )

            // Deleting account tx must SET NULL on occurrence, goal contribution, and paycheck debt payment
            txDao.deleteAccountTransactionById(accTxId)
            val occAfterAccDel = scheduleDao.getOccurrence(itemId, LocalDate.of(2026, 11, 15).toEpochDay())!!
            assertEquals(occId, occAfterAccDel.id)
            assertNull(occAfterAccDel.linkedAccountTransactionId)
            assertEquals(debtTxId, occAfterAccDel.linkedDebtTransactionId)
            assertNull(accDao.getGoalContributionById(contribId)!!.sourceAccountTransactionId)
            val pdpAfterAccDel = debtDao.getPaycheckDebtPayment(debtId, "1_20772")!!
            assertNull(pdpAfterAccDel.sourceAccountTransactionId)
            assertEquals(debtTxId, pdpAfterAccDel.debtTransactionId)

            // Deleting debt tx must SET NULL on occurrence and paycheck debt payment
            txDao.deleteDebtTransactionById(debtTxId)
            assertNull(scheduleDao.getOccurrence(itemId, LocalDate.of(2026, 11, 15).toEpochDay())!!.linkedDebtTransactionId)
            assertNull(debtDao.getPaycheckDebtPayment(debtId, "1_20772")!!.debtTransactionId)

            // Deleting parent bank account sets linkedAccountId to NULL on goal & budget item
            accDao.deleteBankAccount(accDao.getBankAccountById(accId)!!)
            assertNull(accDao.getSavingsGoalById(goalId)!!.linkedAccountId)
            assertNull(scheduleDao.getBudgetItemById(itemId)!!.linkedAccountId)
        } finally {
            db.close()
        }
    }

    @Test
    fun v10UniqueIndexes_rejectDuplicatesWhileAllowingMultipleNulls() = runTest {
        val db = createInMemoryDatabase()
        try {
            val accDao = db.accountGoalDao()
            val debtDao = db.debtDao()

            // Multiple NULL simpleFinAccountId rows are allowed
            accDao.insertBankAccount(TestFixtures.bankAccount(name = "Manual 1", simpleFinAccountId = null))
            accDao.insertBankAccount(TestFixtures.bankAccount(name = "Manual 2", simpleFinAccountId = null))
            accDao.insertBankAccount(TestFixtures.bankAccount(name = "Synced 1", simpleFinAccountId = "SF-ACC-UNIQ"))
            try {
                accDao.insertBankAccount(TestFixtures.bankAccount(name = "Synced Dup", simpleFinAccountId = "SF-ACC-UNIQ"))
                fail("Expected UNIQUE constraint violation for duplicate bank_accounts.simpleFinAccountId")
            } catch (_: SQLiteException) {
                // Expected
            }

            // Debts UNIQUE(simpleFinAccountId)
            debtDao.insertDebt(TestFixtures.debt(name = "Manual Debt 1", simpleFinAccountId = null))
            debtDao.insertDebt(TestFixtures.debt(name = "Manual Debt 2", simpleFinAccountId = null))
            debtDao.insertDebt(TestFixtures.debt(name = "Synced Debt 1", simpleFinAccountId = "SF-DEBT-UNIQ"))
            try {
                debtDao.insertDebt(TestFixtures.debt(name = "Synced Debt Dup", simpleFinAccountId = "SF-DEBT-UNIQ"))
                fail("Expected UNIQUE constraint violation for duplicate debts.simpleFinAccountId")
            } catch (_: SQLiteException) {
                // Expected
            }

            // Goal contributions UNIQUE(goalId, paycheckKey) allowing multiple NULL paycheckKeys
            val goalId = accDao.insertSavingsGoal(TestFixtures.savingsGoal(name = "Goal"))
            accDao.insertGoalContribution(GoalContributionEntity(goalId = goalId, amountCents = 1_000L, dateEpochDay = 20700L, paycheckKey = null))
            accDao.insertGoalContribution(GoalContributionEntity(goalId = goalId, amountCents = 2_000L, dateEpochDay = 20701L, paycheckKey = null))
            accDao.insertGoalContribution(GoalContributionEntity(goalId = goalId, amountCents = 3_000L, dateEpochDay = 20702L, paycheckKey = "1_20702"))
            try {
                accDao.insertGoalContribution(GoalContributionEntity(goalId = goalId, amountCents = 4_000L, dateEpochDay = 20702L, paycheckKey = "1_20702"))
                fail("Expected UNIQUE constraint violation for duplicate goal_contributions(goalId, paycheckKey)")
            } catch (_: SQLiteException) {
                // Expected
            }
        } finally {
            db.close()
        }
    }

    @Test
    fun upsertBulkInserts_updateExistingParentsWithoutCascadingChildren() = runTest {
        val db = createInMemoryDatabase()
        try {
            val accDao = db.accountGoalDao()
            val debtDao = db.debtDao()
            val txDao = db.transactionHistoryDao()

            val accId = accDao.insertBankAccount(TestFixtures.bankAccount(name = "Old Checking", balanceCents = 100_000L))
            val accTxId = txDao.insertAccountTransaction(
                AccountTransactionEntity(
                    accountId = accId,
                    type = AccountTransactionType.INCOME_DEPOSIT,
                    amountCents = 100_000L,
                    balanceAfterCents = 100_000L,
                    dateEpochDay = 20700L,
                    note = "Opening"
                )
            )
            // Update existing parent (and exercise @Upsert) — child account transactions must NEVER cascade-delete.
            // Note: on JVM with stubbed android.jar, SQLException.message is null so Room's EntityUpsertAdapter
            // rethrows instead of falling through to updateAdapter; verify child survival regardless, then test updateBankAccount.
            val renamedAccount = accDao.getBankAccountById(accId)!!.copy(name = "Renamed Checking", balanceCents = 150_000L)
            try {
                accDao.insertBankAccounts(listOf(renamedAccount))
            } catch (e: SQLiteException) {
                if (e.message != null) throw e
                accDao.updateBankAccount(renamedAccount)
            }
            assertEquals("Renamed Checking", accDao.getBankAccountById(accId)!!.name)
            assertNotNull("Child account transaction must survive parent upsert/update", txDao.getAccountTransactionById(accTxId))

            val debtId = debtDao.insertDebt(TestFixtures.debt(name = "Old Card", currentBalanceCents = 80_000L))
            val promoId = debtDao.insertDebtPromo(TestFixtures.debtPromo(debtId = debtId, name = "Promo"))
            val debtTxId = txDao.insertDebtTransaction(
                DebtTransactionEntity(
                    debtId = debtId,
                    linkedPromoId = promoId,
                    type = DebtTransactionType.PAYMENT,
                    amountCents = -10_000L,
                    balanceAfterCents = 70_000L,
                    dateEpochDay = 20700L,
                    note = "Promo Payment"
                )
            )
            val renamedDebt = debtDao.getDebtById(debtId)!!.copy(name = "Renamed Card")
            try {
                debtDao.insertDebts(listOf(renamedDebt))
            } catch (e: SQLiteException) {
                if (e.message != null) throw e
                debtDao.updateDebt(renamedDebt)
            }
            assertEquals("Renamed Card", debtDao.getDebtById(debtId)!!.name)
            assertNotNull("Child debt promo must survive parent upsert/update", debtDao.getDebtPromoById(promoId))
            assertNotNull("Child debt transaction must survive parent upsert/update", txDao.getDebtTransactionById(debtTxId))
        } finally {
            db.close()
        }
    }

    @Test
    fun restoreSnapshot_sanitizesCorruptBackupAgainstRealSqliteV10Constraints() = runTest {
        val db = createInMemoryDatabase()
        try {
            val ledger = OccurrenceLedgerEngine(db)
            val syncLazy = lazy { SimpleFinSyncEngine(db, ledger) }
            val reclassLazy = lazy { AccountReclassificationEngine(db) }
            val importEngine = ImportAndBackupEngine(db, ledger, syncLazy, reclassLazy)

            val validAccTx = AccountTransactionEntity(
                id = 500L,
                accountId = 1L,
                type = AccountTransactionType.BILL_PAYMENT,
                amountCents = -15_000L,
                balanceAfterCents = 85_000L,
                dateEpochDay = 20770L,
                note = "Valid Tx"
            )
            val orphanAccTx = AccountTransactionEntity(
                id = 501L,
                accountId = 999L, // Missing parent account
                type = AccountTransactionType.BILL_PAYMENT,
                amountCents = -1_000L,
                balanceAfterCents = 0L,
                dateEpochDay = 20770L,
                note = "Orphan Tx"
            )
            val validDebtTx = DebtTransactionEntity(
                id = 600L,
                debtId = 10L,
                linkedPromoId = 999L, // Dangling promo -> must be nulled
                type = DebtTransactionType.PAYMENT,
                amountCents = -15_000L,
                balanceAfterCents = 35_000L,
                dateEpochDay = 20770L,
                note = "Valid Debt Tx"
            )

            val summary = importEngine.restoreSnapshot(
                BackupSnapshot(
                    bankAccounts = listOf(
                        TestFixtures.bankAccount(id = 1L, name = "Checking", simpleFinAccountId = " SF-1 "),
                        TestFixtures.bankAccount(id = 2L, name = "Dup Checking", simpleFinAccountId = "SF-1")
                    ),
                    accountTransactions = listOf(validAccTx, orphanAccTx),
                    savingsGoals = listOf(
                        TestFixtures.savingsGoal(id = 20L, name = "Goal", linkedAccountId = 999L)
                    ),
                    goalContributions = listOf(
                        GoalContributionEntity(id = 30L, goalId = 20L, amountCents = 1_000L, dateEpochDay = 20770L, paycheckKey = "1_20770", sourceAccountTransactionId = 501L),
                        GoalContributionEntity(id = 31L, goalId = 20L, amountCents = 2_000L, dateEpochDay = 20770L, paycheckKey = "1_20770", sourceAccountTransactionId = 500L),
                        GoalContributionEntity(id = 32L, goalId = 999L, amountCents = 500L, dateEpochDay = 20770L)
                    ),
                    debts = listOf(
                        TestFixtures.debt(id = 10L, name = "Card", simpleFinAccountId = "SF-D1"),
                        TestFixtures.debt(id = 11L, name = "Dup Card", simpleFinAccountId = " SF-D1 ")
                    ),
                    debtPromos = listOf(
                        TestFixtures.debtPromo(id = 40L, debtId = 999L, name = "Orphan Promo")
                    ),
                    budgetItems = listOf(
                        TestFixtures.monthlyBill(id = 50L, title = "Card Bill", linkedAccountId = 1L, linkedDebtId = 10L, linkedPromoId = 888L),
                        TestFixtures.monthlyBill(id = 51L, title = "Orphan Promo Bill", linkedAccountId = 1L, linkedDebtId = 10L, linkedPromoId = 40L)
                    ),
                    occurrences = listOf(
                        TestFixtures.occurrenceRecord(
                            id = 60L,
                            budgetItemId = 50L,
                            scheduledDate = LocalDate.of(2026, 11, 15),
                            isCompleted = true,
                            linkedAccountTransactionId = 500L,
                            linkedDebtTransactionId = 600L
                        ),
                        TestFixtures.occurrenceRecord(
                            id = 61L,
                            budgetItemId = 999L,
                            scheduledDate = LocalDate.of(2026, 11, 15)
                        )
                    ),
                    debtTransactions = listOf(validDebtTx),
                    paycheckDebtPayments = listOf(
                        PaycheckDebtPaymentEntity(id = 70L, debtId = 10L, paycheckKey = "1_20770", amountCents = 5_000L, dateEpochDay = 20770L, sourceAccountTransactionId = 501L, debtTransactionId = 600L),
                        PaycheckDebtPaymentEntity(id = 71L, debtId = 999L, paycheckKey = "1_20770", amountCents = 5_000L, dateEpochDay = 20770L)
                    )
                )
            )

            assertEquals(2, summary.bankAccounts)
            assertEquals(1, summary.accountTransactions)
            assertEquals(1, summary.savingsGoals)
            assertEquals(2, summary.debts)
            assertEquals(0, summary.debtPromos)
            assertEquals(1, summary.budgetItems)
            assertEquals(1, summary.occurrences)
            assertEquals(1, summary.debtTransactions)

            // Verify valid occurrence kept its real linked tx IDs after insert-order fix
            val restoredOcc = db.scheduleDao().getOccurrence(50L, LocalDate.of(2026, 11, 15).toEpochDay())!!
            assertEquals(500L, restoredOcc.linkedAccountTransactionId)
            assertEquals(600L, restoredOcc.linkedDebtTransactionId)
            // Dangling promo on debtTx was nulled
            assertNull(db.transactionHistoryDao().getDebtTransactionById(600L)!!.linkedPromoId)
            // Dangling source tx on paycheckDebtPayment was nulled, valid debt tx kept
            val restoredPdp = db.debtDao().getPaycheckDebtPayment(10L, "1_20770")!!
            assertNull(restoredPdp.sourceAccountTransactionId)
            assertEquals(600L, restoredPdp.debtTransactionId)
        } finally {
            db.close()
        }
    }

    @Test
    fun allMigrations_v1ThroughV10ExecuteCleanlyWithZeroForeignKeyViolations() = runTest {
        val dbFile = File.createTempFile("budget_migration_v1_v10_", ".db")
        try {
            // 1. Seed a real SQLite v1 database file with PRAGMA user_version = 1
            val seedConn = BundledSQLiteDriver().open(dbFile.absolutePath)
            try {
                seedConn.execSQL("PRAGMA foreign_keys = OFF")
                createV1Schema(seedConn)
                seedConn.execSQL("INSERT INTO `debts` VALUES (1, 'Legacy Card', 100000, 80000, 1999, 3000, 15, 0, 1, NULL, '', 1700000000000)")
                seedConn.execSQL("INSERT INTO `budget_items` VALUES (1, 'Card Payment', 3000, 'DEBT_PAYMENT', 'Debt', '', 1, 'MONTHLY', 1, 'DAY_OF_MONTH', 15, 1, '1', 1, 20000, NULL, 1, 0, 1700000000000)")
                seedConn.execSQL("INSERT INTO `occurrence_records` VALUES (1, 1, 20015, 3000, 1, 1700000000000, 0, 9999)")
                seedConn.execSQL("INSERT INTO `debt_transactions` VALUES (1, 1, 'PAYMENT', -3000, 80000, 20015, 'Paid', 1700000000000)")
                seedConn.execSQL("PRAGMA user_version = 1")
            } finally {
                seedConn.close()
            }

            // 2. Open via Room — runs ALL_MIGRATIONS (v1 -> v10) AND Room's full onValidateSchema()
            val stubContext = object : ContextWrapper(null) {
                override fun getApplicationContext() = this
                override fun getDatabasePath(name: String): File = File(name)
            }
            val migratedDb = Room.databaseBuilder(stubContext, BudgetDatabase::class.java, dbFile.absolutePath)
                .setDriver(BundledSQLiteDriver())
                .setJournalMode(RoomDatabase.JournalMode.TRUNCATE)
                .setQueryCoroutineContext(Dispatchers.IO)
                .addMigrations(*BudgetDatabase.ALL_MIGRATIONS)
                .addCallback(BudgetDatabase.DATABASE_CALLBACK)
                .build()
            try {
                // Force Room open + migration + schema validation + verify migrated rows
                val debts = migratedDb.debtDao().getAllDebtsOnce()
                assertEquals(1, debts.size)
                assertEquals("Legacy Card", debts.first().name)
                val items = migratedDb.scheduleDao().getAllBudgetItemsOnce()
                assertEquals(1, items.size)
                val occ = migratedDb.scheduleDao().getOccurrence(1L, 20015L)
                assertNotNull(occ)
                assertNull("Dangling linkedDebtTransactionId must be healed to NULL", occ!!.linkedDebtTransactionId)
                assertNotNull(migratedDb.transactionHistoryDao().getDebtTransactionById(1L))
            } finally {
                migratedDb.close()
            }

            // 3. Reopen raw SQLite connection to verify integrity_check, foreign_key_check & v10 indexes
            val checkConn = BundledSQLiteDriver().open(dbFile.absolutePath)
            try {
                checkConn.execSQL("PRAGMA foreign_keys = ON")
                assertEquals("ok", querySingleString(checkConn, "PRAGMA integrity_check"))
                assertEquals(0, countQueryRows(checkConn, "PRAGMA foreign_key_check"))
                val indexNames = queryIndexNames(checkConn)
                assertTrue(indexNames.contains("index_bank_accounts_simpleFinAccountId"))
                assertTrue(indexNames.contains("index_debts_simpleFinAccountId"))
                assertTrue(indexNames.contains("index_goal_contributions_goalId_paycheckKey"))
                assertTrue(indexNames.contains("index_account_transactions_accountId_isPending_dateEpochDay_id"))
                assertTrue(indexNames.contains("index_debt_transactions_debtId_isPending_dateEpochDay_id"))
            } finally {
                checkConn.close()
            }
        } finally {
            dbFile.delete()
            File(dbFile.absolutePath + "-wal").delete()
            File(dbFile.absolutePath + "-shm").delete()
            File(dbFile.absolutePath + "-journal").delete()
        }
    }

    @Test
    fun migration9To10_healsDirtyV9DuplicatesAndDanglingTransactionLinks() {
        val conn = BundledSQLiteDriver().open(":memory:")
        try {
            conn.execSQL("PRAGMA foreign_keys = OFF")
            createV1Schema(conn)

            // Migrate v1 -> v9
            for (migration in BudgetDatabase.ALL_MIGRATIONS.dropLast(1)) {
                migration.migrate(conn)
            }

            // Inject dirty v9 data: duplicate simpleFinAccountId on accounts & debts,
            // duplicate (goalId, paycheckKey), and dangling tx references on occurrences/goals/paycheck_debt_payments
            conn.execSQL("INSERT INTO `bank_accounts` (`id`,`name`,`type`,`balanceCents`,`isDefaultForBills`,`notes`,`createdAtEpochMillis`,`simpleFinAccountId`) VALUES (1,'A','CHECKING',1000,0,'',1,'SF-DUP')")
            conn.execSQL("INSERT INTO `bank_accounts` (`id`,`name`,`type`,`balanceCents`,`isDefaultForBills`,`notes`,`createdAtEpochMillis`,`simpleFinAccountId`) VALUES (2,'B','CHECKING',2000,0,'',1,'SF-DUP')")
            conn.execSQL("INSERT INTO `debts` (`id`,`name`,`debtType`,`originalBalanceCents`,`currentBalanceCents`,`aprBasisPoints`,`minimumPaymentCents`,`dueDayOfMonth`,`autoIncrementMonthlyInterest`,`interestDayOfMonth`,`notes`,`createdAtEpochMillis`,`simpleFinAccountId`,`priorityRank`) VALUES (1,'D1','CREDIT_CARD',0,5000,0,0,1,0,1,'',1,'SF-D-DUP',0)")
            conn.execSQL("INSERT INTO `debts` (`id`,`name`,`debtType`,`originalBalanceCents`,`currentBalanceCents`,`aprBasisPoints`,`minimumPaymentCents`,`dueDayOfMonth`,`autoIncrementMonthlyInterest`,`interestDayOfMonth`,`notes`,`createdAtEpochMillis`,`simpleFinAccountId`,`priorityRank`) VALUES (2,'D2','CREDIT_CARD',0,6000,0,0,1,0,1,'',1,'SF-D-DUP',0)")
            conn.execSQL("INSERT INTO `savings_goals` (`id`,`name`,`targetAmountCents`,`savedAmountCents`,`targetDateEpochDay`,`linkedAccountId`,`includeInPaycheckPlan`,`isCompleted`,`notes`,`createdAtEpochMillis`) VALUES (1,'G1',10000,0,21000,1,1,0,'',1)")
            conn.execSQL("INSERT INTO `goal_contributions` (`id`,`goalId`,`amountCents`,`dateEpochDay`,`paycheckKey`,`sourceAccountTransactionId`,`destAccountTransactionId`,`note`,`createdAtEpochMillis`) VALUES (1,1,1000,20700,'1_20700',777,888,'old',1)")
            conn.execSQL("INSERT INTO `goal_contributions` (`id`,`goalId`,`amountCents`,`dateEpochDay`,`paycheckKey`,`sourceAccountTransactionId`,`destAccountTransactionId`,`note`,`createdAtEpochMillis`) VALUES (2,1,2000,20700,'1_20700',777,NULL,'new',1)")
            conn.execSQL("INSERT INTO `paycheck_debt_payments` (`id`,`debtId`,`paycheckKey`,`amountCents`,`dateEpochDay`,`sourceAccountTransactionId`,`debtTransactionId`,`note`,`createdAtEpochMillis`) VALUES (1,1,'1_20700',3000,20700,777,999,'pdp',1)")

            // Run MIGRATION_9_10
            BudgetDatabase.MIGRATION_9_10.migrate(conn)
            conn.execSQL("PRAGMA foreign_keys = ON")

            assertEquals("ok", querySingleString(conn, "PRAGMA integrity_check"))
            assertEquals(0, countQueryRows(conn, "PRAGMA foreign_key_check"))
            // Duplicate simpleFinAccountId nulled on the second row
            assertEquals(1, querySingleInt(conn, "SELECT COUNT(*) FROM bank_accounts WHERE simpleFinAccountId = 'SF-DUP'"))
            assertEquals(1, querySingleInt(conn, "SELECT COUNT(*) FROM bank_accounts WHERE simpleFinAccountId IS NULL"))
            assertEquals(1, querySingleInt(conn, "SELECT COUNT(*) FROM debts WHERE simpleFinAccountId = 'SF-D-DUP'"))
            assertEquals(1, querySingleInt(conn, "SELECT COUNT(*) FROM debts WHERE simpleFinAccountId IS NULL"))
            // Duplicate goal_contributions(goalId, paycheckKey) deduplicated keeping highest id (2) and dangling tx nulled
            assertEquals(1, querySingleInt(conn, "SELECT COUNT(*) FROM goal_contributions"))
            assertEquals(2, querySingleInt(conn, "SELECT id FROM goal_contributions"))
            assertEquals(1, querySingleInt(conn, "SELECT COUNT(*) FROM goal_contributions WHERE sourceAccountTransactionId IS NULL"))
            // Dangling tx links on paycheck_debt_payments healed to NULL
            assertEquals(1, querySingleInt(conn, "SELECT COUNT(*) FROM paycheck_debt_payments WHERE sourceAccountTransactionId IS NULL AND debtTransactionId IS NULL"))
        } finally {
            conn.close()
        }
    }

    private fun createV1Schema(conn: SQLiteConnection) {
        conn.execSQL(
            """
            CREATE TABLE `debts` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `name` TEXT NOT NULL,
                `originalBalanceCents` INTEGER NOT NULL,
                `currentBalanceCents` INTEGER NOT NULL,
                `aprBasisPoints` INTEGER NOT NULL,
                `minimumPaymentCents` INTEGER NOT NULL,
                `dueDayOfMonth` INTEGER NOT NULL,
                `autoIncrementMonthlyInterest` INTEGER NOT NULL,
                `interestDayOfMonth` INTEGER NOT NULL,
                `lastInterestAppliedYearMonth` TEXT,
                `notes` TEXT NOT NULL,
                `createdAtEpochMillis` INTEGER NOT NULL
            )
            """.trimIndent()
        )
        conn.execSQL(
            """
            CREATE TABLE `budget_items` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `title` TEXT NOT NULL,
                `amountCents` INTEGER NOT NULL,
                `kind` TEXT NOT NULL,
                `category` TEXT NOT NULL,
                `notes` TEXT NOT NULL,
                `isActive` INTEGER NOT NULL,
                `frequency` TEXT NOT NULL,
                `interval` INTEGER NOT NULL,
                `scheduleMode` TEXT NOT NULL,
                `dayOfMonth` INTEGER NOT NULL,
                `dayOfWeek` INTEGER NOT NULL,
                `weekOrdinalsCsv` TEXT NOT NULL,
                `monthOfYear` INTEGER NOT NULL,
                `startDateEpochDay` INTEGER NOT NULL,
                `endDateEpochDay` INTEGER,
                `linkedDebtId` INTEGER,
                `autoApplyToDebtOnDue` INTEGER NOT NULL,
                `createdAtEpochMillis` INTEGER NOT NULL,
                FOREIGN KEY(`linkedDebtId`) REFERENCES `debts`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL
            )
            """.trimIndent()
        )
        conn.execSQL("CREATE INDEX `index_budget_items_linkedDebtId` ON `budget_items` (`linkedDebtId`)")
        conn.execSQL(
            """
            CREATE TABLE `occurrence_records` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `budgetItemId` INTEGER NOT NULL,
                `scheduledDateEpochDay` INTEGER NOT NULL,
                `actualAmountCents` INTEGER NOT NULL,
                `isCompleted` INTEGER NOT NULL,
                `completedAtEpochMillis` INTEGER,
                `isSkipped` INTEGER NOT NULL,
                `linkedDebtTransactionId` INTEGER,
                FOREIGN KEY(`budgetItemId`) REFERENCES `budget_items`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
            )
            """.trimIndent()
        )
        conn.execSQL("CREATE UNIQUE INDEX `index_occurrence_records_budgetItemId_scheduledDateEpochDay` ON `occurrence_records` (`budgetItemId`, `scheduledDateEpochDay`)")
        conn.execSQL(
            """
            CREATE TABLE `debt_transactions` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `debtId` INTEGER NOT NULL,
                `type` TEXT NOT NULL,
                `amountCents` INTEGER NOT NULL,
                `balanceAfterCents` INTEGER NOT NULL,
                `dateEpochDay` INTEGER NOT NULL,
                `note` TEXT NOT NULL,
                `createdAtEpochMillis` INTEGER NOT NULL,
                FOREIGN KEY(`debtId`) REFERENCES `debts`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
            )
            """.trimIndent()
        )
        conn.execSQL("CREATE INDEX `index_debt_transactions_debtId` ON `debt_transactions` (`debtId`)")
        conn.execSQL("CREATE INDEX `index_debt_transactions_dateEpochDay` ON `debt_transactions` (`dateEpochDay`)")
    }

    private fun querySingleString(conn: SQLiteConnection, sql: String): String =
        conn.prepare(sql).use { stmt ->
            assertTrue(stmt.step())
            stmt.getText(0)
        }

    private fun querySingleInt(conn: SQLiteConnection, sql: String): Int =
        conn.prepare(sql).use { stmt ->
            assertTrue(stmt.step())
            stmt.getLong(0).toInt()
        }

    private fun countQueryRows(conn: SQLiteConnection, sql: String): Int =
        conn.prepare(sql).use { stmt ->
            var count = 0
            while (stmt.step()) count++
            count
        }

    private fun queryIndexNames(conn: SQLiteConnection): List<String> =
        conn.prepare("SELECT name FROM sqlite_master WHERE type = 'index'").use { stmt ->
            val out = mutableListOf<String>()
            while (stmt.step()) out += stmt.getText(0)
            out
        }
}
