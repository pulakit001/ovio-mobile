package com.ovio.transcription.audio

import android.util.Log

/**
 * Simple energy-based Voice Activity Detection (VAD).
 *
 * Segments continuous audio into speech chunks by tracking energy levels.
 * When energy exceeds the threshold, we accumulate audio samples.
 * After a period of silence, the accumulated chunk is emitted for transcription.
 */
class VoiceActivityDetector(
    private val sampleRate: Int = 16000,
    private val energyThreshold: Float = 0.0003f,
    private val silenceTimeoutMs: Long = 800,     // ms of silence before we consider speech ended
    private val minSpeechDurationMs: Long = 300,   // minimum speech duration to process
    private val maxSpeechDurationMs: Long = 30000  // maximum chunk duration (30 seconds)
) {
    companion object {
        private const val TAG = "VAD"
    }

    private val audioBuffer = mutableListOf<FloatArray>()
    private var totalSamples = 0
    private var isSpeechActive = false
    private var silenceStartTime = 0L
    private var speechStartTime = 0L

    /**
     * Feed audio samples into the VAD.
     * @return A complete speech segment if one was detected, null otherwise.
     */
    fun processAudio(samples: FloatArray): FloatArray? {
        val energy = calculateEnergy(samples)
        val now = System.currentTimeMillis()

        if (energy > energyThreshold) {
            // Speech detected
            if (!isSpeechActive) {
                isSpeechActive = true
                speechStartTime = now
                Log.d(TAG, "Speech started (energy: ${"%.4f".format(energy)})")
            }
            silenceStartTime = 0L
            audioBuffer.add(samples.copyOf())
            totalSamples += samples.size
        } else if (isSpeechActive) {
            // Silence during active speech
            audioBuffer.add(samples.copyOf())
            totalSamples += samples.size

            if (silenceStartTime == 0L) {
                silenceStartTime = now
            }

            val silenceDuration = now - silenceStartTime
            val speechDuration = now - speechStartTime

            // Check if we should end this speech segment
            if (silenceDuration >= silenceTimeoutMs || speechDuration >= maxSpeechDurationMs) {
                if (speechDuration >= minSpeechDurationMs) {
                    Log.d(TAG, "Speech ended (duration: ${speechDuration}ms, samples: $totalSamples)")
                    return extractAndReset()
                } else {
                    Log.d(TAG, "Speech too short, discarding (${speechDuration}ms)")
                    reset()
                }
            }
        }

        // Force emit if we've accumulated too much audio
        if (isSpeechActive) {
            val speechDuration = now - speechStartTime
            if (speechDuration >= maxSpeechDurationMs) {
                Log.d(TAG, "Max speech duration reached, forcing emit")
                return extractAndReset()
            }
        }

        return null
    }

    /**
     * Force-flush any remaining audio (e.g., when recording stops).
     */
    fun flush(): FloatArray? {
        if (audioBuffer.isNotEmpty() && totalSamples > (sampleRate * minSpeechDurationMs / 1000)) {
            return extractAndReset()
        }
        reset()
        return null
    }

    private fun calculateEnergy(samples: FloatArray): Float {
        if (samples.isEmpty()) return 0f
        var sum = 0f
        for (sample in samples) {
            sum += sample * sample
        }
        return sum / samples.size
    }

    private fun extractAndReset(): FloatArray {
        val result = FloatArray(totalSamples)
        var offset = 0
        for (chunk in audioBuffer) {
            chunk.copyInto(result, offset)
            offset += chunk.size
        }
        reset()
        return result
    }

    private fun reset() {
        audioBuffer.clear()
        totalSamples = 0
        isSpeechActive = false
        silenceStartTime = 0L
        speechStartTime = 0L
    }
}

