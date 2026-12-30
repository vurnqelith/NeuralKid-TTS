#include "neural_dsp.h"

#include <algorithm>
#include <cmath>
#include <complex>
#include <cstring>
#include <limits>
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
// speedRatio > 1.0 reads faster (shorter output, raises pitch + formants).
// ============================================================================
std::vector<float> resampleCubic(
    const std::vector<float>& input,
    double speedRatio,
    int sampleRate
) {
    const int inLen = static_cast<int>(input.size());
    if (inLen < 4 || std::abs(speedRatio - 1.0) < 1e-4) {
        return input;
    }

    // Apply anti-aliasing low-pass when compressing (reading faster than 1x)
    const std::vector<float>* src = &input;
    std::vector<float> filtered;
    if (speedRatio > 1.02) {
        filtered = input;
        const double cutoffHz = (0.44 * static_cast<double>(sampleRate)) / speedRatio;
        Biquad aa1, aa2;
        aa1.setLowPass(sampleRate, cutoffHz, 0.70710678);
        aa2.setLowPass(sampleRate, cutoffHz, 0.70710678);
        aa1.processInPlace(filtered);
        aa2.processInPlace(filtered);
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

        // Catmull-Rom spline coefficients
        const float a0 = -0.5f * y0 + 1.5f * y1 - 1.5f * y2 + 0.5f * y3;
        const float a1 = y0 - 2.5f * y1 + 2.0f * y2 - 0.5f * y3;
        const float a2 = -0.5f * y0 + 0.5f * y2;
        const float a3 = y1;

        output[i] = ((a0 * t + a1) * t + a2) * t + a3;
    }

    return output;
}

// ============================================================================
// Hanning-Windowed WSOLA Time-Stretcher (Waveform Similarity Overlap-Add)
// durationScale > 1.0 makes audio longer without altering pitch/formants.
// durationScale < 1.0 makes audio shorter without altering pitch/formants.
// ============================================================================
std::vector<float> wsolaTimeStretch(
    const std::vector<float>& input,
    double durationScale,
    int sampleRate
) {
    const int inLen = static_cast<int>(input.size());
    if (inLen == 0 || std::abs(durationScale - 1.0) < 1e-3) {
        return input;
    }

    // Window ~40 ms (rounded to even so hopOut = winLen / 2 yields exact COLA = 1.0)
    int winLen = static_cast<int>(std::llround(sampleRate * 0.040));
    winLen = std::clamp(winLen, 256, 2048);
    if ((winLen & 1) != 0) ++winLen;

    const int hopOut = winLen / 2;
    const int seekWindow = std::clamp(static_cast<int>(std::llround(sampleRate * 0.011)), 64, winLen / 2);

    if (inLen <= winLen + seekWindow) {
        return input;
    }

    const int outLen = std::max(winLen, static_cast<int>(std::llround(static_cast<double>(inLen) * durationScale)));
    std::vector<float> output(outLen, 0.0f);
    std::vector<float> win(winLen, 0.0f);

    // Periodic Hanning window satisfies w[n] + w[n + winLen/2] == 1.0 everywhere
    for (int i = 0; i < winLen; ++i) {
        win[i] = static_cast<float>(0.5 * (1.0 - std::cos(kTwoPi * static_cast<double>(i) / static_cast<double>(winLen))));
    }

    // Seed initial half-frame directly with fade-in
    const int firstCopy = std::min(winLen, std::min(inLen, outLen));
    for (int i = 0; i < firstCopy; ++i) {
        output[i] = input[i] * win[i];
    }
    // Preserve unity level for the very first hop
    const int firstHop = std::min(hopOut, firstCopy);
    for (int i = 0; i < firstHop; ++i) {
        output[i] = input[i];
    }

    int prevBestPos = 0;
    const double hopIn = static_cast<double>(hopOut) / durationScale;

    for (int outPos = hopOut, frameIdx = 1; outPos + hopOut <= outLen; outPos += hopOut, ++frameIdx) {
        // Natural continuation target from the previous selected frame
        const int naturalPos = std::clamp(prevBestPos + hopOut, 0, inLen - winLen);
        const int expectedPos = std::clamp(static_cast<int>(std::llround(static_cast<double>(frameIdx) * hopIn)), 0, inLen - winLen);

        const int searchStart = std::max(0, expectedPos - seekWindow);
        const int searchEnd = std::min(inLen - winLen, expectedPos + seekWindow);

        int bestPos = expectedPos;
        double bestCorr = -1.0;

        // Normalized cross-correlation over first hopOut samples (overlap region)
        double refEnergy = 0.0;
        for (int j = 0; j < hopOut; ++j) {
            const double r = static_cast<double>(input[naturalPos + j]);
            refEnergy += r * r;
        }

        if (refEnergy > 1e-8) {
            // Coarse step of 2 samples then fine +/-1 refinement for crisp speed on mobile CPUs
            int coarseBest = searchStart;
            for (int cand = searchStart; cand <= searchEnd; cand += 2) {
                double dot = 0.0;
                double candEnergy = 0.0;
                for (int j = 0; j < hopOut; ++j) {
                    const double a = static_cast<double>(input[naturalPos + j]);
                    const double b = static_cast<double>(input[cand + j]);
                    dot += a * b;
                    candEnergy += b * b;
                }
                const double denom = std::sqrt(refEnergy * candEnergy) + 1e-12;
                const double corr = dot / denom;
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
                for (int j = 0; j < hopOut; ++j) {
                    const double a = static_cast<double>(input[naturalPos + j]);
                    const double b = static_cast<double>(input[cand + j]);
                    dot += a * b;
                    candEnergy += b * b;
                }
                const double denom = std::sqrt(refEnergy * candEnergy) + 1e-12;
                const double corr = dot / denom;
                if (corr > bestCorr) {
                    bestCorr = corr;
                    bestPos = cand;
                }
            }
        }

        const int writeCount = std::min(winLen, outLen - outPos);
        for (int j = 0; j < writeCount; ++j) {
            output[outPos + j] += input[bestPos + j] * win[j];
        }

        prevBestPos = bestPos;
    }

    return output;
}

// ============================================================================
// Iterative Radix-2 Cooley-Tukey FFT (Self-Contained, Zero External Deps)
// ============================================================================
void fftInPlace(std::vector<std::complex<double>>& buf, bool inverse) {
    const size_t n = buf.size();
    // Bit-reversal permutation
    for (size_t i = 1, j = 0; i < n; ++i) {
        size_t bit = n >> 1;
        for (; j & bit; bit >>= 1) {
            j ^= bit;
        }
        j ^= bit;
        if (i < j) {
            std::swap(buf[i], buf[j]);
        }
    }

    const double sign = inverse ? 1.0 : -1.0;
    for (size_t len = 2; len <= n; len <<= 1) {
        const double ang = sign * kTwoPi / static_cast<double>(len);
        const std::complex<double> wlen(std::cos(ang), std::sin(ang));
        const size_t half = len >> 1;
        for (size_t i = 0; i < n; i += len) {
            std::complex<double> w(1.0, 0.0);
            for (size_t j = 0; j < half; ++j) {
                const std::complex<double> u = buf[i + j];
                const std::complex<double> v = buf[i + j + half] * w;
                buf[i + j] = u + v;
                buf[i + j + half] = u - v;
                w *= wlen;
            }
        }
    }

    if (inverse) {
        const double invN = 1.0 / static_cast<double>(n);
        for (auto& c : buf) {
            c *= invN;
        }
    }
}

inline double wrapPhase(double phase) {
    phase = std::fmod(phase + kPi, kTwoPi);
    if (phase < 0.0) phase += kTwoPi;
    return phase - kPi;
}

/**
 * Estimates smooth spectral envelope using real-cepstrum low-time liftering.
 * Preserves vocal tract formant peaks when harmonic pitch is shifted.
 */
void computeCepstralEnvelope(
    const std::vector<double>& mag,
    std::vector<double>& outEnv,
    std::vector<std::complex<double>>& work,
    int fftSize,
    int lifterOrder
) {
    const int halfBins = fftSize / 2;
    work.assign(fftSize, std::complex<double>(0.0, 0.0));

    for (int k = 0; k <= halfBins; ++k) {
        const double logMag = std::log(std::max(mag[k], 1e-6));
        work[k] = std::complex<double>(logMag, 0.0);
        if (k > 0 && k < halfBins) {
            work[fftSize - k] = work[k];
        }
    }

    // Real cepstrum via inverse FFT
    fftInPlace(work, true);

    // Low-time lifter with smooth cosine taper at the edge to avoid ringing
    const int taper = std::min(6, lifterOrder / 3);
    for (int q = lifterOrder; q <= fftSize - lifterOrder; ++q) {
        work[q] = std::complex<double>(0.0, 0.0);
    }
    for (int d = 0; d < taper; ++d) {
        const int idx = lifterOrder - taper + d;
        if (idx > 0 && idx < halfBins) {
            const double w = 0.5 * (1.0 + std::cos(kPi * static_cast<double>(d + 1) / static_cast<double>(taper + 1)));
            work[idx] *= w;
            work[fftSize - idx] *= w;
        }
    }

    // Back to smooth log-magnitude spectrum
    fftInPlace(work, false);

    outEnv.resize(halfBins + 1);
    for (int k = 0; k <= halfBins; ++k) {
        outEnv[k] = std::exp(std::clamp(work[k].real(), -13.0, 6.0));
    }
}

// ============================================================================
// Formant-Preserving Residual Pitch Shifter (STFT Phase Vocoder + Cepstral Envelope)
// Shifts harmonic pitch by pitchFactor WITHOUT moving the vocal-tract formants.
// ============================================================================
std::vector<float> pitchShiftPreserveFormants(
    const std::vector<float>& input,
    double pitchFactor,
    int sampleRate
) {
    const int inLen = static_cast<int>(input.size());
    if (inLen == 0 || std::abs(pitchFactor - 1.0) < 0.005) {
        return input;
    }

    constexpr int kFftSize = 1024;
    constexpr int kHop = kFftSize / 4; // 75% overlap
    constexpr int kHalf = kFftSize / 2;

    if (inLen < kFftSize) {
        return input;
    }

    const int padLen = kFftSize;
    std::vector<float> padded(inLen + 2 * padLen, 0.0f);
    std::copy(input.begin(), input.end(), padded.begin() + padLen);

    const int totalLen = static_cast<int>(padded.size());
    std::vector<float> outAccum(totalLen, 0.0f);

    // Square-root periodic Hanning window: 4x overlap sum(w^2) == 2.0 exactly
    std::vector<double> window(kFftSize);
    for (int i = 0; i < kFftSize; ++i) {
        const double h = 0.5 * (1.0 - std::cos(kTwoPi * static_cast<double>(i) / static_cast<double>(kFftSize)));
        window[i] = std::sqrt(h);
    }

    std::vector<double> expectedPhaseInc(kHalf + 1);
    for (int k = 0; k <= kHalf; ++k) {
        expectedPhaseInc[k] = kTwoPi * static_cast<double>(k) * static_cast<double>(kHop) / static_cast<double>(kFftSize);
    }

    const int lifterOrder = std::clamp(static_cast<int>(std::llround(static_cast<double>(sampleRate) / 880.0)), 16, 48);

    std::vector<std::complex<double>> fftBuf(kFftSize);
    std::vector<std::complex<double>> cepWork(kFftSize);
    std::vector<double> inMag(kHalf + 1);
    std::vector<double> inPhase(kHalf + 1);
    std::vector<double> inFreq(kHalf + 1);
    std::vector<double> outMag(kHalf + 1);
    std::vector<double> outFreq(kHalf + 1);
    std::vector<double> origEnv;
    std::vector<double> shiftEnv;

    std::vector<double> prevPhase(kHalf + 1, 0.0);
    std::vector<double> sumPhase(kHalf + 1, 0.0);

    for (int pos = 0; pos + kFftSize <= totalLen; pos += kHop) {
        // Window + forward FFT
        for (int i = 0; i < kFftSize; ++i) {
            fftBuf[i] = std::complex<double>(static_cast<double>(padded[pos + i]) * window[i], 0.0);
        }
        fftInPlace(fftBuf, false);

        // Magnitude + instantaneous frequency estimation
        for (int k = 0; k <= kHalf; ++k) {
            const double re = fftBuf[k].real();
            const double im = fftBuf[k].imag();
            const double m = std::hypot(re, im);
            const double p = std::atan2(im, re);

            inMag[k] = m;
            inPhase[k] = p;

            double delta = p - prevPhase[k] - expectedPhaseInc[k];
            prevPhase[k] = p;
            delta = wrapPhase(delta);

            inFreq[k] = expectedPhaseInc[k] + delta;
        }

        // Capture original vocal-tract spectral envelope
        computeCepstralEnvelope(inMag, origEnv, cepWork, kFftSize, lifterOrder);

        // Rescale pitch bins by pitchFactor
        std::fill(outMag.begin(), outMag.end(), 0.0);
        std::fill(outFreq.begin(), outFreq.end(), 0.0);

        for (int k = 0; k <= kHalf; ++k) {
            const int targetBin = static_cast<int>(std::llround(static_cast<double>(k) * pitchFactor));
            if (targetBin >= 0 && targetBin <= kHalf) {
                // Keep strongest contributor when bins collide; avoids muddy cancellation
                if (inMag[k] > outMag[targetBin]) {
                    outFreq[targetBin] = inFreq[k] * pitchFactor;
                }
                outMag[targetBin] += inMag[k];
            }
        }

        // Capture shifted harmonic envelope and restore original vocal-tract envelope
        computeCepstralEnvelope(outMag, shiftEnv, cepWork, kFftSize, lifterOrder);
        for (int k = 0; k <= kHalf; ++k) {
            const double envGain = std::clamp(origEnv[k] / std::max(shiftEnv[k], 1e-5), 0.125, 8.0);
            outMag[k] *= envGain;
        }

        // Phase accumulation & conjugate-symmetric spectrum assembly
        for (int k = 0; k <= kHalf; ++k) {
            const double freq = (outFreq[k] == 0.0 && outMag[k] > 0.0)
                ? expectedPhaseInc[k]
                : outFreq[k];
            sumPhase[k] = wrapPhase(sumPhase[k] + freq);
            fftBuf[k] = std::polar(outMag[k], sumPhase[k]);
            if (k > 0 && k < kHalf) {
                fftBuf[kFftSize - k] = std::conj(fftBuf[k]);
            }
        }
        fftBuf[0] = std::complex<double>(outMag[0] * std::cos(sumPhase[0]), 0.0);
        fftBuf[kHalf] = std::complex<double>(outMag[kHalf] * std::cos(sumPhase[kHalf]), 0.0);

        // Inverse FFT + overlap-add synthesis
        fftInPlace(fftBuf, true);
        for (int i = 0; i < kFftSize; ++i) {
            outAccum[pos + i] += static_cast<float>(fftBuf[i].real() * window[i]);
        }
    }

    // Unity gain normalization (sum of squared sqrt-Hann windows at 4x overlap == 2.0)
    std::vector<float> output(inLen, 0.0f);
    for (int i = 0; i < inLen; ++i) {
        output[i] = outAccum[padLen + i] * 0.5f;
    }

    return output;
}

// ============================================================================
// Soft Normalizer + Smooth Tanh Knee Limiter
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
        if (rms > 0.008f) {
            // Gentle loudness target (~ -16 dBFS RMS) bounded so quiet noise is never pumped
            const float targetRms = 0.16f;
            float gain = clampFloat(targetRms / rms, 0.65f, 2.2f);
            // Don't excessively slam peak above soft limiter threshold
            const float maxGainForHeadroom = 1.15f / peak;
            gain = std::min(gain, std::max(0.65f, maxGainForHeadroom));
            for (float& s : buf) {
                s *= gain;
            }
        }
    }

    // Soft-knee limiter above threshold 0.78 -> asymptotic ceiling 0.95
    constexpr float kThreshold = 0.78f;
    constexpr float kCeiling = 0.95f;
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

    // 1. Sub-sonic DC blocker (70 Hz Butterworth high-pass)
    {
        Biquad dcBlock;
        dcBlock.setHighPass(sampleRate, 70.0, 0.70710678);
        dcBlock.processInPlace(buf);
    }

    // 2. Vocal-tract formant shift (alpha) via anti-aliased cubic resampling
    //    followed by Hanning-windowed WSOLA time-stretch by (alpha / speechRate).
    //    Net result of Step 2: formants = alpha, pitch = alpha, duration = 1 / speechRate.
    const bool needsFormantResample = std::abs(formantAlpha - 1.0) > 1e-3;
    const double wsolaDurationFactor = formantAlpha / static_cast<double>(rate);
    const bool needsWsola = std::abs(wsolaDurationFactor - 1.0) > 1e-3;

    if (needsFormantResample) {
        buf = resampleCubic(buf, formantAlpha, sampleRate);
    }
    if (needsWsola) {
        buf = wsolaTimeStretch(buf, wsolaDurationFactor, sampleRate);
    }

    // 3. Independent residual pitch shift (beta = pitchRatio / alpha) using
    //    cepstral envelope-locked STFT phase vocoder.
    //    Net result of Step 3: formants remain locked at alpha, pitch becomes pitchRatio!
    const double residualPitchRatio = pitchRatio / formantAlpha;
    if (std::abs(residualPitchRatio - 1.0) > 0.005) {
        buf = pitchShiftPreserveFormants(buf, residualPitchRatio, sampleRate);
    }

    // 4. Parametric Biquad EQ Filters
    //    - Crystal Clarity: High-shelf at 4800 Hz (+0 to +9 dB, Q = 0.707)
    //    - Warmth / Breathiness: Low-mid peak at 240 Hz (+0 to +6 dB, Q = 1.1)
    //      blended with subtle soft-air sheen at 7500 Hz (+0 to +3.0 dB, Q = 0.85)
    if (clarity > 0.005f) {
        Biquad clarityShelf;
        clarityShelf.setHighShelf(sampleRate, 4800.0, static_cast<double>(clarity) * 9.0, 0.70710678);
        clarityShelf.processInPlace(buf);
    }

    if (warmth > 0.005f) {
        Biquad warmthPeak;
        warmthPeak.setPeakingEQ(sampleRate, 240.0, static_cast<double>(warmth) * 6.0, 1.1);
        warmthPeak.processInPlace(buf);

        Biquad airSheen;
        airSheen.setHighShelf(sampleRate, 7500.0, static_cast<double>(warmth) * 3.0, 0.85);
        airSheen.processInPlace(buf);
    }

    // 5. Soft normalizer + tanh knee limiter to prevent clipping under stacked boosts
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
