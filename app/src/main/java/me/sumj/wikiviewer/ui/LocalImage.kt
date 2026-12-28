package me.sumj.wikiviewer.ui

import android.content.Context
import android.graphics.drawable.Animatable
import android.graphics.drawable.Drawable
import android.os.Build.VERSION.SDK_INT
import android.os.SystemClock
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import coil3.ImageLoader
import coil3.asDrawable
import coil3.gif.AnimatedImageDecoder
import coil3.gif.GifDecoder
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.request.lifecycle
import coil3.size.Precision
import coil3.size.ScaleDrawable
import coil3.svg.SvgDecoder
import java.io.File
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.sumj.wikiviewer.data.SettingsStore
import me.sumj.wikiviewer.data.WikiException
import me.sumj.wikiviewer.data.WikiRepository

internal const val IMAGE_DECODE_LIMIT = 2048
internal const val IMAGE_UNREADABLE = "이미지를 읽을 수 없습니다"

/** Server, owner, repo, and branch only. The token is never part of a cache key. */
internal fun repositoryCacheKey(settings: SettingsStore): String =
    repositoryCacheKey(settings.server, settings.owner, settings.repo, settings.branch)

internal fun repositoryCacheKey(server: String, owner: String, repo: String, branch: String): String =
    listOf(server.trimEnd('/'), owner, repo, branch).joinToString("\u0000")

internal fun imageLoadTarget(repositoryKey: String, path: String): String = "$repositoryKey\n$path"

internal fun imageMemoryKey(
    repositoryKey: String,
    absolutePath: String,
    revision: Long,
    length: Long,
    modified: Long,
    maxDimension: Int,
): String = listOf(repositoryKey, absolutePath, revision.toString(), length.toString(), modified.toString(), maxDimension.toString())
    .joinToString("\u0000")

/** A retained decode is shown only for the same repository and wiki path. Revision refresh may keep it. */
internal fun visibleImageLoad(raw: ImageLoadState, target: String, enabled: Boolean): ImageLoadState =
    if (raw.target == target) raw else ImageLoadState(target = target, loading = enabled)

internal fun newWikiImageLoader(context: Context): ImageLoader = ImageLoader.Builder(context)
    .components {
        if (SDK_INT >= 28) add(AnimatedImageDecoder.Factory()) else add(GifDecoder.Factory())
        add(SvgDecoder.Factory())
    }
    .build()

internal object WikiImageLoader {
    @Volatile private var instance: ImageLoader? = null

    fun get(context: Context): ImageLoader = instance ?: synchronized(this) {
        instance ?: newWikiImageLoader(context.applicationContext).also { instance = it }
    }
}

/** Local file only. Disk cache is off because the wiki cache path does not change when bytes do. */
internal fun localImageRequest(
    context: Context,
    file: File,
    repositoryKey: String,
    revision: Long,
    maxDimension: Int,
): ImageRequest {
    val bounded = maxDimension.coerceIn(1, IMAGE_DECODE_LIMIT)
    return ImageRequest.Builder(context)
        .data(file)
        .size(bounded)
        .precision(Precision.INEXACT)
        .allowHardware(false)
        .lifecycle(null as Lifecycle?)
        .memoryCacheKey(imageMemoryKey(
            repositoryKey, file.absolutePath, revision, file.length(), file.lastModified(), bounded,
        ))
        .memoryCachePolicy(CachePolicy.ENABLED)
        .diskCachePolicy(CachePolicy.DISABLED)
        .networkCachePolicy(CachePolicy.DISABLED)
        .build()
}

internal suspend fun decodeLocalImage(
    context: Context,
    loader: ImageLoader,
    file: File,
    repositoryKey: String,
    revision: Long,
    maxDimension: Int,
): Drawable? {
    val result = loader.execute(localImageRequest(context, file, repositoryKey, revision, maxDimension))
    return (result as? SuccessResult)?.image?.asDrawable(context.resources)
}

internal fun Drawable.supportsAnimation(): Boolean = when (this) {
    is ScaleDrawable -> child is Animatable
    is Animatable -> true
    else -> false
}

internal data class LoadedImage(
    val file: File,
    val drawable: Drawable,
    val offline: Boolean,
    val animated: Boolean,
    val imageSize: Size,
)

internal data class ImageLoadState(
    val image: LoadedImage? = null,
    val loading: Boolean = false,
    val error: String? = null,
    val target: String = "",
)

@Composable
internal fun rememberImageLoad(
    path: String,
    repository: WikiRepository,
    maxDimension: Int,
    enabled: Boolean,
    retry: Int,
): ImageLoadState {
    val context = androidx.compose.ui.platform.LocalContext.current.applicationContext
    val revision by repository.revision.collectAsState()
    val repositoryKey = repositoryCacheKey(repository.settings)
    val target = imageLoadTarget(repositoryKey, path)
    val loader = remember { WikiImageLoader.get(context) }
    val raw = produceState(ImageLoadState(target = target), path, repository, revision, maxDimension, enabled, retry, target) {
        val kept = if (value.target == target) value else ImageLoadState(target = target)
        if (!enabled) {
            value = kept.copy(loading = false)
            return@produceState
        }
        value = kept.copy(loading = true, error = null)
        try {
            val loaded = withContext(Dispatchers.IO) {
                val result = repository.imageResult(path)
                val drawable = decodeLocalImage(context, loader, result.file, repositoryKey, revision, maxDimension)
                drawable?.let {
                    LoadedImage(
                        file = result.file,
                        drawable = it,
                        offline = result.offline,
                        animated = it.supportsAnimation(),
                        imageSize = Size(
                            it.intrinsicWidth.coerceAtLeast(1).toFloat(),
                            it.intrinsicHeight.coerceAtLeast(1).toFloat(),
                        ),
                    )
                }
            }
            value = if (loaded == null) kept.copy(loading = false, error = IMAGE_UNREADABLE)
            else ImageLoadState(image = loaded, target = target)
        } catch (e: CancellationException) {
            throw e
        } catch (e: WikiException) {
            value = kept.copy(loading = false, error = e.message ?: IMAGE_UNREADABLE)
        } catch (_: Exception) {
            value = kept.copy(loading = false, error = IMAGE_UNREADABLE)
        }
    }.value
    return visibleImageLoad(raw, target, enabled)
}

@Composable
internal fun rememberResumed(): Boolean {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var resumed by remember { mutableStateOf(lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) }
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, _ ->
            resumed = lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    return resumed
}

@Composable
internal fun DrawableImage(
    drawable: Drawable,
    contentDescription: String,
    running: Boolean,
    modifier: Modifier = Modifier,
) {
    val resumed = rememberResumed()
    val play = running && resumed
    val tick = remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()
    DisposableEffect(drawable, play) {
        val scheduled = mutableMapOf<Runnable, kotlinx.coroutines.Job>()
        val callback = object : Drawable.Callback {
            override fun invalidateDrawable(who: Drawable) { tick.intValue++ }
            override fun scheduleDrawable(who: Drawable, what: Runnable, time: Long) {
                val delayMs = (time - SystemClock.uptimeMillis()).coerceAtLeast(0L)
                scheduled[what]?.cancel()
                scheduled[what] = scope.launch {
                    delay(delayMs)
                    what.run()
                }
            }
            override fun unscheduleDrawable(who: Drawable, what: Runnable) {
                scheduled.remove(what)?.cancel()
            }
        }
        drawable.callback = callback
        val animation = drawable as? Animatable
        if (play) animation?.start() else animation?.stop()
        onDispose {
            animation?.stop()
            scheduled.values.forEach { it.cancel() }
            if (drawable.callback === callback) drawable.callback = null
        }
    }
    Canvas(modifier.semantics { this.contentDescription = contentDescription }) {
        tick.intValue
        val srcW = drawable.intrinsicWidth
        val srcH = drawable.intrinsicHeight
        if (srcW > 0 && srcH > 0 && size.width > 0f && size.height > 0f) {
            val scale = min(size.width / srcW, size.height / srcH)
            val dw = srcW * scale
            val dh = srcH * scale
            val left = ((size.width - dw) / 2f).roundToInt()
            val top = ((size.height - dh) / 2f).roundToInt()
            drawable.setBounds(left, top, left + dw.roundToInt(), top + dh.roundToInt())
        } else {
            drawable.setBounds(0, 0, size.width.roundToInt().coerceAtLeast(0), size.height.roundToInt().coerceAtLeast(0))
        }
        drawIntoCanvas { canvas -> drawable.draw(canvas.nativeCanvas) }
    }
}
