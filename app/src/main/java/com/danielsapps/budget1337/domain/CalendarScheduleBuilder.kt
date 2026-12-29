package com.danielsapps.budget1337.domain

import java.time.LocalDate

/**
 * Unified calendar schedule entry combining scheduled cashflow occurrences with
 * paycheck-day save-aside bill portions, savings goal transfers, and priority-debt
 * extra payoff suggestions.
 */
sealed class CalendarScheduleEntry {
    abstract val date: LocalDate
    abstract val stableKey: String
    abstract val sortOrder: Int

    data class Occurrence(
        val occurrence: ScheduledOccurrence
    ) : CalendarScheduleEntry() {
        override val date: LocalDate get() = occurrence.date
        override val stableKey: String
            get() = "occ_${occurrence.item.id}_${occurrence.scheduledDate.toEpochDay()}_${occurrence.date.toEpochDay()}"
        override val sortOrder: Int
            get() = if (occurrence.item.kind.isIncome) 0 else 1
    }

    data class SaveAsideBill(
        val paycheckDate: LocalDate,
        val paycheckKey: String,
        val paycheckTitle: String,
        val allocation: BillPaycheckAllocation
    ) : CalendarScheduleEntry() {
        override val date: LocalDate get() = paycheckDate
        override val stableKey: String
            get() = "save_bill_${paycheckKey}_${allocation.billOccurrence.item.id}_${allocation.billOccurrence.scheduledDate.toEpochDay()}_${allocation.partIndex}"
        override val sortOrder: Int get() = 2
    }

    data class GoalSave(
        val paycheckDate: LocalDate,
        val paycheckTitle: String,
        val allocation: GoalPaycheckAllocation
    ) : CalendarScheduleEntry() {
        override val date: LocalDate get() = paycheckDate
        override val stableKey: String
            get() = "save_goal_${allocation.paycheckKey}_${allocation.goal.id}"
        override val sortOrder: Int get() = 3
    }

    data class PriorityDebtSave(
        val paycheckDate: LocalDate,
        val paycheckTitle: String,
        val allocation: PriorityDebtPaycheckAllocation
    ) : CalendarScheduleEntry() {
        override val date: LocalDate get() = paycheckDate
        override val stableKey: String
            get() = "save_pdebt_${allocation.paycheckKey}_${allocation.debt.id}"
        override val sortOrder: Int get() = 4
    }
}

data class CalendarDayIndicators(
    val hasIncome: Boolean = false,
    val hasExpense: Boolean = false,
    val hasSave: Boolean = false,
    val entryCount: Int = 0
)

data class CalendarScheduleResult(
    val allEntries: List<CalendarScheduleEntry>,
    val visibleEntries: List<CalendarScheduleEntry>,
    val entriesByDate: Map<LocalDate, List<CalendarScheduleEntry>>,
    val indicatorsByDate: Map<LocalDate, CalendarDayIndicators>,
    val monthTotalToSaveCents: Long,
    val visibleTotalToSaveCents: Long,
    val hasAnySaveInMonth: Boolean
)

/**
 * Projects [MonthlyPaycheckPlan] save-aside bill shares, savings goal transfers, and
 * priority debt payoff suggestions onto their respective paycheck dates in the Calendar view,
 * without duplicating regular due-date bills (`isSaveAside == false`) or mutating cashflow totals.
 */
object CalendarScheduleBuilder {

    private val entryComparator = compareBy<CalendarScheduleEntry>(
        { it.date },
        { it.sortOrder },
        {
            when (it) {
                is CalendarScheduleEntry.PriorityDebtSave ->
                    if (it.allocation.priorityRank > 0) it.allocation.priorityRank else Int.MAX_VALUE
                is CalendarScheduleEntry.SaveAsideBill -> it.allocation.partIndex
                else -> 0
            }
        },
        {
            when (it) {
                is CalendarScheduleEntry.Occurrence -> it.occurrence.item.title.lowercase()
                is CalendarScheduleEntry.SaveAsideBill -> it.allocation.billOccurrence.item.title.lowercase()
                is CalendarScheduleEntry.GoalSave -> it.allocation.goal.name.lowercase()
                is CalendarScheduleEntry.PriorityDebtSave -> it.allocation.debt.name.lowercase()
            }
        }
    )

    fun buildCalendarSchedule(
        monthOccurrences: List<ScheduledOccurrence>,
        paycheckPlan: MonthlyPaycheckPlan?,
        selectedDate: LocalDate? = null
    ): CalendarScheduleResult {
        val rawEntries = mutableListOf<CalendarScheduleEntry>()

        for (occ in monthOccurrences) {
            rawEntries.add(CalendarScheduleEntry.Occurrence(occ))
        }

        if (paycheckPlan != null) {
            for (bucket in paycheckPlan.buckets) {
                val payDate = bucket.paycheckOccurrence.date
                val payTitle = bucket.paycheckOccurrence.item.title

                for (alloc in bucket.billAllocations) {
                    if (alloc.isSaveAside) {
                        rawEntries.add(
                            CalendarScheduleEntry.SaveAsideBill(
                                paycheckDate = payDate,
                                paycheckKey = bucket.paycheckKey,
                                paycheckTitle = payTitle,
                                allocation = alloc
                            )
                        )
                    }
                }

                for (goalAlloc in bucket.goalAllocations) {
                    rawEntries.add(
                        CalendarScheduleEntry.GoalSave(
                            paycheckDate = payDate,
                            paycheckTitle = payTitle,
                            allocation = goalAlloc
                        )
                    )
                }

                for (debtAlloc in bucket.priorityDebtAllocations) {
                    rawEntries.add(
                        CalendarScheduleEntry.PriorityDebtSave(
                            paycheckDate = payDate,
                            paycheckTitle = payTitle,
                            allocation = debtAlloc
                        )
                    )
                }
            }
        }

        val allEntries = rawEntries.sortedWith(entryComparator)
        val entriesByDate = allEntries.groupBy { it.date }
        val indicatorsByDate = entriesByDate.mapValues { (_, list) ->
            CalendarDayIndicators(
                hasIncome = list.any { it is CalendarScheduleEntry.Occurrence && it.occurrence.item.kind.isIncome },
                hasExpense = list.any { it is CalendarScheduleEntry.Occurrence && it.occurrence.item.kind.isExpense },
                hasSave = list.any { it.isSaveEntry() },
                entryCount = list.size
            )
        }
        val visibleEntries = if (selectedDate != null) {
            entriesByDate[selectedDate].orEmpty()
        } else {
            allEntries
        }

        val monthTotalToSave = allEntries.sumOf { it.saveAmountCents() }
        val visibleTotalToSave = visibleEntries.sumOf { it.saveAmountCents() }

        return CalendarScheduleResult(
            allEntries = allEntries,
            visibleEntries = visibleEntries,
            entriesByDate = entriesByDate,
            indicatorsByDate = indicatorsByDate,
            monthTotalToSaveCents = monthTotalToSave,
            visibleTotalToSaveCents = visibleTotalToSave,
            hasAnySaveInMonth = indicatorsByDate.values.any { it.hasSave }
        )
    }

    private fun CalendarScheduleEntry.isSaveEntry(): Boolean = when (this) {
        is CalendarScheduleEntry.Occurrence -> false
        is CalendarScheduleEntry.SaveAsideBill,
        is CalendarScheduleEntry.GoalSave,
        is CalendarScheduleEntry.PriorityDebtSave -> true
    }

    private fun CalendarScheduleEntry.saveAmountCents(): Long = when (this) {
        is CalendarScheduleEntry.Occurrence -> 0L
        is CalendarScheduleEntry.SaveAsideBill -> allocation.allocatedAmountCents
        is CalendarScheduleEntry.GoalSave -> allocation.suggestedAmountCents
        is CalendarScheduleEntry.PriorityDebtSave -> allocation.suggestedAmountCents
    }
}
