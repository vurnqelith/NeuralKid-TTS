#include <jni.h>
#include <vector>

#include "neural_dsp.h"

namespace {
neuralkid::NeuralDspEngine gEngine;

neuralkid::DspParams makeParams(
    jfloat pitchSemitones,
    jfloat formantShiftPct,
    jfloat speechRate,
    jfloat clarity,
    jfloat warmth,
    jboolean normalize
) {
    neuralkid::DspParams params;
    params.pitchSemitones = pitchSemitones;
    params.formantShiftPct = formantShiftPct;
    params.speechRate = speechRate;
    params.clarity = clarity;
    params.warmth = warmth;
    params.normalize = (normalize == JNI_TRUE);
    return params;
}
} // namespace

extern "C" {

JNIEXPORT jfloatArray JNICALL
Java_com_neuralkid_tts_audio_DspProcessor_nativeProcessFloat(
    JNIEnv* env,
    jobject /* thiz */,
    jfloatArray input,
    jint sampleRate,
    jfloat pitchSemitones,
    jfloat formantShiftPct,
    jfloat speechRate,
    jfloat clarity,
    jfloat warmth,
    jboolean normalize
) {
    if (input == nullptr) {
        return env->NewFloatArray(0);
    }
    const jsize len = env->GetArrayLength(input);
    if (len <= 0) {
        return env->NewFloatArray(0);
    }

    jfloat* ptr = env->GetFloatArrayElements(input, nullptr);
    if (ptr == nullptr) {
        return env->NewFloatArray(0);
    }

    const auto out = gEngine.processFloat(
        ptr,
        static_cast<int>(len),
        static_cast<int>(sampleRate),
        makeParams(pitchSemitones, formantShiftPct, speechRate, clarity, warmth, normalize)
    );

    env->ReleaseFloatArrayElements(input, ptr, JNI_ABORT);

    jfloatArray result = env->NewFloatArray(static_cast<jsize>(out.size()));
    if (result != nullptr && !out.empty()) {
        env->SetFloatArrayRegion(result, 0, static_cast<jsize>(out.size()), out.data());
    }
    return result;
}

JNIEXPORT jshortArray JNICALL
Java_com_neuralkid_tts_audio_DspProcessor_nativeProcessToShortArray(
    JNIEnv* env,
    jobject /* thiz */,
    jfloatArray input,
    jint sampleRate,
    jfloat pitchSemitones,
    jfloat formantShiftPct,
    jfloat speechRate,
    jfloat clarity,
    jfloat warmth,
    jboolean normalize
) {
    if (input == nullptr) {
        return env->NewShortArray(0);
    }
    const jsize len = env->GetArrayLength(input);
    if (len <= 0) {
        return env->NewShortArray(0);
    }

    jfloat* ptr = env->GetFloatArrayElements(input, nullptr);
    if (ptr == nullptr) {
        return env->NewShortArray(0);
    }

    const auto out = gEngine.processToInt16(
        ptr,
        static_cast<int>(len),
        static_cast<int>(sampleRate),
        makeParams(pitchSemitones, formantShiftPct, speechRate, clarity, warmth, normalize)
    );

    env->ReleaseFloatArrayElements(input, ptr, JNI_ABORT);

    jshortArray result = env->NewShortArray(static_cast<jsize>(out.size()));
    if (result != nullptr && !out.empty()) {
        env->SetShortArrayRegion(
            result,
            0,
            static_cast<jsize>(out.size()),
            reinterpret_cast<const jshort*>(out.data())
        );
    }
    return result;
}

JNIEXPORT jbyteArray JNICALL
Java_com_neuralkid_tts_audio_DspProcessor_nativeProcessToPcm16Bytes(
    JNIEnv* env,
    jobject /* thiz */,
    jfloatArray input,
    jint sampleRate,
    jfloat pitchSemitones,
    jfloat formantShiftPct,
    jfloat speechRate,
    jfloat clarity,
    jfloat warmth,
    jboolean normalize
) {
    if (input == nullptr) {
        return env->NewByteArray(0);
    }
    const jsize len = env->GetArrayLength(input);
    if (len <= 0) {
        return env->NewByteArray(0);
    }

    jfloat* ptr = env->GetFloatArrayElements(input, nullptr);
    if (ptr == nullptr) {
        return env->NewByteArray(0);
    }

    const auto out = gEngine.processToPcm16Bytes(
        ptr,
        static_cast<int>(len),
        static_cast<int>(sampleRate),
        makeParams(pitchSemitones, formantShiftPct, speechRate, clarity, warmth, normalize)
    );

    env->ReleaseFloatArrayElements(input, ptr, JNI_ABORT);

    jbyteArray result = env->NewByteArray(static_cast<jsize>(out.size()));
    if (result != nullptr && !out.empty()) {
        env->SetByteArrayRegion(
            result,
            0,
            static_cast<jsize>(out.size()),
            reinterpret_cast<const jbyte*>(out.data())
        );
    }
    return result;
}

} // extern "C"
