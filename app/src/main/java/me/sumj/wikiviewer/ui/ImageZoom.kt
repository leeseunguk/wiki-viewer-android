package me.sumj.wikiviewer.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import kotlin.math.max
import kotlin.math.min

internal data class ImageZoom(val scale: Float = 1f, val offset: Offset = Offset.Zero) {
    fun transform(zoom: Float, pan: Offset, centroid: Offset, viewport: Size, image: Size): ImageZoom {
        val nextScale = (scale * zoom).coerceIn(1f, 5f)
        val ratio = nextScale / scale
        val nextOffset = offset * ratio + (centroid - Offset(viewport.width / 2, viewport.height / 2)) * (1 - ratio) + pan
        val fit = min(viewport.width / image.width, viewport.height / image.height)
        val maxX = max(0f, (image.width * fit * nextScale - viewport.width) / 2)
        val maxY = max(0f, (image.height * fit * nextScale - viewport.height) / 2)
        return ImageZoom(nextScale, Offset(nextOffset.x.coerceIn(-maxX, maxX), nextOffset.y.coerceIn(-maxY, maxY)))
    }
}

internal fun imageSampleSize(width: Int, height: Int, maxDimension: Int): Int {
    var sample = 1
    while (max(width, height).toLong() > maxDimension.toLong() * sample) sample *= 2
    return sample
}
