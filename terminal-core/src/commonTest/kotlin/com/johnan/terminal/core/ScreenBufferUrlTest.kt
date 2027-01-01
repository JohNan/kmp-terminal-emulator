package com.johnan.terminal.core

import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals

class ScreenBufferUrlTest {
    private lateinit var buffer: ScreenBuffer

    @BeforeTest
    fun setup() {
        buffer = ScreenBuffer(24, 80)
    }

    @Test
    fun `getUrlRanges detects simple url`() {
        val url = "https://example.com"
        writeString(url)

        val row = buffer.getRow(0)
        val matches = ScreenBuffer.getUrlRanges(row)

        assertEquals(1, matches.size)
        assertEquals(url, ScreenBuffer.extractUrl(row, matches[0]))
        assertEquals(0, matches[0].startCol)
        assertEquals(url.length, matches[0].endCol)
    }

    @Test
    fun `getUrlRanges detects multiple urls on same line`() {
        val text = "Check https://a.com and http://b.org/foo"
        writeString(text)

        val row = buffer.getRow(0)
        val matches = ScreenBuffer.getUrlRanges(row)

        assertEquals(2, matches.size)

        assertEquals("https://a.com", ScreenBuffer.extractUrl(row, matches[0]))
        assertEquals("http://b.org/foo", ScreenBuffer.extractUrl(row, matches[1]))
    }

    @Test
    fun `getUrlRanges handles pre-scan boundaries schemes and osc8 links`() {
        // http://a starting at column 0
        buffer = ScreenBuffer(1, 8)
        writeString("http://a")
        val row0 = buffer.getRow(0)
        val startMatches = ScreenBuffer.getUrlRanges(row0)
        assertEquals(1, startMatches.size)
        assertEquals(0, startMatches[0].startCol)
        assertEquals(8, startMatches[0].endCol)
        assertEquals("http://a", ScreenBuffer.extractUrl(row0, startMatches[0]))

        // https://a ending at last column
        buffer = ScreenBuffer(1, 10)
        writeString(" https://a")
        val row1 = buffer.getRow(0)
        val endMatches = ScreenBuffer.getUrlRanges(row1)
        assertEquals(1, endMatches.size)
        assertEquals(1, endMatches[0].startCol)
        assertEquals(10, endMatches[0].endCol)
        assertEquals("https://a", ScreenBuffer.extractUrl(row1, endMatches[0]))

        // http:// with no host -> 0 matches
        buffer = ScreenBuffer(1, 12)
        writeString("http://")
        assertEquals(0, ScreenBuffer.getUrlRanges(buffer.getRow(0)).size)

        // ftp://example.com -> unsupported scheme -> 0 matches
        buffer = ScreenBuffer(1, 20)
        writeString("ftp://example.com")
        assertEquals(0, ScreenBuffer.getUrlRanges(buffer.getRow(0)).size)

        // Explicit OSC 8 hyperlink on non-URL text
        buffer = ScreenBuffer(1, 12)
        buffer.setHyperlinkUrl("https://example.org/docs")
        writeString("click")
        buffer.setHyperlinkUrl(null)
        val oscRow = buffer.getRow(0)
        val oscMatches = ScreenBuffer.getUrlRanges(oscRow)
        assertEquals(1, oscMatches.size)
        assertEquals(0, oscMatches[0].startCol)
        assertEquals(5, oscMatches[0].endCol)
        assertEquals("https://example.org/docs", ScreenBuffer.extractUrl(oscRow, oscMatches[0]))
    }

    private fun writeString(s: String) {
        for (c in s) {
            buffer.writeChar(c)
        }
    }
}
