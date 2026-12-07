package com.moaningfrog.audio

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.coroutines.coroutineContext

/**
 * Debug builds only: records labeled sound samples ("ah", "talk", ...) exactly as the game's
 * mic hears them, as 16-bit mono WAV files in the app's private storage. They're pulled with
 *
 *   adb exec-out run-as com.moaningfrog tar -C files -c voicelab > voicelab.tar
 *
 * and used to tune which sounds count as a moan.
 */
object VoiceLab {
    data class Kind(val id: String, val title: String, val hint: String)

    val KINDS = listOf(
        Kind("ah", "Long ahhh", "Ahhh… ahhhhh… like you're playing"),
        Kind("ahah", "Fast ah-ah-ah", "Quick short ahs, as fast as you'd play"),
        Kind("hum", "Humming", "Mmmm… with your mouth closed"),
        Kind("talk", "Talking", "Chat with natural pauses, like at a party"),
        Kind("words", "Single words", "Short words with pauses: yeah… okay… what?… no way…"),
        Kind("laugh", "Laughing", "Laugh like at a party"),
        Kind("other", "Anything else", "Singing, shouting a word, coughing… (say what in chat)"),
    )

    const val SECONDS = 10

    fun dir(context: Context) = File(context.filesDir, "voicelab")

    fun countOf(context: Context, kind: Kind): Int =
        dir(context).listFiles { f -> f.name.startsWith(kind.id + "-") }?.size ?: 0

    fun deleteAll(context: Context) {
        dir(context).deleteRecursively()
    }

    /** Records [seconds] of audio into voicelab/<kind>-<time>.wav. Reports progress 0..1. */
    @SuppressLint("MissingPermission") // the caller checks the mic permission
    suspend fun record(context: Context, kind: Kind, seconds: Int = SECONDS, onProgress: (Float) -> Unit): File? =
        withContext(Dispatchers.IO) {
            val rate = MicLevelMeter.SAMPLE_RATE
            val minBuf = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
            if (minBuf <= 0) return@withContext null
            val record = try {
                AudioRecord(MicLevelMeter.audioSource(context), rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(minBuf, MicLevelMeter.CHUNK * 8))
            } catch (e: Exception) {
                return@withContext null
            }
            if (record.state != AudioRecord.STATE_INITIALIZED) {
                record.release()
                return@withContext null
            }
            val total = rate * seconds
            val samples = ShortArray(total)
            var got = 0
            try {
                record.startRecording()
                while (got < total) {
                    coroutineContext.ensureActive()
                    val n = record.read(samples, got, minOf(MicLevelMeter.CHUNK, total - got))
                    if (n < 0) return@withContext null
                    got += n
                    onProgress(got.toFloat() / total)
                }
            } finally {
                runCatching { record.stop() }
                record.release()
            }
            val out = File(dir(context).apply { mkdirs() }, "${kind.id}-${System.currentTimeMillis()}.wav")
            writeWav(out, samples, rate)
            out
        }

    private fun writeWav(file: File, samples: ShortArray, rate: Int) {
        val data = ByteBuffer.allocate(samples.size * 2).order(ByteOrder.LITTLE_ENDIAN)
        for (s in samples) data.putShort(s)
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray()); putInt(36 + data.capacity()); put("WAVE".toByteArray())
            put("fmt ".toByteArray()); putInt(16); putShort(1); putShort(1); putInt(rate); putInt(rate * 2); putShort(2); putShort(16)
            put("data".toByteArray()); putInt(data.capacity())
        }
        RandomAccessFile(file, "rw").use {
            it.setLength(0)
            it.write(header.array())
            it.write(data.array())
        }
    }
}
