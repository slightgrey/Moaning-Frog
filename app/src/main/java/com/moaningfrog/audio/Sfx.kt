package com.moaningfrog.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.SystemClock
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

/**
 * Four tiny original sound effects, synthesized in code (no audio files, no licensing).
 *
 * Every time one plays, [muteUntilMs] moves forward so the [VoiceController] ignores
 * the mic while the phone's own speaker is making noise.
 */
class Sfx {
    enum class Sound { Blip, Plink, Chime, Bonk }

    var enabled: Boolean = true

    @Volatile
    var muteUntilMs: Long = 0L
        private set

    private val tracks = HashMap<Sound, Pair<AudioTrack, Int>>()

    init {
        // Blip and Plink play constantly during a run, so they're kept quiet to limit speaker bleed.
        add(Sound.Blip, sweep(500.0, 950.0, 0.06, 0.20))
        add(Sound.Plink, plink(1320.0, 0.10, 0.20))
        add(Sound.Chime, chime(doubleArrayOf(880.0, 1174.7, 1568.0), 0.40, 0.30))
        add(Sound.Bonk, sweep(220.0, 80.0, 0.20, 0.45, square = true))
    }

    fun play(sound: Sound) {
        if (!enabled) return
        val (track, durationMs) = tracks[sound] ?: return
        muteUntilMs = maxOf(muteUntilMs, SystemClock.uptimeMillis() + durationMs + GUARD_MS)
        runCatching {
            if (track.playState == AudioTrack.PLAYSTATE_PLAYING) track.stop()
            track.reloadStaticData()
            track.play()
        }
    }

    fun release() {
        tracks.values.forEach { runCatching { it.first.release() } }
        tracks.clear()
    }

    private fun add(sound: Sound, pcm: ShortArray) {
        val track = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_GAME)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build(),
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(RATE)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build(),
            )
            .setTransferMode(AudioTrack.MODE_STATIC)
            .setBufferSizeInBytes(pcm.size * 2)
            .build()
        track.write(pcm, 0, pcm.size)
        tracks[sound] = track to (pcm.size * 1000 / RATE)
    }

    private fun sweep(f0: Double, f1: Double, seconds: Double, volume: Double, square: Boolean = false): ShortArray {
        val n = (RATE * seconds).toInt()
        var phase = 0.0
        return ShortArray(n) { i ->
            val t = i.toDouble() / n
            val f = f0 + (f1 - f0) * t
            phase += 2 * PI * f / RATE
            val wave = if (square) (if (sin(phase) >= 0) 0.6 else -0.6) + 0.4 * sin(phase) else sin(phase)
            (wave * envelope(t) * volume * Short.MAX_VALUE).toInt().toShort()
        }
    }

    private fun plink(f: Double, seconds: Double, volume: Double): ShortArray {
        val n = (RATE * seconds).toInt()
        return ShortArray(n) { i ->
            val t = i.toDouble() / RATE
            val wave = sin(2 * PI * f * t) + 0.3 * sin(2 * PI * f * 2 * t)
            (wave / 1.3 * exp(-t * 30) * volume * Short.MAX_VALUE).toInt().toShort()
        }
    }

    private fun chime(notes: DoubleArray, seconds: Double, volume: Double): ShortArray {
        val n = (RATE * seconds).toInt()
        val noteLen = n / notes.size
        return ShortArray(n) { i ->
            val k = (i / noteLen).coerceAtMost(notes.size - 1)
            val t = (i - k * noteLen).toDouble() / RATE
            val wave = sin(2 * PI * notes[k] * t)
            (wave * exp(-t * 12) * volume * Short.MAX_VALUE).toInt().toShort()
        }
    }

    /** Short attack, smooth release: no clicks. */
    private fun envelope(t: Double): Double = when {
        t < 0.08 -> t / 0.08
        else -> 1.0 - (t - 0.08) / 0.92
    }

    companion object {
        const val RATE = 22_050
        /**
         * Extra mute time after a sound's length. It covers the speaker's output delay (often
         * 100–200 ms on phones), the mic meter's slow release, and room echo. At 120 ms the
         * blip reached the mic after the mute ended and kicked again: a feedback loop.
         */
        const val GUARD_MS = 320L
    }
}
