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
 * - [moanOnly]: only the first syllable after a real pause kicks: at least [MOAN_GAP_MS] of quiet
 *   (raw, unsmoothed level under [MOAN_QUIET]) ending within [MOAN_LOOKBACK_MS]. Every "ahh", hum
 *   and ah-ah-ah recorded in the voice lab is one syllable after a pause. Talking and laughing run
 *   several syllables together. A second syllable without a pause marks the sound as talk, and
 *   then nothing kicks until the mic has been quiet for [talkQuietMs] (talk resumes after short
 *   breath pauses; a moaner's next "ahh" often comes after a longer one), or for at most
 *   [talkLockMs]. Talk keeps renewing the lock; a moaner who set it off once (a wobbly "ahh-ah")
 *   is free again when it runs out, even while still moaning. Tuned on the voice lab takes: talk
 *   and laughter went from 49 kicks to 4, moans from 43 to 42. Single words with long pauses
 *   between them ("yeah… … okay") sound like a short "ah", so there's also [talkPitchHz]: once
 *   calibration has heard the player talk, a moan must start higher than they talk. (That
 *   catches the player's own words; the lock still catches laughter and other people's talk.)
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

    /** Only moan-like sounds kick: one syllable after a pause, and not while someone's talking. */
    var moanOnly: Boolean = false

    /** Moan only: no kick for up to this long after the latest sign of talk... */
    var talkLockMs: Long = TALK_LOCK_MS

    /** ...or until the mic has been quiet this long, whichever comes first. */
    var talkQuietMs: Long = TALK_QUIET_MS

    /**
     * Moan only: the player's talking pitch (from calibration), or 0 if unknown. When set, a
     * sound must start at least [pitchMarginSt] semitones above it to kick: "moan higher than
     * you talk".
     */
    var talkPitchHz: Float = 0f
    var pitchMarginSt: Float = PITCH_MARGIN_ST
    /** How many pitch readings (one per ~20 ms) the check waits for; their median counts. */
    var pitchReadings: Int = PITCH_READINGS

    /** Moan only: what the latest syllable onset did, for the debug voice lab. */
    enum class Onset { KICK, NO_PAUSE, SECOND_SYLLABLE, TALK_LOCK, TALK_PITCH }

    /** Moan only, debug: the latest syllable onset's outcome and how many there have been. */
    var lastOnset: Onset? = null
        private set
    var onsetCount: Int = 0
        private set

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
    /** Moan only: syllable onsets since the last pause. */
    private var syllablesSinceGap = 0
    /** Moan only: when the latest sign of talk (a syllable without a pause before it) was heard. */
    private var lastTalkMs = Long.MIN_VALUE / 2
    /** Whether the sound after the latest onset may give hold lift (not after a blocked onset). */
    private var holdAllowed = false
    private var lastOnsetMs = Long.MIN_VALUE / 2
    /** Pitch readings since the current sound started, while it was loud and voiced. */
    private val pitches = FloatArray(MAX_PITCH_READINGS)
    private var pitchCount = 0
    private var lastPitchAtMs = Long.MIN_VALUE / 2
    /** A moan onset waiting for enough pitch readings to decide, since when; or -1. */
    private var pendingSinceMs = -1L
    /** The median pitch of the latest decided onset, for the debug voice lab; 0 if none. */
    var lastOnsetPitchHz: Float = 0f
        private set

    fun reset() {
        pitchCount = 0
        lastPitchAtMs = Long.MIN_VALUE / 2
        pendingSinceMs = -1L
        lastOnsetPitchHz = 0f
        quietSinceMs = -1L
        lastGapMs = Long.MIN_VALUE / 2
        syllablesSinceGap = 0
        lastTalkMs = Long.MIN_VALUE / 2
        holdAllowed = false
        lastOnsetMs = Long.MIN_VALUE / 2
        lastOnset = null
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
     * loudness without smoothing, for [moanOnly]'s pause check. [pitchHz] is the voice's pitch
     * (0 if none), for [talkPitchHz].
     */
    fun update(
        level: Float,
        nowMs: Long,
        muteUntilMs: Long = 0L,
        voiced: Boolean = true,
        rawLevel: Float = level,
        pitchHz: Float = 0f,
    ): SwimInput {
        val t = threshold.coerceIn(0.05f, 0.95f)
        if (rawLevel < MOAN_QUIET) {
            if (quietSinceMs < 0) quietSinceMs = nowMs
            val quietFor = nowMs - quietSinceMs
            if (quietFor >= MOAN_GAP_MS) {
                lastGapMs = nowMs
                syllablesSinceGap = 0
            }
            if (quietFor >= talkQuietMs) lastTalkMs = Long.MIN_VALUE / 2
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

        // The pitch of the sound's start: one reading per ~20 ms mic chunk while it's loud and
        // voiced. Starts over when the voice stops or a new syllable can begin.
        if (voiced && pitchHz > 0f && level >= release && pitchCount < pitchReadings.coerceIn(1, MAX_PITCH_READINGS) &&
            nowMs - lastPitchAtMs >= PITCH_READING_MS
        ) {
            pitches[pitchCount++] = pitchHz
            lastPitchAtMs = nowMs
        }
        // A moan onset waiting on its pitch: decide once there are enough readings, the wait is
        // over, or the voice has stopped (a quick "ah!"), with whatever readings there are.
        // A word at talking pitch is only rejected: it doesn't lock like a run of syllables
        // does, so a moan right after a word still kicks.
        var kick: Float? = null
        if (pendingSinceMs >= 0 && (pitchCount >= pitchReadings || nowMs - pendingSinceMs >= PITCH_WAIT_MS || !voiceHeard)) {
            pendingSinceMs = -1L
            val pitch = medianPitch()
            lastOnsetPitchHz = pitch
            onsetCount++
            if (pitch <= 0f || pitch >= talkPitchHz * semitones(pitchMarginSt)) {
                lastOnset = Onset.KICK
                kick = kickFor(level, t)
            } else {
                lastOnset = Onset.TALK_PITCH
            }
        }
        if (!voiceHeard && pendingSinceMs < 0) pitchCount = 0

        if (armed) {
            valley = minOf(valley, level)
        } else {
            peak = maxOf(peak, level)
            if (level < release || level <= peak - REARM_DROP) {
                armed = true
                valley = level
                if (pendingSinceMs < 0) pitchCount = 0
            }
        }
        if (kick != null) return kicked(kick, level, nowMs)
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

        val onset = armed && voiceConfirmed && level - valley >= ONSET_RISE
        if (onset && !moanOnly && nowMs - lastKickMs >= refractoryMs) {
            kick = kickFor(level, t)
        } else if (onset && moanOnly && nowMs - lastOnsetMs >= refractoryMs) {
            // A new syllable. Kick only if it's the first since a pause and nobody's talking;
            // either way it's disarmed like a kick, so the next syllable is counted too.
            val first = syllablesSinceGap == 0
            syllablesSinceGap++
            if (!first) {
                lastTalkMs = nowMs
                pendingSinceMs = -1L // a moan still waiting on its pitch: it was talk after all
            }
            val outcome = when {
                !first -> Onset.SECOND_SYLLABLE
                nowMs - lastTalkMs < talkLockMs -> Onset.TALK_LOCK
                nowMs - lastGapMs > MOAN_LOOKBACK_MS -> Onset.NO_PAUSE
                else -> Onset.KICK
            }
            lastOnsetMs = nowMs
            if (outcome == Onset.KICK && talkPitchHz > 0f) {
                // Wait for the pitch (up to [PITCH_WAIT_MS]) before kicking.
                pendingSinceMs = nowMs
            } else {
                lastOnset = outcome
                lastOnsetPitchHz = medianPitch()
                onsetCount++
                if (outcome == Onset.KICK) kick = kickFor(level, t)
            }
            if (kick == null) {
                armed = false
                peak = level
                holdAllowed = false
            }
        }
        if (kick != null) return kicked(kick, level, nowMs)
        return SwimInput(kick = null, hold = if (!armed && (holdAllowed || !moanOnly)) level else 0f)
    }

    private fun kicked(kick: Float, level: Float, nowMs: Long): SwimInput {
        // Kicking at the onset (still armed) or after waiting for the pitch (peak tracked since).
        peak = if (armed) level else maxOf(peak, level)
        armed = false
        lastKickMs = nowMs
        holdAllowed = true
        return SwimInput(kick = kick, hold = 0f)
    }

    /**
     * Median of the onset's pitch readings. A reading far below the talking pitch is the
     * detector slipping down an octave (nobody talks that low), so it counts an octave up.
     */
    private fun medianPitch(): Float {
        if (pitchCount == 0) return 0f
        val sorted = FloatArray(pitchCount) { i ->
            val p = pitches[i]
            if (talkPitchHz > 0f && p < talkPitchHz / 1.6f) p * 2 else p
        }.apply { sort() }
        return sorted[pitchCount / 2]
    }

    private fun kickFor(level: Float, t: Float): Float {
        val over = ((level - t) / (1f - t)).coerceIn(0f, 1f)
        return 1f + 0.5f * over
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
        /** Moan-only: no kick for at most this long after talk or laughter... */
        const val TALK_LOCK_MS = 2500L
        /** Moan-only: ...or until this much quiet. */
        const val TALK_QUIET_MS = 1300L
        /**
         * Moan-only pitch check: how far above [talkPitchHz] a moan must start. [talkPitchFrom]
         * already takes the upper end of the talking voice, so no extra margin: on the voice lab
         * takes (each talk take used as a 6 s calibration), talk and single words went to 2 kicks
         * and every moan still kicked; a 1 semitone margin started losing fast ah-ah-ahs.
         */
        const val PITCH_MARGIN_ST = 0f
        /** Moan-only pitch check: readings to wait for (~20 ms each). */
        const val PITCH_READINGS = 3
        const val MAX_PITCH_READINGS = 8
        /** Moan-only pitch check: one reading per mic chunk, however often update() is called. */
        const val PITCH_READING_MS = 18L
        /** Moan-only pitch check: decide after this long even without enough readings. */
        const val PITCH_WAIT_MS = 120L

        fun semitones(st: Float): Float = Math.pow(2.0, st / 12.0).toFloat()

        /** Calibration: fewer voiced readings than this (~0.6 s of voice) means no talking pitch. */
        const val MIN_TALK_READINGS = 30

        /**
         * The talking pitch from calibration's pitch readings of loud, voiced speech: the upper
         * quarter of it (its 75th percentile), or 0 if there are too few readings. A sentence
         * starts high and falls, and the check looks at how each sound starts, so the middle of
         * the range would be too low. Readings an octave off (the detector slips) are folded back.
         */
        fun talkPitchFrom(readings: List<Float>): Float {
            val p = readings.filter { it > 0f }.sorted()
            if (p.size < MIN_TALK_READINGS) return 0f
            val median = p[p.size / 2]
            val folded = p.map { if (it > median * 1.6f) it / 2 else if (it < median / 1.6f) it * 2 else it }.sorted()
            return folded[(folded.size - 1) * 3 / 4]
        }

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
