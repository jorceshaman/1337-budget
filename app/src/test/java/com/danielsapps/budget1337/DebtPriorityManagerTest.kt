package com.danielsapps.budget1337

import com.danielsapps.budget1337.data.local.DebtEntity
import com.danielsapps.budget1337.domain.DebtPriorityManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DebtPriorityManagerTest {

    private fun debt(
        id: Long,
        name: String,
        balanceCents: Long = 100_000L,
        priorityRank: Int = 0
    ) = TestFixtures.debt(
        id = id,
        name = name,
        originalBalanceCents = balanceCents,
        currentBalanceCents = balanceCents,
        aprBasisPoints = 1999,
        priorityRank = priorityRank
    )

    @Test
    fun togglePriorityUpdates_assignsSequentialRanksAndCompactsOnRemoval() {
        val d1 = debt(1L, "Card A")
        val d2 = debt(2L, "Card B")
        val d3 = debt(3L, "Card C")

        // First toggle assigns #1
        val afterFirst = applyUpdates(listOf(d1, d2, d3), DebtPriorityManager.togglePriorityUpdates(listOf(d1, d2, d3), 2L))
        assertEquals(0, afterFirst.first { it.id == 1L }.priorityRank)
        assertEquals(1, afterFirst.first { it.id == 2L }.priorityRank)
        assertEquals(0, afterFirst.first { it.id == 3L }.priorityRank)

        // Second toggle assigns #2
        val afterSecond = applyUpdates(afterFirst, DebtPriorityManager.togglePriorityUpdates(afterFirst, 3L))
        assertEquals(1, afterSecond.first { it.id == 2L }.priorityRank)
        assertEquals(2, afterSecond.first { it.id == 3L }.priorityRank)

        // Third toggle assigns #3
        val afterThird = applyUpdates(afterSecond, DebtPriorityManager.togglePriorityUpdates(afterSecond, 1L))
        assertEquals(3, afterThird.first { it.id == 1L }.priorityRank)

        // Removing #1 compacts #2 -> #1 and #3 -> #2
        val removalUpdates = DebtPriorityManager.togglePriorityUpdates(afterThird, 2L)
        val afterRemove = applyUpdates(afterThird, removalUpdates)
        assertEquals(0, afterRemove.first { it.id == 2L }.priorityRank)
        assertEquals(1, afterRemove.first { it.id == 3L }.priorityRank)
        assertEquals(2, afterRemove.first { it.id == 1L }.priorityRank)
    }

    @Test
    fun movePriorityUpdates_swapsAdjacentRanksAndRespectsBounds() {
        val initial = listOf(
            debt(1L, "Card A", priorityRank = 1),
            debt(2L, "Card B", priorityRank = 2),
            debt(3L, "Card C", priorityRank = 3),
            debt(4L, "Unranked", priorityRank = 0)
        )

        // Moving #1 up or #3 down or unranked produces no updates
        assertTrue(DebtPriorityManager.movePriorityUpdates(initial, 1L, moveUp = true).isEmpty())
        assertTrue(DebtPriorityManager.movePriorityUpdates(initial, 3L, moveUp = false).isEmpty())
        assertTrue(DebtPriorityManager.movePriorityUpdates(initial, 4L, moveUp = true).isEmpty())

        // Move #2 up -> swaps with #1
        val movedUp = applyUpdates(initial, DebtPriorityManager.movePriorityUpdates(initial, 2L, moveUp = true))
        assertEquals(2, movedUp.first { it.id == 1L }.priorityRank)
        assertEquals(1, movedUp.first { it.id == 2L }.priorityRank)
        assertEquals(3, movedUp.first { it.id == 3L }.priorityRank)

        // Move #2 (now rank 1) down -> swaps back with #1 (now rank 2)
        val movedDown = applyUpdates(movedUp, DebtPriorityManager.movePriorityUpdates(movedUp, 2L, moveUp = false))
        assertEquals(1, movedDown.first { it.id == 1L }.priorityRank)
        assertEquals(2, movedDown.first { it.id == 2L }.priorityRank)
    }

    @Test
    fun displayComparator_pinsPrioritizedDebtsInRankOrderThenBalance() {
        val list = listOf(
            debt(1L, "Huge Loan", balanceCents = 2_000_000L, priorityRank = 0),
            debt(2L, "Small Priority 2", balanceCents = 50_000L, priorityRank = 2),
            debt(3L, "Tiny Priority 1", balanceCents = 25_000L, priorityRank = 1),
            debt(4L, "Medium Card", balanceCents = 400_000L, priorityRank = 0)
        )
        val sorted = list.sortedWith(DebtPriorityManager.displayComparator)
        assertEquals(listOf(3L, 2L, 1L, 4L), sorted.map { it.id })
    }

    @Test
    fun normalizeRanks_deduplicatesAndClosesGapsAndClampsNegatives() {
        val messy = listOf(
            debt(1L, "Neg", priorityRank = -3),
            debt(2L, "Gap5", priorityRank = 5),
            debt(3L, "Dup2A", priorityRank = 2),
            debt(4L, "Dup2B", priorityRank = 2),
            debt(5L, "Zero", priorityRank = 0)
        )
        val normalized = DebtPriorityManager.normalizeRanks(messy)
        assertEquals(0, normalized.first { it.id == 1L }.priorityRank)
        assertEquals(1, normalized.first { it.id == 3L }.priorityRank)
        assertEquals(2, normalized.first { it.id == 4L }.priorityRank)
        assertEquals(3, normalized.first { it.id == 2L }.priorityRank)
        assertEquals(0, normalized.first { it.id == 5L }.priorityRank)
    }

    @Test
    fun nextPriorityRank_returnsMaxPlusOne() {
        assertEquals(1, DebtPriorityManager.nextPriorityRank(emptyList()))
        assertEquals(1, DebtPriorityManager.nextPriorityRank(listOf(debt(1L, "A", priorityRank = 0))))
        assertEquals(
            3,
            DebtPriorityManager.nextPriorityRank(
                listOf(debt(1L, "A", priorityRank = 1), debt(2L, "B", priorityRank = 2))
            )
        )
    }

    private fun applyUpdates(all: List<DebtEntity>, updates: List<DebtEntity>): List<DebtEntity> {
        val map = updates.associateBy { it.id }
        return all.map { map[it.id] ?: it }
    }
}
