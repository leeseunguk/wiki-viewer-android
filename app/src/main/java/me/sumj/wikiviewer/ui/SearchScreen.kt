package me.sumj.wikiviewer.ui

import java.text.Normalizer
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import me.sumj.wikiviewer.markdown.isMarkdownPath

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchScreen(model: WikiViewModel, onBack: () -> Unit, onNote: (String) -> Unit) {
    val state by model.browser.collectAsState()
    var query by rememberSaveable { mutableStateOf("") }
    val results = remember(state.entries, query) {
        val needle = Normalizer.normalize(query, Normalizer.Form.NFC)
        state.entries.asSequence().filter { it.type == "blob" }
            .filter { Normalizer.normalize(it.path.substringAfterLast('/'), Normalizer.Form.NFC).contains(needle, ignoreCase = true) }
            .sortedWith(compareByDescending<me.sumj.wikiviewer.data.TreeEntry> { it.path.isMarkdownPath() }.thenBy { it.path.lowercase() })
            .take(200).toList()
    }
    Scaffold(topBar = {
        TopAppBar(title = { Text("파일 이름 검색") }, navigationIcon = {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "뒤로") }
        })
    }) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            OutlinedTextField(query, { query = it }, label = { Text("파일 이름") },
                modifier = Modifier.fillMaxWidth().padding(12.dp), singleLine = true)
            Text("${results.size}개 · 최대 200건", Modifier.padding(horizontal = 16.dp))
            LazyColumn {
                items(results, key = { it.path }) { entry ->
                    val name = entry.path.substringAfterLast('/')
                    val kind = wikiRowKind(name, false)
                    val color = when (kind) {
                        WikiRowKind.Markdown -> MaterialTheme.colorScheme.primary
                        WikiRowKind.Image -> MaterialTheme.colorScheme.onSurface
                        else -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f)
                    }
                    ListItem(
                        headlineContent = {
                            Text(
                                name,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                fontWeight = if (kind == WikiRowKind.Markdown) FontWeight.Bold else FontWeight.Normal,
                                color = color,
                            )
                        },
                        supportingContent = {
                            Text(entry.path.substringBeforeLast('/', ""), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        },
                        modifier = Modifier.clickable(enabled = kind.openable, onClickLabel = if (kind == WikiRowKind.Image) "이미지 열기" else "노트 열기") {
                            onNote(entry.path)
                        },
                    )
                }
            }
        }
    }
}
