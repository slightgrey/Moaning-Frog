package com.moaningfrog.game

/**
 * Tunable constants, in world units. The world is [worldHeight] units tall; its width
 * comes from the screen's aspect ratio, so the game plays the same on every phone.
 * Speeds are units per second, accelerations are units per second squared.
 */
data class GameConfig(
    val worldHeight: Float = 1000f,
    /** Height of the sandy pond bed at the bottom. Touching it ends the run. */
    val bedHeight: Float = 70f,
    val tadpoleXFraction: Float = 0.28f,
    val tadpoleRadius: Float = 26f,
    /** Collision uses a slightly smaller circle than the drawn head, to feel fair. */
    val hitboxScale: Float = 0.82f,

    /** "Sink" gravity: lighter than air, the pond feels floaty. */
    val sinkGravity: Float = 1100f,
    /** Linear water drag on vertical speed, per second. */
    val drag: Float = 0.9f,
    val maxSinkSpeed: Float = 550f,
    val maxRiseSpeed: Float = 900f,
    /** A swim kick sets vy to -kickImpulse * strength (strength is 1.0..1.5). Lowered with gravity so a kick rises about as high as before. */
    val kickImpulse: Float = 440f,
    /** Holding a sound adds upward acceleration of this fraction of gravity. */
    val holdLiftFraction: Float = 0.35f,

    val obstacleWidth: Float = 96f,
    /** Margin between a gap and the surface or the bed. */
    val gapMargin: Float = 40f,
    /** Scroll speed at level 1. */
    val baseSpeed: Float = 230f,
    /** Horizontal distance between obstacles at low speed. */
    val baseSpacing: Float = 340f,
    /** Time constant for easing the scroll speed toward a new level's speed. */
    val speedEaseSeconds: Float = 0.5f,

    /** Fixed physics step. */
    val stepSeconds: Float = 1f / 120f,
    /** After dying, a voice kick restarts only after this delay. */
    val retryDelaySeconds: Float = 1f,
    val maxBubbles: Int = 60,
)
