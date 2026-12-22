package com.ovio.transcription.ui

import android.app.Application
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.k2fsa.sherpa.onnx.WaveReader
import com.ovio.transcription.audio.AudioRecorderManager
import com.ovio.transcription.audio.VoiceActivityDetector
import com.ovio.transcription.model.ModelDownloader
import com.ovio.transcription.model.ParakeetModelManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * ViewModel that orchestrates:
 *   1. Model initialization (Parakeet via sherpa-onnx)
 *   2. Audio recording (16kHz mono PCM)
 *   3. Voice Activity Detection (energy-based segmentation)
 *   4. Transcription of speech segments
 */
class TranscriptionViewModel(application: Application) : AndroidViewModel(application) {

    companion object {
        private const val TAG = "TranscriptionVM"
    }

    // --- State ---

    sealed class ModelState {
        data object NotLoaded : ModelState()
        data class Downloading(val fileName: String, val progress: Float, val fileIndex: Int, val totalFiles: Int) : ModelState()
        data object Loading : ModelState()
        data object Ready : ModelState()
        data class Error(val message: String) : ModelState()
    }

    sealed class RecordingState {
        data object Idle : RecordingState()
        data object Recording : RecordingState()
        data object Processing : RecordingState()
    }

    private val _modelState = MutableStateFlow<ModelState>(ModelState.NotLoaded)
    val modelState: StateFlow<ModelState> = _modelState.asStateFlow()

    private val _recordingState = MutableStateFlow<RecordingState>(RecordingState.Idle)
    val recordingState: StateFlow<RecordingState> = _recordingState.asStateFlow()

    private val _transcription = MutableStateFlow("")
    val transcription: StateFlow<String> = _transcription.asStateFlow()

    private val _currentSegment = MutableStateFlow("")
    val currentSegment: StateFlow<String> = _currentSegment.asStateFlow()

    private val _audioLevel = MutableStateFlow(0f)
    val audioLevel: StateFlow<Float> = _audioLevel.asStateFlow()

    // --- Components ---

    private val modelDownloader = ModelDownloader(application)
    private val modelManager = ParakeetModelManager(application)
    private val audioRecorder = AudioRecorderManager()
    private val vad = VoiceActivityDetector(sampleRate = AudioRecorderManager.SAMPLE_RATE)

    private var recordingJob: Job? = null
    private var processingJob: Job? = null
    private val recordedSessionAudio = mutableListOf<FloatArray>()
    private var hadVadSegmentInSession = false

    // --- Public API ---

    /**
     * Load the Parakeet model. If model files are missing, downloads them first.
     */
    fun loadModel() {
        if (_modelState.value is ModelState.Loading ||
            _modelState.value is ModelState.Downloading ||
            _modelState.value is ModelState.Ready
        ) {
            return
        }

        viewModelScope.launch(Dispatchers.IO) {
            // Check if model files are already downloaded
            if (!modelDownloader.isModelDownloaded()) {
                Log.d(TAG, "Model files missing. Starting automatic download...")
                _modelState.value = ModelState.Downloading(
                    fileName = "Connecting to model repository...",
                    progress = 0f,
                    fileIndex = 1,
                    totalFiles = 4
                )

                // Track download progress
                val progressJob = launch {
                    modelDownloader.downloadState.collect { downloadState ->
                        when (downloadState) {
                            is ModelDownloader.DownloadState.Downloading -> {
                                _modelState.value = ModelState.Downloading(
                                    fileName = downloadState.fileName,
                                    progress = downloadState.progress,
                                    fileIndex = downloadState.fileIndex,
                                    totalFiles = downloadState.totalFiles
                                )
                            }
                            is ModelDownloader.DownloadState.Error -> {
                                _modelState.value = ModelState.Error(
                                    "Download failed: ${downloadState.message}"
                                )
                            }
                            else -> {}
                        }
                    }
                }

                val downloadResult = modelDownloader.downloadModel()
                progressJob.cancel()

                if (downloadResult.isFailure) {
                    val err = downloadResult.exceptionOrNull()?.message ?: "Unknown download error"
                    _modelState.value = ModelState.Error("Download failed: $err")
                    return@launch
                }
            }

            // Initialize the model with sherpa-onnx
            _modelState.value = ModelState.Loading
            val result = modelManager.initialize()
            result.fold(
                onSuccess = {
                    _modelState.value = ModelState.Ready
                    Log.d(TAG, "Model loaded successfully")
                },
                onFailure = { e ->
                    _modelState.value = ModelState.Error(
                        e.message ?: "Unknown error loading model"
                    )
                    Log.e(TAG, "Model loading failed", e)
                }
            )
        }
    }

    /**
     * Start recording and transcribing.
     */
    fun startTranscription() {
        if (_modelState.value !is ModelState.Ready) {
            Log.w(TAG, "Cannot start transcription, model not ready")
            return
        }

        if (_recordingState.value is RecordingState.Recording) {
            Log.w(TAG, "Already recording")
            return
        }

        _recordingState.value = RecordingState.Recording
        _currentSegment.value = ""
        synchronized(recordedSessionAudio) {
            recordedSessionAudio.clear()
        }
        hadVadSegmentInSession = false

        // Collect audio chunks and process through VAD
        processingJob = viewModelScope.launch(Dispatchers.Default) {
            audioRecorder.audioChunks.collect { chunk ->
                // Accumulate full session audio
                synchronized(recordedSessionAudio) {
                    recordedSessionAudio.add(chunk.copyOf())
                }

                // Update audio level for the visualizer
                val energy = chunk.map { it * it }.average().toFloat()
                _audioLevel.value = energy

                // Feed through VAD
                val speechSegment = vad.processAudio(chunk)

                if (speechSegment != null) {
                    hadVadSegmentInSession = true
                    // We have a complete speech segment — transcribe it
                    transcribeSegment(speechSegment)
                }
            }
        }

        // Start the audio recorder
        recordingJob = viewModelScope.launch {
            audioRecorder.startRecording()
        }

        Log.d(TAG, "Transcription started")
    }

    /**
     * Stop recording and flush remaining audio.
     */
    fun stopTranscription() {
        audioRecorder.stopRecording()
        _recordingState.value = RecordingState.Processing

        viewModelScope.launch(Dispatchers.Default) {
            // First check if VAD has remaining buffer
            val remaining = vad.flush()
            if (remaining != null) {
                transcribeSegment(remaining)
            } else if (!hadVadSegmentInSession) {
                // If VAD never triggered, transcribe the entire recorded audio
                val allSamples: FloatArray
                synchronized(recordedSessionAudio) {
                    val total = recordedSessionAudio.sumOf { it.size }
                    allSamples = FloatArray(total)
                    var offset = 0
                    for (c in recordedSessionAudio) {
                        c.copyInto(allSamples, offset)
                        offset += c.size
                    }
                    recordedSessionAudio.clear()
                }

                if (allSamples.isNotEmpty()) {
                    Log.d(TAG, "Transcribing full session audio (${allSamples.size} samples)...")
                    transcribeSegment(allSamples)
                }
            }

            recordingJob?.cancel()
            processingJob?.cancel()
            recordingJob = null
            processingJob = null

            _recordingState.value = RecordingState.Idle
            _audioLevel.value = 0f
            _currentSegment.value = ""

            Log.d(TAG, "Transcription stopped")
        }
    }

            Log.d(TAG, "Transcription stopped")
        }
    }

    /**
     * Clear the full transcription text.
     */
    fun clearTranscription() {
        _transcription.value = ""
        _currentSegment.value = ""
    }

    /**
     * Copy transcription to clipboard (called from UI).
     */
    fun getFullTranscription(): String = _transcription.value

    // --- Private ---

    private suspend fun transcribeSegment(samples: FloatArray) {
        try {
            _currentSegment.value = "Transcribing..."

            val text = withContext(Dispatchers.IO) {
                modelManager.transcribe(samples, AudioRecorderManager.SAMPLE_RATE)
            }

            if (text.isNotBlank()) {
                Log.d(TAG, "Transcribed: \"$text\"")
                _currentSegment.value = text

                // Append to full transcription
                val current = _transcription.value
                _transcription.value = if (current.isEmpty()) {
                    text
                } else {
                    "$current $text"
                }
            } else {
                _currentSegment.value = ""
            }
        } catch (e: Exception) {
            Log.e(TAG, "Transcription error", e)
            _currentSegment.value = "[Error: ${e.message}]"
        }
    }

    /**
     * Test transcription using a bundled/downloaded sample audio file.
     * Useful for verifying Parakeet on emulators where host microphone might be muted.
     */
    fun testWithSampleAudio() {
        if (_modelState.value !is ModelState.Ready) return
        if (_recordingState.value is RecordingState.Recording) {
            stopTranscription()
        }

        viewModelScope.launch(Dispatchers.IO) {
            _currentSegment.value = "Fetching sample audio..."
            val sampleFile = modelDownloader.downloadSampleWav()
            if (sampleFile == null || !sampleFile.exists()) {
                _currentSegment.value = "Could not load sample audio"
                return@launch
            }

            _currentSegment.value = "Transcribing test sample with Parakeet..."
            try {
                val waveData = WaveReader.Companion.readWave(sampleFile.absolutePath)
                val text = modelManager.transcribe(waveData.samples, waveData.sampleRate)
                withContext(Dispatchers.Main) {
                    _currentSegment.value = ""
                    val current = _transcription.value
                    _transcription.value = if (current.isEmpty()) {
                        text
                    } else {
                        "$current\n\n[Sample Audio]: $text"
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "Sample transcription failed", e)
                _currentSegment.value = "Test failed: ${e.message}"
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        audioRecorder.release()
        modelManager.release()
        Log.d(TAG, "ViewModel cleared, resources released")
    }
}

