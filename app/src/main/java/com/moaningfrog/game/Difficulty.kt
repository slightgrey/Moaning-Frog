package com.moaningfrog.game

import kotlin.math.max
import kotlin.math.min

/**
 * The longer a run lasts, the higher the level and the faster the pond scrolls.
 * Only the world gets faster: the tadpole's sinking and kicking never change, so
 * the controls feel the same at every level.
 */
object DifficultyCurve {
    const val OBSTACLES_PER_LEVEL = 10
    const val SPEED_STEP = 0.12f
    const val MAX_SPEED_MULTIPLIER = 2.5f
    const val START_GAP_FRACTION = 0.30f
    const val GAP_STEP = 0.015f
    const val MIN_GAP_FRACTION = 0.20f
    const val START_SWING_FRACTION = 0.15f
    const val SWING_STEP = 0.03f
    const val MAX_SWING_FRACTION = 0.30f
    /** A voice player always gets at least this long between two obstacles. */
    const val MIN_SECONDS_BETWEEN_OBSTACLES = 1.1f

    fun level(score: Int, startLevel: Int = 1): Int = startLevel + score / OBSTACLES_PER_LEVEL

    fun speedMultiplier(level: Int): Float =
        min(1f + SPEED_STEP * (level - 1).coerceAtLeast(0), MAX_SPEED_MULTIPLIER)

    fun speed(level: Int, config: GameConfig): Float = config.baseSpeed * speedMultiplier(level)

    /** Gap height as a fraction of the world height. */
    fun gapFraction(level: Int): Float =
        max(START_GAP_FRACTION - GAP_STEP * (level - 1).coerceAtLeast(0), MIN_GAP_FRACTION)

    /** How far (as a fraction of world height) the gap center may move between obstacles. */
    fun swingFraction(level: Int): Float =
        min(START_SWING_FRACTION + SWING_STEP * (level - 1).coerceAtLeast(0), MAX_SWING_FRACTION)

    /** Spacing grows with speed, so the time between obstacles never drops below the minimum. */
    fun spacing(level: Int, config: GameConfig): Float =
        max(config.baseSpacing, speed(level, config) * MIN_SECONDS_BETWEEN_OBSTACLES)
}
