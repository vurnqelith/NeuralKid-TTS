package com.neuralkid.tts.audio

import com.neuralkid.tts.data.VoiceProfile

/**
 * JNI bridge to the self-contained C++17 real-time DSP engine (`libneuraldsp.so`).
 *
 * All processing runs locally with zero external audio SDK dependencies:
 * - Formant / vocal-tract shifting via anti-aliased resampling + Hanning WSOLA
 * - Independent pitch shifting via cepstral-envelope-locked STFT phase vocoder
 * - Pitch-preserving tempo scaling via WSOLA
 * - Crystal Clarity high-shelf EQ (4800 Hz, +0..+9 dB, Q=0.707)
 * - Breathiness / Warmth low-mid peak EQ (240 Hz, +0..+6 dB) + air sheen (7500 Hz)
 * - Adaptive loudness leveling + smooth tanh soft-knee limiter
 */
object DspProcessor {

    init {
        System.loadLibrary("neuraldsp")
    }

    /**
     * Process raw mono float PCM into normalized mono float PCM in [-1.0, 1.0].
     */
    fun processFloat(
        samples: FloatArray,
        sampleRate: Int,
        pitchSemitones: Float = 0.0f,
        formantShiftPct: Float = 0.0f,
        speechRate: Float = 1.0f,
        clarityPct: Float = 0.0f,
        warmthPct: Float = 0.0f,
        normalize: Boolean = true
    ): FloatArray {
        if (samples.isEmpty() || sampleRate <= 0) return FloatArray(0)
        return nativeProcessFloat(
            input = samples,
            sampleRate = sampleRate,
            pitchSemitones = pitchSemitones.coerceIn(-12.0f, 12.0f),
            formantShiftPct = formantShiftPct.coerceIn(-50.0f, 50.0f),
            speechRate = speechRate.coerceIn(0.50f, 2.00f),
            clarity = (clarityPct / 100.0f).coerceIn(0.0f, 1.0f),
            warmth = (warmthPct / 100.0f).coerceIn(0.0f, 1.0f),
            normalize = normalize
        )
    }

    /**
     * Process raw mono float PCM into clamped 16-bit signed ShortArray PCM.
     */
    fun processToShortArray(
        samples: FloatArray,
        sampleRate: Int,
        profile: VoiceProfile,
        externalRateMultiplier: Float = 1.0f,
        externalPitchOffsetSemitones: Float = 0.0f
    ): ShortArray {
        if (samples.isEmpty() || sampleRate <= 0) return ShortArray(0)
        val combinedPitch = (profile.pitchSemitones + externalPitchOffsetSemitones).coerceIn(-12.0f, 12.0f)
        val combinedRate = (profile.speechRate * externalRateMultiplier).coerceIn(0.50f, 2.00f)
        return nativeProcessToShortArray(
            input = samples,
            sampleRate = sampleRate,
            pitchSemitones = combinedPitch,
            formantShiftPct = profile.formantShiftPct.coerceIn(-50.0f, 50.0f),
            speechRate = combinedRate,
            clarity = (profile.clarityPct / 100.0f).coerceIn(0.0f, 1.0f),
            warmth = (profile.warmthPct / 100.0f).coerceIn(0.0f, 1.0f),
            normalize = true
        )
    }

    /**
     * Process raw mono float PCM into little-endian 16-bit PCM ByteArray
     * suitable for direct streaming to Android's `SynthesisCallback.audioAvailable(...)`.
     */
    fun processToPcm16Bytes(
        samples: FloatArray,
        sampleRate: Int,
        profile: VoiceProfile,
        externalRateMultiplier: Float = 1.0f,
        externalPitchOffsetSemitones: Float = 0.0f
    ): ByteArray {
        if (samples.isEmpty() || sampleRate <= 0) return ByteArray(0)
        val combinedPitch = (profile.pitchSemitones + externalPitchOffsetSemitones).coerceIn(-12.0f, 12.0f)
        val combinedRate = (profile.speechRate * externalRateMultiplier).coerceIn(0.50f, 2.00f)
        return nativeProcessToPcm16Bytes(
            input = samples,
            sampleRate = sampleRate,
            pitchSemitones = combinedPitch,
            formantShiftPct = profile.formantShiftPct.coerceIn(-50.0f, 50.0f),
            speechRate = combinedRate,
            clarity = (profile.clarityPct / 100.0f).coerceIn(0.0f, 1.0f),
            warmth = (profile.warmthPct / 100.0f).coerceIn(0.0f, 1.0f),
            normalize = true
        )
    }

    private external fun nativeProcessFloat(
        input: FloatArray,
        sampleRate: Int,
        pitchSemitones: Float,
        formantShiftPct: Float,
        speechRate: Float,
        clarity: Float,
        warmth: Float,
        normalize: Boolean
    ): FloatArray

    private external fun nativeProcessToShortArray(
        input: FloatArray,
        sampleRate: Int,
        pitchSemitones: Float,
        formantShiftPct: Float,
        speechRate: Float,
        clarity: Float,
        warmth: Float,
        normalize: Boolean
    ): ShortArray

    private external fun nativeProcessToPcm16Bytes(
        input: FloatArray,
        sampleRate: Int,
        pitchSemitones: Float,
        formantShiftPct: Float,
        speechRate: Float,
        clarity: Float,
        warmth: Float,
        normalize: Boolean
    ): ByteArray
}
