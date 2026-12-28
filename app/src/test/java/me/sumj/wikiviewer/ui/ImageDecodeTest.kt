package me.sumj.wikiviewer.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.BitmapDrawable
import android.os.Build
import androidx.compose.ui.geometry.Size
import coil3.request.CachePolicy
import coil3.request.ErrorResult
import coil3.request.SuccessResult
import coil3.asDrawable
import java.io.ByteArrayOutputStream
import java.io.File
import android.content.Context
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ImageDecodeTest {
    private lateinit var context: Context

    @Before fun setup() {
        context = RuntimeEnvironment.getApplication()
    }

    @Test fun gifIsAnimatedOnApi28() = runBlocking { assertGifAnimates() }

    private suspend fun assertGifAnimates() {
        val loader = newWikiImageLoader(context)
        val gif = file("anim.gif", animatedGifFixture())
        val result = loader.execute(localImageRequest(context, gif, "repo-a", 1, 64))
        if (result is ErrorResult) {
            val thrown = result.throwable
            throw AssertionError(
                "GIF decode failed on API ${Build.VERSION.SDK_INT}: ${thrown.javaClass.name}: ${thrown.message}\n${thrown.stackTraceToString()}",
                thrown,
            )
        }
        val drawable = (result as SuccessResult).image.asDrawable(context.resources)
        assertTrue("API ${Build.VERSION.SDK_INT} drawable ${drawable.javaClass.name} is not animated", drawable.supportsAnimation())
    }

    @Test fun stillImagesAreNotAnimated() = runBlocking {
        val loader = newWikiImageLoader(context)
        val png = file("still.png", png(Color.RED))
        val pngDrawable = decodeLocalImage(context, loader, png, "repo-a", 1, 64)
        assertNotNull(pngDrawable)
        assertFalse(pngDrawable!!.supportsAnimation())

        val svgBytes = "<svg xmlns=\"http://www.w3.org/2000/svg\" width=\"8\" height=\"8\" viewBox=\"0 0 8 8\"></svg>".toByteArray()
        val svg = file("icon.svg", svgBytes)
        val svgDrawable = decodeLocalImage(context, loader, svg, "repo-a", 1, 64)
        assertNotNull(svgDrawable)
        assertFalse(svgDrawable!!.supportsAnimation())
        assertTrue(svgDrawable.intrinsicWidth > 0)
        assertTrue(svg.readBytes().contentEquals(svgBytes))
    }

    @Test fun decodeBoundsPortraitLandscapeAndSmallImages() = runBlocking {
        val loader = newWikiImageLoader(context)
        val portrait = decodeLocalImage(context, loader, file("tall.png", png(Color.GREEN, 80, 3000)), "repo-a", 1, IMAGE_DECODE_LIMIT)
        assertNotNull(portrait)
        assertTrue(portrait!!.intrinsicHeight in 1..IMAGE_DECODE_LIMIT)
        assertTrue(portrait.intrinsicHeight < 3000)
        assertTrue(portrait.intrinsicWidth <= 80)
        val landscape = decodeLocalImage(context, loader, file("wide.png", png(Color.BLUE, 3000, 80)), "repo-a", 1, IMAGE_DECODE_LIMIT)
        assertNotNull(landscape)
        assertTrue(landscape!!.intrinsicWidth in 1..IMAGE_DECODE_LIMIT)
        assertTrue(landscape.intrinsicWidth < 3000)
        assertTrue(landscape.intrinsicHeight <= 80)
        val small = decodeLocalImage(context, loader, file("small.png", png(Color.RED, 100, 100)), "repo-a", 1, IMAGE_DECODE_LIMIT)
        assertNotNull(small)
        assertTrue(small!!.intrinsicWidth <= 100)
        assertTrue(small.intrinsicHeight <= 100)
    }

    @Test fun refreshedBytesAreNotServedFromThePreviousDecode() = runBlocking {
        val loader = newWikiImageLoader(context)
        val image = file("same.png", png(Color.RED))
        val first = decodeLocalImage(context, loader, image, "repo-a", 1, 32)
        assertEquals(Color.RED, pixel(first!!))
        image.writeBytes(png(Color.BLUE))
        val request = localImageRequest(context, image, "repo-a", 2, 32)
        assertEquals(image, request.data)
        assertEquals(CachePolicy.DISABLED, request.diskCachePolicy)
        assertEquals(CachePolicy.DISABLED, request.networkCachePolicy)
        assertNotEquals(
            localImageRequest(context, image, "repo-a", 1, 32).memoryCacheKey,
            request.memoryCacheKey,
        )
        assertNotEquals(
            localImageRequest(context, image, "repo-b", 2, 32).memoryCacheKey,
            request.memoryCacheKey,
        )
        val second = decodeLocalImage(context, loader, image, "repo-a", 2, 32)
        assertEquals(Color.BLUE, pixel(second!!))
    }

    @Test fun pathChangeDropsThePreviousImageBeforeTheNextLoad() {
        val previous = ImageLoadState(
            image = LoadedImage(File("/cache/a/old.png"), BitmapDrawable(Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)),
                false, false, Size(1f, 1f)),
            target = imageLoadTarget("repo-a", "old.png"),
        )
        val shown = visibleImageLoad(previous, imageLoadTarget("repo-a", "new.png"), enabled = true)
        assertEquals(null, shown.image)
        assertTrue(shown.loading)
        assertEquals(previous.image, visibleImageLoad(previous, previous.target, enabled = true).image)
    }

    private fun file(name: String, bytes: ByteArray): File {
        val target = File(context.cacheDir, name)
        target.parentFile?.mkdirs()
        target.writeBytes(bytes)
        return target
    }

    private fun png(color: Int, width: Int = 2, height: Int = 2): ByteArray {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(color)
        val out = ByteArrayOutputStream()
        check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, out))
        return out.toByteArray()
    }

    private fun pixel(drawable: android.graphics.drawable.Drawable): Int {
        val width = drawable.intrinsicWidth.coerceAtLeast(1)
        val height = drawable.intrinsicHeight.coerceAtLeast(1)
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        drawable.setBounds(0, 0, width, height)
        drawable.draw(Canvas(bitmap))
        return bitmap.getPixel(0, 0)
    }
}
