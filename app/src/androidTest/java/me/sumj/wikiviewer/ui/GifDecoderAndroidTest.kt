package me.sumj.wikiviewer.ui

import android.os.Build
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import coil3.asDrawable
import coil3.request.ErrorResult
import coil3.request.SuccessResult
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith

/**
 * API 26–27 uses Coil [coil3.gif.GifDecoder], which calls android.graphics.Movie.
 * Robolectric 4.16 has no Movie implementation, so this regression runs on a device.
 */
@RunWith(AndroidJUnit4::class)
class GifDecoderAndroidTest {
    @Test fun gifAnimatesBelowApi28() = runBlocking {
        val sdk = Build.VERSION.SDK_INT
        assertTrue("This test must run on API 26 or 27 so it uses GifDecoder, was $sdk", sdk in 26..27)
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val gif = File(context.cacheDir, "anim.gif").apply { writeBytes(animatedGifFixture()) }
        val result = newWikiImageLoader(context).execute(localImageRequest(context, gif, "repo-a", 1, 64))
        if (result is ErrorResult) {
            val thrown = result.throwable
            fail("GIF decode failed on API $sdk: ${thrown.javaClass.name}: ${thrown.message}\n${thrown.stackTraceToString()}")
        }
        val drawable = (result as SuccessResult).image.asDrawable(context.resources)
        assertTrue("API $sdk drawable ${drawable.javaClass.name} is not animated", drawable.supportsAnimation())
    }
}
