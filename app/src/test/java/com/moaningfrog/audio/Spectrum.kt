package com.moaningfrog.audio

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.sin

/**
 * The *shape* of one mic chunk's spectrum: its energy in a few broad bands, in dB, with the
 * mean removed so only the shape counts, not the loudness. Pure and testable: no Android imports.
 *
 * A held "ahh" or "mmm" keeps one shape (one vowel). Talking changes it every syllable, at each
 * consonant and vowel. [flux] measures that change from one chunk to the next.
 *
 * Analysis only (see MoanFeatureAnalysis): on the voice lab takes, the owner's gliding, breathy
 * "ahh"s changed shape as much as talk did, so the game doesn't use it.
 */
class Spectrum(
    sampleRate: Int = MicLevelMeter.SAMPLE_RATE,
    lowHz: Float = 250f,
    highHz: Float = 5000f,
    val bandCount: Int = 8,
) {
    /** Band levels of the latest chunk in dB, mean removed. */
    val bands = FloatArray(bandCount)

    /** Mean absolute change of [bands] from the previous chunk, in dB. 0 for the first chunk. */
    var flux: Float = 0f
        private set

    private val re = FloatArray(SIZE)
    private val im = FloatArray(SIZE)
    private val prev = FloatArray(bandCount)
    private var hasPrev = false
    private val bandBins: List<IntRange>
    private val cosT = FloatArray(SIZE / 2) { cos(2 * PI * it / SIZE).toFloat() }
    private val sinT = FloatArray(SIZE / 2) { sin(2 * PI * it / SIZE).toFloat() }
    private val bitRev = IntArray(SIZE).also { r ->
        val bits = Integer.numberOfTrailingZeros(SIZE)
        for (i in 0 until SIZE) r[i] = Integer.reverse(i) ushr (32 - bits)
    }
    private var window = FloatArray(0)

    init {
        val hzPerBin = sampleRate.toFloat() / SIZE
        val ratio = (highHz / lowHz).toDouble().pow(1.0 / bandCount)
        bandBins = List(bandCount) { b ->
            val from = (lowHz * ratio.pow(b) / hzPerBin).toInt()
            val to = (lowHz * ratio.pow(b + 1) / hzPerBin).toInt() - 1
            from..maxOf(from, to)
        }
    }

    fun reset() {
        hasPrev = false
        flux = 0f
        bands.fill(0f)
    }

    /** Analyzes the first [n] samples (at most [SIZE]). */
    fun process(samples: ShortArray, n: Int = samples.size) {
        val len = minOf(n, SIZE)
        if (window.size != len) window = FloatArray(len) { (0.5 - 0.5 * cos(2 * PI * it / (len - 1).coerceAtLeast(1))).toFloat() }
        for (i in 0 until SIZE) {
            val j = bitRev[i]
            re[j] = if (i < len) samples[i] * window[i] else 0f
            im[j] = 0f
        }
        fft()

        var total = 0f
        for (b in 0 until bandCount) {
            var e = 0f
            for (k in bandBins[b]) e += re[k] * re[k] + im[k] * im[k]
            bands[b] = e
            total += e
        }
        // A floor relative to the chunk's own energy: an empty band can't swing the shape.
        val floor = total * 1e-4f + 1e-3f
        var mean = 0f
        for (b in 0 until bandCount) {
            bands[b] = (10.0 / LN10 * ln((bands[b] + floor).toDouble())).toFloat()
            mean += bands[b]
        }
        mean /= bandCount
        var change = 0f
        for (b in 0 until bandCount) {
            bands[b] -= mean
            if (hasPrev) change += kotlin.math.abs(bands[b] - prev[b])
        }
        flux = if (hasPrev) change / bandCount else 0f
        bands.copyInto(prev)
        hasPrev = true
    }

    /** In-place iterative radix-2 FFT; input is already in bit-reversed order. */
    private fun fft() {
        var size = 2
        while (size <= SIZE) {
            val half = size / 2
            val step = SIZE / size
            var start = 0
            while (start < SIZE) {
                for (k in 0 until half) {
                    val c = cosT[k * step]
                    val s = -sinT[k * step]
                    val a = start + k
                    val b = a + half
                    val tr = re[b] * c - im[b] * s
                    val ti = re[b] * s + im[b] * c
                    re[b] = re[a] - tr
                    im[b] = im[a] - ti
                    re[a] += tr
                    im[a] += ti
                }
                start += size
            }
            size *= 2
        }
    }

    companion object {
        /** FFT length: one ~20 ms mic chunk (882 samples), zero-padded. */
        const val SIZE = 1024
        private const val LN10 = 2.302585092994046
    }
}
