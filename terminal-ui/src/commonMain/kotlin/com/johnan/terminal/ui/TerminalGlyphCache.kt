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
        private const val FAST_MASK = 2047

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

    private val map = LinkedHashMap<Long, T>(64)
    private val fastKeys = LongArray(FAST_MASK + 1)
    private val fastValues = arrayOfNulls<Any?>(FAST_MASK + 1)
    private var mruKey: Long = 0L
    private var mruValue: T? = null
    private var clusterMap: LinkedHashMap<ClusterGlyphKey, T>? = null
    private var mruClusterText: String? = null
    private var mruClusterColor: Int = 0
    private var mruClusterStyle: Int = 0
    private var mruClusterValue: T? = null

    init {
        require(maxEntries > 0)
        require(maxClusterEntries > 0)
    }

    val size: Int
        get() = map.size

    val clusterSize: Int
        get() = clusterMap?.size ?: 0

    private fun fastSlot(packed: Long): Int =
        ((packed xor (packed ushr 32)).toInt() * 0x9E3779B9.toInt() ushr 21) and FAST_MASK

    fun get(
        codepoint: Int,
        colorArgb: Int,
        styleFlags: Int,
    ): T? {
        val packed = packKey(codepoint, colorArgb, styleFlags)
        if (packed == mruKey) {
            return mruValue
        }
        val slot = fastSlot(packed)
        if (fastKeys[slot] == packed) {
            @Suppress("UNCHECKED_CAST")
            val cached = fastValues[slot] as T?
            if (cached != null) {
                map.remove(packed)
                map[packed] = cached
                mruKey = packed
                mruValue = cached
                return cached
            }
        }
        val value = map.remove(packed) ?: return null
        map[packed] = value
        fastKeys[slot] = packed
        fastValues[slot] = value
        mruKey = packed
        mruValue = value
        return value
    }

    fun get(key: GlyphCacheKey): T? = get(key.codepoint, key.colorArgb, key.styleFlags)

    fun put(
        codepoint: Int,
        colorArgb: Int,
        styleFlags: Int,
        value: T,
    ) {
        val packed = packKey(codepoint, colorArgb, styleFlags)
        if (map.containsKey(packed)) {
            map.remove(packed)
        } else {
            while (map.size >= maxEntries) {
                val evictedKey = map.keys.first()
                map.remove(evictedKey)
                val evictSlot = fastSlot(evictedKey)
                if (fastKeys[evictSlot] == evictedKey) {
                    fastKeys[evictSlot] = 0L
                    fastValues[evictSlot] = null
                }
                if (mruKey == evictedKey) {
                    mruKey = 0L
                    mruValue = null
                }
            }
        }
        map[packed] = value
        val slot = fastSlot(packed)
        fastKeys[slot] = packed
        fastValues[slot] = value
        mruKey = packed
        mruValue = value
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
    ): T? {
        if (mruClusterColor == colorArgb &&
            mruClusterStyle == styleFlags &&
            mruClusterText == cluster
        ) {
            return mruClusterValue
        }
        val clusters = clusterMap ?: return null
        val key = ClusterGlyphKey(cluster, colorArgb, styleFlags)
        val value = clusters.remove(key) ?: return null
        clusters[key] = value
        mruClusterText = cluster
        mruClusterColor = colorArgb
        mruClusterStyle = styleFlags
        mruClusterValue = value
        return value
    }

    fun putCluster(
        cluster: String,
        colorArgb: Int,
        styleFlags: Int,
        value: T,
    ) {
        val clusters = clusterMap ?: LinkedHashMap<ClusterGlyphKey, T>(16).also { clusterMap = it }
        val key = ClusterGlyphKey(cluster, colorArgb, styleFlags)
        if (clusters.containsKey(key)) {
            clusters.remove(key)
        } else {
            while (clusters.size >= maxClusterEntries) {
                val evictedKey = clusters.keys.first()
                clusters.remove(evictedKey)
                if (mruClusterColor == evictedKey.colorArgb &&
                    mruClusterStyle == evictedKey.styleFlags &&
                    mruClusterText == evictedKey.cluster
                ) {
                    mruClusterText = null
                    mruClusterColor = 0
                    mruClusterStyle = 0
                    mruClusterValue = null
                }
            }
        }
        clusters[key] = value
        mruClusterText = cluster
        mruClusterColor = colorArgb
        mruClusterStyle = styleFlags
        mruClusterValue = value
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
        map.clear()
        fastKeys.fill(0L)
        fastValues.fill(null)
        mruKey = 0L
        mruValue = null
        clusterMap?.clear()
        clusterMap = null
        mruClusterText = null
        mruClusterColor = 0
        mruClusterStyle = 0
        mruClusterValue = null
    }
}

internal class TerminalStyleCache<T>(
    val maxEntries: Int = DEFAULT_CAPACITY,
) {
    companion object {
        const val DEFAULT_CAPACITY = 256
    }

    private val map = LinkedHashMap<Long, T>(32)
    private var lastKey: Long = 0L
    private var hasLast: Boolean = false
    private var lastValue: T? = null

    init {
        require(maxEntries > 0)
    }

    val size: Int
        get() = map.size

    fun styleKey(
        colorArgb: Int,
        styleFlags: Int,
    ): Long = (colorArgb.toLong() shl 32) or (styleFlags.toLong() and 0xFFFFFFFFL)

    fun get(
        colorArgb: Int,
        styleFlags: Int,
    ): T? {
        val key = styleKey(colorArgb, styleFlags)
        if (hasLast && lastKey == key) {
            return lastValue
        }
        val value = map.remove(key) ?: return null
        map[key] = value
        lastKey = key
        lastValue = value
        hasLast = true
        return value
    }

    fun put(
        colorArgb: Int,
        styleFlags: Int,
        value: T,
    ) {
        val key = styleKey(colorArgb, styleFlags)
        if (map.containsKey(key)) {
            map.remove(key)
        } else {
            while (map.size >= maxEntries) {
                val evictedKey = map.keys.first()
                map.remove(evictedKey)
                if (hasLast && lastKey == evictedKey) {
                    hasLast = false
                    lastValue = null
                }
            }
        }
        map[key] = value
        lastKey = key
        lastValue = value
        hasLast = true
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
        map.clear()
        hasLast = false
        lastValue = null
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
