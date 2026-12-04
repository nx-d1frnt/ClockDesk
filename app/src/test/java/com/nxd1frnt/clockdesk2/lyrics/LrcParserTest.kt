package com.nxd1frnt.clockdesk2.lyrics

import org.junit.Assert.assertEquals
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
}
