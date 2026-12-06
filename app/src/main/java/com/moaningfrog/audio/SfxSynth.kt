package com.moaningfrog.audio

import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

/**
 * The game's sound effects, synthesized in code (no audio files, no licensing). Pure and
 * testable: no Android imports. [Sfx] plays them.
 *
 * Every sound stays clear of what [VoicingDetector] calls a voice: each one is a single tone
 * (or a tone plus its octave) pitched above any voice. That matters because the phone's speaker
 * sits next to its mic. Two different notes sounding together can repeat at a lower common
 * pitch: the old three-note level-up chime (880 / 1175 / 1568 Hz, a fourth apart, ratio 3:4)
 * repeated at ~392 Hz where its notes overlapped in the room's echo, which passed as a voice and
 * kicked the tadpole.
 */
object SfxSynth {
    const val RATE = 22_050

    /** Score: a short bright plink (1320 Hz plus its octave). */
    fun plink(rate: Int = RATE): ShortArray = plink(1320.0, 0.10, 0.20, rate)

    /** Level up: one smooth rising whoop, 1000 to 2000 Hz. A single gliding tone has no second note to combine with. */
    fun levelUp(rate: Int = RATE): ShortArray = sweep(1000.0, 2000.0, 0.40, 0.30, rate = rate)

    /** Game over: a low falling bonk. It plays only when the run has ended, so it can't move the tadpole. */
    fun bonk(rate: Int = RATE): ShortArray = sweep(220.0, 80.0, 0.20, 0.45, square = true, rate = rate)

    /** The previous level-up sound, kept only so a test can show why it was replaced. */
    internal fun oldChime(rate: Int = RATE): ShortArray = chime(doubleArrayOf(880.0, 1174.7, 1568.0), 0.40, 0.30, rate)

    private fun sweep(f0: Double, f1: Double, seconds: Double, volume: Double, square: Boolean = false, rate: Int): ShortArray {
        val n = (rate * seconds).toInt()
        var phase = 0.0
        return ShortArray(n) { i ->
            val t = i.toDouble() / n
            val f = f0 + (f1 - f0) * t
            phase += 2 * PI * f / rate
            val wave = if (square) (if (sin(phase) >= 0) 0.6 else -0.6) + 0.4 * sin(phase) else sin(phase)
            (wave * envelope(t) * volume * Short.MAX_VALUE).toInt().toShort()
        }
    }

    private fun plink(f: Double, seconds: Double, volume: Double, rate: Int): ShortArray {
        val n = (rate * seconds).toInt()
        return ShortArray(n) { i ->
            val t = i.toDouble() / rate
            val wave = sin(2 * PI * f * t) + 0.3 * sin(2 * PI * f * 2 * t)
            (wave / 1.3 * exp(-t * 30) * volume * Short.MAX_VALUE).toInt().toShort()
        }
    }

    private fun chime(notes: DoubleArray, seconds: Double, volume: Double, rate: Int): ShortArray {
        val n = (rate * seconds).toInt()
        val noteLen = n / notes.size
        return ShortArray(n) { i ->
            val k = (i / noteLen).coerceAtMost(notes.size - 1)
            val t = (i - k * noteLen).toDouble() / rate
            val wave = sin(2 * PI * notes[k] * t)
            (wave * exp(-t * 12) * volume * Short.MAX_VALUE).toInt().toShort()
        }
    }

    /** Short attack, smooth release: no clicks. */
    private fun envelope(t: Double): Double = when {
        t < 0.08 -> t / 0.08
        else -> 1.0 - (t - 0.08) / 0.92
    }
}
