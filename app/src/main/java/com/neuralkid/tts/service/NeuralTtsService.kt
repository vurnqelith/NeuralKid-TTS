package com.neuralkid.tts.service

import android.media.AudioFormat
import android.speech.tts.SynthesisCallback
import android.speech.tts.SynthesisRequest
import android.speech.tts.TextToSpeech
import android.speech.tts.TextToSpeechService
import android.speech.tts.Voice
import android.util.Log
import com.neuralkid.tts.NeuralKidApp
import com.neuralkid.tts.audio.DspProcessor
import com.neuralkid.tts.data.VoicePersona
import com.neuralkid.tts.data.VoiceProfile
import com.neuralkid.tts.engine.SherpaTtsEngineManager
import com.neuralkid.tts.engine.TextSegmenter
import kotlinx.coroutines.runBlocking
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.ln

/**
 * System-wide 100% offline Android Text-to-Speech Service.
 *
 * Registered via `android.intent.action.TTS_SERVICE` in AndroidManifest.xml.
 * Supports:
 * - Live switching to whichever Voice + Persona combination is active in `VoiceRepository`.
 * - Accurate `en-IE`, `en-US`, and `en-GB` locale advertisement.
 * - Sentence/ellipsis breath-group chunking with timed persona pauses.
 * - Real-time native C++17 DSP processing (keeps Voice 7 untouched on Default persona).
 * - Immediate `onStop()` interruption via atomic cancellation flag.
 */
class NeuralTtsService : TextToSpeechService() {

    companion object {
        private const val TAG = "NeuralTtsService"
        private const val MAX_STREAM_CHUNK_BYTES = 8192
    }

    private val app by lazy { applicationContext as NeuralKidApp }
    private val isStopped = AtomicBoolean(false)

    @Volatile
    private var currentLanguage: String = "eng"

    override fun onCreate() {
        super.onCreate()
        Log.i(TAG, "NeuralTtsService created (100% offline)")
    }

    override fun onIsLanguageAvailable(lang: String?, country: String?, variant: String?): Int {
        if (lang.isNullOrBlank()) return TextToSpeech.LANG_NOT_SUPPORTED
        val normalized = lang.lowercase(Locale.ROOT)
        return when (normalized) {
            "en", "eng" -> {
                val c = country?.uppercase(Locale.ROOT).orEmpty()
                when (c) {
                    "IE", "IRL", "GB", "GBR", "US", "USA" -> TextToSpeech.LANG_COUNTRY_AVAILABLE
                    else -> TextToSpeech.LANG_AVAILABLE
                }
            }
            "hi", "hin" -> {
                val c = country?.uppercase(Locale.ROOT).orEmpty()
                when (c) {
                    "IN", "IND" -> TextToSpeech.LANG_COUNTRY_AVAILABLE
                    else -> TextToSpeech.LANG_AVAILABLE
                }
            }
            else -> TextToSpeech.LANG_NOT_SUPPORTED
        }
    }

    override fun onGetLanguage(): Array<String> = arrayOf(currentLanguage, "IRL", "")

    override fun onLoadLanguage(lang: String?, country: String?, variant: String?): Int {
        val status = onIsLanguageAvailable(lang, country, variant)
        if (status >= TextToSpeech.LANG_AVAILABLE && !lang.isNullOrBlank()) {
            currentLanguage = lang.lowercase(Locale.ROOT)
        }
        return status
    }

    override fun onGetVoices(): MutableList<Voice> {
        val profiles = runBlocking { app.voiceRepository.getAllVoices() }
        return profiles.map { profile ->
            val locale = Locale.forLanguageTag(profile.localeTag.ifBlank { "en-GB" })
            Voice(
                profile.id,
                locale,
                Voice.QUALITY_VERY_HIGH,
                Voice.LATENCY_NORMAL,
                false,
                emptySet()
            )
        }.toMutableList()
    }

    override fun onGetDefaultVoiceNameFor(lang: String?, country: String?, variant: String?): String {
        val active = runBlocking { app.voiceRepository.getDefaultVoice() }
        return active.id
    }

    override fun onLoadVoice(voiceName: String?): Int {
        if (voiceName.isNullOrBlank()) return TextToSpeech.ERROR
        val profiles = runBlocking { app.voiceRepository.getAllVoices() }
        val found = profiles.firstOrNull { it.id == voiceName } ?: return TextToSpeech.ERROR
        return runBlocking {
            app.engineManager.warmUp(found).fold(
                onSuccess = { TextToSpeech.SUCCESS },
                onFailure = { TextToSpeech.ERROR }
            )
        }
    }

    override fun onIsValidVoiceName(voiceName: String?): Int {
        if (voiceName.isNullOrBlank()) return TextToSpeech.ERROR
        val profiles = runBlocking { app.voiceRepository.getAllVoices() }
        return if (profiles.any { it.id == voiceName }) TextToSpeech.SUCCESS else TextToSpeech.ERROR
    }

    override fun onStop() {
        isStopped.set(true)
    }

    override fun onSynthesizeText(request: SynthesisRequest?, callback: SynthesisCallback?) {
        if (request == null || callback == null) return
        isStopped.set(false)

        val text = request.charSequenceText?.toString()?.trim().orEmpty()
        if (text.isEmpty()) {
            callback.start(SherpaTtsEngineManager.DEFAULT_SAMPLE_RATE, AudioFormat.ENCODING_PCM_16BIT, 1)
            callback.done()
            return
        }

        // Resolve requested voice + active speaking persona
        val (profile, persona) = resolveProfileAndPersona(request)

        // Android system TTS settings supply speechRate (100 = 1.0x) and pitch (100 = 1.0x)
        val systemRateMultiplier = (request.speechRate.takeIf { it > 0 } ?: 100) / 100.0f
        val systemPitchRatio = ((request.pitch.takeIf { it > 0 } ?: 100) / 100.0f).coerceIn(0.5f, 2.0f)
        val systemPitchOffsetSt = (12.0 * ln(systemPitchRatio.toDouble()) / ln(2.0)).toFloat()

        // Default / Natural persona leaves the voice's baseline audio pipeline completely untouched.
        val combinedRateMultiplier = systemRateMultiplier * (if (persona.isDefault) 1.0f else persona.rateMultiplier)
        val combinedPitchOffsetSt = systemPitchOffsetSt + (if (persona.isDefault) 0.0f else persona.pitchOffsetSemitones)
        val pauseConfig = if (persona.isDefault) null else persona.pauseConfig

        val segments = TextSegmenter.segment(
            rawText = text,
            prosodyScale = profile.prosodyScale,
            pauseConfig = pauseConfig
        )
        if (segments.isEmpty()) {
            callback.start(SherpaTtsEngineManager.DEFAULT_SAMPLE_RATE, AudioFormat.ENCODING_PCM_16BIT, 1)
            callback.done()
            return
        }

        var streamStarted = false
        var duckingActive = false
        var activeSampleRate = SherpaTtsEngineManager.DEFAULT_SAMPLE_RATE

        try {
            for (segment in segments) {
                if (isStopped.get()) {
                    callback.done()
                    return
                }

                val synthResult = runBlocking {
                    app.engineManager.synthesizeChunk(
                        text = segment.text,
                        profile = profile,
                        speed = 1.0f
                    )
                }

                if (isStopped.get()) {
                    callback.done()
                    return
                }

                val generated = synthResult.getOrElse { error ->
                    Log.e(TAG, "Synthesis error: ${error.message}")
                    if (!streamStarted) {
                        callback.error(TextToSpeech.ERROR_SYNTHESIS)
                    } else {
                        callback.done()
                    }
                    return
                }

                val sampleRate = generated.sampleRate.takeIf { it > 0 }
                    ?: SherpaTtsEngineManager.DEFAULT_SAMPLE_RATE

                if (!streamStarted) {
                    activeSampleRate = sampleRate
                    val status = callback.start(
                        activeSampleRate,
                        AudioFormat.ENCODING_PCM_16BIT,
                        1
                    )
                    if (status != TextToSpeech.SUCCESS) {
                        return
                    }
                    streamStarted = true
                    app.ambientAudioManager.notifyTtsSpeakingStarted()
                    duckingActive = true
                }

                // Run full native C++17 DSP pipeline (formant, pitch, WSOLA tempo, EQ, soft limiter)
                val pcmBytes = DspProcessor.processToPcm16Bytes(
                    samples = generated.samples,
                    sampleRate = sampleRate,
                    profile = profile,
                    externalRateMultiplier = combinedRateMultiplier,
                    externalPitchOffsetSemitones = combinedPitchOffsetSt
                )

                if (isStopped.get()) {
                    callback.done()
                    return
                }

                if (!streamBytes(callback, pcmBytes)) {
                    return
                }

                // Append exact timed pause silence for the active Persona (or default prosody pauses)
                if (segment.trailingPauseMs > 0 && !isStopped.get()) {
                    val effectivePauseMs = (segment.trailingPauseMs / systemRateMultiplier.coerceIn(0.6f, 1.8f)).toInt()
                    val silenceBytes = ((activeSampleRate * (effectivePauseMs / 1000.0)).toInt() * 2).coerceAtLeast(0)
                    val evenSilenceBytes = silenceBytes and 1.inv()
                    if (evenSilenceBytes > 0) {
                        val zeros = ByteArray(minOf(evenSilenceBytes, MAX_STREAM_CHUNK_BYTES))
                        var remaining = evenSilenceBytes
                        while (remaining > 0 && !isStopped.get()) {
                            val chunk = minOf(remaining, zeros.size)
                            val ret = callback.audioAvailable(zeros, 0, chunk)
                            if (ret != TextToSpeech.SUCCESS) return
                            remaining -= chunk
                        }
                    }
                }
            }

            if (streamStarted) {
                callback.done()
            } else {
                callback.error(TextToSpeech.ERROR_SYNTHESIS)
            }
        } catch (t: Throwable) {
            Log.e(TAG, "Unhandled exception inside NeuralTtsService", t)
            if (streamStarted) {
                callback.done()
            } else {
                callback.error(TextToSpeech.ERROR_SYNTHESIS)
            }
        } finally {
            if (duckingActive) {
                app.ambientAudioManager.notifyTtsSpeakingStopped()
            }
        }
    }

    private fun resolveProfileAndPersona(request: SynthesisRequest): Pair<VoiceProfile, VoicePersona> = runBlocking {
        val defaultProfile = app.voiceRepository.getDefaultVoice()
        val persona = app.voiceRepository.getDefaultPersona()
        val requestedName = request.voiceName
        if (requestedName.isNullOrBlank()) return@runBlocking defaultProfile to persona
        val all = app.voiceRepository.getAllVoices()
        val profile = all.firstOrNull { it.id == requestedName } ?: defaultProfile
        profile to persona
    }

    private fun streamBytes(callback: SynthesisCallback, pcmBytes: ByteArray): Boolean {
        val maxBuf = callback.maxBufferSize.coerceAtLeast(1024).coerceAtMost(MAX_STREAM_CHUNK_BYTES)
        var offset = 0
        while (offset < pcmBytes.size && !isStopped.get()) {
            val remaining = pcmBytes.size - offset
            val length = minOf(remaining, maxBuf) and 1.inv() // maintain 16-bit sample alignment
            if (length <= 0) break
            val ret = callback.audioAvailable(pcmBytes, offset, length)
            if (ret != TextToSpeech.SUCCESS) {
                return false
            }
            offset += length
        }
        return !isStopped.get()
    }

    override fun onDestroy() {
        isStopped.set(true)
        super.onDestroy()
    }
}
