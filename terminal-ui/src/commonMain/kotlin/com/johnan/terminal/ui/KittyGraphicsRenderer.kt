package com.johnan.terminal.ui

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.johnan.terminal.core.KITTY_PLACEHOLDER_CODEPOINT
import com.johnan.terminal.core.KittyUnicodePlaceholders
import com.johnan.terminal.core.TerminalCell
import com.johnan.terminal.core.TerminalImage
import com.johnan.terminal.core.TerminalImagePlacement
import kotlin.math.roundToInt

internal fun kittyFrameCacheKey(
    imageId: Int,
    frameIndex: Int,
): Long = (imageId.toLong() shl 32) or (frameIndex.toLong() and 0xFFFF_FFFFL)

internal enum class KittyPlacementPass {
    UNDER_BG,
    UNDER_TEXT,
    OVER_TEXT,
}

internal fun computeKittyPlacementDestSize(
    placement: TerminalImagePlacement,
    srcW: Int,
    srcH: Int,
    cellWidth: Float,
    cellHeight: Float,
): IntSize {
    if (srcW <= 0 || srcH <= 0) return IntSize(0, 0)
    val explicitCols = placement.explicitCols
    val explicitRows = placement.explicitRows
    return when {
        explicitCols <= 0 && explicitRows <= 0 -> IntSize(srcW, srcH)
        explicitCols > 0 && explicitRows <= 0 -> {
            val dstW = (explicitCols * cellWidth).roundToInt().coerceAtLeast(1)
            val dstH = (dstW.toFloat() * srcH.toFloat() / srcW.toFloat()).roundToInt().coerceAtLeast(1)
            IntSize(dstW, dstH)
        }
        explicitRows > 0 && explicitCols <= 0 -> {
            val dstH = (explicitRows * cellHeight).roundToInt().coerceAtLeast(1)
            val dstW = (dstH.toFloat() * srcW.toFloat() / srcH.toFloat()).roundToInt().coerceAtLeast(1)
            IntSize(dstW, dstH)
        }
        else -> {
            val dstW = (explicitCols * cellWidth).roundToInt().coerceAtLeast(1)
            val dstH = (explicitRows * cellHeight).roundToInt().coerceAtLeast(1)
            IntSize(dstW, dstH)
        }
    }
}

internal fun DrawScope.drawKittyPlacement(
    placement: TerminalImagePlacement,
    bitmap: ImageBitmap,
    cellWidth: Float,
    cellHeight: Float,
) {
    val srcX = placement.srcX.coerceIn(0, bitmap.width)
    val srcY = placement.srcY.coerceIn(0, bitmap.height)
    val srcW = (if (placement.srcWidth > 0) placement.srcWidth else (bitmap.width - srcX))
        .coerceIn(0, bitmap.width - srcX)
    val srcH = (if (placement.srcHeight > 0) placement.srcHeight else (bitmap.height - srcY))
        .coerceIn(0, bitmap.height - srcY)
    if (srcW <= 0 || srcH <= 0) return

    val dstX = (placement.col * cellWidth + placement.cellOffsetX).toInt()
    val dstY = (placement.anchorLine * cellHeight + placement.cellOffsetY).toInt()
    val dstSize = computeKittyPlacementDestSize(placement, srcW, srcH, cellWidth, cellHeight)
    if (dstSize.width <= 0 || dstSize.height <= 0) return

    drawImage(
        image = bitmap,
        srcOffset = IntOffset(srcX, srcY),
        srcSize = IntSize(srcW, srcH),
        dstOffset = IntOffset(dstX, dstY),
        dstSize = dstSize,
    )
}

internal fun DrawScope.drawKittyPlacementsPass(
    placements: List<TerminalImagePlacement>,
    images: Map<Int, TerminalImage>,
    imageBitmapCache: Map<Long, Pair<Long, ImageBitmap>>,
    visibleFirst: Int,
    visibleLast: Int,
    cellWidth: Float,
    cellHeight: Float,
    pass: KittyPlacementPass,
    activeAnimationFrames: Map<Int, Int>? = null,
) {
    if (placements.isEmpty() || visibleFirst > visibleLast) return
    for (i in 0 until placements.size) {
        val p = placements[i]
        if (p.isVirtual) continue
        val matchesPass = when (pass) {
            KittyPlacementPass.UNDER_BG -> p.zIndex < -1_073_741_824
            KittyPlacementPass.UNDER_TEXT -> p.zIndex in -1_073_741_824 until 0
            KittyPlacementPass.OVER_TEXT -> p.zIndex >= 0
        }
        if (!matchesPass) continue
        if (p.anchorLine + p.rows - 1 < visibleFirst || p.anchorLine > visibleLast) continue
        val frameIdx = activeAnimationFrames?.get(p.imageId) ?: images[p.imageId]?.currentFrameIndex ?: 0
        val bitmap = imageBitmapCache[kittyFrameCacheKey(p.imageId, frameIdx)]?.second
            ?: imageBitmapCache[kittyFrameCacheKey(p.imageId, 0)]?.second
            ?: continue
        drawKittyPlacement(p, bitmap, cellWidth, cellHeight)
    }
}

internal fun DrawScope.drawKittyUnicodePlaceholdersRow(
    row: Array<TerminalCell>,
    y: Float,
    cellWidth: Float,
    cellHeight: Float,
    images: Map<Int, TerminalImage>,
    placements: List<TerminalImagePlacement>,
    imageBitmapCache: Map<Long, Pair<Long, ImageBitmap>>,
    activeAnimationFrames: Map<Int, Int>? = null,
) {
    if (images.isEmpty()) return

    var prevWasPlaceholder = false
    var prevRowIdx = -1
    var prevColIdx = -1
    var prevImageId = -1
    var prevPlacementId = -1

    for (col in 0 until row.size) {
        val cell = row[col]
        if (cell.codepoint != KITTY_PLACEHOLDER_CODEPOINT) {
            prevWasPlaceholder = false
            prevRowIdx = -1
            prevColIdx = -1
            prevImageId = -1
            prevPlacementId = -1
            continue
        }

        val imageId = KittyUnicodePlaceholders.resolveImageId(
            cell.foregroundColor,
            cell.kittyPlaceholderInfo,
        )
        val placementId = KittyUnicodePlaceholders.resolvePlacementId(cell.underlineColor)

        val infoRow = KittyUnicodePlaceholders.getRowIndex(cell.kittyPlaceholderInfo)
        val curRowIdx = if (infoRow >= 0) {
            infoRow
        } else if (prevWasPlaceholder) {
            prevRowIdx
        } else {
            0
        }

        val infoCol = KittyUnicodePlaceholders.getColIndex(cell.kittyPlaceholderInfo)
        val curColIdx = if (infoCol >= 0) {
            infoCol
        } else if (
            prevWasPlaceholder &&
            prevImageId == imageId &&
            prevPlacementId == placementId
        ) {
            prevColIdx + 1
        } else {
            0
        }

        prevWasPlaceholder = true
        prevRowIdx = curRowIdx
        prevColIdx = curColIdx
        prevImageId = imageId
        prevPlacementId = placementId

        val image = images[imageId] ?: continue
        val frameIdx = activeAnimationFrames?.get(imageId) ?: image.currentFrameIndex
        val bitmap = imageBitmapCache[kittyFrameCacheKey(imageId, frameIdx)]?.second
            ?: imageBitmapCache[kittyFrameCacheKey(imageId, 0)]?.second
            ?: continue

        // Look up matching virtual placement
        var matchingPlacement: TerminalImagePlacement? = null
        for (pIdx in 0 until placements.size) {
            val p = placements[pIdx]
            if (p.isVirtual &&
                p.imageId == imageId &&
                (placementId == 0 || p.placementId == placementId)
            ) {
                matchingPlacement = p
                break
            }
        }

        val cW = cellWidth.toInt().coerceAtLeast(1)
        val cH = cellHeight.toInt().coerceAtLeast(1)
        val totalCols =
            (matchingPlacement?.cols ?: ((image.widthPx + cW - 1) / cW)).coerceAtLeast(1)
        val totalRows =
            (matchingPlacement?.rows ?: ((image.heightPx + cH - 1) / cH)).coerceAtLeast(1)

        if (curColIdx >= totalCols || curRowIdx >= totalRows) continue

        val baseSrcX = matchingPlacement?.srcX?.coerceIn(0, bitmap.width) ?: 0
        val baseSrcY = matchingPlacement?.srcY?.coerceIn(0, bitmap.height) ?: 0
        val effSrcW = (
            if (matchingPlacement != null && matchingPlacement.srcWidth > 0) {
                matchingPlacement.srcWidth
            } else {
                bitmap.width - baseSrcX
            }
        ).coerceIn(0, bitmap.width - baseSrcX)
        val effSrcH = (
            if (matchingPlacement != null && matchingPlacement.srcHeight > 0) {
                matchingPlacement.srcHeight
            } else {
                bitmap.height - baseSrcY
            }
        ).coerceIn(0, bitmap.height - baseSrcY)

        if (effSrcW <= 0 || effSrcH <= 0) continue

        val sliceSrcX = baseSrcX + (curColIdx * effSrcW) / totalCols
        val sliceSrcY = baseSrcY + (curRowIdx * effSrcH) / totalRows
        val nextSliceSrcX = baseSrcX + ((curColIdx + 1) * effSrcW) / totalCols
        val nextSliceSrcY = baseSrcY + ((curRowIdx + 1) * effSrcH) / totalRows

        val sliceSrcW = (nextSliceSrcX - sliceSrcX).coerceAtLeast(1)
        val sliceSrcH = (nextSliceSrcY - sliceSrcY).coerceAtLeast(1)

        val finalSrcX = sliceSrcX.coerceIn(0, bitmap.width)
        val finalSrcY = sliceSrcY.coerceIn(0, bitmap.height)
        val finalSrcW = sliceSrcW.coerceIn(1, bitmap.width - finalSrcX)
        val finalSrcH = sliceSrcH.coerceIn(1, bitmap.height - finalSrcY)

        val dstX = (col * cellWidth).toInt()
        val dstY = y.toInt()
        val dstW = cellWidth.toInt().coerceAtLeast(1)
        val dstH = cellHeight.toInt().coerceAtLeast(1)

        drawImage(
            image = bitmap,
            srcOffset = IntOffset(finalSrcX, finalSrcY),
            srcSize = IntSize(finalSrcW, finalSrcH),
            dstOffset = IntOffset(dstX, dstY),
            dstSize = IntSize(dstW, dstH),
        )
    }
}

internal fun syncImageBitmapCache(
    imageBitmapCache: LinkedHashMap<Long, Pair<Long, ImageBitmap>>,
    images: Map<Int, TerminalImage>,
    activeAnimationFrames: Map<Int, Int>? = null,
    maxEntries: Int = 128,
) {
    for ((id, img) in images) {
        val maxFrameIdx = (img.totalFrameCount - 1).coerceAtLeast(0)
        val frameIdx = (activeAnimationFrames?.get(id) ?: img.currentFrameIndex).coerceIn(0, maxFrameIdx)
        val key = kittyFrameCacheKey(id, frameIdx)
        val cached = imageBitmapCache[key]
        if (cached == null || cached.first != img.version) {
            val decodeImage = if (frameIdx > 0 && frameIdx < img.totalFrameCount) {
                TerminalImage(
                    id = img.id,
                    widthPx = img.widthPx,
                    heightPx = img.heightPx,
                    rgbaBytes = img.getFrameRgbaBytes(frameIdx),
                    version = img.version,
                )
            } else {
                img
            }
            val bmp = createTerminalImageBitmap(decodeImage)
            if (bmp != null) {
                imageBitmapCache[key] = Pair(img.version, bmp)
            }
        }
    }
    val cacheIterator = imageBitmapCache.entries.iterator()
    while (cacheIterator.hasNext()) {
        val entry = cacheIterator.next()
        val entryImageId = (entry.key ushr 32).toInt()
        val img = images[entryImageId]
        if (img == null || entry.value.first != img.version) {
            cacheIterator.remove()
        }
    }
    while (imageBitmapCache.size > maxEntries) {
        val oldestKey = imageBitmapCache.keys.first()
        imageBitmapCache.remove(oldestKey)
    }
}
