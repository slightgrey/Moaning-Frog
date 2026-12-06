package com.moaningfrog.audio

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.MediaRecorder
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.log10
import kotlin.math.sqrt

/**
 * Reads the microphone in ~20 ms chunks and publishes a smoothed loudness in dBFS.
 * Start it when a screen that needs the mic is visible, stop it when it is not:
 * the mic is never kept open in the background.
 */
class MicLevelMeter(private val context: Context) {
    private val _db = MutableStateFlow(SILENCE_DB)
    val db: StateFlow<Float> = _db.asStateFlow()

    private val _rawDb = MutableStateFlow(SILENCE_DB)
    /** Loudness of the latest ~20 ms chunk, unsmoothed: for spotting short pauses. */
    val rawDb: StateFlow<Float> = _rawDb.asStateFlow()

    private val _voiced = MutableStateFlow(false)
    /** Whether the latest audio sounds like a human voice (see [VoicingDetector]). */
    val voiced: StateFlow<Boolean> = _voiced.asStateFlow()

    private val _pitchHz = MutableStateFlow(0f)
    /** Pitch of the latest voiced audio in Hz, or 0. For diagnostics. */
    val pitchHz: StateFlow<Float> = _pitchHz.asStateFlow()

    private val _running = MutableStateFlow(false)
    val running: StateFlow<Boolean> = _running.asStateFlow()

    private var job: Job? = null

    fun hasPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED

    @SuppressLint("MissingPermission") // checked by hasPermission()
    fun start(scope: CoroutineScope) {
        if (job?.isActive == true || !hasPermission()) return
        job = scope.launch(Dispatchers.IO) {
            val minBuf = AudioRecord.getMinBufferSize(SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
            if (minBuf <= 0) return@launch
            val record = try {
                AudioRecord(
                    audioSource(context),
                    SAMPLE_RATE,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    maxOf(minBuf, CHUNK * 2 * 4),
                )
            } catch (e: Exception) {
                return@launch
            }
            if (record.state != AudioRecord.STATE_INITIALIZED) {
                record.release()
                return@launch
            }
            val buffer = ShortArray(CHUNK)
            val voicing = VoicingDetector(SAMPLE_RATE)
            var smoothed = SILENCE_DB
            try {
                record.startRecording()
                _running.value = true
                while (isActive) {
                    val n = record.read(buffer, 0, CHUNK)
                    if (n <= 0) continue
                    var sum = 0.0
                    for (i in 0 until n) {
                        val s = buffer[i].toDouble()
                        sum += s * s
                    }
                    val rms = sqrt(sum / n)
                    val db = if (rms < 1.0) SILENCE_DB else (20.0 * log10(rms / 32768.0)).toFloat()
                    // Fast attack so a shout reacts at once, slower release so it doesn't flicker.
                    // The release is quick enough that a short "ah" drops back and re-arms the next kick fast.
                    val alpha = if (db > smoothed) 0.6f else 0.25f
                    smoothed += (db - smoothed) * alpha
                    _voiced.value = voicing.process(buffer, n)
                    _pitchHz.value = voicing.pitchHz
                    _db.value = smoothed
                    _rawDb.value = db
                }
            } finally {
                runCatching { record.stop() }
                record.release()
                _running.value = false
                _voiced.value = false
                _db.value = SILENCE_DB
                _rawDb.value = SILENCE_DB
            }
        }
    }

    fun stop() {
        job?.cancel()
        job = null
    }

    companion object {
        /** UNPROCESSED where supported (no AGC/noise suppression), else VOICE_RECOGNITION. */
        fun audioSource(context: Context): Int {
            val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            val unprocessed = am.getProperty(AudioManager.PROPERTY_SUPPORT_AUDIO_SOURCE_UNPROCESSED) == "true"
            return if (unprocessed) MediaRecorder.AudioSource.UNPROCESSED else MediaRecorder.AudioSource.VOICE_RECOGNITION
        }

        const val SAMPLE_RATE = 44_100
        /** ~20 ms of audio per read. */
        const val CHUNK = 882
        const val SILENCE_DB = -90f
    }
}
