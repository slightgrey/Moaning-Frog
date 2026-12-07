package com.moaningfrog.ui

import android.os.SystemClock
import android.util.Log
import com.moaningfrog.BuildConfig
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.moaningfrog.audio.MicLevelMeter
import com.moaningfrog.audio.VoiceController
import com.moaningfrog.data.Settings
import com.moaningfrog.data.SettingsRepository
import com.moaningfrog.ui.components.BigButton
import com.moaningfrog.ui.components.Panel
import com.moaningfrog.ui.components.ScreenScaffold
import com.moaningfrog.ui.components.SoftButton
import com.moaningfrog.ui.components.VolumeMeter
import com.moaningfrog.ui.components.rememberMicMeter
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private enum class CalStep { Intro, Quiet, Loud, Talk, TooQuiet, TalkMissed, Done }

/**
 * Three short measurements: the room's noise floor, the player's loud voice, then their normal
 * talking voice (its pitch, so "Moan only" can tell talking from moaning).
 * Every phone's mic and every room differ, so this keeps the game fair everywhere.
 */
@Composable
fun CalibrationScreen(
    repo: SettingsRepository,
    settings: Settings,
    onDone: () -> Unit,
    onBack: () -> Unit,
) {
    val meter = rememberMicMeter(enabled = true)
    val db by meter.db.collectAsState()
    val voiced by meter.voiced.collectAsState()
    val rawDb by meter.rawDb.collectAsState()
    val pitch by meter.pitchHz.collectAsState()
    val scope = rememberCoroutineScope()
    var step by remember { mutableStateOf(if (settings.calibrated) CalStep.Done else CalStep.Intro) }
    var progress by remember { mutableFloatStateOf(0f) }

    suspend fun measure(seconds: Float): List<Float> {
        val samples = ArrayList<Float>()
        val start = SystemClock.uptimeMillis()
        while (true) {
            val elapsed = (SystemClock.uptimeMillis() - start) / 1000f
            if (elapsed >= seconds) break
            progress = elapsed / seconds
            val v = meter.db.value
            if (v > MicLevelMeter.SILENCE_DB) samples += v
            delay(20)
        }
        progress = 1f
        return samples
    }

    fun percentile(values: List<Float>, p: Float): Float {
        if (values.isEmpty()) return MicLevelMeter.SILENCE_DB
        val sorted = values.sorted()
        return sorted[((sorted.size - 1) * p).toInt()]
    }

    /** Pitch readings of loud, voiced sound for [seconds], one per mic chunk. */
    suspend fun measurePitch(seconds: Float, floor: Float, loud: Float): List<Float> {
        val readings = ArrayList<Float>()
        val start = SystemClock.uptimeMillis()
        while (true) {
            val elapsed = (SystemClock.uptimeMillis() - start) / 1000f
            if (elapsed >= seconds) break
            progress = elapsed / seconds
            if (meter.voiced.value && VoiceController.normalize(meter.db.value, floor, loud) >= 0.25f) readings += meter.pitchHz.value
            delay(20)
        }
        progress = 1f
        return readings
    }

    var floorDb by remember { mutableFloatStateOf(settings.noiseFloorDb) }
    var loudDb by remember { mutableFloatStateOf(settings.loudDb) }

    fun measureTalk() {
        scope.launch {
            step = CalStep.Talk
            delay(300)
            val readings = measurePitch(6f, floorDb, loudDb)
            val talkPitch = VoiceController.talkPitchFrom(readings)
            if (BuildConfig.DEBUG) {
                val sorted = readings.sorted()
                Log.i("MFMoan", "calibration talk: %d readings, median %.0f Hz -> talking pitch %.0f Hz".format(
                    readings.size, sorted.getOrElse(sorted.size / 2) { 0f }, talkPitch))
            }
            if (talkPitch <= 0f) {
                step = CalStep.TalkMissed
            } else {
                repo.saveCalibration(floorDb, loudDb, talkPitch)
                step = CalStep.Done
            }
        }
    }

    fun run() {
        scope.launch {
            step = CalStep.Quiet
            delay(500) // let the meter settle
            val floor = percentile(measure(2f), 0.90f)
            step = CalStep.Loud
            delay(300)
            val loud = percentile(measure(2f), 0.95f)
            if (loud - floor < 10f) {
                step = CalStep.TooQuiet
            } else {
                floorDb = floor
                loudDb = loud
                measureTalk()
            }
        }
    }

    ScreenScaffold(title = "Tune your voice", onBack = onBack) {
        when (step) {
            CalStep.Intro -> {
                Panel {
                    Text("Your tadpole swims when you make a sound.", style = MaterialTheme.typography.titleMedium, color = Color.White)
                    Text(
                        "First we listen to the room for 2 seconds, then to your loudest \"AAAH!\" for 2 seconds, " +
                            "then to you talking normally for 6 seconds.",
                        color = Color.White,
                    )
                }
                VolumeMeter(normalizedRaw(db), threshold = 1f, modifier = Modifier.fillMaxWidth().height(22.dp), vertical = false)
                BigButton("Start", ::run)
            }
            CalStep.Quiet, CalStep.Loud -> {
                Panel {
                    Text(
                        if (step == CalStep.Quiet) "Shh… stay quiet" else "Now moan loud! AAAAH!",
                        style = MaterialTheme.typography.headlineMedium,
                        color = if (step == CalStep.Quiet) PondLight else Sun,
                    )
                    LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
                }
                VolumeMeter(normalizedRaw(db), threshold = 1f, modifier = Modifier.fillMaxWidth().height(22.dp), vertical = false)
            }
            CalStep.Talk -> {
                Panel {
                    Text("Now just talk normally", style = MaterialTheme.typography.headlineMedium, color = Lily)
                    Text("Say anything, like you're chatting with friends. This teaches the game what talking sounds like, so it won't swim.", color = Color.White)
                    LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
                }
                VolumeMeter(normalizedRaw(db), threshold = 1f, modifier = Modifier.fillMaxWidth().height(22.dp), vertical = false)
            }
            CalStep.TalkMissed -> {
                Panel {
                    Text("We couldn't hear you talking.", style = MaterialTheme.typography.titleMedium, color = Sun)
                    Text("Talk a little louder, closer to the phone. Without it, single words may make the tadpole swim.", color = Color.White)
                }
                BigButton("Try again", ::measureTalk)
                SoftButton("Skip", onClick = {
                    scope.launch {
                        repo.saveCalibration(floorDb, loudDb, 0f)
                        step = CalStep.Done
                    }
                })
            }
            CalStep.TooQuiet -> {
                Panel {
                    Text("That wasn't much louder than the room.", style = MaterialTheme.typography.titleMedium, color = Sun)
                    Text("Hold the phone closer and try a bigger sound.", color = Color.White)
                }
                BigButton("Try again", ::run)
            }
            CalStep.Done -> TryItOut(db, rawDb, voiced, pitch, settings, onDone, onRedo = ::run)
        }
    }
}

/** Rough 0..1 for the meter before calibration exists: -70 dB .. -10 dB. */
private fun normalizedRaw(db: Float) = VoiceController.normalize(db, -70f, -10f)

@Composable
private fun TryItOut(db: Float, rawDb: Float, voiced: Boolean, pitch: Float, settings: Settings, onDone: () -> Unit, onRedo: () -> Unit) {
    val voice = remember { VoiceController() }
    voice.threshold = VoiceController.thresholdForSensitivity(settings.sensitivity)
    voice.voiceConfirmMs = if (settings.voiceRequired) VoiceController.VOICE_CONFIRM_MS else 0L
    voice.moanOnly = settings.moanOnly
    voice.talkPitchHz = settings.talkPitchHz
    val level = VoiceController.normalize(db, settings.noiseFloorDb, settings.loudDb)
    var kicks by remember { mutableIntStateOf(0) }
    val raw = VoiceController.normalize(rawDb, settings.noiseFloorDb, settings.loudDb)
    LaunchedEffect(level, raw, voiced, pitch) {
        if (voice.update(level, SystemClock.uptimeMillis(), voiced = voiced || !settings.voiceRequired, rawLevel = raw, pitchHz = pitch).kick != null) kicks++
    }
    Panel {
        Text("All set!", style = MaterialTheme.typography.headlineMedium, color = Lily)
        Text("Try a short \"ah!\" – each one is a swim kick. Keep the sound going to sink slower.", color = Color.White)
        Text("Kicks: $kicks", style = MaterialTheme.typography.titleLarge, color = Sun)
    }
    VolumeMeter(level, voice.threshold, Modifier.fillMaxWidth().height(26.dp), vertical = false)
    Text("Cross the red line to kick. Change sensitivity in Settings.", color = PondLight)
    BigButton("Start swimming", onDone)
    SoftButton("Measure again", onRedo)
}
