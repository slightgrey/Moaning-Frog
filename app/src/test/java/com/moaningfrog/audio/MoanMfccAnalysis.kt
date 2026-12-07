package com.moaningfrog.audio

import org.junit.Test
import java.io.File
import kotlin.math.sqrt

/**
 * Not a real test: does the vowel colour (MFCC) of a sound's first ~100 ms tell "ah"/"mmm" from
 * words, talk and laughter? Leave-one-take-out: each sound is compared with "ah" and "hum"
 * templates built from the *other* takes. Writes build/moan-mfcc.txt.
 */
class MoanMfccAnalysis {
    private val threshold = VoiceController.thresholdForSensitivity(0.61f)
    private val first = 1
    private val last = 12 // c1..c12

    private class Event(val take: File, val kind: String, val ms: Long, val start: List<FloatArray>, val all: List<FloatArray>)

    private fun events(f: File): List<Event> {
        val cs = VoiceLabReplay.chunks(f)
        val mfcc = Mfcc()
        val vecs = cs.map { c -> mfcc.process(c.samples); mfcc.coeffs.copyOf() }
        val quiet = cs.map { it.raw < VoiceController.MOAN_QUIET }
        val starts = ArrayList<Int>()
        var run = 7
        for (i in cs.indices) {
            if (quiet[i]) run++ else {
                if (run >= 7) starts += i
                run = 0
            }
        }
        val release = threshold - 0.10f
        return starts.mapIndexedNotNull { si, s ->
            var end = if (si + 1 < starts.size) starts[si + 1] else cs.size
            var q = 0
            for (i in s until end) { if (quiet[i]) { q++; if (q >= 7) { end = i - 6; break } } else q = 0 }
            val v0 = (s until minOf(end, s + 25)).firstOrNull { cs[it].voiced && cs[it].level >= threshold } ?: return@mapIndexedNotNull null
            val start = (v0 until minOf(end, v0 + 5)).filter { cs[it].voiced }.map { vecs[it] }
            val all = (s until end).filter { cs[it].voiced && cs[it].level >= release }.map { vecs[it] }
            Event(f, VoiceLabReplay.kindOf(f), s * 20L, start, all)
        }
    }

    private fun mean(vs: List<FloatArray>): FloatArray {
        val m = FloatArray(13)
        for (v in vs) for (k in m.indices) m[k] += v[k] / vs.size
        return m
    }

    private fun dist(a: FloatArray, b: FloatArray, scale: FloatArray): Float {
        var s = 0f
        for (k in first..last) { val d = (a[k] - b[k]) / scale[k]; s += d * d }
        return sqrt(s / (last - first + 1))
    }

    @Test
    fun report() {
        val files = VoiceLabReplay.allTakes()
        if (files.isEmpty()) return
        val evs = files.flatMap { events(it) }
        // Per-coefficient spread over all sounds' frames, to weigh the coefficients evenly.
        val allFrames = evs.flatMap { it.all }
        val mu = mean(allFrames)
        val scale = FloatArray(13) { k -> sqrt(allFrames.map { (it[k] - mu[k]).let { d -> d * d } }.average()).toFloat().coerceAtLeast(1e-3f) }
        val out = StringBuilder("kind  take              t   dAh(start) dHum(start) dMin(start)  dMin(all)  nStart\n")
        val rows = ArrayList<Pair<String, Float>>()
        for (e in evs) {
            if (e.start.isEmpty()) continue
            val others = evs.filter { it.take != e.take }
            val ah = mean(others.filter { it.kind == "ah" || it.kind == "ahah" }.flatMap { it.start })
            val hum = mean(others.filter { it.kind == "hum" }.flatMap { it.start })
            val s = mean(e.start)
            val a = mean(e.all.ifEmpty { e.start })
            val dAh = dist(s, ah, scale)
            val dHum = dist(s, hum, scale)
            val dAll = minOf(dist(a, ah, scale), dist(a, hum, scale))
            rows += e.kind to minOf(dAh, dHum)
            out.append("%-5s %-18s %5d   %6.2f      %6.2f      %6.2f     %6.2f   %d\n".format(
                e.kind, e.take.name.substringAfter('-').take(13), e.ms, dAh, dHum, minOf(dAh, dHum), dAll, e.start.size))
        }
        out.append("\nsorted by dMin(start):\n")
        for ((k, d) in rows.sortedBy { it.second }) out.append("%6.2f %s\n".format(d, k))
        File("build/moan-mfcc.txt").writeText(out.toString())
    }
}

/** Frame-level nearest-neighbour check, leave-one-take-out. Writes build/moan-knn.txt. */
class MoanKnnAnalysis {
    private val threshold = VoiceController.thresholdForSensitivity(0.61f)
    private val moanKinds = setOf("ah", "ahah", "hum")
    private val otherKinds = setOf("talk", "words", "laugh")

    private class Ev(val take: String, val kind: String, val ms: Long, val onset: List<FloatArray>, val steady: Float)

    private fun events(f: File): List<Ev> {
        val cs = VoiceLabReplay.chunks(f)
        val mfcc = Mfcc()
        val vecs = cs.map { c -> mfcc.process(c.samples); mfcc.coeffs.copyOf() }
        val quiet = cs.map { it.raw < VoiceController.MOAN_QUIET }
        val starts = ArrayList<Int>()
        var run = 7
        for (i in cs.indices) { if (quiet[i]) run++ else { if (run >= 7) starts += i; run = 0 } }
        return starts.mapIndexedNotNull { si, s ->
            var end = if (si + 1 < starts.size) starts[si + 1] else cs.size
            var q = 0
            for (i in s until end) { if (quiet[i]) { q++; if (q >= 7) { end = i - 6; break } } else q = 0 }
            val v0 = (s until minOf(end, s + 25)).firstOrNull { cs[it].voiced && cs[it].level >= threshold } ?: return@mapIndexedNotNull null
            // Everything audible from the sound's start up to ~100 ms into the voice.
            val idx = (s until minOf(end, v0 + 5)).filter { !quiet[it] }
            val on = idx.map { vecs[it] }
            var st = 0f
            for (j in 1 until idx.size) st += d(vecs[idx[j]], vecs[idx[j - 1]])
            Ev(f.name, VoiceLabReplay.kindOf(f), s * 20L, on, if (idx.size > 1) st / (idx.size - 1) else 0f)
        }
    }

    private fun d(a: FloatArray, b: FloatArray): Float {
        var s = 0f
        for (k in 1..12) { val x = a[k] - b[k]; s += x * x }
        return kotlin.math.sqrt(s)
    }

    @Test
    fun report() {
        val files = VoiceLabReplay.allTakes()
        if (files.isEmpty()) return
        val evs = files.flatMap { events(it) }.filter { it.kind in moanKinds || it.kind in otherKinds }
        val out = StringBuilder("kind  take                    t   moanNN%  steady\n")
        val scores = ArrayList<Triple<String, Float, Float>>()
        for (e in evs) {
            val pool = evs.filter { it.take != e.take }
            val moanF = pool.filter { it.kind in moanKinds }.flatMap { it.onset }
            val otherF = pool.filter { it.kind in otherKinds }.flatMap { it.onset }
            val votes = e.onset.count { v -> moanF.minOf { d(v, it) } < otherF.minOf { d(v, it) } }
            val pct = votes.toFloat() / e.onset.size.coerceAtLeast(1)
            scores += Triple(e.kind, pct, e.steady)
            out.append("%-5s %-22s %5d   %5.0f%%  %5.2f\n".format(e.kind, e.take.take(22), e.ms, pct * 100, e.steady))
        }
        out.append("\nper kind: mean moanNN%, mean steady\n")
        for (k in moanKinds + otherKinds) {
            val r = scores.filter { it.first == k }
            out.append("%-5s n=%2d  %5.0f%%  %5.2f   moan-majority: %d\n".format(k, r.size, r.map { it.second }.average() * 100, r.map { it.third }.average(), r.count { it.second > 0.5f }))
        }
        File("build/moan-knn.txt").writeText(out.toString())
    }
}

/** Median pitch of each sound's first ~100 ms of voice. Writes build/moan-pitch.txt. */
class MoanPitchAnalysis {
    private val threshold = VoiceController.thresholdForSensitivity(0.61f)

    @Test
    fun report() {
        val files = VoiceLabReplay.allTakes()
        if (files.isEmpty()) return
        val rows = ArrayList<Pair<String, Float>>()
        val out = StringBuilder()
        for (f in files) {
            val cs = VoiceLabReplay.chunks(f)
            val quiet = cs.map { it.raw < VoiceController.MOAN_QUIET }
            val starts = ArrayList<Int>()
            var run = 7
            for (i in cs.indices) { if (quiet[i]) run++ else { if (run >= 7) starts += i; run = 0 } }
            for ((si, s) in starts.withIndex()) {
                val end = if (si + 1 < starts.size) starts[si + 1] else cs.size
                val v0 = (s until minOf(end, s + 25)).firstOrNull { cs[it].voiced && cs[it].level >= threshold } ?: continue
                val p = (v0 until minOf(end, v0 + 5)).filter { cs[it].voiced }.map { cs[it].pitchHz }.sorted()
                val med = p[p.size / 2]
                rows += VoiceLabReplay.kindOf(f) to med
                out.append("%-5s %5d  %4.0f   %s\n".format(VoiceLabReplay.kindOf(f), s * 20, med, p.joinToString(" ") { "%.0f".format(it) }))
            }
        }
        out.append("\n")
        for (k in listOf("ah", "ahah", "hum", "talk", "words", "laugh", "other")) {
            val r = rows.filter { it.first == k }.map { it.second }
            out.append("%-5s n=%2d  " .format(k, r.size) + listOf(160f, 170f, 180f, 190f).joinToString("  ") { t -> ">=%.0f: %2d".format(t, r.count { it >= t }) } + "\n")
        }
        File("build/moan-pitch.txt").writeText(out.toString())
    }
}

/** Kicks per kind for pitch-gate settings, to build/moan-pitch-sweep.txt. */
class MoanPitchSweep {
    private val threshold = VoiceController.thresholdForSensitivity(0.61f)

    @Test
    fun sweep() {
        val files = VoiceLabReplay.allTakes()
        if (files.isEmpty()) return
        val kinds = listOf("ah", "ahah", "hum", "talk", "words", "laugh", "other")
        val chunks = files.associateWith { VoiceLabReplay.chunks(it) }
        val talk = VoiceLabReplay.talkPitchHz
        val out = StringBuilder("talk pitch %.0f Hz\n".format(talk))
        out.append("margin  n  " + kinds.joinToString("") { "%7s".format(it) } + "   moans  talk+laugh+words  delay(ms, median/max)\n")
        val configs = mutableListOf(-99f to 3)
        for (m in listOf(0f, 1f, 2f, 3f, 4f)) for (n in listOf(2, 3, 5)) configs += m to n
        for ((margin, n) in configs) {
            val byKind = LinkedHashMap<String, Int>()
            for (k in kinds) byKind[k] = 0
            val delays = ArrayList<Long>()
            for ((f, cs) in chunks) {
                val vc = VoiceController(threshold).apply {
                    voiceConfirmMs = VoiceController.VOICE_CONFIRM_MS
                    moanOnly = true
                    talkPitchHz = if (margin < -50f) 0f else talk
                    pitchMarginSt = margin
                    pitchReadings = n
                }
                var loudSince = -1L
                var kicks = 0
                for (c in cs) {
                    val now = 1000L + c.ms
                    if (c.voiced && c.level >= threshold) { if (loudSince < 0) loudSince = now } else if (c.level < threshold - 0.1f) loudSince = -1L
                    if (vc.update(c.level, now, voiced = c.voiced, rawLevel = c.raw, pitchHz = c.pitchHz).kick != null) {
                        kicks++
                        if (VoiceLabReplay.kindOf(f) in setOf("ah", "ahah", "hum") && loudSince >= 0) delays += now - loudSince
                    }
                }
                byKind[VoiceLabReplay.kindOf(f)] = byKind[VoiceLabReplay.kindOf(f)]!! + kicks
            }
            val moans = byKind["ah"]!! + byKind["ahah"]!! + byKind["hum"]!!
            val bad = byKind["talk"]!! + byKind["laugh"]!! + byKind["words"]!!
            delays.sort()
            out.append("%-6s %2d  ".format(if (margin < -50f) "off" else "%.0f".format(margin), n) +
                byKind.values.joinToString("") { "%7d".format(it) } + "   %5d  %5d            %d/%d\n".format(moans, bad, delays.getOrElse(delays.size / 2) { 0 }, delays.lastOrNull() ?: 0))
        }
        File("build/moan-pitch-sweep.txt").writeText(out.toString())
    }
}
