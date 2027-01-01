package com.johnan.terminal.ui

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TerminalGlyphCacheStressTest {
    private class ReferenceLru<K, V>(
        private val capacity: Int,
    ) {
        private val map = LinkedHashMap<K, V>()

        val size: Int
            get() = map.size

        fun get(key: K): V? {
            val value = map.remove(key) ?: return null
            map[key] = value
            return value
        }

        fun put(
            key: K,
            value: V,
        ) {
            if (map.containsKey(key)) {
                map.remove(key)
            } else if (map.size >= capacity) {
                val oldest = map.keys.first()
                map.remove(oldest)
            }
            map[key] = value
        }

        fun clear() {
            map.clear()
        }

        fun entries(): List<Pair<K, V>> = map.entries.map { it.key to it.value }
    }

    private val testCapacities = intArrayOf(1, 2, 3, 16, 64)

    @Test
    fun testGlyphCacheDifferentialFuzzAcrossCapacities() {
        val colors = intArrayOf(
            0,
            0x00112233,
            0xFF000000.toInt(),
            0xFFFFFFFF.toInt(),
            0xFF123456.toInt(),
            Int.MIN_VALUE,
            Int.MAX_VALUE,
            -1,
        )
        val styles = intArrayOf(0, 1, 2, 4, 8, 15, 0x3FF)

        for (capacity in testCapacities) {
            val cache = TerminalGlyphCache<String>(maxEntries = capacity, maxClusterEntries = capacity)
            val reference = ReferenceLru<GlyphCacheKey, String>(capacity)
            val rng = Random(42_000L + capacity)
            val keyDomain = capacity * 3 + 4
            val keyPool = Array(keyDomain) { i ->
                GlyphCacheKey(
                    codepoint = if (i == 0) 0 else ' '.code + (i % 96) + ((i / 96) * 0x100),
                    colorArgb = colors[i % colors.size],
                    styleFlags = styles[(i / 2) % styles.size],
                )
            }

            var valueSeq = 0
            for (op in 0 until 2_500) {
                val key = keyPool[rng.nextInt(keyPool.size)]
                when (rng.nextInt(100)) {
                    in 0..34 -> {
                        val expected = reference.get(key)
                        val actual = cache.get(key.codepoint, key.colorArgb, key.styleFlags)
                        assertEquals(expected, actual, "get mismatch cap=$capacity op=$op key=$key")
                    }

                    in 35..64 -> {
                        val value = "v-${valueSeq++}"
                        reference.put(key, value)
                        cache.put(key.codepoint, key.colorArgb, key.styleFlags, value)
                    }

                    in 65..89 -> {
                        var refCreated = false
                        val expected = reference.get(key) ?: "g-${valueSeq++}".also {
                            refCreated = true
                            reference.put(key, it)
                        }
                        var cacheCreated = false
                        val actual = cache.getOrPut(key.codepoint, key.colorArgb, key.styleFlags) {
                            cacheCreated = true
                            expected
                        }
                        assertEquals(refCreated, cacheCreated, "getOrPut hit/miss mismatch cap=$capacity op=$op")
                        assertEquals(expected, actual, "getOrPut value mismatch cap=$capacity op=$op")
                    }

                    in 90..96 -> {
                        val existing = reference.entries().randomOrNull(rng)?.first ?: key
                        val updated = "ow-${valueSeq++}"
                        reference.put(existing, updated)
                        cache.put(existing, updated)
                    }

                    else -> {
                        reference.clear()
                        cache.clear()
                    }
                }
                assertEquals(reference.size, cache.size, "size mismatch cap=$capacity op=$op")
            }

            for ((key, expected) in reference.entries()) {
                assertEquals(expected, cache.get(key), "final mismatch cap=$capacity key=$key")
            }
            assertEquals(reference.size, cache.size)
        }
    }

    @Test
    fun testClusterCacheDifferentialFuzzAcrossCapacities() {
        val clusterPool = arrayOf(
            "e\u0301",
            "a\u0308",
            "o\u0302",
            "u\u0300",
            "\uD83D\uDC68\u200D\uD83D\uDC69",
            "\uD83D\uDC4B\uD83C\uDFFD",
            "Aa",
            "BB",
            "AaAa",
            "BBBB",
            "AaBB",
            "BBAa",
        )
        val colors = intArrayOf(0, 0xFF000000.toInt(), 0xFFFFFFFF.toInt(), 0xFF00FF00.toInt(), -123456)
        val styles = intArrayOf(0, GlyphStyleFlags.BOLD, GlyphStyleFlags.ITALIC, GlyphStyleFlags.STRIKETHROUGH)

        for (capacity in testCapacities) {
            val cache = TerminalGlyphCache<String>(maxEntries = 4, maxClusterEntries = capacity)
            val reference = ReferenceLru<ClusterGlyphKey, String>(capacity)
            val rng = Random(1337_000L + capacity)
            val keyDomain = capacity * 3 + 4
            val keyPool = Array(keyDomain) { i ->
                ClusterGlyphKey(
                    cluster = clusterPool[i % clusterPool.size],
                    colorArgb = colors[(i / 3) % colors.size],
                    styleFlags = styles[(i / 5) % styles.size],
                )
            }

            var valueSeq = 0
            for (op in 0 until 2_500) {
                val key = keyPool[rng.nextInt(keyPool.size)]
                when (rng.nextInt(100)) {
                    in 0..34 -> {
                        val expected = reference.get(key)
                        val actual = cache.getCluster(key.cluster, key.colorArgb, key.styleFlags)
                        assertEquals(expected, actual, "cluster get mismatch cap=$capacity op=$op key=$key")
                    }

                    in 35..64 -> {
                        val value = "cv-${valueSeq++}"
                        reference.put(key, value)
                        cache.putCluster(key.cluster, key.colorArgb, key.styleFlags, value)
                    }

                    in 65..89 -> {
                        var refCreated = false
                        val expected = reference.get(key) ?: "cg-${valueSeq++}".also {
                            refCreated = true
                            reference.put(key, it)
                        }
                        var cacheCreated = false
                        val actual = cache.getOrPutCluster(key.cluster, key.colorArgb, key.styleFlags) {
                            cacheCreated = true
                            expected
                        }
                        assertEquals(refCreated, cacheCreated, "cluster getOrPut mismatch cap=$capacity op=$op")
                        assertEquals(expected, actual, "cluster getOrPut value mismatch cap=$capacity op=$op")
                    }

                    in 90..96 -> {
                        val existing = reference.entries().randomOrNull(rng)?.first ?: key
                        val updated = "cow-${valueSeq++}"
                        reference.put(existing, updated)
                        cache.putCluster(existing.cluster, existing.colorArgb, existing.styleFlags, updated)
                    }

                    else -> {
                        reference.clear()
                        cache.clear()
                    }
                }
                assertEquals(reference.size, cache.clusterSize, "clusterSize mismatch cap=$capacity op=$op")
            }

            for ((key, expected) in reference.entries()) {
                assertEquals(expected, cache.getCluster(key.cluster, key.colorArgb, key.styleFlags))
            }
            assertEquals(reference.size, cache.clusterSize)
        }
    }

    @Test
    fun testStyleCacheDifferentialFuzzAcrossCapacities() {
        val colors = intArrayOf(
            0,
            1,
            -1,
            0x00123456,
            0xFF123456.toInt(),
            0xFF000000.toInt(),
            0xFFFFFFFF.toInt(),
            Int.MIN_VALUE,
            Int.MAX_VALUE,
        )
        val styles = intArrayOf(0, 1, 2, 3, 4, 8, 15, -1, Int.MIN_VALUE, Int.MAX_VALUE)

        for (capacity in testCapacities) {
            val cache = TerminalStyleCache<String>(maxEntries = capacity)
            val reference = ReferenceLru<Long, String>(capacity)
            val rng = Random(9001_000L + capacity)
            val keyDomain = capacity * 3 + 4
            val colorPool = IntArray(keyDomain) { i ->
                if (i == 0) 0 else colors[i % colors.size] + (i / colors.size) * 17
            }
            val stylePool = IntArray(keyDomain) { i ->
                if (i == 0) 0 else styles[i % styles.size]
            }

            var valueSeq = 0
            for (op in 0 until 2_500) {
                val idx = rng.nextInt(keyDomain)
                val color = colorPool[idx]
                val style = stylePool[idx]
                val packed = cache.styleKey(color, style)
                when (rng.nextInt(100)) {
                    in 0..34 -> {
                        assertEquals(
                            reference.get(packed),
                            cache.get(color, style),
                            "style get mismatch cap=$capacity op=$op",
                        )
                    }

                    in 35..64 -> {
                        val value = "sv-${valueSeq++}"
                        reference.put(packed, value)
                        cache.put(color, style, value)
                    }

                    in 65..89 -> {
                        var refCreated = false
                        val expected = reference.get(packed) ?: "sg-${valueSeq++}".also {
                            refCreated = true
                            reference.put(packed, it)
                        }
                        var cacheCreated = false
                        val actual = cache.getOrPut(color, style) {
                            cacheCreated = true
                            expected
                        }
                        assertEquals(refCreated, cacheCreated, "style getOrPut mismatch cap=$capacity op=$op")
                        assertEquals(expected, actual, "style getOrPut value mismatch cap=$capacity op=$op")
                    }

                    in 90..96 -> {
                        val updated = "sow-${valueSeq++}"
                        reference.put(packed, updated)
                        cache.put(color, style, updated)
                    }

                    else -> {
                        reference.clear()
                        cache.clear()
                    }
                }
                assertEquals(reference.size, cache.size, "style size mismatch cap=$capacity op=$op")
            }

            for (i in 0 until keyDomain) {
                val color = colorPool[i]
                val style = stylePool[i]
                val packed = cache.styleKey(color, style)
                assertEquals(reference.get(packed), cache.get(color, style))
            }
            assertEquals(reference.size, cache.size)
        }
    }

    @Test
    fun testStyleCacheZeroKeyAndNegativeColorArgb() {
        val single = TerminalStyleCache<String>(maxEntries = 1)
        assertEquals(0L, single.styleKey(0, 0))
        assertNull(single.get(0, 0))

        single.put(0, 0, "zero-style")
        assertEquals(1, single.size)
        assertEquals("zero-style", single.get(0, 0))

        single.put(0, 0, "zero-style-updated")
        assertEquals(1, single.size)
        assertEquals("zero-style-updated", single.get(0, 0))

        single.put(Int.MIN_VALUE, 0, "min-color")
        assertNull(single.get(0, 0))
        assertEquals("min-color", single.get(Int.MIN_VALUE, 0))

        val cache = TerminalStyleCache<String>(maxEntries = 3)
        cache.put(0, 0, "zero")
        cache.put(0xFF000000.toInt(), 0, "opaque-black")
        cache.put(-1, -1, "all-ones")
        assertEquals(3, cache.size)

        // Promote zero key (non-MRU) so opaque-black becomes LRU
        assertEquals("zero", cache.get(0, 0))
        cache.put(Int.MIN_VALUE, Int.MAX_VALUE, "extreme")

        assertNull(cache.get(0xFF000000.toInt(), 0))
        assertEquals("zero", cache.get(0, 0))
        assertEquals("all-ones", cache.get(-1, -1))
        assertEquals("extreme", cache.get(Int.MIN_VALUE, Int.MAX_VALUE))

        cache.clear()
        assertEquals(0, cache.size)
        assertNull(cache.get(0, 0))
        assertEquals("reborn", cache.getOrPut(0, 0) { "reborn" })
        assertEquals("reborn", cache.get(0, 0))
    }

    @Test
    fun testGlyphCacheBackwardShiftDeletionPreservesWrapAroundProbeChains() {
        val capacity = 16
        val tableMask = 31 // tableSize = nextPowerOfTwo(maxOf(16, 16 * 2)) = 32
        val color = 0xFF000000.toInt()
        val cache = TerminalGlyphCache<String>(maxEntries = capacity)
        val reference = ReferenceLru<Int, String>(capacity)

        // Match mixLong used in PrimitiveLongLruCache to force long wrap-around probe chains
        fun slotOf(codepoint: Int): Int {
            val key = TerminalGlyphCache.packKey(codepoint, color, 0)
            val h = (key xor (key ushr 32)).toInt() * 0x9E3779B9.toInt()
            return (h xor (h ushr 16)) and tableMask
        }

        val slot31Keys = mutableListOf<Int>()
        val slot0Keys = mutableListOf<Int>()
        val slot1Keys = mutableListOf<Int>()
        var cp = 1
        while (slot31Keys.size < 16 || slot0Keys.size < 8 || slot1Keys.size < 8) {
            when (slotOf(cp)) {
                31 -> if (slot31Keys.size < 16) slot31Keys.add(cp)
                0 -> if (slot0Keys.size < 8) slot0Keys.add(cp)
                1 -> if (slot1Keys.size < 8) slot1Keys.add(cp)
            }
            cp++
        }
        assertTrue(slot31Keys.size == 16)

        // Interleave slot 31, slot 0, and slot 1 keys so entries wrap across index 31 -> 0 -> 1..15
        val initial = buildList {
            addAll(slot31Keys.take(8))
            addAll(slot0Keys.take(4))
            addAll(slot1Keys.take(4))
        }
        for ((i, codepoint) in initial.withIndex()) {
            cache.put(codepoint, color, 0, "init-$i")
            reference.put(codepoint, "init-$i")
        }
        assertEquals(capacity, cache.size)

        // Evict every initial key using more colliding keys at slot 31, 0, and 1
        val replacements = buildList {
            addAll(slot31Keys.drop(8))
            addAll(slot0Keys.drop(4))
            addAll(slot1Keys.drop(4))
        }
        for ((i, codepoint) in replacements.withIndex()) {
            // Also promote a mid-chain entry to scramble eviction order vs table position
            if (i % 3 == 0) {
                val promo = initial[(i * 5) % initial.size]
                assertEquals(reference.get(promo), cache.get(promo, color, 0))
            }
            cache.put(codepoint, color, 0, "repl-$i")
            reference.put(codepoint, "repl-$i")

            // Every surviving key must remain reachable after backward-shift deletion
            for ((survivingKey, expected) in reference.entries()) {
                assertEquals(expected, cache.get(survivingKey, color, 0))
                assertEquals(expected, reference.get(survivingKey))
            }
        }
    }

    @Test
    fun testClusterCacheIdenticalStringsDifferentColorStyleAndCollisions() {
        val capacity = 16
        val tableMask = 31 // tableSize = 32
        val cache = TerminalGlyphCache<String>(maxEntries = 4, maxClusterEntries = capacity)
        val reference = ReferenceLru<ClusterGlyphKey, String>(capacity)

        fun slotOf(
            cluster: String,
            colorArgb: Int,
            styleFlags: Int,
        ): Int {
            val raw = (cluster.hashCode() * 31 + colorArgb) * 31 + styleFlags
            return ((raw xor (raw ushr 16)) * 0x45d9f3b) and tableMask
        }

        // First verify identical cluster text under distinct colors/styles evicts independently
        val distinctCache = TerminalGlyphCache<String>(maxEntries = 4, maxClusterEntries = 3)
        val baseCluster = "e\u0301"
        val k0 = ClusterGlyphKey(baseCluster, 0xFF000001.toInt(), 0)
        val k1 = ClusterGlyphKey(baseCluster, 0xFF000002.toInt(), 0)
        val k2 = ClusterGlyphKey(baseCluster, 0xFF000001.toInt(), GlyphStyleFlags.BOLD)
        val k3 = ClusterGlyphKey(baseCluster, 0xFF000001.toInt(), GlyphStyleFlags.ITALIC)
        distinctCache.putCluster(k0.cluster, k0.colorArgb, k0.styleFlags, "d0")
        distinctCache.putCluster(k1.cluster, k1.colorArgb, k1.styleFlags, "d1")
        distinctCache.putCluster(k2.cluster, k2.colorArgb, k2.styleFlags, "d2")
        assertEquals(3, distinctCache.clusterSize)
        assertEquals("d0", distinctCache.getCluster(k0.cluster, k0.colorArgb, k0.styleFlags))
        distinctCache.putCluster(k3.cluster, k3.colorArgb, k3.styleFlags, "d3")
        assertEquals(3, distinctCache.clusterSize)
        assertNull(distinctCache.getCluster(k1.cluster, k1.colorArgb, k1.styleFlags))
        assertEquals("d0", distinctCache.getCluster(k0.cluster, k0.colorArgb, k0.styleFlags))
        assertEquals("d2", distinctCache.getCluster(k2.cluster, k2.colorArgb, k2.styleFlags))
        assertEquals("d3", distinctCache.getCluster(k3.cluster, k3.colorArgb, k3.styleFlags))

        // Colliding String.hashCode() ("Aa" == "BB") forced into wrap-around slots 31 and 0
        val strings = arrayOf("e\u0301", "Aa", "BB")
        val slot31Keys = mutableListOf<ClusterGlyphKey>()
        val slot0Keys = mutableListOf<ClusterGlyphKey>()
        var color = 0xFF100000.toInt()
        while (slot31Keys.size < 20 || slot0Keys.size < 12) {
            for (s in strings) {
                for (style in 0..3) {
                    val slot = slotOf(s, color, style)
                    if (slot == 31 && slot31Keys.size < 20) {
                        slot31Keys.add(ClusterGlyphKey(s, color, style))
                    } else if (slot == 0 && slot0Keys.size < 12) {
                        slot0Keys.add(ClusterGlyphKey(s, color, style))
                    }
                }
            }
            color++
        }

        val sequence = slot31Keys + slot0Keys
        for ((i, key) in sequence.withIndex()) {
            cache.putCluster(key.cluster, key.colorArgb, key.styleFlags, "col-$i")
            reference.put(key, "col-$i")
            if (i >= capacity) {
                for ((surviving, expected) in reference.entries()) {
                    val actual = cache.getCluster(surviving.cluster, surviving.colorArgb, surviving.styleFlags)
                    assertEquals(expected, actual)
                    assertEquals(expected, reference.get(surviving))
                }
            }
        }
        assertEquals(capacity, cache.clusterSize)
    }

    @Test
    fun testGlyphCacheClusterLazinessAndClearIndependence() {
        val cache = TerminalGlyphCache<String>(maxEntries = 8, maxClusterEntries = 8)
        assertEquals(0, cache.size)
        assertEquals(0, cache.clusterSize)

        // Pure ASCII / single codepoint path leaves cluster cache unallocated
        for (cp in 'A'.code..'H'.code) {
            cache.put(cp, 0xFFFFFFFF.toInt(), 0, cp.toChar().toString())
        }
        assertEquals(8, cache.size)
        assertEquals(0, cache.clusterSize)
        assertNull(cache.getCluster("e\u0301", 0xFFFFFFFF.toInt(), 0))
        assertEquals(0, cache.clusterSize)

        // Clearing resets both caches cleanly and allows fresh population
        cache.putCluster("e\u0301", 0xFFFFFFFF.toInt(), 0, "accented")
        assertEquals(1, cache.clusterSize)
        cache.clear()
        assertEquals(0, cache.size)
        assertEquals(0, cache.clusterSize)
        assertNull(cache.get('A'.code, 0xFFFFFFFF.toInt(), 0))
        assertNull(cache.getCluster("e\u0301", 0xFFFFFFFF.toInt(), 0))

        cache.put('Z'.code, 0xFF00FF00.toInt(), GlyphStyleFlags.BOLD, "Z")
        cache.putCluster("a\u0308", 0xFF00FF00.toInt(), GlyphStyleFlags.ITALIC, "umlaut")
        assertEquals(1, cache.size)
        assertEquals(1, cache.clusterSize)
        assertEquals("Z", cache.get('Z'.code, 0xFF00FF00.toInt(), GlyphStyleFlags.BOLD))
        assertEquals("umlaut", cache.getCluster("a\u0308", 0xFF00FF00.toInt(), GlyphStyleFlags.ITALIC))
    }

    @Test
    fun testInvalidCapacitiesThrowIllegalArgumentException() {
        assertFailsWith<IllegalArgumentException> { TerminalGlyphCache<String>(maxEntries = -1) }
        assertFailsWith<IllegalArgumentException> { TerminalGlyphCache<String>(maxEntries = 0) }
        assertFailsWith<IllegalArgumentException> {
            TerminalGlyphCache<String>(maxEntries = 4, maxClusterEntries = -1)
        }
        assertFailsWith<IllegalArgumentException> { TerminalStyleCache<String>(maxEntries = -1) }
        assertFailsWith<IllegalArgumentException> { TerminalStyleCache<String>(maxEntries = 0) }
    }
}
