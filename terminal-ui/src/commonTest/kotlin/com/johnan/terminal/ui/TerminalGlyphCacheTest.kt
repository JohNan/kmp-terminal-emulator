package com.johnan.terminal.ui

import androidx.compose.ui.text.style.TextDecoration
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class TerminalGlyphCacheTest {
    @Test
    fun testGlyphCacheLruPromotionAndBoundedEviction() {
        val cache = TerminalGlyphCache<String>(maxEntries = 3)
        val k1 = GlyphCacheKey('A'.code, 0xFFFFFFFF.toInt(), 0)
        val k2 = GlyphCacheKey('B'.code, 0xFFFFFFFF.toInt(), 0)
        val k3 = GlyphCacheKey('C'.code, 0xFFFFFFFF.toInt(), 0)
        val k4 = GlyphCacheKey('D'.code, 0xFFFFFFFF.toInt(), 0)

        cache.put(k1, "A")
        cache.put(k2, "B")
        cache.put(k3, "C")
        assertEquals(3, cache.size)

        // Promote k1 to MRU; k2 is now LRU
        assertEquals("A", cache.get(k1))

        // Inserting k4 should evict k2
        cache.put(k4, "D")
        assertEquals(3, cache.size)
        assertNull(cache.get(k2))
        assertEquals("A", cache.get(k1))
        assertEquals("C", cache.get(k3))
        assertEquals("D", cache.get(k4))
    }

    @Test
    fun testGlyphCacheGetOrPutAndClear() {
        val cache = TerminalGlyphCache<String>(maxEntries = 4)
        val key = GlyphCacheKey('X'.code, 0xFF00FF00.toInt(), GlyphStyleFlags.BOLD)
        var createCount = 0

        val first = cache.getOrPut(key) {
            createCount++
            "glyph-X"
        }
        val second = cache.getOrPut(key) {
            createCount++
            "should-not-recompute"
        }

        assertEquals("glyph-X", first)
        assertEquals("glyph-X", second)
        assertEquals(1, createCount)
        assertEquals(1, cache.size)

        cache.clear()
        assertEquals(0, cache.size)
        assertNull(cache.get(key))
    }

    @Test
    fun testGlyphCachePrimitiveL1ConsistencyAndEviction() {
        val cache = TerminalGlyphCache<String>(maxEntries = 2)
        val color = 0xFF112233.toInt()
        cache.put('A'.code, color, 0, "A")
        cache.put('B'.code, color, 0, "B")
        // Read 'A' via L1 fast-path; note L1 hits stay consistent until evicted from L2
        assertEquals("A", cache.get('A'.code, color, 0))
        // Insert 'C': evicts 'B' (or 'A' depending on L1 promotion; L2 eviction clears evicted L1 slot!)
        cache.put('C'.code, color, 0, "C")
        assertEquals(2, cache.size)
        assertEquals("C", cache.get('C'.code, color, 0))

        // Force 'A' eviction by putting 2 new keys without touching 'A'
        cache.put('D'.code, color, 0, "D")
        cache.put('E'.code, color, 0, "E")
        assertNull(cache.get('A'.code, color, 0))
        assertNull(cache.get('B'.code, color, 0))

        cache.clear()
        assertEquals(0, cache.size)
        assertNull(cache.get('D'.code, color, 0))
        assertNull(cache.get('E'.code, color, 0))
    }

    @Test
    fun testStyleCacheGetOrPutEvictionAndNegativeColorArgbPacking() {
        val cache = TerminalStyleCache<String>(maxEntries = 2)
        val negativeArgb = 0xFF123456.toInt() // negative 32-bit signed Int
        assertTrue(negativeArgb < 0)

        val keyLow = cache.styleKey(negativeArgb, GlyphStyleFlags.BOLD)
        val keyHigh = cache.styleKey(negativeArgb, GlyphStyleFlags.ITALIC)
        val keyPositive = cache.styleKey(0x00123456, GlyphStyleFlags.BOLD)
        assertNotEquals(keyLow, keyHigh)
        assertNotEquals(keyLow, keyPositive)
        // Lower 32 bits must preserve flags without sign extension from colorArgb
        assertEquals(GlyphStyleFlags.BOLD.toLong(), keyLow and 0xFFFFFFFFL)
        assertEquals(negativeArgb, (keyLow ushr 32).toInt())

        var creations = 0
        assertEquals(
            "bold",
            cache.getOrPut(negativeArgb, GlyphStyleFlags.BOLD) {
                creations++
                "bold"
            },
        )
        assertEquals(
            "bold",
            cache.getOrPut(negativeArgb, GlyphStyleFlags.BOLD) {
                creations++
                "unused"
            },
        )
        assertEquals(1, creations)

        assertEquals(
            "italic",
            cache.getOrPut(negativeArgb, GlyphStyleFlags.ITALIC) {
                creations++
                "italic"
            },
        )
        // Touch BOLD so ITALIC becomes LRU
        assertEquals("bold", cache.get(negativeArgb, GlyphStyleFlags.BOLD))

        // Adding a 3rd entry evicts ITALIC
        cache.put(0x00123456, GlyphStyleFlags.STRIKETHROUGH, "strike")
        assertEquals(2, cache.size)
        assertNull(cache.get(negativeArgb, GlyphStyleFlags.ITALIC))
        assertEquals("bold", cache.get(negativeArgb, GlyphStyleFlags.BOLD))
        assertEquals("strike", cache.get(0x00123456, GlyphStyleFlags.STRIKETHROUGH))

        cache.clear()
        assertEquals(0, cache.size)
    }

    @Test
    fun testGlyphStyleFlagsEncodeAndResolveTextDecoration() {
        assertEquals(
            0,
            GlyphStyleFlags.encode(
                bold = false,
                italic = false,
                underlineSingleDefault = false,
                strikethrough = false,
            ),
        )
        assertEquals(
            GlyphStyleFlags.BOLD or GlyphStyleFlags.ITALIC or
                GlyphStyleFlags.UNDERLINE_SINGLE_DEFAULT or GlyphStyleFlags.STRIKETHROUGH,
            GlyphStyleFlags.encode(
                bold = true,
                italic = true,
                underlineSingleDefault = true,
                strikethrough = true,
            ),
        )
        assertEquals(
            GlyphStyleFlags.BOLD or GlyphStyleFlags.STRIKETHROUGH,
            GlyphStyleFlags.encode(
                bold = true,
                italic = false,
                underlineSingleDefault = false,
                strikethrough = true,
            ),
        )

        assertNull(resolveTextDecoration(underlineSingleDefault = false, strikethrough = false))
        assertEquals(
            TextDecoration.Underline,
            resolveTextDecoration(underlineSingleDefault = true, strikethrough = false),
        )
        assertEquals(
            TextDecoration.LineThrough,
            resolveTextDecoration(underlineSingleDefault = false, strikethrough = true),
        )

        val both = resolveTextDecoration(underlineSingleDefault = true, strikethrough = true)
        assertNotNull(both)
        assertTrue(both.contains(TextDecoration.Underline))
        assertTrue(both.contains(TextDecoration.LineThrough))
        assertSame(both, resolveTextDecoration(underlineSingleDefault = true, strikethrough = true))
    }

    @Test
    fun testIsVectorGlyphAndDecodeBrailleDotMask() {
        assertTrue(isVectorGlyph(0x2500))
        assertTrue(isVectorGlyph(0x257F))
        assertTrue(isVectorGlyph(0x2580))
        assertTrue(isVectorGlyph(0x259F))
        assertTrue(isVectorGlyph(0x2800))
        assertTrue(isVectorGlyph(0x28FF))
        assertTrue(isVectorGlyph(0xE0B0))
        assertTrue(isVectorGlyph(0xE0B3))

        assertFalse(isVectorGlyph('A'.code))
        assertFalse(isVectorGlyph(0x24FF))
        assertFalse(isVectorGlyph(0x25A0))
        assertFalse(isVectorGlyph(0x27FF))
        assertFalse(isVectorGlyph(0x2900))
        assertFalse(isVectorGlyph(0xE0AF))
        assertFalse(isVectorGlyph(0xE0B4))

        assertEquals(0, decodeBrailleDotMask('A'))
        assertEquals(0, decodeBrailleDotMask('\u27FF'))
        assertEquals(0, decodeBrailleDotMask('\u2900'))
        assertEquals(0, decodeBrailleDotMask('\u2800'))
        assertEquals(0x01, decodeBrailleDotMask('\u2801'))
        assertEquals(0xC0, decodeBrailleDotMask('\u28C0'))
        assertEquals(0xFF, decodeBrailleDotMask('\u28FF'))
    }

    @Test
    fun testClusterCacheGetPutAndGetOrPut() {
        val cache = TerminalGlyphCache<String>(maxEntries = 4, maxClusterEntries = 4)
        val white = 0xFFFFFFFF.toInt()
        val green = 0xFF00FF00.toInt()

        assertEquals(0, cache.clusterSize)
        cache.put('A'.code, white, 0, "single-A")
        assertEquals(0, cache.clusterSize)

        cache.putCluster("e\u0301", white, 0, "accented-e")
        assertEquals(1, cache.clusterSize)
        assertEquals("accented-e", cache.getCluster("e\u0301", white, 0))
        assertNull(cache.getCluster("e\u0301", green, 0))
        assertNull(cache.getCluster("e\u0301", white, GlyphStyleFlags.BOLD))

        var creations = 0
        val first = cache.getOrPutCluster("\uD83D\uDC68\u200D\uD83D\uDC69", green, GlyphStyleFlags.BOLD) {
            creations++
            "couple"
        }
        val second = cache.getOrPutCluster("\uD83D\uDC68\u200D\uD83D\uDC69", green, GlyphStyleFlags.BOLD) {
            creations++
            "should-not-recompute"
        }

        assertEquals("couple", first)
        assertEquals("couple", second)
        assertEquals(1, creations)
        assertEquals(2, cache.clusterSize)
    }

    @Test
    fun testClusterCacheLruPromotionAndEviction() {
        val cache = TerminalGlyphCache<String>(maxEntries = 4, maxClusterEntries = 3)
        val color = 0xFFFFFFFF.toInt()

        cache.putCluster("e\u0301", color, 0, "c1")
        cache.putCluster("a\u0308", color, 0, "c2")
        cache.putCluster("o\u0302", color, 0, "c3")
        assertEquals(3, cache.clusterSize)

        // Promote c1 to MRU; c2 becomes LRU
        assertEquals("c1", cache.getCluster("e\u0301", color, 0))

        // Adding c4 should evict c2
        cache.putCluster("u\u0300", color, 0, "c4")
        assertEquals(3, cache.clusterSize)
        assertNull(cache.getCluster("a\u0308", color, 0))
        assertEquals("c1", cache.getCluster("e\u0301", color, 0))
        assertEquals("c3", cache.getCluster("o\u0302", color, 0))
        assertEquals("c4", cache.getCluster("u\u0300", color, 0))
    }

    @Test
    fun testClusterCacheMruFastPathConsistencyAndClear() {
        val color = 0xFF112233.toInt()
        val singleCapCache = TerminalGlyphCache<String>(maxEntries = 2, maxClusterEntries = 1)
        singleCapCache.putCluster("e\u0301", color, 0, "c1")
        assertEquals("c1", singleCapCache.getCluster("e\u0301", color, 0))
        singleCapCache.putCluster("a\u0301", color, 0, "c2")
        assertEquals(1, singleCapCache.clusterSize)
        assertNull(singleCapCache.getCluster("e\u0301", color, 0))
        assertEquals("c2", singleCapCache.getCluster("a\u0301", color, 0))

        val cache = TerminalGlyphCache<String>(maxEntries = 2, maxClusterEntries = 2)
        cache.putCluster("e\u0301", color, 0, "c1")
        assertEquals("c1", cache.getCluster("e\u0301", color, 0))
        cache.putCluster("a\u0301", color, 0, "c2")
        cache.putCluster("o\u0301", color, 0, "c3")
        assertEquals(2, cache.clusterSize)
        assertNull(cache.getCluster("e\u0301", color, 0))
        assertEquals("c2", cache.getCluster("a\u0301", color, 0))
        assertEquals("c3", cache.getCluster("o\u0301", color, 0))

        cache.clear()
        assertEquals(0, cache.clusterSize)
        assertNull(cache.getCluster("a\u0301", color, 0))
        assertNull(cache.getCluster("o\u0301", color, 0))

        assertFailsWith<IllegalArgumentException> {
            TerminalGlyphCache<String>(maxEntries = 4, maxClusterEntries = 0)
        }
    }
}
