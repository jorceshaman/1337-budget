package com.danielsapps.budget1337.data.local

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.danielsapps.budget1337.data.model.AccountTransactionType
import com.danielsapps.budget1337.data.model.BankAccountType
import com.danielsapps.budget1337.data.model.DebtAccountType
import com.danielsapps.budget1337.data.model.DebtTransactionType
import com.danielsapps.budget1337.data.model.ItemKind
import com.danielsapps.budget1337.data.model.MonthlyScheduleMode
import com.danielsapps.budget1337.data.model.OneTimePaybackFrequency
import com.danielsapps.budget1337.data.model.RecurrenceFrequency
import kotlinx.serialization.Serializable

@Serializable
@Entity(
    tableName = "bank_accounts",
    indices = [Index(value = ["simpleFinAccountId"], unique = true)]
)
data class BankAccountEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val name: String,
    val type: BankAccountType = BankAccountType.CHECKING,
    val balanceCents: Long = 0L,
    val isDefaultForBills: Boolean = false,
    val notes: String = "",
    val simpleFinAccountId: String? = null,
    val lastSimpleFinSyncEpochMillis: Long? = null,
    val availableBalanceCents: Long? = null,
    /** JSON-encoded list of SimpleFIN investment holdings (empty for non-investment accounts). */
    val holdingsJson: String = "",
    val createdAtEpochMillis: Long = System.currentTimeMillis()
) {
    val isSimpleFinSynced: Boolean get() = !simpleFinAccountId.isNullOrBlank()
}

@Serializable
@Entity(
    tableName = "account_transactions",
    foreignKeys = [
        ForeignKey(
            entity = BankAccountEntity::class,
            parentColumns = ["id"],
            childColumns = ["accountId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index("dateEpochDay"),
        Index("externalTransactionId"),
        Index(value = ["accountId", "isPending", "dateEpochDay", "id"]),
        Index(value = ["accountId", "externalTransactionId"], unique = true)
    ]
)
data class AccountTransactionEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val accountId: Long,
    val type: AccountTransactionType,
    /** Signed impact on account balance: positive for deposits, negative for payments/withdrawals. */
    val amountCents: Long,
    val balanceAfterCents: Long,
    val dateEpochDay: Long,
    val note: String = "",
    val externalTransactionId: String? = null,
    val isPending: Boolean = false,
    val rawDescription: String = "",
    val createdAtEpochMillis: Long = System.currentTimeMillis()
)

@Serializable
@Entity(
    tableName = "savings_goals",
    foreignKeys = [
        ForeignKey(
            entity = BankAccountEntity::class,
            parentColumns = ["id"],
            childColumns = ["linkedAccountId"],
            onDelete = ForeignKey.SET_NULL
        )
    ],
    indices = [Index("linkedAccountId")]
)
data class SavingsGoalEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val name: String,
    val targetAmountCents: Long,
    val savedAmountCents: Long = 0L,
    val targetDateEpochDay: Long,
    val linkedAccountId: Long? = null,
    val includeInPaycheckPlan: Boolean = true,
    val isCompleted: Boolean = false,
    val notes: String = "",
    val createdAtEpochMillis: Long = System.currentTimeMillis()
) {
    val remainingCents: Long
        get() = (targetAmountCents - savedAmountCents).coerceAtLeast(0L)
}

@Serializable
@Entity(
    tableName = "goal_contributions",
    foreignKeys = [
        ForeignKey(
            entity = SavingsGoalEntity::class,
            parentColumns = ["id"],
            childColumns = ["goalId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = AccountTransactionEntity::class,
            parentColumns = ["id"],
            childColumns = ["sourceAccountTransactionId"],
            onDelete = ForeignKey.SET_NULL
        ),
        ForeignKey(
            entity = AccountTransactionEntity::class,
            parentColumns = ["id"],
            childColumns = ["destAccountTransactionId"],
            onDelete = ForeignKey.SET_NULL
        )
    ],
    indices = [
        Index("goalId"),
        Index("dateEpochDay"),
        Index("paycheckKey"),
        Index(value = ["goalId", "paycheckKey"], unique = true),
        Index("sourceAccountTransactionId"),
        Index("destAccountTransactionId")
    ]
)
data class GoalContributionEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val goalId: Long,
    /** Signed contribution amount: positive for savings deposit, negative for withdrawal. */
    val amountCents: Long,
    val dateEpochDay: Long,
    /** Optional paycheck key ("<itemId>_<epochDay>") when checked off from a Paycheck Plan bucket. */
    val paycheckKey: String? = null,
    val sourceAccountTransactionId: Long? = null,
    val destAccountTransactionId: Long? = null,
    val note: String = "",
    val createdAtEpochMillis: Long = System.currentTimeMillis()
)

@Serializable
@Entity(
    tableName = "debts",
    indices = [Index(value = ["simpleFinAccountId"], unique = true)]
)
data class DebtEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val name: String,
    val debtType: DebtAccountType = DebtAccountType.CREDIT_CARD,
    val originalBalanceCents: Long,
    val currentBalanceCents: Long,
    /** APR stored in basis points (100 bps = 1.00%, e.g. 2499 = 24.99% APR). */
    val aprBasisPoints: Int = 0,
    val minimumPaymentCents: Long = 0L,
    val dueDayOfMonth: Int = 1,
    val autoIncrementMonthlyInterest: Boolean = false,
    /** Day of month (1..28) when automatic monthly interest is added to the balance. */
    val interestDayOfMonth: Int = 1,
    /** Last year-month ("YYYY-MM") for which automatic monthly interest was applied. */
    val lastInterestAppliedYearMonth: String? = null,
    val notes: String = "",
    val simpleFinAccountId: String? = null,
    val lastSimpleFinSyncEpochMillis: Long? = null,
    /** Optional available credit reported by SimpleFIN for credit cards / lines of credit. */
    val availableCreditCents: Long? = null,
    /** Preserved SimpleFIN holdings JSON if converted from an investment/retirement account. */
    val holdingsJson: String = "",
    /** Ranked elimination priority: 0 = not prioritized, 1 = Priority #1, 2 = Priority #2, etc. */
    val priorityRank: Int = 0,
    val createdAtEpochMillis: Long = System.currentTimeMillis()
) {
    val isPriority: Boolean get() = priorityRank > 0
    val isSimpleFinSynced: Boolean get() = !simpleFinAccountId.isNullOrBlank()
}

@Serializable
@Entity(
    tableName = "debt_promos",
    foreignKeys = [
        ForeignKey(
            entity = DebtEntity::class,
            parentColumns = ["id"],
            childColumns = ["debtId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("debtId")]
)
data class DebtPromoEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val debtId: Long,
    val name: String,
    val originalBalanceCents: Long,
    val currentBalanceCents: Long,
    /** Promotional APR in basis points (0 = 0.00% special financing). */
    val promoAprBasisPoints: Int = 0,
    /** Length of promotional financing window in months (e.g. 6, 12, 18, 24). */
    val financingMonths: Int = 12,
    val startDateEpochDay: Long,
    /** Payoff deadline date on or before which the promo balance must be $0 for 0% APR to apply. */
    val promoEndDateEpochDay: Long,
    val notes: String = "",
    val createdAtEpochMillis: Long = System.currentTimeMillis()
)

@Serializable
@Entity(
    tableName = "budget_items",
    foreignKeys = [
        ForeignKey(
            entity = DebtEntity::class,
            parentColumns = ["id"],
            childColumns = ["linkedDebtId"],
            onDelete = ForeignKey.SET_NULL
        ),
        ForeignKey(
            entity = BankAccountEntity::class,
            parentColumns = ["id"],
            childColumns = ["linkedAccountId"],
            onDelete = ForeignKey.SET_NULL
        ),
        ForeignKey(
            entity = DebtPromoEntity::class,
            parentColumns = ["id"],
            childColumns = ["linkedPromoId"],
            onDelete = ForeignKey.SET_NULL
        )
    ],
    indices = [Index("linkedDebtId"), Index("linkedAccountId"), Index("linkedPromoId")]
)
data class BudgetItemEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val title: String,
    val amountCents: Long,
    val kind: ItemKind = ItemKind.BILL,
    val category: String = "",
    val notes: String = "",
    val isActive: Boolean = true,
    val frequency: RecurrenceFrequency = RecurrenceFrequency.MONTHLY,
    /** Interval multiplier (e.g. 1 = every week/month/year, 2 = bi-weekly). */
    val interval: Int = 1,
    val scheduleMode: MonthlyScheduleMode = MonthlyScheduleMode.DAY_OF_MONTH,
    /** Numbered day of month (1..31), clamped to month length when shorter. */
    val dayOfMonth: Int = 1,
    /** ISO DayOfWeek value (1 = Monday .. 7 = Sunday). */
    val dayOfWeek: Int = 5,
    /** Comma-separated WeekdayOrdinal values (1,2,3,4,-1 for Last), e.g. "2" or "2,3". */
    val weekOrdinalsCsv: String = "1",
    /** Month of year (1..12) used when frequency == YEARLY. */
    val monthOfYear: Int = 1,
    val startDateEpochDay: Long,
    val endDateEpochDay: Long? = null,
    val linkedDebtId: Long? = null,
    /** Optional specific 0% special-financing sub-debt targeted by this payment item. */
    val linkedPromoId: Long? = null,
    /** When true and linked to a debt, due occurrences auto-mark paid and reduce debt balance. */
    val autoApplyToDebtOnDue: Boolean = false,
    /** Paycheck split preference: 0 = Auto Smart Split, 1 = Don't Split, 2..4 = Split across N checks. */
    val paycheckSplitCount: Int = 0,
    /** Optional linked Checking/Savings account whose balance auto-updates when marked Paid/Received. */
    val linkedAccountId: Long? = null,
    /** Optional installment payback schedule for ONE_TIME expenses (Weekly / Bi-Weekly / Monthly). */
    val paybackSplitFrequency: OneTimePaybackFrequency = OneTimePaybackFrequency.NONE,
    /** Total number of payback installments (>= 2 when paybackSplitFrequency != NONE). */
    val paybackSplitCount: Int = 1,
    /** Optional start date epoch day for paying back a split ONE_TIME expense. */
    val paybackStartDateEpochDay: Long? = null,
    val createdAtEpochMillis: Long = System.currentTimeMillis()
)

@Serializable
@Entity(
    tableName = "occurrence_records",
    foreignKeys = [
        ForeignKey(
            entity = BudgetItemEntity::class,
            parentColumns = ["id"],
            childColumns = ["budgetItemId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = DebtTransactionEntity::class,
            parentColumns = ["id"],
            childColumns = ["linkedDebtTransactionId"],
            onDelete = ForeignKey.SET_NULL
        ),
        ForeignKey(
            entity = AccountTransactionEntity::class,
            parentColumns = ["id"],
            childColumns = ["linkedAccountTransactionId"],
            onDelete = ForeignKey.SET_NULL
        )
    ],
    indices = [
        Index(value = ["budgetItemId", "scheduledDateEpochDay"], unique = true),
        Index(value = ["scheduledDateEpochDay"]),
        Index(value = ["externalTransactionId"]),
        Index(value = ["linkedAccountTransactionId"]),
        Index(value = ["linkedDebtTransactionId"])
    ]
)
data class OccurrenceRecordEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val budgetItemId: Long,
    val scheduledDateEpochDay: Long,
    val actualAmountCents: Long,
    val isCompleted: Boolean = false,
    val completedAtEpochMillis: Long? = null,
    val isSkipped: Boolean = false,
    val linkedDebtTransactionId: Long? = null,
    val linkedAccountTransactionId: Long? = null,
    val externalTransactionId: String? = null,
    /** Optional one-time date shift for this single occurrence without changing the recurring rule. */
    val overrideDateEpochDay: Long? = null,
    /** Optional earliest paycheck date allowed to fund this occurrence (used when delaying to a later check). */
    val minPaycheckDateEpochDay: Long? = null,
    /** Optional per-occurrence note. */
    val note: String = ""
)

@Serializable
@Entity(
    tableName = "debt_transactions",
    foreignKeys = [
        ForeignKey(
            entity = DebtEntity::class,
            parentColumns = ["id"],
            childColumns = ["debtId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = DebtPromoEntity::class,
            parentColumns = ["id"],
            childColumns = ["linkedPromoId"],
            onDelete = ForeignKey.SET_NULL
        )
    ],
    indices = [
        Index("dateEpochDay"),
        Index("linkedPromoId"),
        Index("externalTransactionId"),
        Index(value = ["debtId", "isPending", "dateEpochDay", "id"]),
        Index(value = ["debtId", "externalTransactionId"], unique = true)
    ]
)
data class DebtTransactionEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val debtId: Long,
    val type: DebtTransactionType,
    /** Signed impact on debt balance: negative for payments, positive for interest/charges. */
    val amountCents: Long,
    val balanceAfterCents: Long,
    val dateEpochDay: Long,
    val note: String = "",
    val linkedPromoId: Long? = null,
    val externalTransactionId: String? = null,
    val isPending: Boolean = false,
    val rawDescription: String = "",
    val createdAtEpochMillis: Long = System.currentTimeMillis()
)

@Serializable
@Entity(
    tableName = "paycheck_debt_payments",
    foreignKeys = [
        ForeignKey(
            entity = DebtEntity::class,
            parentColumns = ["id"],
            childColumns = ["debtId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = AccountTransactionEntity::class,
            parentColumns = ["id"],
            childColumns = ["sourceAccountTransactionId"],
            onDelete = ForeignKey.SET_NULL
        ),
        ForeignKey(
            entity = DebtTransactionEntity::class,
            parentColumns = ["id"],
            childColumns = ["debtTransactionId"],
            onDelete = ForeignKey.SET_NULL
        )
    ],
    indices = [
        Index("debtId"),
        Index("paycheckKey"),
        Index(value = ["debtId", "paycheckKey"], unique = true),
        Index("sourceAccountTransactionId"),
        Index("debtTransactionId")
    ]
)
data class PaycheckDebtPaymentEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val debtId: Long,
    /** Paycheck key ("<itemId>_<epochDay>") when checked off from a Paycheck or Calendar view. */
    val paycheckKey: String,
    /** Positive extra payment amount applied toward the priority debt. */
    val amountCents: Long,
    val dateEpochDay: Long,
    val sourceAccountTransactionId: Long? = null,
    val debtTransactionId: Long? = null,
    val note: String = "",
    val createdAtEpochMillis: Long = System.currentTimeMillis()
)
