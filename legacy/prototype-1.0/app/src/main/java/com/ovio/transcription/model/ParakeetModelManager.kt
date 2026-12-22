package com.ovio.transcription.model

import android.content.Context
import android.content.res.AssetManager
import android.util.Log
import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.OfflineModelConfig
import com.k2fsa.sherpa.onnx.OfflineRecognizer
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig
import com.k2fsa.sherpa.onnx.OfflineTransducerModelConfig
import java.io.File

/**
 * Manages the NVIDIA Parakeet model lifecycle through sherpa-onnx.
 *
 * The Parakeet model is a FastConformer-based transducer ASR model from NVIDIA NeMo.
 * We use the INT8 quantized variant for efficient on-device inference.
 *
 * Expected model files in assets/parakeet/:
 *   - encoder.int8.onnx   (~650 MB INT8 quantized FastConformer encoder)
 *   - decoder.onnx         (~10-50 MB RNN-T/TDT decoder)
 *   - joiner.onnx          (~10-50 MB joint network)
 *   - tokens.txt           (SentencePiece vocabulary)
 */
class ParakeetModelManager(private val context: Context) {

    companion object {
        private const val TAG = "ParakeetModelManager"
        private const val MODEL_DIR = "parakeet"
        private const val NUM_THREADS = 2
    }

    private var recognizer: OfflineRecognizer? = null
    private var isInitialized = false

    val isReady: Boolean get() = isInitialized && recognizer != null

    /**
     * Initialize the Parakeet model.
     * Copies model files from assets to internal storage (required for native JNI access),
     * then creates the OfflineRecognizer.
     */
    fun initialize(): Result<Unit> {
        return try {
            Log.d(TAG, "Initializing Parakeet model...")

            // Copy model files from assets to filesDir if not already present
            val modelDir = File(context.filesDir, MODEL_DIR)
            if (!modelDir.exists()) {
                modelDir.mkdirs()
            }
            if (findModelFile(modelDir, "encoder") == null) {
                Log.d(TAG, "Checking assets for model files to copy to ${modelDir.absolutePath}")
                copyAssetFolder(context.assets, MODEL_DIR, modelDir.absolutePath)
            }

            // Verify required files exist
            val encoderFile = findModelFile(modelDir, "encoder")
            val decoderFile = findModelFile(modelDir, "decoder")
            val joinerFile = findModelFile(modelDir, "joiner")
            val tokensFile = File(modelDir, "tokens.txt")

            if (encoderFile == null || decoderFile == null || joinerFile == null) {
                return Result.failure(
                    IllegalStateException(
                        "Missing model files in ${modelDir.absolutePath}. " +
                        "Expected encoder, decoder, joiner .onnx files and tokens.txt. " +
                        "Found: ${modelDir.listFiles()?.map { it.name }}"
                    )
                )
            }

            if (!tokensFile.exists()) {
                return Result.failure(
                    IllegalStateException("Missing tokens.txt in ${modelDir.absolutePath}")
                )
            }

            Log.d(TAG, "Model files found:")
            Log.d(TAG, "  Encoder: ${encoderFile.name} (${encoderFile.length() / 1024 / 1024} MB)")
            Log.d(TAG, "  Decoder: ${decoderFile.name} (${decoderFile.length() / 1024 / 1024} MB)")
            Log.d(TAG, "  Joiner:  ${joinerFile.name} (${joinerFile.length() / 1024 / 1024} MB)")
            Log.d(TAG, "  Tokens:  ${tokensFile.name}")

            // Configure the transducer model (Parakeet = NeMo FastConformer Transducer)
            val transducerConfig = OfflineTransducerModelConfig(
                encoder = encoderFile.absolutePath,
                decoder = decoderFile.absolutePath,
                joiner = joinerFile.absolutePath
            )

            val modelConfig = OfflineModelConfig(
                transducer = transducerConfig,
                tokens = tokensFile.absolutePath,
                numThreads = NUM_THREADS,
                debug = false,
                provider = "cpu",
                modelType = "nemo_transducer"
            )

            val recognizerConfig = OfflineRecognizerConfig(
                featConfig = FeatureConfig(),
                modelConfig = modelConfig,
                decodingMethod = "greedy_search"
            )

            recognizer = OfflineRecognizer(
                assetManager = null,
                config = recognizerConfig
            )
            isInitialized = true

            Log.d(TAG, "Parakeet model initialized successfully!")
            Result.success(Unit)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to initialize Parakeet model", e)
            isInitialized = false
            Result.failure(e)
        }
    }

    /**
     * Transcribe a chunk of PCM audio samples.
     * @param samples Float array of PCM samples normalized to [-1.0, 1.0]
     * @param sampleRate Sample rate of the audio (should be 16000)
     * @return Transcribed text
     */
    fun transcribe(samples: FloatArray, sampleRate: Int = 16000): String {
        val rec = recognizer ?: throw IllegalStateException("Model not initialized")

        val stream = rec.createStream()
        stream.acceptWaveform(samples, sampleRate)
        rec.decode(stream)
        val result = rec.getResult(stream)
        stream.release()

        return result.text.trim()
    }

    /**
     * Release all native resources.
     */
    fun release() {
        recognizer?.release()
        recognizer = null
        isInitialized = false
        Log.d(TAG, "Parakeet model released")
    }

    // --- Helper functions ---

    private fun findModelFile(dir: File, prefix: String): File? {
        // Try INT8 quantized version first (smaller, faster on mobile)
        val int8File = File(dir, "${prefix}.int8.onnx")
        if (int8File.exists()) return int8File

        // Fall back to full precision
        val fullFile = File(dir, "${prefix}.onnx")
        if (fullFile.exists()) return fullFile

        return null
    }

    private fun copyAssetFolder(
        assetManager: AssetManager,
        assetFolderName: String,
        outputDirectoryPath: String
    ) {
        val assets = assetManager.list(assetFolderName) ?: return
        val outputDir = File(outputDirectoryPath)
        if (!outputDir.exists()) outputDir.mkdirs()

        for (asset in assets) {
            val subPath = "$assetFolderName/$asset"
            val subFiles = assetManager.list(subPath)

            if (subFiles != null && subFiles.isNotEmpty()) {
                // Recurse into subdirectory
                copyAssetFolder(assetManager, subPath, "$outputDirectoryPath/$asset")
            } else {
                // Copy the file
                val outFile = File(outputDir, asset)
                if (!outFile.exists()) {
                    Log.d(TAG, "Copying asset: $subPath -> ${outFile.absolutePath}")
                    assetManager.open(subPath).use { input ->
                        outFile.outputStream().use { output ->
                            input.copyTo(output)
                        }
                    }
                }
            }
        }
    }
}

