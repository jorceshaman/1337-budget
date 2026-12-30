package com.danielsapps.budget1337.domain

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import com.danielsapps.budget1337.R
import com.danielsapps.budget1337.data.local.BudgetItemEntity
import com.danielsapps.budget1337.data.model.MonthlyScheduleMode
import com.danielsapps.budget1337.data.model.RecurrenceFrequency
import com.danielsapps.budget1337.data.model.WeekdayOrdinal
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.NumberFormat
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.Month
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

object Formatters {

    private val WHITESPACE_REGEX = Regex("\\s+")

    private val currencyFormatThreadLocal: ThreadLocal<NumberFormat> = ThreadLocal.withInitial {
        NumberFormat.getCurrencyInstance(Locale.US)
    }

    private val shortDateFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("MMM d, yyyy")
    private val monthYearFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("MMMM yyyy")
    private val monthDayFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("MMM d")

    fun normalizeName(raw: String): String =
        raw.trim().lowercase(Locale.US).replace(WHITESPACE_REGEX, " ")

    fun formatCents(cents: Long): String {
        return currencyFormatThreadLocal.get()!!.format(cents / 100.0)
    }

    fun formatSignedCents(cents: Long): String {
        val prefix = if (cents > 0) "+" else ""
        return prefix + formatCents(cents)
    }

    fun centsToInputString(cents: Long): String {
        if (cents == 0L) return ""
        return BigDecimal(cents)
            .divide(BigDecimal(100), 2, RoundingMode.HALF_UP)
            .toPlainString()
    }

    /**
     * Parses currency text (including `$`, commas, whitespace, `+`, and `(123.45)` accounting negatives)
     * into signed cents, returning `null` for blank or non-numeric strings.
     */
    fun parseDollarsToCentsOrNull(raw: String?): Long? {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isEmpty() || trimmed == "-" || trimmed == "—" || trimmed.equals("n/a", ignoreCase = true)) {
            return null
        }
        val isParenNegative = trimmed.startsWith("(") && trimmed.endsWith(")")
        val cleaned = trimmed
            .removePrefix("(")
            .removeSuffix(")")
            .replace("$", "")
            .replace(",", "")
            .replace(" ", "")
            .replace("+", "")
        if (cleaned.isEmpty()) return null
        return try {
            val cents = BigDecimal(cleaned)
                .movePointRight(2)
                .setScale(0, RoundingMode.HALF_UP)
                .longValueExact()
            if (isParenNegative && cents > 0L) -cents else cents
        } catch (_: Exception) {
            null
        }
    }

    fun parseDollarsToCents(input: String): Long? {
        val cleaned = input.replace("$", "").replace(",", "").trim()
        if (cleaned.isEmpty()) return 0L
        return parseDollarsToCentsOrNull(cleaned)
    }

    fun formatApr(aprBasisPoints: Int): String {
        val pct = aprBasisPoints / 100.0
        return String.format(Locale.US, "%.2f%%", pct)
    }

    fun aprToInputString(aprBasisPoints: Int): String {
        if (aprBasisPoints == 0) return ""
        return String.format(Locale.US, "%.2f", aprBasisPoints / 100.0)
            .trimEnd('0')
            .trimEnd('.')
    }

    fun parseAprToBasisPoints(input: String): Int? {
        val cleaned = input.replace("%", "").trim()
        if (cleaned.isEmpty()) return 0
        return try {
            val bd = BigDecimal(cleaned)
            if (bd < BigDecimal.ZERO) return null
            bd.multiply(BigDecimal(100)).setScale(0, RoundingMode.HALF_UP).toInt()
        } catch (_: NumberFormatException) {
            null
        }
    }

    fun formatDate(date: LocalDate): String =
        date.format(shortDateFormatter.withLocale(Locale.getDefault()))

    fun formatMonthDay(date: LocalDate): String =
        date.format(monthDayFormatter.withLocale(Locale.getDefault()))

    fun formatYearMonth(yearMonth: YearMonth): String =
        yearMonth.format(monthYearFormatter.withLocale(Locale.getDefault()))

    fun ordinalSuffix(day: Int): String {
        if (day in 11..13) return "${day}th"
        return when (day % 10) {
            1 -> "${day}st"
            2 -> "${day}nd"
            3 -> "${day}rd"
            else -> "${day}th"
        }
    }

    fun ordinalDay(day: Int, context: Context? = null): String {
        if (context == null || Locale.getDefault().language.equals("en", ignoreCase = true)) {
            return ordinalSuffix(day)
        }
        return context.getString(R.string.ordinal_day_format, day)
    }

    fun dayOfWeekName(dayOfWeekValue: Int, short: Boolean = false): String {
        val dow = DayOfWeek.of(dayOfWeekValue.coerceIn(1, 7))
        val style = if (short) TextStyle.SHORT else TextStyle.FULL
        return dow.getDisplayName(style, Locale.getDefault())
    }

    fun monthName(monthValue: Int, short: Boolean = false): String {
        val month = Month.of(monthValue.coerceIn(1, 12))
        val style = if (short) TextStyle.SHORT else TextStyle.FULL
        return month.getDisplayName(style, Locale.getDefault())
    }

    fun pluralize(count: Int, singular: String, plural: String = "${singular}s"): String {
        val word = if (count == 1) singular else plural
        return "$count $word"
    }

    fun describeSchedule(item: BudgetItemEntity): String {
        val startDate = LocalDate.ofEpochDay(item.startDateEpochDay)
        val interval = item.interval.coerceAtLeast(1)
        return when (item.frequency) {
            RecurrenceFrequency.ONE_TIME -> {
                val firstSlot = RecurrenceCalculator.firstOneTimePaybackSlot(item)
                if (firstSlot != null) {
                    "One-time • ${firstSlot.installmentCount} ${item.paybackSplitFrequency.displayName} payments of ${formatCents(firstSlot.amountCents)} starting ${formatDate(firstSlot.date)}"
                } else {
                    "One-time on ${formatDate(startDate)}"
                }
            }
            RecurrenceFrequency.WEEKLY -> {
                val dow = dayOfWeekName(item.dayOfWeek)
                when (interval) {
                    1 -> "Weekly on $dow"
                    2 -> "Bi-Weekly on $dow"
                    else -> "Every $interval weeks on $dow"
                }
            }
            RecurrenceFrequency.MONTHLY -> {
                val prefix = if (interval == 1) "Monthly" else "Every $interval months"
                when (item.scheduleMode) {
                    MonthlyScheduleMode.DAY_OF_MONTH -> "$prefix on the ${ordinalSuffix(item.dayOfMonth)}"
                    MonthlyScheduleMode.NTH_WEEKDAY -> {
                        val ordinals = WeekdayOrdinal.parseOrdinals(item.weekOrdinalsCsv)
                            .joinToString(" & ") { it.shortLabel }
                        val dow = dayOfWeekName(item.dayOfWeek)
                        "$prefix on $ordinals $dow"
                    }
                }
            }
            RecurrenceFrequency.YEARLY -> {
                val prefix = if (interval == 1) "Yearly" else "Every $interval years"
                val month = monthName(item.monthOfYear)
                when (item.scheduleMode) {
                    MonthlyScheduleMode.DAY_OF_MONTH -> "$prefix on $month ${ordinalSuffix(item.dayOfMonth)}"
                    MonthlyScheduleMode.NTH_WEEKDAY -> {
                        val ordinals = WeekdayOrdinal.parseOrdinals(item.weekOrdinalsCsv)
                            .joinToString(" & ") { it.shortLabel }
                        val dow = dayOfWeekName(item.dayOfWeek)
                        "$prefix on $ordinals $dow of $month"
                    }
                }
            }
        }
    }

    fun describeSchedule(item: BudgetItemEntity, context: Context): String {
        val startDate = LocalDate.ofEpochDay(item.startDateEpochDay)
        val interval = item.interval.coerceAtLeast(1)
        return when (item.frequency) {
            RecurrenceFrequency.ONE_TIME -> {
                val firstSlot = RecurrenceCalculator.firstOneTimePaybackSlot(item)
                if (firstSlot != null) {
                    context.getString(
                        R.string.schedule_one_time_split,
                        firstSlot.installmentCount,
                        item.paybackSplitFrequency.localizedName(context),
                        formatCents(firstSlot.amountCents),
                        formatDate(firstSlot.date)
                    )
                } else {
                    context.getString(R.string.schedule_one_time_on, formatDate(startDate))
                }
            }
            RecurrenceFrequency.WEEKLY -> {
                val dow = dayOfWeekName(item.dayOfWeek)
                when (interval) {
                    1 -> context.getString(R.string.schedule_weekly_on, dow)
                    2 -> context.getString(R.string.schedule_biweekly_on, dow)
                    else -> context.getString(R.string.schedule_every_n_weeks_on, interval, dow)
                }
            }
            RecurrenceFrequency.MONTHLY -> {
                val prefix = if (interval == 1) {
                    context.getString(R.string.schedule_monthly_prefix)
                } else {
                    context.getString(R.string.schedule_every_n_months_prefix, interval)
                }
                when (item.scheduleMode) {
                    MonthlyScheduleMode.DAY_OF_MONTH -> context.getString(
                        R.string.schedule_prefix_on_the,
                        prefix,
                        ordinalDay(item.dayOfMonth, context)
                    )
                    MonthlyScheduleMode.NTH_WEEKDAY -> {
                        val joiner = context.getString(R.string.label_and_joiner)
                        val ordinals = WeekdayOrdinal.parseOrdinals(item.weekOrdinalsCsv)
                            .joinToString(joiner) { it.localizedName(context) }
                        val dow = dayOfWeekName(item.dayOfWeek)
                        context.getString(R.string.schedule_prefix_on_ordinal_dow, prefix, ordinals, dow)
                    }
                }
            }
            RecurrenceFrequency.YEARLY -> {
                val prefix = if (interval == 1) {
                    context.getString(R.string.schedule_yearly_prefix)
                } else {
                    context.getString(R.string.schedule_every_n_years_prefix, interval)
                }
                val month = monthName(item.monthOfYear)
                when (item.scheduleMode) {
                    MonthlyScheduleMode.DAY_OF_MONTH -> context.getString(
                        R.string.schedule_prefix_on_month_day,
                        prefix,
                        month,
                        ordinalDay(item.dayOfMonth, context)
                    )
                    MonthlyScheduleMode.NTH_WEEKDAY -> {
                        val joiner = context.getString(R.string.label_and_joiner)
                        val ordinals = WeekdayOrdinal.parseOrdinals(item.weekOrdinalsCsv)
                            .joinToString(joiner) { it.localizedName(context) }
                        val dow = dayOfWeekName(item.dayOfWeek)
                        context.getString(
                            R.string.schedule_prefix_on_ordinal_dow_of_month,
                            prefix,
                            ordinals,
                            dow,
                            month
                        )
                    }
                }
            }
        }
    }

    @Composable
    fun describeScheduleLocalized(item: BudgetItemEntity): String =
        describeSchedule(item, LocalContext.current)
}
