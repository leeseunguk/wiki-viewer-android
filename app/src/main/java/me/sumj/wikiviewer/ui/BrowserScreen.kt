package me.sumj.wikiviewer.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.InsertDriveFile
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BrowserScreen(
    model: WikiViewModel, onNote: (String) -> Unit, onSearch: () -> Unit,
    onSettings: () -> Unit, onRecent: () -> Unit, onTree: () -> Unit,
) {
    val state by model.browser.collectAsState()
    var folder by rememberSaveable { mutableStateOf("") }
    fun parent() { folder = folder.substringBeforeLast('/', "") }
    BackHandler(folder.isNotEmpty()) { parent() }
    val children = remember(state.entries, folder) {
        val prefix = if (folder.isEmpty()) "" else "$folder/"
        val paths = linkedMapOf<String, Boolean>()
        state.entries.filter { it.path.startsWith(prefix) }.forEach { entry ->
            val remainder = entry.path.removePrefix(prefix)
            if (remainder.isNotEmpty()) {
                val name = remainder.substringBefore('/')
                paths[name] = paths[name] == true || '/' in remainder || entry.type == "tree"
            }
        }
        paths.entries.sortedWith(compareByDescending<Map.Entry<String, Boolean>> { it.value }.thenBy { it.key.lowercase() })
    }
    Scaffold(topBar = {
        TopAppBar(title = { Text(if (folder.isEmpty()) "위키" else folder) },
            navigationIcon = {
                if (folder.isNotEmpty()) IconButton(onClick = { parent() }) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, "상위 폴더")
                }
            }, actions = {
                IconButton(onClick = model::refresh, enabled = !state.loading) { Icon(Icons.Default.Refresh, "새로고침") }
                IconButton(onClick = onSearch) { Icon(Icons.Default.Search, "검색") }
                IconButton(onClick = onSettings) { Icon(Icons.Default.Settings, "설정") }
            })
    }) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            if (state.loading) LinearProgressIndicator(Modifier.fillMaxWidth())
            state.status?.let { Text(it, Modifier.padding(12.dp)) }
            if (state.offline) Text("오프라인: 캐시된 내용을 표시합니다",
                Modifier.fillMaxWidth().padding(12.dp), color = MaterialTheme.colorScheme.error)
            state.error?.let { Text(it, Modifier.padding(12.dp), color = MaterialTheme.colorScheme.error) }
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
                TextButton(onClick = onTree) {
                    Icon(Icons.Default.AccountTree, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("폴더 트리")
                }
                TextButton(onClick = onRecent) {
                    Icon(Icons.Default.History, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("최근 변경 문서")
                }
            }
            state.lastNote?.let { path ->
                TextButton(onClick = { onNote(path) }, modifier = Modifier.padding(horizontal = 8.dp)) {
                    Text("마지막 노트 열기 · ${path.substringAfterLast('/')}")
                }
            }
            LazyColumn(Modifier.weight(1f)) {
                items(children, key = { it.key }) { (name, directory) ->
                    val path = if (folder.isEmpty()) name else "$folder/$name"
                    val kind = wikiRowKind(name, directory)
                    val color = when (kind) {
                        WikiRowKind.Directory, WikiRowKind.Image -> MaterialTheme.colorScheme.onSurface
                        WikiRowKind.Markdown -> MaterialTheme.colorScheme.primary
                        WikiRowKind.Other -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f)
                    }
                    val icon = when (kind) {
                        WikiRowKind.Directory -> Icons.Default.Folder
                        WikiRowKind.Markdown -> Icons.AutoMirrored.Filled.InsertDriveFile
                        WikiRowKind.Image -> Icons.Default.Image
                        WikiRowKind.Other -> Icons.Default.AttachFile
                    }
                    ListItem(
                        headlineContent = {
                            Text(
                                name,
                                color = color,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                fontWeight = if (kind == WikiRowKind.Markdown) FontWeight.Bold else FontWeight.Normal,
                            )
                        },
                        leadingContent = { Icon(icon, null, tint = color) },
                        modifier = Modifier.clickable(
                            enabled = kind.openable,
                            onClickLabel = when (kind) {
                                WikiRowKind.Directory -> "폴더 열기"
                                WikiRowKind.Markdown -> "노트 열기"
                                WikiRowKind.Image -> "이미지 열기"
                                WikiRowKind.Other -> null
                            },
                        ) {
                            if (kind == WikiRowKind.Directory) folder = path else onNote(path)
                        },
                    )
                }
                if (children.isEmpty() && !state.loading) item { Text("파일이 없습니다", Modifier.padding(16.dp)) }
            }
        }
    }
}
