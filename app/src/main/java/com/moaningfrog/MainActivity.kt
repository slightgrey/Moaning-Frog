package com.moaningfrog

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings as AndroidSettings
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.compose.LifecycleEventEffect
import kotlinx.coroutines.launch
import com.moaningfrog.data.Profile
import com.moaningfrog.data.Settings
import com.moaningfrog.ui.CalibrationScreen
import com.moaningfrog.ui.CreditsScreen
import com.moaningfrog.ui.GameScreen
import com.moaningfrog.ui.GroupDetailScreen
import com.moaningfrog.ui.GroupsScreen
import com.moaningfrog.ui.LeaderboardScreen
import com.moaningfrog.ui.MenuScreen
import com.moaningfrog.ui.OnboardingScreen
import com.moaningfrog.ui.SettingsScreen
import com.moaningfrog.ui.VoiceLabScreen
import com.moaningfrog.ui.TutorialScreen
import com.moaningfrog.ui.MoaningFrogTheme
import com.moaningfrog.ui.components.PondBackground

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        WindowCompat.getInsetsController(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val container = (application as MoaningFrogApp).container
        DebugLaunch.read(intent)
        setContent { MoaningFrogTheme { AppRoot(container) } }
        com.moaningfrog.update.AppUpdater.checkIfDue(this) // at most every 12 h, silent when offline
        if (BuildConfig.DEBUG && intent.getBooleanExtra("sfx_probe", false)) {
            com.moaningfrog.audio.SfxProbe.run(this, lifecycleScope)
        }
    }
}

internal enum class Screen { Onboarding, Menu, Calibrate, Tutorial, Game, Leaderboard, Groups, GroupDetail, Settings, Credits, VoiceLab }

private fun Context.micGranted() =
    ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

@Composable
private fun AppRoot(container: AppContainer) {
    val settings by container.settings.settings.collectAsState(initial = null)
    val profile by container.profile.profile.collectAsState(initial = null)
    val s = settings
    val p = profile
    if (s == null || p == null) {
        PondBackground { }
        return
    }
    // Debug screenshots can show demo groups instead of the phone's own.
    Navigation(container, s, DebugLaunch.groups?.let { p.copy(groups = it) } ?: p)
}

@Composable
private fun Navigation(container: AppContainer, settings: Settings, profile: Profile) {
    val context = LocalContext.current
    var screen by rememberSaveable {
        val debugScreen = DebugLaunch.screen?.let { name -> Screen.entries.firstOrNull { it.name == name } }
        mutableStateOf(debugScreen ?: if (profile.hasNickname) Screen.Menu else Screen.Onboarding)
    }
    var calibrateReturnsTo by rememberSaveable { mutableStateOf(Screen.Game) }
    var openGroup by rememberSaveable { mutableStateOf(DebugLaunch.group ?: "") } // the group shown on GroupDetail
    var playGroup by rememberSaveable { mutableStateOf("") } // the group the next run is for; "" = the world
    var micAllowed by remember { mutableStateOf(context.micGranted()) }
    var showDenied by remember { mutableStateOf(false) }

    // The player may grant the permission in system settings and come back.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { micAllowed = context.micGranted() }

    // Set when "How to play" asked for the mic, so the permission result goes to practice.
    var practiceRequested by rememberSaveable { mutableStateOf(false) }

    /**
     * Voice players see the practice tutorial before their first game ([practice] forces it).
     * Anything voice-based needs a calibrated mic first; tap-mode games don't.
     */
    fun startPlaying(practice: Boolean = false) {
        val next = if (practice || (!settings.tapMode && !settings.tutorialDone)) Screen.Tutorial else Screen.Game
        screen = if (settings.calibrated || (settings.tapMode && next == Screen.Game)) next else {
            calibrateReturnsTo = next
            Screen.Calibrate
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        micAllowed = granted
        if (granted) startPlaying(practiceRequested) else showDenied = true
    }

    fun play(practice: Boolean = false) {
        practiceRequested = practice
        if (micAllowed || (settings.tapMode && !practice)) startPlaying(practice)
        else permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
    }

    if (screen != Screen.Menu && screen != Screen.Onboarding) {
        BackHandler { screen = if (screen == Screen.GroupDetail) Screen.Groups else Screen.Menu }
    }

    when (screen) {
        Screen.Onboarding -> OnboardingScreen(container, profile, onFinished = { screen = Screen.Menu })
        Screen.Menu -> MenuScreen(
            settings = settings,
            profile = profile,
            onlineAvailable = container.online != null,
            onPlay = {
                playGroup = ""
                play()
            },
            onPractice = {
                playGroup = ""
                play(practice = true)
            },
            onLeaderboard = { screen = Screen.Leaderboard },
            onGroups = { screen = Screen.Groups },
            onSettings = { screen = Screen.Settings },
            onCredits = { screen = Screen.Credits },
            onPickSkin = { skin ->
                container.appScope.launch {
                    container.settings.setSkin(skin.id)
                    container.syncLocalBest() // show the new look on the leaderboard
                }
            },
        )
        Screen.Calibrate -> CalibrationScreen(
            repo = container.settings,
            settings = settings,
            onDone = { screen = calibrateReturnsTo },
            onBack = { screen = if (calibrateReturnsTo == Screen.Settings) Screen.Settings else Screen.Menu },
        )
        Screen.Game -> GameScreen(
            container = container,
            settings = settings,
            profile = profile,
            micAllowed = micAllowed,
            group = profile.group(playGroup),
            onExit = { screen = Screen.Menu },
            onLeaderboard = {
                if (profile.group(playGroup) != null) {
                    openGroup = playGroup
                    screen = Screen.GroupDetail
                } else {
                    screen = Screen.Leaderboard
                }
            },
        )
        Screen.Tutorial -> TutorialScreen(
            settings = settings,
            micAllowed = micAllowed,
            onMarkDone = { if (!settings.tutorialDone) container.appScope.launch { container.settings.setTutorialDone(true) } },
            onPlay = { screen = Screen.Game },
            onExit = { screen = Screen.Menu },
        )
        Screen.Leaderboard -> LeaderboardScreen(container.online, settings, onBack = { screen = Screen.Menu })
        Screen.Groups -> GroupsScreen(
            container,
            profile,
            onOpen = { code ->
                openGroup = code
                screen = Screen.GroupDetail
            },
            onBack = { screen = Screen.Menu },
        )
        Screen.GroupDetail -> GroupDetailScreen(
            container,
            profile,
            openGroup,
            onPlay = { code ->
                playGroup = code
                play()
            },
            onBack = { screen = Screen.Groups },
        )
        Screen.Credits -> CreditsScreen(onBack = { screen = Screen.Menu })
        Screen.Settings -> SettingsScreen(
            container = container,
            settings = settings,
            profile = profile,
            micAllowed = micAllowed,
            onCalibrate = {
                calibrateReturnsTo = Screen.Settings
                screen = Screen.Calibrate
            },
            onVoiceLab = { screen = Screen.VoiceLab },
            onBack = { screen = Screen.Menu },
        )
        Screen.VoiceLab -> VoiceLabScreen(settings = settings, micAllowed = micAllowed, onBack = { screen = Screen.Settings })
    }

    if (showDenied) {
        AlertDialog(
            onDismissRequest = { showDenied = false },
            title = { Text("Moaning Frog needs to hear you") },
            text = { Text("Your voice makes the tadpole swim. Allow the microphone in Settings, or play with taps instead.") },
            confirmButton = {
                TextButton(onClick = {
                    showDenied = false
                    context.startActivity(
                        Intent(AndroidSettings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)),
                    )
                }) { Text("Open settings") }
            },
            dismissButton = {
                TextButton(onClick = {
                    showDenied = false
                    screen = Screen.Game
                }) { Text("Play with taps") }
            },
        )
    }
}
