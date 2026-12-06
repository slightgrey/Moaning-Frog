package com.moaningfrog.game

/** The practice tutorial's lessons, in order. */
enum class TutorialStep { Kick, Hold, Sink, Done }

/**
 * Tracks the tutorial: kick a few times, hold a sound, then stay quiet and sink.
 * Pure and testable: feed it what happened each frame.
 */
class TutorialProgress(
    val kicksNeeded: Int = 3,
    /** Seconds of held sound needed, in total. */
    val holdNeeded: Float = 1.5f,
    /** Seconds of unbroken quiet needed. */
    val quietNeeded: Float = 1.2f,
) {
    var step: TutorialStep = TutorialStep.Kick
        private set
    var kicks: Int = 0
        private set
    private var held = 0f
    private var quiet = 0f

    /** 0..1, how far along the current step is. */
    val stepProgress: Float
        get() = when (step) {
            TutorialStep.Kick -> kicks.toFloat() / kicksNeeded
            TutorialStep.Hold -> held / holdNeeded
            TutorialStep.Sink -> quiet / quietNeeded
            TutorialStep.Done -> 1f
        }.coerceIn(0f, 1f)

    /** 1-based number of the current lesson, for "Step 2 of 3". */
    val stepNumber: Int get() = minOf(step.ordinal + 1, LESSONS)

    fun reset() {
        step = TutorialStep.Kick
        kicks = 0
        held = 0f
        quiet = 0f
    }

    /**
     * Call once per frame. [kicked]: the tadpole kicked this frame. [hold]: held-sound strength.
     * Returns true when this frame finished a step.
     */
    fun update(dt: Float, kicked: Boolean, hold: Float): Boolean {
        val before = step
        when (step) {
            TutorialStep.Kick -> if (kicked && ++kicks >= kicksNeeded) step = TutorialStep.Hold
            TutorialStep.Hold -> {
                if (hold > 0f) held += dt
                if (held >= holdNeeded) step = TutorialStep.Sink
            }
            TutorialStep.Sink -> {
                // Any sound starts the count again: the lesson is to stay quiet.
                quiet = if (kicked || hold > 0f) 0f else quiet + dt
                if (quiet >= quietNeeded) step = TutorialStep.Done
            }
            TutorialStep.Done -> Unit
        }
        return step != before
    }

    companion object {
        const val LESSONS = 3
    }
}
