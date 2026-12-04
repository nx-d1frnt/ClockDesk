package com.nxd1frnt.clockdesk2.lyrics

/**
 * Represents an active instrumental interval in synced lyrics.
 */
data class InstrumentalSegment(
    val startMs: Long,
    val endMs: Long,
    val blankLineIndex: Int = -1,
    val prevLineIndex: Int = -1,
    val nextLineIndex: Int = -1
) {
    fun progressFraction(positionMs: Long): Float {
        val span = (endMs - startMs).coerceAtLeast(1L)
        return ((positionMs - startMs).toFloat() / span.toFloat()).coerceIn(0f, 1f)
    }
}

/**
 * Parses standard LRC formatted lyrics into sorted [LyricLine] entries and locates the active line
 * for a given playback position.
 */
object LrcParser {

    const val LONG_GAP_THRESHOLD_MS = 10_000L
    const val LONG_GAP_HOLD_MS = 4_000L

    // Matches [mm:ss], [mm:ss.xx], [mm:ss.xxx], or [hh:mm:ss.xx]
    private val TIMESTAMP_REGEX = Regex("""\[(\d{1,3}):(\d{2})(?:[.:](\d{1,3}))?]""")
    private val OFFSET_REGEX = Regex("""\[offset:\s*([+-]?\d+)\s*]""", RegexOption.IGNORE_CASE)

    fun parse(rawLrc: String?): List<LyricLine> {
        if (rawLrc.isNullOrBlank()) return emptyList()

        var globalOffsetMs = 0L
        val parsed = mutableListOf<LyricLine>()

        rawLrc.lineSequence().forEach { rawLine ->
            val line = rawLine.trim()
            if (line.isEmpty()) return@forEach

            val offsetMatch = OFFSET_REGEX.find(line)
            if (offsetMatch != null) {
                globalOffsetMs = offsetMatch.groupValues[1].toLongOrNull() ?: 0L
                return@forEach
            }

            val matches = TIMESTAMP_REGEX.findAll(line).toList()
            if (matches.isEmpty()) return@forEach

            val textStart = matches.last().range.last + 1
            val lyricText = if (textStart <= line.length) {
                line.substring(textStart).trim()
            } else {
                ""
            }

            for (match in matches) {
                val timeMs = parseTimestampMs(match) ?: continue
                // Positive LRC offset means lyrics appear earlier (subtract from timestamp)
                val adjusted = (timeMs - globalOffsetMs).coerceAtLeast(0L)
                parsed.add(LyricLine(timeMs = adjusted, text = lyricText))
            }
        }

        if (parsed.isEmpty()) return emptyList()

        // Sort by timestamp; if two lines share the exact same timestamp, keep non-empty text last
        return parsed.sortedWith(compareBy<LyricLine> { it.timeMs }.thenBy { it.text.isEmpty() })
    }

    private fun parseTimestampMs(match: MatchResult): Long? {
        val minutes = match.groupValues[1].toLongOrNull() ?: return null
        val seconds = match.groupValues[2].toLongOrNull() ?: return null
        val fracStr = match.groupValues[3]
        val millis = when (fracStr.length) {
            0 -> 0L
            1 -> (fracStr.toLongOrNull() ?: 0L) * 100L
            2 -> (fracStr.toLongOrNull() ?: 0L) * 10L
            else -> fracStr.take(3).toLongOrNull() ?: 0L
        }
        return (minutes * 60_000L) + (seconds * 1_000L) + millis
    }

    /**
     * Returns the index of the active lyric line for [positionMs], or -1 if playback is before
     * the first timestamped line (or [lines] is empty).
     */
    fun findActiveLineIndex(lines: List<LyricLine>, positionMs: Long): Int {
        if (lines.isEmpty() || positionMs < lines.first().timeMs) return -1

        var low = 0
        var high = lines.lastIndex
        var result = 0

        while (low <= high) {
            val mid = (low + high) ushr 1
            if (lines[mid].timeMs <= positionMs) {
                result = mid
                low = mid + 1
            } else {
                high = mid - 1
            }
        }
        return result
    }

    /**
     * Detects whether [positionMs] falls within an instrumental interval (intro before the first
     * non-blank line, explicit blank LRC lines, or a long gap between non-blank lines after a brief
     * hold). Returns `null` when normal lyric lines should be displayed.
     */
    fun findInstrumentalSegment(
        lines: List<LyricLine>,
        positionMs: Long,
        durationMs: Long? = null
    ): InstrumentalSegment? {
        if (lines.isEmpty()) return null

        val activeIndex = findActiveLineIndex(lines, positionMs)

        // 1. Intro before the first timestamped line
        if (activeIndex == -1) {
            val firstNonBlankIdx = lines.indexOfFirst { it.text.isNotBlank() }
            if (firstNonBlankIdx == -1) return null
            val endMs = lines[firstNonBlankIdx].timeMs
            if (endMs <= 0L) return null
            return InstrumentalSegment(
                startMs = 0L,
                endMs = endMs,
                blankLineIndex = -1,
                prevLineIndex = -1,
                nextLineIndex = firstNonBlankIdx
            )
        }

        // 2. Explicit blank LRC line (including consecutive blank lines)
        if (lines[activeIndex].text.isBlank()) {
            var runStartIdx = activeIndex
            while (runStartIdx > 0 && lines[runStartIdx - 1].text.isBlank()) {
                runStartIdx--
            }
            val prevNonBlankIdx = (runStartIdx - 1 downTo 0).firstOrNull { lines[it].text.isNotBlank() } ?: -1
            val nextNonBlankIdx = ((activeIndex + 1)..lines.lastIndex).firstOrNull { lines[it].text.isNotBlank() } ?: -1
            val startMs = lines[runStartIdx].timeMs
            val endMs = if (nextNonBlankIdx != -1) {
                lines[nextNonBlankIdx].timeMs
            } else {
                durationMs?.takeIf { it > startMs } ?: (startMs + 10_000L)
            }
            return InstrumentalSegment(
                startMs = startMs,
                endMs = endMs,
                blankLineIndex = activeIndex,
                prevLineIndex = prevNonBlankIdx,
                nextLineIndex = nextNonBlankIdx
            )
        }

        // 3. Long gap between consecutive non-blank lines after holding the current line briefly
        val nextIdx = activeIndex + 1
        if (nextIdx in lines.indices && lines[nextIdx].text.isNotBlank()) {
            val gap = lines[nextIdx].timeMs - lines[activeIndex].timeMs
            val instrumentalStart = lines[activeIndex].timeMs + LONG_GAP_HOLD_MS
            if (gap >= LONG_GAP_THRESHOLD_MS && positionMs >= instrumentalStart && positionMs < lines[nextIdx].timeMs) {
                return InstrumentalSegment(
                    startMs = instrumentalStart,
                    endMs = lines[nextIdx].timeMs,
                    blankLineIndex = -1,
                    prevLineIndex = activeIndex,
                    nextLineIndex = nextIdx
                )
            }
        }

        return null
    }
}
