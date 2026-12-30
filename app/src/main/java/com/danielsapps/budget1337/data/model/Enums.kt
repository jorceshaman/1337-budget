package com.danielsapps.budget1337.data.model

import android.content.Context
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.danielsapps.budget1337.R
import kotlinx.serialization.Serializable
import java.time.LocalDate

@Serializable
enum class ItemKind(
    val displayName: String,
    val isIncome: Boolean,
    @param:StringRes val labelRes: Int
) {
    BILL("Bill", false, R.string.item_kind_bill),
    DEBT_PAYMENT("Debt Payment", false, R.string.item_kind_debt_payment),
    PAYROLL("Paycheck", true, R.string.item_kind_payroll),
    INCOME("Other Income", true, R.string.item_kind_income);

    val isExpense: Boolean get() = !isIncome

    fun localizedName(context: Context): String = context.getString(labelRes)

    @Composable
    fun localizedName(): String = stringResource(labelRes)
}

@Serializable
enum class RecurrenceFrequency(
    val displayName: String,
    @param:StringRes val labelRes: Int
) {
    ONE_TIME("One-Time", R.string.freq_one_time),
    WEEKLY("Weekly", R.string.freq_weekly),
    MONTHLY("Monthly", R.string.freq_monthly),
    YEARLY("Yearly", R.string.freq_yearly);

    fun localizedName(context: Context): String = context.getString(labelRes)

    @Composable
    fun localizedName(): String = stringResource(labelRes)
}

@Serializable
enum class OneTimePaybackFrequency(
    val displayName: String,
    @param:StringRes val labelRes: Int
) {
    NONE("Pay Once", R.string.payback_none),
    WEEKLY("Weekly", R.string.payback_weekly),
    BI_WEEKLY("Bi-Weekly", R.string.payback_bi_weekly),
    MONTHLY("Monthly", R.string.payback_monthly);

    fun localizedName(context: Context): String = context.getString(labelRes)

    @Composable
    fun localizedName(): String = stringResource(labelRes)
}

@Serializable
enum class MonthlyScheduleMode(
    val displayName: String,
    @param:StringRes val labelRes: Int
) {
    DAY_OF_MONTH("Day of Month", R.string.schedule_mode_day_of_month),
    NTH_WEEKDAY("Weekday Pattern", R.string.schedule_mode_nth_weekday);

    fun localizedName(context: Context): String = context.getString(labelRes)

    @Composable
    fun localizedName(): String = stringResource(labelRes)
}

enum class WeekdayOrdinal(
    val value: Int,
    val shortLabel: String,
    @param:StringRes val labelRes: Int
) {
    FIRST(1, "1st", R.string.ordinal_first),
    SECOND(2, "2nd", R.string.ordinal_second),
    THIRD(3, "3rd", R.string.ordinal_third),
    FOURTH(4, "4th", R.string.ordinal_fourth),
    LAST(-1, "Last", R.string.ordinal_last);

    fun localizedName(context: Context): String = context.getString(labelRes)

    @Composable
    fun localizedName(): String = stringResource(labelRes)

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
enum class DebtTransactionType(
    val displayName: String,
    @param:StringRes val labelRes: Int
) {
    PAYMENT("Payment", R.string.debt_tx_payment),
    INTEREST_ACCRUAL("Monthly Interest", R.string.debt_tx_interest_accrual),
    MANUAL_ADJUSTMENT("Balance Update", R.string.debt_tx_manual_adjustment);

    fun localizedName(context: Context): String = context.getString(labelRes)

    @Composable
    fun localizedName(): String = stringResource(labelRes)
}

@Serializable
enum class BankAccountType(
    val displayName: String,
    val isSpendableCash: Boolean,
    val isSavingsLike: Boolean,
    val isInvestmentOrBenefit: Boolean,
    val canBeBillDefault: Boolean,
    @param:StringRes val labelRes: Int
) {
    CHECKING(
        displayName = "Checking",
        isSpendableCash = true,
        isSavingsLike = false,
        isInvestmentOrBenefit = false,
        canBeBillDefault = true,
        labelRes = R.string.bank_type_checking
    ),
    CASH(
        displayName = "Cash / Wallet",
        isSpendableCash = true,
        isSavingsLike = false,
        isInvestmentOrBenefit = false,
        canBeBillDefault = true,
        labelRes = R.string.bank_type_cash
    ),
    SAVINGS(
        displayName = "Savings",
        isSpendableCash = false,
        isSavingsLike = true,
        isInvestmentOrBenefit = false,
        canBeBillDefault = false,
        labelRes = R.string.bank_type_savings
    ),
    MONEY_MARKET(
        displayName = "Money Market",
        isSpendableCash = false,
        isSavingsLike = true,
        isInvestmentOrBenefit = false,
        canBeBillDefault = true,
        labelRes = R.string.bank_type_money_market
    ),
    CD(
        displayName = "CD",
        isSpendableCash = false,
        isSavingsLike = true,
        isInvestmentOrBenefit = false,
        canBeBillDefault = false,
        labelRes = R.string.bank_type_cd
    ),
    HSA(
        displayName = "HSA / FSA",
        isSpendableCash = false,
        isSavingsLike = false,
        isInvestmentOrBenefit = true,
        canBeBillDefault = false,
        labelRes = R.string.bank_type_hsa
    ),
    INVESTMENT(
        displayName = "Investment",
        isSpendableCash = false,
        isSavingsLike = false,
        isInvestmentOrBenefit = true,
        canBeBillDefault = false,
        labelRes = R.string.bank_type_investment
    ),
    RETIREMENT(
        displayName = "Retirement",
        isSpendableCash = false,
        isSavingsLike = false,
        isInvestmentOrBenefit = true,
        canBeBillDefault = false,
        labelRes = R.string.bank_type_retirement
    );

    val isCashOrSavingsGroup: Boolean
        get() = isSpendableCash || isSavingsLike

    fun localizedName(context: Context): String = context.getString(labelRes)

    @Composable
    fun localizedName(): String = stringResource(labelRes)
}

/**
 * Industry-standard interest accrual method for each US debt account category.
 */
enum class InterestAccrualMethod(
    val shortLabel: String,
    @param:StringRes val labelRes: Int
) {
    /** Credit cards: Daily Periodic Rate (APR / 365) compounded daily over the billing cycle. */
    DAILY_COMPOUNDING("daily compounding", R.string.accrual_daily_compounding),

    /** Auto/personal/student loans & HELOCs/LOCs: daily simple accrual on principal ((APR / 365) * days). */
    DAILY_SIMPLE("daily simple", R.string.accrual_daily_simple),

    /** US fixed-rate mortgages (30/360 convention): fixed monthly periodic rate (APR / 12). */
    MONTHLY_PERIODIC("monthly APR/12", R.string.accrual_monthly_periodic);

    fun localizedName(context: Context): String = context.getString(labelRes)

    @Composable
    fun localizedName(): String = stringResource(labelRes)
}

@Serializable
enum class DebtAccountType(
    val displayName: String,
    val interestAccrualMethod: InterestAccrualMethod,
    @param:StringRes val labelRes: Int
) {
    CREDIT_CARD("Credit Card", InterestAccrualMethod.DAILY_COMPOUNDING, R.string.debt_type_credit_card),
    LINE_OF_CREDIT("Line of Credit", InterestAccrualMethod.DAILY_SIMPLE, R.string.debt_type_line_of_credit),
    LOAN("Loan", InterestAccrualMethod.DAILY_SIMPLE, R.string.debt_type_loan),
    MORTGAGE("Mortgage", InterestAccrualMethod.MONTHLY_PERIODIC, R.string.debt_type_mortgage);

    fun localizedName(context: Context): String = context.getString(labelRes)

    @Composable
    fun localizedName(): String = stringResource(labelRes)
}

@Serializable
enum class AccountTransactionType(
    val displayName: String,
    @param:StringRes val labelRes: Int
) {
    INCOME_DEPOSIT("Deposit", R.string.account_tx_income_deposit),
    BILL_PAYMENT("Bill Payment", R.string.account_tx_bill_payment),
    GOAL_TRANSFER("Goal Transfer", R.string.account_tx_goal_transfer),
    ACCOUNT_TRANSFER("Account Transfer", R.string.account_tx_account_transfer),
    MANUAL_ADJUSTMENT("Balance Update", R.string.account_tx_manual_adjustment);

    fun localizedName(context: Context): String = context.getString(labelRes)

    @Composable
    fun localizedName(): String = stringResource(labelRes)
}

enum class PaycheckSplitOption(
    val splitCount: Int,
    val label: String,
    @param:StringRes val labelRes: Int
) {
    AUTO(0, "Auto Split", R.string.split_auto),
    NO_SPLIT(1, "Pay in Full", R.string.split_no_split),
    TWO_CHECKS(2, "2 Paychecks", R.string.split_two_checks),
    THREE_CHECKS(3, "3 Paychecks", R.string.split_three_checks),
    FOUR_CHECKS(4, "4 Paychecks", R.string.split_four_checks);

    fun localizedName(context: Context): String = context.getString(labelRes)

    @Composable
    fun localizedName(): String = stringResource(labelRes)

    companion object {
        fun fromSplitCount(count: Int): PaycheckSplitOption =
            entries.find { it.splitCount == count } ?: AUTO
    }
}

@Serializable
enum class SurplusAllocationOrder(
    val label: String,
    @param:StringRes val labelRes: Int
) {
    GOALS_FIRST("Savings Goals First", R.string.surplus_goals_first),
    PRIORITY_DEBTS_FIRST("Priority Debts First", R.string.surplus_priority_debts_first);

    fun localizedName(context: Context): String = context.getString(labelRes)

    @Composable
    fun localizedName(): String = stringResource(labelRes)
}
