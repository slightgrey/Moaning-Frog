package com.moaningfrog.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.moaningfrog.AppContainer
import com.moaningfrog.BuildConfig
import com.moaningfrog.audio.VoiceController
import com.moaningfrog.data.Profile
import com.moaningfrog.data.ProfileRepository
import com.moaningfrog.data.Settings
import com.moaningfrog.ui.components.Panel
import com.moaningfrog.ui.components.ScreenScaffold
import com.moaningfrog.ui.components.SoftButton
import com.moaningfrog.ui.components.VolumeMeter
import com.moaningfrog.ui.components.rememberMicMeter
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(
    container: AppContainer,
    settings: Settings,
    profile: Profile,
    micAllowed: Boolean,
    onCalibrate: () -> Unit,
    onVoiceLab: () -> Unit,
    onBack: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val online = container.online

    ScreenScaffold(title = "Settings", onBack = onBack) {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            // --- Profile
            var name by remember(profile.nickname) { mutableStateOf(profile.nickname) }
            Panel {
                Text("Nickname", style = MaterialTheme.typography.titleMedium, color = Color.White)
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(ProfileRepository.MAX_NICKNAME) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                val changed = ProfileRepository.cleanNickname(name) != profile.nickname
                SoftButton("Save nickname", enabled = changed && ProfileRepository.isValidNickname(name), onClick = {
                    scope.launch {
                        container.profile.setNickname(name)
                        container.syncLocalBest() // refresh the name on the boards
                    }
                })
            }

            // --- Group
            if (online != null) {
                var picking by remember { mutableStateOf(false) }
                if (profile.hasGroup && !picking) {
                    Panel {
                        Text("Group", style = MaterialTheme.typography.titleMedium, color = Color.White)
                        Text(profile.groupLabel, style = MaterialTheme.typography.headlineMedium, color = Sun)
                        if (profile.groupName.isNotBlank()) Text("Code: ${profile.groupCode}", color = Color.White)
                        ShareCodeButton(profile.groupCode, profile.groupName)
                        SoftButton("Change group", onClick = { picking = true })
                        SoftButton("Leave group", onClick = { scope.launch { container.profile.setGroup("") } })
                    }
                } else {
                    GroupPicker(online) { code, groupName, _ ->
                        scope.launch {
                            container.profile.setGroup(code, groupName)
                            container.syncLocalBest()
                            picking = false
                        }
                    }
                    if (picking) TextButton(onClick = { picking = false }) { Text("Cancel", color = Color.White) }
                }
            } else {
                Panel { Text("Online leaderboard not set up in this build.", color = PondLight) }
            }

            // --- Voice
            val meter = rememberMicMeter(enabled = micAllowed)
            val db by meter.db.collectAsState()
            var sensitivity by remember(settings.sensitivity) { mutableFloatStateOf(settings.sensitivity) }
            val threshold = VoiceController.thresholdForSensitivity(sensitivity)
            Panel {
                Text("Voice sensitivity", style = MaterialTheme.typography.titleMedium, color = Color.White)
                Text("Higher = quieter sounds make the tadpole kick.", color = PondLight)
                Slider(
                    value = sensitivity,
                    onValueChange = { sensitivity = it },
                    onValueChangeFinished = { scope.launch { container.settings.setSensitivity(sensitivity) } },
                )
                if (micAllowed) {
                    VolumeMeter(
                        VoiceController.normalize(db, settings.noiseFloorDb, settings.loudDb),
                        threshold,
                        Modifier.fillMaxWidth().height(22.dp),
                        vertical = false,
                    )
                    Text("Make a sound: cross the red line to kick.", color = Color.White)
                } else {
                    Text("Microphone permission is off – the game uses taps.", color = Sun)
                }
                SoftButton("Re-run voice calibration", onClick = onCalibrate, enabled = micAllowed)
            }

            // --- Toggles
            Panel {
                ToggleRow("Moan only", settings.moanOnly) { v -> scope.launch { container.settings.setMoanOnly(v) } }
                Text(
                    "Only ahh… and mmm… kick – talking and laughing don't. Leave a tiny pause between moans. After talking, the tadpole waits a moment before it listens again.",
                    color = PondLight,
                    style = MaterialTheme.typography.bodySmall,
                )
                if (!settings.moanOnly) {
                    ToggleRow("Only my voice makes kicks", settings.voiceOnly) { v -> scope.launch { container.settings.setVoiceOnly(v) } }
                    Text(
                        "Claps, knocks and other noises are ignored. Turn this off if your voice doesn't register.",
                        color = PondLight,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                ToggleRow("Sound effects", settings.sfxOn) { v -> scope.launch { container.settings.setSfxOn(v) } }
                ToggleRow("Tap to swim (no voice)", settings.tapMode) { v -> scope.launch { container.settings.setTapMode(v) } }
            }

            // --- Debug: jump straight to a faster level to test the speed-up.
            if (BuildConfig.DEBUG) {
                var startLevel by remember(settings.debugStartLevel) { mutableFloatStateOf(settings.debugStartLevel.toFloat()) }
                Panel {
                    Text("Debug: start at level ${startLevel.toInt()}", style = MaterialTheme.typography.titleMedium, color = Color.White)
                    Text("Debug runs are not sent to the leaderboard.", color = PondLight)
                    Slider(
                        value = startLevel,
                        onValueChange = { startLevel = it },
                        valueRange = 1f..15f,
                        steps = 13,
                        onValueChangeFinished = { scope.launch { container.settings.setDebugStartLevel(startLevel.toInt()) } },
                    )
                }
                SoftButton("Debug: voice lab (record samples)", onClick = onVoiceLab)
            }

            // --- Reset
            var confirmReset by remember { mutableStateOf(false) }
            SoftButton("Reset my best score on this phone", onClick = { confirmReset = true })
            if (confirmReset) {
                AlertDialog(
                    onDismissRequest = { confirmReset = false },
                    title = { Text("Reset best score?") },
                    text = { Text("This clears your best on this phone. Leaderboard scores stay.") },
                    confirmButton = {
                        TextButton(onClick = {
                            scope.launch { container.settings.resetHighScore() }
                            confirmReset = false
                        }) { Text("Reset") }
                    },
                    dismissButton = { TextButton(onClick = { confirmReset = false }) { Text("Cancel") } },
                )
            }
        }
    }
}

@Composable
private fun ToggleRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = Color.White, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}
