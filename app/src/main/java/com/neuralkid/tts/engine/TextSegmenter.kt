package com.neuralkid.tts.engine

import kotlin.math.roundToInt

/**
 * Splits arbitrary text into natural breath-group chunks with semantic pause durations
 * (respecting sentence endings, commas, semicolons, colons, dashes, and newlines)
 * so synthesized speech carries a warm, natural Azure Emily-like cadence.
 */
object TextSegmenter {

    data class SpeechSegment(
        val text: String,
        val trailingPauseMs: Int
    )

    private val WHITESPACE_REGEX = Regex("\\s+")
    private val ABBREVIATION_ENDINGS = setOf(
        "mr.", "mrs.", "ms.", "dr.", "prof.", "st.", "jr.", "sr.",
        "e.g.", "i.e.", "etc.", "vs.", "no.", "fig."
    )

    /**
     * Breaks [rawText] into breath-groups with pause durations scaled by [prosodyScale].
     *
     * @param prosodyScale 1.0 = standard cadence, 1.10..1.25 = expressive natural lilt.
     * @param maxClauseChars Soft upper limit before comma/clause boundaries trigger a breath pause.
     */
    fun segment(
        rawText: String,
        prosodyScale: Float = 1.10f,
        maxClauseChars: Int = 95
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

                // Check for strong sentence termination
                val isStrongBoundary = when (ch) {
                    '!', '?' -> (isLastChar || nextChar.isWhitespace() || nextChar == '"' || nextChar == '\'')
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
                    (trimmedPara.indexOfAny(charArrayOf('.', '!', '?'), i) - i > 20 ||
                        trimmedPara.indexOfAny(charArrayOf('.', '!', '?'), i) < 0)

                when {
                    isStrongBoundary -> {
                        // Consume trailing closing quotes/punctuation attached to sentence end
                        while (i + 1 < trimmedPara.length &&
                            (trimmedPara[i + 1] == '"' || trimmedPara[i + 1] == '\'' ||
                                trimmedPara[i + 1] == ')' || trimmedPara[i + 1] == '!' ||
                                trimmedPara[i + 1] == '?' || trimmedPara[i + 1] == '.')
                        ) {
                            i++
                            buffer.append(trimmedPara[i])
                        }
                        val basePause = when {
                            ch == '?' -> 300
                            ch == '!' -> 260
                            else -> 270
                        }
                        flushSegment(segments, buffer, (basePause * scale).roundToInt())
                    }
                    isSemiColonBoundary -> {
                        flushSegment(segments, buffer, (180 * scale).roundToInt())
                    }
                    isCommaBoundary -> {
                        flushSegment(segments, buffer, (125 * scale).roundToInt())
                    }
                    isHardLengthBreak -> {
                        flushSegment(segments, buffer, (90 * scale).roundToInt())
                    }
                }
                i++
            }

            if (buffer.isNotBlank()) {
                val endPause = if (pIdx < paragraphs.lastIndex) (360 * scale).roundToInt() else 0
                flushSegment(segments, buffer, endPause)
            } else if (pIdx < paragraphs.lastIndex && segments.isNotEmpty()) {
                val last = segments.removeAt(segments.lastIndex)
                segments.add(last.copy(trailingPauseMs = (380 * scale).roundToInt()))
            }
        }

        // Remove trailing pause after final chunk so system utterance finishes crisply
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
