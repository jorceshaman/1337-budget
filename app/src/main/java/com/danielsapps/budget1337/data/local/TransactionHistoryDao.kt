package com.danielsapps.budget1337.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

data class IdCountRow(
    val id: Long,
    val count: Int
)

/**
 * Cold/high-volume DAO isolated from hot metadata DAOs so bulk statement adapters,
 * keyset pagination, SimpleFIN batch inserts, and retention pruning stay off startup paths.
 */
@Dao
interface TransactionHistoryDao {

    // --- Account Transactions ---
    @Query("SELECT accountId AS id, COUNT(*) AS count FROM account_transactions GROUP BY accountId")
    fun observeAccountTransactionCounts(): Flow<List<IdCountRow>>

    @Query(
        """
        SELECT * FROM account_transactions t
        WHERE t.accountId = :accountId
          AND (
              :searchQueryLower = ''
              OR INSTR(LOWER(t.note), :searchQueryLower) > 0
              OR INSTR(LOWER(t.rawDescription), :searchQueryLower) > 0
          )
          AND (
              :filterMode = 'ALL'
              OR (:filterMode = 'INCOME' AND t.amountCents > 0)
              OR (:filterMode = 'EXPENSE' AND t.amountCents < 0)
              OR (:filterMode = 'PENDING' AND t.isPending = 1)
              OR (
                  :filterMode = 'MATCHED'
                  AND t.externalTransactionId IS NOT NULL
                  AND EXISTS (
                      SELECT 1 FROM occurrence_records o
                      WHERE o.externalTransactionId = t.externalTransactionId
                  )
              )
              OR (
                  :filterMode = 'UNMATCHED'
                  AND (
                      t.externalTransactionId IS NULL
                      OR NOT EXISTS (
                          SELECT 1 FROM occurrence_records o
                          WHERE o.externalTransactionId = t.externalTransactionId
                      )
                  )
              )
          )
        ORDER BY t.isPending DESC, t.dateEpochDay DESC, t.id DESC
        LIMIT :limit OFFSET :offset
        """
    )
    suspend fun getAccountTransactionsPage(
        accountId: Long,
        searchQueryLower: String,
        filterMode: String,
        limit: Int,
        offset: Int
    ): List<AccountTransactionEntity>

    @Query("SELECT * FROM account_transactions WHERE id > :lastId ORDER BY id ASC LIMIT :limit")
    suspend fun getAccountTransactionsChunkAfter(lastId: Long, limit: Int): List<AccountTransactionEntity>

    @Query("SELECT * FROM account_transactions WHERE accountId = :accountId AND id > :lastId ORDER BY id ASC LIMIT :limit")
    suspend fun getAccountTransactionsForAccountChunkAfter(
        accountId: Long,
        lastId: Long,
        limit: Int
    ): List<AccountTransactionEntity>

    @Query("SELECT * FROM account_transactions WHERE id = :id")
    suspend fun getAccountTransactionById(id: Long): AccountTransactionEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertAccountTransaction(tx: AccountTransactionEntity): Long

    @Upsert
    suspend fun insertAccountTransactions(txs: List<AccountTransactionEntity>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAccountTransactionsIgnore(txs: List<AccountTransactionEntity>): List<Long>

    @Query("DELETE FROM account_transactions WHERE accountId = :accountId AND isPending = 1 AND externalTransactionId IS NOT NULL")
    suspend fun deletePendingSyncedAccountTransactions(accountId: Long)

    @Query(
        """
        DELETE FROM account_transactions
        WHERE externalTransactionId IS NOT NULL
          AND isPending = 0
          AND dateEpochDay < :cutoffEpochDay
          AND NOT EXISTS (
              SELECT 1 FROM occurrence_records o
              WHERE o.externalTransactionId = account_transactions.externalTransactionId
          )
        """
    )
    suspend fun pruneOldUnmatchedAccountTransactions(cutoffEpochDay: Long): Int

    @Query("DELETE FROM account_transactions WHERE id = :id")
    suspend fun deleteAccountTransactionById(id: Long)

    @Query(
        """
        DELETE FROM account_transactions
        WHERE accountId = :fromAccountId
          AND externalTransactionId IS NOT NULL
          AND EXISTS (
              SELECT 1 FROM account_transactions t2
              WHERE t2.accountId = :toAccountId AND t2.externalTransactionId = account_transactions.externalTransactionId
          )
        """
    )
    suspend fun deleteConflictingAccountTransactions(fromAccountId: Long, toAccountId: Long)

    @Query("UPDATE account_transactions SET accountId = :toAccountId WHERE accountId = :fromAccountId")
    suspend fun repointAccountTransactions(fromAccountId: Long, toAccountId: Long)

    @Query("DELETE FROM account_transactions")
    suspend fun deleteAllAccountTransactions()

    // --- Debt Transactions ---
    @Query("SELECT debtId AS id, COUNT(*) AS count FROM debt_transactions GROUP BY debtId")
    fun observeDebtTransactionCounts(): Flow<List<IdCountRow>>

    @Query(
        """
        SELECT * FROM debt_transactions t
        WHERE t.debtId = :debtId
          AND (
              :searchQueryLower = ''
              OR INSTR(LOWER(t.note), :searchQueryLower) > 0
              OR INSTR(LOWER(t.rawDescription), :searchQueryLower) > 0
          )
          AND (
              :filterMode = 'ALL'
              OR (:filterMode = 'INCOME' AND t.amountCents < 0)
              OR (:filterMode = 'EXPENSE' AND t.amountCents > 0)
              OR (:filterMode = 'PENDING' AND t.isPending = 1)
              OR (
                  :filterMode = 'MATCHED'
                  AND t.externalTransactionId IS NOT NULL
                  AND EXISTS (
                      SELECT 1 FROM occurrence_records o
                      WHERE o.externalTransactionId = t.externalTransactionId
                  )
              )
              OR (
                  :filterMode = 'UNMATCHED'
                  AND (
                      t.externalTransactionId IS NULL
                      OR NOT EXISTS (
                          SELECT 1 FROM occurrence_records o
                          WHERE o.externalTransactionId = t.externalTransactionId
                      )
                  )
              )
          )
        ORDER BY t.isPending DESC, t.dateEpochDay DESC, t.id DESC
        LIMIT :limit OFFSET :offset
        """
    )
    suspend fun getDebtTransactionsPage(
        debtId: Long,
        searchQueryLower: String,
        filterMode: String,
        limit: Int,
        offset: Int
    ): List<DebtTransactionEntity>

    @Query("SELECT * FROM debt_transactions WHERE debtId = :debtId ORDER BY dateEpochDay DESC, id DESC LIMIT :limit")
    suspend fun getRecentDebtTransactionsForDebt(debtId: Long, limit: Int): List<DebtTransactionEntity>

    @Query("SELECT * FROM debt_transactions WHERE id > :lastId ORDER BY id ASC LIMIT :limit")
    suspend fun getDebtTransactionsChunkAfter(lastId: Long, limit: Int): List<DebtTransactionEntity>

    @Query("SELECT * FROM debt_transactions WHERE debtId = :debtId AND id > :lastId ORDER BY id ASC LIMIT :limit")
    suspend fun getDebtTransactionsForDebtChunkAfter(
        debtId: Long,
        lastId: Long,
        limit: Int
    ): List<DebtTransactionEntity>

    @Query("SELECT * FROM debt_transactions WHERE id = :id")
    suspend fun getDebtTransactionById(id: Long): DebtTransactionEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertDebtTransaction(tx: DebtTransactionEntity): Long

    @Upsert
    suspend fun insertDebtTransactions(txs: List<DebtTransactionEntity>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertDebtTransactionsIgnore(txs: List<DebtTransactionEntity>): List<Long>

    @Query("DELETE FROM debt_transactions WHERE debtId = :debtId AND isPending = 1 AND externalTransactionId IS NOT NULL")
    suspend fun deletePendingSyncedDebtTransactions(debtId: Long)

    @Query(
        """
        DELETE FROM debt_transactions
        WHERE externalTransactionId IS NOT NULL
          AND isPending = 0
          AND dateEpochDay < :cutoffEpochDay
          AND NOT EXISTS (
              SELECT 1 FROM occurrence_records o
              WHERE o.externalTransactionId = debt_transactions.externalTransactionId
          )
        """
    )
    suspend fun pruneOldUnmatchedDebtTransactions(cutoffEpochDay: Long): Int

    @Query("DELETE FROM debt_transactions WHERE id = :id")
    suspend fun deleteDebtTransactionById(id: Long)

    @Query(
        """
        DELETE FROM debt_transactions
        WHERE debtId = :fromDebtId
          AND externalTransactionId IS NOT NULL
          AND EXISTS (
              SELECT 1 FROM debt_transactions t2
              WHERE t2.debtId = :toDebtId AND t2.externalTransactionId = debt_transactions.externalTransactionId
          )
        """
    )
    suspend fun deleteConflictingDebtTransactions(fromDebtId: Long, toDebtId: Long)

    @Query("UPDATE debt_transactions SET debtId = :toDebtId WHERE debtId = :fromDebtId")
    suspend fun repointDebtTransactions(fromDebtId: Long, toDebtId: Long)

    @Query("DELETE FROM debt_transactions")
    suspend fun deleteAllDebtTransactions()
}
