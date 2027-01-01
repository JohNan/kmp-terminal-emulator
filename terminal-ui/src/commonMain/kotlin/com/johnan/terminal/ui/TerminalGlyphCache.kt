package com.johnan.terminal.ui

import androidx.compose.ui.text.style.TextDecoration

internal data class GlyphCacheKey(
    val codepoint: Int,
    val colorArgb: Int,
    val styleFlags: Int,
)

internal data class ClusterGlyphKey(
    val cluster: String,
    val colorArgb: Int,
    val styleFlags: Int,
)

internal object GlyphStyleFlags {
    const val BOLD = 1 shl 0
    const val ITALIC = 1 shl 1
    const val UNDERLINE_SINGLE_DEFAULT = 1 shl 2
    const val STRIKETHROUGH = 1 shl 3

    fun encode(
        bold: Boolean,
        italic: Boolean,
        underlineSingleDefault: Boolean,
        strikethrough: Boolean,
    ): Int {
        var flags = 0
        if (bold) flags = flags or BOLD
        if (italic) flags = flags or ITALIC
        if (underlineSingleDefault) flags = flags or UNDERLINE_SINGLE_DEFAULT
        if (strikethrough) flags = flags or STRIKETHROUGH
        return flags
    }
}

internal class TerminalGlyphCache<T>(
    val maxEntries: Int = DEFAULT_CAPACITY,
    val maxClusterEntries: Int = DEFAULT_CLUSTER_CAPACITY,
) {
    companion object {
        const val DEFAULT_CAPACITY = 2048
        const val DEFAULT_CLUSTER_CAPACITY = 512
        private const val VALID_KEY_BIT = 1L shl 31

        fun packKey(
            codepoint: Int,
            colorArgb: Int,
            styleFlags: Int,
        ): Long =
            (colorArgb.toLong() shl 32) or
                VALID_KEY_BIT or
                ((styleFlags.toLong() and 0x3FFL) shl 21) or
                (codepoint.toLong() and 0x1FFFFFL)
    }

    init {
        require(maxEntries > 0)
        require(maxClusterEntries > 0)
    }

    private val glyphCache = PrimitiveLongLruCache<T>(maxEntries)
    private var clusterCache: PrimitiveClusterLruCache<T>? = null

    val size: Int
        get() = glyphCache.size

    val clusterSize: Int
        get() = clusterCache?.size ?: 0

    fun get(
        codepoint: Int,
        colorArgb: Int,
        styleFlags: Int,
    ): T? = glyphCache.get(packKey(codepoint, colorArgb, styleFlags))

    fun get(key: GlyphCacheKey): T? = get(key.codepoint, key.colorArgb, key.styleFlags)

    fun put(
        codepoint: Int,
        colorArgb: Int,
        styleFlags: Int,
        value: T,
    ) {
        glyphCache.put(packKey(codepoint, colorArgb, styleFlags), value)
    }

    fun put(
        key: GlyphCacheKey,
        value: T,
    ) = put(key.codepoint, key.colorArgb, key.styleFlags, value)

    inline fun getOrPut(
        codepoint: Int,
        colorArgb: Int,
        styleFlags: Int,
        create: () -> T,
    ): T {
        val existing = get(codepoint, colorArgb, styleFlags)
        if (existing != null) return existing
        val created = create()
        put(codepoint, colorArgb, styleFlags, created)
        return created
    }

    inline fun getOrPut(
        key: GlyphCacheKey,
        create: () -> T,
    ): T = getOrPut(key.codepoint, key.colorArgb, key.styleFlags, create)

    fun getCluster(
        cluster: String,
        colorArgb: Int,
        styleFlags: Int,
    ): T? = clusterCache?.get(cluster, colorArgb, styleFlags)

    fun putCluster(
        cluster: String,
        colorArgb: Int,
        styleFlags: Int,
        value: T,
    ) {
        val cache = clusterCache
            ?: PrimitiveClusterLruCache<T>(maxClusterEntries).also { clusterCache = it }
        cache.put(cluster, colorArgb, styleFlags, value)
    }

    inline fun getOrPutCluster(
        cluster: String,
        colorArgb: Int,
        styleFlags: Int,
        create: () -> T,
    ): T {
        val existing = getCluster(cluster, colorArgb, styleFlags)
        if (existing != null) return existing
        val created = create()
        putCluster(cluster, colorArgb, styleFlags, created)
        return created
    }

    fun clear() {
        glyphCache.clear()
        clusterCache?.clear()
        clusterCache = null
    }
}

internal class TerminalStyleCache<T>(
    val maxEntries: Int = DEFAULT_CAPACITY,
) {
    companion object {
        const val DEFAULT_CAPACITY = 256
    }

    init {
        require(maxEntries > 0)
    }

    private val cache = PrimitiveLongLruCache<T>(maxEntries)

    val size: Int
        get() = cache.size

    fun styleKey(
        colorArgb: Int,
        styleFlags: Int,
    ): Long = (colorArgb.toLong() shl 32) or (styleFlags.toLong() and 0xFFFFFFFFL)

    fun get(
        colorArgb: Int,
        styleFlags: Int,
    ): T? = cache.get(styleKey(colorArgb, styleFlags))

    fun put(
        colorArgb: Int,
        styleFlags: Int,
        value: T,
    ) {
        cache.put(styleKey(colorArgb, styleFlags), value)
    }

    inline fun getOrPut(
        colorArgb: Int,
        styleFlags: Int,
        create: () -> T,
    ): T {
        val existing = get(colorArgb, styleFlags)
        if (existing != null) return existing
        val created = create()
        put(colorArgb, styleFlags, created)
        return created
    }

    fun clear() {
        cache.clear()
    }
}

private fun tableSizeFor(capacity: Int): Int {
    val doubled = if (capacity >= 1 shl 29) 1 shl 30 else maxOf(16, capacity * 2)
    var v = doubled - 1
    v = v or (v ushr 1)
    v = v or (v ushr 2)
    v = v or (v ushr 4)
    v = v or (v ushr 8)
    v = v or (v ushr 16)
    return if (v < 0) 1 shl 30 else v + 1
}

private fun mixLong(key: Long): Int {
    val h = (key xor (key ushr 32)).toInt() * 0x9E3779B9.toInt()
    return h xor (h ushr 16)
}

private fun mixInt(hash: Int): Int = (hash xor (hash ushr 16)) * 0x45d9f3b

private class PrimitiveLongLruCache<T>(
    private val capacity: Int,
) {
    init {
        require(capacity > 0)
    }

    private val tableSize = tableSizeFor(capacity)
    private val tableMask = tableSize - 1
    private val table = IntArray(tableSize) { -1 }
    private val entryKeys = LongArray(capacity)
    private val entryValues = arrayOfNulls<Any?>(capacity)
    private val prev = IntArray(capacity) { -1 }
    private val next = IntArray(capacity) { -1 }
    private var head = -1 // LRU
    private var tail = -1 // MRU
    private var count = 0

    val size: Int
        get() = count

    @Suppress("UNCHECKED_CAST")
    fun get(key: Long): T? {
        val keys = entryKeys
        val mru = tail
        if (mru != -1 && keys[mru] == key) {
            return entryValues[mru] as T?
        }
        val tbl = table
        val mask = tableMask
        var slot = mixLong(key) and mask
        while (true) {
            val idx = tbl[slot]
            if (idx == -1) return null
            if (keys[idx] == key) {
                moveToTail(idx)
                return entryValues[idx] as T?
            }
            slot = (slot + 1) and mask
        }
    }

    fun put(
        key: Long,
        value: T,
    ) {
        val mru = tail
        if (mru != -1 && entryKeys[mru] == key) {
            entryValues[mru] = value
            return
        }
        var slot = mixLong(key) and tableMask
        while (true) {
            val idx = table[slot]
            if (idx == -1) break
            if (entryKeys[idx] == key) {
                entryValues[idx] = value
                moveToTail(idx)
                return
            }
            slot = (slot + 1) and tableMask
        }

        if (count < capacity) {
            val idx = count++
            entryKeys[idx] = key
            entryValues[idx] = value
            table[slot] = idx
            appendToTail(idx)
        } else {
            val idx = head
            removeEntryWithBackwardShift(entryKeys[idx], idx)
            entryKeys[idx] = key
            entryValues[idx] = value
            var insertSlot = mixLong(key) and tableMask
            while (table[insertSlot] != -1) {
                insertSlot = (insertSlot + 1) and tableMask
            }
            table[insertSlot] = idx
            moveToTail(idx)
        }
    }

    fun clear() {
        table.fill(-1)
        entryValues.fill(null)
        prev.fill(-1)
        next.fill(-1)
        head = -1
        tail = -1
        count = 0
    }

    private fun removeEntryWithBackwardShift(
        key: Long,
        targetIdx: Int,
    ) {
        var hole = mixLong(key) and tableMask
        while (table[hole] != targetIdx) {
            hole = (hole + 1) and tableMask
        }
        var probe = (hole + 1) and tableMask
        while (true) {
            val candidate = table[probe]
            if (candidate == -1) {
                table[hole] = -1
                return
            }
            val ideal = mixLong(entryKeys[candidate]) and tableMask
            val distToHole = (hole - ideal) and tableMask
            val distToProbe = (probe - ideal) and tableMask
            if (distToHole < distToProbe) {
                table[hole] = candidate
                hole = probe
            }
            probe = (probe + 1) and tableMask
        }
    }

    private fun appendToTail(idx: Int) {
        val oldTail = tail
        prev[idx] = oldTail
        next[idx] = -1
        if (oldTail != -1) {
            next[oldTail] = idx
        } else {
            head = idx
        }
        tail = idx
    }

    private fun moveToTail(idx: Int) {
        if (idx == tail) return
        val p = prev[idx]
        val n = next[idx]
        if (p != -1) {
            next[p] = n
        } else {
            head = n
        }
        prev[n] = p
        val oldTail = tail
        prev[idx] = oldTail
        next[idx] = -1
        next[oldTail] = idx
        tail = idx
    }
}

private class PrimitiveClusterLruCache<T>(
    private val capacity: Int,
) {
    init {
        require(capacity > 0)
    }

    private val tableSize = tableSizeFor(capacity)
    private val tableMask = tableSize - 1
    private val table = IntArray(tableSize) { -1 }
    private val entryTexts = arrayOfNulls<String>(capacity)
    private val entryColors = IntArray(capacity)
    private val entryStyles = IntArray(capacity)
    private val entryHashes = IntArray(capacity)
    private val entryValues = arrayOfNulls<Any?>(capacity)
    private val prev = IntArray(capacity) { -1 }
    private val next = IntArray(capacity) { -1 }
    private var head = -1 // LRU
    private var tail = -1 // MRU
    private var count = 0

    val size: Int
        get() = count

    private fun rawHash(
        cluster: String,
        colorArgb: Int,
        styleFlags: Int,
    ): Int = (cluster.hashCode() * 31 + colorArgb) * 31 + styleFlags

    @Suppress("UNCHECKED_CAST")
    fun get(
        cluster: String,
        colorArgb: Int,
        styleFlags: Int,
    ): T? {
        val colors = entryColors
        val styles = entryStyles
        val texts = entryTexts
        val mru = tail
        if (mru != -1 &&
            colors[mru] == colorArgb &&
            styles[mru] == styleFlags &&
            texts[mru] == cluster
        ) {
            return entryValues[mru] as T?
        }
        val tbl = table
        val mask = tableMask
        val hashes = entryHashes
        val hash = rawHash(cluster, colorArgb, styleFlags)
        var slot = mixInt(hash) and mask
        while (true) {
            val idx = tbl[slot]
            if (idx == -1) return null
            if (hashes[idx] == hash &&
                colors[idx] == colorArgb &&
                styles[idx] == styleFlags &&
                texts[idx] == cluster
            ) {
                moveToTail(idx)
                return entryValues[idx] as T?
            }
            slot = (slot + 1) and mask
        }
    }

    fun put(
        cluster: String,
        colorArgb: Int,
        styleFlags: Int,
        value: T,
    ) {
        val mru = tail
        if (mru != -1 &&
            entryColors[mru] == colorArgb &&
            entryStyles[mru] == styleFlags &&
            entryTexts[mru] == cluster
        ) {
            entryValues[mru] = value
            return
        }
        val hash = rawHash(cluster, colorArgb, styleFlags)
        var slot = mixInt(hash) and tableMask
        while (true) {
            val idx = table[slot]
            if (idx == -1) break
            if (entryHashes[idx] == hash &&
                entryColors[idx] == colorArgb &&
                entryStyles[idx] == styleFlags &&
                entryTexts[idx] == cluster
            ) {
                entryValues[idx] = value
                moveToTail(idx)
                return
            }
            slot = (slot + 1) and tableMask
        }

        if (count < capacity) {
            val idx = count++
            entryTexts[idx] = cluster
            entryColors[idx] = colorArgb
            entryStyles[idx] = styleFlags
            entryHashes[idx] = hash
            entryValues[idx] = value
            table[slot] = idx
            appendToTail(idx)
        } else {
            val idx = head
            removeEntryWithBackwardShift(entryHashes[idx], idx)
            entryTexts[idx] = cluster
            entryColors[idx] = colorArgb
            entryStyles[idx] = styleFlags
            entryHashes[idx] = hash
            entryValues[idx] = value
            var insertSlot = mixInt(hash) and tableMask
            while (table[insertSlot] != -1) {
                insertSlot = (insertSlot + 1) and tableMask
            }
            table[insertSlot] = idx
            moveToTail(idx)
        }
    }

    fun clear() {
        table.fill(-1)
        entryTexts.fill(null)
        entryValues.fill(null)
        prev.fill(-1)
        next.fill(-1)
        head = -1
        tail = -1
        count = 0
    }

    private fun removeEntryWithBackwardShift(
        hash: Int,
        targetIdx: Int,
    ) {
        var hole = mixInt(hash) and tableMask
        while (table[hole] != targetIdx) {
            hole = (hole + 1) and tableMask
        }
        var probe = (hole + 1) and tableMask
        while (true) {
            val candidate = table[probe]
            if (candidate == -1) {
                table[hole] = -1
                return
            }
            val ideal = mixInt(entryHashes[candidate]) and tableMask
            val distToHole = (hole - ideal) and tableMask
            val distToProbe = (probe - ideal) and tableMask
            if (distToHole < distToProbe) {
                table[hole] = candidate
                hole = probe
            }
            probe = (probe + 1) and tableMask
        }
    }

    private fun appendToTail(idx: Int) {
        val oldTail = tail
        prev[idx] = oldTail
        next[idx] = -1
        if (oldTail != -1) {
            next[oldTail] = idx
        } else {
            head = idx
        }
        tail = idx
    }

    private fun moveToTail(idx: Int) {
        if (idx == tail) return
        val p = prev[idx]
        val n = next[idx]
        if (p != -1) {
            next[p] = n
        } else {
            head = n
        }
        prev[n] = p
        val oldTail = tail
        prev[idx] = oldTail
        next[idx] = -1
        next[oldTail] = idx
        tail = idx
    }
}

private val DECORATION_UNDERLINE_AND_STRIKE =
    TextDecoration.combine(listOf(TextDecoration.Underline, TextDecoration.LineThrough))

internal fun resolveTextDecoration(
    underlineSingleDefault: Boolean,
    strikethrough: Boolean,
): TextDecoration? = when {
    underlineSingleDefault && strikethrough -> DECORATION_UNDERLINE_AND_STRIKE
    underlineSingleDefault -> TextDecoration.Underline
    strikethrough -> TextDecoration.LineThrough
    else -> null
}
