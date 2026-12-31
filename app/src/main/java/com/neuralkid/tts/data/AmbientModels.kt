package com.neuralkid.tts.data

import kotlinx.serialization.Serializable

/**
 * Imported local background audio file (rain, fireplace, soft piano, white/brown noise, lo-fi, etc.)
 * played underneath TTS book reading — strictly 100% offline.
 */
@Serializable
data class AmbientTrack(
    val id: String,
    val displayName: String,
    val storedFileName: String,
    val extension: String,
    val sizeBytes: Long,
    val durationMs: Long
)

@Serializable
data class AmbientSettings(
    val selectedTrackId: String? = null,
    val volumePct: Float = 18.0f,        // 0..100 % (sits gently under reading voice)
    val speed: Float = 1.00f,            // 0.25..3.00 x
    val pitch: Float = 1.00f,            // 0.50..2.00 x
    val loopEnabled: Boolean = true,
    val autoDuckEnabled: Boolean = true,
    val duckLevelPct: Float = 35.0f,     // 0..100 % of base ambient volume while TTS speaks
    val playInBackground: Boolean = true
)

object AmbientParameterRanges {
    const val VOLUME_MIN = 0.0f
    const val VOLUME_MAX = 100.0f

    const val SPEED_MIN = 0.25f
    const val SPEED_MAX = 3.00f

    const val PITCH_MIN = 0.50f
    const val PITCH_MAX = 2.00f

    const val DUCK_MIN = 0.0f
    const val DUCK_MAX = 100.0f

    const val SLEEP_MIN_MINUTES = 1
    const val SLEEP_MAX_MINUTES = 240
}
