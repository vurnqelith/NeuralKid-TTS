package com.neuralkid.tts.engine

import android.content.Context
import android.content.res.AssetManager
import android.util.Log
import com.k2fsa.sherpa.onnx.GeneratedAudio
import com.k2fsa.sherpa.onnx.OfflineTts
import com.k2fsa.sherpa.onnx.OfflineTtsConfig
import com.k2fsa.sherpa.onnx.OfflineTtsModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsVitsModelConfig
import com.neuralkid.tts.data.VoiceModelSource
import com.neuralkid.tts.data.VoiceProfile
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.io.FileOutputStream

/**
 * Thread-safe lifecycle manager for the offline Sherpa-ONNX `OfflineTts` engine.
 *
 * Responsibilities:
 * - Extracts the bundled base model from `assets/models/base_voice/` to `filesDir/base_voice/` once.
 * - Lazily instantiates and caches `OfflineTts` for the active model directory (switching seamlessly
 *   when the user selects an imported custom `.onnx` model).
 * - Reports clear actionable setup errors if `SETUP_MODELS.md` steps have not yet been completed.
 */
class SherpaTtsEngineManager(private val context: Context) {

    companion object {
        private const val TAG = "SherpaTtsEngineManager"
        private const val ASSET_BASE_MODEL_DIR = "models/base_voice"
        private const val EXTRACTED_BASE_DIR_NAME = "base_voice"
        const val DEFAULT_SAMPLE_RATE = 22050
    }

    sealed class EngineStatus {
        data object Idle : EngineStatus()
        data object Ready : EngineStatus()
        data class MissingModel(val message: String) : EngineStatus()
        data class Error(val message: String) : EngineStatus()
    }

    private val mutex = Mutex()

    @Volatile
    private var activeTts: OfflineTts? = null

    @Volatile
    private var activeModelKey: String? = null

    @Volatile
    private var activeSampleRate: Int = DEFAULT_SAMPLE_RATE

    @Volatile
    var lastStatus: EngineStatus = EngineStatus.Idle
        private set

    /**
     * Checks whether a valid `.onnx` + `tokens.txt` base model is bundled in assets or extracted.
     */
    fun isBaseModelInstalled(): Boolean {
        val extracted = File(context.filesDir, EXTRACTED_BASE_DIR_NAME)
        if (findModelOnnxFile(extracted) != null && File(extracted, "tokens.txt").exists()) {
            return true
        }
        return try {
            val entries = context.assets.list(ASSET_BASE_MODEL_DIR).orEmpty()
            entries.any { it.endsWith(".onnx", ignoreCase = true) } && entries.contains("tokens.txt")
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Generates raw mono float PCM for a single breath-group [text] using [profile].
     * Always runs on a background thread; serialized safely via coroutine Mutex.
     */
    suspend fun synthesizeChunk(
        text: String,
        profile: VoiceProfile,
        speed: Float = 1.0f
    ): Result<GeneratedAudio> = mutex.withLock {
        try {
            val tts = ensureEngineLocked(profile)
            // Keep VITS internal speed near 1.0 so our C++17 WSOLA tempo shifter handles speed
            // uniformly across all presets and avoids neural distortion at extreme rates.
            val neuralSpeed = speed.coerceIn(0.85f, 1.15f)
            val sid = profile.speakerId.coerceIn(0, (tts.numSpeakers() - 1).coerceAtLeast(0))
            val audio = tts.generate(text = text, sid = sid, speed = neuralSpeed)
            lastStatus = EngineStatus.Ready
            Result.success(audio)
        } catch (e: ModelMissingException) {
            lastStatus = EngineStatus.MissingModel(e.message ?: "Voice model files missing.")
            Result.failure(e)
        } catch (t: Throwable) {
            Log.e(TAG, "Synthesis failed for profile=${profile.id}", t)
            lastStatus = EngineStatus.Error(t.message ?: "Sherpa-ONNX synthesis error.")
            Result.failure(t)
        }
    }

    /**
     * Returns the active engine sample rate (22050 Hz for standard Piper medium voices).
     */
    fun currentSampleRate(): Int = activeSampleRate

    /**
     * Preloads the engine for [profile] so the first spoken utterance has minimal latency.
     */
    suspend fun warmUp(profile: VoiceProfile): Result<Int> = mutex.withLock {
        try {
            val tts = ensureEngineLocked(profile)
            lastStatus = EngineStatus.Ready
            Result.success(tts.sampleRate())
        } catch (e: ModelMissingException) {
            lastStatus = EngineStatus.MissingModel(e.message ?: "Base voice model missing.")
            Result.failure(e)
        } catch (t: Throwable) {
            Log.e(TAG, "Engine warm-up failed", t)
            lastStatus = EngineStatus.Error(t.message ?: "Failed to initialize OfflineTts.")
            Result.failure(t)
        }
    }

    /**
     * Releases native ONNX Runtime resources safely.
     */
    suspend fun release() = mutex.withLock {
        releaseLocked()
    }

    private fun releaseLocked() {
        try {
            activeTts?.free()
        } catch (t: Throwable) {
            Log.w(TAG, "Error freeing OfflineTts", t)
        }
        activeTts = null
        activeModelKey = null
    }

    private fun ensureEngineLocked(profile: VoiceProfile): OfflineTts {
        val modelDir = resolveModelDirectory(profile)
        val modelKey = modelDir.canonicalPath

        val existing = activeTts
        if (existing != null && activeModelKey == modelKey) {
            return existing
        }

        // Switching models: free previous native engine to conserve RAM on mobile
        releaseLocked()

        val onnxFile = findModelOnnxFile(modelDir)
            ?: throw ModelMissingException(
                "No .onnx model found in ${modelDir.name}. Follow SETUP_MODELS.md to install en_GB-jenny_dioco-medium.onnx."
            )
        val tokensFile = File(modelDir, "tokens.txt")
        if (!tokensFile.exists() || tokensFile.length() == 0L) {
            throw ModelMissingException(
                "Missing tokens.txt in ${modelDir.name}. Follow SETUP_MODELS.md to bundle the complete base voice folder."
            )
        }

        val lexiconFile = File(modelDir, "lexicon.txt")
        val espeakDir = File(modelDir, "espeak-ng-data")
        val resolvedDataDir = if (espeakDir.exists() && espeakDir.isDirectory && !espeakDir.list().isNullOrEmpty()) {
            espeakDir.absolutePath
        } else {
            ""
        }

        val threadCount = Runtime.getRuntime().availableProcessors().coerceIn(2, 4)

        val vitsConfig = OfflineTtsVitsModelConfig(
            model = onnxFile.absolutePath,
            lexicon = if (lexiconFile.exists() && lexiconFile.length() > 0L) lexiconFile.absolutePath else "",
            tokens = tokensFile.absolutePath,
            dataDir = resolvedDataDir,
            noiseScale = 0.667f,
            noiseScaleW = 0.8f,
            lengthScale = 1.0f
        )

        val modelConfig = OfflineTtsModelConfig(
            vits = vitsConfig,
            numThreads = threadCount,
            debug = false,
            provider = "cpu"
        )

        val ttsConfig = OfflineTtsConfig(
            model = modelConfig,
            maxNumSentences = 1,
            silenceScale = (0.18f * profile.prosodyScale).coerceIn(0.10f, 0.35f)
        )

        Log.i(TAG, "Initializing OfflineTts from ${onnxFile.name} (threads=$threadCount, dataDir=${resolvedDataDir.isNotEmpty()})")
        val tts = OfflineTts(assetManager = null, config = ttsConfig)
        activeTts = tts
        activeModelKey = modelKey
        activeSampleRate = tts.sampleRate().takeIf { it > 0 } ?: DEFAULT_SAMPLE_RATE
        return tts
    }

    private fun resolveModelDirectory(profile: VoiceProfile): File {
        return when (profile.modelSource) {
            VoiceModelSource.IMPORTED_CUSTOM -> {
                val dirName = profile.customModelDirName
                    ?: throw ModelMissingException("Custom voice profile '${profile.name}' has no model directory.")
                val customDir = File(context.filesDir, "custom_voices/$dirName")
                if (!customDir.exists()) {
                    throw ModelMissingException("Custom voice files for '${profile.name}' were removed from storage.")
                }
                customDir
            }
            VoiceModelSource.BASE_ASSET -> {
                val extractedDir = File(context.filesDir, EXTRACTED_BASE_DIR_NAME)
                val alreadyExtracted = findModelOnnxFile(extractedDir) != null &&
                    File(extractedDir, "tokens.txt").exists()
                if (!alreadyExtracted) {
                    copyAssetTreeIfPresent(context.assets, ASSET_BASE_MODEL_DIR, extractedDir)
                }
                if (findModelOnnxFile(extractedDir) == null || !File(extractedDir, "tokens.txt").exists()) {
                    throw ModelMissingException(
                        "Base voice model not bundled yet. Add en_GB-jenny_dioco-medium.onnx, tokens.txt, " +
                            "and espeak-ng-data/ to app/src/main/assets/models/base_voice/ (see SETUP_MODELS.md)."
                    )
                }
                extractedDir
            }
        }
    }

    private fun findModelOnnxFile(dir: File): File? {
        if (!dir.exists() || !dir.isDirectory) return null
        return dir.listFiles { f -> f.isFile && f.extension.equals("onnx", ignoreCase = true) }
            ?.maxByOrNull { it.length() }
    }

    private fun copyAssetTreeIfPresent(assets: AssetManager, assetPath: String, targetDir: File) {
        val entries = try {
            assets.list(assetPath).orEmpty()
        } catch (_: Exception) {
            emptyArray()
        }
        if (entries.isEmpty()) return

        targetDir.mkdirs()
        val buffer = ByteArray(16 * 1024)

        for (entry in entries) {
            // Skip placeholder README files
            if (entry.equals("README.md", ignoreCase = true)) continue

            val childAssetPath = "$assetPath/$entry"
            val childTarget = File(targetDir, entry)
            val subEntries = try {
                assets.list(childAssetPath).orEmpty()
            } catch (_: Exception) {
                emptyArray()
            }

            if (subEntries.isNotEmpty()) {
                copyAssetTreeIfPresent(assets, childAssetPath, childTarget)
            } else {
                assets.open(childAssetPath).use { input ->
                    FileOutputStream(childTarget).use { output ->
                        var read: Int
                        while (input.read(buffer).also { read = it } != -1) {
                            output.write(buffer, 0, read)
                        }
                    }
                }
            }
        }
    }

    class ModelMissingException(message: String) : IllegalStateException(message)
}
