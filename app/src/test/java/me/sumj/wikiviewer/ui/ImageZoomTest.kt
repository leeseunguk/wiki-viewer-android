package me.sumj.wikiviewer.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import org.junit.Assert.assertEquals
import org.junit.Test

class ImageZoomTest {
    private val viewport = Size(200f, 200f)
    private val center = Offset(100f, 100f)
    private val square = Size(400f, 400f)

    @Test
    fun zoomIsBoundedAndReturningToFitClearsPan() {
        val enlarged = ImageZoom().transform(20f, Offset(1000f, -1000f), center, viewport, square)
        assertEquals(5f, enlarged.scale, 0f)
        assertEquals(Offset(400f, -400f), enlarged.offset)
        val fit = enlarged.transform(0.01f, Offset(300f, 300f), center, viewport, square)
        assertEquals(ImageZoom(), fit)
    }

    @Test
    fun zoomKeepsPointUnderFingersUntilImageEdge() {
        val zoom = ImageZoom().transform(2f, Offset.Zero, Offset(150f, 125f), viewport, square)
        assertEquals(Offset(-50f, -25f), zoom.offset)
    }

    @Test
    fun panCannotExposeEmptySpaceBeyondImageEdges() {
        val zoom = ImageZoom().transform(2f, Offset(1000f, -1000f), center, viewport, square)
        assertEquals(Offset(100f, -100f), zoom.offset)
    }

    @Test
    fun letterboxedDimensionCannotPanUntilItFillsViewport() {
        val landscape = Size(800f, 200f)
        val zoom = ImageZoom().transform(2f, Offset(1000f, 1000f), center, viewport, landscape)
        assertEquals(Offset(100f, 0f), zoom.offset)
    }

    @Test
    fun resizedViewportReclampsSavedPan() {
        val zoom = ImageZoom(2f, Offset(100f, 100f))
            .transform(1f, Offset.Zero, Offset(200f, 50f), Size(400f, 100f), square)
        assertEquals(Offset(0f, 50f), zoom.offset)
    }

    @Test
    fun decodeSamplingBoundsBothPortraitAndLandscape() {
        assertEquals(8, imageSampleSize(100, 12000, 2048))
        assertEquals(8, imageSampleSize(12000, 100, 2048))
        assertEquals(1, imageSampleSize(2048, 1024, 2048))
        assertEquals(2, imageSampleSize(2049, 1024, 2048))
        assertEquals(1, imageSampleSize(100, 100, 2048))
    }
}
