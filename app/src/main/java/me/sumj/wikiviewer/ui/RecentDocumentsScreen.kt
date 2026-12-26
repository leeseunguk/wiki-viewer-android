package me.sumj.wikiviewer.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import me.sumj.wikiviewer.data.RecentChange

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecentDocumentsScreen(model: WikiViewModel, onBack: () -> Unit, onNote: (String) -> Unit) {
    val state by model.recent.collectAsState()
    LaunchedEffect(Unit) { model.loadRecent() }
    Scaffold(topBar = {
        TopAppBar(
            title = { Text("최근 변경 문서") },
            navigationIcon = {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "뒤로") }
            },
            actions = {
                IconButton(onClick = { model.loadRecent(true) }, enabled = !state.loading) {
                    Icon(Icons.Default.Refresh, "최근 문서 새로고침")
                }
            },
        )
    }) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            Text("최근 100개 커밋의 추가·수정 내역 · 최대 30개",
                Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                style = MaterialTheme.typography.bodySmall)
            if (state.loading) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (!state.loading) state.status?.let { Text(it, Modifier.padding(16.dp)) }
            if (state.offline) Text(
                "오프라인: 저장된 최근 문서를 표시합니다",
                Modifier.padding(16.dp), color = MaterialTheme.colorScheme.error,
            )
            state.error?.let {
                Text(it, Modifier.padding(16.dp), color = MaterialTheme.colorScheme.error)
            }
            LazyColumn(Modifier.weight(1f)) {
                items(state.documents, key = { it.path }) { document ->
                    ListItem(
                        headlineContent = {
                            Text(document.path.substringAfterLast('/'),
                                fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary,
                                maxLines = 2, overflow = TextOverflow.Ellipsis)
                        },
                        supportingContent = {
                            Column {
                                Text(document.path.substringBeforeLast('/', ""),
                                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                                val label = when (document.change) {
                                    RecentChange.ADDED -> "추가"
                                    RecentChange.MODIFIED -> "수정"
                                }
                                Text("$label: ${document.changedAt.take(10)}")
                            }
                        },
                        modifier = Modifier.clickable { onNote(document.path) },
                    )
                }
                if (state.documents.isEmpty() && !state.loading && state.error == null) item {
                    Text("최근 100개 커밋에서 추가·수정된 문서가 없습니다", Modifier.padding(16.dp))
                }
            }
        }
    }
}
