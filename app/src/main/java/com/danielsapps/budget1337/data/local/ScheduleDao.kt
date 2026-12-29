package com.danielsapps.budget1337.data.local

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface ScheduleDao {

    // --- Budget Items ---
    @Query("SELECT * FROM budget_items ORDER BY isActive DESC, title ASC")
    fun observeAllBudgetItems(): Flow<List<BudgetItemEntity>>

    @Query("SELECT * FROM budget_items ORDER BY id ASC")
    suspend fun getAllBudgetItemsOnce(): List<BudgetItemEntity>

    @Query("SELECT * FROM budget_items WHERE id = :id")
    suspend fun getBudgetItemById(id: Long): BudgetItemEntity?

    @Query("SELECT * FROM budget_items WHERE linkedAccountId = :accountId ORDER BY id ASC")
    suspend fun getBudgetItemsForAccount(accountId: Long): List<BudgetItemEntity>

    @Query("SELECT * FROM budget_items WHERE linkedDebtId = :debtId ORDER BY id ASC")
    suspend fun getBudgetItemsForDebt(debtId: Long): List<BudgetItemEntity>

    @Query("SELECT * FROM budget_items WHERE linkedPromoId = :promoId ORDER BY id ASC")
    suspend fun getBudgetItemsForPromo(promoId: Long): List<BudgetItemEntity>

    @Query("UPDATE budget_items SET linkedAccountId = :toAccountId WHERE linkedAccountId = :fromAccountId")
    suspend fun repointBudgetItemsAccount(fromAccountId: Long, toAccountId: Long)

    @Query("UPDATE budget_items SET linkedDebtId = :toDebtId WHERE linkedDebtId = :fromDebtId")
    suspend fun repointBudgetItemsDebt(fromDebtId: Long, toDebtId: Long)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertBudgetItem(item: BudgetItemEntity): Long

    @Upsert
    suspend fun insertBudgetItems(items: List<BudgetItemEntity>)

    @Update
    suspend fun updateBudgetItem(item: BudgetItemEntity)

    @Delete
    suspend fun deleteBudgetItem(item: BudgetItemEntity)

    @Query("DELETE FROM budget_items")
    suspend fun deleteAllBudgetItems()

    // --- Occurrence Records ---
    @Query(
        """
        SELECT * FROM occurrence_records
        WHERE scheduledDateEpochDay >= :minHorizonEpochDay
           OR isCompleted = 0
           OR overrideDateEpochDay IS NOT NULL
           OR budgetItemId IN (SELECT id FROM budget_items WHERE frequency = 'ONE_TIME')
        ORDER BY scheduledDateEpochDay ASC
        """
    )
    fun observeRecentOccurrences(minHorizonEpochDay: Long): Flow<List<OccurrenceRecordEntity>>

    @Query(
        """
        SELECT * FROM occurrence_records
        WHERE scheduledDateEpochDay >= :minEpochDay
           OR overrideDateEpochDay >= :minEpochDay
           OR isCompleted = 0
        ORDER BY id ASC
        """
    )
    suspend fun getOccurrencesInWindow(minEpochDay: Long): List<OccurrenceRecordEntity>

    @Query("SELECT externalTransactionId FROM occurrence_records WHERE externalTransactionId IN (:externalIds)")
    suspend fun getExistingOccurrenceExternalIds(externalIds: List<String>): List<String>

    @Query("SELECT * FROM occurrence_records WHERE id > :lastId ORDER BY id ASC LIMIT :limit")
    suspend fun getOccurrencesChunkAfter(lastId: Long, limit: Int): List<OccurrenceRecordEntity>

    @Query("SELECT * FROM occurrence_records WHERE budgetItemId = :budgetItemId AND scheduledDateEpochDay = :dateEpochDay LIMIT 1")
    suspend fun getOccurrence(budgetItemId: Long, dateEpochDay: Long): OccurrenceRecordEntity?

    @Query("SELECT * FROM occurrence_records WHERE externalTransactionId = :externalId LIMIT 1")
    suspend fun getOccurrenceByExternalId(externalId: String): OccurrenceRecordEntity?

    @Query("SELECT * FROM occurrence_records WHERE linkedAccountTransactionId = :txId LIMIT 1")
    suspend fun getOccurrenceByLinkedAccountTxId(txId: Long): OccurrenceRecordEntity?

    @Query("SELECT * FROM occurrence_records WHERE linkedDebtTransactionId = :txId LIMIT 1")
    suspend fun getOccurrenceByLinkedDebtTxId(txId: Long): OccurrenceRecordEntity?

    @Query("SELECT * FROM occurrence_records WHERE linkedAccountTransactionId IN (:txIds)")
    suspend fun getOccurrencesByLinkedAccountTxIds(txIds: List<Long>): List<OccurrenceRecordEntity>

    @Query("SELECT * FROM occurrence_records WHERE linkedDebtTransactionId IN (:txIds)")
    suspend fun getOccurrencesByLinkedDebtTxIds(txIds: List<Long>): List<OccurrenceRecordEntity>

    @Query("SELECT * FROM occurrence_records WHERE budgetItemId IN (:budgetItemIds)")
    suspend fun getOccurrencesForBudgetItems(budgetItemIds: List<Long>): List<OccurrenceRecordEntity>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertOccurrence(record: OccurrenceRecordEntity): Long

    @Upsert
    suspend fun insertOccurrences(records: List<OccurrenceRecordEntity>)

    @Update
    suspend fun updateOccurrence(record: OccurrenceRecordEntity)

    @Update
    suspend fun updateOccurrences(records: List<OccurrenceRecordEntity>)

    @Query("DELETE FROM occurrence_records")
    suspend fun deleteAllOccurrences()
}
