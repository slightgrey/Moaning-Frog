package com.moaningfrog.audio

import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/**
 * Replays the owner's voice lab recordings (app/src/test/resources/voicelab, git-ignored:
 * skipped where they're missing) through the game's mic pipeline, with their phone's calibration
 * and their tuned sensitivity (the default), and checks what "Moan only" lets through.
 */
class VoiceLabRecordingsTest {
    private val moans = listOf("ah", "ahah", "hum")

    private fun kicks(take: File, moanOnly: Boolean): Int {
        val vc = VoiceController(VoiceController.thresholdForSensitivity(0.61f)).apply {
            voiceConfirmMs = VoiceController.VOICE_CONFIRM_MS
            this.moanOnly = moanOnly
            talkPitchHz = VoiceLabReplay.talkPitchHz
        }
        return VoiceLabReplay.chunks(take).count { c ->
            vc.update(c.level, nowMs = 1000L + c.ms, voiced = c.voiced, rawLevel = c.raw, pitchHz = c.pitchHz).kick != null
        }
    }

    @Test
    fun writeCounts() {
        assumeTrue(VoiceLabReplay.dir.isDirectory)
        val lines = (moans + listOf("talk", "words", "laugh", "other")).flatMap { kind ->
            VoiceLabReplay.takes(kind).map { "${it.name}: ${kicks(it, false)} -> ${kicks(it, true)}" }
        }
        File("build/voicelab-moan.txt").writeText(lines.joinToString("\n"))
    }

    @Test
    fun moansStillKick() {
        // A take's first sound starts as the recording starts, with no pause before it, so moan
        // only may miss that one; at least 90% of the rest must kick as before.
        var before = 0
        var after = 0
        for (kind in moans) for (take in VoiceLabReplay.takes(kind)) {
            before += kicks(take, moanOnly = false) - 1
            after += kicks(take, moanOnly = true)
        }
        assumeTrue("no moan recordings", before > 0)
        assertTrue("moans: $after kicks kept of $before", after >= before * 0.9)
    }

    @Test
    fun talkingLaughingAndWordsBarelyKick() {
        // Measured on the voice lab takes: 54 kicks without moan only, 2 with it.
        var before = 0
        var after = 0
        for (kind in listOf("talk", "words", "laugh")) for (take in VoiceLabReplay.takes(kind)) {
            before += kicks(take, moanOnly = false)
            after += kicks(take, moanOnly = true)
        }
        assumeTrue("no talk or laugh recordings", before > 0)
        assertTrue("talk, words and laugh: $after kicks left of $before", after <= before * 0.10)
    }
}
