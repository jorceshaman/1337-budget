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
interface DebtDao {

    // --- Debts ---
    @Query(
        """
        SELECT * FROM debts
        ORDER BY CASE WHEN priorityRank > 0 THEN 0 ELSE 1 END ASC,
                 priorityRank ASC,
                 currentBalanceCents DESC,
                 name ASC
        """
    )
    fun observeAllDebts(): Flow<List<DebtEntity>>

    @Query("SELECT * FROM debts ORDER BY id ASC")
    suspend fun getAllDebtsOnce(): List<DebtEntity>

    @Query("SELECT * FROM debts WHERE id = :id")
    suspend fun getDebtById(id: Long): DebtEntity?

    @Query("SELECT * FROM debts WHERE simpleFinAccountId = :simpleFinId LIMIT 1")
    suspend fun getDebtBySimpleFinId(simpleFinId: String): DebtEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertDebt(debt: DebtEntity): Long

    @Upsert
    suspend fun insertDebts(debts: List<DebtEntity>)

    @Update
    suspend fun updateDebt(debt: DebtEntity)

    @Delete
    suspend fun deleteDebt(debt: DebtEntity)

    @Query("DELETE FROM debts")
    suspend fun deleteAllDebts()

    // --- Special Financing Sub-Debts (0% APR Promos) ---
    @Query("SELECT * FROM debt_promos ORDER BY promoEndDateEpochDay ASC, name ASC")
    fun observeAllDebtPromos(): Flow<List<DebtPromoEntity>>

    @Query("SELECT * FROM debt_promos ORDER BY id ASC")
    suspend fun getAllDebtPromosOnce(): List<DebtPromoEntity>

    @Query("SELECT * FROM debt_promos WHERE debtId = :debtId ORDER BY promoEndDateEpochDay ASC, name ASC")
    suspend fun getDebtPromosForDebt(debtId: Long): List<DebtPromoEntity>

    @Query("SELECT * FROM debt_promos WHERE id = :id")
    suspend fun getDebtPromoById(id: Long): DebtPromoEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertDebtPromo(promo: DebtPromoEntity): Long

    @Upsert
    suspend fun insertDebtPromos(promos: List<DebtPromoEntity>)

    @Update
    suspend fun updateDebtPromo(promo: DebtPromoEntity)

    @Query("UPDATE debt_promos SET debtId = :toDebtId WHERE debtId = :fromDebtId")
    suspend fun repointDebtPromos(fromDebtId: Long, toDebtId: Long)

    @Delete
    suspend fun deleteDebtPromo(promo: DebtPromoEntity)

    @Query("DELETE FROM debt_promos")
    suspend fun deleteAllDebtPromos()

    // --- Paycheck Priority-Debt Extra Payments ---
    @Query("SELECT * FROM paycheck_debt_payments ORDER BY dateEpochDay DESC, id DESC")
    fun observeAllPaycheckDebtPayments(): Flow<List<PaycheckDebtPaymentEntity>>

    @Query("SELECT * FROM paycheck_debt_payments WHERE id > :lastId ORDER BY id ASC LIMIT :limit")
    suspend fun getPaycheckDebtPaymentsChunkAfter(lastId: Long, limit: Int): List<PaycheckDebtPaymentEntity>

    @Query("SELECT * FROM paycheck_debt_payments WHERE debtId = :debtId AND paycheckKey = :paycheckKey LIMIT 1")
    suspend fun getPaycheckDebtPayment(debtId: Long, paycheckKey: String): PaycheckDebtPaymentEntity?

    @Query("SELECT * FROM paycheck_debt_payments WHERE sourceAccountTransactionId = :txId LIMIT 1")
    suspend fun getPaycheckDebtPaymentByAccountTxId(txId: Long): PaycheckDebtPaymentEntity?

    @Query("SELECT * FROM paycheck_debt_payments WHERE debtTransactionId = :txId LIMIT 1")
    suspend fun getPaycheckDebtPaymentByDebtTxId(txId: Long): PaycheckDebtPaymentEntity?

    @Query("UPDATE paycheck_debt_payments SET sourceAccountTransactionId = NULL WHERE sourceAccountTransactionId IN (:txIds)")
    suspend fun clearPaycheckDebtPaymentAccountTxIds(txIds: List<Long>)

    @Query("UPDATE paycheck_debt_payments SET debtTransactionId = NULL WHERE debtTransactionId IN (:txIds)")
    suspend fun clearPaycheckDebtPaymentDebtTxIds(txIds: List<Long>)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertPaycheckDebtPayment(payment: PaycheckDebtPaymentEntity): Long

    @Upsert
    suspend fun insertPaycheckDebtPayments(payments: List<PaycheckDebtPaymentEntity>)

    @Query("DELETE FROM paycheck_debt_payments WHERE id = :id")
    suspend fun deletePaycheckDebtPaymentById(id: Long)

    @Query(
        """
        DELETE FROM paycheck_debt_payments
        WHERE debtId = :fromDebtId
          AND EXISTS (
              SELECT 1 FROM paycheck_debt_payments p2
              WHERE p2.debtId = :toDebtId AND p2.paycheckKey = paycheck_debt_payments.paycheckKey
          )
        """
    )
    suspend fun deleteConflictingPaycheckDebtPayments(fromDebtId: Long, toDebtId: Long)

    @Query("UPDATE paycheck_debt_payments SET debtId = :toDebtId WHERE debtId = :fromDebtId")
    suspend fun repointPaycheckDebtPayments(fromDebtId: Long, toDebtId: Long)

    @Query("DELETE FROM paycheck_debt_payments")
    suspend fun deleteAllPaycheckDebtPayments()
}
