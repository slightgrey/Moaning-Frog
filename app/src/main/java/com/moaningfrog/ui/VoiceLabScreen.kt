package com.moaningfrog.ui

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
import com.moaningfrog.audio.VoiceLab
import com.moaningfrog.ui.components.Panel
import com.moaningfrog.ui.components.ScreenScaffold
import com.moaningfrog.ui.components.SoftButton
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Debug only: record samples of each kind of sound, to tune what counts as a moan. */
@Composable
fun VoiceLabScreen(micAllowed: Boolean, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var recording by remember { mutableStateOf<VoiceLab.Kind?>(null) }
    var gettingReady by remember { mutableStateOf(false) }
    var progress by remember { mutableFloatStateOf(0f) }
    var refresh by remember { mutableIntStateOf(0) } // bumps the counts after each take
    var message by remember { mutableStateOf<String?>(null) }

    ScreenScaffold(title = "Voice lab", onBack = { if (recording == null) onBack() }) {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Panel {
                Text(
                    "Each button records ${VoiceLab.SECONDS} seconds of one kind of sound. Hold the phone like when you play. " +
                        "Two takes of each is plenty.",
                    color = Color.White,
                )
                if (!micAllowed) Text("Allow the microphone first (play once).", color = Sun)
                message?.let { Text(it, color = Sun) }
            }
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
                            enabled = micAllowed && recording == null,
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
