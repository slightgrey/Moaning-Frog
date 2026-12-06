package com.moaningfrog.audio

import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.sqrt

/**
 * Not a real test: replays the voice lab recordings (app/src/test/resources/voicelab, git-ignored)
 * through the game's mic pipeline and writes a frame-by-frame report to build/voicelab-report.txt.
 * Does nothing when the recordings aren't there.
 */
class VoiceLabAnalysis {
    // The owner's phone: calibration and max sensitivity.
    private val floorDb = -31.7f
    private val loudDb = -14.9f
    private val threshold = VoiceController.thresholdForSensitivity(1.0f)

    @Test
    fun report() {
        val dir = File("src/test/resources/voicelab")
        val files = dir.listFiles { f -> f.name.endsWith(".wav") }?.sortedBy { it.name } ?: return
        if (files.isEmpty()) return
        val out = StringBuilder()
        val kickLines = StringBuilder()
        val summary = StringBuilder("file            kicks loudFr voiced% hf(loud) hfUnv(loud) zcr(loud) pitchJump\n")
        for (f in files) {
            val samples = readWav(f)
            val voicing = VoicingDetector(MicLevelMeter.SAMPLE_RATE)
            val vc = VoiceController(threshold).apply { voiceConfirmMs = VoiceController.VOICE_CONFIRM_MS }
            var smoothed = MicLevelMeter.SILENCE_DB
            out.append("==== ${f.name}\n t     db   lvl  v  pitch   hf   zcr  kick\n")
            var kicks = 0
            var loud = 0
            var loudVoiced = 0
            var hfSum = 0.0
            var hfUnvSum = 0.0
            var unvLoud = 0
            var zcrSum = 0.0
            var lastPitch = 0f
            var jumps = 0
            var pitchPairs = 0
            val levels = ArrayList<Float>()
            val rawLevels = ArrayList<Float>()
            val voicedList = ArrayList<Boolean>()
            val hfList = ArrayList<Double>()
            val pitchList = ArrayList<Float>()
            val kickFrames = ArrayList<Int>()
            val chunk = MicLevelMeter.CHUNK
            var i = 0
            var frame = 0
            while (i + chunk <= samples.size) {
                val buf = samples.copyOfRange(i, i + chunk)
                var sum = 0.0
                var diffSum = 0.0
                var zc = 0
                for (k in buf.indices) {
                    val s = buf[k].toDouble()
                    sum += s * s
                    if (k > 0) {
                        val d = s - buf[k - 1]
                        diffSum += d * d
                        if ((buf[k] >= 0) != (buf[k - 1] >= 0)) zc++
                    }
                }
                val rms = sqrt(sum / chunk)
                val db = if (rms < 1.0) MicLevelMeter.SILENCE_DB else (20.0 * log10(rms / 32768.0)).toFloat()
                val alpha = if (db > smoothed) 0.6f else 0.25f
                smoothed += (db - smoothed) * alpha
                val voiced = voicing.process(buf, chunk)
                val pitch = voicing.pitchHz
                val level = VoiceController.normalize(smoothed, floorDb, loudDb)
                val now = 1000L + frame * 20L
                val kick = vc.update(level, now, voiced = voiced).kick
                // High-frequency share: energy of the first difference vs. the signal (0..4).
                val hf = if (sum > 0) diffSum / sum else 0.0
                val zcr = zc.toDouble() / chunk
                levels += level; voicedList += voiced; hfList += hf; pitchList += pitch
                rawLevels += VoiceController.normalize(db, floorDb, loudDb)
                if (kick != null) { kicks++; kickFrames += frame }
                if (level >= threshold - 0.1f) {
                    loud++
                    hfSum += hf
                    zcrSum += zcr
                    if (voiced) loudVoiced++ else {
                        unvLoud++
                        hfUnvSum += hf
                    }
                }
                if (voiced && lastPitch > 0f && pitch > 0f) {
                    pitchPairs++
                    val cents = abs(1200 * ln(pitch / lastPitch) / ln(2.0))
                    if (cents > 150) jumps++
                }
                lastPitch = if (voiced) pitch else 0f
                out.append(
                    "%5d %6.1f %4.2f %s %6.0f %4.2f %5.3f %s\n".format(
                        frame * 20, smoothed, level, if (voiced) "V" else ".", pitch, hf, zcr, if (kick != null) "KICK" else "",
                    ),
                )
                i += chunk
                frame++
            }
            for (k in kickFrames) {
                fun win(from: Int, to: Int) = (maxOf(0, k + from)..minOf(levels.size - 1, k + to))
                val preMin = win(-25, -1).minOfOrNull { levels[it] } ?: 0f
                val preMin10 = win(-10, -1).minOfOrNull { levels[it] } ?: 0f
                val preVoiced = win(-15, -4).count { voicedList[it] } / 12f
                val preHf = win(-6, 0).filter { levels[it] > 0.1f }.maxOfOrNull { hfList[it] } ?: 0.0
                val p = pitchList[k]
                // Longest run of raw-quiet frames in the 400 ms before the onset frame (the kick
                // frame lags the onset by a few frames, so look at k-25..k-3).
                fun quietRun(q: Float): Int {
                    var best = 0; var run = 0
                    for (j in win(-25, -3)) { if (rawLevels[j] < q) { run++; best = maxOf(best, run) } else run = 0 }
                    return best
                }
                val rawMin = win(-25, -3).minOfOrNull { rawLevels[it] } ?: 0f
                val later = win(1, 10).filter { voicedList[it] }.size
                kickLines.append("%-6s t=%5d preMin500=%.2f preMin200=%.2f preVoiced=%.2f preHf=%.2f pitch=%4.0f vN=%d rawMin=%.2f q10=%d q20=%d q30=%d\n".format(
                    f.name.substringBefore('-'), k * 20, preMin, preMin10, preVoiced, preHf, p, later, rawMin, quietRun(0.1f), quietRun(0.2f), quietRun(0.3f)))
            }
            summary.append(
                "%-15s %5d %6d %6.0f%% %8.2f %11.2f %9.3f %4d/%d\n".format(
                    f.name.substringBefore('-'), kicks, loud, 100.0 * loudVoiced / maxOf(loud, 1),
                    hfSum / maxOf(loud, 1), hfUnvSum / maxOf(unvLoud, 1), zcrSum / maxOf(loud, 1), jumps, pitchPairs,
                ),
            )
        }
        File("build/voicelab-report.txt").writeText("threshold=$threshold\n$summary\n$kickLines\n$out")
    }

    private fun readWav(f: File): ShortArray {
        val bytes = f.readBytes()
        val bb = ByteBuffer.wrap(bytes, 44, bytes.size - 44).order(ByteOrder.LITTLE_ENDIAN)
        return ShortArray((bytes.size - 44) / 2) { bb.short }
    }
}
