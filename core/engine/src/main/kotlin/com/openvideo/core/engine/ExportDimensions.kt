package com.openvideo.core.engine

import com.openvideo.core.model.AspectRatio
import com.openvideo.core.model.Canvas
import kotlin.math.roundToInt

data class ExportDimensions(
    val width: Int,
    val height: Int,
) {
    init {
        require(width > 0 && width % 2 == 0) { "width must be positive and even" }
        require(height > 0 && height % 2 == 0) { "height must be positive and even" }
    }
}

fun Canvas.exportDimensionsFor(aspectRatio: AspectRatio): ExportDimensions? {
    val ratio = aspectRatio.ratio ?: return null
    val longSide = maxOf(widthPx, heightPx).coerceAtLeast(2).toEven()
    val shortSide = minOf(widthPx, heightPx).coerceAtLeast(2).toEven()

    return if (ratio >= 1f) {
        val widthAtFullHeight = (shortSide * ratio).toEven()
        if (widthAtFullHeight <= longSide) {
            ExportDimensions(widthAtFullHeight, shortSide)
        } else {
            ExportDimensions(longSide, (longSide / ratio).toEven())
        }
    } else {
        val heightAtFullWidth = (shortSide / ratio).toEven()
        if (heightAtFullWidth <= longSide) {
            ExportDimensions(shortSide, heightAtFullWidth)
        } else {
            ExportDimensions((longSide * ratio).toEven(), longSide)
        }
    }
}

private fun Number.toEven(): Int =
    ((toFloat() / 2f).roundToInt() * 2).coerceAtLeast(2)
