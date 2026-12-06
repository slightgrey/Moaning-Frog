package com.teamlamian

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
import androidx.lifecycle.compose.LifecycleEventEffect
import com.teamlamian.data.Profile
import com.teamlamian.data.Settings
import com.teamlamian.ui.CalibrationScreen
import com.teamlamian.ui.GameScreen
import com.teamlamian.ui.LeaderboardScreen
import com.teamlamian.ui.MenuScreen
import com.teamlamian.ui.OnboardingScreen
import com.teamlamian.ui.SettingsScreen
import com.teamlamian.ui.TeamLamianTheme
import com.teamlamian.ui.components.PondBackground

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        WindowCompat.getInsetsController(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val container = (application as TeamLamianApp).container
        setContent { TeamLamianTheme { AppRoot(container) } }
    }
}

private enum class Screen { Onboarding, Menu, Calibrate, Game, Leaderboard, Settings }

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
    Navigation(container, s, p)
}

@Composable
private fun Navigation(container: AppContainer, settings: Settings, profile: Profile) {
    val context = LocalContext.current
    var screen by rememberSaveable { mutableStateOf(if (profile.hasNickname) Screen.Menu else Screen.Onboarding) }
    var calibrateReturnsTo by rememberSaveable { mutableStateOf(Screen.Game) }
    var micAllowed by remember { mutableStateOf(context.micGranted()) }
    var showDenied by remember { mutableStateOf(false) }

    // The player may grant the permission in system settings and come back.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { micAllowed = context.micGranted() }

    fun startPlaying() {
        screen = if (settings.calibrated || settings.tapMode) Screen.Game else {
            calibrateReturnsTo = Screen.Game
            Screen.Calibrate
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        micAllowed = granted
        if (granted) startPlaying() else showDenied = true
    }

    fun play() {
        if (micAllowed || settings.tapMode) startPlaying()
        else permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
    }

    if (screen != Screen.Menu && screen != Screen.Onboarding) {
        BackHandler { screen = Screen.Menu }
    }

    when (screen) {
        Screen.Onboarding -> OnboardingScreen(container, profile, onFinished = { screen = Screen.Menu })
        Screen.Menu -> MenuScreen(
            settings = settings,
            profile = profile,
            onlineAvailable = container.online != null,
            onPlay = ::play,
            onLeaderboard = { screen = Screen.Leaderboard },
            onSettings = { screen = Screen.Settings },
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
            onExit = { screen = Screen.Menu },
            onLeaderboard = { screen = Screen.Leaderboard },
        )
        Screen.Leaderboard -> LeaderboardScreen(container.online, profile, settings, onBack = { screen = Screen.Menu })
        Screen.Settings -> SettingsScreen(
            container = container,
            settings = settings,
            profile = profile,
            micAllowed = micAllowed,
            onCalibrate = {
                calibrateReturnsTo = Screen.Settings
                screen = Screen.Calibrate
            },
            onBack = { screen = Screen.Menu },
        )
    }

    if (showDenied) {
        AlertDialog(
            onDismissRequest = { showDenied = false },
            title = { Text("Team Lamian needs to hear you") },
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
