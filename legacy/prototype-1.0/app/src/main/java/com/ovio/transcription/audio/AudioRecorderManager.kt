package com.ovio.transcription.audio

import android.Manifest
import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.util.Log
import androidx.annotation.RequiresPermission
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext

/**
 * Captures PCM audio from the device microphone at 16kHz mono,
 * which is the format required by Parakeet models.
 *
 * Emits audio chunks as Float arrays via a SharedFlow.
 */
class AudioRecorderManager {

    companion object {
        private const val TAG = "AudioRecorderManager"
        const val SAMPLE_RATE = 16000
        private const val CHANNEL_CONFIG = AudioFormat.CHANNEL_IN_MONO
        private const val AUDIO_FORMAT = AudioFormat.ENCODING_PCM_16BIT

        // Buffer size for ~100ms chunks
        private const val CHUNK_DURATION_MS = 100
        val CHUNK_SIZE = SAMPLE_RATE * CHUNK_DURATION_MS / 1000
    }

    private var audioRecord: AudioRecord? = null
    private var isRecording = false

    private val _audioChunks = MutableSharedFlow<FloatArray>(extraBufferCapacity = 64)
    val audioChunks: SharedFlow<FloatArray> = _audioChunks

    val bufferSize: Int by lazy {
        maxOf(
            AudioRecord.getMinBufferSize(SAMPLE_RATE, CHANNEL_CONFIG, AUDIO_FORMAT),
            CHUNK_SIZE * 2 // Short = 2 bytes
        )
    }

    /**
     * Start recording audio from the microphone.
     * This is a suspend function that runs in a background thread and emits
     * audio chunks until stopRecording() is called.
     */
    @SuppressLint("MissingPermission")
    suspend fun startRecording() = withContext(Dispatchers.IO) {
        if (isRecording) {
            Log.w(TAG, "Already recording")
            return@withContext
        }

        try {
            audioRecord = AudioRecord(
                MediaRecorder.AudioSource.VOICE_RECOGNITION,
                SAMPLE_RATE,
                CHANNEL_CONFIG,
                AUDIO_FORMAT,
                bufferSize
            )

            if (audioRecord?.state != AudioRecord.STATE_INITIALIZED) {
                Log.w(TAG, "VOICE_RECOGNITION failed, falling back to MIC")
                audioRecord?.release()
                audioRecord = AudioRecord(
                    MediaRecorder.AudioSource.MIC,
                    SAMPLE_RATE,
                    CHANNEL_CONFIG,
                    AUDIO_FORMAT,
                    bufferSize
                )
            }

            if (audioRecord?.state != AudioRecord.STATE_INITIALIZED) {
                Log.e(TAG, "AudioRecord failed to initialize")
                audioRecord?.release()
                audioRecord = null
                return@withContext
            }

            audioRecord?.startRecording()
            isRecording = true
            Log.d(TAG, "Recording started at ${SAMPLE_RATE}Hz mono (state: ${audioRecord?.state})")

            val buffer = ShortArray(CHUNK_SIZE)
            var logCounter = 0

            while (isRecording && isActive) {
                val readCount = audioRecord?.read(buffer, 0, buffer.size) ?: -1

                if (readCount > 0) {
                    // Convert Short PCM samples to Float [-1.0, 1.0]
                    val floatSamples = FloatArray(readCount) { i ->
                        buffer[i] / 32768.0f
                    }
                    if (logCounter++ % 10 == 0) {
                        val maxAmp = buffer.take(readCount).maxOfOrNull { Math.abs(it.toInt()) } ?: 0
                        Log.d(TAG, "Audio read $readCount samples, maxAmp=$maxAmp")
                    }
                    _audioChunks.emit(floatSamples)
                } else if (readCount < 0) {
                    Log.e(TAG, "AudioRecord read error: $readCount")
                    break
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Recording error", e)
        } finally {
            stopRecordingInternal()
        }
    }

    /**
     * Stop recording audio.
     */
    fun stopRecording() {
        isRecording = false
    }

    private fun stopRecordingInternal() {
        isRecording = false
        try {
            audioRecord?.stop()
        } catch (e: Exception) {
            Log.w(TAG, "Error stopping AudioRecord", e)
        }
        audioRecord?.release()
        audioRecord = null
        Log.d(TAG, "Recording stopped")
    }

    fun release() {
        stopRecording()
    }
}

