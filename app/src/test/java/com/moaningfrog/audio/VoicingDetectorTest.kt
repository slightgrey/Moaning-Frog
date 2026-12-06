package com.moaningfrog.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

class VoicingDetectorTest {
    private val rate = MicLevelMeter.SAMPLE_RATE

    /** Feeds [seconds] of [signal] (sample index -> -1..1) in mic-sized chunks; returns per-chunk results. */
    private fun run(seconds: Double, signal: (Int) -> Double): Pair<VoicingDetector, List<Boolean>> {
        val d = VoicingDetector(rate)
        val total = (rate * seconds).toInt()
        val chunk = ShortArray(MicLevelMeter.CHUNK)
        val out = ArrayList<Boolean>()
        var i = 0
        while (i < total) {
            val n = minOf(chunk.size, total - i)
            for (k in 0 until n) chunk[k] = (signal(i + k).coerceIn(-1.0, 1.0) * 12_000).toInt().toShort()
            out += d.process(chunk, n)
            i += n
        }
        return d to out
    }

    private fun sine(hz: Double) = { i: Int -> sin(2 * PI * hz * i / rate) }

    /** A rough sung "aah": harmonics of [f0] shaped by vowel resonances near 750 and 1200 Hz. */
    private fun vowel(f0: Double) = { i: Int ->
        var s = 0.0
        var k = 1
        while (k * f0 < 4_000) {
            val f = k * f0
            val amp = 0.25 + exp(-((f - 750) / 220).let { it * it }) + 0.6 * exp(-((f - 1200) / 250).let { it * it })
            s += amp / k * sin(2 * PI * f * i / rate + k)
            k++
        }
        s * 0.5
    }

    private fun assertVoiceAt(hz: Double, signal: (Int) -> Double) {
        val (d, out) = run(0.3, signal)
        assertTrue("voiced after warm-up", out.drop(3).all { it })
        assertEquals(hz, d.pitchHz.toDouble(), hz * 0.06)
    }

    @Test fun lowSpokenPitchIsVoice() = assertVoiceAt(110.0, sine(110.0))

    @Test fun vowelIsVoiceAtItsFundamental() = assertVoiceAt(120.0, vowel(120.0))

    @Test fun highVoiceIsVoice() = assertVoiceAt(380.0, vowel(380.0))

    @Test
    fun vowelInNoiseIsStillVoice() {
        val rng = Random(7)
        val v = vowel(160.0)
        val (_, out) = run(0.4) { i -> v(i) + (rng.nextDouble() * 2 - 1) * 0.15 }
        val hits = out.drop(3)
        assertTrue("most noisy-vowel chunks voiced: ${hits.count { it }}/${hits.size}", hits.count { it } >= hits.size * 0.8)
    }

    @Test
    fun gameSoundsAreNotVoice() {
        // Plink and the three chime notes are pitched, but above any voice.
        for (hz in listOf(1320.0, 880.0, 1174.7, 1568.0)) {
            val (_, out) = run(0.3, sine(hz))
            assertFalse("$hz Hz tone must not count as voice", out.any { it })
        }
    }

    @Test
    fun noiseIsNotVoice() {
        val rng = Random(1)
        val (_, out) = run(0.5) { rng.nextDouble() * 2 - 1 }
        assertFalse(out.any { it })
    }

    @Test
    fun clapIsNotVoice() {
        val rng = Random(2)
        val clapAt = rate / 10
        val (_, out) = run(0.5) { i ->
            if (i < clapAt) 0.0 else (rng.nextDouble() * 2 - 1) * exp(-(i - clapAt) / (rate * 0.03))
        }
        assertFalse(out.any { it })
    }

    @Test
    fun silenceIsNotVoice() {
        val (_, out) = run(0.3) { 0.0 }
        assertFalse(out.any { it })
    }
}
