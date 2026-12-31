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
 * - Extracts bundled model directories from `assets/models/<dir>/` to `filesDir/models/<dir>/`
 *   on demand (reusing `filesDir/base_voice/` for the untouched legacy base model).
 * - Shares the single extracted `espeak-ng-data/` folder across all bundled Piper models so
 *   zero duplicate dictionary bytes inflate the APK.
 * - Lazily instantiates and caches `OfflineTts` per model directory, switching seamlessly
 *   between all 6 distinct bundled neural models and user-imported custom `.onnx` models.
 * - Automatically falls back if an `en-IE` or secondary bundled model directory is missing so
 *   playback never fails silently.
 */
class SherpaTtsEngineManager(private val context: Context) {

    companion object {
        private const val TAG = "SherpaTtsEngineManager"
        private const val ASSET_MODELS_ROOT = "models"
        private const val BASE_DIR_NAME = "base_voice"
        private const val ASSET_BASE_MODEL_DIR = "$ASSET_MODELS_ROOT/$BASE_DIR_NAME"
        private const val MODEL_PACK_VERSION = "v1.3.0_fp32"
        private const val VERSION_STAMP_FILE = ".model_pack_version"
        const val DEFAULT_SAMPLE_RATE = 22050
    }

    sealed class EngineStatus {
        data object Idle : EngineStatus()
        data object Ready : EngineStatus()
        data class MissingModel(val message: String) : EngineStatus()
        data class Error(val message: String) : EngineStatus()
    }

    private data class ResolvedModel(
        val modelDir: File,
        val dataDir: File?,
        val usedFallback: Boolean,
        val fallbackNote: String? = null
    )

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
     * Checks whether the base model (`base_voice`) is bundled in assets or extracted.
     */
    fun isBaseModelInstalled(): Boolean = isBundledDirAvailable(BASE_DIR_NAME)

    /**
     * Checks whether a specific bundled model directory exists in filesDir or assets.
     */
    fun isBundledDirAvailable(dirName: String): Boolean {
        val extracted = getExtractedDirFor(dirName)
        if (findModelOnnxFile(extracted) != null && File(extracted, "tokens.txt").exists()) {
            return true
        }
        return try {
            val entries = context.assets.list("$ASSET_MODELS_ROOT/$dirName").orEmpty()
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
            val (tts, usedFallback) = ensureEngineLocked(profile)
            // Keep VITS internal speed near 1.0 so our C++17 WSOLA tempo shifter handles speed
            // uniformly across all voices and personas without neural distortion at extreme rates.
            val neuralSpeed = speed.coerceIn(0.85f, 1.15f)
            val maxSid = (tts.numSpeakers() - 1).coerceAtLeast(0)
            // If a multi-speaker en-IE voice fell back to a single-speaker model, clamp sid safely to 0.
            val requestedSid = if (usedFallback) 0 else profile.speakerId
            val sid = requestedSid.coerceIn(0, maxSid)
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
            val (tts, _) = ensureEngineLocked(profile)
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

    private fun ensureEngineLocked(profile: VoiceProfile): Pair<OfflineTts, Boolean> {
        val resolved = resolveModelDirectory(profile)
        val noiseScale = if (profile.isProtectedOriginal) 0.667f else 0.42f
        val noiseScaleW = if (profile.isProtectedOriginal) 0.8f else 0.60f
        val modelKey = "${resolved.modelDir.canonicalPath}|${resolved.dataDir?.canonicalPath.orEmpty()}|$noiseScale"

        val existing = activeTts
        if (existing != null && activeModelKey == modelKey) {
            return existing to resolved.usedFallback
        }

        // Switching models: free previous native engine to conserve RAM on mobile
        releaseLocked()

        val onnxFile = findModelOnnxFile(resolved.modelDir)
            ?: throw ModelMissingException(
                "No .onnx model found in ${resolved.modelDir.name}. Follow SETUP_MODELS.md to install offline voice assets."
            )
        val tokensFile = File(resolved.modelDir, "tokens.txt")
        if (!tokensFile.exists() || tokensFile.length() == 0L) {
            throw ModelMissingException(
                "Missing tokens.txt in ${resolved.modelDir.name}. Follow SETUP_MODELS.md to bundle the complete voice folder."
            )
        }

        val lexiconFile = File(resolved.modelDir, "lexicon.txt")
        val espeakDir = resolved.dataDir
        val resolvedDataDir = if (espeakDir != null && espeakDir.exists() && espeakDir.isDirectory && !espeakDir.list().isNullOrEmpty()) {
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
            noiseScale = noiseScale,
            noiseScaleW = noiseScaleW,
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

        if (resolved.usedFallback && resolved.fallbackNote != null) {
            Log.w(TAG, resolved.fallbackNote)
        }
        Log.i(
            TAG,
            "Initializing OfflineTts for ${profile.name} from ${resolved.modelDir.name}/${onnxFile.name} " +
                "(sid=${if (resolved.usedFallback) 0 else profile.speakerId}, threads=$threadCount, dataDir=${resolvedDataDir.isNotEmpty()})"
        )
        val tts = OfflineTts(assetManager = null, config = ttsConfig)
        activeTts = tts
        activeModelKey = modelKey
        activeSampleRate = tts.sampleRate().takeIf { it > 0 } ?: DEFAULT_SAMPLE_RATE
        return tts to resolved.usedFallback
    }

    private fun resolveModelDirectory(profile: VoiceProfile): ResolvedModel {
        return when (profile.modelSource) {
            VoiceModelSource.IMPORTED_CUSTOM -> {
                val dirName = profile.customModelDirName
                    ?: throw ModelMissingException("Custom voice profile '${profile.name}' has no model directory.")
                val customDir = File(context.filesDir, "custom_voices/$dirName")
                if (!customDir.exists()) {
                    throw ModelMissingException("Custom voice files for '${profile.name}' were removed from storage.")
                }
                val ownEspeak = File(customDir, "espeak-ng-data")
                val dataDir = if (ownEspeak.exists() && ownEspeak.isDirectory && !ownEspeak.list().isNullOrEmpty()) {
                    ownEspeak
                } else {
                    null
                }
                ResolvedModel(modelDir = customDir, dataDir = dataDir, usedFallback = false)
            }

            VoiceModelSource.BASE_ASSET -> {
                // Always ensure the shared espeak-ng-data from base_voice is extracted once.
                val sharedBaseDir = ensureBundledExtracted(BASE_DIR_NAME)
                val sharedEspeak = File(sharedBaseDir, "espeak-ng-data").takeIf {
                    it.exists() && it.isDirectory && !it.list().isNullOrEmpty()
                }

                val requestedDirName = profile.bundledModelDirName?.takeIf { it.isNotBlank() } ?: BASE_DIR_NAME
                if (requestedDirName == BASE_DIR_NAME) {
                    if (!hasValidModelFiles(sharedBaseDir)) {
                        throw ModelMissingException(
                            "Base voice model not bundled yet. Add en_GB-jenny_dioco-medium.onnx, tokens.txt, " +
                                "and espeak-ng-data/ to app/src/main/assets/models/base_voice/ (see SETUP_MODELS.md)."
                        )
                    }
                    return ResolvedModel(
                        modelDir = sharedBaseDir,
                        dataDir = sharedEspeak,
                        usedFallback = false
                    )
                }

                val targetDir = ensureBundledExtracted(requestedDirName)
                if (hasValidModelFiles(targetDir)) {
                    val ownEspeak = File(targetDir, "espeak-ng-data").takeIf {
                        it.exists() && it.isDirectory && !it.list().isNullOrEmpty()
                    }
                    return ResolvedModel(
                        modelDir = targetDir,
                        dataDir = ownEspeak ?: sharedEspeak,
                        usedFallback = false
                    )
                }

                // Automatic fallback chain if a bundled model (e.g. en-IE VCTK) is missing:
                // Try warm en-GB voice -> en-US voice -> base_voice (never fail silently).
                val fallbackCandidates = listOf("gb_northern", "us_ryan", "us_joe", BASE_DIR_NAME)
                    .filter { it != requestedDirName }

                for (candidate in fallbackCandidates) {
                    val candDir = if (candidate == BASE_DIR_NAME) sharedBaseDir else ensureBundledExtracted(candidate)
                    if (hasValidModelFiles(candDir)) {
                        val ownEspeak = File(candDir, "espeak-ng-data").takeIf {
                            it.exists() && it.isDirectory && !it.list().isNullOrEmpty()
                        }
                        return ResolvedModel(
                            modelDir = candDir,
                            dataDir = ownEspeak ?: sharedEspeak,
                            usedFallback = true,
                            fallbackNote = "Voice '${profile.name}' model '$requestedDirName' not bundled; falling back to '$candidate'."
                        )
                    }
                }

                throw ModelMissingException(
                    "No offline voice models found in assets/models/. See SETUP_MODELS.md to bundle the voice models."
                )
            }
        }
    }

    private fun getExtractedDirFor(dirName: String): File =
        if (dirName == BASE_DIR_NAME) {
            File(context.filesDir, BASE_DIR_NAME)
        } else {
            File(context.filesDir, "models/$dirName")
        }

    private fun ensureBundledExtracted(dirName: String): File {
        if (dirName != BASE_DIR_NAME) {
            migrateExtractedModelsIfNeeded()
        }
        val targetDir = getExtractedDirFor(dirName)
        if (!hasValidModelFiles(targetDir)) {
            copyAssetTreeIfPresent(context.assets, "$ASSET_MODELS_ROOT/$dirName", targetDir)
        }
        return targetDir
    }

    /**
     * When upgrading from older builds that extracted int8 quantized models (e.g. v1.1.0–v1.2.1),
     * wipe `filesDir/models/` once so fresh full-precision fp32 models extract cleanly.
     * Leaves `filesDir/custom_voices/` and `filesDir/base_voice/` completely untouched.
     */
    private fun migrateExtractedModelsIfNeeded() {
        val stampFile = File(context.filesDir, VERSION_STAMP_FILE)
        val currentStamp = runCatching { stampFile.readText().trim() }.getOrNull()
        if (currentStamp == MODEL_PACK_VERSION) return

        val modelsDir = File(context.filesDir, "models")
        if (modelsDir.exists()) {
            Log.i(TAG, "Upgrading extracted voice models from '${currentStamp ?: "legacy"}' to '$MODEL_PACK_VERSION'")
            modelsDir.deleteRecursively()
        }
        runCatching { stampFile.writeText(MODEL_PACK_VERSION) }
    }

    private fun hasValidModelFiles(dir: File): Boolean =
        findModelOnnxFile(dir) != null && File(dir, "tokens.txt").let { it.exists() && it.length() > 0L }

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
