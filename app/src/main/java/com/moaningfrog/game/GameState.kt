package com.moaningfrog.game

enum class Phase { Ready, Playing, Dead }

enum class TopStyle { Reed, Root }
enum class BottomStyle { Rock, Weed }

class Tadpole(
    var x: Float,
    var y: Float,
    var vy: Float = 0f,
    /** Body tilt in degrees: negative = nose up. */
    var tilt: Float = 0f,
    var tailPhase: Float = 0f,
    /** 0..1, jumps to 1 on a kick and decays; drives the tail wiggle. */
    var tailEnergy: Float = 0f,
    /** 0..1, current held-sound lift; also wiggles the tail. */
    var holdLevel: Float = 0f,
)

class Obstacle(
    val id: Int,
    var x: Float,
    val gapCenter: Float,
    val gapHeight: Float,
    val topStyle: TopStyle,
    val bottomStyle: BottomStyle,
    var passed: Boolean = false,
) {
    val gapTop: Float get() = gapCenter - gapHeight / 2f
    val gapBottom: Float get() = gapCenter + gapHeight / 2f
}

class Bubble(var x: Float, var y: Float, val radius: Float, val riseSpeed: Float, var wobble: Float)

class GameState(
    val worldWidth: Float,
    val worldHeight: Float,
) {
    var phase: Phase = Phase.Ready
    lateinit var tadpole: Tadpole
    val obstacles = ArrayList<Obstacle>()
    val bubbles = ArrayList<Bubble>()
    var score: Int = 0
    var level: Int = 1
    /** Current scroll speed, eased toward the level's target speed. */
    var speed: Float = 0f
    /** Total distance scrolled, used for parallax. */
    var distance: Float = 0f
    /** Seconds spent in the current phase. */
    var timeInPhase: Float = 0f
    /** Seconds since the game was created; drives idle animations. */
    var clock: Float = 0f
}

sealed interface GameEvent {
    data object Started : GameEvent
    data class Kicked(val strength: Float) : GameEvent
    data class Scored(val score: Int) : GameEvent
    data class LevelUp(val level: Int) : GameEvent
    data class Died(val score: Int, val level: Int) : GameEvent
    data object Restarted : GameEvent
}
