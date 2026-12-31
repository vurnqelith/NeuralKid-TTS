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
    float clarity = 0.0f;          // [0.0, 1.0] Presence peak (2.8 kHz) + gentle air shelf (5.0 kHz)
    float warmth = 0.0f;           // [0.0, 1.0] Gentle body (220 Hz) + anti-boxy dip (400 Hz)
    bool normalize = true;         // Conservative RMS leveling before transparent soft limiter
};

/**
 * Self-contained, thread-safe (stateless per call) C++17 speech DSP processor.
 *
 * Engineered for crystal-clear, echo-free, hiss-free speech intelligibility:
 *   1. 85 Hz Butterworth high-pass DC & sub-sonic rumble remover
 *   2. Phase-coherent time-domain pitch shifting via anti-aliased Catmull-Rom cubic
 *      resampling + SoundTouch-style short-overlap (8 ms) WSOLA time-stretching
 *   3. Minimum-phase spectral-tilt formant shaping when formant differs from pitch
 *   4. Speech-intelligibility Biquad EQ (presence articulation at 2.8 kHz, gentle air
 *      shelf at 5.0 kHz capped to avoid amplifying vocoder hiss, de-mud cut at 400 Hz)
 *   5. 8.2 kHz Butterworth low-pass hiss roll-off (removes upper-band VITS/quantization white noise)
 *   6. Smooth downward expander (attenuates quiet inter-syllable noise floor without chopping speech)
 *   7. Conservative normalizer + transparent soft-knee limiter (zero clipping)
 */
class NeuralDspEngine {
public:
    NeuralDspEngine() = default;

    std::vector<float> processFloat(
        const float* input,
        int numSamples,
        int sampleRate,
        const DspParams& params
    ) const;

    std::vector<int16_t> processToInt16(
        const float* input,
        int numSamples,
        int sampleRate,
        const DspParams& params
    ) const;

    std::vector<uint8_t> processToPcm16Bytes(
        const float* input,
        int numSamples,
        int sampleRate,
        const DspParams& params
    ) const;

    static int16_t floatToInt16(float sample);
};

} // namespace neuralkid

#endif // NEURALKID_NEURAL_DSP_H
