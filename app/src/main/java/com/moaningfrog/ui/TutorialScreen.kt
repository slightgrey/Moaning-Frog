package com.moaningfrog.ui

import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.moaningfrog.audio.Sfx
import com.moaningfrog.audio.SwimInput
import com.moaningfrog.audio.VoiceController
import com.moaningfrog.data.Settings
import com.moaningfrog.game.GameConfig
import com.moaningfrog.game.GameEngine
import com.moaningfrog.game.GameEvent
import com.moaningfrog.game.GameRenderer.drawPond
import com.moaningfrog.game.TutorialProgress
import com.moaningfrog.game.TutorialStep
import com.moaningfrog.ui.components.BigButton
import com.moaningfrog.ui.components.ExtrudedText
import com.moaningfrog.ui.components.Panel
import com.moaningfrog.ui.components.SoftButton
import com.moaningfrog.ui.components.activeSkin
import com.moaningfrog.ui.components.VolumeMeter
import com.moaningfrog.ui.components.rememberMicMeter
import kotlinx.coroutines.isActive

/** How long the "Nice!" card shows between lessons. */
private const val CHEER_MS = 1100L

/**
 * Practice pond: three short lessons (kick, hold, stay quiet) in a pond with no obstacles,
 * using the same mic, voice logic and physics as the real game. Nothing here is scored.
 */
@Composable
fun TutorialScreen(
    settings: Settings,
    micAllowed: Boolean,
    /** Finished or skipped: the tutorial won't show again before games. */
    onMarkDone: () -> Unit,
    onPlay: () -> Unit,
    onExit: () -> Unit,
) {
    BackHandler(onBack = onExit)
    val config = remember { GameConfig() }
    val meter = rememberMicMeter(enabled = micAllowed)
    val sfx = remember { Sfx() }
    DisposableEffect(Unit) { onDispose { sfx.release() } }
    sfx.enabled = settings.sfxOn

    val voice = remember { VoiceController() }
    voice.threshold = VoiceController.thresholdForSensitivity(settings.sensitivity)
    voice.voiceConfirmMs = if (settings.voiceRequired) VoiceController.VOICE_CONFIRM_MS else 0L
    voice.moanOnly = settings.moanOnly
    voice.talkPitchHz = settings.talkPitchHz
    val progress = remember { TutorialProgress() }

    var viewSize by remember { mutableStateOf(IntSize.Zero) }
    var engine by remember { mutableStateOf<GameEngine?>(null) }
    var frame by remember { mutableLongStateOf(0L) }
    var volume by remember { mutableFloatStateOf(0f) }
    var step by remember { mutableStateOf(TutorialStep.Kick) }
    var stepProgress by remember { mutableFloatStateOf(0f) }
    var cheerUntil by remember { mutableLongStateOf(0L) }
    var cheering by remember { mutableStateOf(false) }

    LaunchedEffect(viewSize) {
        if (viewSize.width > 0 && viewSize.height > 0) {
            val worldWidth = viewSize.width.toFloat() / viewSize.height * config.worldHeight
            engine = GameEngine(worldWidth, config, practice = true)
            voice.reset()
        }
    }

    LaunchedEffect(step) { if (step == TutorialStep.Done) onMarkDone() }

    // Same fixed-step loop as the game, plus the lesson tracker.
    LaunchedEffect(engine, micAllowed) {
        val e = engine ?: return@LaunchedEffect
        var last = 0L
        var acc = 0f
        var pendingKick: Float? = null
        while (isActive) {
            withFrameNanos { now ->
                val frameDt = if (last == 0L) 0f else ((now - last) / 1e9f).coerceAtMost(0.1f)
                last = now
                val nowMs = SystemClock.uptimeMillis()
                val norm = if (micAllowed) VoiceController.normalize(meter.db.value, settings.noiseFloorDb, settings.loudDb) else 0f
                val raw = if (micAllowed) VoiceController.normalize(meter.rawDb.value, settings.noiseFloorDb, settings.loudDb) else 0f
                val voiced = !settings.voiceRequired || meter.voiced.value
                val input = if (micAllowed) voice.update(norm, nowMs, 0L, voiced, raw, meter.pitchHz.value) else SwimInput.None
                if (input.kick != null) pendingKick = input.kick
                var kicked = false
                acc += frameDt
                while (acc >= config.stepSeconds) {
                    val events = e.step(config.stepSeconds, pendingKick, input.hold)
                    pendingKick = null
                    if (events.any { it is GameEvent.Kicked }) kicked = true
                    acc -= config.stepSeconds
                }
                // Lessons wait while the "Nice!" card is up, so a lesson can't be done by accident.
                if (nowMs >= cheerUntil && progress.update(frameDt, kicked, input.hold)) {
                    sfx.play(if (progress.step == TutorialStep.Done) Sfx.Sound.Chime else Sfx.Sound.Plink)
                    if (progress.step != TutorialStep.Done) cheerUntil = nowMs + CHEER_MS
                }
                cheering = nowMs < cheerUntil
                step = progress.step
                stepProgress = progress.stepProgress
                volume = norm
                frame++
            }
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(PondDeep)
            .onSizeChanged { viewSize = it },
    ) {
        // Its own layer: redrawing the pond every frame then leaves the HUD above it alone.
        Canvas(Modifier.fillMaxSize().graphicsLayer()) {
            if (frame < 0L) return@Canvas // reading frame redraws every display frame
            engine?.let { drawPond(it.state, config, volume, settings.activeSkin()) }
        }

        Box(Modifier.fillMaxSize().safeDrawingPadding()) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = onExit) { Text("‹ Back", color = Color.White) }
                    ExtrudedText(
                        "Practice",
                        MaterialTheme.typography.titleLarge,
                        Modifier.weight(1f),
                        layers = 3,
                        textAlign = TextAlign.Center,
                    )
                    if (step != TutorialStep.Done) {
                        TextButton(onClick = {
                            onMarkDone()
                            onPlay()
                        }) { Text("Skip ›", color = Color.White) }
                    } else {
                        Spacer(Modifier.width(72.dp)) // keeps the title centered
                    }
                }
                if (step != TutorialStep.Done) {
                    StepDots(current = progress.stepNumber, cheering = cheering, Modifier.align(Alignment.CenterHorizontally).padding(vertical = 8.dp))
                    AnimatedContent(
                        targetState = if (cheering) null else step,
                        transitionSpec = { (fadeIn() + scaleIn(initialScale = 0.9f)) togetherWith fadeOut() },
                        label = "lesson",
                    ) { s ->
                        if (s == null) CheerCard() else LessonCard(s, stepProgress, progress.kicks, progress.kicksNeeded)
                    }
                }
            }

            if (micAllowed && step != TutorialStep.Done) {
                VolumeMeter(
                    level = { volume },
                    threshold = voice.threshold,
                    modifier = Modifier.align(Alignment.CenterEnd).padding(end = 12.dp).width(16.dp).height(180.dp),
                )
            }

            if (!micAllowed) {
                Panel(Modifier.align(Alignment.Center).padding(24.dp)) {
                    Text("Practice needs the microphone.", style = MaterialTheme.typography.titleMedium, color = Color.White)
                    Text("Allow it in your phone's settings, or play with taps.", color = PondLight)
                    SoftButton("Back", onExit)
                }
            }

            if (step == TutorialStep.Done) {
                Panel(Modifier.align(Alignment.Center).padding(24.dp)) {
                    Text("You're ready!", style = MaterialTheme.typography.headlineMedium, color = Lily, fontWeight = FontWeight.Black)
                    Text(
                        "Now swim through the gaps between the reeds, roots and rocks, and don't touch the bottom. " +
                            "Every 10 you pass is a new level, and the pond gets faster.",
                        color = Color.White,
                    )
                    BigButton("Play for real", onPlay)
                    SoftButton("Practice again", onClick = {
                        progress.reset()
                        engine?.reset()
                        voice.reset()
                        cheerUntil = 0L
                        step = TutorialStep.Kick
                    })
                }
            }
        }
    }
}

/** Lesson dots: finished ones green, the current one larger and yellow (dimmed while cheering). */
@Composable
private fun StepDots(current: Int, cheering: Boolean, modifier: Modifier = Modifier) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        for (i in 1..TutorialProgress.LESSONS) {
            val color = when {
                i < current -> Lily
                i == current -> if (cheering) Sun.copy(alpha = 0.5f) else Sun
                else -> Color.White.copy(alpha = 0.35f)
            }
            Box(Modifier.size(if (i == current) 14.dp else 10.dp).background(color, CircleShape))
        }
        Text("Step $current of ${TutorialProgress.LESSONS}", color = Color.White, modifier = Modifier.padding(start = 6.dp))
    }
}

@Composable
private fun LessonCard(step: TutorialStep, progress: Float, kicks: Int, kicksNeeded: Int) {
    val (title, body, count) = when (step) {
        TutorialStep.Kick -> Triple(
            "Say \"ah!\"",
            "A short sound is a swim kick. Louder kicks harder.",
            "Kicks: $kicks of $kicksNeeded",
        )
        TutorialStep.Hold -> Triple(
            "Hold \"aaaaah…\"",
            "Keep the sound going and the tadpole sinks slowly. Fill the bar.",
            null,
        )
        TutorialStep.Sink -> Triple(
            "Now stay quiet",
            "Silence lets the tadpole sink. In the real game, don't let it touch the bottom!",
            null,
        )
        TutorialStep.Done -> Triple("", "", null)
    }
    Panel {
        Text(title, style = MaterialTheme.typography.headlineMedium, color = Sun, fontWeight = FontWeight.Black)
        Text(body, color = Color.White, style = MaterialTheme.typography.bodyLarge)
        if (count != null) Text(count, color = Lily, style = MaterialTheme.typography.titleMedium)
        LinearProgressIndicator(
            progress = { progress },
            modifier = Modifier.fillMaxWidth().height(10.dp),
            color = Lily,
            trackColor = Color.White.copy(alpha = 0.2f),
        )
    }
}

@Composable
private fun CheerCard() {
    Panel {
        Text("Nice!", style = MaterialTheme.typography.headlineMedium, color = Lily, fontWeight = FontWeight.Black)
        Text("Next one…", color = Color.White)
    }
}
