package com.moaningfrog.game

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SkinsTest {
    @Test
    fun classicIsAlwaysUnlocked() {
        assertEquals(listOf(Skin.Classic), Skin.unlocked(0))
    }

    @Test
    fun unlocksFollowTheBestScore() {
        assertEquals(listOf(Skin.Classic), Skin.unlocked(9))
        assertEquals(listOf(Skin.Classic, Skin.Leaf), Skin.unlocked(10))
        assertEquals(Skin.entries.toList(), Skin.unlocked(200))
    }

    @Test
    fun newBestReportsJustTheSkinsItUnlocked() {
        assertEquals(listOf(Skin.Leaf, Skin.Koi), Skin.newlyUnlocked(previousBest = 8, newBest = 30))
        assertTrue(Skin.newlyUnlocked(previousBest = 30, newBest = 40).isEmpty())
    }

    @Test
    fun nextLockedSkinIsTheNextGoal() {
        assertEquals(Skin.Leaf, Skin.nextLocked(8))
        assertEquals(Skin.Golden, Skin.nextLocked(25))
        assertNull(Skin.nextLocked(500))
    }

    @Test
    fun unknownIdsFallBackToClassic() {
        assertEquals(Skin.Classic, Skin.byId(null))
        assertEquals(Skin.Classic, Skin.byId("nope"))
        assertEquals(Skin.Koi, Skin.byId("koi"))
    }

    @Test
    fun idsAreShortUniqueAndOrderedByUnlock() {
        // Ids go to the leaderboard, whose rules allow at most 16 characters.
        assertTrue(Skin.entries.all { it.id.length in 1..16 })
        assertEquals(Skin.entries.size, Skin.entries.map { it.id }.toSet().size)
        assertEquals(Skin.entries.sortedBy { it.unlockAt }, Skin.entries.toList())
    }
}
