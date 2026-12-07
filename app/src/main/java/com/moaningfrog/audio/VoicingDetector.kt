package com.moaningfrog.audio

/**
 * Tells a human voice apart from other loud sounds, so only voice kicks. Pure and testable:
 * no Android imports.
 *
 * A voice is *pitched*: the vocal cords vibrate at a steady rate (roughly 70–800 Hz for
 * speaking, shouting and moaning), so the waveform repeats. Claps, knocks, bangs, breath,
 * wind and whispers don't repeat. The game's own sounds repeat, but faster than any voice.
 *
 * It uses YIN (de Cheveigné & Kawahara, 2002) on the last [WINDOW] samples, after reducing the
 * sample rate by [DECIMATE] to keep the work small (~56k multiply-adds per 20 ms chunk).
 */
class VoicingDetector(
    sampleRate: Int = MicLevelMeter.SAMPLE_RATE,
    private val minHz: Float = 70f,
    private val maxHz: Float = 800f,
    /** A dip of the normalized difference below this counts as periodic. Lower = stricter. */
    private val dipThreshold: Float = 0.35f,
) {
    /** Result of the latest [process] call. */
    var voiced: Boolean = false
        private set

    /** Pitch of the latest voiced window in Hz, or 0 when not voiced. */
    var pitchHz: Float = 0f
        private set

    /**
     * How far the latest window is from repeating itself inside the voice range: the deepest dip
     * of YIN's normalized difference. Near 0 for a clean voice, about 1 for noise.
     */
    var aperiodicity: Float = 1f
        private set

    private val rate = sampleRate.toFloat() / DECIMATE
    private val tauMax = (rate / minHz).toInt()
    private val window = FloatArray(WINDOW)
    private var filled = 0
    private var acc = 0f
    private var accCount = 0

    /** Shortest period a voice can have, in decimated samples. */
    private val tauMin = maxOf(2, (rate / maxHz).toInt())

    private val diff = FloatArray(tauMax + 1)
    private val cmnd = FloatArray(tauMax + 1)

    init {
        require(tauMax < WINDOW / 2) { "window too short for minHz" }
    }

    fun reset() {
        window.fill(0f)
        filled = 0
        acc = 0f
        accCount = 0
        voiced = false
        pitchHz = 0f
        aperiodicity = 1f
    }

    /** Feeds [n] samples, then returns whether the most recent window sounds like a voice. */
    fun process(samples: ShortArray, n: Int = samples.size): Boolean {
        for (i in 0 until n) {
            // Averaging blocks of DECIMATE samples is a crude low-pass, plenty for pitch.
            acc += samples[i]
            if (++accCount == DECIMATE) {
                push(acc / DECIMATE)
                acc = 0f
                accCount = 0
            }
        }
        analyze()
        return voiced
    }

    private fun push(v: Float) {
        System.arraycopy(window, 1, window, 0, WINDOW - 1)
        window[WINDOW - 1] = v
        if (filled < WINDOW) filled++
    }

    private fun analyze() {
        voiced = false
        pitchHz = 0f
        aperiodicity = 1f
        if (filled < WINDOW) return

        // Difference function d(tau) over a fixed span, so every lag compares equal lengths.
        val span = WINDOW - tauMax
        for (tau in 1..tauMax) {
            var sum = 0f
            for (j in 0 until span) {
                val d = window[j] - window[j + tau]
                sum += d * d
            }
            diff[tau] = sum
        }

        // Cumulative mean normalized difference: near 0 at lags where the sound repeats itself.
        var running = 0f
        for (tau in 1..tauMax) {
            running += diff[tau]
            cmnd[tau] = if (running <= 0f) 1f else diff[tau] * tau / running
        }

        var deepest = 1f
        for (t in tauMin..tauMax) deepest = minOf(deepest, cmnd[t])
        aperiodicity = deepest

        // The period: the first dip below the threshold inside the voice range, at its bottom.
        var found = -1
        var tau = tauMin
        while (tau <= tauMax) {
            if (cmnd[tau] < dipThreshold) {
                while (tau < tauMax && cmnd[tau + 1] < cmnd[tau]) tau++
                found = tau
                break
            }
            tau++
        }
        if (found < 0) return

        // A tone pitched above any voice (the game's own 880–1568 Hz sounds) also dips at every
        // multiple of its period, including ones in the voice range. Its own, shorter period dips
        // just as deep, though. A voice can show a shallow early dip from its vowel resonance,
        // but not one as deep as the dip at its real period.
        var shortest = 1f
        for (t in 2 until tauMin) shortest = minOf(shortest, cmnd[t])
        if (shortest < cmnd[found] + TONE_MARGIN) return

        voiced = true
        pitchHz = rate / found
    }

    companion object {
        const val DECIMATE = 4
        /** 512 samples at 11 025 Hz = 46 ms, at least three periods of a 70 Hz voice. */
        const val WINDOW = 512
        /** How much deeper a voice's real dip must be than any dip at a too-short period. */
        const val TONE_MARGIN = 0.10f
    }
}
