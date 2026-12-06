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
 * - Before the next kick, the kick must re-arm. That happens when the level drops below
 *   `threshold - hysteresis` (a pause), or falls [REARM_DROP] below the peak since the last kick
 *   (the dip between syllables of a fast "ah-ah-ah", which in a loud room never gets near
 *   silence). Once re-armed, the level must rise [ONSET_RISE] above its lowest point to kick:
 *   a new syllable, not jitter around the threshold.
 * - After a kick, a [refractoryMs] window blocks another one.
 * - While the sound stays above the threshold, [SwimInput.hold] gives a gentle lift.
 * - While the game's own sound effects play (`muteUntilMs`), the threshold is raised by
 *   [muteBoost]. Speaker bleed below that is swallowed (no kick, no hold) and becomes the new
 *   baseline, so the game can't trigger itself, but a voice that rises clearly over it still kicks.
 *   With voice-only on, callers pass no mute at all: the pitch check already rejects the game's sounds.
 * - Only a voice counts (`voiced`, from [VoicingDetector]). A loud sound that isn't a voice
 *   (clap, knock, breath) gives no kick and no hold. It also leaves the kick armed, so a voice
 *   that starts while the room is still loud kicks as soon as its pitch is heard. A voice stays
 *   "heard" for [VOICE_HANGOVER_MS] after its pitch was last detected, so brief dropouts inside a
 *   held "aaah" don't break the hold.
 * - [moanOnly]: a kick must also start from a real pause, at least [MOAN_GAP_MS] of quiet (raw,
 *   unsmoothed level under [MOAN_QUIET]) ending within [MOAN_LOOKBACK_MS]. Every "ahh", hum and
 *   ah-ah-ah recorded in the voice lab started that way; talking and laughing mostly run one
 *   syllable into the next (consonants, the breathy "h" of "ha-ha"), so they rarely kick.
 */
class VoiceController(
    var threshold: Float = DEFAULT_THRESHOLD,
    val hysteresis: Float = 0.10f,
    val refractoryMs: Long = 160L,
    val muteBoost: Float = 0.30f,
) {
    /**
     * A kick needs the sound to be loud *and* voiced for this long without a break. One stray
     * "voiced" reading isn't enough: on a phone, a steady background hum (a fan, mains hum) can
     * still be in the pitch window for the first instant of a loud non-voice sound such as the
     * level-up chime. 0 = react to the first voiced reading (for loudness-only mode and tests).
     */
    var voiceConfirmMs: Long = 0L

    /** Only moan-like sounds kick: each kick must follow a short silent pause. */
    var moanOnly: Boolean = false

    private var armed = true
    private var lastKickMs = Long.MIN_VALUE / 2
    private var lastVoicedMs = Long.MIN_VALUE / 2
    /** When the current unbroken stretch of loud, voiced sound began, or -1. */
    private var loudVoiceSinceMs = -1L
    /** Highest level since the last kick (while disarmed). */
    private var peak = 0f
    /** Lowest level since re-arming (while armed). */
    private var valley = 0f
    /** When the current stretch of raw quiet began, or -1. */
    private var quietSinceMs = -1L
    /** Last moment the mic had been quiet for [MOAN_GAP_MS] in a row. */
    private var lastGapMs = Long.MIN_VALUE / 2

    fun reset() {
        quietSinceMs = -1L
        lastGapMs = Long.MIN_VALUE / 2
        armed = true
        lastKickMs = Long.MIN_VALUE / 2
        lastVoicedMs = Long.MIN_VALUE / 2
        loudVoiceSinceMs = -1L
        peak = 0f
        valley = 0f
    }

    /**
     * [level] is the normalized loudness 0..1 (see [normalize]). [voiced] says whether the mic
     * currently hears a voice. Pass true to react to any loud sound. [rawLevel] is the same
     * loudness without smoothing, for [moanOnly]'s pause check.
     */
    fun update(level: Float, nowMs: Long, muteUntilMs: Long = 0L, voiced: Boolean = true, rawLevel: Float = level): SwimInput {
        val t = threshold.coerceIn(0.05f, 0.95f)
        if (rawLevel < MOAN_QUIET) {
            if (quietSinceMs < 0) quietSinceMs = nowMs
            if (nowMs - quietSinceMs >= MOAN_GAP_MS) lastGapMs = nowMs
        } else {
            quietSinceMs = -1L
        }
        val release = t - hysteresis
        // Only voice heard while the sound is loud counts. A quiet room hum is pitched too, and
        // must not vouch for a loud sound that follows it.
        if (voiced && level >= release) lastVoicedMs = nowMs
        val voiceHeard = nowMs - lastVoicedMs <= VOICE_HANGOVER_MS
        if (voiced && level >= t) {
            if (loudVoiceSinceMs < 0) loudVoiceSinceMs = nowMs
        } else {
            loudVoiceSinceMs = -1L
        }
        val voiceConfirmed = loudVoiceSinceMs >= 0 && nowMs - loudVoiceSinceMs >= voiceConfirmMs

        if (armed) {
            valley = minOf(valley, level)
        } else {
            peak = maxOf(peak, level)
            if (level < release || level <= peak - REARM_DROP) {
                armed = true
                valley = level
            }
        }
        if (level < t) return SwimInput.None

        val muted = nowMs < muteUntilMs
        if (muted && level < minOf(t + muteBoost, 0.95f)) {
            // Probably our own SFX through the speaker: no kick, no hold. Its level becomes the
            // baseline, so it can't kick when the mute ends, but a voice rising over it can.
            valley = maxOf(valley, level)
            return SwimInput.None
        }
        // Loud, but not a voice: ignore it and stay armed.
        if (!voiceHeard) return SwimInput.None

        var kick: Float? = null
        val afterPause = !moanOnly || nowMs - lastGapMs <= MOAN_LOOKBACK_MS
        if (armed && voiceConfirmed && afterPause && level - valley >= ONSET_RISE && nowMs - lastKickMs >= refractoryMs) {
            val over = ((level - t) / (1f - t)).coerceIn(0f, 1f)
            kick = 1f + 0.5f * over
            armed = false
            peak = level
            lastKickMs = nowMs
        }
        return SwimInput(kick = kick, hold = if (kick == null && !armed) level else 0f)
    }

    companion object {
        const val DEFAULT_THRESHOLD = 0.35f
        const val VOICE_HANGOVER_MS = 120L
        /** Voice-only mode: loud + voiced for this long (about two 20 ms mic readings) to kick. */
        const val VOICE_CONFIRM_MS = 30L
        /** A dip this far below the peak re-arms the kick, without needing silence. */
        const val REARM_DROP = 0.15f
        /** Once re-armed, the level must rise this much above its lowest point to kick. */
        const val ONSET_RISE = 0.08f
        /** Moan-only: raw level below this counts as quiet. */
        const val MOAN_QUIET = 0.20f
        /** Moan-only: the pause before a kick must be at least this long (≈ 8 mic readings). */
        const val MOAN_GAP_MS = 140L
        /** Moan-only: and must have ended at most this long before the kick. */
        const val MOAN_LOOKBACK_MS = 500L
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
