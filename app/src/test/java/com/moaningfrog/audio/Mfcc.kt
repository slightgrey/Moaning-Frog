package com.moaningfrog.audio

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Mel-frequency cepstral coefficients of one ~20 ms mic chunk: the outline of its spectrum (the
 * vowel's "colour"), mostly independent of pitch and loudness. Pure: no Android imports.
 */
class Mfcc(
    sampleRate: Int = MicLevelMeter.SAMPLE_RATE,
    private val melBands: Int = 26,
    val count: Int = 13,
    lowHz: Float = 100f,
    highHz: Float = 6000f,
) {
    /** c0 (log energy) .. c[count-1] of the latest chunk. */
    val coeffs = FloatArray(count)

    private val re = FloatArray(SIZE)
    private val im = FloatArray(SIZE)
    private val cosT = FloatArray(SIZE / 2) { cos(2 * PI * it / SIZE).toFloat() }
    private val sinT = FloatArray(SIZE / 2) { sin(2 * PI * it / SIZE).toFloat() }
    private val bitRev = IntArray(SIZE).also { r ->
        val bits = Integer.numberOfTrailingZeros(SIZE)
        for (i in 0 until SIZE) r[i] = Integer.reverse(i) ushr (32 - bits)
    }
    private var window = FloatArray(0)
    private val filters: Array<FloatArray> // per mel band: weight per FFT bin (0..SIZE/2)
    private val mel = FloatArray(melBands)
    private val dct = Array(count) { k -> FloatArray(melBands) { n -> (cos(PI * k * (n + 0.5) / melBands) * sqrt(2.0 / melBands)).toFloat() } }

    init {
        fun toMel(hz: Double) = 2595.0 * kotlin.math.log10(1 + hz / 700)
        fun fromMel(m: Double) = 700.0 * (Math.pow(10.0, m / 2595) - 1)
        val lo = toMel(lowHz.toDouble())
        val hi = toMel(highHz.toDouble())
        val edges = DoubleArray(melBands + 2) { fromMel(lo + (hi - lo) * it / (melBands + 1)) }
        val hzPerBin = sampleRate.toDouble() / SIZE
        filters = Array(melBands) { b ->
            FloatArray(SIZE / 2 + 1) { k ->
                val f = k * hzPerBin
                val (l, c, r) = Triple(edges[b], edges[b + 1], edges[b + 2])
                when {
                    f <= l || f >= r -> 0f
                    f <= c -> ((f - l) / (c - l)).toFloat()
                    else -> ((r - f) / (r - c)).toFloat()
                }
            }
        }
    }

    fun process(samples: ShortArray, n: Int = samples.size) {
        val len = minOf(n, SIZE)
        if (window.size != len) window = FloatArray(len) { (0.5 - 0.5 * cos(2 * PI * it / (len - 1).coerceAtLeast(1))).toFloat() }
        for (i in 0 until SIZE) {
            val j = bitRev[i]
            re[j] = if (i < len) samples[i] / 32768f * window[i] else 0f
            im[j] = 0f
        }
        fft()
        for (b in 0 until melBands) {
            var e = 0f
            val w = filters[b]
            for (k in w.indices) if (w[k] > 0f) e += w[k] * (re[k] * re[k] + im[k] * im[k])
            mel[b] = ln(e + 1e-9f)
        }
        for (k in 0 until count) {
            var s = 0f
            for (b in 0 until melBands) s += dct[k][b] * mel[b]
            coeffs[k] = s
        }
    }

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
        const val SIZE = 1024
    }
}
