package com.moaningfrog.audio

import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.log10
import kotlin.math.sqrt

/**
 * Replays voice lab recordings (app/src/test/resources/voicelab, git-ignored) chunk by chunk,
 * the way [MicLevelMeter] reads the mic, with the owner's phone calibration.
 */
object VoiceLabReplay {
    val dir = File("src/test/resources/voicelab")
    const val FLOOR_DB = -31.7f
    const val LOUD_DB = -14.9f

    /** Every take of [kind], oldest first. */
    fun takes(kind: String): List<File> =
        dir.listFiles { f -> f.name.startsWith("$kind-") && f.name.endsWith(".wav") }?.sortedBy { it.name } ?: emptyList()

    fun allTakes(): List<File> = dir.listFiles { f -> f.name.endsWith(".wav") }?.sortedBy { it.name } ?: emptyList()

    fun kindOf(f: File) = f.name.substringBefore('-')

    fun readWav(f: File): ShortArray {
        val bytes = f.readBytes()
        val bb = ByteBuffer.wrap(bytes, 44, bytes.size - 44).order(ByteOrder.LITTLE_ENDIAN)
        return ShortArray((bytes.size - 44) / 2) { bb.short }
    }

    /** One ~20 ms mic chunk, as [MicLevelMeter] would publish it. */
    class Chunk(
        val index: Int,
        val samples: ShortArray,
        val db: Float,
        val smoothedDb: Float,
        val voiced: Boolean,
        val pitchHz: Float,
        val aperiodicity: Float,
    ) {
        val ms get() = index * 20L
        val level get() = VoiceController.normalize(smoothedDb, FLOOR_DB, LOUD_DB)
        val raw get() = VoiceController.normalize(db, FLOOR_DB, LOUD_DB)
    }

    fun chunks(f: File): List<Chunk> {
        val samples = readWav(f)
        val voicing = VoicingDetector(MicLevelMeter.SAMPLE_RATE)
        val n = MicLevelMeter.CHUNK
        var smoothed = MicLevelMeter.SILENCE_DB
        val out = ArrayList<Chunk>()
        var i = 0
        while ((i + 1) * n <= samples.size) {
            val buf = samples.copyOfRange(i * n, (i + 1) * n)
            var sum = 0.0
            for (s in buf) sum += s.toDouble() * s
            val rms = sqrt(sum / n)
            val db = if (rms < 1.0) MicLevelMeter.SILENCE_DB else (20.0 * log10(rms / 32768.0)).toFloat()
            smoothed += (db - smoothed) * (if (db > smoothed) 0.6f else 0.25f)
            val voiced = voicing.process(buf, n)
            out += Chunk(i, buf, db, smoothed, voiced, voicing.pitchHz, voicing.aperiodicity)
            i++
        }
        return out
    }

    /** The owner's talking pitch, as calibration measures it, from the talk takes. */
    val talkPitchHz: Float by lazy {
        VoiceController.talkPitchFrom(takes("talk").flatMap { chunks(it) }.filter { it.voiced && it.level >= 0.25f }.map { it.pitchHz })
    }
}
