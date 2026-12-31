package com.neuralkid.tts.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import com.neuralkid.tts.data.VoicePersona
import com.neuralkid.tts.data.VoicePersonas
import com.neuralkid.tts.data.VoiceProfile
import com.neuralkid.tts.engine.SherpaTtsEngineManager
import com.neuralkid.tts.engine.TextSegmenter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.sqrt

/**
 * Plays live voice previews in the Compose UI using Android `AudioTrack`,
 * running the exact same TextSegmenter -> Sherpa-ONNX -> C++17 DSP pipeline
 * used by the system-wide `NeuralTtsService`.
 *
 * Uses a monotonic playback generation counter so rapid Preview clicks cleanly
 * cancel older jobs with zero overlapping audio or stale UI state updates.
 */
class PcmPreviewPlayer(
    private val engineManager: SherpaTtsEngineManager,
    private val ambientAudioManager: AmbientAudioManager? = null
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private var playJob: Job? = null
    private val stopFlag = AtomicBoolean(false)
    private val playbackGeneration = AtomicLong(0L)

    @Volatile
    private var activeTrack: AudioTrack? = null

    private val _isPlaying = MutableStateFlow(false)
    val isPlaying: StateFlow<Boolean> = _isPlaying.asStateFlow()

    private val _playingVoiceId = MutableStateFlow<String?>(null)
    val playingVoiceId: StateFlow<String?> = _playingVoiceId.asStateFlow()

    private val _amplitudeLevel = MutableStateFlow(0.0f)
    val amplitudeLevel: StateFlow<Float> = _amplitudeLevel.asStateFlow()

    /**
     * Synthesizes and plays [text] using [profile] + [persona].
     * Cancels any ongoing preview cleanly before starting new playback.
     */
    fun speakPreview(
        text: String,
        profile: VoiceProfile,
        persona: VoicePersona = VoicePersonas.DEFAULT,
        playingTag: String = profile.id,
        onError: ((String) -> Unit)? = null
    ) {
        stop()
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return

        val myGen = playbackGeneration.incrementAndGet()
        stopFlag.set(false)
        _isPlaying.value = true
        _playingVoiceId.value = playingTag

        playJob = scope.launch {
            var track: AudioTrack? = null
            var duckingActive = false
            try {
                // Default / Natural persona leaves Voice 7 (and every voice) completely unmodified.
                val pauseConfig = if (persona.isDefault) null else persona.pauseConfig
                val rateMult = if (persona.isDefault) 1.0f else persona.rateMultiplier
                val pitchOffsetSt = if (persona.isDefault) 0.0f else persona.pitchOffsetSemitones

                val segments = TextSegmenter.segment(
                    rawText = trimmed,
                    prosodyScale = profile.prosodyScale,
                    pauseConfig = pauseConfig
                )
                if (segments.isEmpty()) return@launch

                for (segment in segments) {
                    if (isCancelled(myGen) || !isActive) break

                    val synthResult = engineManager.synthesizeChunk(
                        text = segment.text,
                        profile = profile,
                        speed = 1.0f
                    )
                    if (isCancelled(myGen) || !isActive) break

                    val generated = synthResult.getOrElse { err ->
                        if (!isCancelled(myGen)) {
                            onError?.invoke(err.message ?: "Unable to synthesize preview audio.")
                        }
                        return@launch
                    }

                    val sampleRate = generated.sampleRate.takeIf { it > 0 }
                        ?: SherpaTtsEngineManager.DEFAULT_SAMPLE_RATE

                    val pcmShorts = DspProcessor.processToShortArray(
                        samples = generated.samples,
                        sampleRate = sampleRate,
                        profile = profile,
                        externalRateMultiplier = rateMult,
                        externalPitchOffsetSemitones = pitchOffsetSt
                    )
                    if (isCancelled(myGen) || !isActive) break

                    if (track == null || track.sampleRate != sampleRate) {
                        releaseTrack(track)
                        track = buildAudioTrack(sampleRate)
                        activeTrack = track
                        track.play()
                    }

                    if (!duckingActive) {
                        ambientAudioManager?.notifyTtsSpeakingStarted()
                        duckingActive = true
                    }

                    writeShortsWithMetering(track, pcmShorts, myGen)

                    if (segment.trailingPauseMs > 0 && !isCancelled(myGen) && isActive) {
                        val silenceSamples = (sampleRate * (segment.trailingPauseMs / 1000.0)).toInt()
                            .coerceAtLeast(0)
                        if (silenceSamples > 0) {
                            if (!isCancelled(myGen)) _amplitudeLevel.value = 0.0f
                            val silence = ShortArray(minOf(silenceSamples, sampleRate))
                            var remaining = silenceSamples
                            while (remaining > 0 && !isCancelled(myGen) && isActive) {
                                val chunk = minOf(remaining, silence.size)
                                track.write(silence, 0, chunk)
                                remaining -= chunk
                            }
                        }
                    }
                }
            } catch (_: CancellationException) {
                // Clean cancellation on rapid switch
            } catch (t: Throwable) {
                if (!isCancelled(myGen)) {
                    onError?.invoke(t.message ?: "Audio preview playback error.")
                }
            } finally {
                if (duckingActive) {
                    ambientAudioManager?.notifyTtsSpeakingStopped()
                }
                releaseTrack(track)
                if (playbackGeneration.get() == myGen) {
                    activeTrack = null
                    _amplitudeLevel.value = 0.0f
                    _isPlaying.value = false
                    _playingVoiceId.value = null
                }
            }
        }
    }

    /** Immediately stops synthesis and flushes the AudioTrack buffer with zero overlap. */
    fun stop() {
        playbackGeneration.incrementAndGet()
        stopFlag.set(true)
        playJob?.cancel()
        playJob = null
        activeTrack?.let { t ->
            try {
                t.pause()
                t.flush()
            } catch (_: Exception) {
            }
        }
        activeTrack = null
        _amplitudeLevel.value = 0.0f
        _isPlaying.value = false
        _playingVoiceId.value = null
    }

    private fun isCancelled(gen: Long): Boolean = stopFlag.get() || playbackGeneration.get() != gen

    private fun writeShortsWithMetering(track: AudioTrack, samples: ShortArray, gen: Long) {
        val chunkSize = 1024
        var offset = 0
        while (offset < samples.size && !isCancelled(gen)) {
            val count = minOf(chunkSize, samples.size - offset)
            var sumSq = 0.0
            for (i in 0 until count) {
                val norm = samples[offset + i] / 32768.0
                sumSq += norm * norm
            }
            val rms = sqrt(sumSq / count).toFloat()
            if (!isCancelled(gen)) {
                _amplitudeLevel.value = (rms * 3.4f).coerceIn(0.0f, 1.0f)
            }
            val written = track.write(samples, offset, count)
            if (written <= 0) break
            offset += written
        }
    }

    private fun buildAudioTrack(sampleRate: Int): AudioTrack {
        val minBuf = AudioTrack.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(4096)

        return AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(sampleRate)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
            )
            .setTransferMode(AudioTrack.MODE_STREAM)
            .setBufferSizeInBytes(minBuf * 2)
            .build()
    }

    private fun releaseTrack(track: AudioTrack?) {
        if (track == null) return
        try {
            track.stop()
        } catch (_: Exception) {
        }
        try {
            track.release()
        } catch (_: Exception) {
        }
    }
}
