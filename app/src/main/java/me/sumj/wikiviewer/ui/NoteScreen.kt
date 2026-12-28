package me.sumj.wikiviewer.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AccountTree
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import me.sumj.wikiviewer.markdown.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NoteScreen(
    path: String, model: WikiViewModel, onBack: () -> Unit,
    onNote: (String) -> Unit, onTree: () -> Unit,
) {
    val note by model.note.collectAsState()
    val browser by model.browser.collectAsState()
    val resolver = remember(browser.entries) { LinkResolver(browser.entries.filter { it.type == "blob" }.map { it.path }) }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var textPercent by rememberSaveable { mutableIntStateOf(100) }
    val density = LocalDensity.current
    LaunchedEffect(path) { model.openNote(path) }
    val maxBytes = 1024 * 1024
    val source = remember(note.text, path) {
        if (note.path != path) "" else {
            val bytes = note.text.toByteArray(Charsets.UTF_8)
            if (bytes.size > maxBytes) bytes.copyOf(maxBytes).toString(Charsets.UTF_8) else note.text
        }
    }
    val parsed by produceState<ParsedNote?>(null, source) {
        value = withContext(Dispatchers.Default) { ObsidianParser.parse(source) }
    }
    val onWiki: (String) -> Unit = { target ->
        val resolved = resolver.resolveNote(target, path)
        if (resolved != null) onNote(resolved)
        else scope.launch { snackbar.showSnackbar("노트를 찾을 수 없습니다") }
    }
    val onExternal: (String) -> Unit = { url ->
        val uri = Uri.parse(url)
        if (uri.scheme == "https" || uri.scheme == "http") {
            try { context.startActivity(Intent(Intent.ACTION_VIEW, uri)) }
            catch (_: android.content.ActivityNotFoundException) {
                scope.launch { snackbar.showSnackbar("링크를 열 수 없습니다") }
            }
        }
    }
    Scaffold(
        topBar = {
            Column {
                TopAppBar(title = { Text(path.substringAfterLast('/').let {
                    if (it.endsWith(".md", true)) it.dropLast(3) else it
                }, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "뒤로") } },
                    actions = {
                        IconButton(onClick = model::refresh, enabled = !note.loading && !browser.loading) {
                            Icon(Icons.Default.Refresh, "노트 새로고침")
                        }
                        IconButton(onClick = onTree) { Icon(Icons.Default.AccountTree, "폴더 트리") }
                    })
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    TextButton(onClick = { textPercent = (textPercent - 10).coerceAtLeast(80) },
                        enabled = textPercent > 80,
                        modifier = Modifier.semantics { contentDescription = "본문 글자 축소" }) { Text("A-") }
                    Text("본문 $textPercent%", style = MaterialTheme.typography.labelLarge)
                    TextButton(onClick = { textPercent = (textPercent + 10).coerceAtMost(200) },
                        enabled = textPercent < 200,
                        modifier = Modifier.semantics { contentDescription = "본문 글자 확대" }) { Text("A+") }
                    TextButton(onClick = { textPercent = 100 }, enabled = textPercent != 100) { Text("초기화") }
                }
            }
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        if ((note.loading && note.text.isEmpty()) || note.path != path) {
            LinearProgressIndicator(Modifier.padding(padding).fillMaxWidth())
        } else CompositionLocalProvider(LocalDensity provides Density(density.density, density.fontScale * textPercent / 100f)) {
            LazyColumn(Modifier.padding(padding).fillMaxSize(), contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)) {
                if (note.loading || browser.loading) item {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                    Text("새로고침 중")
                }
                if (note.offline || browser.offline) item {
                    Text("오프라인: 캐시된 내용을 표시합니다", color = MaterialTheme.colorScheme.error)
                }
                (note.error ?: browser.error)?.let { item { Text(it, color = MaterialTheme.colorScheme.error) } }
                if (!note.loading && !browser.loading) note.status?.let { item { Text(it) } }
                if (note.text.toByteArray(Charsets.UTF_8).size > maxBytes) item {
                    Text("큰 노트는 앞부분 1MB만 표시합니다", color = MaterialTheme.colorScheme.error)
                }
                items(parsed?.blocks.orEmpty()) { block ->
                    MarkdownBlock(block, model.repository, resolver, path, onWiki, onExternal, model::refresh)
                }
            }
        }
    }
}
