package me.sumj.wikiviewer.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FolderTreeScreen(model: WikiViewModel, onBack: () -> Unit, onNote: (String) -> Unit) {
    val state by model.browser.collectAsState()
    val note by model.note.collectAsState()
    val selectedPath = note.path.ifEmpty { state.lastNote.orEmpty() }
    var expanded by rememberSaveable(selectedPath) {
        mutableStateOf(ArrayList(folderAncestors(selectedPath)))
    }
    val tree = remember(state.entries) { buildFolderTree(state.entries) }
    val visible = remember(tree, expanded) { visibleFolderTree(tree, expanded.toSet()) }
    BackHandler(onBack = onBack)
    Scaffold(topBar = {
        TopAppBar(
            title = { Text("폴더 트리") },
            navigationIcon = {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "뒤로") }
            },
            actions = {
                IconButton(onClick = model::refresh, enabled = !state.loading) {
                    Icon(Icons.Default.Refresh, "새로고침")
                }
            },
        )
    }) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            if (state.loading) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
                Text("폴더 목록을 불러오는 중", Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
            }
            if (state.offline) Text(
                "오프라인: 캐시된 내용을 표시합니다",
                Modifier.padding(12.dp), color = MaterialTheme.colorScheme.error,
            )
            if (!state.loading) state.status?.let { Text(it, Modifier.padding(12.dp)) }
            state.error?.let {
                Text(it, Modifier.padding(12.dp), color = MaterialTheme.colorScheme.error)
            }
            LazyColumn(Modifier.weight(1f)) {
                items(visible, key = { it.path }) { item ->
                    val isExpanded = item.path in expanded
                    val kind = wikiRowKind(item.name, item.directory)
                    val isSelected = kind == WikiRowKind.Markdown && item.path == selectedPath
                    val color = when (kind) {
                        WikiRowKind.Directory, WikiRowKind.Image -> MaterialTheme.colorScheme.onSurface
                        WikiRowKind.Markdown -> MaterialTheme.colorScheme.primary
                        WikiRowKind.Other -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f)
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth()
                            .background(if (isSelected) MaterialTheme.colorScheme.secondaryContainer
                                else MaterialTheme.colorScheme.surface)
                            .semantics {
                                selected = isSelected
                                if (item.directory) stateDescription = if (isExpanded) "펼쳐짐" else "접힘"
                            }
                            .clickable(
                                enabled = kind.openable,
                                role = Role.Button,
                                onClickLabel = when (kind) {
                                    WikiRowKind.Directory -> "폴더 열기"
                                    WikiRowKind.Markdown -> "노트 열기"
                                    WikiRowKind.Image -> "이미지 열기"
                                    WikiRowKind.Other -> null
                                },
                            ) {
                                if (kind == WikiRowKind.Directory) {
                                    expanded = ArrayList(expanded.toSet().let {
                                        if (isExpanded) it - item.path else it + item.path
                                    })
                                } else onNote(item.path)
                            }
                            .heightIn(min = 48.dp)
                            .padding(start = (12 + item.depth.coerceAtMost(5) * 12).dp,
                                end = 12.dp, top = 6.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (item.directory) Icon(
                            if (isExpanded) Icons.Default.ExpandMore else Icons.Default.ChevronRight,
                            contentDescription = null, modifier = Modifier.size(18.dp), tint = color,
                        ) else Spacer(Modifier.width(18.dp))
                        Icon(
                            when (kind) {
                                WikiRowKind.Directory -> Icons.Default.Folder
                                WikiRowKind.Markdown -> Icons.AutoMirrored.Filled.InsertDriveFile
                                WikiRowKind.Image -> Icons.Default.Image
                                WikiRowKind.Other -> Icons.Default.AttachFile
                            },
                            contentDescription = null, modifier = Modifier.size(20.dp), tint = color,
                        )
                        Spacer(Modifier.width(8.dp))
                        Column(Modifier.weight(1f)) {
                            Text(item.name, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal)
                            if (item.depth > 5) Text(
                                item.path.substringBeforeLast('/'), color = color, maxLines = 1,
                                overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelSmall,
                            )
                        }
                    }
                }
                if (tree.isEmpty() && !state.loading && state.error == null) item {
                    Text("파일이 없습니다", Modifier.padding(16.dp))
                }
            }
        }
    }
}
