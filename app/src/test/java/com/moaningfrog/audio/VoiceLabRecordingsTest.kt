package com.moaningfrog.audio

import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.log10
import kotlin.math.sqrt

/**
 * Replays the owner's voice lab recordings (app/src/test/resources/voicelab, git-ignored:
 * skipped where they're missing) through the game's mic pipeline, with their phone's calibration
 * and their tuned sensitivity (the default), and checks what "Moan only" lets through.
 */
class VoiceLabRecordingsTest {
    private val dir = File("src/test/resources/voicelab")

    private fun kicks(kind: String, moanOnly: Boolean): Int {
        val file = dir.listFiles { f -> f.name.startsWith("$kind-") && f.name.endsWith(".wav") }?.firstOrNull()
        assumeTrue("no $kind recording", file != null)
        val bytes = file!!.readBytes()
        val bb = ByteBuffer.wrap(bytes, 44, bytes.size - 44).order(ByteOrder.LITTLE_ENDIAN)
        val samples = ShortArray((bytes.size - 44) / 2) { bb.short }

        val floorDb = -31.7f
        val loudDb = -14.9f
        val voicing = VoicingDetector(MicLevelMeter.SAMPLE_RATE)
        val vc = VoiceController(VoiceController.thresholdForSensitivity(0.61f)).apply {
            voiceConfirmMs = VoiceController.VOICE_CONFIRM_MS
            this.moanOnly = moanOnly
        }
        var smoothed = MicLevelMeter.SILENCE_DB
        var count = 0
        val chunk = MicLevelMeter.CHUNK
        var frame = 0
        while ((frame + 1) * chunk <= samples.size) {
            val buf = samples.copyOfRange(frame * chunk, (frame + 1) * chunk)
            var sum = 0.0
            for (s in buf) sum += s.toDouble() * s
            val rms = sqrt(sum / chunk)
            val db = if (rms < 1.0) MicLevelMeter.SILENCE_DB else (20.0 * log10(rms / 32768.0)).toFloat()
            smoothed += (db - smoothed) * (if (db > smoothed) 0.6f else 0.25f)
            val voiced = voicing.process(buf, chunk)
            val input = vc.update(
                VoiceController.normalize(smoothed, floorDb, loudDb),
                nowMs = 1000L + frame * 20L,
                voiced = voiced,
                rawLevel = VoiceController.normalize(db, floorDb, loudDb),
            )
            if (input.kick != null) count++
            frame++
        }
        return count
    }

    @Test
    fun writeCounts() {
        assumeTrue(dir.isDirectory)
        File("build/voicelab-moan.txt").writeText(
            listOf("ah", "ahah", "hum", "talk", "laugh", "other").joinToString("\n") { "$it: ${kicks(it, false)} -> ${kicks(it, true)}" },
        )
    }

    @Test
    fun moansStillKick() {
        // Each take's first sound starts as the recording starts, with no pause before it, so
        // moan-only may miss that one; every other moan must kick as before.
        for (kind in listOf("ah", "ahah", "hum")) {
            val before = kicks(kind, moanOnly = false)
            val after = kicks(kind, moanOnly = true)
            assertTrue("$kind: $after of $before kicks kept", after >= before - 1)
        }
    }

    @Test
    fun talkingAndLaughingMostlyDont() {
        for (kind in listOf("talk", "laugh")) {
            val before = kicks(kind, moanOnly = false)
            val after = kicks(kind, moanOnly = true)
            assertTrue("$kind: $after kicks left of $before", after * 3 <= before)
        }
    }
}
