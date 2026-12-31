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
    float pitchSemitones = 0.0f;   // [-12.0, +12.0] semitones
    float formantShiftPct = 0.0f;  // [-50.0, +50.0] % vocal-tract tilt / timbre shift
    float speechRate = 1.0f;       // [0.50, 2.00] tempo multiplier (pitch-preserving)
    float clarity = 0.0f;          // [0.0, 1.0] Presence peak (2.9 kHz) + high-shelf air (5.2 kHz)
    float warmth = 0.0f;           // [0.0, 1.0] Gentle body (220 Hz) + anti-boxy dip (380 Hz) + soft air (7.5 kHz)
    bool normalize = true;         // Adaptive RMS/peak leveling before transparent soft limiter
};

/**
 * Self-contained, thread-safe (stateless per call) C++17 speech DSP processor.
 *
 * Engineered for crystal-clear, echo-free, open-mouth speech intelligibility:
 *   1. 80 Hz Butterworth high-pass DC & sub-sonic rumble remover
 *   2. Phase-coherent time-domain pitch shifting via anti-aliased Catmull-Rom cubic
 *      resampling + SoundTouch-style short-overlap (8 ms) WSOLA time-stretching.
 *      (Replaces the legacy unlocked STFT phase vocoder which caused hollow echo/reverb.)
 *   3. Minimum-phase spectral-tilt formant shaping when formant differs from pitch
 *      (zero phase smearing, zero ringing, zero echoing)
 *   4. Speech-intelligibility Biquad EQ (presence articulation at 2.9 kHz, air shelf at
 *      5.2 kHz, de-boxy cut at 380 Hz, gentle warm body at 220 Hz)
 *   5. Adaptive normalizer + transparent soft-knee limiter (zero clipping)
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
