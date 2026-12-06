package com.moaningfrog.game

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DifficultyTest {
    private val config = GameConfig()

    @Test
    fun levelGoesUpEveryTenObstacles() {
        assertEquals(1, DifficultyCurve.level(0))
        assertEquals(1, DifficultyCurve.level(9))
        assertEquals(2, DifficultyCurve.level(10))
        assertEquals(3, DifficultyCurve.level(25))
        assertEquals(7, DifficultyCurve.level(12, startLevel = 6))
    }

    @Test
    fun speedOnlyIncreasesAndIsCapped() {
        var previous = 0f
        for (level in 1..60) {
            val s = DifficultyCurve.speedMultiplier(level)
            assertTrue(s >= previous)
            assertTrue(s <= DifficultyCurve.MAX_SPEED_MULTIPLIER)
            previous = s
        }
        assertEquals(1f, DifficultyCurve.speedMultiplier(1), 0f)
        assertEquals(1.12f, DifficultyCurve.speedMultiplier(2), 0.0001f)
        assertEquals(DifficultyCurve.MAX_SPEED_MULTIPLIER, DifficultyCurve.speedMultiplier(60), 0f)
    }

    @Test
    fun gapNeverGoesBelowMinimum() {
        assertEquals(0.30f, DifficultyCurve.gapFraction(1), 0.0001f)
        for (level in 1..100) assertTrue(DifficultyCurve.gapFraction(level) >= DifficultyCurve.MIN_GAP_FRACTION)
    }

    @Test
    fun swingIsCapped() {
        for (level in 1..100) assertTrue(DifficultyCurve.swingFraction(level) <= DifficultyCurve.MAX_SWING_FRACTION)
    }

    @Test
    fun timeBetweenObstaclesNeverDropsBelowMinimum() {
        for (level in 1..100) {
            val seconds = DifficultyCurve.spacing(level, config) / DifficultyCurve.speed(level, config)
            assertTrue("level $level: $seconds s", seconds >= DifficultyCurve.MIN_SECONDS_BETWEEN_OBSTACLES - 0.0001f)
        }
    }
}
