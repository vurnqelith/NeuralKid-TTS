package com.neuralkid.tts.data

import kotlinx.serialization.Serializable

/**
 * Immutable acoustic & model configuration for a NeuralKid voice profile.
 */
@Serializable
data class VoiceProfile(
    val id: String,
    val name: String,
    val subtitle: String,
    val description: String,
    val pitchSemitones: Float,    // -12.0 .. +12.0 st
    val formantShiftPct: Float,   // -50.0 .. +50.0 %
    val speechRate: Float,        // 0.50 .. 2.00 x
    val prosodyScale: Float,      // 0.70 .. 1.60 (clause/sentence pause cadence)
    val clarityPct: Float,        // 0.0 .. 100.0 % (4800 Hz high-shelf)
    val warmthPct: Float,         // 0.0 .. 100.0 % (240 Hz peak + 7500 Hz air)
    val speakerId: Int = 0,
    val modelSource: VoiceModelSource = VoiceModelSource.BASE_ASSET,
    val bundledModelDirName: String? = null,
    val customModelDirName: String? = null,
    val localeTag: String = "en-GB",
    val accentColorHex: Long = 0xFF4F46E5,
    val isBuiltIn: Boolean = false,
    val isCustomModel: Boolean = false,
    val isProtectedOriginal: Boolean = false,
    val samplePhrase: String = "Hello! I'm speaking completely offline with crystal clear neural audio."
)

@Serializable
enum class VoiceModelSource {
    /** Bundled voice model inside assets/models/<bundledModelDirName ?: "base_voice">/. */
    BASE_ASSET,

    /** User-imported model directory under context.filesDir/custom_voices/<customModelDirName>/. */
    IMPORTED_CUSTOM
}

object VoiceParameterRanges {
    const val PITCH_MIN = -12.0f
    const val PITCH_MAX = 12.0f

    const val FORMANT_MIN = -50.0f
    const val FORMANT_MAX = 50.0f

    const val RATE_MIN = 0.50f
    const val RATE_MAX = 2.00f

    const val PROSODY_MIN = 0.70f
    const val PROSODY_MAX = 1.60f

    const val CLARITY_MIN = 0.0f
    const val CLARITY_MAX = 100.0f

    const val WARMTH_MIN = 0.0f
    const val WARMTH_MAX = 100.0f
}
