package com.moaningfrog.audio

import android.content.Context
import android.os.SystemClock
import android.util.Log
import com.moaningfrog.data.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Debug builds only: plays each game sound and logs what the mic hears, every 10 ms
 * (loudness, voice yes/no, pitch). It shows how the phone's own speaker bleeds into its mic.
 *
 *   adb shell am start -n com.moaningfrog/.MainActivity --ez sfx_probe true
 *   adb logcat -s MFProbe
 */
object SfxProbe {
    private const val TAG = "MFProbe"

    fun run(context: Context, scope: CoroutineScope) {
        scope.launch {
            val meter = MicLevelMeter(context.applicationContext)
            if (!meter.hasPermission()) {
                Log.i(TAG, "no mic permission")
                return@launch
            }
            val sfx = Sfx()
            // The same kick logic the game runs, with this phone's saved calibration, so the log
            // shows whether a game sound would have kicked.
            val s = SettingsRepository(context.applicationContext).current()
            val voice = VoiceController(VoiceController.thresholdForSensitivity(s.sensitivity)).apply {
                voiceConfirmMs = if (s.voiceRequired) VoiceController.VOICE_CONFIRM_MS else 0L
                moanOnly = s.moanOnly
                talkPitchHz = s.talkPitchHz
            }
            meter.start(scope)
            delay(1500) // let the meter settle
            Log.i(TAG, "BEGIN threshold=%.2f confirm=%d".format(voice.threshold, voice.voiceConfirmMs))
            sample(meter, voice, s.noiseFloorDb, s.loudDb, "quiet", 800)
            repeat(5) { round ->
                for (sound in Sfx.Sound.entries) {
                    Log.i(TAG, "PLAY $sound round=$round")
                    sfx.play(sound)
                    sample(meter, voice, s.noiseFloorDb, s.loudDb, sound.name, 900)
                    delay(400)
                }
            }
            Log.i(TAG, "END")
            meter.stop()
            sfx.release()
        }
    }

    private suspend fun sample(meter: MicLevelMeter, voice: VoiceController, floorDb: Float, loudDb: Float, label: String, ms: Long) {
        val start = System.nanoTime()
        while ((System.nanoTime() - start) / 1_000_000 < ms) {
            val t = (System.nanoTime() - start) / 1_000_000
            val level = VoiceController.normalize(meter.db.value, floorDb, loudDb)
            val raw = VoiceController.normalize(meter.rawDb.value, floorDb, loudDb)
            val kick = voice.update(level, SystemClock.uptimeMillis(), voiced = meter.voiced.value, rawLevel = raw, pitchHz = meter.pitchHz.value).kick
            Log.i(
                TAG,
                "%s t=%d db=%.1f level=%.2f voiced=%b pitch=%.0f%s".format(
                    label, t, meter.db.value, level, meter.voiced.value, meter.pitchHz.value, if (kick != null) " KICK" else "",
                ),
            )
            delay(10)
        }
    }
}
