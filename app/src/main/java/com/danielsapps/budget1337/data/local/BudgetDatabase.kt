package com.danielsapps.budget1337.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL

@Database(
    entities = [
        BankAccountEntity::class,
        AccountTransactionEntity::class,
        SavingsGoalEntity::class,
        GoalContributionEntity::class,
        DebtEntity::class,
        DebtPromoEntity::class,
        BudgetItemEntity::class,
        OccurrenceRecordEntity::class,
        DebtTransactionEntity::class,
        PaycheckDebtPaymentEntity::class
    ],
    version = 10,
    exportSchema = true
)
@TypeConverters(Converters::class)
abstract class BudgetDatabase : RoomDatabase() {
    abstract fun accountGoalDao(): AccountGoalDao
    abstract fun debtDao(): DebtDao
    abstract fun scheduleDao(): ScheduleDao
    abstract fun transactionHistoryDao(): TransactionHistoryDao

    companion object {
        @Volatile
        private var INSTANCE: BudgetDatabase? = null

        private fun sqlMigration(
            startVersion: Int,
            endVersion: Int,
            block: (SQLiteConnection) -> Unit
        ): Migration = object : Migration(startVersion, endVersion) {
            override fun migrate(connection: SQLiteConnection) {
                block(connection)
            }
        }

        val MIGRATION_1_2: Migration = sqlMigration(1, 2) { db ->
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `bank_accounts` (
                    `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    `name` TEXT NOT NULL,
                    `type` TEXT NOT NULL,
                    `balanceCents` INTEGER NOT NULL,
                    `isDefaultForBills` INTEGER NOT NULL,
                    `notes` TEXT NOT NULL,
                    `createdAtEpochMillis` INTEGER NOT NULL
                )
                """.trimIndent()
            )
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `account_transactions` (
                    `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    `accountId` INTEGER NOT NULL,
                    `type` TEXT NOT NULL,
                    `amountCents` INTEGER NOT NULL,
                    `balanceAfterCents` INTEGER NOT NULL,
                    `dateEpochDay` INTEGER NOT NULL,
                    `note` TEXT NOT NULL,
                    `createdAtEpochMillis` INTEGER NOT NULL,
                    FOREIGN KEY(`accountId`) REFERENCES `bank_accounts`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                )
                """.trimIndent()
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_account_transactions_accountId` ON `account_transactions` (`accountId`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_account_transactions_dateEpochDay` ON `account_transactions` (`dateEpochDay`)")

            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `savings_goals` (
                    `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    `name` TEXT NOT NULL,
                    `targetAmountCents` INTEGER NOT NULL,
                    `savedAmountCents` INTEGER NOT NULL,
                    `targetDateEpochDay` INTEGER NOT NULL,
                    `linkedAccountId` INTEGER,
                    `includeInPaycheckPlan` INTEGER NOT NULL,
                    `isCompleted` INTEGER NOT NULL,
                    `notes` TEXT NOT NULL,
                    `createdAtEpochMillis` INTEGER NOT NULL,
                    FOREIGN KEY(`linkedAccountId`) REFERENCES `bank_accounts`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL
                )
                """.trimIndent()
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_savings_goals_linkedAccountId` ON `savings_goals` (`linkedAccountId`)")

            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `goal_contributions` (
                    `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    `goalId` INTEGER NOT NULL,
                    `amountCents` INTEGER NOT NULL,
                    `dateEpochDay` INTEGER NOT NULL,
                    `paycheckKey` TEXT,
                    `sourceAccountTransactionId` INTEGER,
                    `destAccountTransactionId` INTEGER,
                    `note` TEXT NOT NULL,
                    `createdAtEpochMillis` INTEGER NOT NULL,
                    FOREIGN KEY(`goalId`) REFERENCES `savings_goals`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                )
                """.trimIndent()
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_goal_contributions_goalId` ON `goal_contributions` (`goalId`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_goal_contributions_dateEpochDay` ON `goal_contributions` (`dateEpochDay`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_goal_contributions_paycheckKey` ON `goal_contributions` (`paycheckKey`)")

            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `budget_items_new` (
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
                    `paycheckSplitCount` INTEGER NOT NULL DEFAULT 0,
                    `linkedAccountId` INTEGER,
                    `createdAtEpochMillis` INTEGER NOT NULL,
                    FOREIGN KEY(`linkedDebtId`) REFERENCES `debts`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL,
                    FOREIGN KEY(`linkedAccountId`) REFERENCES `bank_accounts`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL
                )
                """.trimIndent()
            )
            db.execSQL(
                """
                INSERT INTO `budget_items_new` (
                    `id`, `title`, `amountCents`, `kind`, `category`, `notes`, `isActive`,
                    `frequency`, `interval`, `scheduleMode`, `dayOfMonth`, `dayOfWeek`,
                    `weekOrdinalsCsv`, `monthOfYear`, `startDateEpochDay`, `endDateEpochDay`,
                    `linkedDebtId`, `autoApplyToDebtOnDue`, `paycheckSplitCount`, `linkedAccountId`,
                    `createdAtEpochMillis`
                )
                SELECT
                    `id`, `title`, `amountCents`, `kind`, `category`, `notes`, `isActive`,
                    `frequency`, `interval`, `scheduleMode`, `dayOfMonth`, `dayOfWeek`,
                    `weekOrdinalsCsv`, `monthOfYear`, `startDateEpochDay`, `endDateEpochDay`,
                    `linkedDebtId`, `autoApplyToDebtOnDue`, 0, NULL, `createdAtEpochMillis`
                FROM `budget_items`
                """.trimIndent()
            )
            db.execSQL("DROP TABLE `budget_items`")
            db.execSQL("ALTER TABLE `budget_items_new` RENAME TO `budget_items`")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_budget_items_linkedDebtId` ON `budget_items` (`linkedDebtId`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_budget_items_linkedAccountId` ON `budget_items` (`linkedAccountId`)")

            db.execSQL("ALTER TABLE `occurrence_records` ADD COLUMN `linkedAccountTransactionId` INTEGER")
        }

        val MIGRATION_2_3: Migration = sqlMigration(2, 3) { db ->
            db.execSQL("ALTER TABLE `bank_accounts` ADD COLUMN `simpleFinAccountId` TEXT")
            db.execSQL("ALTER TABLE `bank_accounts` ADD COLUMN `lastSimpleFinSyncEpochMillis` INTEGER")

            db.execSQL("ALTER TABLE `account_transactions` ADD COLUMN `externalTransactionId` TEXT")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_account_transactions_externalTransactionId` ON `account_transactions` (`externalTransactionId`)")

            db.execSQL("ALTER TABLE `debts` ADD COLUMN `simpleFinAccountId` TEXT")
            db.execSQL("ALTER TABLE `debts` ADD COLUMN `lastSimpleFinSyncEpochMillis` INTEGER")

            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `debt_promos` (
                    `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    `debtId` INTEGER NOT NULL,
                    `name` TEXT NOT NULL,
                    `originalBalanceCents` INTEGER NOT NULL,
                    `currentBalanceCents` INTEGER NOT NULL,
                    `promoAprBasisPoints` INTEGER NOT NULL,
                    `financingMonths` INTEGER NOT NULL,
                    `startDateEpochDay` INTEGER NOT NULL,
                    `promoEndDateEpochDay` INTEGER NOT NULL,
                    `notes` TEXT NOT NULL,
                    `createdAtEpochMillis` INTEGER NOT NULL,
                    FOREIGN KEY(`debtId`) REFERENCES `debts`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                )
                """.trimIndent()
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_debt_promos_debtId` ON `debt_promos` (`debtId`)")

            // Recreate budget_items to add linkedPromoId foreign key cleanly.
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `budget_items_v3` (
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
                    `linkedPromoId` INTEGER,
                    `autoApplyToDebtOnDue` INTEGER NOT NULL,
                    `paycheckSplitCount` INTEGER NOT NULL,
                    `linkedAccountId` INTEGER,
                    `createdAtEpochMillis` INTEGER NOT NULL,
                    FOREIGN KEY(`linkedDebtId`) REFERENCES `debts`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL,
                    FOREIGN KEY(`linkedAccountId`) REFERENCES `bank_accounts`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL,
                    FOREIGN KEY(`linkedPromoId`) REFERENCES `debt_promos`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL
                )
                """.trimIndent()
            )
            db.execSQL(
                """
                INSERT INTO `budget_items_v3` (
                    `id`, `title`, `amountCents`, `kind`, `category`, `notes`, `isActive`,
                    `frequency`, `interval`, `scheduleMode`, `dayOfMonth`, `dayOfWeek`,
                    `weekOrdinalsCsv`, `monthOfYear`, `startDateEpochDay`, `endDateEpochDay`,
                    `linkedDebtId`, `linkedPromoId`, `autoApplyToDebtOnDue`, `paycheckSplitCount`,
                    `linkedAccountId`, `createdAtEpochMillis`
                )
                SELECT
                    `id`, `title`, `amountCents`, `kind`, `category`, `notes`, `isActive`,
                    `frequency`, `interval`, `scheduleMode`, `dayOfMonth`, `dayOfWeek`,
                    `weekOrdinalsCsv`, `monthOfYear`, `startDateEpochDay`, `endDateEpochDay`,
                    `linkedDebtId`, NULL, `autoApplyToDebtOnDue`, `paycheckSplitCount`,
                    `linkedAccountId`, `createdAtEpochMillis`
                FROM `budget_items`
                """.trimIndent()
            )
            db.execSQL("DROP TABLE `budget_items`")
            db.execSQL("ALTER TABLE `budget_items_v3` RENAME TO `budget_items`")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_budget_items_linkedDebtId` ON `budget_items` (`linkedDebtId`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_budget_items_linkedAccountId` ON `budget_items` (`linkedAccountId`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_budget_items_linkedPromoId` ON `budget_items` (`linkedPromoId`)")

            db.execSQL("ALTER TABLE `occurrence_records` ADD COLUMN `externalTransactionId` TEXT")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_occurrence_records_externalTransactionId` ON `occurrence_records` (`externalTransactionId`)")

            // Recreate debt_transactions to add linkedPromoId foreign key & externalTransactionId.
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `debt_transactions_v3` (
                    `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    `debtId` INTEGER NOT NULL,
                    `type` TEXT NOT NULL,
                    `amountCents` INTEGER NOT NULL,
                    `balanceAfterCents` INTEGER NOT NULL,
                    `dateEpochDay` INTEGER NOT NULL,
                    `note` TEXT NOT NULL,
                    `linkedPromoId` INTEGER,
                    `externalTransactionId` TEXT,
                    `createdAtEpochMillis` INTEGER NOT NULL,
                    FOREIGN KEY(`debtId`) REFERENCES `debts`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE,
                    FOREIGN KEY(`linkedPromoId`) REFERENCES `debt_promos`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL
                )
                """.trimIndent()
            )
            db.execSQL(
                """
                INSERT INTO `debt_transactions_v3` (
                    `id`, `debtId`, `type`, `amountCents`, `balanceAfterCents`,
                    `dateEpochDay`, `note`, `linkedPromoId`, `externalTransactionId`,
                    `createdAtEpochMillis`
                )
                SELECT
                    `id`, `debtId`, `type`, `amountCents`, `balanceAfterCents`,
                    `dateEpochDay`, `note`, NULL, NULL, `createdAtEpochMillis`
                FROM `debt_transactions`
                """.trimIndent()
            )
            db.execSQL("DROP TABLE `debt_transactions`")
            db.execSQL("ALTER TABLE `debt_transactions_v3` RENAME TO `debt_transactions`")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_debt_transactions_debtId` ON `debt_transactions` (`debtId`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_debt_transactions_dateEpochDay` ON `debt_transactions` (`dateEpochDay`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_debt_transactions_linkedPromoId` ON `debt_transactions` (`linkedPromoId`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_debt_transactions_externalTransactionId` ON `debt_transactions` (`externalTransactionId`)")
        }

        val MIGRATION_3_4: Migration = sqlMigration(3, 4) { db ->
            db.execSQL("ALTER TABLE `bank_accounts` ADD COLUMN `availableBalanceCents` INTEGER")
            db.execSQL("ALTER TABLE `bank_accounts` ADD COLUMN `holdingsJson` TEXT NOT NULL DEFAULT ''")
            db.execSQL("ALTER TABLE `debts` ADD COLUMN `debtType` TEXT NOT NULL DEFAULT 'CREDIT_CARD'")
            db.execSQL("ALTER TABLE `debts` ADD COLUMN `availableCreditCents` INTEGER")
        }

        val MIGRATION_4_5: Migration = sqlMigration(4, 5) { db ->
            // 1. Add pending/rawDescription metadata to synced & manual transactions
            db.execSQL("ALTER TABLE `account_transactions` ADD COLUMN `isPending` INTEGER NOT NULL DEFAULT 0")
            db.execSQL("ALTER TABLE `account_transactions` ADD COLUMN `rawDescription` TEXT NOT NULL DEFAULT ''")
            db.execSQL("ALTER TABLE `debt_transactions` ADD COLUMN `isPending` INTEGER NOT NULL DEFAULT 0")
            db.execSQL("ALTER TABLE `debt_transactions` ADD COLUMN `rawDescription` TEXT NOT NULL DEFAULT ''")

            // 2. Preserve holdings JSON on debts if converted from an investment/retirement account
            db.execSQL("ALTER TABLE `debts` ADD COLUMN `holdingsJson` TEXT NOT NULL DEFAULT ''")

            // 3. Single-occurrence date reschedule & note support
            db.execSQL("ALTER TABLE `occurrence_records` ADD COLUMN `overrideDateEpochDay` INTEGER")
            db.execSQL("ALTER TABLE `occurrence_records` ADD COLUMN `note` TEXT NOT NULL DEFAULT ''")

            // 4. Deduplicate any legacy duplicate (accountId, externalTransactionId) rows before adding UNIQUE indices
            db.execSQL(
                """
                DELETE FROM `account_transactions`
                WHERE `externalTransactionId` IS NOT NULL
                  AND `id` NOT IN (
                      SELECT MIN(`id`) FROM `account_transactions`
                      WHERE `externalTransactionId` IS NOT NULL
                      GROUP BY `accountId`, `externalTransactionId`
                  )
                """.trimIndent()
            )
            db.execSQL(
                """
                DELETE FROM `debt_transactions`
                WHERE `externalTransactionId` IS NOT NULL
                  AND `id` NOT IN (
                      SELECT MIN(`id`) FROM `debt_transactions`
                      WHERE `externalTransactionId` IS NOT NULL
                      GROUP BY `debtId`, `externalTransactionId`
                  )
                """.trimIndent()
            )

            // 5. High-volume composite sort & deduplication indices
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_bank_accounts_simpleFinAccountId` ON `bank_accounts` (`simpleFinAccountId`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_debts_simpleFinAccountId` ON `debts` (`simpleFinAccountId`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_account_transactions_accountId_dateEpochDay_id` ON `account_transactions` (`accountId`, `dateEpochDay`, `id`)")
            db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_account_transactions_accountId_externalTransactionId` ON `account_transactions` (`accountId`, `externalTransactionId`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_debt_transactions_debtId_dateEpochDay_id` ON `debt_transactions` (`debtId`, `dateEpochDay`, `id`)")
            db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_debt_transactions_debtId_externalTransactionId` ON `debt_transactions` (`debtId`, `externalTransactionId`)")
        }

        val MIGRATION_5_6: Migration = sqlMigration(5, 6) { db ->
            // Drop redundant single-column prefix indices (covered by composite (accountId/debtId, dateEpochDay, id))
            db.execSQL("DROP INDEX IF EXISTS `index_account_transactions_accountId`")
            db.execSQL("DROP INDEX IF EXISTS `index_debt_transactions_debtId`")

            // Add O(log N) lookup indices for atomic manual transaction Undo
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_occurrence_records_linkedAccountTransactionId` ON `occurrence_records` (`linkedAccountTransactionId`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_occurrence_records_linkedDebtTransactionId` ON `occurrence_records` (`linkedDebtTransactionId`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_goal_contributions_sourceAccountTransactionId` ON `goal_contributions` (`sourceAccountTransactionId`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_goal_contributions_destAccountTransactionId` ON `goal_contributions` (`destAccountTransactionId`)")
        }

        val MIGRATION_6_7: Migration = sqlMigration(6, 7) { db ->
            db.execSQL("ALTER TABLE `budget_items` ADD COLUMN `paybackSplitFrequency` TEXT NOT NULL DEFAULT 'NONE'")
            db.execSQL("ALTER TABLE `budget_items` ADD COLUMN `paybackSplitCount` INTEGER NOT NULL DEFAULT 1")
            db.execSQL("ALTER TABLE `budget_items` ADD COLUMN `paybackStartDateEpochDay` INTEGER")
        }

        val MIGRATION_7_8: Migration = sqlMigration(7, 8) { db ->
            db.execSQL("ALTER TABLE `debts` ADD COLUMN `priorityRank` INTEGER NOT NULL DEFAULT 0")
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `paycheck_debt_payments` (
                    `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    `debtId` INTEGER NOT NULL,
                    `paycheckKey` TEXT NOT NULL,
                    `amountCents` INTEGER NOT NULL,
                    `dateEpochDay` INTEGER NOT NULL,
                    `sourceAccountTransactionId` INTEGER,
                    `debtTransactionId` INTEGER,
                    `note` TEXT NOT NULL,
                    `createdAtEpochMillis` INTEGER NOT NULL,
                    FOREIGN KEY(`debtId`) REFERENCES `debts`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                )
                """.trimIndent()
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_paycheck_debt_payments_debtId` ON `paycheck_debt_payments` (`debtId`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_paycheck_debt_payments_paycheckKey` ON `paycheck_debt_payments` (`paycheckKey`)")
            db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_paycheck_debt_payments_debtId_paycheckKey` ON `paycheck_debt_payments` (`debtId`, `paycheckKey`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_paycheck_debt_payments_sourceAccountTransactionId` ON `paycheck_debt_payments` (`sourceAccountTransactionId`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_paycheck_debt_payments_debtTransactionId` ON `paycheck_debt_payments` (`debtTransactionId`)")
        }

        val MIGRATION_8_9: Migration = sqlMigration(8, 9) { db ->
            db.execSQL("ALTER TABLE `occurrence_records` ADD COLUMN `minPaycheckDateEpochDay` INTEGER")
        }

        val MIGRATION_9_10: Migration = sqlMigration(9, 10) { db ->
            // 1. Normalize & deduplicate SimpleFIN IDs before enforcing UNIQUE indices
            db.execSQL("UPDATE `bank_accounts` SET `simpleFinAccountId` = NULL WHERE `simpleFinAccountId` IS NOT NULL AND TRIM(`simpleFinAccountId`) = ''")
            db.execSQL(
                """
                UPDATE `bank_accounts` SET `simpleFinAccountId` = NULL
                WHERE `simpleFinAccountId` IS NOT NULL
                  AND `id` NOT IN (
                      SELECT MIN(`id`) FROM `bank_accounts`
                      WHERE `simpleFinAccountId` IS NOT NULL
                      GROUP BY `simpleFinAccountId`
                  )
                """.trimIndent()
            )
            db.execSQL("DROP INDEX IF EXISTS `index_bank_accounts_simpleFinAccountId`")
            db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_bank_accounts_simpleFinAccountId` ON `bank_accounts` (`simpleFinAccountId`)")

            db.execSQL("UPDATE `debts` SET `simpleFinAccountId` = NULL WHERE `simpleFinAccountId` IS NOT NULL AND TRIM(`simpleFinAccountId`) = ''")
            db.execSQL(
                """
                UPDATE `debts` SET `simpleFinAccountId` = NULL
                WHERE `simpleFinAccountId` IS NOT NULL
                  AND `id` NOT IN (
                      SELECT MIN(`id`) FROM `debts`
                      WHERE `simpleFinAccountId` IS NOT NULL
                      GROUP BY `simpleFinAccountId`
                  )
                """.trimIndent()
            )
            db.execSQL("DROP INDEX IF EXISTS `index_debts_simpleFinAccountId`")
            db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_debts_simpleFinAccountId` ON `debts` (`simpleFinAccountId`)")

            // 2. Upgrade transaction pagination indices to cover ORDER BY isPending DESC, dateEpochDay DESC, id DESC
            db.execSQL("DROP INDEX IF EXISTS `index_account_transactions_accountId_dateEpochDay_id`")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_account_transactions_accountId_isPending_dateEpochDay_id` ON `account_transactions` (`accountId`, `isPending`, `dateEpochDay`, `id`)")
            db.execSQL("DROP INDEX IF EXISTS `index_debt_transactions_debtId_dateEpochDay_id`")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_debt_transactions_debtId_isPending_dateEpochDay_id` ON `debt_transactions` (`debtId`, `isPending`, `dateEpochDay`, `id`)")

            // 3. Recreate goal_contributions with SET NULL FKs on account tx references & UNIQUE (goalId, paycheckKey)
            db.execSQL("UPDATE `goal_contributions` SET `paycheckKey` = NULL WHERE `paycheckKey` IS NOT NULL AND TRIM(`paycheckKey`) = ''")
            db.execSQL(
                """
                DELETE FROM `goal_contributions`
                WHERE `paycheckKey` IS NOT NULL
                  AND `id` NOT IN (
                      SELECT MAX(`id`) FROM `goal_contributions`
                      WHERE `paycheckKey` IS NOT NULL
                      GROUP BY `goalId`, `paycheckKey`
                  )
                """.trimIndent()
            )
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `goal_contributions_v10` (
                    `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    `goalId` INTEGER NOT NULL,
                    `amountCents` INTEGER NOT NULL,
                    `dateEpochDay` INTEGER NOT NULL,
                    `paycheckKey` TEXT,
                    `sourceAccountTransactionId` INTEGER,
                    `destAccountTransactionId` INTEGER,
                    `note` TEXT NOT NULL,
                    `createdAtEpochMillis` INTEGER NOT NULL,
                    FOREIGN KEY(`goalId`) REFERENCES `savings_goals`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE,
                    FOREIGN KEY(`sourceAccountTransactionId`) REFERENCES `account_transactions`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL,
                    FOREIGN KEY(`destAccountTransactionId`) REFERENCES `account_transactions`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL
                )
                """.trimIndent()
            )
            db.execSQL(
                """
                INSERT INTO `goal_contributions_v10` (
                    `id`, `goalId`, `amountCents`, `dateEpochDay`, `paycheckKey`,
                    `sourceAccountTransactionId`, `destAccountTransactionId`, `note`, `createdAtEpochMillis`
                )
                SELECT
                    `id`, `goalId`, `amountCents`, `dateEpochDay`, `paycheckKey`,
                    CASE WHEN `sourceAccountTransactionId` IN (SELECT `id` FROM `account_transactions`) THEN `sourceAccountTransactionId` ELSE NULL END,
                    CASE WHEN `destAccountTransactionId` IN (SELECT `id` FROM `account_transactions`) THEN `destAccountTransactionId` ELSE NULL END,
                    `note`, `createdAtEpochMillis`
                FROM `goal_contributions`
                WHERE `goalId` IN (SELECT `id` FROM `savings_goals`)
                """.trimIndent()
            )
            db.execSQL("DROP TABLE `goal_contributions`")
            db.execSQL("ALTER TABLE `goal_contributions_v10` RENAME TO `goal_contributions`")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_goal_contributions_goalId` ON `goal_contributions` (`goalId`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_goal_contributions_dateEpochDay` ON `goal_contributions` (`dateEpochDay`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_goal_contributions_paycheckKey` ON `goal_contributions` (`paycheckKey`)")
            db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_goal_contributions_goalId_paycheckKey` ON `goal_contributions` (`goalId`, `paycheckKey`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_goal_contributions_sourceAccountTransactionId` ON `goal_contributions` (`sourceAccountTransactionId`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_goal_contributions_destAccountTransactionId` ON `goal_contributions` (`destAccountTransactionId`)")

            // 4. Recreate occurrence_records with SET NULL FKs on linked account & debt transactions
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `occurrence_records_v10` (
                    `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    `budgetItemId` INTEGER NOT NULL,
                    `scheduledDateEpochDay` INTEGER NOT NULL,
                    `actualAmountCents` INTEGER NOT NULL,
                    `isCompleted` INTEGER NOT NULL,
                    `completedAtEpochMillis` INTEGER,
                    `isSkipped` INTEGER NOT NULL,
                    `linkedDebtTransactionId` INTEGER,
                    `linkedAccountTransactionId` INTEGER,
                    `externalTransactionId` TEXT,
                    `overrideDateEpochDay` INTEGER,
                    `minPaycheckDateEpochDay` INTEGER,
                    `note` TEXT NOT NULL,
                    FOREIGN KEY(`budgetItemId`) REFERENCES `budget_items`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE,
                    FOREIGN KEY(`linkedDebtTransactionId`) REFERENCES `debt_transactions`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL,
                    FOREIGN KEY(`linkedAccountTransactionId`) REFERENCES `account_transactions`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL
                )
                """.trimIndent()
            )
            db.execSQL(
                """
                INSERT INTO `occurrence_records_v10` (
                    `id`, `budgetItemId`, `scheduledDateEpochDay`, `actualAmountCents`, `isCompleted`,
                    `completedAtEpochMillis`, `isSkipped`, `linkedDebtTransactionId`, `linkedAccountTransactionId`,
                    `externalTransactionId`, `overrideDateEpochDay`, `minPaycheckDateEpochDay`, `note`
                )
                SELECT
                    `id`, `budgetItemId`, `scheduledDateEpochDay`, `actualAmountCents`, `isCompleted`,
                    `completedAtEpochMillis`, `isSkipped`,
                    CASE WHEN `linkedDebtTransactionId` IN (SELECT `id` FROM `debt_transactions`) THEN `linkedDebtTransactionId` ELSE NULL END,
                    CASE WHEN `linkedAccountTransactionId` IN (SELECT `id` FROM `account_transactions`) THEN `linkedAccountTransactionId` ELSE NULL END,
                    `externalTransactionId`, `overrideDateEpochDay`, `minPaycheckDateEpochDay`, `note`
                FROM `occurrence_records`
                WHERE `budgetItemId` IN (SELECT `id` FROM `budget_items`)
                """.trimIndent()
            )
            db.execSQL("DROP TABLE `occurrence_records`")
            db.execSQL("ALTER TABLE `occurrence_records_v10` RENAME TO `occurrence_records`")
            db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_occurrence_records_budgetItemId_scheduledDateEpochDay` ON `occurrence_records` (`budgetItemId`, `scheduledDateEpochDay`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_occurrence_records_scheduledDateEpochDay` ON `occurrence_records` (`scheduledDateEpochDay`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_occurrence_records_externalTransactionId` ON `occurrence_records` (`externalTransactionId`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_occurrence_records_linkedAccountTransactionId` ON `occurrence_records` (`linkedAccountTransactionId`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_occurrence_records_linkedDebtTransactionId` ON `occurrence_records` (`linkedDebtTransactionId`)")

            // 5. Recreate paycheck_debt_payments with SET NULL FKs on source account & debt transactions
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `paycheck_debt_payments_v10` (
                    `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    `debtId` INTEGER NOT NULL,
                    `paycheckKey` TEXT NOT NULL,
                    `amountCents` INTEGER NOT NULL,
                    `dateEpochDay` INTEGER NOT NULL,
                    `sourceAccountTransactionId` INTEGER,
                    `debtTransactionId` INTEGER,
                    `note` TEXT NOT NULL,
                    `createdAtEpochMillis` INTEGER NOT NULL,
                    FOREIGN KEY(`debtId`) REFERENCES `debts`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE,
                    FOREIGN KEY(`sourceAccountTransactionId`) REFERENCES `account_transactions`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL,
                    FOREIGN KEY(`debtTransactionId`) REFERENCES `debt_transactions`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL
                )
                """.trimIndent()
            )
            db.execSQL(
                """
                INSERT INTO `paycheck_debt_payments_v10` (
                    `id`, `debtId`, `paycheckKey`, `amountCents`, `dateEpochDay`,
                    `sourceAccountTransactionId`, `debtTransactionId`, `note`, `createdAtEpochMillis`
                )
                SELECT
                    `id`, `debtId`, `paycheckKey`, `amountCents`, `dateEpochDay`,
                    CASE WHEN `sourceAccountTransactionId` IN (SELECT `id` FROM `account_transactions`) THEN `sourceAccountTransactionId` ELSE NULL END,
                    CASE WHEN `debtTransactionId` IN (SELECT `id` FROM `debt_transactions`) THEN `debtTransactionId` ELSE NULL END,
                    `note`, `createdAtEpochMillis`
                FROM `paycheck_debt_payments`
                WHERE `debtId` IN (SELECT `id` FROM `debts`)
                """.trimIndent()
            )
            db.execSQL("DROP TABLE `paycheck_debt_payments`")
            db.execSQL("ALTER TABLE `paycheck_debt_payments_v10` RENAME TO `paycheck_debt_payments`")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_paycheck_debt_payments_debtId` ON `paycheck_debt_payments` (`debtId`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_paycheck_debt_payments_paycheckKey` ON `paycheck_debt_payments` (`paycheckKey`)")
            db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_paycheck_debt_payments_debtId_paycheckKey` ON `paycheck_debt_payments` (`debtId`, `paycheckKey`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_paycheck_debt_payments_sourceAccountTransactionId` ON `paycheck_debt_payments` (`sourceAccountTransactionId`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_paycheck_debt_payments_debtTransactionId` ON `paycheck_debt_payments` (`debtTransactionId`)")
        }

        val ALL_MIGRATIONS: Array<Migration> = arrayOf(
            MIGRATION_1_2,
            MIGRATION_2_3,
            MIGRATION_3_4,
            MIGRATION_4_5,
            MIGRATION_5_6,
            MIGRATION_6_7,
            MIGRATION_7_8,
            MIGRATION_8_9,
            MIGRATION_9_10
        )

        val DATABASE_CALLBACK: Callback = object : Callback() {
            override fun onOpen(connection: SQLiteConnection) {
                super.onOpen(connection)
                connection.execSQL("PRAGMA busy_timeout = 5000")
                connection.execSQL("PRAGMA synchronous = NORMAL")
            }
        }

        fun getInstance(context: Context): BudgetDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    BudgetDatabase::class.java,
                    "budget_1337.db"
                )
                    .setJournalMode(JournalMode.WRITE_AHEAD_LOGGING)
                    .addMigrations(*ALL_MIGRATIONS)
                    .addCallback(DATABASE_CALLBACK)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
