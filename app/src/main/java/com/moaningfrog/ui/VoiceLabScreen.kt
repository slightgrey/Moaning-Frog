package com.moaningfrog.ui

import android.os.SystemClock
import android.util.Log
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.withFrameNanos
import com.moaningfrog.audio.VoiceController
import com.moaningfrog.audio.VoiceLab
import com.moaningfrog.data.Settings
import com.moaningfrog.ui.components.Panel
import com.moaningfrog.ui.components.ScreenScaffold
import com.moaningfrog.ui.components.SoftButton
import com.moaningfrog.ui.components.VolumeMeter
import com.moaningfrog.ui.components.rememberMicMeter
import androidx.compose.foundation.layout.height
import kotlinx.coroutines.isActive
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Debug only: record samples of each kind of sound, to tune what counts as a moan. */
@Composable
fun VoiceLabScreen(settings: Settings, micAllowed: Boolean, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var recording by remember { mutableStateOf<VoiceLab.Kind?>(null) }
    var gettingReady by remember { mutableStateOf(false) }
    var progress by remember { mutableFloatStateOf(0f) }
    var refresh by remember { mutableIntStateOf(0) } // bumps the counts after each take
    var message by remember { mutableStateOf<String?>(null) }
    var testing by remember { mutableStateOf(false) }

    ScreenScaffold(title = "Voice lab", onBack = { if (recording == null) onBack() }) {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Panel {
                Text(
                    "Each button records ${VoiceLab.SECONDS} seconds of one kind of sound. Hold the phone like when you play. " +
                        "Three takes of each, please.",
                    color = Color.White,
                )
                if (!micAllowed) Text("Allow the microphone first (play once).", color = Sun)
                message?.let { Text(it, color = Sun) }
            }
            MoanTester(settings, enabled = micAllowed && recording == null, testing = testing, onToggle = { testing = !testing })
            for (kind in VoiceLab.KINDS) {
                val count = remember(refresh) { VoiceLab.countOf(context, kind) }
                Panel {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(kind.title, style = MaterialTheme.typography.titleMedium, color = Color.White)
                            Text(kind.hint, color = PondLight)
                            Text(if (count == 0) "No takes yet" else "$count take${if (count == 1) "" else "s"} ✓", color = if (count > 0) Sun else PondLight)
                        }
                        SoftButton(
                            "Record",
                            enabled = micAllowed && recording == null && !testing,
                            modifier = Modifier.width(110.dp),
                            onClick = {
                                recording = kind
                                gettingReady = true
                                progress = 0f
                                message = null
                                scope.launch {
                                    delay(800) // don't record the tap
                                    gettingReady = false
                                    val file = VoiceLab.record(context, kind) { progress = it }
                                    message = if (file == null) "Couldn't open the mic." else null
                                    recording = null
                                    refresh++
                                }
                            },
                        )
                    }
                    if (recording == kind) {
                        Text(
                            if (gettingReady) "Get ready…" else "Recording… ${kind.hint}",
                            color = Sun,
                            style = MaterialTheme.typography.titleMedium,
                        )
                        LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth(), color = Sun)
                    }
                }
            }
            TextButton(
                onClick = {
                    VoiceLab.deleteAll(context)
                    refresh++
                },
                enabled = recording == null,
            ) { Text("Delete all takes", color = Color.White) }
        }
    }
}

private const val TAG = "MFMoan"

/**
 * Runs the game's kick logic on the live mic, with this phone's calibration and settings, and
 * lists what each sound did. Every verdict also goes to logcat: `adb logcat -s MFMoan`.
 */
@Composable
private fun MoanTester(settings: Settings, enabled: Boolean, testing: Boolean, onToggle: () -> Unit) {
    val meter = rememberMicMeter(enabled = testing)
    val voice = remember { VoiceController() }
    voice.threshold = VoiceController.thresholdForSensitivity(settings.sensitivity)
    voice.voiceConfirmMs = if (settings.voiceRequired) VoiceController.VOICE_CONFIRM_MS else 0L
    voice.moanOnly = settings.moanOnly
    voice.talkPitchHz = settings.talkPitchHz
    val events = remember { mutableStateListOf<String>() }
    var level by remember { mutableFloatStateOf(0f) }
    var kicks by remember { mutableIntStateOf(0) }
    var blocked by remember { mutableIntStateOf(0) }

    LaunchedEffect(testing) {
        if (!testing) return@LaunchedEffect
        voice.reset()
        var seen = voice.onsetCount
        val start = SystemClock.uptimeMillis()
        while (isActive) {
            withFrameNanos { }
            val now = SystemClock.uptimeMillis()
            val norm = VoiceController.normalize(meter.db.value, settings.noiseFloorDb, settings.loudDb)
            val raw = VoiceController.normalize(meter.rawDb.value, settings.noiseFloorDb, settings.loudDb)
            val voiced = !settings.voiceRequired || meter.voiced.value
            val input = voice.update(norm, now, voiced = voiced, rawLevel = raw, pitchHz = meter.pitchHz.value)
            level = norm
            val t = "%.1f s".format((now - start) / 1000f)
            val pitch = "%.0f Hz".format(if (settings.moanOnly) voice.lastOnsetPitchHz else meter.pitchHz.value)
            val text = when {
                settings.moanOnly && voice.onsetCount != seen -> {
                    seen = voice.onsetCount
                    when (voice.lastOnset) {
                        VoiceController.Onset.KICK -> "✓ kick"
                        VoiceController.Onset.SECOND_SYLLABLE -> "✗ 2nd syllable, no pause: talk"
                        VoiceController.Onset.TALK_LOCK -> "✗ locked: talk just before"
                        VoiceController.Onset.NO_PAUSE -> "✗ no pause before it"
                        VoiceController.Onset.TALK_PITCH -> "✗ talking pitch (yours: %.0f Hz)".format(settings.talkPitchHz)
                        null -> null
                    }
                }
                !settings.moanOnly && input.kick != null -> "✓ kick"
                else -> null
            }
            if (text != null) {
                if (text.startsWith("✓")) kicks++ else blocked++
                events.add(0, "$t  $text  ($pitch)")
                if (events.size > 12) events.removeAt(events.size - 1)
                Log.i(TAG, "%s %s level=%.2f raw=%.2f pitch=%s".format(t, text, norm, raw, pitch))
            }
        }
    }

    Panel {
        Text("Moan tester", style = MaterialTheme.typography.titleMedium, color = Color.White)
        Text(
            if (settings.moanOnly && settings.talkPitchHz <= 0f) "Moan only is on, but your talking voice isn't measured yet: re-run voice calibration."
            else if (settings.moanOnly) "Moan only is on (your talking pitch: %.0f Hz). Make any sound: each one shows whether it kicked, and why not.".format(settings.talkPitchHz)
            else "Moan only is OFF in Settings, so every sound kicks.",
            color = PondLight,
        )
        SoftButton(if (testing) "Stop" else "Start", enabled = enabled || testing, onClick = onToggle)
        if (testing) {
            VolumeMeter(level, voice.threshold, Modifier.fillMaxWidth().height(22.dp), vertical = false)
            Text("Kicks: $kicks   Blocked: $blocked", color = Sun, style = MaterialTheme.typography.titleMedium)
            for (e in events) Text(e, color = if (e.contains("✓")) Lily else Color.White)
        }
    }
}
