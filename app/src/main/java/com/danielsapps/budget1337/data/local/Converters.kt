package com.danielsapps.budget1337.data.local

import androidx.room.TypeConverter
import com.danielsapps.budget1337.data.model.AccountTransactionType
import com.danielsapps.budget1337.data.model.BankAccountType
import com.danielsapps.budget1337.data.model.DebtAccountType
import com.danielsapps.budget1337.data.model.DebtTransactionType
import com.danielsapps.budget1337.data.model.ItemKind
import com.danielsapps.budget1337.data.model.MonthlyScheduleMode
import com.danielsapps.budget1337.data.model.OneTimePaybackFrequency
import com.danielsapps.budget1337.data.model.RecurrenceFrequency

class Converters {
    @TypeConverter
    fun fromItemKind(value: ItemKind): String = value.name

    @TypeConverter
    fun toItemKind(value: String): ItemKind =
        runCatching { ItemKind.valueOf(value) }.getOrDefault(ItemKind.BILL)

    @TypeConverter
    fun fromRecurrenceFrequency(value: RecurrenceFrequency): String = value.name

    @TypeConverter
    fun toRecurrenceFrequency(value: String): RecurrenceFrequency =
        runCatching { RecurrenceFrequency.valueOf(value) }.getOrDefault(RecurrenceFrequency.MONTHLY)

    @TypeConverter
    fun fromMonthlyScheduleMode(value: MonthlyScheduleMode): String = value.name

    @TypeConverter
    fun toMonthlyScheduleMode(value: String): MonthlyScheduleMode =
        runCatching { MonthlyScheduleMode.valueOf(value) }.getOrDefault(MonthlyScheduleMode.DAY_OF_MONTH)

    @TypeConverter
    fun fromDebtTransactionType(value: DebtTransactionType): String = value.name

    @TypeConverter
    fun toDebtTransactionType(value: String): DebtTransactionType =
        runCatching { DebtTransactionType.valueOf(value) }.getOrDefault(DebtTransactionType.MANUAL_ADJUSTMENT)

    @TypeConverter
    fun fromBankAccountType(value: BankAccountType): String = value.name

    @TypeConverter
    fun toBankAccountType(value: String): BankAccountType =
        runCatching { BankAccountType.valueOf(value) }.getOrDefault(BankAccountType.CHECKING)

    @TypeConverter
    fun fromDebtAccountType(value: DebtAccountType): String = value.name

    @TypeConverter
    fun toDebtAccountType(value: String): DebtAccountType =
        runCatching { DebtAccountType.valueOf(value) }.getOrDefault(DebtAccountType.CREDIT_CARD)

    @TypeConverter
    fun fromAccountTransactionType(value: AccountTransactionType): String = value.name

    @TypeConverter
    fun toAccountTransactionType(value: String): AccountTransactionType =
        runCatching { AccountTransactionType.valueOf(value) }.getOrDefault(AccountTransactionType.MANUAL_ADJUSTMENT)

    @TypeConverter
    fun fromOneTimePaybackFrequency(value: OneTimePaybackFrequency): String = value.name

    @TypeConverter
    fun toOneTimePaybackFrequency(value: String): OneTimePaybackFrequency =
        runCatching { OneTimePaybackFrequency.valueOf(value) }.getOrDefault(OneTimePaybackFrequency.NONE)
}
