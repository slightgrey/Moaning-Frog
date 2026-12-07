package com.moaningfrog.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GroupBestsTest {
    private val week = 2971L

    @Test
    fun aFirstRunOnAGroupIsItsBestAndThisWeeksBest() {
        val r = GroupBests.record(emptyList(), "Q36JQ7", 12, 2, week)
        assertTrue(r.newBest)
        assertTrue(r.newWeekBest)
        assertEquals(GroupBest("Q36JQ7", 12, 2, 12, 2, week), r.bests.single())
    }

    @Test
    fun onlyABetterRunCounts() {
        val start = GroupBests.record(emptyList(), "Q36JQ7", 12, 2, week).bests
        val same = GroupBests.record(start, "Q36JQ7", 12, 2, week)
        assertFalse(same.newBest)
        assertFalse(same.newWeekBest)
        val lower = GroupBests.record(start, "Q36JQ7", 5, 1, week)
        assertFalse(lower.newBest)
        assertEquals(12, lower.bests.single().best)
    }

    @Test
    fun aNewWeekStartsFromZeroButTheAllTimeBestStays() {
        val start = GroupBests.record(emptyList(), "Q36JQ7", 30, 4, week).bests
        val r = GroupBests.record(start, "Q36JQ7", 8, 1, week + 1)
        assertFalse(r.newBest)
        assertTrue(r.newWeekBest)
        assertEquals(30, r.bests.single().best)
        assertEquals(8, r.bests.single().weekBestFor(week + 1))
        assertEquals(0, r.bests.single().weekBestFor(week + 2))
    }

    @Test
    fun aRunOnOneGroupLeavesTheOthersAlone() {
        var bests = GroupBests.record(emptyList(), "AAAAAA", 10, 1, week).bests
        bests = GroupBests.record(bests, "BBBBBB", 50, 5, week).bests
        assertEquals(10, bests.first { it.code == "AAAAAA" }.best)
        assertEquals(50, bests.first { it.code == "BBBBBB" }.best)
        assertEquals(listOf("BBBBBB"), GroupBests.remove(bests, "AAAAAA").map { it.code })
    }

    @Test
    fun debugRunsDontCountForTheWeek() {
        val r = GroupBests.record(emptyList(), "Q36JQ7", 40, 5, week = null)
        assertTrue(r.newBest)
        assertFalse(r.newWeekBest)
        assertEquals(0, r.bests.single().weekBestFor(week))
    }

    @Test
    fun theServersBestsRaiseButNeverLowerTheLocalOnes() {
        val start = GroupBests.record(emptyList(), "Q36JQ7", 20, 3, week).bests
        val raised = GroupBests.raise(start, "Q36JQ7", best = 999, level = 9, weekBest = 14, weekLevel = 2, week = week)
        assertEquals(999, raised.single().best)
        assertEquals(20, raised.single().weekBestFor(week)) // 14 is lower than this week's 20
        val fresh = GroupBests.raise(emptyList(), "FXA3GA", best = null, level = null, weekBest = null, weekLevel = null, week = week)
        assertEquals(GroupBest("FXA3GA"), fresh.single())
    }

    @Test
    fun bestsSurviveSavingAndLoading() {
        val bests = listOf(GroupBest("Q36JQ7", 20, 3, 14, 2, week), GroupBest("FXA3GA"))
        assertEquals(bests, GroupBests.decode(GroupBests.encode(bests)))
        assertEquals(emptyList<GroupBest>(), GroupBests.decode(null))
        assertEquals(emptyList<GroupBest>(), GroupBests.decode("garbage"))
    }
}
