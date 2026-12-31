package com.neuralkid.tts.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.PlaybackParams
import android.util.Log
import com.neuralkid.tts.data.AmbientParameterRanges
import com.neuralkid.tts.data.AmbientRepository
import com.neuralkid.tts.data.AmbientSettings
import com.neuralkid.tts.data.AmbientTrack
import com.neuralkid.tts.service.AmbientAudioService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicInteger

/**
 * Offline singleton background audio mixer for book reading.
 *
 * Uses native Android `MediaPlayer` + `PlaybackParams` (zero external SDKs, zero network):
 * - Custom playback speed (`0.25x – 3.00x`) and pitch (`0.50x – 2.00x`) updated live
 * - Seamless looping for long reading sessions
 * - Automatic smooth volume ducking whenever NeuralKid TTS (preview or system-wide service) speaks
 * - Sleep timer with gentle 4-second fade-out
 * - Optional foreground service (`AmbientAudioService`) so sound keeps playing when you switch
 *   to Kindle, Moon+ Reader, or another book app
 */
class AmbientAudioManager(
    private val context: Context,
    private val repository: AmbientRepository
) {
    companion object {
        private const val TAG = "AmbientAudioManager"
        private const val FADE_STEP_MS = 35L
        private const val SLEEP_FADE_OUT_MS = 4000L
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var player: MediaPlayer? = null
    private var activeTrackId: String? = null
    private var progressJob: Job? = null
    private var fadeJob: Job? = null
    private var sleepJob: Job? = null
    private var duckReleaseJob: Job? = null

    private val activeTtsCount = AtomicInteger(0)
    private var currentAppliedVolume: Float = 0.18f
    private var isDucked: Boolean = false
    private var sleepFadeMultiplier: Float = 1.0f

    @Volatile
    private var cachedSettings: AmbientSettings = AmbientSettings()

    private val _isPlaying = MutableStateFlow(false)
    val isPlaying: StateFlow<Boolean> = _isPlaying.asStateFlow()

    private val _isPrepared = MutableStateFlow(false)
    val isPrepared: StateFlow<Boolean> = _isPrepared.asStateFlow()

    private val _positionMs = MutableStateFlow(0L)
    val positionMs: StateFlow<Long> = _positionMs.asStateFlow()

    private val _durationMs = MutableStateFlow(0L)
    val durationMs: StateFlow<Long> = _durationMs.asStateFlow()

    private val _sleepRemainingSec = MutableStateFlow(0)
    val sleepRemainingSec: StateFlow<Int> = _sleepRemainingSec.asStateFlow()

    private val _sleepTotalMin = MutableStateFlow(0)
    val sleepTotalMin: StateFlow<Int> = _sleepTotalMin.asStateFlow()

    private val _lastError = MutableStateFlow<String?>(null)
    val lastError: StateFlow<String?> = _lastError.asStateFlow()

    private val _currentTrackName = MutableStateFlow<String?>(null)
    val currentTrackName: StateFlow<String?> = _currentTrackName.asStateFlow()

    init {
        scope.launch {
            repository.settingsFlow.collect { settings ->
                cachedSettings = settings
                applyLiveSettings(settings)
            }
        }
    }

    fun playTrack(track: AmbientTrack, onError: ((String) -> Unit)? = null) {
        val file = repository.resolveTrackFile(track)
        if (!file.exists() || !file.canRead()) {
            val msg = "Audio file missing from storage. Please re-upload '${track.displayName}'."
            _lastError.value = msg
            onError?.invoke(msg)
            return
        }

        _lastError.value = null
        sleepFadeMultiplier = 1.0f

        if (activeTrackId == track.id && player != null && _isPrepared.value) {
            try {
                player?.let { mp ->
                    applyPlaybackParams(mp, cachedSettings.speed, cachedSettings.pitch)
                    mp.isLooping = cachedSettings.loopEnabled
                    mp.start()
                    _isPlaying.value = true
                    startProgressPolling()
                    syncForegroundService(track.displayName, true)
                    rampVolumeToTarget(durationMs = 180L)
                }
            } catch (e: Exception) {
                val msg = e.message ?: "Could not resume background audio."
                _lastError.value = msg
                onError?.invoke(msg)
            }
            return
        }

        releasePlayer()
        activeTrackId = track.id
        _currentTrackName.value = track.displayName

        try {
            val mp = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                setDataSource(file.absolutePath)
                isLooping = cachedSettings.loopEnabled
                setOnPreparedListener { ready ->
                    _isPrepared.value = true
                    _durationMs.value = ready.duration.toLong().coerceAtLeast(track.durationMs)
                    val initialVol = targetVolume()
                    currentAppliedVolume = initialVol
                    ready.setVolume(initialVol, initialVol)
                    applyPlaybackParams(ready, cachedSettings.speed, cachedSettings.pitch)
                    ready.start()
                    _isPlaying.value = true
                    startProgressPolling()
                    syncForegroundService(track.displayName, true)
                }
                setOnCompletionListener {
                    if (!isLooping) {
                        _isPlaying.value = false
                        _positionMs.value = 0L
                        stopProgressPolling()
                        syncForegroundService(track.displayName, false)
                    }
                }
                setOnErrorListener { _, what, extra ->
                    Log.e(TAG, "MediaPlayer error what=$what extra=$extra")
                    val msg = "Playback error for '${track.displayName}' (codec $what/$extra)."
                    _lastError.value = msg
                    _isPlaying.value = false
                    stopProgressPolling()
                    AmbientAudioService.stop(context)
                    onError?.invoke(msg)
                    true
                }
                prepareAsync()
            }
            player = mp
        } catch (e: Exception) {
            Log.e(TAG, "Failed to start MediaPlayer", e)
            val msg = e.message ?: "Unable to play selected audio file."
            _lastError.value = msg
            releasePlayer()
            onError?.invoke(msg)
        }
    }

    fun pause() {
        try {
            player?.let { mp ->
                if (mp.isPlaying) mp.pause()
            }
        } catch (_: Exception) {
        }
        _isPlaying.value = false
        stopProgressPolling()
        _currentTrackName.value?.let { syncForegroundService(it, false) }
    }

    fun togglePlayPause(selectedTrack: AmbientTrack?, onError: ((String) -> Unit)? = null) {
        if (_isPlaying.value) {
            pause()
        } else if (selectedTrack != null) {
            playTrack(selectedTrack, onError)
        }
    }

    fun stop() {
        cancelSleepTimer()
        releasePlayer()
        activeTrackId = null
        _positionMs.value = 0L
        _durationMs.value = 0L
        _isPlaying.value = false
        _isPrepared.value = false
        AmbientAudioService.stop(context)
    }

    fun seekTo(positionMs: Long) {
        val mp = player ?: return
        if (!_isPrepared.value) return
        val clamped = positionMs.coerceIn(0L, _durationMs.value.coerceAtLeast(1L))
        runCatching {
            mp.seekTo(clamped.toInt())
            _positionMs.value = clamped
        }
    }

    fun startSleepTimer(minutes: Int) {
        cancelSleepTimer()
        val safeMin = minutes.coerceIn(AmbientParameterRanges.SLEEP_MIN_MINUTES, AmbientParameterRanges.SLEEP_MAX_MINUTES)
        _sleepTotalMin.value = safeMin
        val totalSec = safeMin * 60
        _sleepRemainingSec.value = totalSec
        sleepFadeMultiplier = 1.0f

        sleepJob = scope.launch {
            var remaining = totalSec
            while (remaining > 0 && isActive) {
                delay(1000L)
                remaining--
                _sleepRemainingSec.value = remaining
                if (remaining <= (SLEEP_FADE_OUT_MS / 1000L).toInt() && _isPlaying.value) {
                    sleepFadeMultiplier = (remaining.toFloat() / (SLEEP_FADE_OUT_MS / 1000f)).coerceIn(0f, 1f)
                    applyImmediateVolume()
                }
            }
            if (isActive && remaining == 0) {
                pause()
                sleepFadeMultiplier = 1.0f
                _sleepRemainingSec.value = 0
                _sleepTotalMin.value = 0
                applyImmediateVolume()
            }
        }
    }

    fun cancelSleepTimer() {
        sleepJob?.cancel()
        sleepJob = null
        _sleepRemainingSec.value = 0
        _sleepTotalMin.value = 0
        sleepFadeMultiplier = 1.0f
        applyImmediateVolume()
    }

    /**
     * Reference-counted ducking hook invoked by both `PcmPreviewPlayer` and system-wide
     * `NeuralTtsService` whenever TTS begins or stops speaking.
     */
    fun notifyTtsSpeakingStarted() {
        activeTtsCount.incrementAndGet()
        scope.launch {
            duckReleaseJob?.cancel()
            duckReleaseJob = null
            if (!isDucked) {
                isDucked = true
                rampVolumeToTarget(durationMs = 150L)
            }
        }
    }

    fun notifyTtsSpeakingStopped() {
        val count = activeTtsCount.updateAndGet { cur -> (cur - 1).coerceAtLeast(0) }
        if (count == 0) {
            scope.launch {
                duckReleaseJob?.cancel()
                duckReleaseJob = scope.launch {
                    // Brief hold so background volume stays calm between consecutive sentences
                    delay(220L)
                    if (activeTtsCount.get() == 0) {
                        isDucked = false
                        rampVolumeToTarget(durationMs = 420L)
                    }
                }
            }
        }
    }

    fun onTrackDeleted(trackId: String) {
        if (activeTrackId == trackId) {
            stop()
            _currentTrackName.value = null
        }
    }

    private fun applyLiveSettings(settings: AmbientSettings) {
        val mp = player ?: return
        if (!_isPrepared.value) return
        runCatching { mp.isLooping = settings.loopEnabled }
        if (_isPlaying.value) {
            applyPlaybackParams(mp, settings.speed, settings.pitch)
        }
        applyImmediateVolume()
        if (!settings.playInBackground) {
            AmbientAudioService.stop(context)
        } else if (_isPlaying.value) {
            _currentTrackName.value?.let { syncForegroundService(it, true) }
        }
    }

    private fun applyPlaybackParams(mp: MediaPlayer, speed: Float, pitch: Float) {
        val safeSpeed = speed.coerceIn(AmbientParameterRanges.SPEED_MIN, AmbientParameterRanges.SPEED_MAX)
        val safePitch = pitch.coerceIn(AmbientParameterRanges.PITCH_MIN, AmbientParameterRanges.PITCH_MAX)
        try {
            val params = PlaybackParams()
                .setSpeed(safeSpeed)
                .setPitch(safePitch)
            mp.playbackParams = params
        } catch (e: Exception) {
            Log.w(TAG, "PlaybackParams speed=$safeSpeed pitch=$safePitch rejected by codec", e)
            _lastError.value = "Device audio codec limited speed/pitch (${safeSpeed}x / ${safePitch}x)."
        }
    }

    private fun targetVolume(): Float {
        val base = (cachedSettings.volumePct / 100.0f).coerceIn(0.0f, 1.0f)
        val duckMult = if (isDucked && cachedSettings.autoDuckEnabled) {
            (cachedSettings.duckLevelPct / 100.0f).coerceIn(0.0f, 1.0f)
        } else {
            1.0f
        }
        return (base * duckMult * sleepFadeMultiplier).coerceIn(0.0f, 1.0f)
    }

    private fun applyImmediateVolume() {
        val vol = targetVolume()
        currentAppliedVolume = vol
        runCatching { player?.setVolume(vol, vol) }
    }

    private fun rampVolumeToTarget(durationMs: Long) {
        fadeJob?.cancel()
        val mp = player ?: return
        if (!_isPrepared.value) return
        val start = currentAppliedVolume
        val end = targetVolume()
        if (kotlin.math.abs(end - start) < 0.005f) {
            currentAppliedVolume = end
            runCatching { mp.setVolume(end, end) }
            return
        }

        fadeJob = scope.launch {
            val steps = (durationMs / FADE_STEP_MS).toInt().coerceAtLeast(1)
            for (i in 1..steps) {
                if (!isActive) break
                val t = i.toFloat() / steps.toFloat()
                val v = start + (end - start) * t
                currentAppliedVolume = v
                runCatching { player?.setVolume(v, v) }
                delay(FADE_STEP_MS)
            }
            currentAppliedVolume = end
            runCatching { player?.setVolume(end, end) }
        }
    }

    private fun startProgressPolling() {
        progressJob?.cancel()
        progressJob = scope.launch {
            while (isActive && _isPlaying.value) {
                val mp = player
                if (mp != null && _isPrepared.value) {
                    runCatching {
                        _positionMs.value = mp.currentPosition.toLong().coerceAtLeast(0L)
                        val dur = mp.duration.toLong()
                        if (dur > 0L) _durationMs.value = dur
                    }
                }
                delay(350L)
            }
        }
    }

    private fun stopProgressPolling() {
        progressJob?.cancel()
        progressJob = null
    }

    private fun syncForegroundService(trackName: String, playing: Boolean) {
        if (!cachedSettings.playInBackground) {
            AmbientAudioService.stop(context)
            return
        }
        AmbientAudioService.startOrUpdate(context, trackName, playing)
    }

    private fun releasePlayer() {
        stopProgressPolling()
        fadeJob?.cancel()
        fadeJob = null
        player?.let { mp ->
            runCatching { mp.stop() }
            runCatching { mp.reset() }
            runCatching { mp.release() }
        }
        player = null
        _isPrepared.value = false
    }
}
