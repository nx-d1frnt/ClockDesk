package com.nxd1frnt.clockdesk2.lyrics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LrcParserTest {

    @Test
    fun parse_standardAndMultiTimestamps_sortsByTime() {
        val raw = """
            [ar:Artist Name]
            [ti:Song Title]
            [00:12.50]Line two
            [00:05.00][00:25.100]Repeated chorus
        """.trimIndent()

        val lines = LrcParser.parse(raw)
        assertEquals(3, lines.size)
        assertEquals(5_000L, lines[0].timeMs)
        assertEquals("Repeated chorus", lines[0].text)
        assertEquals(12_500L, lines[1].timeMs)
        assertEquals("Line two", lines[1].text)
        assertEquals(25_100L, lines[2].timeMs)
        assertEquals("Repeated chorus", lines[2].text)
    }

    @Test
    fun parse_appliesOffsetTag() {
        val raw = """
            [offset:1000]
            [00:05.00]Line
        """.trimIndent()

        val lines = LrcParser.parse(raw)
        assertEquals(1, lines.size)
        assertEquals(4_000L, lines[0].timeMs)
    }

    @Test
    fun parse_emptyOrUnsynced_returnsEmpty() {
        assertTrue(LrcParser.parse(null).isEmpty())
        assertTrue(LrcParser.parse("Just plain lyrics\nWithout timestamps").isEmpty())
    }

    @Test
    fun findActiveLineIndex_binarySearchHandlesBounds() {
        val lines = listOf(
            LyricLine(5_000L, "A"),
            LyricLine(10_000L, "B"),
            LyricLine(20_000L, "C")
        )

        assertEquals(-1, LrcParser.findActiveLineIndex(lines, 1_000L))
        assertEquals(0, LrcParser.findActiveLineIndex(lines, 5_000L))
        assertEquals(0, LrcParser.findActiveLineIndex(lines, 9_999L))
        assertEquals(1, LrcParser.findActiveLineIndex(lines, 10_000L))
        assertEquals(2, LrcParser.findActiveLineIndex(lines, 30_000L))
    }

    @Test
    fun findInstrumentalSegment_detectsIntroBeforeFirstLine() {
        val lines = listOf(
            LyricLine(10_000L, "First line"),
            LyricLine(15_000L, "Second line")
        )

        val intro = LrcParser.findInstrumentalSegment(lines, 2_500L, durationMs = 120_000L)
        assertNotNull(intro)
        assertEquals(0L, intro!!.startMs)
        assertEquals(10_000L, intro.endMs)
        assertEquals(-1, intro.prevLineIndex)
        assertEquals(0, intro.nextLineIndex)
        assertEquals(0.25f, intro.progressFraction(2_500L), 0.001f)
    }

    @Test
    fun findInstrumentalSegment_detectsExplicitAndConsecutiveBlankLines() {
        val lines = listOf(
            LyricLine(5_000L, "Line one"),
            LyricLine(10_000L, ""),
            LyricLine(14_000L, "   "),
            LyricLine(20_000L, "Line two"),
            LyricLine(25_000L, "")
        )

        val firstBlank = LrcParser.findInstrumentalSegment(lines, 12_000L, durationMs = 45_000L)
        assertNotNull(firstBlank)
        assertEquals(10_000L, firstBlank!!.startMs)
        assertEquals(20_000L, firstBlank.endMs)
        assertEquals(0, firstBlank.prevLineIndex)
        assertEquals(3, firstBlank.nextLineIndex)

        val secondBlank = LrcParser.findInstrumentalSegment(lines, 17_000L, durationMs = 45_000L)
        assertNotNull(secondBlank)
        assertEquals(10_000L, secondBlank!!.startMs)
        assertEquals(20_000L, secondBlank.endMs)
        assertEquals(0.7f, secondBlank.progressFraction(17_000L), 0.001f)

        val outroBlank = LrcParser.findInstrumentalSegment(lines, 35_000L, durationMs = 45_000L)
        assertNotNull(outroBlank)
        assertEquals(25_000L, outroBlank!!.startMs)
        assertEquals(45_000L, outroBlank.endMs)
        assertEquals(0.5f, outroBlank.progressFraction(35_000L), 0.001f)
    }

    @Test
    fun findInstrumentalSegment_detectsLongGapAfterHoldAndIgnoresShortGap() {
        val lines = listOf(
            LyricLine(5_000L, "Before short gap"),
            LyricLine(12_000L, "Before long gap"),
            LyricLine(26_000L, "After long gap")
        )

        // Short gap (7s < 10s): never instrumental
        assertNull(LrcParser.findInstrumentalSegment(lines, 10_000L))

        // Long gap (14s >= 10s): hold first 4s (until 16_000ms), then instrumental until 26_000ms
        assertNull(LrcParser.findInstrumentalSegment(lines, 15_999L))
        val longGap = LrcParser.findInstrumentalSegment(lines, 21_000L)
        assertNotNull(longGap)
        assertEquals(16_000L, longGap!!.startMs)
        assertEquals(26_000L, longGap.endMs)
        assertEquals(1, longGap.prevLineIndex)
        assertEquals(2, longGap.nextLineIndex)
        assertEquals(0.5f, longGap.progressFraction(21_000L), 0.001f)
    }

    @Test
    fun progressFraction_clampsOutOfRangeValues() {
        val segment = InstrumentalSegment(startMs = 1_000L, endMs = 5_000L)
        assertEquals(0f, segment.progressFraction(500L), 0.001f)
        assertEquals(1f, segment.progressFraction(9_000L), 0.001f)
    }
}
