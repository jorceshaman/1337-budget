package com.danielsapps.budget1337.domain

import com.danielsapps.budget1337.data.local.BudgetItemEntity
import com.danielsapps.budget1337.data.local.OccurrenceRecordEntity
import com.danielsapps.budget1337.data.model.MonthlyScheduleMode
import com.danielsapps.budget1337.data.model.OneTimePaybackFrequency
import com.danielsapps.budget1337.data.model.RecurrenceFrequency
import com.danielsapps.budget1337.data.model.WeekdayOrdinal
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters

data class OneTimePaybackSlot(
    val date: LocalDate,
    val amountCents: Long,
    val installmentNumber: Int,
    val installmentCount: Int
)

data class ScheduledOccurrence(
    val item: BudgetItemEntity,
    /** Effective display & due date (uses `record.overrideDateEpochDay` if rescheduled for this date). */
    val date: LocalDate,
    val amountCents: Long,
    val isCompleted: Boolean,
    val isSkipped: Boolean,
    val record: OccurrenceRecordEntity?,
    /** Original recurring anchor date (`scheduledDateEpochDay`) used to key the [OccurrenceRecordEntity]. */
    val scheduledDate: LocalDate = date,
    /** 1-based installment index when generated from a split ONE_TIME payback schedule. */
    val installmentNumber: Int? = null,
    /** Total installments when generated from a split ONE_TIME payback schedule. */
    val installmentCount: Int? = null
) {
    val isRescheduled: Boolean get() = scheduledDate != date
    val minPaycheckDate: LocalDate? get() = record?.minPaycheckDateEpochDay?.let(LocalDate::ofEpochDay)
    val isDelayedToCheck: Boolean get() = minPaycheckDate != null || isRescheduled
    val note: String get() = record?.note.orEmpty()
    val isInstallment: Boolean get() = installmentNumber != null && (installmentCount ?: 0) > 1
    val installmentLabel: String?
        get() = if (isInstallment) "$installmentNumber/$installmentCount" else null

    fun isPastDue(today: LocalDate): Boolean =
        item.kind.isExpense && !isCompleted && !isSkipped && date.isBefore(today)
}

object RecurrenceCalculator {

    fun isOneTimePaybackSplit(item: BudgetItemEntity): Boolean {
        return item.frequency == RecurrenceFrequency.ONE_TIME &&
            item.kind.isExpense &&
            item.paybackSplitFrequency != OneTimePaybackFrequency.NONE &&
            item.paybackSplitCount >= 2
    }

    fun effectiveSeriesStartDate(item: BudgetItemEntity): LocalDate {
        return if (isOneTimePaybackSplit(item)) {
            LocalDate.ofEpochDay(item.paybackStartDateEpochDay ?: item.startDateEpochDay)
        } else {
            LocalDate.ofEpochDay(item.startDateEpochDay)
        }
    }

    fun firstOneTimePaybackSlot(item: BudgetItemEntity): OneTimePaybackSlot? {
        if (!isOneTimePaybackSplit(item)) return null
        val count = item.paybackSplitCount.coerceIn(2, 120)
        val start = LocalDate.ofEpochDay(item.paybackStartDateEpochDay ?: item.startDateEpochDay)
        return OneTimePaybackSlot(
            date = start,
            amountCents = item.amountCents / count,
            installmentNumber = 1,
            installmentCount = count
        )
    }

    fun generateOneTimePaybackSchedule(item: BudgetItemEntity): List<OneTimePaybackSlot> {
        if (!isOneTimePaybackSplit(item)) return emptyList()
        val count = item.paybackSplitCount.coerceIn(2, 120)
        val start = LocalDate.ofEpochDay(item.paybackStartDateEpochDay ?: item.startDateEpochDay)
        val basePart = item.amountCents / count
        val remainder = item.amountCents - (basePart * count)
        val startYm = YearMonth.from(start)
        val anchorDay = start.dayOfMonth

        return (0 until count).map { idx ->
            val date = when (item.paybackSplitFrequency) {
                OneTimePaybackFrequency.WEEKLY -> start.plusWeeks(idx.toLong())
                OneTimePaybackFrequency.BI_WEEKLY -> start.plusWeeks(idx.toLong() * 2L)
                OneTimePaybackFrequency.MONTHLY -> {
                    val ym = startYm.plusMonths(idx.toLong())
                    ym.atDay(anchorDay.coerceAtMost(ym.lengthOfMonth()))
                }
                OneTimePaybackFrequency.NONE -> start
            }
            val amount = if (idx == count - 1) basePart + remainder else basePart
            OneTimePaybackSlot(
                date = date,
                amountCents = amount,
                installmentNumber = idx + 1,
                installmentCount = count
            )
        }
    }

    fun scheduledAmountForDate(item: BudgetItemEntity, scheduledDate: LocalDate): Long {
        if (!isOneTimePaybackSplit(item)) return item.amountCents
        val count = item.paybackSplitCount.coerceIn(2, 120)
        val start = LocalDate.ofEpochDay(item.paybackStartDateEpochDay ?: item.startDateEpochDay)
        val basePart = item.amountCents / count
        val remainder = item.amountCents - (basePart * count)
        val startYm = YearMonth.from(start)
        val anchorDay = start.dayOfMonth
        for (idx in 0 until count) {
            val slotDate = when (item.paybackSplitFrequency) {
                OneTimePaybackFrequency.WEEKLY -> start.plusWeeks(idx.toLong())
                OneTimePaybackFrequency.BI_WEEKLY -> start.plusWeeks(idx.toLong() * 2L)
                OneTimePaybackFrequency.MONTHLY -> {
                    val ym = startYm.plusMonths(idx.toLong())
                    ym.atDay(anchorDay.coerceAtMost(ym.lengthOfMonth()))
                }
                OneTimePaybackFrequency.NONE -> start
            }
            if (slotDate == scheduledDate) {
                return if (idx == count - 1) basePart + remainder else basePart
            }
            if (slotDate.isAfter(scheduledDate)) break
        }
        return basePart
    }

    fun generateDatesForItem(
        item: BudgetItemEntity,
        rangeStart: LocalDate,
        rangeEnd: LocalDate
    ): List<LocalDate> {
        if (!item.isActive || rangeEnd.isBefore(rangeStart)) return emptyList()

        if (isOneTimePaybackSplit(item)) {
            val itemEnd = item.endDateEpochDay?.let(LocalDate::ofEpochDay)
            val effectiveEnd = if (itemEnd != null && itemEnd.isBefore(rangeEnd)) itemEnd else rangeEnd
            if (effectiveEnd.isBefore(rangeStart)) return emptyList()
            return generateOneTimePaybackSchedule(item)
                .map { it.date }
                .filter { !it.isBefore(rangeStart) && !it.isAfter(effectiveEnd) }
        }

        val itemStart = LocalDate.ofEpochDay(item.startDateEpochDay)
        val itemEnd = item.endDateEpochDay?.let(LocalDate::ofEpochDay)
        val effectiveStart = if (itemStart.isAfter(rangeStart)) itemStart else rangeStart
        val effectiveEnd = when {
            itemEnd != null && itemEnd.isBefore(rangeEnd) -> itemEnd
            else -> rangeEnd
        }
        if (effectiveEnd.isBefore(effectiveStart)) return emptyList()

        val interval = item.interval.coerceAtLeast(1)

        return when (item.frequency) {
            RecurrenceFrequency.ONE_TIME -> {
                if (!itemStart.isBefore(effectiveStart) && !itemStart.isAfter(effectiveEnd)) {
                    listOf(itemStart)
                } else {
                    emptyList()
                }
            }

            RecurrenceFrequency.WEEKLY -> {
                val targetDow = DayOfWeek.of(item.dayOfWeek.coerceIn(1, 7))
                val firstOccurrence = itemStart.with(TemporalAdjusters.nextOrSame(targetDow))
                if (firstOccurrence.isAfter(effectiveEnd)) return emptyList()

                val stepDays = interval.toLong() * 7L
                var current = if (firstOccurrence.isBefore(effectiveStart)) {
                    val daysDiff = ChronoUnit.DAYS.between(firstOccurrence, effectiveStart)
                    val steps = (daysDiff + stepDays - 1) / stepDays
                    firstOccurrence.plusDays(steps * stepDays)
                } else {
                    firstOccurrence
                }

                val results = mutableListOf<LocalDate>()
                while (!current.isAfter(effectiveEnd)) {
                    results.add(current)
                    current = current.plusDays(stepDays)
                }
                results
            }

            RecurrenceFrequency.MONTHLY -> {
                val startYm = YearMonth.from(itemStart)
                val rangeStartYm = YearMonth.from(effectiveStart)
                val rangeEndYm = YearMonth.from(effectiveEnd)

                var ym = if (startYm.isBefore(rangeStartYm)) {
                    val monthsDiff = ChronoUnit.MONTHS.between(startYm, rangeStartYm)
                    val steps = (monthsDiff / interval.toLong()) * interval.toLong()
                    val candidate = startYm.plusMonths(steps)
                    if (candidate.isBefore(rangeStartYm)) candidate.plusMonths(interval.toLong()) else candidate
                } else {
                    startYm
                }

                val results = mutableListOf<LocalDate>()
                while (!ym.isAfter(rangeEndYm)) {
                    val candidates = resolveDatesInMonth(ym, item)
                    for (date in candidates) {
                        if (!date.isBefore(effectiveStart) && !date.isAfter(effectiveEnd)) {
                            results.add(date)
                        }
                    }
                    ym = ym.plusMonths(interval.toLong())
                }
                results.distinct().sorted()
            }

            RecurrenceFrequency.YEARLY -> {
                val startYear = itemStart.year
                val rangeStartYear = effectiveStart.year
                val rangeEndYear = effectiveEnd.year

                var year = if (startYear < rangeStartYear) {
                    val yearsDiff = rangeStartYear - startYear
                    val steps = (yearsDiff / interval) * interval
                    val candidate = startYear + steps
                    if (candidate < rangeStartYear) candidate + interval else candidate
                } else {
                    startYear
                }

                val monthValue = item.monthOfYear.coerceIn(1, 12)
                val results = mutableListOf<LocalDate>()
                while (year <= rangeEndYear) {
                    val ym = YearMonth.of(year, monthValue)
                    val candidates = resolveDatesInMonth(ym, item)
                    for (date in candidates) {
                        if (!date.isBefore(effectiveStart) && !date.isAfter(effectiveEnd)) {
                            results.add(date)
                        }
                    }
                    year += interval
                }
                results.distinct().sorted()
            }
        }
    }

    private fun resolveDatesInMonth(ym: YearMonth, item: BudgetItemEntity): List<LocalDate> {
        return when (item.scheduleMode) {
            MonthlyScheduleMode.DAY_OF_MONTH -> {
                val clampedDay = item.dayOfMonth.coerceIn(1, ym.lengthOfMonth())
                listOf(ym.atDay(clampedDay))
            }

            MonthlyScheduleMode.NTH_WEEKDAY -> {
                val dow = DayOfWeek.of(item.dayOfWeek.coerceIn(1, 7))
                val ordinals = WeekdayOrdinal.parseOrdinals(item.weekOrdinalsCsv)
                resolveNthWeekdayDatesInMonth(ym, dow, ordinals)
            }
        }
    }

    private fun resolveNthWeekdayDatesInMonth(
        ym: YearMonth,
        dow: DayOfWeek,
        ordinals: Collection<WeekdayOrdinal>
    ): List<LocalDate> {
        return ordinals.mapNotNull { ordinal ->
            val date = when (ordinal) {
                WeekdayOrdinal.LAST -> ym.atDay(1).with(TemporalAdjusters.lastInMonth(dow))
                else -> ym.atDay(1).with(TemporalAdjusters.dayOfWeekInMonth(ordinal.value, dow))
            }
            if (YearMonth.from(date) == ym) date else null
        }.distinct().sorted()
    }

    /**
     * Resolves the start/first-due date for a monthly day-of-month rule relative to [anchorDate].
     * When [keepAnchorMonth] is false and [dueDay] has already passed in [anchorDate]'s month,
     * rolls forward to the following month so newly scheduled payments don't default to the past.
     */
    fun nextDueDateForDayOfMonth(
        dueDay: Int,
        anchorDate: LocalDate,
        keepAnchorMonth: Boolean = false
    ): LocalDate {
        val clampedDay = dueDay.coerceIn(1, 31)
        val ym = YearMonth.from(anchorDate)
        val inAnchorMonth = ym.atDay(clampedDay.coerceAtMost(ym.lengthOfMonth()))
        if (keepAnchorMonth || !inAnchorMonth.isBefore(anchorDate)) {
            return inAnchorMonth
        }
        val nextYm = ym.plusMonths(1)
        return nextYm.atDay(clampedDay.coerceAtMost(nextYm.lengthOfMonth()))
    }

    /**
     * Resolves the first weekly occurrence matching [dayOfWeek] (1=Mon..7=Sun) on or after [anchorDate].
     */
    fun nextDueDateForWeekly(dayOfWeek: Int, anchorDate: LocalDate): LocalDate {
        val targetDow = DayOfWeek.of(dayOfWeek.coerceIn(1, 7))
        return anchorDate.with(TemporalAdjusters.nextOrSame(targetDow))
    }

    /**
     * Resolves the first monthly Nth-weekday occurrence relative to [anchorDate].
     */
    fun nextDueDateForNthWeekday(
        ordinals: Collection<WeekdayOrdinal>,
        dayOfWeek: Int,
        anchorDate: LocalDate,
        keepAnchorMonth: Boolean = false
    ): LocalDate {
        val dow = DayOfWeek.of(dayOfWeek.coerceIn(1, 7))
        val normalized = ordinals.ifEmpty { listOf(WeekdayOrdinal.FIRST) }
        val ym = YearMonth.from(anchorDate)
        val inAnchorMonth = resolveNthWeekdayDatesInMonth(ym, dow, normalized)
        val upcomingInMonth = inAnchorMonth.firstOrNull { !it.isBefore(anchorDate) }
        if (keepAnchorMonth) {
            return upcomingInMonth ?: inAnchorMonth.firstOrNull() ?: anchorDate
        }
        if (upcomingInMonth != null) return upcomingInMonth
        val nextYm = ym.plusMonths(1)
        return resolveNthWeekdayDatesInMonth(nextYm, dow, normalized).firstOrNull() ?: anchorDate
    }

    /**
     * Resolves the first yearly Nth-weekday occurrence relative to [anchorDate].
     */
    fun nextDueDateForYearlyNthWeekday(
        monthOfYear: Int,
        ordinals: Collection<WeekdayOrdinal>,
        dayOfWeek: Int,
        anchorDate: LocalDate,
        keepAnchorYear: Boolean = false
    ): LocalDate {
        val month = monthOfYear.coerceIn(1, 12)
        val dow = DayOfWeek.of(dayOfWeek.coerceIn(1, 7))
        val normalized = ordinals.ifEmpty { listOf(WeekdayOrdinal.FIRST) }
        val inAnchorYear = resolveNthWeekdayDatesInMonth(YearMonth.of(anchorDate.year, month), dow, normalized)
        val upcomingInYear = inAnchorYear.firstOrNull { !it.isBefore(anchorDate) }
        if (keepAnchorYear) {
            return upcomingInYear ?: inAnchorYear.firstOrNull() ?: anchorDate
        }
        if (upcomingInYear != null) return upcomingInYear
        return resolveNthWeekdayDatesInMonth(YearMonth.of(anchorDate.year + 1, month), dow, normalized).firstOrNull()
            ?: anchorDate
    }

    /**
     * Returns the earliest scheduled occurrence for [item] on or after its start date (up to 10 years ahead).
     */
    fun firstScheduledDate(item: BudgetItemEntity): LocalDate? {
        if (isOneTimePaybackSplit(item)) {
            return generateOneTimePaybackSchedule(item.copy(isActive = true)).firstOrNull()?.date
        }
        val itemStart = LocalDate.ofEpochDay(item.startDateEpochDay)
        val horizonYears = (item.interval.coerceAtLeast(1) * 2L).coerceAtLeast(5L)
        return generateDatesForItem(
            item = item.copy(isActive = true),
            rangeStart = itemStart,
            rangeEnd = itemStart.plusYears(horizonYears)
        ).firstOrNull()
    }

    /**
     * Returns true when [item] is an expense linked to a debt or 0% promo whose balance is $0.
     * Unpaid scheduled payment dates are suppressed for $0-balance accounts even if a minimum
     * payment or recurring schedule is configured.
     */
    fun isSuppressedZeroBalanceExpense(
        item: BudgetItemEntity,
        zeroBalanceDebtIds: Set<Long>,
        zeroBalancePromoIds: Set<Long> = emptySet()
    ): Boolean {
        if (!item.kind.isExpense) return false
        if (item.linkedDebtId != null && item.linkedDebtId in zeroBalanceDebtIds) return true
        if (item.linkedPromoId != null && item.linkedPromoId in zeroBalancePromoIds) return true
        return false
    }

    /**
     * Returns the next scheduled occurrence date for [item] on or after [fromDate],
     * or `null` if the item has no future occurrences (e.g. past one-time, ended rule,
     * or linked to a $0-balance debt/promo).
     */
    fun nextOccurrenceOnOrAfter(
        item: BudgetItemEntity,
        fromDate: LocalDate,
        zeroBalanceDebtIds: Set<Long> = emptySet(),
        zeroBalancePromoIds: Set<Long> = emptySet()
    ): LocalDate? {
        if (isSuppressedZeroBalanceExpense(item, zeroBalanceDebtIds, zeroBalancePromoIds)) return null
        if (isOneTimePaybackSplit(item)) {
            val itemEnd = item.endDateEpochDay?.let(LocalDate::ofEpochDay)
            return generateOneTimePaybackSchedule(item.copy(isActive = true))
                .asSequence()
                .map { it.date }
                .filter { !it.isBefore(fromDate) && (itemEnd == null || !it.isAfter(itemEnd)) }
                .firstOrNull()
        }
        val horizonYears = (item.interval.coerceAtLeast(1) * 2L).coerceAtLeast(2L)
        return generateDatesForItem(
            item = item.copy(isActive = true),
            rangeStart = fromDate,
            rangeEnd = fromDate.plusYears(horizonYears)
        ).firstOrNull()
    }

    fun generateOccurrencesForRange(
        items: List<BudgetItemEntity>,
        records: List<OccurrenceRecordEntity>,
        rangeStart: LocalDate,
        rangeEnd: LocalDate,
        includeSkipped: Boolean = false,
        recordMap: Map<Pair<Long, Long>, OccurrenceRecordEntity>? = null,
        zeroBalanceDebtIds: Set<Long> = emptySet(),
        zeroBalancePromoIds: Set<Long> = emptySet()
    ): List<ScheduledOccurrence> {
        val resolvedRecordMap = recordMap ?: records.associateBy { it.budgetItemId to it.scheduledDateEpochDay }
        val occurrences = mutableListOf<ScheduledOccurrence>()
        val emittedKeys = HashSet<Pair<Long, Long>>()
        // Widen scan window by 31 days on each side so single-date rescheduled occurrences moving into
        // [rangeStart..rangeEnd] are picked up seamlessly.
        val scanStart = rangeStart.minusDays(31)
        val scanEnd = rangeEnd.plusDays(31)
        val activeItemsById = HashMap<Long, BudgetItemEntity>(items.size)
        val paybackSlotByItemAndDate = HashMap<Long, Map<LocalDate, OneTimePaybackSlot>>()

        for (item in items) {
            if (!item.isActive) continue
            activeItemsById[item.id] = item
            val suppressUnpaid = isSuppressedZeroBalanceExpense(item, zeroBalanceDebtIds, zeroBalancePromoIds)
            if (isOneTimePaybackSplit(item)) {
                val itemEnd = item.endDateEpochDay?.let(LocalDate::ofEpochDay)
                val effectiveScanEnd = if (itemEnd != null && itemEnd.isBefore(scanEnd)) itemEnd else scanEnd
                val slots = generateOneTimePaybackSchedule(item)
                paybackSlotByItemAndDate[item.id] = slots.associateBy { it.date }
                for (slot in slots) {
                    if (slot.date.isBefore(scanStart) || slot.date.isAfter(effectiveScanEnd)) continue
                    val schedEpoch = slot.date.toEpochDay()
                    val record = resolvedRecordMap[item.id to schedEpoch]
                    if (suppressUnpaid && record?.isCompleted != true) continue
                    if (record?.isSkipped == true && !includeSkipped) continue
                    val effectiveDate = record?.overrideDateEpochDay?.let(LocalDate::ofEpochDay) ?: slot.date
                    if (effectiveDate.isBefore(rangeStart) || effectiveDate.isAfter(rangeEnd)) continue
                    if (emittedKeys.add(item.id to schedEpoch)) {
                        occurrences.add(
                            ScheduledOccurrence(
                                item = item,
                                date = effectiveDate,
                                amountCents = record?.actualAmountCents ?: slot.amountCents,
                                isCompleted = record?.isCompleted ?: false,
                                isSkipped = record?.isSkipped ?: false,
                                record = record,
                                scheduledDate = slot.date,
                                installmentNumber = slot.installmentNumber,
                                installmentCount = slot.installmentCount
                            )
                        )
                    }
                }
                continue
            }

            val dates = generateDatesForItem(item, scanStart, scanEnd)
            for (scheduledDate in dates) {
                val schedEpoch = scheduledDate.toEpochDay()
                val record = resolvedRecordMap[item.id to schedEpoch]
                if (suppressUnpaid && record?.isCompleted != true) continue
                if (record?.isSkipped == true && !includeSkipped) continue
                val effectiveDate = record?.overrideDateEpochDay?.let(LocalDate::ofEpochDay) ?: scheduledDate
                if (effectiveDate.isBefore(rangeStart) || effectiveDate.isAfter(rangeEnd)) continue
                if (emittedKeys.add(item.id to schedEpoch)) {
                    occurrences.add(
                        ScheduledOccurrence(
                            item = item,
                            date = effectiveDate,
                            amountCents = record?.actualAmountCents ?: item.amountCents,
                            isCompleted = record?.isCompleted ?: false,
                            isSkipped = record?.isSkipped ?: false,
                            record = record,
                            scheduledDate = scheduledDate
                        )
                    )
                }
            }
        }

        // Also capture occurrences rescheduled by more than 31 days (e.g., past-due bills delayed
        // across multiple paychecks) whose overrideDateEpochDay lands inside [rangeStart..rangeEnd].
        val rangeStartEpoch = rangeStart.toEpochDay()
        val rangeEndEpoch = rangeEnd.toEpochDay()
        for (record in resolvedRecordMap.values) {
            val overrideEpoch = record.overrideDateEpochDay ?: continue
            if (overrideEpoch < rangeStartEpoch || overrideEpoch > rangeEndEpoch) continue
            if (record.isSkipped && !includeSkipped) continue
            val item = activeItemsById[record.budgetItemId] ?: continue
            if (isSuppressedZeroBalanceExpense(item, zeroBalanceDebtIds, zeroBalancePromoIds) && !record.isCompleted) continue
            val key = item.id to record.scheduledDateEpochDay
            if (!emittedKeys.add(key)) continue
            val scheduledDate = LocalDate.ofEpochDay(record.scheduledDateEpochDay)
            val effectiveDate = LocalDate.ofEpochDay(overrideEpoch)
            val slot = paybackSlotByItemAndDate[item.id]?.get(scheduledDate)
            occurrences.add(
                ScheduledOccurrence(
                    item = item,
                    date = effectiveDate,
                    amountCents = record.actualAmountCents,
                    isCompleted = record.isCompleted,
                    isSkipped = record.isSkipped,
                    record = record,
                    scheduledDate = scheduledDate,
                    installmentNumber = slot?.installmentNumber,
                    installmentCount = slot?.installmentCount
                )
            )
        }

        return occurrences.sortedWith(
            compareBy<ScheduledOccurrence> { it.date }
                .thenBy { !it.item.kind.isIncome }
                .thenBy { it.item.title.lowercase() }
        )
    }

    /**
     * Finds all unpaid, non-skipped expense occurrences whose effective date is strictly before [today],
     * looking back [lookbackMonths] months so forgotten prior-month bills remain actionable.
     */
    fun findPastDueOccurrences(
        items: List<BudgetItemEntity>,
        records: List<OccurrenceRecordEntity>,
        today: LocalDate = LocalDate.now(),
        lookbackMonths: Long = 6L,
        recordMap: Map<Pair<Long, Long>, OccurrenceRecordEntity>? = null,
        zeroBalanceDebtIds: Set<Long> = emptySet(),
        zeroBalancePromoIds: Set<Long> = emptySet()
    ): List<ScheduledOccurrence> {
        val expenseItems = items.filter { it.isActive && it.kind.isExpense }
        if (expenseItems.isEmpty()) return emptyList()
        val rangeStart = today.minusMonths(lookbackMonths.coerceAtLeast(1L)).withDayOfMonth(1)
        val rangeEnd = today.minusDays(1)
        if (rangeEnd.isBefore(rangeStart)) return emptyList()
        return generateOccurrencesForRange(
            items = expenseItems,
            records = records,
            rangeStart = rangeStart,
            rangeEnd = rangeEnd,
            includeSkipped = false,
            recordMap = recordMap,
            zeroBalanceDebtIds = zeroBalanceDebtIds,
            zeroBalancePromoIds = zeroBalancePromoIds
        ).filter { it.isPastDue(today) }
    }

    fun generateOccurrencesForMonth(
        items: List<BudgetItemEntity>,
        records: List<OccurrenceRecordEntity>,
        yearMonth: YearMonth,
        includeSkipped: Boolean = false,
        recordMap: Map<Pair<Long, Long>, OccurrenceRecordEntity>? = null,
        zeroBalanceDebtIds: Set<Long> = emptySet(),
        zeroBalancePromoIds: Set<Long> = emptySet()
    ): List<ScheduledOccurrence> {
        return generateOccurrencesForRange(
            items = items,
            records = records,
            rangeStart = yearMonth.atDay(1),
            rangeEnd = yearMonth.atEndOfMonth(),
            includeSkipped = includeSkipped,
            recordMap = recordMap,
            zeroBalanceDebtIds = zeroBalanceDebtIds,
            zeroBalancePromoIds = zeroBalancePromoIds
        )
    }
}
