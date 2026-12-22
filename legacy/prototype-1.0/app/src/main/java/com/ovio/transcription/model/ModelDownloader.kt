package com.ovio.transcription.model

import android.content.Context
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

/**
 * Downloads Parakeet model files at runtime instead of bundling in APK.
 * This avoids a ~650 MB APK and lets users download the model on first launch.
 *
 * Uses the sherpa-onnx pre-converted Parakeet model from GitHub releases.
 */
class ModelDownloader(private val context: Context) {

    companion object {
        private const val TAG = "ModelDownloader"
        private const val MODEL_DIR = "parakeet"

        // Individual model file URLs from HuggingFace / GitHub
        // Using the smaller parakeet-tdt-0.6b INT8 model for mobile
        private const val BASE_URL =
            "https://huggingface.co/csukuangfj/sherpa-onnx-nemo-parakeet-tdt-0.6b-v2-int8/resolve/main"

        private val MODEL_FILES = listOf(
            "encoder.int8.onnx",
            "decoder.int8.onnx",
            "joiner.int8.onnx",
            "tokens.txt"
        )
    }

    sealed class DownloadState {
        data object NotStarted : DownloadState()
        data class Downloading(val fileName: String, val progress: Float, val fileIndex: Int, val totalFiles: Int) : DownloadState()
        data object Complete : DownloadState()
        data class Error(val message: String) : DownloadState()
    }

    private val _downloadState = MutableStateFlow<DownloadState>(DownloadState.NotStarted)
    val downloadState: StateFlow<DownloadState> = _downloadState

    val modelDir: File get() = File(context.filesDir, MODEL_DIR)

    /**
     * Check if all model files are already downloaded or bundled in assets.
     */
    fun isModelDownloaded(): Boolean {
        val dir = modelDir
        if (dir.exists() && MODEL_FILES.all { fileName ->
            val file = File(dir, fileName)
            file.exists() && file.length() > 0
        }) {
            return true
        }

        // Check if bundled in assets
        try {
            val assetFiles = context.assets.list("parakeet") ?: emptyArray()
            if (MODEL_FILES.all { it in assetFiles }) {
                return true
            }
        } catch (_: Exception) {}

        return false
    }

    /**
     * Download all model files. Progress is emitted via downloadState flow.
     */
    suspend fun downloadModel(): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val dir = modelDir
            dir.mkdirs()

            for ((index, fileName) in MODEL_FILES.withIndex()) {
                val outputFile = File(dir, fileName)

                if (outputFile.exists() && outputFile.length() > 0) {
                    Log.d(TAG, "Skipping $fileName (already exists)")
                    _downloadState.value = DownloadState.Downloading(
                        fileName = fileName,
                        progress = 1f,
                        fileIndex = index + 1,
                        totalFiles = MODEL_FILES.size
                    )
                    continue
                }

                Log.d(TAG, "Downloading $fileName...")
                val url = "$BASE_URL/$fileName"

                downloadFile(url, outputFile, fileName, index)
            }

            _downloadState.value = DownloadState.Complete
            Log.d(TAG, "All model files downloaded successfully")
            Result.success(Unit)
        } catch (e: Exception) {
            Log.e(TAG, "Download failed", e)
            _downloadState.value = DownloadState.Error(e.message ?: "Download failed")
            Result.failure(e)
        }
    }

    private fun downloadFile(urlString: String, outputFile: File, fileName: String, fileIndex: Int) {
        val tempFile = File(outputFile.parent, "${outputFile.name}.tmp")

        try {
            val connection = openConnectionWithRedirects(urlString)
            val totalBytes = connection.contentLengthLong
            var downloadedBytes = 0L

            BufferedInputStream(connection.inputStream).use { input ->
                FileOutputStream(tempFile).use { output ->
                    val buffer = ByteArray(32768)
                    var bytesRead: Int

                    while (input.read(buffer).also { bytesRead = it } != -1) {
                        output.write(buffer, 0, bytesRead)
                        downloadedBytes += bytesRead

                        val progress = if (totalBytes > 0) {
                            downloadedBytes.toFloat() / totalBytes
                        } else 0f

                        _downloadState.value = DownloadState.Downloading(
                            fileName = fileName,
                            progress = progress,
                            fileIndex = fileIndex + 1,
                            totalFiles = MODEL_FILES.size
                        )
                    }
                }
            }

            connection.disconnect()

            // Rename temp file to final name
            tempFile.renameTo(outputFile)
            Log.d(TAG, "Downloaded $fileName (${outputFile.length() / 1024 / 1024} MB)")
        } catch (e: Exception) {
            tempFile.delete()
            throw e
        }
    }

    private fun openConnectionWithRedirects(urlString: String): HttpURLConnection {
        var currentUrl = urlString
        var redirectCount = 0

        while (true) {
            val url = URL(currentUrl)
            val conn = url.openConnection() as HttpURLConnection
            conn.connectTimeout = 30000
            conn.readTimeout = 30000
            conn.instanceFollowRedirects = true

            val status = conn.responseCode
            if (status == HttpURLConnection.HTTP_MOVED_TEMP ||
                status == HttpURLConnection.HTTP_MOVED_PERM ||
                status == 307 || status == 308
            ) {
                currentUrl = conn.getHeaderField("Location")
                    ?: throw Exception("Redirect missing Location header")
                conn.disconnect()
                redirectCount++
                if (redirectCount > 5) throw Exception("Too many redirects")
                continue
            }

            if (status != HttpURLConnection.HTTP_OK) {
                conn.disconnect()
                throw Exception("HTTP $status: ${conn.responseMessage}")
            }

            return conn
        }
    }

    /**
     * Download sample audio for testing if not already present.
     */
    suspend fun downloadSampleWav(): File? = withContext(Dispatchers.IO) {
        val sampleFile = File(modelDir, "sample.wav")
        if (sampleFile.exists() && sampleFile.length() > 0) return@withContext sampleFile
        try {
            val url = "$BASE_URL/test_wavs/0.wav"
            downloadFile(url, sampleFile, "sample.wav", 0)
            sampleFile
        } catch (e: Exception) {
            Log.w(TAG, "Failed to download sample wav", e)
            null
        }
    }

    /**
     * Delete all downloaded model files.
     */
    fun deleteModel() {
        modelDir.deleteRecursively()
        _downloadState.value = DownloadState.NotStarted
    }
}

