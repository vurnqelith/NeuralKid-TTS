#include "neural_dsp.h"

#include <algorithm>
#include <cmath>
#include <cstdint>
#include <vector>

namespace neuralkid {

namespace {

constexpr double kPi = 3.14159265358979323846;
constexpr double kTwoPi = 2.0 * kPi;

inline float sanitizeSample(float x) {
    if (!std::isfinite(x)) return 0.0f;
    return x;
}

inline float clampFloat(float v, float lo, float hi) {
    return std::max(lo, std::min(hi, v));
}

// ============================================================================
// Biquad Filter (Direct Form II Transposed, RBJ Audio EQ Cookbook)
// Minimum-phase IIR filtering: zero pre-ringing, zero echo, crisp transients.
// ============================================================================
struct Biquad {
    double b0 = 1.0, b1 = 0.0, b2 = 0.0;
    double a1 = 0.0, a2 = 0.0;
    double z1 = 0.0, z2 = 0.0;

    void reset() {
        z1 = 0.0;
        z2 = 0.0;
    }

    void setLowPass(double sampleRate, double freqHz, double q) {
        freqHz = std::clamp(freqHz, 20.0, sampleRate * 0.48);
        const double w0 = kTwoPi * freqHz / sampleRate;
        const double cosW0 = std::cos(w0);
        const double alpha = std::sin(w0) / (2.0 * q);
        const double a0 = 1.0 + alpha;

        b0 = ((1.0 - cosW0) * 0.5) / a0;
        b1 = (1.0 - cosW0) / a0;
        b2 = b0;
        a1 = (-2.0 * cosW0) / a0;
        a2 = (1.0 - alpha) / a0;
    }

    void setHighPass(double sampleRate, double freqHz, double q) {
        freqHz = std::clamp(freqHz, 10.0, sampleRate * 0.48);
        const double w0 = kTwoPi * freqHz / sampleRate;
        const double cosW0 = std::cos(w0);
        const double alpha = std::sin(w0) / (2.0 * q);
        const double a0 = 1.0 + alpha;

        b0 = ((1.0 + cosW0) * 0.5) / a0;
        b1 = -(1.0 + cosW0) / a0;
        b2 = b0;
        a1 = (-2.0 * cosW0) / a0;
        a2 = (1.0 - alpha) / a0;
    }

    void setPeakingEQ(double sampleRate, double freqHz, double gainDb, double q) {
        freqHz = std::clamp(freqHz, 20.0, sampleRate * 0.48);
        const double A = std::pow(10.0, gainDb / 40.0);
        const double w0 = kTwoPi * freqHz / sampleRate;
        const double cosW0 = std::cos(w0);
        const double alpha = std::sin(w0) / (2.0 * q);
        const double a0 = 1.0 + alpha / A;

        b0 = (1.0 + alpha * A) / a0;
        b1 = (-2.0 * cosW0) / a0;
        b2 = (1.0 - alpha * A) / a0;
        a1 = (-2.0 * cosW0) / a0;
        a2 = (1.0 - alpha / A) / a0;
    }

    void setLowShelf(double sampleRate, double freqHz, double gainDb, double q) {
        freqHz = std::clamp(freqHz, 20.0, sampleRate * 0.48);
        const double A = std::pow(10.0, gainDb / 40.0);
        const double w0 = kTwoPi * freqHz / sampleRate;
        const double cosW0 = std::cos(w0);
        const double sinW0 = std::sin(w0);
        const double alpha = sinW0 / (2.0 * q);
        const double twoSqrtAAlpha = 2.0 * std::sqrt(A) * alpha;

        const double a0 = (A + 1.0) + (A - 1.0) * cosW0 + twoSqrtAAlpha;
        b0 = (A * ((A + 1.0) - (A - 1.0) * cosW0 + twoSqrtAAlpha)) / a0;
        b1 = (2.0 * A * ((A - 1.0) - (A + 1.0) * cosW0)) / a0;
        b2 = (A * ((A + 1.0) - (A - 1.0) * cosW0 - twoSqrtAAlpha)) / a0;
        a1 = (-2.0 * ((A - 1.0) + (A + 1.0) * cosW0)) / a0;
        a2 = ((A + 1.0) + (A - 1.0) * cosW0 - twoSqrtAAlpha) / a0;
    }

    void setHighShelf(double sampleRate, double freqHz, double gainDb, double q) {
        freqHz = std::clamp(freqHz, 20.0, sampleRate * 0.48);
        const double A = std::pow(10.0, gainDb / 40.0);
        const double w0 = kTwoPi * freqHz / sampleRate;
        const double cosW0 = std::cos(w0);
        const double sinW0 = std::sin(w0);
        const double alpha = sinW0 / (2.0 * q);
        const double twoSqrtAAlpha = 2.0 * std::sqrt(A) * alpha;

        const double a0 = (A + 1.0) - (A - 1.0) * cosW0 + twoSqrtAAlpha;
        b0 = (A * ((A + 1.0) + (A - 1.0) * cosW0 + twoSqrtAAlpha)) / a0;
        b1 = (-2.0 * A * ((A - 1.0) + (A + 1.0) * cosW0)) / a0;
        b2 = (A * ((A + 1.0) + (A - 1.0) * cosW0 - twoSqrtAAlpha)) / a0;
        a1 = (2.0 * ((A - 1.0) - (A + 1.0) * cosW0)) / a0;
        a2 = ((A + 1.0) - (A - 1.0) * cosW0 - twoSqrtAAlpha) / a0;
    }

    inline float processSample(float x) {
        const double in = static_cast<double>(x);
        const double out = b0 * in + z1;
        z1 = b1 * in - a1 * out + z2;
        z2 = b2 * in - a2 * out;
        return static_cast<float>(out);
    }

    void processInPlace(std::vector<float>& buf) {
        reset();
        for (float& s : buf) {
            s = processSample(s);
        }
    }
};

// ============================================================================
// Anti-Aliased Catmull-Rom Cubic Resampler
// speedRatio > 1.0 reads faster (shorter output, raises pitch).
// Single 2nd-order Butterworth anti-alias only when speedRatio > 1.04 so
// consonant crispness is never rolled off unnecessarily.
// ============================================================================
std::vector<float> resampleCubic(
    const std::vector<float>& input,
    double speedRatio,
    int sampleRate
) {
    const int inLen = static_cast<int>(input.size());
    if (inLen < 4 || std::abs(speedRatio - 1.0) < 1e-3) {
        return input;
    }

    const std::vector<float>* src = &input;
    std::vector<float> filtered;
    if (speedRatio > 1.04) {
        filtered = input;
        const double cutoffHz = (0.46 * static_cast<double>(sampleRate)) / speedRatio;
        Biquad aa;
        aa.setLowPass(sampleRate, cutoffHz, 0.70710678);
        aa.processInPlace(filtered);
        src = &filtered;
    }

    const int outLen = std::max(1, static_cast<int>(std::llround(static_cast<double>(inLen) / speedRatio)));
    std::vector<float> output(outLen, 0.0f);

    for (int i = 0; i < outLen; ++i) {
        const double pos = static_cast<double>(i) * speedRatio;
        const int idx = static_cast<int>(std::floor(pos));
        const float t = static_cast<float>(pos - static_cast<double>(idx));

        auto sampleAt = [&](int k) -> float {
            k = std::clamp(k, 0, inLen - 1);
            return (*src)[k];
        };

        const float y0 = sampleAt(idx - 1);
        const float y1 = sampleAt(idx);
        const float y2 = sampleAt(idx + 1);
        const float y3 = sampleAt(idx + 2);

        const float a0 = -0.5f * y0 + 1.5f * y1 - 1.5f * y2 + 0.5f * y3;
        const float a1 = y0 - 2.5f * y1 + 2.0f * y2 - 0.5f * y3;
        const float a2 = -0.5f * y0 + 0.5f * y2;
        const float a3 = y1;

        output[i] = ((a0 * t + a1) * t + a2) * t + a3;
    }

    return output;
}

// ============================================================================
// SoundTouch-Style Short-Overlap WSOLA Time-Stretcher
//
// Key difference from the old 50%-overlapped 40 ms Hanning OLA:
//   - Only a crisp 8 ms splice region is crossfaded against the ACTUAL written
//     output tail (eliminates comb filtering, flanging, and double-voice echo).
//   - The ~16 ms body of every frame is copied at exact unity gain (1.0),
//     preserving razor-sharp consonants, plosives, and vocal presence.
//   - Completely bypassed when |durationScale - 1.0| < 0.015.
// ============================================================================
std::vector<float> wsolaTimeStretch(
    const std::vector<float>& input,
    double durationScale,
    int sampleRate
) {
    const int inLen = static_cast<int>(input.size());
    if (inLen == 0 || std::abs(durationScale - 1.0) < 0.015) {
        return input;
    }

    const int overlapLen = std::clamp(static_cast<int>(std::llround(sampleRate * 0.008)), 64, 256);   // 8 ms crossfade
    const int seqLen = std::clamp(static_cast<int>(std::llround(sampleRate * 0.024)), 256, 768);      // 24 ms advance
    const int seekWindow = std::clamp(static_cast<int>(std::llround(sampleRate * 0.012)), 96, 384);   // 12 ms pitch search
    const int stepOut = seqLen - overlapLen;                                                          // ~16 ms untouched body

    if (inLen <= seqLen + seekWindow + overlapLen) {
        return input;
    }

    const int targetOutLen = std::max(seqLen, static_cast<int>(std::llround(static_cast<double>(inLen) * durationScale)));
    std::vector<float> output;
    output.reserve(static_cast<size_t>(targetOutLen + seqLen));

    // Precompute smooth raised-cosine crossfade curve for ONLY the 8 ms splice
    std::vector<float> fadeIn(overlapLen);
    std::vector<float> fadeOut(overlapLen);
    for (int i = 0; i < overlapLen; ++i) {
        const double t = static_cast<double>(i) / static_cast<double>(overlapLen);
        fadeIn[i] = static_cast<float>(0.5 * (1.0 - std::cos(kPi * t)));
        fadeOut[i] = 1.0f - fadeIn[i];
    }

    // Seed with the first frame verbatim (100% untouched)
    const int seedLen = std::min(seqLen, inLen);
    output.insert(output.end(), input.begin(), input.begin() + seedLen);

    const double hopIn = static_cast<double>(stepOut) / durationScale;
    double nominalInPos = hopIn;
    int lastReadPos = 0;

    // Maintain a tail reference of the exact continuation immediately after last frame
    while (static_cast<int>(output.size()) < targetOutLen) {
        const int tailStart = static_cast<int>(output.size()) - overlapLen;
        if (tailStart < 0) break;

        // Expected nominal read position to hit target duration cleanly
        const int expectedPos = std::clamp(
            static_cast<int>(std::llround(nominalInPos)),
            0,
            inLen - seqLen
        );

        const int searchStart = std::max(0, expectedPos - seekWindow);
        const int searchEnd = std::min(inLen - seqLen, expectedPos + seekWindow);

        // Compute energy of the actual written output tail (for normalized correlation)
        double refEnergy = 0.0;
        for (int j = 0; j < overlapLen; ++j) {
            const double r = static_cast<double>(output[tailStart + j]);
            refEnergy += r * r;
        }

        int bestPos = expectedPos;
        if (refEnergy > 1e-7 && searchEnd > searchStart) {
            // Coarse step of 2 samples then fine +/-1 refinement
            double bestCorr = -2.0;
            int coarseBest = expectedPos;

            for (int cand = searchStart; cand <= searchEnd; cand += 2) {
                double dot = 0.0;
                double candEnergy = 0.0;
                for (int j = 0; j < overlapLen; ++j) {
                    const double a = static_cast<double>(output[tailStart + j]);
                    const double b = static_cast<double>(input[cand + j]);
                    dot += a * b;
                    candEnergy += b * b;
                }
                const double corr = dot / (std::sqrt(refEnergy * candEnergy) + 1e-12);
                if (corr > bestCorr) {
                    bestCorr = corr;
                    coarseBest = cand;
                }
            }

            bestPos = coarseBest;
            const int fineStart = std::max(searchStart, coarseBest - 1);
            const int fineEnd = std::min(searchEnd, coarseBest + 1);
            for (int cand = fineStart; cand <= fineEnd; ++cand) {
                double dot = 0.0;
                double candEnergy = 0.0;
                for (int j = 0; j < overlapLen; ++j) {
                    const double a = static_cast<double>(output[tailStart + j]);
                    const double b = static_cast<double>(input[cand + j]);
                    dot += a * b;
                    candEnergy += b * b;
                }
                const double corr = dot / (std::sqrt(refEnergy * candEnergy) + 1e-12);
                if (corr > bestCorr) {
                    bestCorr = corr;
                    bestPos = cand;
                }
            }

            // If a quiet/unvoiced consonant frame has weak correlation, stay close to natural
            // progression to avoid re-triggering transient clicks/echoes.
            if (bestCorr < 0.20) {
                bestPos = std::clamp(expectedPos, 0, inLen - seqLen);
            }
        }

        // Crossfade ONLY the 8 ms overlap region against the actual output tail
        for (int j = 0; j < overlapLen; ++j) {
            output[tailStart + j] =
                output[tailStart + j] * fadeOut[j] +
                input[bestPos + j] * fadeIn[j];
        }

        // Copy the remaining ~16 ms body completely untouched at exact 1.0 gain!
        const int copyStart = bestPos + overlapLen;
        const int copyEnd = std::min(inLen, bestPos + seqLen);
        if (copyEnd > copyStart) {
            output.insert(output.end(), input.begin() + copyStart, input.begin() + copyEnd);
        }

        lastReadPos = bestPos;
        nominalInPos += hopIn;
        if (nominalInPos >= inLen - seqLen && lastReadPos >= inLen - seqLen) {
            break;
        }
    }

    if (static_cast<int>(output.size()) > targetOutLen) {
        output.resize(targetOutLen);
    }

    return output;
}

// ============================================================================
// Minimum-Phase Vocal-Tract Tilt Shaping (Zero Echo / Zero Phase Smearing)
// Applied only when formant shift diverges noticeably from pitch shift.
// Shifts perceived brightness/vocal-tract size smoothly without STFT artifacts.
// ============================================================================
void applyFormantTilt(std::vector<float>& buf, double residualRatio, int sampleRate) {
    const double delta = residualRatio - 1.0;
    if (std::abs(delta) < 0.03) return;

    // Positive delta (smaller vocal tract) tilts energy upward cleanly;
    // negative delta (larger/deeper vocal tract) gently lowers brightness without muffling.
    const double tiltDb = std::clamp(delta * 10.0, -3.5, 4.5);

    Biquad lowTilt;
    lowTilt.setLowShelf(sampleRate, 600.0, -tiltDb * 0.45, 0.70710678);
    lowTilt.processInPlace(buf);

    Biquad highTilt;
    highTilt.setHighShelf(sampleRate, 2400.0, tiltDb * 0.65, 0.70710678);
    highTilt.processInPlace(buf);
}

// ============================================================================
// Smooth Downward Expander (Hiss Floor Reducer)
// Gently attenuates low-level VITS/quantization static between syllables and
// words while opening instantaneously (4 ms) on speech so zero consonants clip.
// ============================================================================
void applySoftNoiseExpander(std::vector<float>& buf, int sampleRate) {
    if (buf.empty()) return;

    const float envAttack = std::exp(-1.0f / (static_cast<float>(sampleRate) * 0.002f));   // 2 ms onset
    const float envRelease = std::exp(-1.0f / (static_cast<float>(sampleRate) * 0.012f));  // 12 ms RMS fall
    const float gainAttack = std::exp(-1.0f / (static_cast<float>(sampleRate) * 0.002f));  // 2 ms open
    const float gainRelease = std::exp(-1.0f / (static_cast<float>(sampleRate) * 0.025f)); // 25 ms close

    constexpr float kThreshold = 0.024f;   // ~ -32 dBFS RMS (below syllables, above hiss floor)
    constexpr float kMinGain = 0.14f;      // max ~ -17 dB attenuation (quiet gaps, natural tails)

    float envSq = 0.0f;
    float gain = kMinGain;

    for (float& s : buf) {
        const float x = sanitizeSample(s);
        const float xSq = x * x;
        const float eCoeff = (xSq > envSq) ? envAttack : envRelease;
        envSq = eCoeff * envSq + (1.0f - eCoeff) * xSq;
        const float envRms = std::sqrt(std::max(0.0f, envSq));

        float targetGain = 1.0f;
        if (envRms < kThreshold) {
            const float ratio = envRms / kThreshold;
            targetGain = std::max(kMinGain, ratio * ratio);
        }

        const float gCoeff = (targetGain > gain) ? gainAttack : gainRelease;
        gain = gCoeff * gain + (1.0f - gCoeff) * targetGain;
        s = x * gain;
    }
}

// ============================================================================
// Transparent Soft Normalizer + Smooth Tanh Knee Limiter
// ============================================================================
void normalizeAndLimit(std::vector<float>& buf, bool normalize) {
    if (buf.empty()) return;

    float peak = 0.0f;
    double sumSq = 0.0;
    for (float& s : buf) {
        s = sanitizeSample(s);
        const float a = std::fabs(s);
        if (a > peak) peak = a;
        sumSq += static_cast<double>(s) * static_cast<double>(s);
    }

    if (peak < 1e-5f) return;

    if (normalize) {
        const float rms = static_cast<float>(std::sqrt(sumSq / static_cast<double>(buf.size())));
        if (rms > 0.015f) {
            // Conservative speech loudness target so background hiss is never pumped up
            const float targetRms = 0.15f;
            float gain = clampFloat(targetRms / rms, 0.70f, 1.45f);
            const float maxGainForHeadroom = 1.08f / peak;
            gain = std::min(gain, std::max(0.70f, maxGainForHeadroom));
            for (float& s : buf) {
                s *= gain;
            }
        }
    }

    // Soft-knee limiter above threshold 0.80 -> asymptotic ceiling 0.96
    constexpr float kThreshold = 0.80f;
    constexpr float kCeiling = 0.96f;
    constexpr float kHeadroom = kCeiling - kThreshold;

    for (float& s : buf) {
        const float sign = (s < 0.0f) ? -1.0f : 1.0f;
        const float a = std::fabs(s);
        if (a > kThreshold) {
            const float over = (a - kThreshold) / kHeadroom;
            s = sign * (kThreshold + kHeadroom * std::tanh(over));
        }
        s = clampFloat(sanitizeSample(s), -0.99f, 0.99f);
    }
}

} // namespace

// ============================================================================
// Public NeuralDspEngine Implementation
// ============================================================================
std::vector<float> NeuralDspEngine::processFloat(
    const float* input,
    int numSamples,
    int sampleRate,
    const DspParams& rawParams
) const {
    if (input == nullptr || numSamples <= 0 || sampleRate <= 0) {
        return {};
    }

    const float pitchSt = clampFloat(rawParams.pitchSemitones, -12.0f, 12.0f);
    const float formantPct = clampFloat(rawParams.formantShiftPct, -50.0f, 50.0f);
    const float rate = clampFloat(rawParams.speechRate, 0.50f, 2.00f);
    const float clarity = clampFloat(rawParams.clarity, 0.0f, 1.0f);
    const float warmth = clampFloat(rawParams.warmth, 0.0f, 1.0f);

    const double pitchRatio = std::pow(2.0, static_cast<double>(pitchSt) / 12.0);
    const double formantAlpha = std::clamp(1.0 + static_cast<double>(formantPct) / 100.0, 0.50, 1.50);

    std::vector<float> buf(numSamples);
    for (int i = 0; i < numSamples; ++i) {
        buf[i] = sanitizeSample(input[i]);
    }

    // 1. Sub-sonic DC & rumble blocker (85 Hz Butterworth high-pass)
    {
        Biquad dcBlock;
        dcBlock.setHighPass(sampleRate, 85.0, 0.70710678);
        dcBlock.processInPlace(buf);
    }

    // 2. Clean, echo-free pitch shifting & tempo scaling:
    //    - Anti-aliased cubic resample by pitchRatio (preserves full vertical phase coherence — ZERO echo!)
    //    - SoundTouch-style short-overlap (8 ms) WSOLA stretch by (pitchRatio / rate)
    //    - Completely bypassed when pitchRatio ~= 1.0 and rate ~= 1.0 for pure native neural clarity!
    const bool needsPitchResample = std::abs(pitchRatio - 1.0) > 0.008;
    const double wsolaDurationFactor = (needsPitchResample ? pitchRatio : 1.0) / static_cast<double>(rate);
    const bool needsWsola = std::abs(wsolaDurationFactor - 1.0) > 0.015;

    if (needsPitchResample) {
        buf = resampleCubic(buf, pitchRatio, sampleRate);
    }
    if (needsWsola) {
        buf = wsolaTimeStretch(buf, wsolaDurationFactor, sampleRate);
    }

    // 3. Minimum-phase formant tilt when formant diverges from pitch (zero STFT echo/muffling)
    applyFormantTilt(buf, formantAlpha / pitchRatio, sampleRate);

    // 4. Anti-Hiss Speech-Intelligibility Parametric Biquad EQ
    //    - Warmth / Breathiness: gentle warm body at 220 Hz (+0..+2.4 dB) + anti-boxy dip
    //      at 400 Hz (-0..-2.2 dB). Upper 7.5 kHz boost removed so vocoder hiss is never lifted.
    //    - Crystal Clarity: focused presence articulation peak at 2800 Hz (+0..+2.8 dB, Q=1.0)
    //      + gentle air high-shelf at 5000 Hz capped to +1.8 dB max (crisp without white noise).
    if (warmth > 0.005f) {
        Biquad bodyPeak;
        bodyPeak.setPeakingEQ(sampleRate, 220.0, static_cast<double>(warmth) * 2.4, 0.9);
        bodyPeak.processInPlace(buf);

        Biquad deMud;
        deMud.setPeakingEQ(sampleRate, 400.0, static_cast<double>(warmth) * -2.2, 1.3);
        deMud.processInPlace(buf);
    }

    if (clarity > 0.005f) {
        Biquad presencePeak;
        presencePeak.setPeakingEQ(sampleRate, 2800.0, static_cast<double>(clarity) * 2.8, 1.0);
        presencePeak.processInPlace(buf);

        Biquad clarityShelf;
        clarityShelf.setHighShelf(sampleRate, 5000.0, static_cast<double>(clarity) * 1.8, 0.70710678);
        clarityShelf.processInPlace(buf);
    }

    // 5. Gentle 7.6 kHz Butterworth low-pass hiss roll-off
    //    Cuts upper-band (8–11 kHz) HiFi-GAN / int8 quantization white noise directly during speech
    //    while keeping speech fundamentals, formants, and consonants (85 Hz – 7 kHz) crystal clear.
    {
        Biquad hissCut;
        hissCut.setLowPass(sampleRate, 7600.0, 0.70710678);
        hissCut.processInPlace(buf);
    }

    // 6. Smooth downward expander to hush low-level hiss between syllables/words
    applySoftNoiseExpander(buf, sampleRate);

    // 7. Conservative normalizer + soft-knee limiter
    normalizeAndLimit(buf, rawParams.normalize);

    return buf;
}

int16_t NeuralDspEngine::floatToInt16(float sample) {
    const float clamped = clampFloat(sanitizeSample(sample), -1.0f, 1.0f);
    return static_cast<int16_t>(std::lrintf(clamped * 32767.0f));
}

std::vector<int16_t> NeuralDspEngine::processToInt16(
    const float* input,
    int numSamples,
    int sampleRate,
    const DspParams& params
) const {
    const std::vector<float> processed = processFloat(input, numSamples, sampleRate, params);
    std::vector<int16_t> pcm(processed.size());
    for (size_t i = 0; i < processed.size(); ++i) {
        pcm[i] = floatToInt16(processed[i]);
    }
    return pcm;
}

std::vector<uint8_t> NeuralDspEngine::processToPcm16Bytes(
    const float* input,
    int numSamples,
    int sampleRate,
    const DspParams& params
) const {
    const std::vector<float> processed = processFloat(input, numSamples, sampleRate, params);
    std::vector<uint8_t> bytes(processed.size() * 2);
    for (size_t i = 0; i < processed.size(); ++i) {
        const int16_t s = floatToInt16(processed[i]);
        bytes[i * 2] = static_cast<uint8_t>(s & 0xFF);
        bytes[i * 2 + 1] = static_cast<uint8_t>((s >> 8) & 0xFF);
    }
    return bytes;
}

} // namespace neuralkid
