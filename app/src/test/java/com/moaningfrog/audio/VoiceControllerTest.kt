package com.moaningfrog.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceControllerTest {
    private fun feed(vc: VoiceController, levels: List<Float>, stepMs: Long = 20L, muteUntil: Long = 0L): List<SwimInput> =
        levels.mapIndexed { i, l -> vc.update(l, nowMs = 1000L + i * stepMs, muteUntilMs = muteUntil) }

    @Test
    fun risingEdgeGivesOneKick() {
        val out = feed(VoiceController(threshold = 0.35f), listOf(0f, 0.1f, 0.6f, 0.6f, 0.6f, 0.1f))
        assertEquals(1, out.count { it.kick != null })
        assertNotNull(out[2].kick)
    }

    @Test
    fun louderSoundKicksHarder() {
        val soft = VoiceController(threshold = 0.35f).update(0.40f, 1000L).kick!!
        val loud = VoiceController(threshold = 0.35f).update(1.0f, 1000L).kick!!
        assertTrue(loud > soft)
        assertEquals(1.5f, loud, 0.0001f)
        assertTrue(soft >= 1f)
    }

    @Test
    fun hysteresisBlocksJitterAroundThreshold() {
        // Wobbling between 0.30 and 0.40 never drops below the 0.25 release point.
        val jitter = List(20) { if (it % 2 == 0) 0.40f else 0.30f }
        val out = feed(VoiceController(threshold = 0.35f), listOf(0f) + jitter)
        assertEquals(1, out.count { it.kick != null })
    }

    @Test
    fun refractoryBlocksDoubleKicks() {
        val vc = VoiceController(threshold = 0.35f, refractoryMs = 150L)
        assertNotNull(vc.update(0.6f, 1000L).kick)
        assertNull(vc.update(0.0f, 1020L).kick)   // re-armed...
        assertNull(vc.update(0.6f, 1040L).kick)   // ...but still inside 150 ms
        assertNull(vc.update(0.0f, 1200L).kick)
        assertNotNull(vc.update(0.6f, 1220L).kick)
    }

    @Test
    fun heldSoundGivesHoldButNoExtraKick() {
        val out = feed(VoiceController(threshold = 0.35f), listOf(0f) + List(30) { 0.7f })
        assertEquals(1, out.count { it.kick != null })
        assertTrue(out.drop(2).all { it.hold > 0f && it.kick == null })
        assertEquals(0f, out[1].hold, 0f) // the kick frame itself has no hold
    }

    @Test
    fun ownSoundEffectsDoNotTriggerKicks() {
        val vc = VoiceController(threshold = 0.35f)
        // SFX playing until t=1100: speaker bleed (0.5 < 0.35 + 0.30) is swallowed.
        val muted = feed(vc, listOf(0f, 0.5f, 0.5f), muteUntil = 1100L)
        assertTrue(muted.all { it.kick == null && it.hold == 0f })
        // Still loud after the window: no late kick from the same edge.
        assertNull(vc.update(0.5f, 1120L).kick)
        // A new, real sound after going quiet kicks normally.
        vc.update(0f, 1140L)
        assertNotNull(vc.update(0.5f, 1160L).kick)
    }

    @Test
    fun realShoutDuringSoundEffectStillKicks() {
        val vc = VoiceController(threshold = 0.35f)
        vc.update(0f, 1000L, muteUntilMs = 1200L)
        assertNotNull(vc.update(0.9f, 1020L, muteUntilMs = 1200L).kick)
    }

    @Test
    fun fastAhAhAhKicksEveryTimeEvenWithoutSilenceBetween() {
        // A loud room: between syllables the level only dips to 0.45, far above the 0.21 release.
        val vc = VoiceController(threshold = 0.31f)
        val out = feed(vc, listOf(0f, 0.8f, 0.6f, 0.45f, 0.8f, 0.6f, 0.45f, 0.8f), stepMs = 80L)
        assertEquals(3, out.count { it.kick != null })
    }

    @Test
    fun heldSoundWithNaturalWobbleDoesNotKickAgain() {
        val wobble = List(30) { if (it % 2 == 0) 0.74f else 0.64f }
        val out = feed(VoiceController(threshold = 0.31f), listOf(0f) + wobble, stepMs = 40L)
        assertEquals(1, out.count { it.kick != null })
    }

    /**
     * Mic readings recorded on a real phone while the level-up chime played through its own
     * speaker, in a room with a quiet ~120 Hz hum: (ms, loudness, voiced). The hum is still in the
     * pitch window for the chime's first loud reading (499 ms), then the chime itself is unvoiced.
     */
    private val recordedChime = listOf(
        Triple(417L, 0.16f, true), Triple(427L, 0.16f, true), Triple(440L, 0.15f, false),
        Triple(450L, 0.18f, true), Triple(460L, 0.18f, true), Triple(474L, 0.19f, true),
        Triple(484L, 0.19f, true), Triple(499L, 0.37f, true), Triple(509L, 0.37f, true),
        Triple(524L, 0.73f, false), Triple(535L, 0.80f, false), Triple(549L, 0.80f, false),
        Triple(560L, 0.80f, false), Triple(574L, 0.77f, false), Triple(601L, 0.76f, false),
        Triple(639L, 0.85f, false), Triple(650L, 0.90f, false), Triple(685L, 0.89f, false),
        Triple(732L, 0.73f, false), Triple(781L, 0.51f, false), Triple(801L, 0.37f, false),
        Triple(840L, 0.18f, false),
    )

    private fun replay(vc: VoiceController, readings: List<Triple<Long, Float, Boolean>>) =
        readings.map { (ms, level, voiced) -> vc.update(level, 10_000L + ms, voiced = voiced) }

    @Test
    fun levelUpChimeOverRoomHumDoesNotKick() {
        val vc = VoiceController(threshold = 0.31f).apply { voiceConfirmMs = VoiceController.VOICE_CONFIRM_MS }
        assertTrue(replay(vc, recordedChime).all { it.kick == null })
    }

    @Test
    fun withoutConfirmationTheChimeWouldKick() {
        // Documents the bug: one stray voiced reading at the chime's onset used to be enough.
        val vc = VoiceController(threshold = 0.31f)
        assertTrue(replay(vc, recordedChime).any { it.kick != null })
    }

    @Test
    fun realVoiceKicksOnceConfirmed() {
        val vc = VoiceController(threshold = 0.31f).apply { voiceConfirmMs = VoiceController.VOICE_CONFIRM_MS }
        // Quiet hum, then an "ah" that stays loud and voiced; readings every 10 ms.
        val readings = listOf(Triple(0L, 0.1f, true), Triple(10L, 0.1f, true)) +
            (2..8).map { Triple(it * 10L, 0.7f, true) }
        val out = replay(vc, readings)
        assertEquals(1, out.count { it.kick != null })
        // First loud reading at 20 ms; the kick comes 30 ms later.
        assertNotNull(out[5].kick)
    }

    @Test
    fun loudNoiseThatIsNotAVoiceDoesNothing() {
        val vc = VoiceController(threshold = 0.35f)
        val out = List(10) { i -> vc.update(0.8f, 1000L + i * 20, voiced = false) }
        assertTrue(out.all { it.kick == null && it.hold == 0f })
    }

    @Test
    fun voiceStartingDuringNoiseKicksWhenItsPitchIsHeard() {
        val vc = VoiceController(threshold = 0.35f)
        vc.update(0f, 1000L, voiced = false)
        assertNull(vc.update(0.7f, 1020L, voiced = false).kick) // loud, no pitch yet
        assertNotNull(vc.update(0.7f, 1040L, voiced = true).kick) // pitch arrives: kick
    }

    @Test
    fun heldVoiceSurvivesBriefPitchDropouts() {
        val vc = VoiceController(threshold = 0.35f)
        vc.update(0f, 1000L)
        assertNotNull(vc.update(0.7f, 1020L, voiced = true).kick)
        // A 60 ms dropout inside the held sound keeps the hold...
        assertTrue(vc.update(0.7f, 1080L, voiced = false).hold > 0f)
        // ...but once the voice has been gone longer than the hangover, the hold stops.
        assertEquals(0f, vc.update(0.7f, 1020L + VoiceController.VOICE_HANGOVER_MS + 40, voiced = false).hold, 0f)
    }

    @Test
    fun normalizeUsesCalibration() {
        assertEquals(0f, VoiceController.normalize(-70f, floorDb = -60f, loudDb = -20f), 0f)
        assertEquals(0.5f, VoiceController.normalize(-40f, floorDb = -60f, loudDb = -20f), 0.0001f)
        assertEquals(1f, VoiceController.normalize(-5f, floorDb = -60f, loudDb = -20f), 0f)
        // A too-narrow calibration still spans the minimum range.
        assertEquals(0.5f, VoiceController.normalize(-54f, floorDb = -60f, loudDb = -58f), 0.0001f)
    }

    @Test
    fun sensitivitySliderMapsToThreshold() {
        assertEquals(0.80f, VoiceController.thresholdForSensitivity(0f), 0.0001f)
        assertEquals(0.25f, VoiceController.thresholdForSensitivity(1f), 0.0001f)
        assertTrue(VoiceController.thresholdForSensitivity(0.8f) < VoiceController.thresholdForSensitivity(0.2f))
    }

    // --- Moan-only: each kick must follow a short silent pause.

    private fun moan() = VoiceController(threshold = 0.35f).apply { moanOnly = true }

    /** [frames] 20 ms mic readings; raw and smoothed level are the same here. */
    private fun kicks(vc: VoiceController, frames: List<Float>): Int =
        frames.mapIndexed { i, l -> vc.update(l, nowMs = 1000L + i * 20L, voiced = true, rawLevel = l) }.count { it.kick != null }

    private fun repeat(level: Float, n: Int) = List(n) { level }

    @Test
    fun moanAfterAPauseKicks() {
        assertEquals(1, kicks(moan(), repeat(0f, 10) + repeat(0.7f, 10)))
    }

    @Test
    fun fastAhAhAhWithShortPausesKicksEveryTime() {
        val ah = repeat(0.8f, 8) + repeat(0f, 8) // 160 ms "ah", 160 ms pause
        assertEquals(4, kicks(moan(), repeat(0f, 10) + ah + ah + ah + ah))
    }

    @Test
    fun syllablesWithoutAPauseDontKickInMoanMode() {
        // A sentence: it starts after a pause (that first syllable may kick), then runs on with
        // dips between syllables but no silence.
        val talk = repeat(0f, 10) + repeat(0.7f, 30) + repeat(0.4f, 3) + repeat(0.7f, 10) + repeat(0.35f, 3) + repeat(0.7f, 10)
        assertEquals(1, kicks(moan(), talk))
        // Without moan-only, each syllable kicks.
        assertEquals(3, kicks(VoiceController(threshold = 0.35f), talk))
    }

    @Test
    fun aTooShortPauseDoesntCount() {
        val shortGap = repeat(0f, 10) + repeat(0.7f, 30) + repeat(0f, 4) + repeat(0.7f, 10)
        assertEquals(1, kicks(moan(), shortGap))
        val longGap = repeat(0f, 10) + repeat(0.7f, 30) + repeat(0f, 8) + repeat(0.7f, 10)
        assertEquals(2, kicks(moan(), longGap))
    }
}
