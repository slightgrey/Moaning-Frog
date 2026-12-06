package com.moaningfrog.audio

/** What the voice did during one frame. */
data class SwimInput(
    /** Kick strength (1.0..1.5) on a rising edge, otherwise null. */
    val kick: Float?,
    /** 0..1 while a sound is held above the threshold, otherwise 0. */
    val hold: Float,
) {
    companion object {
        val None = SwimInput(kick = null, hold = 0f)
    }
}

/**
 * Turns mic loudness into swim input. Pure and testable: no Android imports.
 *
 * - A rising edge over [threshold] gives a kick. A louder sound gives a stronger kick.
 * - The level must drop below `threshold - hysteresis` before the next kick, so jitter
 *   around the threshold does not cause a burst of kicks.
 * - After a kick, a [refractoryMs] window blocks another one.
 * - While the sound stays above the threshold, [SwimInput.hold] gives a gentle lift.
 * - While the game's own sound effects play (`muteUntilMs`), the threshold is raised by
 *   [muteBoost]. Speaker bleed below that is swallowed (no kick, no hold), so the game can't
 *   trigger itself, but a real loud shout during a sound effect still kicks.
 * - Only a voice counts (`voiced`, from [VoicingDetector]). A loud sound that isn't a voice
 *   (clap, knock, breath) gives no kick and no hold. It also leaves the kick armed, so a voice
 *   that starts while the room is still loud kicks as soon as its pitch is heard. A voice stays
 *   "heard" for [VOICE_HANGOVER_MS] after its pitch was last detected, so brief dropouts inside a
 *   held "aaah" don't break the hold.
 */
class VoiceController(
    var threshold: Float = DEFAULT_THRESHOLD,
    val hysteresis: Float = 0.10f,
    val refractoryMs: Long = 160L,
    val muteBoost: Float = 0.30f,
) {
    private var armed = true
    private var lastKickMs = Long.MIN_VALUE / 2
    private var lastVoicedMs = Long.MIN_VALUE / 2

    fun reset() {
        armed = true
        lastKickMs = Long.MIN_VALUE / 2
        lastVoicedMs = Long.MIN_VALUE / 2
    }

    /**
     * [level] is the normalized loudness 0..1 (see [normalize]). [voiced] says whether the mic
     * currently hears a voice. Pass true to react to any loud sound.
     */
    fun update(level: Float, nowMs: Long, muteUntilMs: Long = 0L, voiced: Boolean = true): SwimInput {
        if (voiced) lastVoicedMs = nowMs
        val voiceHeard = nowMs - lastVoicedMs <= VOICE_HANGOVER_MS
        val t = threshold.coerceIn(0.05f, 0.95f)
        val release = t - hysteresis
        if (level < release) {
            armed = true
            return SwimInput.None
        }
        if (level < t) return SwimInput.None

        val muted = nowMs < muteUntilMs
        if (muted && level < minOf(t + muteBoost, 0.95f)) {
            // Probably our own SFX through the speaker: swallow the edge, no kick, no hold.
            armed = false
            return SwimInput.None
        }
        // Loud, but not a voice: ignore it and stay armed.
        if (!voiceHeard) return SwimInput.None

        var kick: Float? = null
        if (armed && nowMs - lastKickMs >= refractoryMs) {
            val over = ((level - t) / (1f - t)).coerceIn(0f, 1f)
            kick = 1f + 0.5f * over
            armed = false
            lastKickMs = nowMs
        }
        return SwimInput(kick = kick, hold = if (kick == null && !armed) level else 0f)
    }

    companion object {
        const val DEFAULT_THRESHOLD = 0.35f
        const val VOICE_HANGOVER_MS = 120L
        /** Calibration must span at least this many dB, or quiet rooms get twitchy. */
        const val MIN_RANGE_DB = 12f

        /** Maps a dBFS value to 0..1 using the calibrated noise floor and loud level. */
        fun normalize(db: Float, floorDb: Float, loudDb: Float): Float {
            val range = maxOf(loudDb - floorDb, MIN_RANGE_DB)
            return ((db - floorDb) / range).coerceIn(0f, 1f)
        }

        /** Slider 0..1 (higher = more sensitive) to threshold 0.25..0.80. The default 0.65 gives about 0.44. */
        fun thresholdForSensitivity(sensitivity: Float): Float =
            0.80f - 0.55f * sensitivity.coerceIn(0f, 1f)
    }
}
