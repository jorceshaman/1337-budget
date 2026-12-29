package com.danielsapps.budget1337.data.model

import kotlinx.serialization.Serializable
import java.time.LocalDate

@Serializable
enum class ItemKind(val displayName: String, val isIncome: Boolean) {
    BILL("Bill", false),
    DEBT_PAYMENT("Debt Payment", false),
    PAYROLL("Paycheck", true),
    INCOME("Other Income", true);

    val isExpense: Boolean get() = !isIncome
}

@Serializable
enum class RecurrenceFrequency(val displayName: String) {
    ONE_TIME("One-Time"),
    WEEKLY("Weekly"),
    MONTHLY("Monthly"),
    YEARLY("Yearly")
}

@Serializable
enum class OneTimePaybackFrequency(val displayName: String) {
    NONE("Pay Once"),
    WEEKLY("Weekly"),
    BI_WEEKLY("Bi-Weekly"),
    MONTHLY("Monthly")
}

@Serializable
enum class MonthlyScheduleMode(val displayName: String) {
    DAY_OF_MONTH("Day of Month"),
    NTH_WEEKDAY("Weekday Pattern")
}

enum class WeekdayOrdinal(val value: Int, val shortLabel: String) {
    FIRST(1, "1st"),
    SECOND(2, "2nd"),
    THIRD(3, "3rd"),
    FOURTH(4, "4th"),
    LAST(-1, "Last");

    companion object {
        fun fromValue(value: Int): WeekdayOrdinal? = entries.find { it.value == value }

        fun fromDate(date: LocalDate): WeekdayOrdinal = when ((date.dayOfMonth - 1) / 7 + 1) {
            1 -> FIRST
            2 -> SECOND
            3 -> THIRD
            4 -> FOURTH
            else -> LAST
        }

        fun parseOrdinals(csv: String): List<WeekdayOrdinal> =
            csv.split(",")
                .mapNotNull { it.trim().toIntOrNull()?.let(::fromValue) }
                .distinct()
                .ifEmpty { listOf(FIRST) }

        fun toCsv(ordinals: Collection<WeekdayOrdinal>): String =
            ordinals.distinct()
                .sortedBy { if (it == LAST) 99 else it.value }
                .joinToString(",") { it.value.toString() }
                .ifEmpty { "1" }
    }
}

@Serializable
enum class DebtTransactionType(val displayName: String) {
    PAYMENT("Payment"),
    INTEREST_ACCRUAL("Monthly Interest"),
    MANUAL_ADJUSTMENT("Balance Update")
}

@Serializable
enum class BankAccountType(
    val displayName: String,
    val isSpendableCash: Boolean,
    val isSavingsLike: Boolean,
    val isInvestmentOrBenefit: Boolean,
    val canBeBillDefault: Boolean
) {
    CHECKING(
        displayName = "Checking",
        isSpendableCash = true,
        isSavingsLike = false,
        isInvestmentOrBenefit = false,
        canBeBillDefault = true
    ),
    CASH(
        displayName = "Cash / Wallet",
        isSpendableCash = true,
        isSavingsLike = false,
        isInvestmentOrBenefit = false,
        canBeBillDefault = true
    ),
    SAVINGS(
        displayName = "Savings",
        isSpendableCash = false,
        isSavingsLike = true,
        isInvestmentOrBenefit = false,
        canBeBillDefault = false
    ),
    MONEY_MARKET(
        displayName = "Money Market",
        isSpendableCash = false,
        isSavingsLike = true,
        isInvestmentOrBenefit = false,
        canBeBillDefault = true
    ),
    CD(
        displayName = "CD",
        isSpendableCash = false,
        isSavingsLike = true,
        isInvestmentOrBenefit = false,
        canBeBillDefault = false
    ),
    HSA(
        displayName = "HSA / FSA",
        isSpendableCash = false,
        isSavingsLike = false,
        isInvestmentOrBenefit = true,
        canBeBillDefault = false
    ),
    INVESTMENT(
        displayName = "Investment",
        isSpendableCash = false,
        isSavingsLike = false,
        isInvestmentOrBenefit = true,
        canBeBillDefault = false
    ),
    RETIREMENT(
        displayName = "Retirement",
        isSpendableCash = false,
        isSavingsLike = false,
        isInvestmentOrBenefit = true,
        canBeBillDefault = false
    );

    val isCashOrSavingsGroup: Boolean
        get() = isSpendableCash || isSavingsLike
}

/**
 * Industry-standard interest accrual method for each US debt account category.
 */
enum class InterestAccrualMethod(val shortLabel: String) {
    /** Credit cards: Daily Periodic Rate (APR / 365) compounded daily over the billing cycle. */
    DAILY_COMPOUNDING("daily compounding"),

    /** Auto/personal/student loans & HELOCs/LOCs: daily simple accrual on principal ((APR / 365) * days). */
    DAILY_SIMPLE("daily simple"),

    /** US fixed-rate mortgages (30/360 convention): fixed monthly periodic rate (APR / 12). */
    MONTHLY_PERIODIC("monthly APR/12")
}

@Serializable
enum class DebtAccountType(
    val displayName: String,
    val interestAccrualMethod: InterestAccrualMethod
) {
    CREDIT_CARD("Credit Card", InterestAccrualMethod.DAILY_COMPOUNDING),
    LINE_OF_CREDIT("Line of Credit", InterestAccrualMethod.DAILY_SIMPLE),
    LOAN("Loan", InterestAccrualMethod.DAILY_SIMPLE),
    MORTGAGE("Mortgage", InterestAccrualMethod.MONTHLY_PERIODIC)
}

@Serializable
enum class AccountTransactionType(val displayName: String) {
    INCOME_DEPOSIT("Deposit"),
    BILL_PAYMENT("Bill Payment"),
    GOAL_TRANSFER("Goal Transfer"),
    ACCOUNT_TRANSFER("Account Transfer"),
    MANUAL_ADJUSTMENT("Balance Update")
}

enum class PaycheckSplitOption(val splitCount: Int, val label: String) {
    AUTO(0, "Auto Split"),
    NO_SPLIT(1, "Pay in Full"),
    TWO_CHECKS(2, "2 Paychecks"),
    THREE_CHECKS(3, "3 Paychecks"),
    FOUR_CHECKS(4, "4 Paychecks");

    companion object {
        fun fromSplitCount(count: Int): PaycheckSplitOption =
            entries.find { it.splitCount == count } ?: AUTO
    }
}

@Serializable
enum class SurplusAllocationOrder(val label: String) {
    GOALS_FIRST("Savings Goals First"),
    PRIORITY_DEBTS_FIRST("Priority Debts First")
}
