package com.moaningfrog.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.SystemClock
import java.util.concurrent.Executors

/**
 * Plays the game's sound effects (see [SfxSynth]).
 *
 * Every time one plays, [muteUntilMs] moves forward so the [VoiceController] ignores
 * the mic while the phone's own speaker is making noise.
 */
class Sfx {
    // No sound on a kick: kicks come in quick bursts, and each sound mutes the mic for a moment,
    // which swallowed the player's next kick (and its speaker bleed could kick by itself).
    enum class Sound { Plink, Chime, Bonk }

    var enabled: Boolean = true

    @Volatile
    var muteUntilMs: Long = 0L
        private set

    private val tracks = HashMap<Sound, Pair<AudioTrack, Int>>()

    /**
     * AudioTrack stop/reload/play can block for several ms. On the game loop's thread that
     * made frames late and the tadpole visibly hitch, so playback runs on its own thread.
     */
    private val player = Executors.newSingleThreadExecutor { r -> Thread(r, "sfx").apply { isDaemon = true } }

    init {
        add(Sound.Plink, SfxSynth.plink())
        add(Sound.Chime, SfxSynth.levelUp())
        add(Sound.Bonk, SfxSynth.bonk())
    }

    fun play(sound: Sound) {
        if (!enabled) return
        val (track, durationMs) = tracks[sound] ?: return
        // Set at once, on the caller's thread, so the mic is muted before the sound can start.
        muteUntilMs = maxOf(muteUntilMs, SystemClock.uptimeMillis() + durationMs + GUARD_MS)
        runCatching {
            player.execute {
                runCatching {
                    if (track.playState == AudioTrack.PLAYSTATE_PLAYING) track.stop()
                    track.reloadStaticData()
                    track.play()
                }
            }
        }
    }

    fun release() {
        val all = tracks.values.toList()
        tracks.clear()
        // Release after any queued playback, on the same thread, then stop the thread.
        runCatching { player.execute { all.forEach { runCatching { it.first.release() } } } }
        player.shutdown()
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

    companion object {
        const val RATE = SfxSynth.RATE
        /**
         * Extra mute time after a sound's length (used only in loudness mode, when "Only my voice"
         * is off). Measured on a phone: speaker bleed reached the mic 380–830 ms after play(),
         * from the output delay, the mic meter's release and room echo.
         */
        const val GUARD_MS = 450L
    }
}
