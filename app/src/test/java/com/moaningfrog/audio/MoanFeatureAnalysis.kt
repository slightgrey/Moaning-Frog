package com.moaningfrog.audio

import org.junit.Test
import java.io.File
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.roundToInt

/**
 * Not a real test: for every sound in the voice lab recordings that starts after a pause, writes
 * how steady its first 60–120 ms are to build/moan-features.txt. Used to pick Moan only's rules.
 * Does nothing when the recordings aren't there.
 */
class MoanFeatureAnalysis {
    private val threshold = VoiceController.thresholdForSensitivity(0.61f)

    private class Frame(
        val c: VoiceLabReplay.Chunk,
        val hf: Float,
        val fluxA: Float,
        val fluxB: Float,
        val fluxC: Float,
        val bandsA: FloatArray,
    )

    private fun frames(f: File): List<Frame> {
        val a = Spectrum(lowHz = 250f, highHz = 5000f, bandCount = 8)
        val b = Spectrum(lowHz = 100f, highHz = 5000f, bandCount = 8)
        val cc = Spectrum(lowHz = 300f, highHz = 3500f, bandCount = 6)
        return VoiceLabReplay.chunks(f).map { c ->
            var sum = 0.0
            var diff = 0.0
            for (k in c.samples.indices) {
                val s = c.samples[k].toDouble()
                sum += s * s
                if (k > 0) diff += (s - c.samples[k - 1]).let { it * it }
            }
            a.process(c.samples); b.process(c.samples); cc.process(c.samples)
            Frame(c, if (sum > 0) (diff / sum).toFloat() else 0f, a.flux, b.flux, cc.flux, a.bands.copyOf())
        }
    }

    /** Shape distance (mean |dB|) between the 2-chunk averages starting at [i] and at [j]. */
    private fun shapeDist(fr: List<Frame>, i: Int, j: Int): Float {
        var d = 0f
        val n = fr[i].bandsA.size
        for (b in 0 until n) {
            val x = (fr[i].bandsA[b] + fr[i + 1].bandsA[b]) / 2
            val y = (fr[j].bandsA[b] + fr[j + 1].bandsA[b]) / 2
            d += abs(x - y)
        }
        return d / n
    }

    private fun semis(p1: Float, p2: Float): Float {
        val d = 12f * (ln(p2 / p1) / ln(2f))
        return abs(d - 12f * (d / 12f).roundToInt())
    }

    @Test
    fun report() {
        val files = VoiceLabReplay.allTakes()
        if (files.isEmpty()) return
        val out = StringBuilder("threshold=%.3f\n".format(threshold))
        out.append("kind  take   t     dur syl vMs | k  vf  fA.max fA.mean fB.max fC.max pStep aper | ... | preHf preUnv  old off\n")
        val takeNo = HashMap<String, Int>()
        for (f in files) {
            val kind = VoiceLabReplay.kindOf(f)
            val take = (takeNo[kind] ?: 0) + 1
            takeNo[kind] = take
            val fr = frames(f)
            // Kicks with the current rules, for comparison.
            val old = VoiceController(threshold).apply { voiceConfirmMs = VoiceController.VOICE_CONFIRM_MS; moanOnly = true }
            val off = VoiceController(threshold).apply { voiceConfirmMs = VoiceController.VOICE_CONFIRM_MS }
            val oldKick = BooleanArray(fr.size)
            val offKick = BooleanArray(fr.size)
            for ((i, x) in fr.withIndex()) {
                oldKick[i] = old.update(x.c.level, 1000L + x.c.ms, voiced = x.c.voiced, rawLevel = x.c.raw).kick != null
                offKick[i] = off.update(x.c.level, 1000L + x.c.ms, voiced = x.c.voiced, rawLevel = x.c.raw).kick != null
            }
            // Events: from the end of a >=140 ms raw-quiet gap to the start of the next one.
            val quiet = fr.map { it.c.raw < VoiceController.MOAN_QUIET }
            val starts = ArrayList<Int>()
            var run = 7 // the take's start counts as a gap
            for (i in fr.indices) {
                if (quiet[i]) run++ else {
                    if (run >= 7) starts += i
                    run = 0
                }
            }
            for ((si, s) in starts.withIndex()) {
                // The event ends where the next >=7-chunk quiet run begins.
                var end = fr.size
                var q = 0
                for (i in s until fr.size) {
                    if (quiet[i]) { q++; if (q >= 7) { end = i - 6; break } } else q = 0
                }
                if (si + 1 < starts.size) end = minOf(end, starts[si + 1])
                val v0 = (s until minOf(end, s + 25)).firstOrNull { fr[it].c.voiced && fr[it].c.level >= threshold }
                // Syllables: a rise after a dip, like the kick's re-arm.
                var syl = 0
                var peak = 0f
                var valley = 1f
                var armed = true
                for (i in s until end) {
                    val l = fr[i].c.level
                    if (armed) {
                        valley = minOf(valley, l)
                        if (l >= threshold && l - valley >= 0.08f) { syl++; armed = false; peak = l }
                    } else {
                        peak = maxOf(peak, l)
                        if (l <= peak - 0.15f) { armed = true; valley = l }
                    }
                }
                val vMs = (s until end).count { fr[it].c.voiced } * 20
                val oldK = (s until end).count { oldKick[it] }
                val offK = (s until end).count { offKick[it] }
                if (v0 == null && offK == 0 && oldK == 0) continue
                out.append("%-5s %2d %5d %5d %3d %4d ".format(kind, take, s * 20, (end - s) * 20, syl, vMs))
                if (v0 == null) {
                    out.append("| never loud+voiced")
                } else {
                    for (k in listOf(3, 5, 7)) {
                        val w = (v0 until minOf(end, v0 + k)).toList()
                        val vf = w.count { fr[it].c.voiced }.toFloat() / k
                        val fA = w.drop(1).map { fr[it].fluxA }
                        val fB = w.drop(1).map { fr[it].fluxB }
                        val fC = w.drop(1).map { fr[it].fluxC }
                        var pStep = 0f
                        for (j in 1 until w.size) {
                            val p1 = fr[w[j - 1]].c.pitchHz
                            val p2 = fr[w[j]].c.pitchHz
                            if (p1 > 0 && p2 > 0) pStep = maxOf(pStep, semis(p1, p2))
                        }
                        val aper = w.map { fr[it].c.aperiodicity }.average()
                        out.append("| %d %.2f %5.1f %5.1f %5.1f %5.1f %4.1f %.2f ".format(
                            k, vf, fA.maxOrNull() ?: 0f, fA.average().takeIf { !it.isNaN() } ?: 0.0, fB.maxOrNull() ?: 0f, fC.maxOrNull() ?: 0f, pStep, aper))
                    }
                    val release = threshold - 0.10f
                    fun ok(i: Int) = i + 1 < end && fr[i].c.voiced && fr[i + 1].c.voiced && fr[i].c.level >= release && fr[i + 1].c.level >= release
                    val sd60 = if (ok(v0) && ok(v0 + 3)) shapeDist(fr, v0, v0 + 3) else -1f
                    val sd100 = if (ok(v0) && ok(v0 + 5)) shapeDist(fr, v0, v0 + 5) else -1f
                    var runMax = -1f
                    for (i in v0 until end - 4) if (ok(i) && ok(i + 3)) runMax = maxOf(runMax, shapeDist(fr, i, i + 3))
                    out.append("| sd60=%4.1f sd100=%4.1f runMax=%4.1f ".format(sd60, sd100, runMax))
                    val pre = (s until v0)
                    val preHf = pre.maxOfOrNull { fr[it].hf } ?: 0f
                    val preUnv = pre.count { !fr[it].c.voiced && fr[it].c.raw >= VoiceController.MOAN_QUIET }
                    out.append("| %.2f %d".format(preHf, preUnv))
                }
                out.append("  old=%d off=%d\n".format(oldK, offK))
            }
        }
        // Per-chunk trace of the flux, to read alongside build/voicelab-report.txt.
        out.append("\n")
        for (f in files) {
            out.append("==== ${f.name}\n")
            for (x in frames(f)) {
                out.append("%5d %4.2f %s %4.0f %.2f %5.1f %5.1f %5.1f %4.2f\n".format(
                    x.c.ms, x.c.level, if (x.c.voiced) "V" else ".", x.c.pitchHz, x.c.aperiodicity, x.fluxA, x.fluxB, x.fluxC, x.hf))
            }
        }
        File("build/moan-features.txt").writeText(out.toString())
    }

    /** Kicks per kind for several talk-lock settings, to build/moan-sweep.txt. */
    @Test
    fun sweepTalkLock() {
        val files = VoiceLabReplay.allTakes()
        if (files.isEmpty()) return
        val kinds = listOf("ah", "ahah", "hum", "talk", "words", "laugh", "other")
        val chunks = files.associateWith { VoiceLabReplay.chunks(it) }
        val out = StringBuilder("lock  quiet " + kinds.joinToString("") { "%7s".format(it) } + "   moans  talk+laugh\n")
        val off = -1L
        val big = 1_000_000L
        val settings = listOf(off to off, 1L to big) +
            listOf(1600L, 2000L, 2500L, 3000L, 4000L, big).flatMap { lock -> listOf(700L, 1000L, 1300L, 1600L, 2000L, big).map { lock to it } }
        for ((lock, quiet) in settings) {
            val byKind = LinkedHashMap<String, Int>()
            for (k in kinds) byKind[k] = 0
            for ((f, cs) in chunks) {
                val vc = VoiceController(threshold).apply {
                    voiceConfirmMs = VoiceController.VOICE_CONFIRM_MS
                    moanOnly = lock != off
                    talkLockMs = lock
                    talkQuietMs = quiet
                }
                val n = cs.count { c -> vc.update(c.level, 1000L + c.ms, voiced = c.voiced, rawLevel = c.raw).kick != null }
                byKind[VoiceLabReplay.kindOf(f)] = (byKind[VoiceLabReplay.kindOf(f)] ?: 0) + n
            }
            fun fmt(v: Long) = when (v) { off -> "off"; big -> "inf"; else -> v.toString() }
            val moans = byKind["ah"]!! + byKind["ahah"]!! + byKind["hum"]!!
            val bad = byKind["talk"]!! + byKind["laugh"]!!
            out.append("%-5s %-5s ".format(fmt(lock), fmt(quiet)) + byKind.values.joinToString("") { "%7d".format(it) } + "   %5d  %5d\n".format(moans, bad))
        }
        File("build/moan-sweep.txt").writeText(out.toString())
    }
}
