package com.nxd1frnt.clockdesk2.lyrics

/**
 * Parses standard LRC formatted lyrics into sorted [LyricLine] entries and locates the active line
 * for a given playback position.
 */
object LrcParser {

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
}
