package com.moaningfrog.audio

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The game's own sounds, heard through a room, must never pass as a voice. */
class SfxSynthTest {
    private val rate = MicLevelMeter.SAMPLE_RATE

    /** A small room: the sound plus a few quieter, delayed reflections, then silence for the tail. */
    private fun throughRoom(dry: ShortArray): ShortArray {
        val echoes = listOf(0.023 to 0.6, 0.041 to 0.45, 0.067 to 0.3, 0.110 to 0.15)
        val tail = (rate * 0.25).toInt()
        return ShortArray(dry.size + tail) { n ->
            var s = if (n < dry.size) dry[n].toDouble() else 0.0
            for ((delay, gain) in echoes) {
                val k = n - (delay * rate).toInt()
                if (k in dry.indices) s += gain * dry[k]
            }
            s.coerceIn(-32768.0, 32767.0).toInt().toShort()
        }
    }

    /** Whether the detector calls any mic-sized chunk of [pcm] a voice. */
    private fun anyVoiced(pcm: ShortArray): Boolean {
        val d = VoicingDetector(rate)
        val chunk = MicLevelMeter.CHUNK
        var i = 0
        var voiced = false
        while (i < pcm.size) {
            val n = minOf(chunk, pcm.size - i)
            if (d.process(pcm.copyOfRange(i, i + n), n)) voiced = true
            i += n
        }
        return voiced
    }

    @Test
    fun levelUpSoundIsNeverAVoice() {
        assertFalse(anyVoiced(throughRoom(SfxSynth.levelUp(rate))))
    }

    @Test
    fun scoreSoundIsNeverAVoice() {
        assertFalse(anyVoiced(throughRoom(SfxSynth.plink(rate))))
    }

    @Test
    fun oldThreeNoteChimeDidPassAsAVoice() {
        // Why it was replaced: overlapping notes a fourth apart repeat at ~392 Hz.
        assertTrue(anyVoiced(throughRoom(SfxSynth.oldChime(rate))))
    }
}
