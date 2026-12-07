package com.moaningfrog.ui

import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.moaningfrog.AppContainer
import com.moaningfrog.BuildConfig
import com.moaningfrog.DebugLaunch
import com.moaningfrog.audio.Sfx
import com.moaningfrog.audio.SwimInput
import com.moaningfrog.audio.VoiceController
import com.moaningfrog.data.Profile
import com.moaningfrog.data.Settings
import com.moaningfrog.data.remote.GroupInfo
import com.moaningfrog.data.remote.SubmitResult
import com.moaningfrog.data.remote.WeekId
import com.moaningfrog.game.DifficultyCurve
import com.moaningfrog.game.GameConfig
import com.moaningfrog.game.GameEngine
import com.moaningfrog.game.GameEvent
import com.moaningfrog.game.GameRenderer.drawPond
import com.moaningfrog.game.Phase
import com.moaningfrog.game.Skin
import com.moaningfrog.ui.components.BigButton
import com.moaningfrog.ui.components.ExtrudedText
import com.moaningfrog.ui.components.Panel
import com.moaningfrog.ui.components.SkinIcon
import com.moaningfrog.ui.components.SoftButton
import com.moaningfrog.ui.components.activeSkin
import com.moaningfrog.ui.components.SwimPrompt
import com.moaningfrog.ui.components.VolumeMeter
import com.moaningfrog.ui.components.rememberMicMeter
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

private data class RunResult(
    val score: Int,
    val level: Int,
    val best: Int,
    /** A new personal best (any run, home or group). */
    val newBest: Boolean,
    /** Beat the board's all-time best: the world's for a home run, the group's for a group run. */
    val newBoardBest: Boolean,
    /** Beat this week's best on that board. */
    val newWeekBest: Boolean,
    val online: String?,
    /** The group this run was played on; null for a home (world) run. */
    val group: String? = null,
    /** Skins this run's new best unlocked. */
    val unlocked: List<Skin> = emptyList(),
)

@Composable
fun GameScreen(
    container: AppContainer,
    settings: Settings,
    profile: Profile,
    micAllowed: Boolean,
    /** Played on this group: the run counts for its boards only. Null: a home run, for the world boards. */
    group: GroupInfo?,
    onExit: () -> Unit,
    onLeaderboard: () -> Unit,
) {
    BackHandler(onBack = onExit)
    val config = remember { GameConfig() }
    val useMic = micAllowed && !settings.tapMode
    // Debug builds also take taps alongside the mic: for emulators (no real mic) and screenshots.
    val tapAllowed = settings.tapMode || !micAllowed || BuildConfig.DEBUG
    val startLevel = if (BuildConfig.DEBUG) settings.debugStartLevel else 1
    val skin = settings.activeSkin()

    val meter = rememberMicMeter(enabled = useMic)
    val sfx = remember { Sfx() }
    DisposableEffect(Unit) { onDispose { sfx.release() } }
    sfx.enabled = settings.sfxOn

    val voice = remember { VoiceController() }
    voice.threshold = VoiceController.thresholdForSensitivity(settings.sensitivity)
    voice.voiceConfirmMs = if (settings.voiceRequired) VoiceController.VOICE_CONFIRM_MS else 0L
    voice.moanOnly = settings.moanOnly
    voice.talkPitchHz = settings.talkPitchHz

    val scope = rememberCoroutineScope()
    var viewSize by remember { mutableStateOf(IntSize.Zero) }
    var engine by remember { mutableStateOf<GameEngine?>(null) }
    var frame by remember { mutableLongStateOf(0L) }
    var volume by remember { mutableFloatStateOf(0f) }
    var phase by remember { mutableStateOf(Phase.Ready) }
    var score by remember { mutableIntStateOf(0) }
    var level by remember { mutableIntStateOf(startLevel) }
    var bannerLevel by remember { mutableIntStateOf(0) }
    var bannerUntil by remember { mutableLongStateOf(0L) }
    var showBanner by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<RunResult?>(null) }
    var pendingTap by remember { mutableStateOf(false) }

    // Build the engine once the view's aspect ratio is known.
    LaunchedEffect(viewSize, startLevel) {
        if (viewSize.width > 0 && viewSize.height > 0) {
            val worldWidth = viewSize.width.toFloat() / viewSize.height * config.worldHeight
            engine = GameEngine(worldWidth, config, startLevel = startLevel)
            voice.reset()
            result = null
        }
    }

    fun onRunEnded(runScore: Int, runLevel: Int) {
        scope.launch {
            val settingsRepo = container.settings
            val previousBest = settingsRepo.current().highScore
            val newBest = settingsRepo.recordRun(runScore, runLevel) // personal best + skins: every run
            val best = maxOf(previousBest, runScore)
            // Debug runs (starting past level 1) never count on a board.
            val debugRun = startLevel > 1
            val week = WeekId.current()
            val (boardBest, weekBest) = when {
                debugRun -> false to false
                group != null -> settingsRepo.recordGroupRun(group.code, runScore, runLevel, week).let { it.newBest to it.newWeekBest }
                else -> settingsRepo.recordWorldRun(runScore, runLevel) to settingsRepo.recordWeekRun(runScore, runLevel, week)
            }
            val submit = (boardBest || weekBest) && container.online != null
            val unlocked = if (newBest) Skin.newlyUnlocked(previousBest, runScore) else emptyList()
            val saving = if (group != null) "Saving to ${group.label}…" else "Saving to leaderboard…"
            result = RunResult(runScore, runLevel, best, newBest, boardBest, weekBest, if (submit) saving else null, group?.label, unlocked)
            if (submit) {
                val text = when (val r = container.submitRun(runScore, runLevel, allTime = boardBest, week = week.takeIf { weekBest }, groupCode = group?.code)) {
                    is SubmitResult.Synced -> if (group != null) {
                        listOfNotNull(r.allTimeRank?.let { "#$it in ${group.label}" }, r.weekRank?.let { "#$it this week" })
                            .joinToString(" · ").ifEmpty { "Saved to ${group.label}" }
                    } else {
                        listOfNotNull(r.weekRank?.let { "#$it this week" }, r.allTimeRank?.let { "#$it worldwide" })
                            .joinToString(" · ").ifEmpty { "Saved to the leaderboard" }
                    }
                    SubmitResult.SavedOffline -> "Saved offline – will sync when you're back online"
                    SubmitResult.NotSignedIn -> "Couldn't reach the leaderboard – your best is saved on this phone"
                    null -> null
                }
                result = result?.copy(online = text)
            }
        }
    }

    // Game loop: fixed 120 Hz simulation steps, one draw per display frame.
    LaunchedEffect(engine, useMic) {
        val e = engine ?: return@LaunchedEffect
        var last = 0L
        var acc = 0f
        var pendingKick: Float? = null
        while (isActive) {
            withFrameNanos { now ->
                val frameDt = if (last == 0L) 0f else ((now - last) / 1e9f).coerceAtMost(0.1f)
                last = now
                val nowMs = SystemClock.uptimeMillis()
                val norm = if (useMic) VoiceController.normalize(meter.db.value, settings.noiseFloorDb, settings.loudDb) else 0f
                val raw = if (useMic) VoiceController.normalize(meter.rawDb.value, settings.noiseFloorDb, settings.loudDb) else 0f
                val voiced = !settings.voiceRequired || meter.voiced.value
                // With voice-only on, the pitch check already rejects the game's own sounds, so no
                // mute: it used to swallow "ah"s right as an obstacle was passed.
                val muteUntil = if (settings.voiceRequired) 0L else sfx.muteUntilMs
                val input = if (useMic) voice.update(norm, nowMs, muteUntil, voiced, raw, meter.pitchHz.value) else SwimInput.None
                if (input.kick != null) pendingKick = input.kick
                if (pendingTap) {
                    pendingTap = false
                    pendingKick = 1.15f
                }
                if (DebugLaunch.autopilot > 0 && e.state.score < DebugLaunch.autopilot && autopilotKick(e, config)) {
                    pendingKick = 1.1f
                }
                acc += frameDt
                while (acc >= config.stepSeconds) {
                    val events = e.step(config.stepSeconds, pendingKick, input.hold)
                    pendingKick = null
                    for (ev in events) when (ev) {
                        is GameEvent.Kicked -> Unit // silent on purpose, see Sfx
                        is GameEvent.Scored -> sfx.play(Sfx.Sound.Plink)
                        is GameEvent.LevelUp -> {
                            sfx.play(Sfx.Sound.Chime)
                            bannerLevel = ev.level
                            bannerUntil = nowMs + 1600
                        }
                        is GameEvent.Died -> {
                            sfx.play(Sfx.Sound.Bonk)
                            onRunEnded(ev.score, ev.level)
                        }
                        GameEvent.Started, GameEvent.Restarted -> {
                            result = null
                            bannerUntil = 0L
                        }
                    }
                    acc -= config.stepSeconds
                }
                volume = norm
                showBanner = nowMs < bannerUntil && e.state.phase == Phase.Playing
                phase = e.state.phase
                score = e.state.score
                level = e.state.level
                frame++
            }
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(PondDeep)
            .onSizeChanged { viewSize = it }
            .pointerInput(tapAllowed) {
                detectTapGestures { if (tapAllowed) pendingTap = true }
            },
    ) {
        // Its own layer: redrawing the pond every frame then leaves the HUD above it alone.
        Canvas(Modifier.fillMaxSize().graphicsLayer()) {
            if (frame < 0L) return@Canvas // reading frame redraws every display frame
            engine?.let { drawPond(it.state, config, volume, skin) }
        }

        Box(Modifier.fillMaxSize().safeDrawingPadding()) {
            // HUD: level and speed (left), score (center), voice meter (right).
            Column(Modifier.align(Alignment.TopStart).padding(16.dp)) {
                Text("Level $level", color = Color.White, style = MaterialTheme.typography.titleMedium.copy(shadow = HudShadow))
                Text(
                    "Speed ×" + "%.2f".format(DifficultyCurve.speedMultiplier(level)),
                    color = Sun,
                    style = MaterialTheme.typography.bodyMedium.copy(shadow = HudShadow),
                )
            }
            ExtrudedText(
                "$score",
                TextStyle(fontSize = 64.sp, fontWeight = FontWeight.Black),
                Modifier.align(Alignment.TopCenter).padding(top = 28.dp),
            )
            if (useMic) {
                VolumeMeter(
                    level = { volume },
                    threshold = voice.threshold,
                    modifier = Modifier.align(Alignment.CenterEnd).padding(end = 12.dp).width(16.dp).height(180.dp),
                )
            }

            if (phase == Phase.Ready) {
                SwimPrompt(useMic, Modifier.align(Alignment.Center).padding(top = 240.dp))
            }

            AnimatedVisibility(
                visible = showBanner,
                modifier = Modifier.align(Alignment.Center),
                enter = fadeIn() + scaleIn(initialScale = 0.6f),
                exit = fadeOut(),
            ) {
                // Tips back from leaning away as it pops in.
                val tilt = remember { Animatable(55f) }
                LaunchedEffect(Unit) { tilt.animateTo(0f, spring(dampingRatio = 0.45f, stiffness = 300f)) }
                Column(
                    Modifier.graphicsLayer { rotationX = tilt.value; cameraDistance = 12f * density },
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    ExtrudedText("Level $bannerLevel!", TextStyle(fontSize = 48.sp, fontWeight = FontWeight.Black), color = Sun, depthColor = SunDeep)
                    Text("Faster!", color = Color.White, style = MaterialTheme.typography.titleLarge.copy(shadow = HudShadow))
                }
            }

            val r = result
            if (phase == Phase.Dead && r != null) {
                GameOverPanel(
                    result = r,
                    voiceRetry = useMic,
                    modifier = Modifier.align(Alignment.Center).padding(24.dp),
                    onRetry = {
                        engine?.reset()
                        voice.reset()
                        result = null
                    },
                    onLeaderboard = onLeaderboard,
                    onMenu = onExit,
                )
            }
        }
    }
}

@Composable
private fun GameOverPanel(
    result: RunResult,
    voiceRetry: Boolean,
    modifier: Modifier,
    onRetry: () -> Unit,
    onLeaderboard: () -> Unit,
    onMenu: () -> Unit,
) {
    // Flips up toward you like a card when the run ends.
    val flip = remember { Animatable(70f) }
    LaunchedEffect(Unit) { flip.animateTo(0f, spring(dampingRatio = 0.6f, stiffness = 220f)) }
    Panel(
        modifier.graphicsLayer {
            rotationX = flip.value
            cameraDistance = 14f * density
            transformOrigin = TransformOrigin(0.5f, 1f)
        },
        tint = PondDeep.copy(alpha = 0.8f),
    ) {
        ExtrudedText("Game over", MaterialTheme.typography.displayMedium, Modifier.fillMaxWidth(), layers = 5, textAlign = TextAlign.Center)
        result.group?.let {
            Text("Playing for $it", color = PondLight, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            Stat("Obstacles", "${result.score}")
            Stat("Level", "${result.level}")
            Stat("Best", "${result.best}")
        }
        val cheer = when {
            result.newBest -> "New personal best!"
            result.newBoardBest && result.group != null -> "Your best in ${result.group}!"
            result.newWeekBest -> "Your best this week!"
            else -> null
        }
        cheer?.let { Text(it, color = Sun, style = MaterialTheme.typography.titleLarge, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center) }
        for (skin in result.unlocked) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                SkinIcon(skin, 44.dp)
                Text("New skin: ${skin.displayName}!", color = Lily, style = MaterialTheme.typography.titleMedium)
            }
        }
        if (result.unlocked.isNotEmpty()) {
            Text("Pick it on the menu.", color = Color.White.copy(alpha = 0.7f), modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
        }
        result.online?.let {
            Text(it, color = PondLight, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
        }
        BigButton("Retry", onRetry)
        if (voiceRetry) {
            Text("…or just make a sound", color = Color.White.copy(alpha = 0.7f), modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
        }
        SoftButton(if (result.group != null) "Group board" else "Leaderboard", onLeaderboard)
        SoftButton("Menu", onMenu)
    }
}

@Composable
private fun Stat(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        ExtrudedText(value, TextStyle(fontSize = 34.sp, fontWeight = FontWeight.Black), layers = 3)
        Text(label, color = PondLight)
    }
}

/** A hard drop shadow under HUD text, so it reads over the moving pond (no blur: it draws every frame). */
private val HudShadow = Shadow(Color.Black.copy(alpha = 0.45f), offset = Offset(0f, 4f))

/** The dark gold under the extruded "Level N!" banner. */
private val SunDeep = Color(0xFF8A5A00)

/** Debug autopilot ([DebugLaunch]): kick when the tadpole has sunk below the next gap's middle. */
private fun autopilotKick(e: GameEngine, config: GameConfig): Boolean {
    val st = e.state
    val t = st.tadpole
    if (st.phase == Phase.Ready) return true
    if (st.phase != Phase.Playing) return false
    val next = st.obstacles.firstOrNull { it.x + config.obstacleWidth > t.x - config.tadpoleRadius }
    val target = next?.gapCenter ?: (config.worldHeight * 0.45f)
    return t.y > target + config.tadpoleRadius * 0.5f && t.vy > 0f
}
