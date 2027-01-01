package com.johnan.terminal.core

/**
 * Optimized row wrapper tracking version and non-default cell count over compact Struct-of-Arrays (SoA)
 * primitive buffers with lazy sparse side-tables for uncommon cell metadata.
 */
internal class TerminalRow(
    val cols: Int
) {
    internal val codepoints: IntArray = IntArray(cols).apply { fill(' '.code) }
    internal val fgRaw: IntArray = IntArray(cols).apply { fill(TerminalColor.RAW_COLOR_DEFAULT) }
    internal val bgRaw: IntArray = IntArray(cols).apply { fill(TerminalColor.RAW_COLOR_DEFAULT) }
    internal val attrs: IntArray = IntArray(cols)

    internal var underlineColors: MutableMap<Int, Int>? = null
    internal var kittyPlaceholderInfos: MutableMap<Int, Int>? = null
    internal var hyperlinks: MutableMap<Int, String>? = null
    internal var extraClusters: MutableMap<Int, String>? = null

    var version: Long = 0
        private set

    var nonDefaultCells: Int = 0
        private set

    var isWrapped: Boolean = false
    var wrappedForWideChar: Boolean = false

    var cachedSnapshot: Array<TerminalCell>? = null
    var cachedSnapshotVersion: Long = -1

    fun isEmpty(): Boolean = nonDefaultCells == 0

    internal fun isCellDefault(index: Int): Boolean {
        if (codepoints[index] != ' '.code) return false
        if (fgRaw[index] != TerminalColor.RAW_COLOR_DEFAULT) return false
        if (bgRaw[index] != TerminalColor.RAW_COLOR_DEFAULT) return false
        if (attrs[index] != 0) return false
        if (underlineColors?.containsKey(index) == true) return false
        if (kittyPlaceholderInfos?.containsKey(index) == true) return false
        if (hyperlinks?.containsKey(index) == true) return false
        if (extraClusters?.containsKey(index) == true) return false
        return true
    }

    internal fun isWideSpacerAt(index: Int): Boolean = (attrs[index] and ATTR_WIDE_SPACER) != 0

    internal fun widthAt(index: Int): Int {
        val a = attrs[index]
        return when {
            (a and ATTR_WIDE_SPACER) != 0 -> 0
            (a and ATTR_WIDE_CHAR) != 0 -> 2
            else -> 1
        }
    }

    internal fun getKittyPlaceholderInfo(index: Int): Int = kittyPlaceholderInfos?.get(index) ?: 0

    internal fun setKittyPlaceholderInfo(index: Int, info: Int): Boolean {
        val prevInfo = kittyPlaceholderInfos?.get(index) ?: 0
        if (prevInfo == info) return false
        val oldIsDefault = isCellDefault(index)
        if (info == 0) {
            kittyPlaceholderInfos?.let { map ->
                map.remove(index)
                if (map.isEmpty()) kittyPlaceholderInfos = null
            }
        } else {
            val map = kittyPlaceholderInfos ?: HashMap<Int, Int>(4).also { kittyPlaceholderInfos = it }
            map[index] = info
        }
        val newIsDefault = isCellDefault(index)
        if (oldIsDefault != newIsDefault) {
            if (newIsDefault) nonDefaultCells-- else nonDefaultCells++
        }
        return true
    }

    internal fun getExtraCluster(index: Int): String? = extraClusters?.get(index)

    internal fun setExtraCluster(index: Int, extra: String?): Boolean {
        val normalized = extra?.takeIf { it.isNotEmpty() }
        val prev = extraClusters?.get(index)
        if (prev == normalized) return false
        val oldIsDefault = isCellDefault(index)
        if (normalized == null) {
            extraClusters?.let { map ->
                map.remove(index)
                if (map.isEmpty()) extraClusters = null
            }
        } else {
            val map = extraClusters ?: HashMap<Int, String>(4).also { extraClusters = it }
            map[index] = normalized
        }
        val newIsDefault = isCellDefault(index)
        if (oldIsDefault != newIsDefault) {
            if (newIsDefault) nonDefaultCells-- else nonDefaultCells++
        }
        return true
    }

    internal fun appendExtraCodepoint(index: Int, codepoint: Int): Boolean {
        val existingMap = extraClusters
        val existing = existingMap?.get(index)
        val existingLen = existing?.length ?: 0
        val needed = if (codepoint <= 0xFFFF) 1 else 2
        if (existingLen + needed > UnicodeWidth.MAX_EXTRA_CLUSTER_CHARS) {
            return false
        }
        val updated = if (existing == null && codepoint <= 0xFFFF) {
            codepoint.toChar().toString()
        } else {
            val sb = StringBuilder(existingLen + needed)
            if (existing != null) {
                sb.append(existing)
            }
            UnicodeWidth.appendCodepoint(sb, codepoint)
            sb.toString()
        }
        if (existing == null) {
            val oldIsDefault = isCellDefault(index)
            val map = existingMap ?: HashMap<Int, String>(4).also { extraClusters = it }
            map[index] = updated
            if (oldIsDefault) {
                nonDefaultCells++
            }
        } else {
            existingMap[index] = updated
        }
        return true
    }

    internal fun setWidthFlag(index: Int, wide: Boolean): Boolean {
        val oldAttrs = attrs[index]
        val newAttrs = if (wide) {
            (oldAttrs and ATTR_WIDE_SPACER.inv()) or ATTR_WIDE_CHAR
        } else {
            oldAttrs and ATTR_WIDE_CHAR.inv()
        }
        if (oldAttrs == newAttrs) return false
        val oldIsDefault = isCellDefault(index)
        attrs[index] = newAttrs
        val newIsDefault = isCellDefault(index)
        if (oldIsDefault != newIsDefault) {
            if (newIsDefault) nonDefaultCells-- else nonDefaultCells++
        }
        return true
    }

    internal fun appendGlyphTo(index: Int, sb: StringBuilder) {
        if (isWideSpacerAt(index)) return
        UnicodeWidth.appendCodepoint(sb, codepoints[index])
        extraClusters?.get(index)?.let { sb.append(it) }
    }

    operator fun get(index: Int): TerminalCell {
        val cp = codepoints[index]
        val fg = fgRaw[index]
        val bg = bgRaw[index]
        val a = attrs[index]
        val uc = underlineColors?.get(index) ?: TerminalColor.RAW_COLOR_DEFAULT
        val kitty = kittyPlaceholderInfos?.get(index) ?: 0
        val hl = hyperlinks?.get(index)
        val extra = extraClusters?.get(index)

        if (a == 0 &&
            fg == TerminalColor.RAW_COLOR_DEFAULT &&
            bg == TerminalColor.RAW_COLOR_DEFAULT &&
            uc == TerminalColor.RAW_COLOR_DEFAULT &&
            kitty == 0 &&
            hl == null &&
            extra == null
        ) {
            if (cp == ' '.code) return TerminalCell.EMPTY
            if (cp in 0..127) return TerminalCell.getCachedAscii(cp)
        }

        val ch = if (cp in 0..0xFFFF) cp.toChar() else ' '
        val isSpacer = (a and ATTR_WIDE_SPACER) != 0
        val isWide = (a and ATTR_WIDE_CHAR) != 0
        val styleOrd = (a and ATTR_UNDERLINE_STYLE_MASK) ushr ATTR_UNDERLINE_STYLE_SHIFT
        val uStyle = UNDERLINE_STYLES.getOrElse(styleOrd) { UnderlineStyle.NONE }
        val underline = (a and ATTR_UNDERLINE) != 0 || uStyle != UnderlineStyle.NONE

        return TerminalCell(
            char = ch,
            foregroundColor = TerminalColor.fromRawColorInt(fg),
            backgroundColor = TerminalColor.fromRawColorInt(bg),
            bold = (a and ATTR_BOLD) != 0,
            italic = (a and ATTR_ITALIC) != 0,
            underline = underline,
            reverse = (a and ATTR_REVERSE) != 0,
            dim = (a and ATTR_DIM) != 0,
            blink = (a and ATTR_BLINK) != 0,
            strikethrough = (a and ATTR_STRIKETHROUGH) != 0,
            overline = (a and ATTR_OVERLINE) != 0,
            conceal = (a and ATTR_CONCEAL) != 0,
            codepoint = cp,
            width = when {
                isSpacer -> 0
                isWide -> 2
                else -> 1
            },
            isWideSpacer = isSpacer,
            underlineColor = TerminalColor.fromRawColorInt(uc),
            kittyPlaceholderInfo = kitty,
            underlineStyle = uStyle,
            hyperlinkUrl = hl,
            extraCluster = extra,
        )
    }

    operator fun set(
        index: Int,
        value: TerminalCell,
    ) {
        if (setCell(index, value)) {
            version++
        }
    }

    /**
     * Resets a contiguous range of cells to default blank state without allocating cell objects.
     *
     * @return true if any cell values changed.
     */
    internal fun clearCells(
        startIndex: Int,
        endIndex: Int,
    ): Boolean {
        if (startIndex == 0 && endIndex >= cols) {
            isWrapped = false
            wrappedForWideChar = false
            if (nonDefaultCells == 0) return false
            codepoints.fill(' '.code)
            fgRaw.fill(TerminalColor.RAW_COLOR_DEFAULT)
            bgRaw.fill(TerminalColor.RAW_COLOR_DEFAULT)
            attrs.fill(0)
            underlineColors = null
            kittyPlaceholderInfos = null
            hyperlinks = null
            extraClusters = null
            nonDefaultCells = 0
            return true
        }
        if (nonDefaultCells == 0) return false

        val ucMap = underlineColors
        val kittyMap = kittyPlaceholderInfos
        val hlMap = hyperlinks
        val extraMap = extraClusters

        if (ucMap == null && kittyMap == null && hlMap == null && extraMap == null) {
            var changed = false
            var nonDef = nonDefaultCells
            val spaceCode = ' '.code
            val defaultColor = TerminalColor.RAW_COLOR_DEFAULT
            for (i in startIndex until endIndex) {
                if (codepoints[i] != spaceCode ||
                    fgRaw[i] != defaultColor ||
                    bgRaw[i] != defaultColor ||
                    attrs[i] != 0
                ) {
                    codepoints[i] = spaceCode
                    fgRaw[i] = defaultColor
                    bgRaw[i] = defaultColor
                    attrs[i] = 0
                    nonDef--
                    changed = true
                }
            }
            nonDefaultCells = nonDef
            return changed
        }

        var changed = false
        for (i in startIndex until endIndex) {
            if (!isCellDefault(i)) {
                codepoints[i] = ' '.code
                fgRaw[i] = TerminalColor.RAW_COLOR_DEFAULT
                bgRaw[i] = TerminalColor.RAW_COLOR_DEFAULT
                attrs[i] = 0
                ucMap?.remove(i)
                kittyMap?.remove(i)
                hlMap?.remove(i)
                extraMap?.remove(i)
                nonDefaultCells--
                changed = true
            }
        }
        pruneEmptySideTables()
        return changed
    }

    /**
     * Updates a cell directly from primitive values without allocating a [TerminalCell] or bumping [version].
     *
     * @return true if any field at [index] changed.
     */
    internal fun setPrimitiveCell(
        index: Int,
        codepoint: Int,
        fgRawColor: Int,
        bgRawColor: Int,
        packedAttrs: Int,
        underlineColorRaw: Int = TerminalColor.RAW_COLOR_DEFAULT,
        kittyInfo: Int = 0,
        hyperlinkUrl: String? = null,
        extraCluster: String? = null,
    ): Boolean {
        val normalizedExtra = if (extraCluster != null && extraCluster.isNotEmpty()) extraCluster else null
        val ucMap = underlineColors
        val kittyMap = kittyPlaceholderInfos
        val hlMap = hyperlinks
        val extraMap = extraClusters
        val defaultColor = TerminalColor.RAW_COLOR_DEFAULT
        val spaceCode = ' '.code

        if (ucMap == null &&
            kittyMap == null &&
            hlMap == null &&
            extraMap == null &&
            underlineColorRaw == defaultColor &&
            kittyInfo == 0 &&
            hyperlinkUrl == null &&
            normalizedExtra == null
        ) {
            val oldCp = codepoints[index]
            val oldFg = fgRaw[index]
            val oldBg = bgRaw[index]
            val oldAttrs = attrs[index]
            if (oldCp == codepoint &&
                oldFg == fgRawColor &&
                oldBg == bgRawColor &&
                oldAttrs == packedAttrs
            ) {
                return false
            }
            val oldIsDefault =
                oldCp == spaceCode && oldFg == defaultColor && oldBg == defaultColor && oldAttrs == 0
            val newIsDefault =
                codepoint == spaceCode && fgRawColor == defaultColor && bgRawColor == defaultColor && packedAttrs == 0
            codepoints[index] = codepoint
            fgRaw[index] = fgRawColor
            bgRaw[index] = bgRawColor
            attrs[index] = packedAttrs
            if (oldIsDefault != newIsDefault) {
                if (newIsDefault) nonDefaultCells-- else nonDefaultCells++
            }
            return true
        }

        val oldCp = codepoints[index]
        val oldFg = fgRaw[index]
        val oldBg = bgRaw[index]
        val oldAttrs = attrs[index]
        val oldUc = ucMap?.get(index) ?: defaultColor
        val oldKitty = kittyMap?.get(index) ?: 0
        val oldHl = hlMap?.get(index)
        val oldExtra = extraMap?.get(index)

        if (oldCp == codepoint &&
            oldFg == fgRawColor &&
            oldBg == bgRawColor &&
            oldAttrs == packedAttrs &&
            oldUc == underlineColorRaw &&
            oldKitty == kittyInfo &&
            oldHl == hyperlinkUrl &&
            oldExtra == normalizedExtra
        ) {
            return false
        }

        val oldIsDefault =
            oldCp == spaceCode &&
                oldFg == defaultColor &&
                oldBg == defaultColor &&
                oldAttrs == 0 &&
                oldUc == defaultColor &&
                oldKitty == 0 &&
                oldHl == null &&
                oldExtra == null

        codepoints[index] = codepoint
        fgRaw[index] = fgRawColor
        bgRaw[index] = bgRawColor
        attrs[index] = packedAttrs

        if (underlineColorRaw == defaultColor) {
            ucMap?.let { map ->
                map.remove(index)
                if (map.isEmpty()) underlineColors = null
            }
        } else {
            val map = ucMap ?: HashMap<Int, Int>(4).also { underlineColors = it }
            map[index] = underlineColorRaw
        }

        if (kittyInfo == 0) {
            kittyMap?.let { map ->
                map.remove(index)
                if (map.isEmpty()) kittyPlaceholderInfos = null
            }
        } else {
            val map = kittyMap ?: HashMap<Int, Int>(4).also { kittyPlaceholderInfos = it }
            map[index] = kittyInfo
        }

        if (hyperlinkUrl == null) {
            hlMap?.let { map ->
                map.remove(index)
                if (map.isEmpty()) hyperlinks = null
            }
        } else {
            val map = hlMap ?: HashMap<Int, String>(4).also { hyperlinks = it }
            map[index] = hyperlinkUrl
        }

        if (normalizedExtra == null) {
            extraMap?.let { map ->
                map.remove(index)
                if (map.isEmpty()) extraClusters = null
            }
        } else {
            val map = extraMap ?: HashMap<Int, String>(4).also { extraClusters = it }
            map[index] = normalizedExtra
        }

        val newIsDefault =
            codepoint == spaceCode &&
                fgRawColor == defaultColor &&
                bgRawColor == defaultColor &&
                packedAttrs == 0 &&
                underlineColorRaw == defaultColor &&
                kittyInfo == 0 &&
                hyperlinkUrl == null &&
                normalizedExtra == null
        if (oldIsDefault != newIsDefault) {
            if (newIsDefault) nonDefaultCells-- else nonDefaultCells++
        }
        return true
    }

    /**
     * Writes a contiguous span of printable ASCII bytes (`0x20..0x7E`) directly into this row.
     *
     * @return true if any cell values changed.
     */
    internal fun writeAsciiBytes(
        destCol: Int,
        bytes: ByteArray,
        srcStart: Int,
        count: Int,
        fgRawColor: Int,
        bgRawColor: Int,
        packedAttrs: Int,
        underlineColorRaw: Int,
        hyperlinkUrl: String?,
    ): Boolean {
        if (count <= 0) return false
        val defaultColor = TerminalColor.RAW_COLOR_DEFAULT
        val spaceCode = ' '.code
        val cpArr = codepoints
        val fgArr = fgRaw
        val bgArr = bgRaw
        val attrArr = attrs
        val isStyleDefault = fgRawColor == defaultColor && bgRawColor == defaultColor && packedAttrs == 0

        if (underlineColorRaw == defaultColor && hyperlinkUrl == null) {
            if (nonDefaultCells == 0) {
                val endCol = destCol + count
                if (!isStyleDefault) {
                    fgArr.fill(fgRawColor, destCol, endCol)
                    bgArr.fill(bgRawColor, destCol, endCol)
                    attrArr.fill(packedAttrs, destCol, endCol)
                    for (k in 0 until count) {
                        cpArr[destCol + k] = bytes[srcStart + k].toInt() and 0xFF
                    }
                    nonDefaultCells = count
                    return true
                }
                var nonDef = 0
                for (k in 0 until count) {
                    val cp = bytes[srcStart + k].toInt() and 0xFF
                    if (cp != spaceCode) {
                        cpArr[destCol + k] = cp
                        nonDef++
                    }
                }
                if (nonDef > 0) {
                    nonDefaultCells = nonDef
                    return true
                }
                return false
            }

            if (underlineColors == null &&
                kittyPlaceholderInfos == null &&
                hyperlinks == null &&
                extraClusters == null
            ) {
                var changed = false
                var nonDef = nonDefaultCells
                for (k in 0 until count) {
                    val col = destCol + k
                    val newCp = bytes[srcStart + k].toInt() and 0xFF
                    val oldCp = cpArr[col]
                    val oldFg = fgArr[col]
                    val oldBg = bgArr[col]
                    val oldAttr = attrArr[col]
                    if (oldCp == newCp &&
                        oldFg == fgRawColor &&
                        oldBg == bgRawColor &&
                        oldAttr == packedAttrs
                    ) {
                        continue
                    }
                    if ((oldAttr and ATTR_WIDE_MASK) != 0) {
                        if ((oldAttr and ATTR_WIDE_SPACER) != 0 && col > 0) {
                            val left = col - 1
                            if (cpArr[left] != spaceCode ||
                                fgArr[left] != defaultColor ||
                                bgArr[left] != defaultColor ||
                                attrArr[left] != 0
                            ) {
                                cpArr[left] = spaceCode
                                fgArr[left] = defaultColor
                                bgArr[left] = defaultColor
                                attrArr[left] = 0
                                nonDef--
                            }
                        }
                        if ((oldAttr and ATTR_WIDE_CHAR) != 0 && col + 1 < cols) {
                            val right = col + 1
                            if (cpArr[right] != spaceCode ||
                                fgArr[right] != defaultColor ||
                                bgArr[right] != defaultColor ||
                                attrArr[right] != 0
                            ) {
                                cpArr[right] = spaceCode
                                fgArr[right] = defaultColor
                                bgArr[right] = defaultColor
                                attrArr[right] = 0
                                nonDef--
                            }
                        }
                    }
                    val oldIsDefault =
                        oldCp == spaceCode && oldFg == defaultColor && oldBg == defaultColor && oldAttr == 0
                    val newIsDefault = isStyleDefault && newCp == spaceCode
                    cpArr[col] = newCp
                    fgArr[col] = fgRawColor
                    bgArr[col] = bgRawColor
                    attrArr[col] = packedAttrs
                    if (oldIsDefault != newIsDefault) {
                        if (newIsDefault) nonDef-- else nonDef++
                    }
                    changed = true
                }
                nonDefaultCells = nonDef
                return changed
            }
        }

        var changed = false
        for (k in 0 until count) {
            val col = destCol + k
            val oldAttr = attrArr[col]
            if ((oldAttr and ATTR_WIDE_SPACER) != 0 && col > 0) {
                clearCells(col - 1, col)
            }
            if ((oldAttr and ATTR_WIDE_CHAR) != 0 && col + 1 < cols) {
                clearCells(col + 1, col + 2)
            }
            if (setPrimitiveCell(
                    index = col,
                    codepoint = bytes[srcStart + k].toInt() and 0xFF,
                    fgRawColor = fgRawColor,
                    bgRawColor = bgRawColor,
                    packedAttrs = packedAttrs,
                    underlineColorRaw = underlineColorRaw,
                    hyperlinkUrl = hyperlinkUrl,
                )
            ) {
                changed = true
            }
        }
        return changed
    }

    /**
     * Writes a contiguous span of printable ASCII characters (`0x20..0x7E`) directly into this row.
     *
     * @return true if any cell values changed.
     */
    internal fun writeAsciiChars(
        destCol: Int,
        text: CharSequence,
        srcStart: Int,
        count: Int,
        fgRawColor: Int,
        bgRawColor: Int,
        packedAttrs: Int,
        underlineColorRaw: Int,
        hyperlinkUrl: String?,
    ): Boolean {
        if (count <= 0) return false
        val defaultColor = TerminalColor.RAW_COLOR_DEFAULT
        val spaceCode = ' '.code
        val cpArr = codepoints
        val fgArr = fgRaw
        val bgArr = bgRaw
        val attrArr = attrs
        val isStyleDefault = fgRawColor == defaultColor && bgRawColor == defaultColor && packedAttrs == 0

        if (underlineColorRaw == defaultColor && hyperlinkUrl == null) {
            if (nonDefaultCells == 0) {
                val endCol = destCol + count
                if (!isStyleDefault) {
                    fgArr.fill(fgRawColor, destCol, endCol)
                    bgArr.fill(bgRawColor, destCol, endCol)
                    attrArr.fill(packedAttrs, destCol, endCol)
                    for (k in 0 until count) {
                        cpArr[destCol + k] = text[srcStart + k].code
                    }
                    nonDefaultCells = count
                    return true
                }
                var nonDef = 0
                for (k in 0 until count) {
                    val cp = text[srcStart + k].code
                    if (cp != spaceCode) {
                        cpArr[destCol + k] = cp
                        nonDef++
                    }
                }
                if (nonDef > 0) {
                    nonDefaultCells = nonDef
                    return true
                }
                return false
            }

            if (underlineColors == null &&
                kittyPlaceholderInfos == null &&
                hyperlinks == null &&
                extraClusters == null
            ) {
                var changed = false
                var nonDef = nonDefaultCells
                for (k in 0 until count) {
                    val col = destCol + k
                    val newCp = text[srcStart + k].code
                    val oldCp = cpArr[col]
                    val oldFg = fgArr[col]
                    val oldBg = bgArr[col]
                    val oldAttr = attrArr[col]
                    if (oldCp == newCp &&
                        oldFg == fgRawColor &&
                        oldBg == bgRawColor &&
                        oldAttr == packedAttrs
                    ) {
                        continue
                    }
                    if ((oldAttr and ATTR_WIDE_MASK) != 0) {
                        if ((oldAttr and ATTR_WIDE_SPACER) != 0 && col > 0) {
                            val left = col - 1
                            if (cpArr[left] != spaceCode ||
                                fgArr[left] != defaultColor ||
                                bgArr[left] != defaultColor ||
                                attrArr[left] != 0
                            ) {
                                cpArr[left] = spaceCode
                                fgArr[left] = defaultColor
                                bgArr[left] = defaultColor
                                attrArr[left] = 0
                                nonDef--
                            }
                        }
                        if ((oldAttr and ATTR_WIDE_CHAR) != 0 && col + 1 < cols) {
                            val right = col + 1
                            if (cpArr[right] != spaceCode ||
                                fgArr[right] != defaultColor ||
                                bgArr[right] != defaultColor ||
                                attrArr[right] != 0
                            ) {
                                cpArr[right] = spaceCode
                                fgArr[right] = defaultColor
                                bgArr[right] = defaultColor
                                attrArr[right] = 0
                                nonDef--
                            }
                        }
                    }
                    val oldIsDefault =
                        oldCp == spaceCode && oldFg == defaultColor && oldBg == defaultColor && oldAttr == 0
                    val newIsDefault = isStyleDefault && newCp == spaceCode
                    cpArr[col] = newCp
                    fgArr[col] = fgRawColor
                    bgArr[col] = bgRawColor
                    attrArr[col] = packedAttrs
                    if (oldIsDefault != newIsDefault) {
                        if (newIsDefault) nonDef-- else nonDef++
                    }
                    changed = true
                }
                nonDefaultCells = nonDef
                return changed
            }
        }

        var changed = false
        for (k in 0 until count) {
            val col = destCol + k
            val oldAttr = attrArr[col]
            if ((oldAttr and ATTR_WIDE_SPACER) != 0 && col > 0) {
                clearCells(col - 1, col)
            }
            if ((oldAttr and ATTR_WIDE_CHAR) != 0 && col + 1 < cols) {
                clearCells(col + 1, col + 2)
            }
            if (setPrimitiveCell(
                    index = col,
                    codepoint = text[srcStart + k].code,
                    fgRawColor = fgRawColor,
                    bgRawColor = bgRawColor,
                    packedAttrs = packedAttrs,
                    underlineColorRaw = underlineColorRaw,
                    hyperlinkUrl = hyperlinkUrl,
                )
            ) {
                changed = true
            }
        }
        return changed
    }

    /**
     * Copies a cell from [sourceRow] at [sourceIndex] into this row at [destIndex] without allocations.
     * Safe when `sourceRow === this`.
     */
    internal fun copyCellFrom(
        destIndex: Int,
        sourceRow: TerminalRow,
        sourceIndex: Int,
    ): Boolean = setPrimitiveCell(
        index = destIndex,
        codepoint = sourceRow.codepoints[sourceIndex],
        fgRawColor = sourceRow.fgRaw[sourceIndex],
        bgRawColor = sourceRow.bgRaw[sourceIndex],
        packedAttrs = sourceRow.attrs[sourceIndex],
        underlineColorRaw = sourceRow.underlineColors?.get(sourceIndex) ?: TerminalColor.RAW_COLOR_DEFAULT,
        kittyInfo = sourceRow.kittyPlaceholderInfos?.get(sourceIndex) ?: 0,
        hyperlinkUrl = sourceRow.hyperlinks?.get(sourceIndex),
        extraCluster = sourceRow.extraClusters?.get(sourceIndex),
    )

    /**
     * Copies a slice `[sourceStart, sourceEnd)` from [sourceRow] into this row starting at [destOffset].
     */
    internal fun copyRangeFrom(
        destOffset: Int,
        sourceRow: TerminalRow,
        sourceStart: Int = 0,
        sourceEnd: Int = sourceRow.cols,
    ) {
        require(sourceRow !== this) { "copyRangeFrom does not support aliasing sourceRow === this" }
        if (sourceEnd <= sourceStart) return
        copyRangeUnchecked(sourceRow, sourceStart, destOffset, sourceEnd - sourceStart)
        recalculateNonDefaultCells()
    }

    /**
     * Copies a contiguous slice `[srcStart, srcStart + length)` from [src] into this row at [dstStart]
     * without bounds checks, version bumps, or [nonDefaultCells] updates. Caller must finalize with
     * [recalculateNonDefaultCells] and [incrementVersion].
     */
    internal fun copyRangeUnchecked(
        src: TerminalRow,
        srcStart: Int,
        dstStart: Int,
        length: Int,
    ) {
        if (length <= 0) return
        val srcEnd = srcStart + length
        val dstEnd = dstStart + length
        src.codepoints.copyInto(codepoints, dstStart, srcStart, srcEnd)
        src.fgRaw.copyInto(fgRaw, dstStart, srcStart, srcEnd)
        src.bgRaw.copyInto(bgRaw, dstStart, srcStart, srcEnd)
        src.attrs.copyInto(attrs, dstStart, srcStart, srcEnd)

        val srcUc = src.underlineColors
        val dstUc = underlineColors
        if (srcUc != null || dstUc != null) {
            underlineColors = copySideTableRange(srcUc, dstUc, srcStart, srcEnd, dstStart, dstEnd)
        }
        val srcKitty = src.kittyPlaceholderInfos
        val dstKitty = kittyPlaceholderInfos
        if (srcKitty != null || dstKitty != null) {
            kittyPlaceholderInfos = copySideTableRange(srcKitty, dstKitty, srcStart, srcEnd, dstStart, dstEnd)
        }
        val srcHl = src.hyperlinks
        val dstHl = hyperlinks
        if (srcHl != null || dstHl != null) {
            hyperlinks = copySideTableRange(srcHl, dstHl, srcStart, srcEnd, dstStart, dstEnd)
        }
        val srcExtra = src.extraClusters
        val dstExtra = extraClusters
        if (srcExtra != null || dstExtra != null) {
            extraClusters = copySideTableRange(srcExtra, dstExtra, srcStart, srcEnd, dstStart, dstEnd)
        }
    }

    /**
     * Copies a single cell from [src] at [srcCol] into this row at [dstCol] without bounds checks,
     * version bumps, or [nonDefaultCells] updates. Caller must finalize with
     * [recalculateNonDefaultCells] and [incrementVersion].
     */
    internal fun copyCellUnchecked(
        src: TerminalRow,
        srcCol: Int,
        dstCol: Int,
    ) {
        codepoints[dstCol] = src.codepoints[srcCol]
        fgRaw[dstCol] = src.fgRaw[srcCol]
        bgRaw[dstCol] = src.bgRaw[srcCol]
        attrs[dstCol] = src.attrs[srcCol]

        val srcUc = src.underlineColors
        val dstUc = underlineColors
        if (srcUc != null || dstUc != null) {
            underlineColors = copySideTableCell(srcUc, dstUc, srcCol, dstCol)
        }
        val srcKitty = src.kittyPlaceholderInfos
        val dstKitty = kittyPlaceholderInfos
        if (srcKitty != null || dstKitty != null) {
            kittyPlaceholderInfos = copySideTableCell(srcKitty, dstKitty, srcCol, dstCol)
        }
        val srcHl = src.hyperlinks
        val dstHl = hyperlinks
        if (srcHl != null || dstHl != null) {
            hyperlinks = copySideTableCell(srcHl, dstHl, srcCol, dstCol)
        }
        val srcExtra = src.extraClusters
        val dstExtra = extraClusters
        if (srcExtra != null || dstExtra != null) {
            extraClusters = copySideTableCell(srcExtra, dstExtra, srcCol, dstCol)
        }
    }

    /**
     * Updates a single cell from a [TerminalCell] without incrementing [version].
     *
     * @return true if the cell was modified.
     */
    internal fun setCell(
        index: Int,
        value: TerminalCell,
    ): Boolean {
        if (value === TerminalCell.EMPTY) {
            return setPrimitiveCell(
                index = index,
                codepoint = ' '.code,
                fgRawColor = TerminalColor.RAW_COLOR_DEFAULT,
                bgRawColor = TerminalColor.RAW_COLOR_DEFAULT,
                packedAttrs = 0,
            )
        }
        val packed = packAttrs(
            bold = value.bold,
            italic = value.italic,
            underline = value.underline,
            reverse = value.reverse,
            dim = value.dim,
            blink = value.blink,
            strikethrough = value.strikethrough,
            overline = value.overline,
            conceal = value.conceal,
            width = value.width,
            isWideSpacer = value.isWideSpacer,
            underlineStyle = value.underlineStyle,
        )
        return setPrimitiveCell(
            index = index,
            codepoint = value.codepoint,
            fgRawColor = TerminalColor.toRawColorInt(value.foregroundColor),
            bgRawColor = TerminalColor.toRawColorInt(value.backgroundColor),
            packedAttrs = packed,
            underlineColorRaw = TerminalColor.toRawColorInt(value.underlineColor),
            kittyInfo = value.kittyPlaceholderInfo,
            hyperlinkUrl = value.hyperlinkUrl,
            extraCluster = value.extraCluster,
        )
    }

    internal fun incrementVersion() {
        version++
    }

    /**
     * Recalculates occupied non-default cell count following bulk operations.
     */
    fun recalculateNonDefaultCells() {
        val cpArr = codepoints
        val fgArr = fgRaw
        val bgArr = bgRaw
        val attrArr = attrs
        val spaceCode = ' '.code
        val defaultColor = TerminalColor.RAW_COLOR_DEFAULT
        var count = 0
        val ucMap = underlineColors
        val kittyMap = kittyPlaceholderInfos
        val hlMap = hyperlinks
        val extraMap = extraClusters
        if (ucMap == null && kittyMap == null && hlMap == null && extraMap == null) {
            for (i in 0 until cols) {
                if (cpArr[i] != spaceCode ||
                    fgArr[i] != defaultColor ||
                    bgArr[i] != defaultColor ||
                    attrArr[i] != 0
                ) {
                    count++
                }
            }
        } else {
            for (i in 0 until cols) {
                if (cpArr[i] != spaceCode ||
                    fgArr[i] != defaultColor ||
                    bgArr[i] != defaultColor ||
                    attrArr[i] != 0 ||
                    ucMap?.containsKey(i) == true ||
                    kittyMap?.containsKey(i) == true ||
                    hlMap?.containsKey(i) == true ||
                    extraMap?.containsKey(i) == true
                ) {
                    count++
                }
            }
        }
        nonDefaultCells = count
    }

    fun copyInto(
        destination: Array<TerminalCell>,
        destinationOffset: Int = 0,
        startIndex: Int = 0,
        endIndex: Int = cols,
    ) {
        for (i in startIndex until endIndex) {
            destination[destinationOffset + (i - startIndex)] = get(i)
        }
    }

    fun copyOf(): Array<TerminalCell> {
        val cpArr = codepoints
        val fgArr = fgRaw
        val bgArr = bgRaw
        val attrArr = attrs
        val ucMap = underlineColors
        val kittyMap = kittyPlaceholderInfos
        val hlMap = hyperlinks
        val extraMap = extraClusters
        val defaultColor = TerminalColor.RAW_COLOR_DEFAULT
        val spaceCode = ' '.code

        var lastFgRaw = defaultColor
        var lastFgColor: TerminalColor = TerminalColor.Default
        var lastBgRaw = defaultColor
        var lastBgColor: TerminalColor = TerminalColor.Default
        var lastUcRaw = defaultColor
        var lastUcColor: TerminalColor = TerminalColor.Default

        return Array(cols) { i ->
            val cp = cpArr[i]
            val fg = fgArr[i]
            val bg = bgArr[i]
            val a = attrArr[i]
            val uc = if (ucMap != null) ucMap[i] ?: defaultColor else defaultColor
            val kitty = if (kittyMap != null) kittyMap[i] ?: 0 else 0
            val hl = hlMap?.get(i)
            val extra = extraMap?.get(i)

            if (a == 0 &&
                fg == defaultColor &&
                bg == defaultColor &&
                uc == defaultColor &&
                kitty == 0 &&
                hl == null &&
                extra == null
            ) {
                if (cp == spaceCode) return@Array TerminalCell.EMPTY
                if (cp in 0..127) return@Array TerminalCell.getCachedAscii(cp)
            }

            if (fg != lastFgRaw) {
                lastFgRaw = fg
                lastFgColor = TerminalColor.fromRawColorInt(fg)
            }
            if (bg != lastBgRaw) {
                lastBgRaw = bg
                lastBgColor = TerminalColor.fromRawColorInt(bg)
            }
            if (uc != lastUcRaw) {
                lastUcRaw = uc
                lastUcColor = TerminalColor.fromRawColorInt(uc)
            }

            val ch = if (cp in 0..0xFFFF) cp.toChar() else ' '
            val isSpacer = (a and ATTR_WIDE_SPACER) != 0
            val isWide = (a and ATTR_WIDE_CHAR) != 0
            val styleOrd = (a and ATTR_UNDERLINE_STYLE_MASK) ushr ATTR_UNDERLINE_STYLE_SHIFT
            val uStyle = UNDERLINE_STYLES.getOrElse(styleOrd) { UnderlineStyle.NONE }
            val underline = (a and ATTR_UNDERLINE) != 0 || uStyle != UnderlineStyle.NONE

            TerminalCell(
                char = ch,
                foregroundColor = lastFgColor,
                backgroundColor = lastBgColor,
                bold = (a and ATTR_BOLD) != 0,
                italic = (a and ATTR_ITALIC) != 0,
                underline = underline,
                reverse = (a and ATTR_REVERSE) != 0,
                dim = (a and ATTR_DIM) != 0,
                blink = (a and ATTR_BLINK) != 0,
                strikethrough = (a and ATTR_STRIKETHROUGH) != 0,
                overline = (a and ATTR_OVERLINE) != 0,
                conceal = (a and ATTR_CONCEAL) != 0,
                codepoint = cp,
                width = when {
                    isSpacer -> 0
                    isWide -> 2
                    else -> 1
                },
                isWideSpacer = isSpacer,
                underlineColor = lastUcColor,
                kittyPlaceholderInfo = kitty,
                underlineStyle = uStyle,
                hyperlinkUrl = hl,
                extraCluster = extra,
            )
        }
    }

    fun copy(): TerminalRow {
        val copy = TerminalRow(cols)
        codepoints.copyInto(copy.codepoints)
        fgRaw.copyInto(copy.fgRaw)
        bgRaw.copyInto(copy.bgRaw)
        attrs.copyInto(copy.attrs)
        copy.underlineColors = underlineColors?.let { HashMap(it) }
        copy.kittyPlaceholderInfos = kittyPlaceholderInfos?.let { HashMap(it) }
        copy.hyperlinks = hyperlinks?.let { HashMap(it) }
        copy.extraClusters = extraClusters?.let { HashMap(it) }
        copy.isWrapped = isWrapped
        copy.wrappedForWideChar = wrappedForWideChar
        copy.nonDefaultCells = nonDefaultCells
        return copy
    }

    private fun <V> clearSideTableRange(map: MutableMap<Int, V>?, start: Int, end: Int) {
        if (map == null || map.isEmpty()) return
        val iter = map.keys.iterator()
        while (iter.hasNext()) {
            if (iter.next() in start until end) {
                iter.remove()
            }
        }
    }

    private fun <V> copySideTableRange(
        srcMap: MutableMap<Int, V>?,
        dstMap: MutableMap<Int, V>?,
        srcStart: Int,
        srcEnd: Int,
        dstStart: Int,
        dstEnd: Int,
    ): MutableMap<Int, V>? {
        if (srcMap == null) {
            if (dstMap != null) {
                clearSideTableRange(dstMap, dstStart, dstEnd)
                if (dstMap.isEmpty()) return null
            }
            return dstMap
        }
        var target = dstMap
        if (target != null) {
            clearSideTableRange(target, dstStart, dstEnd)
        }
        val count = srcEnd - srcStart
        val delta = dstStart - srcStart
        if (count < srcMap.size) {
            for (k in srcStart until srcEnd) {
                val v = srcMap[k] ?: continue
                if (target == null) {
                    target = HashMap(minOf(srcMap.size, count))
                }
                target[k + delta] = v
            }
        } else {
            for ((k, v) in srcMap) {
                if (k in srcStart until srcEnd) {
                    if (target == null) {
                        target = HashMap(minOf(srcMap.size, count))
                    }
                    target[k + delta] = v
                }
            }
        }
        return if (target == null || target.isEmpty()) null else target
    }

    private fun <V> copySideTableCell(
        srcMap: MutableMap<Int, V>?,
        dstMap: MutableMap<Int, V>?,
        srcCol: Int,
        dstCol: Int,
    ): MutableMap<Int, V>? {
        val value = srcMap?.get(srcCol)
        if (value == null) {
            if (dstMap != null) {
                dstMap.remove(dstCol)
                if (dstMap.isEmpty()) return null
            }
            return dstMap
        }
        val target = dstMap ?: HashMap(4)
        target[dstCol] = value
        return target
    }

    private fun pruneEmptySideTables() {
        if (underlineColors?.isEmpty() == true) underlineColors = null
        if (kittyPlaceholderInfos?.isEmpty() == true) kittyPlaceholderInfos = null
        if (hyperlinks?.isEmpty() == true) hyperlinks = null
        if (extraClusters?.isEmpty() == true) extraClusters = null
    }

    companion object {
        internal const val ATTR_BOLD: Int = TerminalEmulator.ATTR_BOLD
        internal const val ATTR_ITALIC: Int = TerminalEmulator.ATTR_ITALIC
        internal const val ATTR_UNDERLINE: Int = TerminalEmulator.ATTR_UNDERLINE
        internal const val ATTR_REVERSE: Int = TerminalEmulator.ATTR_REVERSE
        internal const val ATTR_DIM: Int = TerminalEmulator.ATTR_DIM
        internal const val ATTR_BLINK: Int = TerminalEmulator.ATTR_BLINK
        internal const val ATTR_STRIKETHROUGH: Int = TerminalEmulator.ATTR_STRIKETHROUGH
        internal const val ATTR_OVERLINE: Int = TerminalEmulator.ATTR_OVERLINE
        internal const val ATTR_CONCEAL: Int = TerminalEmulator.ATTR_CONCEAL
        internal const val ATTR_WIDE_CHAR: Int = TerminalEmulator.ATTR_WIDE_CHAR
        internal const val ATTR_WIDE_SPACER: Int = TerminalEmulator.ATTR_WIDE_SPACER
        internal const val ATTR_WIDE_MASK: Int = ATTR_WIDE_CHAR or ATTR_WIDE_SPACER
        internal const val ATTR_UNDERLINE_STYLE_SHIFT: Int = TerminalEmulator.ATTR_UNDERLINE_STYLE_SHIFT
        internal const val ATTR_UNDERLINE_STYLE_MASK: Int = TerminalEmulator.ATTR_UNDERLINE_STYLE_MASK

        private val UNDERLINE_STYLES = UnderlineStyle.entries.toTypedArray()

        internal fun packAttrs(
            bold: Boolean,
            italic: Boolean,
            underline: Boolean,
            reverse: Boolean,
            dim: Boolean,
            blink: Boolean,
            strikethrough: Boolean,
            overline: Boolean,
            conceal: Boolean,
            width: Int,
            isWideSpacer: Boolean,
            underlineStyle: UnderlineStyle,
        ): Int {
            var packed = 0
            if (bold) packed = packed or ATTR_BOLD
            if (italic) packed = packed or ATTR_ITALIC
            if (underline || underlineStyle != UnderlineStyle.NONE) packed = packed or ATTR_UNDERLINE
            if (reverse) packed = packed or ATTR_REVERSE
            if (dim) packed = packed or ATTR_DIM
            if (blink) packed = packed or ATTR_BLINK
            if (strikethrough) packed = packed or ATTR_STRIKETHROUGH
            if (overline) packed = packed or ATTR_OVERLINE
            if (conceal) packed = packed or ATTR_CONCEAL
            if (width == 2) packed = packed or ATTR_WIDE_CHAR
            if (isWideSpacer) packed = packed or ATTR_WIDE_SPACER
            if (underlineStyle != UnderlineStyle.NONE) {
                packed = packed or ((underlineStyle.ordinal and 0x7) shl ATTR_UNDERLINE_STYLE_SHIFT)
            }
            return packed
        }
    }
}
