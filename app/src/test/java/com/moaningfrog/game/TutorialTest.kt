package com.moaningfrog.game

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TutorialTest {
    private val dt = 1f / 60f

    private fun TutorialProgress.frames(seconds: Float, kicked: Boolean = false, hold: Float = 0f) {
        var t = 0f
        while (t < seconds) {
            update(dt, kicked, hold)
            t += dt
        }
    }

    @Test
    fun lessonsRunInOrder() {
        val p = TutorialProgress()
        assertEquals(TutorialStep.Kick, p.step)
        repeat(2) { assertFalse(p.update(dt, kicked = true, hold = 0f)) }
        assertTrue(p.update(dt, kicked = true, hold = 0f))
        assertEquals(TutorialStep.Hold, p.step)

        p.frames(1.6f, hold = 0.6f)
        assertEquals(TutorialStep.Sink, p.step)

        p.frames(1.3f)
        assertEquals(TutorialStep.Done, p.step)
        assertEquals(1f, p.stepProgress, 0f)
    }

    @Test
    fun holdTimeAddsUpAcrossSeveralSounds() {
        val p = TutorialProgress()
        repeat(3) { p.update(dt, kicked = true, hold = 0f) }
        p.frames(0.8f, hold = 0.5f)
        p.frames(0.5f) // a pause doesn't lose progress
        assertEquals(TutorialStep.Hold, p.step)
        p.frames(0.8f, hold = 0.5f)
        assertEquals(TutorialStep.Sink, p.step)
    }

    @Test
    fun anySoundRestartsTheQuietCount() {
        val p = TutorialProgress()
        repeat(3) { p.update(dt, kicked = true, hold = 0f) }
        p.frames(1.6f, hold = 0.6f)
        p.frames(1.0f)
        p.update(dt, kicked = true, hold = 0f) // spoke too soon
        p.frames(1.0f)
        assertEquals(TutorialStep.Sink, p.step)
        p.frames(0.3f)
        assertEquals(TutorialStep.Done, p.step)
    }

    @Test
    fun resetStartsOver() {
        val p = TutorialProgress()
        repeat(3) { p.update(dt, kicked = true, hold = 0f) }
        p.reset()
        assertEquals(TutorialStep.Kick, p.step)
        assertEquals(0, p.kicks)
    }

    // --- Practice pond (GameEngine practice mode)

    private val config = GameConfig()

    @Test
    fun practicePondHasNoObstaclesAndTheBedDoesNotKill() {
        val e = GameEngine(worldWidth = 540f, config = config, seed = 3L, practice = true)
        e.step(config.stepSeconds, 1f, 0f)
        assertEquals(Phase.Playing, e.state.phase)
        val events = ArrayList<GameEvent>()
        repeat(120 * 10) { events += e.step(config.stepSeconds, null, 0f) } // 10 s of silence
        assertTrue(e.state.obstacles.isEmpty())
        assertEquals(Phase.Playing, e.state.phase)
        assertTrue(events.none { it is GameEvent.Died })
        // It rests just above the bed.
        val bedTop = config.worldHeight - config.bedHeight
        assertTrue(e.state.tadpole.y < bedTop)
        assertTrue(e.state.tadpole.y > bedTop - config.tadpoleRadius * 2)
    }

    @Test
    fun practiceTadpoleCanKickOffTheBed() {
        val e = GameEngine(worldWidth = 540f, config = config, seed = 3L, practice = true)
        e.step(config.stepSeconds, 1f, 0f)
        repeat(120 * 6) { e.step(config.stepSeconds, null, 0f) }
        val resting = e.state.tadpole.y
        e.step(config.stepSeconds, 1f, 0f)
        repeat(30) { e.step(config.stepSeconds, null, 0f) }
        assertTrue(e.state.tadpole.y < resting - 20f)
    }
}
