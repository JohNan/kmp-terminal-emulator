package com.johnan.terminal.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SixelDecoderTest {
    @Test
    fun `decodes basic sixel strip with RGB color register and opaque background`() {
        // #1;2;100;0;0 -> reg 1 pure red (255, 0, 0)
        // '~' = 0x7E -> 0x3F = 63 (all 6 vertical pixels set), repeated 2x
        val decoded = SixelDecoder.decode(
            data = "\"1;1;4;6#1;2;100;0;0!2~",
            backgroundSelect = 0,
            backgroundRgb = 0x102030,
        )
        assertNotNull(decoded)
        assertEquals(4, decoded.widthPx)
        assertEquals(6, decoded.heightPx)

        // Pixel (0, 0): red opaque
        assertEquals(255, decoded.rgbaBytes[0].toInt() and 0xFF)
        assertEquals(0, decoded.rgbaBytes[1].toInt() and 0xFF)
        assertEquals(0, decoded.rgbaBytes[2].toInt() and 0xFF)
        assertEquals(255, decoded.rgbaBytes[3].toInt() and 0xFF)

        // Pixel (1, 5): red opaque
        val p15 = (5 * 4 + 1) * 4
        assertEquals(255, decoded.rgbaBytes[p15].toInt() and 0xFF)
        assertEquals(255, decoded.rgbaBytes[p15 + 3].toInt() and 0xFF)

        // Pixel (3, 0): unset -> filled with backgroundRgb (0x10, 0x20, 0x30, 0xFF)
        val p30 = 3 * 4
        assertEquals(0x10, decoded.rgbaBytes[p30].toInt() and 0xFF)
        assertEquals(0x20, decoded.rgbaBytes[p30 + 1].toInt() and 0xFF)
        assertEquals(0x30, decoded.rgbaBytes[p30 + 2].toInt() and 0xFF)
        assertEquals(0xFF, decoded.rgbaBytes[p30 + 3].toInt() and 0xFF)
    }

    @Test
    fun `P2 equals 1 leaves unset pixels transparent`() {
        // '@' = 0x40 -> bits = 1 (only top pixel y=0 set)
        val decoded = SixelDecoder.decode(
            data = "#1;2;0;100;0@",
            backgroundSelect = 1,
            backgroundRgb = 0xFFFFFF,
        )
        assertNotNull(decoded)
        assertEquals(1, decoded.widthPx)
        assertEquals(6, decoded.heightPx)

        // y=0 is green opaque
        assertEquals(0, decoded.rgbaBytes[0].toInt() and 0xFF)
        assertEquals(255, decoded.rgbaBytes[1].toInt() and 0xFF)
        assertEquals(0, decoded.rgbaBytes[2].toInt() and 0xFF)
        assertEquals(255, decoded.rgbaBytes[3].toInt() and 0xFF)

        // y=1 is transparent (alpha == 0)
        assertEquals(0, decoded.rgbaBytes[4 + 3].toInt() and 0xFF)
    }

    @Test
    fun `decodes DEC HLS color registers accurately`() {
        // In DEC Sixel HLS: 0=Blue, 120=Red, 240=Green
        assertEquals(0x0000FF, SixelDecoder.decHlsToRgb(hue = 0, lightness = 50, saturation = 100))
        assertEquals(0xFF0000, SixelDecoder.decHlsToRgb(hue = 120, lightness = 50, saturation = 100))
        assertEquals(0x00FF00, SixelDecoder.decHlsToRgb(hue = 240, lightness = 50, saturation = 100))
        assertEquals(0x808080, SixelDecoder.decHlsToRgb(hue = 120, lightness = 50, saturation = 0))

        val decoded = SixelDecoder.decode(data = "#2;1;120;50;100@", backgroundSelect = 1)
        assertNotNull(decoded)
        assertEquals(255, decoded.rgbaBytes[0].toInt() and 0xFF)
        assertEquals(0, decoded.rgbaBytes[1].toInt() and 0xFF)
        assertEquals(0, decoded.rgbaBytes[2].toInt() and 0xFF)
    }

    @Test
    fun `supports graphics carriage return and newline bands`() {
        // Row 0: red pixel at x=0, then CR '$', then green pixel at x=1, then NL '-', then blue pixel at x=0,y=6
        val decoded = SixelDecoder.decode(
            data = "#1;2;100;0;0@$#2;2;0;100;0?@-#3;2;0;0;100@",
            backgroundSelect = 1,
        )
        assertNotNull(decoded)
        assertEquals(2, decoded.widthPx)
        assertEquals(12, decoded.heightPx)
        assertEquals(6, decoded.finalCursorY)

        // (0,0) red
        assertEquals(255, decoded.rgbaBytes[0].toInt() and 0xFF)
        // (1,0) green
        assertEquals(255, decoded.rgbaBytes[4 + 1].toInt() and 0xFF)
        // (0,6) blue
        val p06 = (6 * 2 + 0) * 4
        assertEquals(255, decoded.rgbaBytes[p06 + 2].toInt() and 0xFF)
    }

    @Test
    fun `rejects oversized repeat count before allocating pixels`() {
        // 10000 wide * 6 high * 4 bytes = 240,000 bytes > 1024 budget
        val decoded = SixelDecoder.decode(
            data = "!10000~",
            maxImageMemoryBytes = 1024,
        )
        assertNull(decoded)
    }

    @Test
    fun `TerminalEmulator processes DCS Sixel sequence and places image`() {
        val emulator = TerminalEmulator(
            config = terminalConfig {
                initialRows = 10
                initialCols = 20
                sixelGraphicsEnabled = true
            },
        )
        emulator.setCellDimensionsPx(8, 16)
        emulator.processOutputSync("\u001BP0;1;0q\"1;1;16;32#1;2;100;50;0!16~-!16~\u001B\\")

        val state = emulator.snapshotScreenState()
        assertEquals(1, state.images.size)
        val image = state.images.values.first()
        assertEquals(16, image.widthPx)
        assertEquals(32, image.heightPx)

        assertEquals(1, state.imagePlacements.size)
        val placement = state.imagePlacements.first()
        assertEquals(image.id, placement.imageId)
        assertEquals(2, placement.cols)
        assertEquals(2, placement.rows)
        assertEquals(false, placement.isVirtual)
        assertTrue(state.cursorRow >= 1)
    }

    @Test
    fun `TerminalEmulator ignores Sixel when disabled in config`() {
        val emulator = TerminalEmulator(
            config = terminalConfig {
                sixelGraphicsEnabled = false
            },
        )
        emulator.processOutputSync("\u001BP0;1;0q\"1;1;4;6#1;2;100;0;0!4~\u001B\\")
        val state = emulator.snapshotScreenState()
        assertEquals(0, state.images.size)
        assertEquals(0, state.imagePlacements.size)
    }
}
