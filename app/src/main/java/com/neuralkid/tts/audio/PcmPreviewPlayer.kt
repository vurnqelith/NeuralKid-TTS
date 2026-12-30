package com.neuralkid.tts.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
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
import kotlin.math.sqrt

/**
 * Plays live voice previews in the Compose UI using Android `AudioTrack`,
 * running the exact same TextSegmenter -> Sherpa-ONNX -> C++17 DSP pipeline
 * used by the system-wide `NeuralTtsService`.
 */
class PcmPreviewPlayer(
    private val engineManager: SherpaTtsEngineManager
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private var playJob: Job? = null
    private val stopFlag = AtomicBoolean(false)

    @Volatile
    private var activeTrack: AudioTrack? = null

    private val _isPlaying = MutableStateFlow(false)
    val isPlaying: StateFlow<Boolean> = _isPlaying.asStateFlow()

    private val _playingVoiceId = MutableStateFlow<String?>(null)
    val playingVoiceId: StateFlow<String?> = _playingVoiceId.asStateFlow()

    private val _amplitudeLevel = MutableStateFlow(0.0f)
    val amplitudeLevel: StateFlow<Float> = _amplitudeLevel.asStateFlow()

    /**
     * Synthesizes and plays [text] using [profile]. Cancels any ongoing preview instantly.
     */
    fun speakPreview(
        text: String,
        profile: VoiceProfile,
        onError: ((String) -> Unit)? = null
    ) {
        stop()
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return

        stopFlag.set(false)
        _isPlaying.value = true
        _playingVoiceId.value = profile.id

        playJob = scope.launch {
            var track: AudioTrack? = null
            try {
                val segments = TextSegmenter.segment(trimmed, prosodyScale = profile.prosodyScale)
                if (segments.isEmpty()) return@launch

                for (segment in segments) {
                    if (stopFlag.get() || !isActive) break

                    val synthResult = engineManager.synthesizeChunk(
                        text = segment.text,
                        profile = profile,
                        speed = 1.0f
                    )
                    if (stopFlag.get() || !isActive) break

                    val generated = synthResult.getOrElse { err ->
                        onError?.invoke(err.message ?: "Unable to synthesize preview audio.")
                        return@launch
                    }

                    val sampleRate = generated.sampleRate.takeIf { it > 0 }
                        ?: SherpaTtsEngineManager.DEFAULT_SAMPLE_RATE

                    val pcmShorts = DspProcessor.processToShortArray(
                        samples = generated.samples,
                        sampleRate = sampleRate,
                        profile = profile
                    )
                    if (stopFlag.get() || !isActive) break

                    if (track == null || track.sampleRate != sampleRate) {
                        releaseTrack(track)
                        track = buildAudioTrack(sampleRate)
                        activeTrack = track
                        track.play()
                    }

                    writeShortsWithMetering(track, pcmShorts)

                    if (segment.trailingPauseMs > 0 && !stopFlag.get() && isActive) {
                        val silenceSamples = (sampleRate * (segment.trailingPauseMs / 1000.0)).toInt()
                            .coerceAtLeast(0)
                        if (silenceSamples > 0) {
                            _amplitudeLevel.value = 0.0f
                            val silence = ShortArray(minOf(silenceSamples, sampleRate))
                            var remaining = silenceSamples
                            while (remaining > 0 && !stopFlag.get() && isActive) {
                                val chunk = minOf(remaining, silence.size)
                                track.write(silence, 0, chunk)
                                remaining -= chunk
                            }
                        }
                    }
                }
            } catch (_: CancellationException) {
                // Clean cancellation
            } catch (t: Throwable) {
                onError?.invoke(t.message ?: "Audio preview playback error.")
            } finally {
                releaseTrack(track)
                activeTrack = null
                _amplitudeLevel.value = 0.0f
                _isPlaying.value = false
                _playingVoiceId.value = null
            }
        }
    }

    /** Immediately stops synthesis and flushes the AudioTrack buffer. */
    fun stop() {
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
        _amplitudeLevel.value = 0.0f
        _isPlaying.value = false
        _playingVoiceId.value = null
    }

    private fun writeShortsWithMetering(track: AudioTrack, samples: ShortArray) {
        val chunkSize = 1024
        var offset = 0
        while (offset < samples.size && !stopFlag.get()) {
            val count = minOf(chunkSize, samples.size - offset)
            var sumSq = 0.0
            for (i in 0 until count) {
                val norm = samples[offset + i] / 32768.0
                sumSq += norm * norm
            }
            val rms = sqrt(sumSq / count).toFloat()
            _amplitudeLevel.value = (rms * 3.4f).coerceIn(0.0f, 1.0f)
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
