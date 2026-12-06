package com.moaningfrog.game

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GameEngineTest {
    private val config = GameConfig()
    private val dt = config.stepSeconds

    private fun engine(seed: Long = 42L, startLevel: Int = 1) =
        GameEngine(worldWidth = 540f, config = config, seed = seed, startLevel = startLevel)

    private fun GameEngine.run(seconds: Float, kick: Float? = null, hold: Float = 0f): List<GameEvent> {
        val all = ArrayList<GameEvent>()
        var t = 0f
        while (t < seconds) {
            all += step(dt, kick, hold)
            t += dt
        }
        return all
    }

    /** Keeps the tadpole in the middle of the nearest gap, so it never hits anything. */
    private fun GameEngine.autopilot(steps: Int): List<GameEvent> {
        val all = ArrayList<GameEvent>()
        repeat(steps) {
            val t = state.tadpole
            val next = state.obstacles.firstOrNull { it.x + config.obstacleWidth > t.x - config.tadpoleRadius }
            if (next != null) t.y = next.gapCenter
            t.vy = 0f
            all += step(dt, null, 0f)
        }
        return all
    }

    @Test
    fun readyUntilFirstKick() {
        val e = engine()
        e.run(1f)
        assertEquals(Phase.Ready, e.state.phase)
        assertTrue(e.state.obstacles.isEmpty())
    }

    @Test
    fun kickStartsTheGameAndSetsUpwardVelocity() {
        val e = engine()
        val events = e.step(dt, 1f, 0f).toList()
        assertEquals(Phase.Playing, e.state.phase)
        assertTrue(events.contains(GameEvent.Started))
        assertTrue(events.any { it is GameEvent.Kicked })
        // vy was set to -impulse, then one step of gravity and drag applied.
        assertEquals(-config.kickImpulse, e.state.tadpole.vy, config.sinkGravity * dt + config.kickImpulse * config.drag * dt + 1f)
        assertEquals(1, e.state.obstacles.size)
    }

    @Test
    fun strongerSoundKicksHarderButIsCapped() {
        val soft = engine().also { it.step(dt, 1f, 0f) }.state.tadpole.vy
        val loud = engine().also { it.step(dt, 1.5f, 0f) }.state.tadpole.vy
        val tooLoud = engine().also { it.step(dt, 9f, 0f) }.state.tadpole.vy
        assertTrue(loud < soft)
        assertEquals(loud, tooLoud, 0.001f)
    }

    @Test
    fun gravityMakesTheTadpoleSink() {
        val e = engine()
        e.step(dt, 1f, 0f)
        val y0 = e.state.tadpole.y
        // Long enough for the floaty pond gravity to bring a kicked tadpole back below its start.
        e.run(1.2f)
        assertTrue("vy should be downward", e.state.tadpole.vy > 0f)
        assertTrue("tadpole should have sunk below its start", e.state.tadpole.y > y0)
    }

    @Test
    fun holdingASoundSlowsTheSinkButDoesNotCancelIt() {
        val free = engine().also { it.step(dt, 1f, 0f); it.run(1f) }.state.tadpole.vy
        val held = engine().also { it.step(dt, 1f, 0f); it.run(1f, hold = 1f) }.state.tadpole.vy
        assertTrue(held < free)
        assertTrue("hold must not fully cancel gravity", held > 0f)
    }

    @Test
    fun surfaceIsASoftCeiling() {
        val e = engine()
        e.step(dt, 1f, 0f)
        repeat(240) { e.step(dt, if (it % 10 == 0) 1.5f else null, 1f) }
        assertTrue(e.state.tadpole.y >= config.tadpoleRadius - 0.01f)
    }

    @Test
    fun sinkingToTheBedEndsTheRun() {
        val e = engine()
        e.step(dt, 1f, 0f)
        val events = e.run(5f)
        assertEquals(Phase.Dead, e.state.phase)
        assertEquals(1, events.count { it is GameEvent.Died })
    }

    @Test
    fun hittingAnObstacleEndsTheRun() {
        val e = engine()
        e.step(dt, 1f, 0f)
        var died = false
        repeat(120 * 10) {
            if (died) return@repeat
            // Hold the tadpole far above the first gap.
            val o = e.state.obstacles.first()
            e.state.tadpole.y = (o.gapTop - 100f).coerceAtLeast(config.tadpoleRadius + 1f)
            e.state.tadpole.vy = 0f
            died = e.step(dt, null, 0f).any { it is GameEvent.Died }
        }
        assertTrue(died)
        assertEquals(0, e.state.score)
    }

    @Test
    fun passingObstaclesScoresAndLevelsUpEveryTen() {
        val e = engine()
        e.step(dt, 1f, 0f)
        val events = e.autopilot(120 * 120)
        assertEquals(Phase.Playing, e.state.phase)
        assertTrue("expected at least 20 obstacles, got ${e.state.score}", e.state.score >= 20)
        val levelUps = events.filterIsInstance<GameEvent.LevelUp>().map { it.level }
        assertEquals(listOf(2, 3), levelUps.take(2))
        assertEquals(DifficultyCurve.level(e.state.score), e.state.level)
    }

    @Test
    fun scrollSpeedRisesWithLevel() {
        val e = engine()
        e.step(dt, 1f, 0f)
        e.autopilot(120 * 3)
        val early = e.state.speed
        while (e.state.level < 3) e.autopilot(120)
        e.autopilot(120 * 3)
        assertTrue(e.state.speed > early * 1.2f)
    }

    @Test
    fun debugStartLevelBeginsFaster() {
        val e = engine(startLevel = 5)
        assertEquals(5, e.state.level)
        assertEquals(DifficultyCurve.speed(5, config), e.state.speed, 0.01f)
    }

    @Test
    fun retryNeedsADelayAfterDeath() {
        val e2 = engine()
        e2.step(dt, 1f, 0f)
        while (e2.state.phase != Phase.Dead) e2.step(dt, null, 0f)
        e2.step(dt, 1f, 0f)
        assertEquals("kick right after death must not restart", Phase.Dead, e2.state.phase)
        e2.run(config.retryDelaySeconds)
        val ev = e2.step(dt, 1f, 0f).toList()
        assertEquals(Phase.Ready, e2.state.phase)
        assertTrue(ev.contains(GameEvent.Restarted))
        assertEquals(0, e2.state.score)
    }

    @Test
    fun gapsStayInsideThePond() {
        val e = engine(seed = 7L, startLevel = 20)
        e.step(dt, 1f, 0f)
        repeat(120 * 60) {
            e.autopilot(1)
            for (o in e.state.obstacles) {
                assertTrue(o.gapTop >= config.gapMargin - 0.01f)
                assertTrue(o.gapBottom <= config.worldHeight - config.bedHeight - config.gapMargin + 0.01f)
            }
        }
    }
}
