package me.sumj.wikiviewer.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import java.io.File
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import me.sumj.wikiviewer.data.WikiRepository

@Composable
internal fun ImageViewer(
    path: String,
    label: String,
    repository: WikiRepository,
    onClose: () -> Unit,
    onRefresh: () -> Unit,
    refreshing: Boolean = false,
    paused: Boolean,
    onPausedChange: (Boolean) -> Unit,
) {
    val context = LocalContext.current
    val saveModel = viewModel(key = "image-save:$path") { ImageSaveViewModel() }
    val displayName = imageDisplayName(path)
    val mimeType = imageMimeType(path)
    val title = label.ifBlank { displayName }
    var retry by rememberSaveable(path) { mutableIntStateOf(0) }
    val load = rememberImageLoad(path, repository, IMAGE_DECODE_LIMIT, enabled = true, retry = retry)
    val image = load.image
    val snackbar = remember { SnackbarHostState() }
    val launcher = key(path) {
        rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(mimeType)) { uri ->
            saveModel.onPickerResult(uri, context.applicationContext.contentResolver)
        }
    }
    var saveSpinnerVisible by remember { mutableStateOf(false) }
    LaunchedEffect(saveModel.busy) {
        if (!saveModel.busy) {
            saveSpinnerVisible = false
            return@LaunchedEffect
        }
        delay(1000)
        saveSpinnerVisible = true
    }
    LaunchedEffect(saveModel.launchName) {
        val name = saveModel.launchName ?: return@LaunchedEffect
        saveModel.onPickerLaunch { launcher.launch(name) }
    }
    LaunchedEffect(saveModel.outcome) {
        when (val result = saveModel.outcome) {
            null -> Unit
            SaveOutcome.Cancelled -> saveModel.consumeOutcome()
            SaveOutcome.Success -> {
                snackbar.showSnackbar("저장했습니다")
                saveModel.consumeOutcome()
            }
            is SaveOutcome.Failed -> {
                snackbar.showSnackbar(result.message)
                saveModel.consumeOutcome()
            }
        }
    }
    val saver = remember {
        listSaver<ImageZoom, Float>(
            save = { listOf(it.scale, it.offset.x, it.offset.y) },
            restore = { ImageZoom(it[0], Offset(it[1], it[2])) },
        )
    }
    var zoom by rememberSaveable(path, stateSaver = saver) { mutableStateOf(ImageZoom()) }
    var viewport by remember { mutableStateOf(Size.Zero) }
    val imageSize = image?.imageSize ?: Size.Zero
    fun adjust(factor: Float, pan: Offset = Offset.Zero, centroid: Offset = Offset(viewport.width / 2, viewport.height / 2)) {
        if (viewport.width > 0f && viewport.height > 0f && imageSize.width > 0f && imageSize.height > 0f) {
            zoom = zoom.transform(factor, pan, centroid, viewport, imageSize)
        }
    }
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
        Box(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().safeDrawingPadding()) {
                if (load.loading || refreshing) LinearProgressIndicator(Modifier.fillMaxWidth())
                Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onClose) { Icon(Icons.Default.Close, "이미지 닫기") }
                    Text(
                        title,
                        Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.titleMedium,
                    )
                    IconButton(onClick = onRefresh, enabled = !refreshing) {
                        Icon(Icons.Default.Refresh, "이미지 새로고침")
                    }
                    IconButton(
                        onClick = {
                            val file = image?.file ?: return@IconButton
                            saveModel.requestSave(file, displayName, mimeType, File(context.cacheDir, "wiki-save"))
                        },
                        enabled = image != null && !saveModel.busy,
                    ) {
                        if (saveModel.busy && saveSpinnerVisible) {
                            CircularProgressIndicator(
                                Modifier.size(24.dp).semantics { contentDescription = "저장 중" },
                                strokeWidth = 2.dp,
                            )
                        } else {
                            Icon(Icons.Default.Save, "원본 저장")
                        }
                    }
                }
                Box(
                    Modifier.weight(1f).fillMaxWidth().clipToBounds()
                        .onSizeChanged {
                            viewport = Size(it.width.toFloat(), it.height.toFloat())
                            adjust(1f)
                        }
                        .pointerInput(image?.drawable) {
                            detectTransformGestures { centroid, pan, change, _ -> adjust(change, pan, centroid) }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    val shown = image
                    if (shown != null) {
                        DrawableImage(
                            shown.drawable,
                            title,
                            running = !paused,
                            modifier = Modifier.fillMaxSize().graphicsLayer {
                                scaleX = zoom.scale
                                scaleY = zoom.scale
                                translationX = zoom.offset.x
                                translationY = zoom.offset.y
                            },
                        )
                    } else if (load.error != null) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(16.dp)) {
                            Text(load.error, color = MaterialTheme.colorScheme.error)
                            TextButton(onClick = { retry++ }) { Text("다시 시도") }
                        }
                    } else {
                        Text("이미지 불러오는 중…", Modifier.padding(16.dp))
                    }
                }
                if (image?.offline == true) {
                    Text(
                        "오프라인: 캐시된 이미지",
                        Modifier.padding(horizontal = 16.dp),
                        color = MaterialTheme.colorScheme.error,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                load.error?.takeIf { image != null }?.let {
                    Text(it, Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.error, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    TextButton(onClick = { retry++ }, modifier = Modifier.padding(horizontal = 8.dp)) { Text("다시 시도") }
                }
                if (saveModel.busy) {
                    Text("저장 중", Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.labelLarge, maxLines = 1)
                }
                FlowRow(
                    Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(
                        onClick = { adjust(1 / 1.25f) },
                        enabled = image != null && zoom.scale > 1f,
                        modifier = Modifier.semantics { contentDescription = "이미지 축소" },
                    ) { Text("-") }
                    Text("${(zoom.scale * 100).roundToInt()}%", style = MaterialTheme.typography.labelLarge)
                    TextButton(
                        onClick = { adjust(1.25f) },
                        enabled = image != null && zoom.scale < 5f,
                        modifier = Modifier.semantics { contentDescription = "이미지 확대" },
                    ) { Text("+") }
                    TextButton(onClick = { zoom = ImageZoom() }, enabled = image != null) { Text("초기화") }
                    if (image?.animated == true) {
                        IconButton(
                            onClick = { onPausedChange(!paused) },
                            modifier = Modifier.semantics { stateDescription = if (paused) "일시정지" else "재생 중" },
                        ) {
                            Icon(
                                if (paused) Icons.Default.PlayArrow else Icons.Default.Pause,
                                if (paused) "애니메이션 재생" else "애니메이션 일시정지",
                            )
                        }
                    }
                }
            }
            SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).safeDrawingPadding())
        }
    }
}
