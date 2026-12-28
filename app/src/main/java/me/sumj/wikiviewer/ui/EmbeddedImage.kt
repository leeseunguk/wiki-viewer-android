package me.sumj.wikiviewer.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import me.sumj.wikiviewer.data.WikiRepository

@Composable
internal fun EmbeddedImage(
    path: String,
    label: String,
    width: Int,
    height: Int?,
    repository: WikiRepository,
    onRefresh: () -> Unit,
) {
    val screen = LocalConfiguration.current
    val maxDimension = with(LocalDensity.current) {
        maxOf(screen.screenWidthDp, screen.screenHeightDp).dp.roundToPx()
    }.coerceIn(1, IMAGE_DECODE_LIMIT)
    val view = LocalView.current
    var seen by remember(path) { mutableStateOf(false) }
    var onScreen by remember(path) { mutableStateOf(false) }
    var retry by remember(path) { mutableIntStateOf(0) }
    var opened by rememberSaveable(path) { mutableStateOf(false) }
    var paused by rememberSaveable(path) { mutableStateOf(false) }
    val track = Modifier.onGloballyPositioned { coords ->
        val visible = intersectsWindow(coords.boundsInWindow(), view.width, view.height)
        onScreen = visible
        if (visible) seen = true
    }
    val load = rememberImageLoad(path, repository, maxDimension, enabled = seen, retry = retry)
    val image = load.image
    val ratio = image?.imageSize?.let { size ->
        if (size.height > 0f) size.width / size.height else null
    }?.takeIf { it.isFinite() && it > 0f }
    val frame = when {
        height != null && height > 0 -> Modifier.width(width.dp).height(height.dp)
        ratio != null -> Modifier.width(width.dp).aspectRatio(ratio)
        else -> Modifier.width(width.dp).heightIn(min = 64.dp)
    }
    if (image != null) {
        DrawableImage(
            image.drawable,
            label,
            running = onScreen && !opened && !paused,
            modifier = track.then(frame).clickable(onClickLabel = "이미지 확대") { opened = true },
        )
        if (image.animated) {
            TextButton(onClick = { paused = !paused }) {
                Text(
                    if (paused) "애니메이션 재생" else "애니메이션 일시정지",
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (image.offline) {
            Text(
                "오프라인: 캐시된 이미지",
                color = MaterialTheme.colorScheme.error,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        load.error?.let {
            Text(it, color = MaterialTheme.colorScheme.error, maxLines = 2, overflow = TextOverflow.Ellipsis)
            TextButton(onClick = { retry++ }) { Text("다시 시도") }
        }
    } else {
        Surface(track.then(Modifier.fillMaxWidth().heightIn(min = 64.dp)), color = MaterialTheme.colorScheme.surfaceContainer) {
            Column(Modifier.padding(16.dp)) {
                Text(
                    if (load.error != null) load.error else "이미지 불러오는 중…",
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    color = if (load.error != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                )
                if (load.error != null) TextButton(onClick = { retry++ }) { Text("다시 시도") }
            }
        }
    }
    if (opened) {
        Dialog(
            onDismissRequest = { opened = false },
            properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
        ) {
            ImageViewer(
                path,
                label,
                repository,
                onClose = { opened = false },
                onRefresh = onRefresh,
                paused = paused,
                onPausedChange = { paused = it },
            )
        }
    }
}
