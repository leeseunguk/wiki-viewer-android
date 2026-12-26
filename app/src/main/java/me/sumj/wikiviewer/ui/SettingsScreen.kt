package me.sumj.wikiviewer.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(model: WikiViewModel, onBack: () -> Unit, onSaved: () -> Unit) {
    var server by remember { mutableStateOf(model.settings.server) }
    var repository by remember { mutableStateOf("${model.settings.owner}/${model.settings.repo}") }
    var branch by remember { mutableStateOf(model.settings.branch) }
    var token by remember { mutableStateOf("") }
    var hasToken by remember { mutableStateOf(model.settings.hasToken()) }
    var status by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    fun save(): Boolean {
        return try {
            model.save(server.trim(), repository.trim(), branch.trim(), token)
            token = ""
            hasToken = model.settings.hasToken()
            true
        } catch (e: IllegalArgumentException) { status = e.message; false }
    }
    Scaffold(topBar = {
        TopAppBar(title = { Text("설정") }, navigationIcon = {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "뒤로") }
        })
    }) { padding ->
        Column(
            Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            OutlinedTextField(server, { server = it }, label = { Text("서버 주소 (HTTPS)") },
                modifier = Modifier.fillMaxWidth(), singleLine = true, enabled = !busy,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri))
            OutlinedTextField(repository, { repository = it }, label = { Text("저장소 (owner/repo)") },
                modifier = Modifier.fillMaxWidth(), singleLine = true, enabled = !busy)
            OutlinedTextField(branch, { branch = it }, label = { Text("브랜치") },
                modifier = Modifier.fillMaxWidth(), singleLine = true, enabled = !busy)
            OutlinedTextField(token, { token = it }, label = { Text("개인 액세스 토큰 (PAT)") },
                supportingText = { Text(if (hasToken) "저장됨 · 비워 두면 기존 토큰 유지" else "토큰을 입력하세요") },
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                modifier = Modifier.fillMaxWidth(), singleLine = true, enabled = !busy)
            Button(enabled = !busy, onClick = {
                if (save()) scope.launch {
                    busy = true
                    status = null
                    try { status = "연결 성공 · 파일 ${model.checkConnection()}개 (첫 페이지)" }
                    catch (e: Exception) {
                        if (e is CancellationException) throw e
                        status = e.message ?: "연결 실패"
                    } finally { busy = false }
                }
            }) { Text("연결 확인") }
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            status?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
            Button(enabled = !busy, onClick = {
                if (save()) {
                    if (model.settings.hasToken()) { model.refresh(); onSaved() }
                    else status = "토큰을 입력하세요"
                }
            }) { Text("저장하고 열기") }
            OutlinedButton(enabled = !busy, onClick = { model.clearCache(); status = "캐시를 비웠습니다" }) {
                Text("캐시 비우기")
            }
        }
    }
}
