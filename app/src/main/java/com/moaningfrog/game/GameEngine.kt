package com.moaningfrog.game

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/**
 * Pure game simulation: no Android imports, so it runs in JVM unit tests.
 *
 * Call [step] with a fixed time step. Input per step:
 * - `kick`: a swim kick with this strength (1.0..1.5) happened, or null.
 * - `hold`: 0..1, how strongly a sound is being held above the threshold (0 = none).
 */
class GameEngine(
    worldWidth: Float,
    val config: GameConfig = GameConfig(),
    seed: Long = System.nanoTime(),
    /** Debug: start at a higher level. Runs that use it should not be submitted. */
    val startLevel: Int = 1,
    /**
     * Practice pond for the tutorial: no obstacles, and the bed is a soft floor the tadpole
     * bounces off instead of dying on. Practice runs are never scored or submitted.
     */
    val practice: Boolean = false,
) {
    val state = GameState(worldWidth, config.worldHeight)

    private val rng = Random(seed)
    private val fxRng = Random(seed xor 0x5DEECE66DL)
    private val events = ArrayList<GameEvent>(4)
    private var nextObstacleId = 0
    private var distanceSinceSpawn = 0f
    private var bubbleTimer = 0f

    private val bedTop get() = config.worldHeight - config.bedHeight
    private val readyY get() = config.worldHeight * 0.42f

    init {
        reset()
    }

    fun reset() {
        state.phase = Phase.Ready
        state.tadpole = Tadpole(x = state.worldWidth * config.tadpoleXFraction, y = readyY)
        state.obstacles.clear()
        state.score = 0
        state.level = startLevel
        state.speed = DifficultyCurve.speed(startLevel, config)
        state.timeInPhase = 0f
        distanceSinceSpawn = 0f
    }

    /**
     * Advances the simulation by [dt] seconds. Returns the events of this step.
     * The returned list is reused: read it before calling [step] again.
     */
    fun step(dt: Float, kick: Float?, hold: Float): List<GameEvent> {
        events.clear()
        state.clock += dt
        state.timeInPhase += dt
        when (state.phase) {
            Phase.Ready -> stepReady(dt, kick)
            Phase.Playing -> stepPlaying(dt, kick, hold)
            Phase.Dead -> stepDead(dt, kick)
        }
        animateTail(dt, if (state.phase == Phase.Playing) hold else 0f)
        stepBubbles(dt)
        return events
    }

    private fun stepReady(dt: Float, kick: Float?) {
        val t = state.tadpole
        // Idle bob in place, scrolling slowly so the pond looks alive.
        t.y = readyY + sin(state.clock * 3f) * 12f
        t.vy = 0f
        t.tilt = sin(state.clock * 3f + 1f) * 6f
        state.distance += config.baseSpeed * 0.3f * dt
        if (kick != null) {
            state.phase = Phase.Playing
            state.timeInPhase = 0f
            if (!practice) spawnObstacle(x = state.worldWidth + 40f, previousCenter = null)
            events += GameEvent.Started
            applyKick(kick)
        }
    }

    private fun stepPlaying(dt: Float, kick: Float?, hold: Float) {
        val t = state.tadpole
        if (kick != null) applyKick(kick)

        // Vertical physics: sink gravity, held-sound lift, water drag.
        val lift = config.sinkGravity * config.holdLiftFraction * hold.coerceIn(0f, 1f)
        t.vy += (config.sinkGravity - lift) * dt
        t.vy -= t.vy * config.drag * dt
        t.vy = t.vy.coerceIn(-config.maxRiseSpeed, config.maxSinkSpeed)
        t.y += t.vy * dt
        t.holdLevel = hold

        // The surface is a soft ceiling: the tadpole bumps it, it does not die.
        if (t.y - config.tadpoleRadius < 0f) {
            t.y = config.tadpoleRadius
            if (t.vy < 0f) t.vy = 0f
        }
        // Practice: the bed is a soft floor. Rest just above it with a small bounce.
        if (practice && t.y + config.tadpoleRadius * config.hitboxScale >= bedTop - 1f) {
            t.y = bedTop - 1f - config.tadpoleRadius * config.hitboxScale
            if (t.vy > 0f) t.vy = -t.vy * 0.25f
        }

        val targetTilt = (t.vy / config.maxSinkSpeed * 55f).coerceIn(-25f, 55f)
        t.tilt += (targetTilt - t.tilt) * min(1f, dt * 10f)

        // Scroll speed eases toward the current level's speed.
        val target = DifficultyCurve.speed(state.level, config)
        state.speed += (target - state.speed) * (1f - exp(-dt / config.speedEaseSeconds))
        val dx = state.speed * dt
        state.distance += dx
        distanceSinceSpawn += dx

        for (o in state.obstacles) o.x -= dx
        state.obstacles.removeAll { it.x + config.obstacleWidth < -40f }

        val spacing = DifficultyCurve.spacing(state.level, config)
        if (!practice && distanceSinceSpawn >= spacing) {
            val last = state.obstacles.lastOrNull()
            val spawnX = (last?.x ?: state.worldWidth) + spacing
            spawnObstacle(x = max(spawnX, state.worldWidth + 40f), previousCenter = last?.gapCenter)
        }

        // Scoring: +1 when the obstacle's center passes the tadpole.
        for (o in state.obstacles) {
            if (!o.passed && o.x + config.obstacleWidth / 2f < t.x) {
                o.passed = true
                state.score++
                events += GameEvent.Scored(state.score)
                val newLevel = DifficultyCurve.level(state.score, startLevel)
                if (newLevel > state.level) {
                    state.level = newLevel
                    events += GameEvent.LevelUp(newLevel)
                }
            }
        }

        if (!practice && collides()) die()
    }

    private fun stepDead(dt: Float, kick: Float?) {
        val t = state.tadpole
        // The world freezes; the tadpole drifts down to the bed.
        if (t.y + config.tadpoleRadius < bedTop) {
            t.vy = min(t.vy + config.sinkGravity * 0.5f * dt, 300f)
            t.y = min(t.y + t.vy * dt, bedTop - config.tadpoleRadius)
        }
        t.tilt += (90f - t.tilt) * min(1f, dt * 3f)
        if (kick != null && state.timeInPhase >= config.retryDelaySeconds) {
            reset()
            events += GameEvent.Restarted
        }
    }

    private fun applyKick(strength: Float) {
        val t = state.tadpole
        val s = strength.coerceIn(1f, 1.5f)
        t.vy = -config.kickImpulse * s
        t.tailEnergy = 1f
        events += GameEvent.Kicked(s)
        // A little puff of bubbles behind the tail.
        repeat(4) {
            addBubble(
                x = t.x - config.tadpoleRadius * (1.5f + fxRng.nextFloat()),
                y = t.y + (fxRng.nextFloat() - 0.5f) * config.tadpoleRadius,
                radius = 3f + fxRng.nextFloat() * 5f,
            )
        }
    }

    private fun die() {
        state.phase = Phase.Dead
        state.timeInPhase = 0f
        state.tadpole.vy = 0f
        events += GameEvent.Died(state.score, state.level)
    }

    /** Circle-vs-rectangle tests against the bed and each obstacle column. */
    internal fun collides(): Boolean {
        val t = state.tadpole
        val r = config.tadpoleRadius * config.hitboxScale
        if (t.y + r >= bedTop) return true
        for (o in state.obstacles) {
            val left = o.x
            val right = o.x + config.obstacleWidth
            if (t.x + r < left || t.x - r > right) continue
            if (circleHitsRect(t.x, t.y, r, left, -1000f, right, o.gapTop)) return true
            if (circleHitsRect(t.x, t.y, r, left, o.gapBottom, right, bedTop + 1000f)) return true
        }
        return false
    }

    private fun circleHitsRect(cx: Float, cy: Float, r: Float, l: Float, t: Float, rt: Float, b: Float): Boolean {
        val nx = cx.coerceIn(l, rt)
        val ny = cy.coerceIn(t, b)
        val dx = cx - nx
        val dy = cy - ny
        return dx * dx + dy * dy < r * r
    }

    private fun spawnObstacle(x: Float, previousCenter: Float?) {
        val h = config.worldHeight
        val gap = DifficultyCurve.gapFraction(state.level) * h
        val minCenter = config.gapMargin + gap / 2f
        val maxCenter = bedTop - config.gapMargin - gap / 2f
        val center = if (previousCenter == null) {
            // The first gap sits near the middle, so the opening is easy.
            (h * 0.45f + (rng.nextFloat() - 0.5f) * h * 0.1f)
        } else {
            val swing = DifficultyCurve.swingFraction(state.level) * h
            previousCenter + (rng.nextFloat() * 2f - 1f) * swing
        }.coerceIn(minCenter, maxCenter)
        state.obstacles += Obstacle(
            id = nextObstacleId++,
            x = x,
            gapCenter = center,
            gapHeight = gap,
            topStyle = if (rng.nextBoolean()) TopStyle.Reed else TopStyle.Root,
            bottomStyle = if (rng.nextBoolean()) BottomStyle.Rock else BottomStyle.Weed,
        )
        distanceSinceSpawn = 0f
    }

    private fun animateTail(dt: Float, hold: Float) {
        val t = state.tadpole
        val dead = state.phase == Phase.Dead
        val speed = if (dead) 1.5f else 6f + 14f * t.tailEnergy + 8f * hold
        t.tailPhase += dt * speed
        t.tailEnergy *= exp(-dt * 2.5f)
        if (abs(t.tailPhase) > 1000f) t.tailPhase %= (2f * Math.PI.toFloat())
    }

    private fun stepBubbles(dt: Float) {
        // Ambient bubbles rising from the pond bed.
        bubbleTimer -= dt
        if (bubbleTimer <= 0f) {
            bubbleTimer = 0.25f + fxRng.nextFloat() * 0.5f
            addBubble(
                x = fxRng.nextFloat() * state.worldWidth,
                y = bedTop,
                radius = 2f + fxRng.nextFloat() * 6f,
            )
        }
        val drift = if (state.phase == Phase.Playing) state.speed * 0.5f else config.baseSpeed * 0.15f
        val it = state.bubbles.iterator()
        while (it.hasNext()) {
            val b = it.next()
            b.y -= b.riseSpeed * dt
            b.wobble += dt * 4f
            b.x -= drift * dt
            if (b.y < -10f || b.x < -20f) it.remove()
        }
    }

    private fun addBubble(x: Float, y: Float, radius: Float) {
        if (state.bubbles.size >= config.maxBubbles) return
        state.bubbles += Bubble(x, y, radius, riseSpeed = 40f + fxRng.nextFloat() * 60f, wobble = fxRng.nextFloat() * 6f)
    }
}
