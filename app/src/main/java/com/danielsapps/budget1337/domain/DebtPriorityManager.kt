package com.danielsapps.budget1337.domain

import com.danielsapps.budget1337.data.local.DebtEntity

/**
 * Pure domain utilities for ranked debt elimination priorities (`1` = Priority #1, `2` = Priority #2, ...;
 * `0` = unprioritized). Ensures ranks remain contiguous (`1..K`) across toggles, reordering,
 * deletions, reclassifications, and backup merges.
 */
object DebtPriorityManager {

    /**
     * Sorts prioritized debts first in ascending rank order (`#1, #2, ...`), followed by
     * unprioritized debts sorted by highest balance then name.
     */
    val displayComparator: Comparator<DebtEntity> =
        compareBy<DebtEntity> { if (it.priorityRank > 0) 0 else 1 }
            .thenBy { if (it.priorityRank > 0) it.priorityRank else Int.MAX_VALUE }
            .thenByDescending { it.currentBalanceCents }
            .thenBy { it.name.lowercase() }

    /**
     * Compacts all positive [DebtEntity.priorityRank] values into a gap-free `1..K` sequence,
     * preserving existing relative rank order (breaking ties by id, then name).
     * Returns only the debts whose `priorityRank` actually changed.
     */
    fun normalizeRankUpdates(debts: List<DebtEntity>): List<DebtEntity> {
        val ranked = debts
            .filter { it.priorityRank > 0 }
            .sortedWith(
                compareBy<DebtEntity> { it.priorityRank }
                    .thenBy { it.id }
                    .thenBy { it.name.lowercase() }
            )
        val updates = mutableListOf<DebtEntity>()
        ranked.forEachIndexed { idx, debt ->
            val targetRank = idx + 1
            if (debt.priorityRank != targetRank) {
                updates.add(debt.copy(priorityRank = targetRank))
            }
        }
        debts.filter { it.priorityRank < 0 }.forEach { debt ->
            updates.add(debt.copy(priorityRank = 0))
        }
        return updates
    }

    /**
     * Applies [normalizeRankUpdates] and returns the complete list with normalized ranks.
     */
    fun normalizeRanks(debts: List<DebtEntity>): List<DebtEntity> {
        val updateMap = normalizeRankUpdates(debts).associateBy { it.id }
        return debts.map { updateMap[it.id] ?: it }
    }

    /**
     * Toggles priority status on [targetDebtId]:
     * - If currently unprioritized (`priorityRank == 0`), assigns the next sequential rank (`maxRank + 1`),
     *   so the first marked debt becomes `#1`, the second `#2`, and so on.
     * - If already prioritized (`priorityRank > 0`), resets to `0` and compacts higher ranks down (`#2 -> #1`).
     *
     * Returns only the debts whose `priorityRank` changed.
     */
    fun togglePriorityUpdates(debts: List<DebtEntity>, targetDebtId: Long): List<DebtEntity> {
        val normalized = normalizeRanks(debts)
        val target = normalized.find { it.id == targetDebtId } ?: return emptyList()
        val updatedAll = if (target.priorityRank > 0) {
            val removedRank = target.priorityRank
            normalized.map { debt ->
                when {
                    debt.id == targetDebtId -> debt.copy(priorityRank = 0)
                    debt.priorityRank > removedRank -> debt.copy(priorityRank = debt.priorityRank - 1)
                    else -> debt
                }
            }
        } else {
            val nextRank = (normalized.maxOfOrNull { it.priorityRank } ?: 0) + 1
            normalized.map { debt ->
                if (debt.id == targetDebtId) debt.copy(priorityRank = nextRank) else debt
            }
        }
        val originalById = debts.associateBy { it.id }
        return updatedAll.filter { originalById[it.id]?.priorityRank != it.priorityRank }
    }

    /**
     * Moves a prioritized debt one position up ([moveUp] = true, e.g. `#2 -> #1`) or
     * down ([moveUp] = false, e.g. `#1 -> #2`), swapping with the adjacent ranked debt.
     * Returns only the debts whose `priorityRank` changed (empty if already at boundary or unprioritized).
     */
    fun movePriorityUpdates(
        debts: List<DebtEntity>,
        targetDebtId: Long,
        moveUp: Boolean
    ): List<DebtEntity> {
        val normalized = normalizeRanks(debts)
        val target = normalized.find { it.id == targetDebtId } ?: return emptyList()
        if (target.priorityRank <= 0) return emptyList()

        val rankedCount = normalized.count { it.priorityRank > 0 }
        val desiredRank = if (moveUp) target.priorityRank - 1 else target.priorityRank + 1
        if (desiredRank !in 1..rankedCount) return emptyList()

        val swapPeer = normalized.find { it.priorityRank == desiredRank } ?: return emptyList()
        val originalById = debts.associateBy { it.id }
        val updatedAll = normalized.map { debt ->
            when (debt.id) {
                target.id -> debt.copy(priorityRank = desiredRank)
                swapPeer.id -> debt.copy(priorityRank = target.priorityRank)
                else -> debt
            }
        }
        return updatedAll.filter { originalById[it.id]?.priorityRank != it.priorityRank }
    }

    /**
     * Returns the next sequential rank for a newly prioritized debt given existing [debts].
     */
    fun nextPriorityRank(debts: List<DebtEntity>): Int =
        (debts.filter { it.priorityRank > 0 }.maxOfOrNull { it.priorityRank } ?: 0) + 1
}
