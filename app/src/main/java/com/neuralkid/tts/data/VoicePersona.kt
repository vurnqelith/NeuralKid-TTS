package com.neuralkid.tts.data

import com.neuralkid.tts.engine.TextSegmenter
import kotlin.math.ln

/**
 * Dynamic speaking-style persona layered on top of ANY of the 7 voices (49 combinations).
 *
 * When [id] is [DEFAULT_ID] (`default_natural`), rateMultiplier = 1.0x, pitchOffsetPct = 0%,
 * and [pauseConfig] is null so the voice's baseline audio pipeline (especially Voice 7)
 * runs completely unmodified.
 */
data class VoicePersona(
    val id: String,
    val name: String,
    val shortSummary: String,
    val description: String,
    val rateMultiplier: Float,
    val pitchOffsetPct: Float,
    val periodPauseMs: Int? = null,
    val ellipsisPauseMs: Int? = null,
    val clausePauseMs: Int? = null,
    val exclamationPauseMs: Int? = null,
    val questionPauseMs: Int? = null
) {
    val isDefault: Boolean get() = id == DEFAULT_ID

    /**
     * Converts percentage pitch offset (e.g. -7%, +6%) to exact semitones:
     * `12 * log2(1 + pct / 100)`.
     */
    val pitchOffsetSemitones: Float
        get() {
            if (pitchOffsetPct == 0f) return 0f
            val ratio = (1.0 + pitchOffsetPct / 100.0).coerceIn(0.5, 2.0)
            return (12.0 * ln(ratio) / ln(2.0)).toFloat()
        }

    /**
     * Exact timed pause configuration for sentence-chunked playback.
     * Null for Default / Natural so standard voice punctuation pauses remain untouched.
     */
    val pauseConfig: TextSegmenter.PersonaPauseConfig?
        get() = if (periodPauseMs == null && ellipsisPauseMs == null && clausePauseMs == null) {
            null
        } else {
            TextSegmenter.PersonaPauseConfig(
                periodPauseMs = periodPauseMs ?: 270,
                ellipsisPauseMs = ellipsisPauseMs ?: periodPauseMs ?: 380,
                clausePauseMs = clausePauseMs ?: 140,
                exclamationPauseMs = exclamationPauseMs ?: periodPauseMs ?: 260,
                questionPauseMs = questionPauseMs ?: periodPauseMs ?: 300
            )
        }

    companion object {
        const val DEFAULT_ID = "default_natural"
    }
}

object VoicePersonas {

    val DEFAULT = VoicePersona(
        id = VoicePersona.DEFAULT_ID,
        name = "Default / Natural",
        shortSummary = "1.0x · 0% pitch",
        description = "Standard punctuation pauses and zero extra processing (original voice clarity).",
        rateMultiplier = 1.00f,
        pitchOffsetPct = 0.0f
    )

    val ALL: List<VoicePersona> = listOf(
        DEFAULT,
        VoicePersona(
            id = "narrator",
            name = "Narrator",
            shortSummary = "0.95x · -3% · 600ms",
            description = "Measured, polished audiobook delivery with 600 ms pauses at periods.",
            rateMultiplier = 0.95f,
            pitchOffsetPct = -3.0f,
            periodPauseMs = 600,
            ellipsisPauseMs = 600,
            clausePauseMs = 200,
            exclamationPauseMs = 550,
            questionPauseMs = 600
        ),
        VoicePersona(
            id = "energetic_host",
            name = "Energetic Host",
            shortSummary = "1.12x · +6% · 200ms",
            description = "Bright, upbeat pacing with quick 200 ms transitions.",
            rateMultiplier = 1.12f,
            pitchOffsetPct = 6.0f,
            periodPauseMs = 200,
            ellipsisPauseMs = 220,
            clausePauseMs = 100,
            exclamationPauseMs = 190,
            questionPauseMs = 210
        ),
        VoicePersona(
            id = "news_anchor",
            name = "News Anchor",
            shortSummary = "1.05x · 0% · 350ms",
            description = "Crisp, clear broadcast pacing with sharp 350 ms pauses.",
            rateMultiplier = 1.05f,
            pitchOffsetPct = 0.0f,
            periodPauseMs = 350,
            ellipsisPauseMs = 350,
            clausePauseMs = 135,
            exclamationPauseMs = 340,
            questionPauseMs = 360
        ),
        VoicePersona(
            id = "storyteller",
            name = "Storyteller",
            shortSummary = "0.96x · +3% · 750ms",
            description = "Expressive cadence with dramatic 750 ms pauses at periods and ellipses.",
            rateMultiplier = 0.96f,
            pitchOffsetPct = 3.0f,
            periodPauseMs = 750,
            ellipsisPauseMs = 750,
            clausePauseMs = 240,
            exclamationPauseMs = 700,
            questionPauseMs = 750
        ),
        VoicePersona(
            id = "deep_calm",
            name = "Deep & Calm",
            shortSummary = "0.85x · -7% · 700ms",
            description = "Slow, grounded tone with restful 700 ms breath pauses.",
            rateMultiplier = 0.85f,
            pitchOffsetPct = -7.0f,
            periodPauseMs = 700,
            ellipsisPauseMs = 750,
            clausePauseMs = 260,
            exclamationPauseMs = 660,
            questionPauseMs = 700
        ),
        VoicePersona(
            id = "serious_documentary",
            name = "Serious / Documentary",
            shortSummary = "0.90x · -5% · 500ms",
            description = "Authoritative, deliberate delivery with steady 500 ms pauses.",
            rateMultiplier = 0.90f,
            pitchOffsetPct = -5.0f,
            periodPauseMs = 500,
            ellipsisPauseMs = 550,
            clausePauseMs = 185,
            exclamationPauseMs = 480,
            questionPauseMs = 520
        )
    )

    fun findById(id: String?): VoicePersona =
        if (id.isNullOrBlank()) DEFAULT else (ALL.firstOrNull { it.id == id } ?: DEFAULT)
}
