#ifndef NEURALKID_NEURAL_DSP_H
#define NEURALKID_NEURAL_DSP_H

#include <cstdint>
#include <vector>

namespace neuralkid {

/**
 * Acoustic parameters consumed by the NeuralKid C++17 real-time DSP pipeline.
 * All fields are clamped internally to safe bounds before processing.
 */
struct DspParams {
    float pitchSemitones = 0.0f;   // [-12.0, +12.0] semitones (independent of formants)
    float formantShiftPct = 0.0f;  // [-50.0, +50.0] % vocal-tract shift (+ = younger/smaller)
    float speechRate = 1.0f;       // [0.50, 2.00] tempo multiplier (pitch-preserving)
    float clarity = 0.0f;          // [0.0, 1.0] High-shelf at 4800 Hz (+0..+9 dB, Q=0.707)
    float warmth = 0.0f;           // [0.0, 1.0] Low-mid peak at 240 Hz (+0..+6 dB) + air sheen at 7500 Hz
    bool normalize = true;         // Soft RMS/peak leveling before soft limiter
};

/**
 * Self-contained, thread-safe (stateless per call) C++17 audio processor.
 *
 * Pipeline:
 *   1. Sub-sonic DC block (70 Hz Butterworth high-pass)
 *   2. Vocal tract / formant shift (alpha) via anti-aliased cubic resampling
 *      + Hanning-windowed WSOLA time-stretch by (alpha / speechRate) to preserve
 *        natural duration and apply pitch-preserving tempo scaling
 *   3. Independent residual pitch shift (beta = pitchRatio / alpha) using a
 *      radix-2 STFT phase vocoder with cepstral spectral-envelope locking
 *      (eliminates "chipmunk" artifacts when pitch and formant move independently)
 *   4. Parametric Biquad EQ (Crystal Clarity 4800 Hz high-shelf, Warmth 240 Hz peak
 *      + 7500 Hz soft-air sheen)
 *   5. Adaptive normalizer + tanh soft-knee limiter (no clipping)
 */
class NeuralDspEngine {
public:
    NeuralDspEngine() = default;

    /**
     * Processes mono float PCM samples and returns processed mono float PCM in [-1.0, 1.0].
     */
    std::vector<float> processFloat(
        const float* input,
        int numSamples,
        int sampleRate,
        const DspParams& params
    ) const;

    /**
     * Processes mono float PCM and encodes clamped 16-bit signed PCM samples.
     */
    std::vector<int16_t> processToInt16(
        const float* input,
        int numSamples,
        int sampleRate,
        const DspParams& params
    ) const;

    /**
     * Processes mono float PCM and encodes little-endian 16-bit PCM bytes (for SynthesisCallback).
     */
    std::vector<uint8_t> processToPcm16Bytes(
        const float* input,
        int numSamples,
        int sampleRate,
        const DspParams& params
    ) const;

    /**
     * Utility: clamps and sanitizes float samples to signed 16-bit PCM.
     */
    static int16_t floatToInt16(float sample);
};

} // namespace neuralkid

#endif // NEURALKID_NEURAL_DSP_H
