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
interface AccountGoalDao {

    // --- Bank Accounts ---
    @Query("SELECT * FROM bank_accounts ORDER BY type ASC, isDefaultForBills DESC, name ASC")
    fun observeAllBankAccounts(): Flow<List<BankAccountEntity>>

    @Query("SELECT * FROM bank_accounts ORDER BY id ASC")
    suspend fun getAllBankAccountsOnce(): List<BankAccountEntity>

    @Query("SELECT * FROM bank_accounts WHERE id = :id")
    suspend fun getBankAccountById(id: Long): BankAccountEntity?

    @Query("SELECT * FROM bank_accounts WHERE simpleFinAccountId = :simpleFinId LIMIT 1")
    suspend fun getBankAccountBySimpleFinId(simpleFinId: String): BankAccountEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertBankAccount(account: BankAccountEntity): Long

    @Upsert
    suspend fun insertBankAccounts(accounts: List<BankAccountEntity>)

    @Update
    suspend fun updateBankAccount(account: BankAccountEntity)

    @Query("UPDATE bank_accounts SET isDefaultForBills = 0 WHERE isDefaultForBills = 1 AND id != :keepId")
    suspend fun clearOtherDefaultForBills(keepId: Long)

    @Delete
    suspend fun deleteBankAccount(account: BankAccountEntity)

    @Query("DELETE FROM bank_accounts")
    suspend fun deleteAllBankAccounts()

    // --- Savings Goals ---
    @Query("SELECT * FROM savings_goals ORDER BY isCompleted ASC, targetDateEpochDay ASC, name ASC")
    fun observeAllSavingsGoals(): Flow<List<SavingsGoalEntity>>

    @Query("SELECT * FROM savings_goals ORDER BY id ASC")
    suspend fun getAllSavingsGoalsOnce(): List<SavingsGoalEntity>

    @Query("UPDATE savings_goals SET linkedAccountId = :toAccountId WHERE linkedAccountId = :fromAccountId")
    suspend fun repointSavingsGoalsAccount(fromAccountId: Long, toAccountId: Long)

    @Query("SELECT * FROM savings_goals WHERE id = :id")
    suspend fun getSavingsGoalById(id: Long): SavingsGoalEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertSavingsGoal(goal: SavingsGoalEntity): Long

    @Upsert
    suspend fun insertSavingsGoals(goals: List<SavingsGoalEntity>)

    @Update
    suspend fun updateSavingsGoal(goal: SavingsGoalEntity)

    @Delete
    suspend fun deleteSavingsGoal(goal: SavingsGoalEntity)

    @Query("DELETE FROM savings_goals")
    suspend fun deleteAllSavingsGoals()

    // --- Goal Contributions ---
    @Query("SELECT * FROM goal_contributions ORDER BY dateEpochDay DESC, id DESC")
    fun observeAllGoalContributions(): Flow<List<GoalContributionEntity>>

    @Query("SELECT * FROM goal_contributions WHERE id > :lastId ORDER BY id ASC LIMIT :limit")
    suspend fun getGoalContributionsChunkAfter(lastId: Long, limit: Int): List<GoalContributionEntity>

    @Query("SELECT * FROM goal_contributions WHERE id = :id")
    suspend fun getGoalContributionById(id: Long): GoalContributionEntity?

    @Query("SELECT * FROM goal_contributions WHERE goalId = :goalId AND paycheckKey = :paycheckKey LIMIT 1")
    suspend fun getGoalContributionForPaycheck(goalId: Long, paycheckKey: String): GoalContributionEntity?

    @Query("SELECT * FROM goal_contributions WHERE sourceAccountTransactionId = :txId OR destAccountTransactionId = :txId LIMIT 1")
    suspend fun getGoalContributionByAccountTxId(txId: Long): GoalContributionEntity?

    @Query("UPDATE goal_contributions SET sourceAccountTransactionId = NULL WHERE sourceAccountTransactionId IN (:txIds)")
    suspend fun clearGoalContributionSourceTxIds(txIds: List<Long>)

    @Query("UPDATE goal_contributions SET destAccountTransactionId = NULL WHERE destAccountTransactionId IN (:txIds)")
    suspend fun clearGoalContributionDestTxIds(txIds: List<Long>)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertGoalContribution(contribution: GoalContributionEntity): Long

    @Upsert
    suspend fun insertGoalContributions(contributions: List<GoalContributionEntity>)

    @Query("DELETE FROM goal_contributions WHERE id = :id")
    suspend fun deleteGoalContributionById(id: Long)

    @Query("DELETE FROM goal_contributions")
    suspend fun deleteAllGoalContributions()
}
