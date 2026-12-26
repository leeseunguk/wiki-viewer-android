package me.sumj.wikiviewer.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import me.sumj.wikiviewer.data.WikiRepository
import kotlin.math.roundToInt

@Composable
internal fun EmbeddedImage(path: String, label: String, width: Int, height: Int?, repository: WikiRepository) {
    val screen = LocalConfiguration.current
    val revision by repository.revision.collectAsState()
    val maxDimension = with(LocalDensity.current) {
        maxOf(screen.screenWidthDp, screen.screenHeightDp).dp.roundToPx()
    }.coerceIn(1, 2048)
    var failure by remember(path, maxDimension) { mutableStateOf(false) }
    var offline by remember(path, repository) { mutableStateOf(false) }
    val bitmap by produceState<Bitmap?>(null, path, maxDimension, repository, revision) {
        failure = false
        value = null
        value = withContext(Dispatchers.IO) {
            try {
                val result = repository.imageResult(path)
                offline = result.offline
                val file = result.file
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(file.path, bounds)
                val options = BitmapFactory.Options().apply {
                    inSampleSize = imageSampleSize(bounds.outWidth, bounds.outHeight, maxDimension)
                }
                BitmapFactory.decodeFile(file.path, options)
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                null
            }
        }
        failure = value == null
    }
    var opened by rememberSaveable(path) { mutableStateOf(false) }
    val image = bitmap
    if (image != null) {
        var modifier: Modifier = Modifier.width(width.dp)
        if (height != null && height > 0) modifier = modifier.height(height.dp)
        Image(image.asImageBitmap(), label,
            modifier.clickable(onClickLabel = "이미지 확대") { opened = true }, contentScale = ContentScale.Fit)
        if (offline) Text("오프라인: 캐시된 이미지", color = MaterialTheme.colorScheme.error)
        if (opened) ImageDialog(image, label, path) { opened = false }
    } else {
        Surface(Modifier.fillMaxWidth().heightIn(min = 64.dp), color = MaterialTheme.colorScheme.surfaceContainer) {
            Text(if (failure) "이미지를 읽을 수 없습니다 · $label" else "이미지 불러오는 중…", Modifier.padding(16.dp))
        }
    }
}

@Composable
private fun ImageDialog(bitmap: Bitmap, label: String, path: String, onClose: () -> Unit) {
    val saver = remember {
        listSaver<ImageZoom, Float>(save = { listOf(it.scale, it.offset.x, it.offset.y) },
            restore = { ImageZoom(it[0], Offset(it[1], it[2])) })
    }
    var zoom by rememberSaveable(path, stateSaver = saver) { mutableStateOf(ImageZoom()) }
    var viewport by remember { mutableStateOf(Size.Zero) }
    val imageSize = Size(bitmap.width.toFloat(), bitmap.height.toFloat())
    fun adjust(factor: Float, pan: Offset = Offset.Zero, centroid: Offset = Offset(viewport.width / 2, viewport.height / 2)) {
        if (viewport.width > 0 && viewport.height > 0) {
            zoom = zoom.transform(factor, pan, centroid, viewport, imageSize)
        }
    }
    Dialog(onDismissRequest = onClose,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().safeDrawingPadding()) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(label, Modifier.weight(1f).padding(8.dp), maxLines = 1)
                    IconButton(onClick = onClose) { Icon(Icons.Default.Close, "이미지 닫기") }
                }
                Box(Modifier.weight(1f).fillMaxWidth().clipToBounds()
                    .onSizeChanged {
                        viewport = Size(it.width.toFloat(), it.height.toFloat())
                        adjust(1f)
                    }
                    .pointerInput(bitmap) {
                        detectTransformGestures { centroid, pan, change, _ -> adjust(change, pan, centroid) }
                    }, contentAlignment = Alignment.Center) {
                    Image(bitmap.asImageBitmap(), label, Modifier.fillMaxSize().graphicsLayer {
                        scaleX = zoom.scale
                        scaleY = zoom.scale
                        translationX = zoom.offset.x
                        translationY = zoom.offset.y
                    }, contentScale = ContentScale.Fit)
                }
                Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceEvenly) {
                    TextButton(onClick = { adjust(1 / 1.25f) }, enabled = zoom.scale > 1f,
                        modifier = Modifier.semantics { contentDescription = "이미지 축소" }) { Text("-") }
                    Text("${(zoom.scale * 100).roundToInt()}%", style = MaterialTheme.typography.labelLarge)
                    TextButton(onClick = { adjust(1.25f) }, enabled = zoom.scale < 5f,
                        modifier = Modifier.semantics { contentDescription = "이미지 확대" }) { Text("+") }
                    TextButton(onClick = { zoom = ImageZoom() }) { Text("초기화") }
                }
            }
        }
    }
}
