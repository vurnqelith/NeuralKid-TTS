package com.neuralkid.tts.engine

import kotlin.math.roundToInt

/**
 * Splits arbitrary text into natural breath-group chunks with semantic pause durations
 * (respecting sentence endings, ellipses, commas, semicolons, colons, dashes, and newlines)
 * so synthesized speech carries a warm, expressive cadence.
 */
object TextSegmenter {

    data class SpeechSegment(
        val text: String,
        val trailingPauseMs: Int
    )

    /**
     * Optional exact pause durations applied by a non-default speaking persona.
     * When null, standard prosody-scaled voice pauses are used verbatim.
     */
    data class PersonaPauseConfig(
        val periodPauseMs: Int,
        val ellipsisPauseMs: Int,
        val clausePauseMs: Int,
        val exclamationPauseMs: Int = periodPauseMs,
        val questionPauseMs: Int = periodPauseMs
    )

    private val WHITESPACE_REGEX = Regex("\\s+")
    private val ABBREVIATION_ENDINGS = setOf(
        "mr.", "mrs.", "ms.", "dr.", "prof.", "st.", "jr.", "sr.",
        "e.g.", "i.e.", "etc.", "vs.", "no.", "fig."
    )

    /**
     * Breaks [rawText] into breath-groups with pause durations scaled by [prosodyScale],
     * or exact millisecond pauses from [pauseConfig] when a Persona / Tone override is active.
     */
    fun segment(
        rawText: String,
        prosodyScale: Float = 1.10f,
        maxClauseChars: Int = 95,
        pauseConfig: PersonaPauseConfig? = null
    ): List<SpeechSegment> {
        val cleaned = rawText
            .replace("\r\n", "\n")
            .replace('\r', '\n')
            .trim()
        if (cleaned.isEmpty()) return emptyList()

        val scale = prosodyScale.coerceIn(0.60f, 1.80f)
        val segments = mutableListOf<SpeechSegment>()

        val paragraphs = cleaned.split(Regex("\n+"))
        paragraphs.forEachIndexed { pIdx, paragraph ->
            val trimmedPara = paragraph.replace(WHITESPACE_REGEX, " ").trim()
            if (trimmedPara.isEmpty()) return@forEachIndexed

            val buffer = StringBuilder()
            var i = 0
            while (i < trimmedPara.length) {
                val ch = trimmedPara[i]
                buffer.append(ch)

                val isLastChar = (i == trimmedPara.lastIndex)
                val nextChar = if (!isLastChar) trimmedPara[i + 1] else ' '

                // Check for ellipsis boundary (`...` or Unicode `…`) when a persona sets dramatic pauses
                val isUnicodeEllipsis = ch == '…'
                val isAsciiEllipsisStart = ch == '.' &&
                    i + 2 < trimmedPara.length &&
                    trimmedPara[i + 1] == '.' &&
                    trimmedPara[i + 2] == '.'

                if (pauseConfig != null && (isUnicodeEllipsis || isAsciiEllipsisStart)) {
                    if (isAsciiEllipsisStart) {
                        while (i + 1 < trimmedPara.length && trimmedPara[i + 1] == '.') {
                            i++
                            buffer.append(trimmedPara[i])
                        }
                    }
                    while (i + 1 < trimmedPara.length &&
                        (trimmedPara[i + 1] == '"' || trimmedPara[i + 1] == '\'' || trimmedPara[i + 1] == ')')
                    ) {
                        i++
                        buffer.append(trimmedPara[i])
                    }
                    flushSegment(segments, buffer, pauseConfig.ellipsisPauseMs)
                    i++
                    continue
                }

                // Check for strong sentence termination (English + Hindi Devanagari danda `।` / `॥`)
                val isStrongBoundary = when (ch) {
                    '!', '?', '।', '॥' -> (isLastChar || nextChar.isWhitespace() || nextChar == '"' || nextChar == '\'')
                    '.' -> {
                        val isEndOrSpace = (isLastChar || nextChar.isWhitespace() || nextChar == '"' || nextChar == '\'')
                        val isEllipsis = (i + 1 < trimmedPara.length && trimmedPara[i + 1] == '.') ||
                            (i > 0 && trimmedPara[i - 1] == '.')
                        val lastToken = buffer.toString().substringAfterLast(' ').lowercase()
                        isEndOrSpace && !isEllipsis && !ABBREVIATION_ENDINGS.contains(lastToken) &&
                            !(i > 0 && trimmedPara[i - 1].isDigit() && nextChar.isDigit())
                    }
                    else -> false
                }

                // Check for natural clause/breath boundary
                val isSemiColonBoundary = (ch == ';' || ch == ':' || ch == '—') &&
                    (isLastChar || nextChar.isWhitespace()) && buffer.length >= 18

                val isCommaBoundary = ch == ',' &&
                    (isLastChar || nextChar.isWhitespace()) &&
                    buffer.length >= 28 &&
                    buffer.length <= maxClauseChars + 40

                val isHardLengthBreak = buffer.length >= maxClauseChars &&
                    ch.isWhitespace() &&
                    (trimmedPara.indexOfAny(charArrayOf('.', '!', '?', '।', '॥'), i) - i > 20 ||
                        trimmedPara.indexOfAny(charArrayOf('.', '!', '?', '।', '॥'), i) < 0)

                when {
                    isStrongBoundary -> {
                        while (i + 1 < trimmedPara.length &&
                            (trimmedPara[i + 1] == '"' || trimmedPara[i + 1] == '\'' ||
                                trimmedPara[i + 1] == ')' || trimmedPara[i + 1] == '!' ||
                                trimmedPara[i + 1] == '?' || trimmedPara[i + 1] == '.')
                        ) {
                            i++
                            buffer.append(trimmedPara[i])
                        }
                        val pauseMs = if (pauseConfig != null) {
                            when (ch) {
                                '?' -> pauseConfig.questionPauseMs
                                '!' -> pauseConfig.exclamationPauseMs
                                else -> pauseConfig.periodPauseMs
                            }
                        } else {
                            val basePause = when (ch) {
                                '?' -> 300
                                '!' -> 260
                                else -> 270
                            }
                            (basePause * scale).roundToInt()
                        }
                        flushSegment(segments, buffer, pauseMs)
                    }
                    isSemiColonBoundary -> {
                        val pauseMs = pauseConfig?.clausePauseMs ?: (180 * scale).roundToInt()
                        flushSegment(segments, buffer, pauseMs)
                    }
                    isCommaBoundary -> {
                        val pauseMs = pauseConfig?.let { (it.clausePauseMs * 0.85f).roundToInt() }
                            ?: (125 * scale).roundToInt()
                        flushSegment(segments, buffer, pauseMs)
                    }
                    isHardLengthBreak -> {
                        val pauseMs = pauseConfig?.let { (it.clausePauseMs * 0.55f).roundToInt() }
                            ?: (90 * scale).roundToInt()
                        flushSegment(segments, buffer, pauseMs)
                    }
                }
                i++
            }

            if (buffer.isNotBlank()) {
                val endPause = if (pIdx < paragraphs.lastIndex) {
                    pauseConfig?.periodPauseMs ?: (360 * scale).roundToInt()
                } else 0
                flushSegment(segments, buffer, endPause)
            } else if (pIdx < paragraphs.lastIndex && segments.isNotEmpty()) {
                val last = segments.removeAt(segments.lastIndex)
                val paraPause = pauseConfig?.periodPauseMs ?: (380 * scale).roundToInt()
                segments.add(last.copy(trailingPauseMs = paraPause))
            }
        }

        // Keep final chunk ending crisp
        if (segments.isNotEmpty()) {
            val last = segments.last()
            if (last.trailingPauseMs > 0) {
                segments[segments.lastIndex] = last.copy(trailingPauseMs = 60)
            }
        }

        return segments
    }

    private fun flushSegment(
        target: MutableList<SpeechSegment>,
        buffer: StringBuilder,
        pauseMs: Int
    ) {
        val text = buffer.toString().trim()
        buffer.clear()
        if (text.any { it.isLetterOrDigit() }) {
            target.add(SpeechSegment(text = text, trailingPauseMs = pauseMs.coerceAtLeast(0)))
        }
    }
}
